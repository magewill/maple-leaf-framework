package cn.maple.core.framework.util;

import cn.maple.core.framework.exception.GXConvertException;
import cn.maple.core.framework.util.cglib.GXBeanCopierCache;
import cn.maple.core.framework.util.cglib.GXCglibUtils;
import org.junit.jupiter.api.Test;
import org.springframework.cglib.core.Converter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXCglibUtilsTest {

    @Test
    void copyCreatesNewInstanceAndCopiesMatchingProperties() {
        Source source = new Source();
        source.setId(7L);
        source.setName("maple");

        Target target = GXCglibUtils.copy(source, Target.class);

        assertEquals(7L, target.getId());
        assertEquals("maple", target.getName());
    }

    @Test
    void copyListSkipsNullElementsAndKeepsMutableList() {
        List<Source> sources = new ArrayList<>();
        sources.add(source(1L, "a"));
        sources.add(null);
        sources.add(source(2L, "b"));

        List<Target> targets = GXCglibUtils.copyList(sources, Target::new);

        assertEquals(2, targets.size());
        assertEquals("a", targets.get(0).getName());
        assertEquals("b", targets.get(1).getName());
        List<Target> empty = GXCglibUtils.copyList(List.of(), Target::new);
        assertTrue(empty.isEmpty());
        empty.add(new Target());
    }

    @Test
    void fillBeanAndToBeanConvertValues() {
        Map<String, Object> data = Map.of("id", "9", "name", "converted");

        Target target = GXCglibUtils.toBean(data, Target.class);

        assertEquals(9L, target.getId());
        assertEquals("converted", target.getName());
    }

    @Test
    void copyToAbstractTargetThrowsConvertException() {
        Source source = source(1L, "a");

        assertThrows(GXConvertException.class, () -> GXCglibUtils.copy(source, AbstractTarget.class));
    }

    @Test
    void beanCopierCacheReusesCopierPerTypePairAndConverterMode() {
        var withoutConverter = GXBeanCopierCache.INSTANCE.get(Source.class, Target.class, false);
        var withoutConverterAgain = GXBeanCopierCache.INSTANCE.get(Source.class, Target.class, (Converter) null);
        var withConverter = GXBeanCopierCache.INSTANCE.get(Source.class, Target.class, true);

        assertSame(withoutConverter, withoutConverterAgain);
        assertSame(withConverter, GXBeanCopierCache.INSTANCE.get(Source.class, Target.class,
                (Converter) (o, c, ctx) -> o));
        assertTrue(GXBeanCopierCache.INSTANCE.size(Source.class) >= 2);
        assertThrows(NullPointerException.class, () -> GXBeanCopierCache.INSTANCE.get(null, Target.class, false));
    }

    private static Source source(long id, String name) {
        Source source = new Source();
        source.setId(id);
        source.setName(name);
        return source;
    }

    public static class Source {
        private Long id;
        private String name;

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    public static class Target {
        private Long id;
        private String name;

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    public abstract static class AbstractTarget {
        private Long id;

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }
    }
}
