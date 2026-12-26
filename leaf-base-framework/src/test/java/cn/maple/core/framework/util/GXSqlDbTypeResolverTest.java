package cn.maple.core.framework.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GXSqlDbTypeResolverTest {

    @Test
    void normalizeDbTypeTrimsAndLowercases() {
        assertEquals("mysql", GXSqlDbTypeResolver.normalizeDbType("  MySQL  "));
        assertEquals("postgresql", GXSqlDbTypeResolver.normalizeDbType("PostgreSQL"));
        assertEquals("mysql", GXSqlDbTypeResolver.normalizeDbType(null));
        assertEquals("mysql", GXSqlDbTypeResolver.normalizeDbType("   "));
    }

    @Test
    void resolveDbTypeNormalizesSystemPropertyValue() {
        String original = System.getProperty(GXSqlDbTypeResolver.DB_TYPE_PROPERTY_KEY);
        try {
            System.setProperty(GXSqlDbTypeResolver.DB_TYPE_PROPERTY_KEY, " PostgreSQL ");
            assertEquals("postgresql", GXSqlDbTypeResolver.resolveDbType());
        } finally {
            if (original == null) {
                System.clearProperty(GXSqlDbTypeResolver.DB_TYPE_PROPERTY_KEY);
            } else {
                System.setProperty(GXSqlDbTypeResolver.DB_TYPE_PROPERTY_KEY, original);
            }
        }
    }
}
