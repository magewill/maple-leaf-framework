package cn.maple.core.framework.filter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("GXHTMLFilter")
class GXHTMLFilterTest {
    private final GXHTMLFilter filter = new GXHTMLFilter();

    @Test
    @DisplayName("keeps plain text that contains comparison operators")
    void shouldKeepPlainTextWhenInputContainsComparisonOperators() {
        assertEquals("5 &lt; 6 and 7 &gt; 6", filter.filter("5 < 6 and 7 > 6"));
    }

    @Test
    @DisplayName("keeps the tail of plain text that ends with an opening bracket")
    void shouldKeepTailWhenInputEndsWithOpeningBracket() {
        String filtered = filter.filter("a&b<c");

        assertTrue(filtered.startsWith("a&amp;b&lt;c"));
        assertFalse(filtered.contains("<c"));
    }

    @Test
    @DisplayName("encodes double quotes in text nodes")
    void shouldEncodeDoubleQuotesWhenFilteringText() {
        assertEquals("say &quot;hi&quot;", filter.filter("say \"hi\""));
    }

    @Test
    @DisplayName("escapes disallowed tags instead of executing or dropping them")
    void shouldEscapeDisallowedTagWhenFilteringMarkup() {
        String filtered = filter.filter("<script>alert(1)</script>");

        assertEquals("&lt;script&gt;alert(1)&lt;/script&gt;", filtered);
        assertFalse(filtered.contains("<script"));
    }

    @Test
    @DisplayName("keeps whitelisted tags and drops non whitelisted attributes")
    void shouldKeepWhitelistedTagWhenAttributesAreFiltered() {
        assertEquals("<img src=\"x\" />", filter.filter("<img src=x onerror=alert(2)>"));
    }

    @Test
    @DisplayName("neutralizes unsafe protocols in whitelisted link attributes")
    void shouldNeutralizeProtocolWhenLinkUsesJavascriptScheme() {
        assertEquals("<a href=\"#alert(1)\">x</a>", filter.filter("<a href=\"javascript:alert(1)\">x</a>"));
    }
}
