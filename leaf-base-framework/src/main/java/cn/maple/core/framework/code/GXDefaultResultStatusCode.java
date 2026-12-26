package cn.maple.core.framework.code;

import cn.hutool.http.HttpStatus;
import lombok.Getter;

/**
 * 框架默认结果状态码。
 *
 * <p>段位约定：标准 HTTP 状态码 {@code 200}（成功及其别名）、{@code 500}（内部错误）；
 * 自定义错误段 {@code 0x500}–{@code 0x590}、{@code 0x600}–{@code 0x670} 与
 * {@code 0x1000}（通用业务错误）。新增自定义码须避开已用值并更新本说明。</p>
 *
 * <p>{@link #OK} 与 {@link #SMS_SEND_SUCCESS} 均为 200 成功码；失败场景不得复用 200，
 * 否则调用方按 code 判断成败时会误判。</p>
 *
 * <p>短信、验证码、账号等业务域状态码属于历史遗留契约，为兼容下游保持不删不改；后续业务码应放到
 * 对应扩展模块，不再向本枚举追加具体业务常量。</p>
 */
@Getter
public enum GXDefaultResultStatusCode implements GXResultStatusCode {
    OK(HttpStatus.HTTP_OK, "操作成功"),

    /** 与 {@link #OK} 同为 200 成功码。 */
    SMS_SEND_SUCCESS(HttpStatus.HTTP_OK, "短信发送成功"),

    /**
     * 短信发送失败。历史实现误用 HTTP 200 导致失败与成功同码，现固定为独立错误码 {@code 0x590}。
     */
    SMS_SEND_FAILURE(0x590, "短信发送失败"),

    INTERNAL_SYSTEM_ERROR(HttpStatus.HTTP_INTERNAL_ERROR, "内部系统错误"),

    INPUT_TOO_SHORT(0x500, "输入为空,或者输入字数不够!"),

    DATA_NOT_FOUND(0x510, "数据对象不存在"),

    SMS_CAPTCHA_ERROR(0x520, "短信验证码错误"),

    GRAPH_CAPTCHA_ERROR(0x530, "图形验证码错误"),

    WRONG_PHONE(0x540, "手机号有误"),

    NEED_PERMISSION(0x550, "权限不足"),

    LOGIN_ERROR(0x560, "登录错误,账号或者密码错误!"),

    STATUS_ERROR(0x570, "当前状态不正确"),

    NEED_GRAPH_CAPTCHA(0x580, "请传递图形验证码"),

    USER_NAME_EXIST(0x600, "用户名已存在"),

    PARAMETER_VALIDATION_ERROR(0x610, "参数验证错误"),

    /** 常量名中的 {@code EXIT} 为历史拼写，保持公共契约兼容不改名。 */
    TOKEN_TIMEOUT_EXIT(0x620, "登录信息已过期,请重新登录"),

    FILE_ERROR(0x630, "不正确的文件格式"),

    PARSE_REQUEST_JSON_ERROR(0x640, "解析请求的JSON参数出错"),

    REQUEST_JSON_NOT_BODY(0x650, "请求的JSON参数出错为空"),

    ACCOUNT_FREEZE(0x660, "账号被冻结"),

    USER_NOT_EXISTS(0x670, "用户不存在"),

    COMMON_ERROR(0x1000, "业务处理错误");

    private final String msg;

    private final int code;

    GXDefaultResultStatusCode(int code, String msg) {
        this.code = code;
        this.msg = msg;
    }
}
