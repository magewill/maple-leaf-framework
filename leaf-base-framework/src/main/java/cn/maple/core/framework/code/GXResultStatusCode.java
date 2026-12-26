package cn.maple.core.framework.code;

import cn.hutool.core.lang.Dict;

/**
 * 统一结果状态码契约。
 *
 * <p>{@code code} 沿用框架既有约定：标准 HTTP 状态码（如 {@code 200}/{@code 500}）与
 * {@code 0x500}–{@code 0x590}、{@code 0x600}–{@code 0x670} 等自定义段共存，按常量声明值原样输出，
 * 不做 HTTP 协议语义映射。新增自定义状态码应避开已用值，并在对应枚举 Javadoc 登记段位。</p>
 *
 * <p>{@code msg} 面向调用方/终端展示，应为非空白文本；{@code desc} 等补充说明仅由具体枚举提供，
 * 不属于本接口契约。</p>
 */
public interface GXResultStatusCode {
    /**
     * 状态码。
     *
     * @return 数值状态码
     */
    int getCode();

    /**
     * 状态消息。
     *
     * @return 非空白消息文本
     */
    String getMsg();

    /**
     * 附加到异常 data 中的扩展信息。
     *
     * <p>默认实现每次调用返回一个新的空 {@link Dict}；调用方或实现方修改该返回值不会影响后续调用。
     * 异常构造器通过 {@code data.putAll(resultCode.getExtraData())} 复制内容，常量级共享状态不应依赖
     * 该返回值。</p>
     *
     * @return 新的可变扩展信息字典，默认空
     */
    default Dict getExtraData() {
        return Dict.create();
    }
}
