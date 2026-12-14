package cn.maple.core.framework.filter;

import cn.hutool.core.text.CharSequenceUtil;
import cn.maple.core.framework.util.GXCommonUtils;
import cn.maple.core.framework.util.GXTraceIdContextUtils;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Slf4j
public class GXXssHttpServletRequestWrapper extends HttpServletRequestWrapper {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final int MAX_REQUEST_SIZE = GXCommonUtils.getEnvironmentValue(
            "maple.framework.web.filter.xss-filter.max-request-size",
            Integer.class,
            50 * 1024 * 1024
    );

    /**
     * Bodies above this size are passed through without sanitizing.
     *
     * <p>Sanitizing requires buffering the whole body and re-serializing it, which costs roughly
     * two to three times the body size. Large JSON payloads (bulk import, big rich text) gain
     * little from per-value escaping while they would dominate the request heap, so they keep
     * streaming and stay bounded by {@link #MAX_REQUEST_SIZE}.</p>
     */
    private static final int MAX_FILTERED_BODY_SIZE = GXCommonUtils.getEnvironmentValue(
            "maple.framework.web.filter.xss-filter.max-filtered-body-size",
            Integer.class,
            2 * 1024 * 1024
    );

    private static final ThreadLocal<GXHTMLFilter> HTML_FILTER = new ThreadLocal<>();

    private static final Set<String> SKIPPED_HEADERS = Set.of(
            HttpHeaders.AUTHORIZATION.toLowerCase(Locale.ROOT),
            HttpHeaders.CONTENT_TYPE.toLowerCase(Locale.ROOT),
            HttpHeaders.ACCEPT.toLowerCase(Locale.ROOT),
            HttpHeaders.ACCEPT_CHARSET.toLowerCase(Locale.ROOT),
            HttpHeaders.ACCEPT_ENCODING.toLowerCase(Locale.ROOT),
            HttpHeaders.ACCEPT_LANGUAGE.toLowerCase(Locale.ROOT),
            HttpHeaders.CONTENT_LENGTH.toLowerCase(Locale.ROOT),
            HttpHeaders.HOST.toLowerCase(Locale.ROOT),
            GXTraceIdContextUtils.TRACE_ID_KEY.toLowerCase(Locale.ROOT),
            "x-request-start-time"
    );

    @Getter
    private final HttpServletRequest orgRequest;

    /**
     * Whether the cached bytes are served instead of the original stream.
     *
     * <p>{@code false} for non JSON requests and for JSON bodies above the sanitizing threshold:
     * both delegate to the wrapped request so no copy is materialized.</p>
     */
    private final boolean bodyRewritten;

    private byte[] cacheRequestBody;

    public GXXssHttpServletRequestWrapper(HttpServletRequest request) throws IOException {
        super(request);
        Objects.requireNonNull(request, "Request must not be null");
        orgRequest = request;
        boolean jsonRequest = isJsonRequest(request.getHeader(HttpHeaders.CONTENT_TYPE));

        if (!jsonRequest) {
            bodyRewritten = false;
            cacheRequestBody = new byte[0];
            return;
        }

        long contentLength = request.getContentLengthLong();
        if (contentLength > MAX_REQUEST_SIZE) {
            throw new IllegalArgumentException("Request body is too large, max size: " + MAX_REQUEST_SIZE + " bytes");
        }
        if (contentLength > MAX_FILTERED_BODY_SIZE) {
            bodyRewritten = false;
            cacheRequestBody = new byte[0];
            log.debug("JSON body above the sanitizing threshold, passing through unfiltered: contentLength={}, threshold={}",
                    contentLength, MAX_FILTERED_BODY_SIZE);
            return;
        }

        bodyRewritten = true;
        try {
            byte[] rawBody = readBytesLimited(request.getInputStream(), MAX_REQUEST_SIZE);
            cacheRequestBody = rawBody.length == 0 ? new byte[0] : filterJsonBody(rawBody);
        } catch (IOException e) {
            cacheRequestBody = new byte[0];
            throw e;
        }
    }

    /**
     * Releases the per thread {@link GXHTMLFilter} instance owned by this wrapper class.
     *
     * <p>{@link GXHTMLFilter} keeps tag counters per instance, so one instance per thread is
     * required; without this cleanup a pooled container thread would retain the instance (and its
     * maps) for its whole lifetime. The next sanitizing call recreates it on demand, so calling
     * this after the request, including async dispatch, is safe.</p>
     */
    static void clearFilterThreadLocal() {
        HTML_FILTER.remove();
    }

    public static HttpServletRequest getOrgRequest(HttpServletRequest request) {
        if (request instanceof GXXssHttpServletRequestWrapper) {
            return ((GXXssHttpServletRequestWrapper) request).getOrgRequest();
        }
        return request;
    }

