package cn.maple.core.framework.filter;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("GXXssHttpServletRequestWrapper")
class GXXssHttpServletRequestWrapperTest {

    @Test
    @DisplayName("filters parameter values")
    void testParameterXssFiltering() throws IOException {
        HttpServletRequest request = jsonRequest("");
        when(request.getParameter("test")).thenReturn("<script>alert(1)</script>");

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertEquals("&lt;script&gt;alert(1)&lt;/script&gt;", wrapper.getParameter("test"));
    }

    @Test
    @DisplayName("keeps plain text and only escapes markup metacharacters")
    void testPlainTextIsPreservedWhenFilteringParameters() throws IOException {
        HttpServletRequest request = jsonRequest("");
        when(request.getParameter("expr")).thenReturn("5 < 6 and 7 > 6");
        when(request.getParameter("quote")).thenReturn("say \"hi\"");

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertEquals("5 &lt; 6 and 7 &gt; 6", wrapper.getParameter("expr"));
        assertEquals("say &quot;hi&quot;", wrapper.getParameter("quote"));
    }

    @Test
    @DisplayName("does not encode parameter names before lookup")
    void testParameterNameIsNotEncodedBeforeLookup() throws IOException {
        HttpServletRequest request = jsonRequest("");
        when(request.getParameter("<script>test</script>")).thenReturn("value");

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertEquals("value", wrapper.getParameter("<script>test</script>"));
    }

    @Test
    @DisplayName("filters parameter arrays without mutating the source array")
    void testParameterValuesXssFiltering() throws IOException {
        HttpServletRequest request = jsonRequest("");
        String[] values = {"<script>alert(1)</script>", "normal text", null};
        when(request.getParameterValues("test")).thenReturn(values);

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertArrayEquals(new String[]{"&lt;script&gt;alert(1)&lt;/script&gt;", "normal text", null}, wrapper.getParameterValues("test"));
        assertArrayEquals(new String[]{"<script>alert(1)</script>", "normal text", null}, values);
    }

    @Test
    @DisplayName("filters parameter map values without mutating the source map")
    void testParameterMapXssFiltering() throws IOException {
        HttpServletRequest request = jsonRequest("");
        Map<String, String[]> parameterMap = new HashMap<>();
        parameterMap.put("param1", new String[]{"<script>alert(1)</script>", "normal text"});
        when(request.getParameterMap()).thenReturn(parameterMap);

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertArrayEquals(new String[]{"&lt;script&gt;alert(1)&lt;/script&gt;", "normal text"}, wrapper.getParameterMap().get("param1"));
        assertArrayEquals(new String[]{"<script>alert(1)</script>", "normal text"}, parameterMap.get("param1"));
    }

    @Test
    @DisplayName("preserves null parameter arrays in the parameter map")
    void testParameterMapPreservesNullValues() throws IOException {
        HttpServletRequest request = jsonRequest("");
        Map<String, String[]> parameterMap = new HashMap<>();
        parameterMap.put("param1", null);
        when(request.getParameterMap()).thenReturn(parameterMap);

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertTrue(wrapper.getParameterMap().containsKey("param1"));
        assertNull(wrapper.getParameterMap().get("param1"));
    }

    @Test
    @DisplayName("filters header values")
    void testHeaderXssFiltering() throws IOException {
        HttpServletRequest request = jsonRequest("");
        when(request.getHeader("User-Agent")).thenReturn("<script>alert('XSS')</script>");

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertEquals("&lt;script&gt;alert('XSS')&lt;/script&gt;", wrapper.getHeader("User-Agent"));
    }

