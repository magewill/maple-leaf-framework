package cn.maple.core.framework.util;

import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.core.util.IdUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/**
 * 基于 MDC 的 TraceId 上下文工具。
 *
 * <p>约定：{@link #getTraceId()} 缺失时返回空串，{@link #getNullableTraceId()} 缺失时返回 {@code null}；
 * {@link #setTraceId(String)} 仅在当前不存在时写入，{@link #putTraceId(String)} 覆盖写入；
 * {@link #clearTraceId()} 清空整个 MDC（不仅是 TraceId）。包含控制字符的非法 TraceId 会被忽略并清理当前 TraceId。</p>
 */
public class GXTraceIdContextUtils {
    public static final String TRACE_ID_KEY = "X-B3-TraceId";

    private static final Logger LOG = LoggerFactory.getLogger(GXTraceIdContextUtils.class);

    private GXTraceIdContextUtils() {
        throw new AssertionError("Utility class, cannot be instantiated");
    }

    /**
     * 获取当前 TraceId。
     *
     * @return 当前 TraceId；不存在时返回空串
     */
    public static String getTraceId() {
        String traceId = MDC.get(TRACE_ID_KEY);
        return traceId == null ? "" : traceId;
    }

    /**
     * 在当前 MDC 不存在 TraceId 时写入。
     */
    public static void setTraceId(String traceId) {
        if (isValidTraceId(traceId) && CharSequenceUtil.isBlank(MDC.get(TRACE_ID_KEY))) {
            MDC.put(TRACE_ID_KEY, traceId);
            LOG.debug("Set trace id: thread={}, traceId={}", Thread.currentThread().getName(), traceId);
        }
    }

    /**
     * 获取当前 TraceId，不存在时返回 {@code null}。
     */
    public static String getNullableTraceId() {
        return MDC.get(TRACE_ID_KEY);
    }

    /**
     * 写入 TraceId 到 MDC；{@code null}/空白或包含控制字符的非法值会清除当前 TraceId。
     */
    public static void putTraceId(String traceId) {
        if (!isValidTraceId(traceId)) {
            if (CharSequenceUtil.isNotBlank(traceId)) {
                LOG.warn("Ignore invalid trace id: length={}", traceId.length());
            }
            removeTraceId();
            return;
        }
        MDC.put(TRACE_ID_KEY, traceId);
        LOG.debug("Put trace id: thread={}, traceId={}", Thread.currentThread().getName(), traceId);
    }

    /**
     * 恢复到指定 TraceId；空白或非法值等价于移除当前 TraceId。
     */
    public static void restoreTraceId(String traceId) {
        putTraceId(traceId);
    }

    /**
     * 仅移除当前 TraceId，保留其它 MDC 键。
     */
    public static void removeTraceId() {
        String traceId = MDC.get(TRACE_ID_KEY);
        if (traceId == null) {
            return;
        }
        String threadName = Thread.currentThread().getName();
        LOG.debug("Remove trace id: thread={}, traceId={}", threadName, traceId);
        MDC.remove(TRACE_ID_KEY);
    }

    /**
     * 清空整个 MDC（包含 TraceId 与其它业务键）。
     */
    public static void clearTraceId() {
        MDC.clear();
        LOG.debug("Clear MDC: thread={}", Thread.currentThread().getName());
    }

    /**
     * 生成新的 TraceId；配置了 {@code spring.application.name} 时添加 {@code app:} 前缀。
     *
     * <p>注意：每次生成都会读取一次 Spring Environment 中的 {@code spring.application.name}。</p>
     */
    public static String generateTraceId() {
        String traceId = GXTraceIdGenerator.generateTraceId();
        String appName = GXCommonUtils.getEnvironmentValue("spring.application.name", String.class);
        if (CharSequenceUtil.isNotBlank(appName)) {
            traceId = CharSequenceUtil.format("{}:{}", appName, traceId);
        }
        LOG.debug("Generate trace id: thread={}, traceId={}", Thread.currentThread().getName(), traceId);
        return traceId;
    }

    /**
     * 当前不存在 TraceId 时生成并写入。
     */
    public static void setTraceIdIfAbsent() {
        String currentTraceId = getTraceId();
        if (CharSequenceUtil.isBlank(currentTraceId)) {
            String newTraceId = generateTraceId();
            setTraceId(newTraceId);
        }
    }

    private static boolean isValidTraceId(String traceId) {
        if (CharSequenceUtil.isBlank(traceId)) {
            return false;
        }
        for (int i = 0; i < traceId.length(); i++) {
            final char current = traceId.charAt(i);
            if (Character.isISOControl(current) || current == '\u2028' || current == '\u2029') {
                return false;
            }
        }
        return true;
    }

    private static class GXTraceIdGenerator {
        private GXTraceIdGenerator() {
            throw new AssertionError("Utility class, cannot be instantiated");
        }

        public static String generateTraceId() {
            return IdUtil.fastSimpleUUID();
        }
    }
}
