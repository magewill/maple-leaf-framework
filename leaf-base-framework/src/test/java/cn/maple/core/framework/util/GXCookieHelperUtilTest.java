package cn.maple.core.framework.util;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXCookieHelperUtilTest {

    @Test
    void addCookieWritesHttpOnlyCookieThroughContainer() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        GXCookieHelperUtil.addCookie(response, "example.com", "/app", "sid", "abc", 60, true, true);

        Cookie cookie = response.getCookie("sid");
        assertNotNull(cookie);
        assertEquals("abc", cookie.getValue());
        assertEquals("example.com", cookie.getDomain());
        assertEquals("/app", cookie.getPath());
        assertEquals(60, cookie.getMaxAge());
        assertTrue(cookie.getSecure());
        assertTrue(cookie.isHttpOnly());
    }

    @Test
    void addHttpOnlyCookieSetsHttpOnlyFlagOnCookie() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        Cookie cookie = new Cookie("theme", "dark");
        cookie.setPath("/");

        GXCookieHelperUtil.addHttpOnlyCookie(response, cookie);

        Cookie written = response.getCookie("theme");
        assertNotNull(written);
        assertTrue(written.isHttpOnly());
        assertEquals("/", written.getPath());
        assertEquals("dark", written.getValue());
    }

    @Test
    void addCookieRejectsHeaderInjectionCharacters() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThrows(IllegalArgumentException.class,
                () -> GXCookieHelperUtil.addCookie(response, null, "/", "sid", "a\r\nX-Evil: 1", 60, false, false));
        assertThrows(IllegalArgumentException.class,
                () -> GXCookieHelperUtil.addCookie(response, "bad\n.com", "/", "sid", "abc", 60, false, false));
        assertThrows(IllegalArgumentException.class,
                () -> GXCookieHelperUtil.addCookie(response, null, "/a\r\nb", "sid", "abc", 60, false, false));
        assertEquals(0, response.getCookies().length);
    }

    @Test
    void addHttpOnlyCookieRejectsHeaderInjectionCharacters() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        Cookie cookie = new Cookie("sid", "a\nb");

        assertThrows(IllegalArgumentException.class,
                () -> GXCookieHelperUtil.addHttpOnlyCookie(response, cookie));
        assertEquals(0, response.getCookies().length);
    }

    @Test
    void findCookieByNameReturnsMatchingCookieOrNull() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("a", "1"), new Cookie("b", "2"));

        assertEquals("2", GXCookieHelperUtil.findCookieByName(request, "b").getValue());
        assertNull(GXCookieHelperUtil.findCookieByName(request, "missing"));
        assertNull(GXCookieHelperUtil.findCookieByName(null, "a"));
        assertNull(GXCookieHelperUtil.findCookieByName(request, " "));
    }

    @Test
    void clearCookieByNameOverloadsRespectDomainAndPath() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("sid", "abc"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertTrue(GXCookieHelperUtil.clearCookieByName(request, response, "sid", "example.com", "/app"));

        Cookie cleared = response.getCookie("sid");
        assertNotNull(cleared);
        assertEquals("", cleared.getValue());
        assertEquals(0, cleared.getMaxAge());
        assertEquals("example.com", cleared.getDomain());
        assertEquals("/app", cleared.getPath());
    }

    @Test
    void clearCookieByNameWithoutRequestUsesZeroMaxAge() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        GXCookieHelperUtil.clearCookieByName(response, "sid");

        Cookie cleared = response.getCookie("sid");
        assertNotNull(cleared);
        assertEquals(0, cleared.getMaxAge());
    }

    @Test
    void clearAllCookieHandlesNullArgumentsAndClearsAllCookies() {
        GXCookieHelperUtil.clearAllCookie(null, new MockHttpServletResponse(), "example.com", "/");
        GXCookieHelperUtil.clearAllCookie(new MockHttpServletRequest(), null, "example.com", "/");

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("a", "1"), new Cookie("b", "2"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        GXCookieHelperUtil.clearAllCookie(request, response, "example.com", "/");

        assertNotNull(response.getCookie("a"));
        assertNotNull(response.getCookie("b"));
        assertEquals(0, response.getCookie("a").getMaxAge());
    }

    @Test
    void clearCookieByNameReturnsFalseWhenCookieMissing() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertFalse(GXCookieHelperUtil.clearCookieByName(request, response, "missing", "example.com", "/"));
        assertEquals(0, response.getCookies().length);
    }
}
