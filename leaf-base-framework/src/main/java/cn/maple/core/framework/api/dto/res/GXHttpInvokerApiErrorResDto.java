package cn.maple.core.framework.api.dto.res;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.jspecify.annotations.Nullable;

/**
 * HTTP 调用方认证失败响应 DTO，由 {@code GXExceptionHandler} 在 WebClient/Feign Token 异常时构造。
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class GXHttpInvokerApiErrorResDto extends GXBaseApiResDto {
    /**
     * 错误发生时间（格式化文本）
     */
    private @Nullable String timestamp;

    /**
     * HTTP 状态码
     */
    private int status;

    /**
     * 业务错误码
     */
    private int code;

    /**
     * 错误消息
     */
    private @Nullable String message;

    /**
     * 触发错误的请求路径
     */
    private @Nullable String path;
}