    @Test
    @DisplayName("does not filter protocol and auth headers")
    void testProtocolHeadersAreNotFiltered() throws IOException {
        HttpServletRequest request = jsonRequest("");
        when(request.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn("Bearer <token>");
        when(request.getHeader(HttpHeaders.CONTENT_TYPE)).thenReturn(MediaType.APPLICATION_JSON_VALUE);

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertEquals("Bearer <token>", wrapper.getHeader(HttpHeaders.AUTHORIZATION));
        assertEquals(MediaType.APPLICATION_JSON_VALUE, wrapper.getHeader(HttpHeaders.CONTENT_TYPE));
    }

    @Test
    @DisplayName("keeps header values that carry no markup unchanged")
    void testHeadersWithoutMarkupAreNotEscaped() throws IOException {
        HttpServletRequest request = jsonRequest("");
        when(request.getHeader("If-None-Match")).thenReturn("\"abc123\"");
        when(request.getHeader("Referer")).thenReturn("https://host/path?a=1&b=2");
        when(request.getHeader(HttpHeaders.CONTENT_DISPOSITION)).thenReturn("attachment; filename=\"report.pdf\"");

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertEquals("\"abc123\"", wrapper.getHeader("If-None-Match"));
        assertEquals("https://host/path?a=1&b=2", wrapper.getHeader("Referer"));
        assertEquals("attachment; filename=\"report.pdf\"", wrapper.getHeader(HttpHeaders.CONTENT_DISPOSITION));
    }

    @Test
    @DisplayName("does not encode header names before lookup")
    void testHeaderNameIsNotEncodedBeforeLookup() throws IOException {
        HttpServletRequest request = jsonRequest("");
        when(request.getHeader("<script>User-Agent</script>")).thenReturn("value");

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertEquals("value", wrapper.getHeader("<script>User-Agent</script>"));
    }

    @Test
    @DisplayName("filters JSON body once and serves cached bytes repeatedly")
    void testJsonBodyXssFiltering() throws IOException {
        String jsonWithXss = "{\"name\":\"<script>alert(1)</script>\",\"desc\":\"<img src=x onerror=alert(2)>\"}";
        String expectedJson = "{\"name\":\"&lt;script&gt;alert(1)&lt;/script&gt;\",\"desc\":\"<img src=\\\"x\\\" />\"}";
        HttpServletRequest request = jsonRequest(jsonWithXss);

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertEquals(expectedJson, readInputStream(wrapper.getInputStream()));
        assertEquals(expectedJson, readInputStream(wrapper.getInputStream()));
        verify(request, times(1)).getInputStream();
        assertEquals(expectedJson.getBytes(StandardCharsets.UTF_8).length, wrapper.getContentLengthLong());
        assertEquals(expectedJson.getBytes(StandardCharsets.UTF_8).length, wrapper.getContentLength());
    }

    @Test
    @DisplayName("keeps JSON body text that only contains comparison operators")
    void testJsonBodyPlainTextIsPreserved() throws IOException {
        String json = "{\"expr\":\"5 < 6 and 7 > 6\"}";
        HttpServletRequest request = jsonRequest(json);

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertEquals("{\"expr\":\"5 &lt; 6 and 7 &gt; 6\"}", readInputStream(wrapper.getInputStream()));
    }

    @Test
    @DisplayName("passes malformed JSON bodies through unchanged")
    void testMalformedJsonBodyIsPassedThrough() throws IOException {
        String malformed = "{\"a\":\"x\",}";
        HttpServletRequest request = jsonRequest(malformed);

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertEquals(malformed, readInputStream(wrapper.getInputStream()));
    }

    @Test
    @DisplayName("keeps the Content-Length header consistent with the rewritten body")
    void testContentLengthHeaderMatchesRewrittenBody() throws IOException {
        String json = "{\"note\":\"a&b<c\"}";
        HttpServletRequest request = jsonRequest(json);
        when(request.getHeader(HttpHeaders.CONTENT_LENGTH))
                .thenReturn(String.valueOf(json.getBytes(StandardCharsets.UTF_8).length));

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        String headerValue = wrapper.getHeader(HttpHeaders.CONTENT_LENGTH);
        assertEquals(String.valueOf(wrapper.getContentLength()), headerValue);
        assertTrue(wrapper.getContentLength() > json.length());
    }

    @Test
    @DisplayName("does not add a Content-Length header when the request had none")
    void testContentLengthHeaderStaysAbsentWhenOriginalRequestHasNone() throws IOException {
        HttpServletRequest request = jsonRequest("{\"a\":\"b\"}");

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertNull(wrapper.getHeader(HttpHeaders.CONTENT_LENGTH));
    }

    @Test
    @DisplayName("does not buffer JSON bodies above the sanitizing threshold")
    void testLargeJsonBodyIsPassedThroughWithoutBuffering() throws IOException {
        byte[] largeBody = new byte[2 * 1024 * 1024 + 1];
        HttpServletRequest request = mock(HttpServletRequest.class);
        ServletInputStream originalStream = createServletInputStream(largeBody);
        when(request.getHeader(HttpHeaders.CONTENT_TYPE)).thenReturn(MediaType.APPLICATION_JSON_VALUE);
        when(request.getContentLengthLong()).thenReturn((long) largeBody.length);
        when(request.getContentLength()).thenReturn(largeBody.length);
        when(request.getInputStream()).thenReturn(originalStream);

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertSame(originalStream, wrapper.getInputStream());
        assertEquals(largeBody.length, wrapper.getContentLength());
        assertFalse(originalStream.isFinished());
    }

    @Test
    @DisplayName("limits JSON body even when Content-Length is absent")
    void testJsonBodyWithoutContentLengthIsLimitedWhileReading() throws IOException {
        byte[] oversizedBody = new byte[50 * 1024 * 1024 + 1];
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(HttpHeaders.CONTENT_TYPE)).thenReturn(MediaType.APPLICATION_JSON_VALUE);
        when(request.getContentLengthLong()).thenReturn(-1L);
        when(request.getInputStream()).thenReturn(createServletInputStream(oversizedBody));

        assertThrows(IllegalArgumentException.class, () -> new GXXssHttpServletRequestWrapper(request));
    }

