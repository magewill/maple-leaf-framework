package cn.maple.rocketmq.integration;

import cn.maple.rocketmq.dispatcher.GXCdcDispatchStatistics;
import cn.maple.rocketmq.dispatcher.GXCdcMessageDispatcher;
import cn.maple.rocketmq.dispatcher.impl.GXCdcMessageDispatcherImpl;
import cn.maple.rocketmq.dto.inner.GXCdcEvent;
import cn.maple.rocketmq.dto.inner.GXCdcOperation;
import cn.maple.rocketmq.listener.GXCdcEventListener;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.lang.Dict;
import cn.hutool.json.JSONUtil;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.rocketmq.acl.common.AclClientRPCHook;
import org.apache.rocketmq.acl.common.SessionCredentials;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.common.consumer.ConsumeFromWhere;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Drives real CDC end to end: rows are inserted, updated and deleted in the real MySQL database,
 * Debezium captures the changes and publishes them to the real RocketMQ broker, and the test
 * consumes those messages and runs them through {@link GXCdcMessageDispatcherImpl}.
 *
 * <p>The consumer is started <em>before</em> the row changes, so records published during the test
 * are not missed. Every message is filtered by a per-run {@code username} marker plus the generated
 * row id, so records that were already on the shared topic cannot affect the assertions (the
 * previous version consumed "whatever happened to be on the topic" and failed whenever the broker
 * held no Debezium record).</p>
 *
 * <p>Required environment variables: {@code ROCKETMQ_NAME_SERVER}, {@code ROCKETMQ_ACCESS_KEY},
 * {@code ROCKETMQ_SECRET_KEY}, {@code CDC_DB_URL}, {@code CDC_DB_USERNAME},
 * {@code CDC_DB_PASSWORD}. Optional: {@code ROCKETMQ_CDC_TOPIC} (default
 * {@code debezium-test-user-dev}), {@code CDC_DB_TABLE} (default {@code user}),
 * {@code CDC_TOPIC_WAIT_SECONDS} (default {@code 40}). The class is skipped when any required
 * variable is missing, so no credential is ever committed.</p>
 */
@Tag("integration")
@EnabledIfEnvironmentVariable(named = "ROCKETMQ_NAME_SERVER", matches = ".+")
@EnabledIfEnvironmentVariable(named = "ROCKETMQ_ACCESS_KEY", matches = ".+")
@EnabledIfEnvironmentVariable(named = "ROCKETMQ_SECRET_KEY", matches = ".+")
@EnabledIfEnvironmentVariable(named = "CDC_DB_URL", matches = ".+")
@EnabledIfEnvironmentVariable(named = "CDC_DB_USERNAME", matches = ".+")
@EnabledIfEnvironmentVariable(named = "CDC_DB_PASSWORD", matches = ".+")
class GXRocketMQRealCdcIT {
    private static final String DEFAULT_TOPIC = "debezium-test-user-dev";

    private static final String DEFAULT_TABLE = "user";

    private static final int DEFAULT_WAIT_SECONDS = 40;

    private static final Pattern TABLE_NAME = Pattern.compile("[A-Za-z0-9_$]+");

    // Unique per run: a shared group would inherit another run's offset and could skip this run's rows.
    private static final String CONSUMER_GROUP_PREFIX = "cdc-it-";

    private static final Path EVIDENCE = Path.of("target", "cdc-verify-evidence.txt");

    private static final List<Integer> CREATED_IDS = Collections.synchronizedList(new ArrayList<>());

    @BeforeAll
    static void resetEvidence() throws Exception {
        Files.deleteIfExists(EVIDENCE);
    }

    @AfterAll
    static void cleanUpRows() {
        List<Integer> leftovers = new ArrayList<>(CREATED_IDS);
        CREATED_IDS.clear();
        for (int id : leftovers) {
            try (Connection connection = openConnection();
                 PreparedStatement statement = connection.prepareStatement(
                         "delete from `" + table() + "` where id = ?")) {
                statement.setInt(1, id);
                statement.executeUpdate();
            } catch (Exception e) {
                // Best-effort cleanup; the unique marker keeps leftovers harmless for later runs, but
                // a silent failure would hide accumulating rows in a shared database.
                System.err.println("CDC cleanup failed for id=" + id + ": " + e);
            }
        }
    }

