package cn.maple.core.framework.ddd.publisher;

import cn.maple.core.framework.exception.GXBusinessException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GXDomainEventPublisherTest {
    @Test
    void shouldThrowAsciiBusinessExceptionWhenDefaultPublishUsed() {
        GXDomainEventPublisher publisher = new GXDomainEventPublisher() {
        };

        GXBusinessException exception = assertThrows(GXBusinessException.class, () -> publisher.publish(new Object()));

        assertEquals("Please implement publish", exception.getMessage());
        assertEquals(500, exception.getCode());
    }

    @Test
    void shouldDeliverEventWhenPublishOverridden() {
        List<Object> events = new ArrayList<>();
        GXDomainEventPublisher publisher = new GXDomainEventPublisher() {
            @Override
            public void publish(Object event) {
                events.add(event);
            }
        };
        Object event = new Object();

        publisher.publish(event);

        assertEquals(1, events.size());
        assertSame(event, events.getFirst());
    }
}
