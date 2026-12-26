package cn.maple.core.framework.util;

import cn.hutool.http.HttpStatus;
import cn.maple.core.framework.code.GXDefaultResultStatusCode;
import cn.maple.core.framework.code.GXResultStatusCode;
import cn.maple.core.framework.exception.GXBusinessException;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 统一响应包装（{@code code}/{@code msg}/{@code data}）。
 *
 * <p>重载选择提示：{@code ok(String)} / {@code error(String)} 接收的是 {@code msg}，
 * 需要返回字符串类型的 {@code data} 时应使用三参数工厂（如 {@code ok(200, "success", data)}）。
 * 泛型 {@code data} 重载与 {@code String} 重载同时存在，传入 {@code null} 字面量时需要显式强转。</p>
 *
 * <p>状态码重载同时接受 {@link GXDefaultResultStatusCode} 与任意 {@link GXResultStatusCode}；
 * {@code resultCode} 为 {@code null} 时按无状态码的默认成功/失败结果回退。</p>
 *
 * <p>错误响应安全约束：{@link #error(int, Throwable)} 仅透传 {@link GXBusinessException} 的业务消息与 data，
 * 其他异常不再回显 {@code getMessage()}，避免内部异常细节进入响应。</p>
 */
@Data
public class GXResultUtils<T> implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    private static final String FAIL_MSG = "fail";

    private static final String SUCCESS_MSG = "success";

    private static final int SUCCESS_CODE = HttpStatus.HTTP_OK;

    private static final int FAIL_CODE = HttpStatus.HTTP_INTERNAL_ERROR;

    private int code = SUCCESS_CODE;

    private String msg = SUCCESS_MSG;

    private T data = null;

    public static <T> GXResultUtils<T> ok(GXResultStatusCode resultCode) {
        if (resultCode == null) {
            return ok();
        }
        return ok(resultCode.getCode(), resultCode.getMsg());
    }

    public static <T> GXResultUtils<T> ok(GXResultStatusCode resultCode, T data) {
        if (resultCode == null) {
            return ok(data);
        }
        return ok(resultCode.getCode(), resultCode.getMsg(), data);
    }

    public static <T> GXResultUtils<T> ok(GXDefaultResultStatusCode resultCode) {
        return ok((GXResultStatusCode) resultCode);
    }

    public static <T> GXResultUtils<T> ok(GXDefaultResultStatusCode resultCode, T data) {
        return ok((GXResultStatusCode) resultCode, data);
    }

    public static <T> GXResultUtils<T> ok(String msg) {
        return ok(SUCCESS_CODE, msg, null);
    }

    public static <T> GXResultUtils<T> ok(int code, String msg) {
        return ok(code, msg, null);
    }

    public static <T> GXResultUtils<T> ok(int code) {
        return ok(code, SUCCESS_MSG, null);
    }

    public static <T> GXResultUtils<T> ok(T data) {
        return ok(SUCCESS_CODE, SUCCESS_MSG, data);
    }

    public static <T> GXResultUtils<T> ok(String msg, T data) {
        return ok(SUCCESS_CODE, msg, data);
    }

    public static <T> GXResultUtils<T> ok(int code, String msg, T data) {
        GXResultUtils<T> r = new GXResultUtils<>();
        r.setCode(code);
        r.setMsg(msg);
        r.setData(data);
        return r;
    }

    public static <T> GXResultUtils<T> ok() {
        return new GXResultUtils<>();
    }

    public static <T> GXResultUtils<T> error() {
        return error(FAIL_CODE, "未知异常，请联系管理员");
    }

    public static <T> GXResultUtils<T> error(T data) {
        return error(FAIL_CODE, FAIL_MSG, data);
    }

    @SuppressWarnings("unchecked")
    public static <T> GXResultUtils<T> error(int code, Throwable throwable) {
        if (throwable == null) {
            return error(code);
        }
        if (throwable instanceof GXBusinessException businessException) {
            return (GXResultUtils<T>) error(code, businessException.getMsg(), businessException.getData());
        }
        return error(code);
    }

    @SuppressWarnings("unchecked")
    public static <T> GXResultUtils<T> error(GXBusinessException e) {
        if (e == null) {
            return error();
        }
        return (GXResultUtils<T>) error(e.getCode(), e.getMsg(), e.getData());
    }

    public static <T> GXResultUtils<T> error(String msg) {
        return error(FAIL_CODE, msg);
    }

    public static <T> GXResultUtils<T> error(int code) {
        return error(code, FAIL_MSG, null);
    }

    public static <T> GXResultUtils<T> error(int code, String msg) {
        return error(code, msg, null);
    }

    public static <T> GXResultUtils<T> error(GXResultStatusCode resultCode) {
        if (resultCode == null) {
            return error();
        }
        return error(resultCode.getCode(), resultCode.getMsg());
    }

    public static <T> GXResultUtils<T> error(GXResultStatusCode resultCode, T data) {
        if (resultCode == null) {
            return error(data);
        }
        return error(resultCode.getCode(), resultCode.getMsg(), data);
    }

    public static <T> GXResultUtils<T> error(GXDefaultResultStatusCode resultCode) {
        return error((GXResultStatusCode) resultCode);
    }

    public static <T> GXResultUtils<T> error(GXDefaultResultStatusCode resultCode, T data) {
        return error((GXResultStatusCode) resultCode, data);
    }

    public static <T> GXResultUtils<T> error(int code, String msg, T data) {
        GXResultUtils<T> r = new GXResultUtils<>();
        r.setCode(code);
        r.setMsg(msg);
        r.setData(data);
        return r;
    }
}
