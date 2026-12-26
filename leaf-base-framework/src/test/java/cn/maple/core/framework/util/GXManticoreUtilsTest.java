package cn.maple.core.framework.util;

import cn.maple.core.framework.util.manticore.GXManticoreClient;
import cn.maple.core.framework.util.manticore.GXManticoreUtils;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXManticoreUtilsTest {

    @Test
    void parseJsonReturnsStructuredResultForJsonContentTypeAndBody() {
        String body = "{\"timed_out\":true,\"hits\":{\"total\":2,\"hits\":[{\"_id\":1,\"_score\":1.5,"
                + "\"_source\":{\"title\":\"A\"}}]}}";

        var result = GXManticoreUtils.parseJson("application/json; charset=UTF-8", body);

        assertNotNull(result);
        assertTrue(result.getBool("timedOut"));
        assertEquals(2L, result.getLong("total"));
        List<?> records = (List<?>) result.get("records");
        assertNotNull(records);
        assertEquals(1, records.size());
        Map<?, ?> record = (Map<?, ?>) records.get(0);
        assertEquals("A", record.get("title"));
        assertEquals(1, record.get("_id"));
    }

    @Test
    void parseJsonReturnsNullWhenContentTypeOrBodyIsNotJson() {
        String jsonBody = "{\"hits\":{\"total\":0,\"hits\":[]}}";

        assertNull(GXManticoreUtils.parseJson("text/plain", jsonBody));
        assertNull(GXManticoreUtils.parseJson("application/json", "not json"));
        assertNull(GXManticoreUtils.parseJson("application/json", " "));
        assertNull(GXManticoreUtils.parseJson(null, jsonBody));
        assertNull(GXManticoreUtils.parseJson("application/json", "[1,2]"));
    }

    @Test
    void invalidResponseFormatUsesAsciiMessage() {
        var exception = assertThrows(RuntimeException.class,
                () -> GXManticoreUtils.extractHits("{broken"));

        assertEquals("Invalid Manticore response format", exception.getMessage());
    }

    @Test
    void bulkActionMissingIdUsesAsciiMessage() {
        GXManticoreClient client = new GXManticoreClient("http://127.0.0.1:9306", null, null);

        var exception = assertThrows(IllegalArgumentException.class,
                () -> client.getDocumentOperations().bulkUpdate("articles",
                        List.of(Map.of("title", "A")), "id"));

        assertTrue(exception.getMessage().contains("requires a non-blank id field"));
    }

    @Test
    void interruptedRetryBackoffAbortsImmediately() throws Exception {
        int closedPort;
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        GXManticoreClient client = new GXManticoreClient("http://127.0.0.1:" + closedPort, null, null, 200, 200);
        client.setRetryPolicy(3, 5000);

        Thread.currentThread().interrupt();
        long startNanos = System.nanoTime();
        try {
            var exception = assertThrows(RuntimeException.class,
                    () -> client.post("/search", Map.of("index", "articles")));
            long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

            assertTrue(exception.getMessage().contains("interrupted"), "message=" + exception.getMessage());
            assertTrue(elapsedMillis < 5000, "retry backoff must abort on interrupt, elapsed=" + elapsedMillis);
            assertTrue(Thread.currentThread().isInterrupted(), "interrupt flag must be restored");
        } finally {
            Thread.interrupted();
        }

        GXManticoreClient zeroBackoffClient = new GXManticoreClient("http://127.0.0.1:" + closedPort, null, null, 200, 200);
        zeroBackoffClient.setRetryPolicy(3, 0);
        Thread.currentThread().interrupt();
        try {
            var exception = assertThrows(RuntimeException.class,
                    () -> zeroBackoffClient.post("/search", Map.of("index", "articles")));
            assertTrue(exception.getMessage().contains("interrupted"), "message=" + exception.getMessage());
            assertTrue(Thread.currentThread().isInterrupted(), "interrupt flag must be restored");
        } finally {
            Thread.interrupted();
        }
    }
}