    @Test
    void dispatchesDebeziumEventsProducedByRealRowChanges(TestReporter reporter) throws Exception {
        String topic = System.getenv().getOrDefault("ROCKETMQ_CDC_TOPIC", DEFAULT_TOPIC);
        String marker = "cdc-it-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        List<String> bodies = Collections.synchronizedList(new ArrayList<>());

        // Subscribe before changing rows and start from the first offset: the marker filter discards
        // records left by earlier runs, and a first offset removes the race with queue assignment,
        // which for CONSUME_FROM_LAST_OFFSET happens asynchronously after start() returns and would
        // silently skip a row written before the assignment.
        DefaultMQPushConsumer consumer = newConsumer(topic, marker, bodies);
        int rowId = -1;
        try {
            consumer.start();
            rowId = insertRow(marker);
            CREATED_IDS.add(rowId);
            int id = rowId;

            assertThat(awaitOperation(consumer, bodies, marker, id, "c"))
                    .as("Debezium must publish the INSERT of id=%s (marker=%s) to topic %s within %ss. "
                                    + "Check that the Debezium connector is running and that its topic routing "
                                    + "matches ROCKETMQ_CDC_TOPIC; captured so far=%s",
                            id, marker, topic, waitSeconds(), snapshot(bodies))
                    .isTrue();

            updateRow(id, marker + "-updated");
            assertThat(awaitOperation(consumer, bodies, marker, id, "u"))
                    .as("Debezium must publish the UPDATE of id=%s; captured so far=%s", id, snapshot(bodies))
                    .isTrue();

            deleteRow(id);
            CREATED_IDS.remove(Integer.valueOf(id));
            assertThat(awaitOperation(consumer, bodies, marker, id, "d"))
                    .as("Debezium must publish the DELETE of id=%s; captured so far=%s", id, snapshot(bodies))
                    .isTrue();
        } finally {
            consumer.shutdown();
        }

        RecordingListener listener = new RecordingListener();
        GXCdcDispatchStatistics statistics = newStatistics();
        GXCdcMessageDispatcher dispatcher = newDispatcher(listener, statistics);

        for (String body : bodies) {
            dispatcher.dispatch(body, "user");
        }

        assertThat(bodies.get(0)).contains("\"op\"").contains("\"source\"").contains("\"ts_ms\"");
        assertThat(statistics.parseFailureCount()).isZero();
        assertThat(statistics.unknownOperationCount()).isZero();
        assertThat(listener.operations)
                .as("every consumed record must reach the listener")
                .hasSize(bodies.size());
        assertThat(listener.operations)
                .as("the row lifecycle must reach the listener as CREATE, UPDATE and DELETE")
                .contains(GXCdcOperation.CREATE, GXCdcOperation.UPDATE, GXCdcOperation.DELETE);

        reporter.publishEntry("CDC_VERIFY", "topic=" + topic
                + " rowId=" + rowId
                + " consumed=" + bodies.size()
                + " dispatched=" + listener.operations.size()
                + " opHistogram=" + listener.histogram()
                + " parseFailure=" + statistics.parseFailureCount()
                + " unknownOp=" + statistics.unknownOperationCount());
        reporter.publishEntry("CDC_VERIFY_SAMPLE", abbreviate(bodies.get(0)));

        // Negative paths: a real consumer can also deliver garbage or an unsupported op.
        dispatcher.dispatch("not-json", "user");
        dispatcher.dispatch("{\"op\":\"x\"}", "user");
        assertThat(statistics.parseFailureCount()).isEqualTo(1);
        assertThat(statistics.unknownOperationCount()).isEqualTo(1);
        assertThat(listener.operations).hasSize(bodies.size());

        // Written last: a failed run must not leave an evidence file that looks like a success.
        writeEvidence(topic, rowId, bodies, listener, statistics);
    }

