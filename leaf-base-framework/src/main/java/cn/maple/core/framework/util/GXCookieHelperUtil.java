package cn.maple.core.framework.util;

import cn.hutool.core.text.CharSequenceUtil;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class GXCookieHelperUtil {
    public static final int CLEAR_BROWSER_IS_CLOSED = -1;

    public static final int CLEAR_IMMEDIATELY_REMOVE = 0;

    private GXCookieHelperUtil() {
    }

    public static void authJSESSIONID(HttpServletRequest request, String value) {
        if (request == null) {
            log.warn("Cannot authenticate JSESSIONID: request is null");
            return;
        }
        if (CharSequenceUtil.isEmpty(value)) {
            log.warn("Cannot authenticate JSESSIONID: value is empty");
            return;
        }
        request.getSession().invalidate();
        request.getSession().setAttribute("MAPLE-" + value, true);
    }

    public static Cookie findCookieByName(HttpServletRequest request, String cookieName) {
        if (request == null) {
            log.warn("Cannot find cookie: request is null");
            return null;
        }
        if (CharSequenceUtil.isEmpty(cookieName)) {
            log.warn("Cannot find cookie: cookieName is empty");
            return null;
        }

        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }

        for (Cookie cookie : cookies) {
            if (cookie != null && cookieName.equals(cookie.getName())) {
                return cookie;
            }
        }
        return null;
    }

    /**
     * 按名称清理 Cookie。未指定 domain/path 时仅对未限定 domain/path（或路径与当前请求匹配）的 Cookie 生效；
     * 写入时使用了自定义 path/domain 的 Cookie 请使用带 domain/path 的重载。
     */
    public static void clearCookieByName(HttpServletResponse response, String cookieName) {
        if (response == null) {
            log.warn("Cannot clear cookie: response is null");
            return;
        }
        if (CharSequenceUtil.isEmpty(cookieName)) {
            log.warn("Cannot clear cookie: cookieName is empty");
            return;
        }
        validateNoHeaderInjection(cookieName, "Cookie name");
        Cookie cookie = new Cookie(cookieName, "");
        cookie.setMaxAge(CLEAR_IMMEDIATELY_REMOVE);
        response.addCookie(cookie);
    }

    public static void clearAllCookie(HttpServletRequest request, HttpServletResponse response, String domain,
                                      String path) {
        if (request == null || response == null) {
            log.warn("Cannot clear cookies: request or response is null");
            return;
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            log.debug("No cookies found in request");
            return;
        }
        for (Cookie cookie : cookies) {
            if (cookie == null) {
                continue;
            }
            clearCookie(response, cookie.getName(), domain, path);
        }
        log.debug("clearAllCookie in domain {}", domain);
    }

    public static boolean clearCookieByName(HttpServletRequest request, HttpServletResponse response, String cookieName, String domain, String path) {
        if (request == null || response == null) {
            log.warn("Cannot clear cookie: request or response is null");
            return false;
        }
        if (CharSequenceUtil.isEmpty(cookieName)) {
            log.warn("Cannot clear cookie: cookieName is empty");
            return false;
        }
        boolean result = false;
        Cookie ck = findCookieByName(request, cookieName);
        if (ck != null) {
            result = clearCookie(response, cookieName, domain, path);
        }
        return result;
    }

    private static boolean clearCookie(HttpServletResponse response, String cookieName, String domain, String path) {
        boolean result = false;
        try {
            validateNoHeaderInjection(cookieName, "Cookie name");
            validateNoHeaderInjection(domain, "Cookie domain");
            validateNoHeaderInjection(path, "Cookie path");
            Cookie cookie = new Cookie(cookieName, "");
            cookie.setMaxAge(CLEAR_IMMEDIATELY_REMOVE);
            if (CharSequenceUtil.isNotEmpty(domain)) {
                cookie.setDomain(domain);
            }
            cookie.setPath(path);
            response.addCookie(cookie);
            log.debug("clear cookie {}", cookieName);
            result = true;
        } catch (Exception e) {
            log.error("clear cookie {} is exception!", cookieName, e);
        }
        return result;
    }

    public static void addCookie(HttpServletResponse response, String domain, String path, String name, String value, int maxAge, boolean httpOnly, boolean secured) {
        if (response == null) {
            log.warn("Cannot add cookie: response is null");
            return;
        }
        if (CharSequenceUtil.isEmpty(name)) {
            log.warn("Cannot add cookie: name is empty");
            return;
        }
        if (path == null) {
            log.warn("Cannot add cookie: path is null");
            return;
        }
        validateNoHeaderInjection(name, "Cookie name");
        validateNoHeaderInjection(value, "Cookie value");
        validateNoHeaderInjection(domain, "Cookie domain");
        validateNoHeaderInjection(path, "Cookie path");

        Cookie cookie = new Cookie(name, value != null ? value : "");
        if (CharSequenceUtil.isNotEmpty(domain)) {
            cookie.setDomain(domain);
        }
        cookie.setPath(path);
        cookie.setMaxAge(maxAge);

        if (secured) {
            cookie.setSecure(true);
        }

        if (httpOnly) {
            addHttpOnlyCookie(response, cookie);
        } else {
            response.addCookie(cookie);
        }
    }

    /**
     * 下发 HttpOnly Cookie。通过容器 {@code addCookie} 输出，由容器负责属性编码与值校验，避免手工拼接响应头。
     */
    public static void addHttpOnlyCookie(HttpServletResponse response, Cookie cookie) {
        if (cookie == null || response == null) {
            log.warn("Cannot add HttpOnly cookie: cookie or response is null");
            return;
        }
        validateNoHeaderInjection(cookie.getName(), "Cookie name");
        validateNoHeaderInjection(cookie.getValue(), "Cookie value");
        validateNoHeaderInjection(cookie.getDomain(), "Cookie domain");
        validateNoHeaderInjection(cookie.getPath(), "Cookie path");
        cookie.setHttpOnly(true);
        response.addCookie(cookie);
    }

    private static void validateNoHeaderInjection(String value, String fieldName) {
        if (value == null) {
            return;
        }
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (current == '\r' || current == '\n' || current == 0) {
                throw new IllegalArgumentException(fieldName + " must not contain control characters");
            }
        }
    }
}