    private static boolean isJsonRequest(String contentType) {
        if (CharSequenceUtil.isBlank(contentType)) {
            return false;
        }
        try {
            MediaType mediaType = MediaType.parseMediaType(contentType);
            String subtype = mediaType.getSubtype();
            return MediaType.APPLICATION_JSON.includes(mediaType) || subtype.endsWith("+json");
        } catch (InvalidMediaTypeException e) {
            return CharSequenceUtil.containsIgnoreCase(contentType, MediaType.APPLICATION_JSON_VALUE);
        }
    }

    private static boolean isBlank(byte[] body) {
        for (byte b : body) {
            if (!Character.isWhitespace((char) b)) {
                return false;
            }
        }
        return true;
    }

    private static byte[] readBytesLimited(InputStream inputStream, int maxSize) throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream(Math.min(maxSize, 8192));
        byte[] buffer = new byte[8192];
        int total = 0;
        int readLength;
        while ((readLength = inputStream.read(buffer)) != -1) {
            total += readLength;
            if (total > maxSize) {
                throw new IllegalArgumentException("Request body is too large, max size: " + maxSize + " bytes");
            }
            outputStream.write(buffer, 0, readLength);
        }
        return outputStream.toByteArray();
    }

    private byte[] filterJsonBody(byte[] rawBody) throws IOException {
        if (isBlank(rawBody)) {
            return rawBody;
        }

        try (JsonParser parser = OBJECT_MAPPER.getFactory().createParser(rawBody);
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream(rawBody.length);
             JsonGenerator generator = OBJECT_MAPPER.getFactory().createGenerator(outputStream)) {
            JsonToken token;
            while ((token = parser.nextToken()) != null) {
                writeFilteredToken(parser, generator, token);
            }
            generator.flush();
            return outputStream.toByteArray();
        } catch (IOException e) {
            // A body that cannot be parsed is never rendered as markup: the message converter will
            // reject it. Escaping the raw text here only rewrites structure characters (quotes,
            // braces) and hides the real syntax error from the caller.
            log.debug("JSON request body could not be parsed, passing through unchanged: reason={}", e.getMessage());
            return rawBody;
        }
    }

    private void writeFilteredToken(JsonParser parser, JsonGenerator generator, JsonToken token) throws IOException {
        switch (token) {
            case START_OBJECT:
                generator.writeStartObject();
                break;
            case END_OBJECT:
                generator.writeEndObject();
                break;
            case START_ARRAY:
                generator.writeStartArray();
                break;
            case END_ARRAY:
                generator.writeEndArray();
                break;
            case FIELD_NAME:
                generator.writeFieldName(parser.currentName());
                break;
            case VALUE_STRING:
                generator.writeString(xssEncode(parser.getValueAsString()));
                break;
            case VALUE_NUMBER_INT:
                generator.writeNumber(parser.getBigIntegerValue());
                break;
            case VALUE_NUMBER_FLOAT:
                generator.writeNumber(parser.getDecimalValue());
                break;
            case VALUE_TRUE:
                generator.writeBoolean(true);
                break;
            case VALUE_FALSE:
                generator.writeBoolean(false);
                break;
            case VALUE_NULL:
                generator.writeNull();
                break;
            case VALUE_EMBEDDED_OBJECT:
                generator.writeObject(parser.getEmbeddedObject());
                break;
            default:
                generator.copyCurrentEvent(parser);
        }
    }

    @Override
    public BufferedReader getReader() throws IOException {
        if (!bodyRewritten) {
            return super.getReader();
        }
        return new BufferedReader(new InputStreamReader(new ByteArrayInputStream(cacheRequestBody), StandardCharsets.UTF_8));
    }

    @Override
    public ServletInputStream getInputStream() throws IOException {
        if (!bodyRewritten) {
            return super.getInputStream();
        }
        return new CachedBodyServletInputStream(cacheRequestBody);
    }

    @Override
    public String getParameter(String name) {
        String value = super.getParameter(name);
        if (CharSequenceUtil.isNotBlank(value)) {
            value = xssEncode(value);
        }
        return value;
    }

    @Override
    public String[] getParameterValues(String name) {
        String[] parameters = super.getParameterValues(name);
        if (parameters == null) {
            return null;
        }
        if (parameters.length == 0) {
            return new String[0];
        }

        String[] filteredParameters = Arrays.copyOf(parameters, parameters.length);
        for (int i = 0; i < filteredParameters.length; i++) {
            if (filteredParameters[i] != null) {
                filteredParameters[i] = xssEncode(filteredParameters[i]);
            }
        }
        return filteredParameters;
    }

    @Override
    public Map<String, String[]> getParameterMap() {
        Map<String, String[]> map = new LinkedHashMap<>();
        Map<String, String[]> parameters = super.getParameterMap();

        for (Map.Entry<String, String[]> entry : parameters.entrySet()) {
            String[] values = entry.getValue();
            if (values == null) {
                map.put(entry.getKey(), null);
                continue;
            }
            String[] filteredValues = Arrays.copyOf(values, values.length);
            for (int i = 0; i < filteredValues.length; i++) {
                if (filteredValues[i] != null) {
                    filteredValues[i] = xssEncode(filteredValues[i]);
                }
            }
            map.put(entry.getKey(), filteredValues);
        }
        return map;
    }

    @Override
    public String getHeader(String name) {
        String rewrittenContentLength = rewrittenContentLength(name);
        if (rewrittenContentLength != null) {
            return rewrittenContentLength;
        }
        return filterHeaderValue(name, super.getHeader(name));
    }

    @Override
    public Enumeration<String> getHeaders(String name) {
        String rewrittenContentLength = rewrittenContentLength(name);
        if (rewrittenContentLength != null) {
            return Collections.enumeration(List.of(rewrittenContentLength));
        }
        Enumeration<String> headers = super.getHeaders(name);
        if (headers == null) {
            return Collections.emptyEnumeration();
        }
        return Collections.enumeration(Collections.list(headers).stream()
                .map(value -> filterHeaderValue(name, value))
                .toList());
    }

    /**
     * Keeps the {@code Content-Length} header consistent with the rewritten body.
     *
     * <p>The body is replaced with its sanitized form, so a header carrying the original length
     * would make callers that trust it read a truncated payload. When the original request had no
     * such header (chunked transfer) the header stays absent.</p>
     *
     * @param name header name being read, may be {@code null}
     * @return the rewritten length as text, or {@code null} when the header must be left untouched
     */
    private String rewrittenContentLength(String name) {
        if (!bodyRewritten || name == null
                || !HttpHeaders.CONTENT_LENGTH.equalsIgnoreCase(name)
                || super.getHeader(HttpHeaders.CONTENT_LENGTH) == null) {
            return null;
        }
        return Integer.toString(cacheRequestBody.length);
    }

    @Override
    public int getContentLength() {
        if (!bodyRewritten) {
            return super.getContentLength();
        }
        return cacheRequestBody.length;
    }

    @Override
    public long getContentLengthLong() {
        if (!bodyRewritten) {
            return super.getContentLengthLong();
        }
        return cacheRequestBody.length;
    }

    private String xssEncode(String input) {
        if (input == null) {
            return null;
        }
        GXHTMLFilter filter = HTML_FILTER.get();
        if (filter == null) {
            filter = new GXHTMLFilter();
            HTML_FILTER.set(filter);
        }
        return filter.filter(input);
    }

    /**
     * Sanitizes one header value only when it actually contains markup characters.
     *
     * <p>Headers are not HTML contexts. Escaping every value rewrites protocol level data such as
     * {@code If-None-Match: "abc"}, {@code Referer} query strings and
     * {@code Content-Disposition: filename="x.pdf"}, which breaks conditional requests, signature
     * checks and download names. Angle brackets are the only characters that can start markup, so
     * values without them are returned unchanged.</p>
     *
     * @param name  header name, may be {@code null}
     * @param value raw header value, may be {@code null}
     * @return original value, or the sanitized value when markup characters are present
     */
    private String filterHeaderValue(String name, String value) {
        if (CharSequenceUtil.isBlank(value) || !shouldFilterHeader(name) || !containsMarkup(value)) {
            return value;
        }
        return xssEncode(value);
    }

    private static boolean containsMarkup(String value) {
        return value.indexOf('<') >= 0 || value.indexOf('>') >= 0;
    }

    private boolean shouldFilterHeader(String name) {
        return name != null && !SKIPPED_HEADERS.contains(name.toLowerCase(Locale.ROOT));
    }

    private static class CachedBodyServletInputStream extends ServletInputStream {
        private final ByteArrayInputStream inputStream;

        private CachedBodyServletInputStream(byte[] body) {
            inputStream = new ByteArrayInputStream(body);
        }

        @Override
        public boolean isFinished() {
            return inputStream.available() == 0;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener readListener) {
            if (readListener == null) {
                return;
            }
            try {
                readListener.onDataAvailable();
                if (isFinished()) {
                    readListener.onAllDataRead();
                }
            } catch (IOException e) {
                readListener.onError(e);
            }
        }

        @Override
        public int read() {
            return inputStream.read();
        }

        @Override
        public int read(byte[] b, int off, int len) {
            return inputStream.read(b, off, len);
        }
    }
}