    private void writeEvidence(String topic, int rowId, List<String> bodies, RecordingListener listener,
                               GXCdcDispatchStatistics statistics) throws Exception {
        Map<GXCdcOperation, String> samples = new LinkedHashMap<>();
        for (int i = 0; i < bodies.size(); i++) {
            samples.putIfAbsent(listener.operations.get(i), abbreviate(bodies.get(i)));
        }
        StringBuilder evidence = new StringBuilder()
                .append("status=passed")
                .append(System.lineSeparator()).append("topic=").append(topic)
                .append(System.lineSeparator()).append("rowId=").append(rowId)
                .append(System.lineSeparator()).append("consumed=").append(bodies.size())
                .append(System.lineSeparator()).append("dispatched=").append(listener.operations.size())
                .append(System.lineSeparator()).append("opHistogram=").append(listener.histogram())
                .append(System.lineSeparator()).append("parseFailure=").append(statistics.parseFailureCount())
                .append(System.lineSeparator()).append("unknownOp=").append(statistics.unknownOperationCount());
        samples.forEach((operation, payload) -> evidence.append(System.lineSeparator())
                .append("sample[").append(operation).append("]=").append(payload));
        Files.writeString(EVIDENCE, evidence.toString(), StandardCharsets.UTF_8);
    }