    @Test
    @DisplayName("rejects JSON body when Content-Length exceeds the limit")
    void testJsonBodyContentLengthIsCheckedBeforeReading() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(HttpHeaders.CONTENT_TYPE)).thenReturn(MediaType.APPLICATION_JSON_VALUE);
        when(request.getContentLengthLong()).thenReturn(50 * 1024 * 1024 + 1L);

        assertThrows(IllegalArgumentException.class, () -> new GXXssHttpServletRequestWrapper(request));
    }

    @Test
    @DisplayName("does not consume non JSON body")
    void testNonJsonBodyNoFiltering() throws IOException {
        String bodyWithXss = "<script>alert(1)</script>";
        HttpServletRequest request = mock(HttpServletRequest.class);
        ServletInputStream originalStream = createServletInputStream(bodyWithXss);
        when(request.getHeader(HttpHeaders.CONTENT_TYPE)).thenReturn(MediaType.TEXT_PLAIN_VALUE);
        when(request.getInputStream()).thenReturn(originalStream);

        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertSame(originalStream, wrapper.getInputStream());
        verify(request, times(1)).getInputStream();
    }

    @Test
    @DisplayName("returns original request from wrapper")
    void testGetOrgRequest() throws IOException {
        HttpServletRequest request = jsonRequest("");
        GXXssHttpServletRequestWrapper wrapper = new GXXssHttpServletRequestWrapper(request);

        assertEquals(request, wrapper.getOrgRequest());
        assertEquals(request, GXXssHttpServletRequestWrapper.getOrgRequest(wrapper));
        assertEquals(request, GXXssHttpServletRequestWrapper.getOrgRequest(request));
    }

    private HttpServletRequest jsonRequest(String body) throws IOException {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(HttpHeaders.CONTENT_TYPE)).thenReturn(MediaType.APPLICATION_JSON_VALUE);
        when(request.getContentLengthLong()).thenReturn((long) body.getBytes(StandardCharsets.UTF_8).length);
        when(request.getInputStream()).thenReturn(createServletInputStream(body));
        return request;
    }

    private ServletInputStream createServletInputStream(String content) {
        return createServletInputStream(content.getBytes(StandardCharsets.UTF_8));
    }

    private ServletInputStream createServletInputStream(byte[] content) {
        ByteArrayInputStream inputStream = new ByteArrayInputStream(content);

        return new ServletInputStream() {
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
                // Test stream is synchronous.
            }

            @Override
            public int read() {
                return inputStream.read();
            }

            @Override
            public int read(byte[] b, int off, int len) {
                return inputStream.read(b, off, len);
            }
        };
    }

    private String readInputStream(ServletInputStream inputStream) throws IOException {
        StringBuilder stringBuilder = new StringBuilder();
        byte[] buffer = new byte[1024];
        int bytesRead;

        while ((bytesRead = inputStream.read(buffer)) != -1) {
            stringBuilder.append(new String(buffer, 0, bytesRead, StandardCharsets.UTF_8));
        }

        return stringBuilder.toString();
    }
}