    /**
     * Waits until a record with the expected operation for this run's marker and row id was consumed.
     *
     * <p>A delete record only carries the primary key and the last {@code username} in its
     * {@code before} image, which still contains the marker prefix, so one marker filter covers all
     * three operations. Waiting on the operation itself keeps the assertion honest: three records
     * for the same row would otherwise satisfy a plain count even when the DELETE never arrived.</p>
     */
    private boolean awaitOperation(DefaultMQPushConsumer consumer, List<String> bodies, String marker, int rowId,
                                    String operation) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(waitSeconds());
        while (System.nanoTime() < deadline) {
            if (containsOperation(bodies, marker, rowId, operation)) {
                return true;
            }
            TimeUnit.MILLISECONDS.sleep(200);
        }
        return containsOperation(bodies, marker, rowId, operation);
    }

    private boolean containsOperation(List<String> bodies, String marker, int rowId, String operation) {
        for (String body : snapshot(bodies)) {
            if (matches(body, marker, rowId, operation)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Parses the record instead of matching substrings: {@code contains("\"id\":1")} would also hit
     * {@code "id":12}, and a field-order or whitespace change in the payload would silently stop
     * matching.
     */
    private boolean matches(String body, String marker, int rowId, String operation) {
        try {
            Dict record = JSONUtil.toBean(body, Dict.class);
            if (!operation.equals(record.getStr("op"))) {
                return false;
            }
            Dict after = Convert.convert(Dict.class, record.getObj("after"));
            Dict before = Convert.convert(Dict.class, record.getObj("before"));
            return mentions(after, marker, rowId) || mentions(before, marker, rowId);
        } catch (Exception e) {
            return false;
        }
    }

    private boolean mentions(@Nullable Dict image, String marker, int rowId) {
        if (image == null) {
            return false;
        }
        Integer id = Convert.toInt(image.getObj("id"), null);
        String username = image.getStr("username");
        return id != null && id == rowId && username != null && username.startsWith(marker);
    }

    private List<String> snapshot(List<String> bodies) {
        synchronized (bodies) {
            return new ArrayList<>(bodies);
        }
    }

    private DefaultMQPushConsumer newConsumer(String topic, String marker, List<String> bodies) throws Exception {
        DefaultMQPushConsumer consumer = new DefaultMQPushConsumer(CONSUMER_GROUP_PREFIX + UUID.randomUUID(),
                new AclClientRPCHook(new SessionCredentials(System.getenv("ROCKETMQ_ACCESS_KEY"),
                        System.getenv("ROCKETMQ_SECRET_KEY"))));
        consumer.setNamesrvAddr(System.getenv("ROCKETMQ_NAME_SERVER"));
        consumer.setConsumeFromWhere(ConsumeFromWhere.CONSUME_FROM_FIRST_OFFSET);
        consumer.setConsumeMessageBatchMaxSize(1);
        consumer.subscribe(topic, "*");
        consumer.registerMessageListener((MessageListenerConcurrently) (messages, context) -> {
            for (var message : messages) {
                String body = new String(message.getBody(), StandardCharsets.UTF_8);
                // Keep only this run's records: the marker is a per-run random value, so reading from
                // the first offset cannot pull historical payloads into the assertions.
                if (body.contains(marker)) {
                    bodies.add(body);
                }
            }
            return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
        });
        return consumer;
    }

    private int insertRow(String username) throws Exception {
        try (Connection connection = openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "insert into `" + table() + "`(username) values(?)",
                     Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, username);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                assertThat(keys.next()).as("generated key for the inserted row").isTrue();
                return keys.getInt(1);
            }
        }
    }

    private void updateRow(int id, String username) throws Exception {
        try (Connection connection = openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "update `" + table() + "` set username = ? where id = ?")) {
            statement.setString(1, username);
            statement.setInt(2, id);
            assertThat(statement.executeUpdate()).as("updated rows for id=%s", id).isEqualTo(1);
        }
    }

    private void deleteRow(int id) throws Exception {
        try (Connection connection = openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "delete from `" + table() + "` where id = ?")) {
            statement.setInt(1, id);
            assertThat(statement.executeUpdate()).as("deleted rows for id=%s", id).isEqualTo(1);
        }
    }

    private static Connection openConnection() throws Exception {
        return DriverManager.getConnection(System.getenv("CDC_DB_URL"),
                System.getenv("CDC_DB_USERNAME"), System.getenv("CDC_DB_PASSWORD"));
    }

    private static String table() {
        String configured = System.getenv().getOrDefault("CDC_DB_TABLE", DEFAULT_TABLE);
        if (!TABLE_NAME.matcher(configured).matches()) {
            throw new IllegalStateException("CDC_DB_TABLE must match [A-Za-z0-9_$]+, got: " + configured);
        }
        return configured;
    }

    private static int waitSeconds() {
        String configured = System.getenv("CDC_TOPIC_WAIT_SECONDS");
        if (configured == null || configured.isBlank()) {
            return DEFAULT_WAIT_SECONDS;
        }
        try {
            int seconds = Integer.parseInt(configured.trim());
            if (seconds <= 0) {
                throw new IllegalStateException("CDC_TOPIC_WAIT_SECONDS must be positive, got: " + configured);
            }
            return seconds;
        } catch (NumberFormatException e) {
            throw new IllegalStateException("CDC_TOPIC_WAIT_SECONDS must be an integer, got: " + configured, e);
        }
    }

    private GXCdcDispatchStatistics newStatistics() {
        return new GXCdcDispatchStatistics(new StaticListableBeanFactory().getBeanProvider(MeterRegistry.class));
    }

    private GXCdcMessageDispatcher newDispatcher(RecordingListener listener, GXCdcDispatchStatistics statistics) {
        StaticListableBeanFactory beanFactory = new StaticListableBeanFactory(Map.of("listener", listener));
        MockEnvironment environment = new MockEnvironment()
                .withProperty("maple.framework.cdc.active-status", "enabled");
        return new GXCdcMessageDispatcherImpl(environment,
                beanFactory.getBeanProvider(GXCdcEventListener.class),
                statistics,
                beanFactory.getBeanProvider(RocketMQTemplate.class));
    }

    private String abbreviate(String body) {
        return body.length() <= 600 ? body : body.substring(0, 600) + "...";
    }

    static class RecordingListener implements GXCdcEventListener {
        private final List<GXCdcOperation> operations = Collections.synchronizedList(new ArrayList<>());

        @Override
        public boolean supports(GXCdcEvent event) {
            return "user".equals(event.getBizType());
        }

        @Override
        public void onCreate(GXCdcEvent event) {
            record(GXCdcOperation.CREATE, event);
        }

        @Override
        public void onUpdate(GXCdcEvent event) {
            record(GXCdcOperation.UPDATE, event);
        }

        @Override
        public void onDelete(GXCdcEvent event) {
            record(GXCdcOperation.DELETE, event);
        }

        @Override
        public void onRead(GXCdcEvent event) {
            record(GXCdcOperation.READ, event);
        }

        private void record(GXCdcOperation operation, GXCdcEvent event) {
            operations.add(operation);
        }

        private String histogram() {
            Map<GXCdcOperation, Long> counts = operations.stream()
                    .collect(java.util.stream.Collectors.groupingBy(op -> op, java.util.stream.Collectors.counting()));
            return counts.toString();
        }
    }
}