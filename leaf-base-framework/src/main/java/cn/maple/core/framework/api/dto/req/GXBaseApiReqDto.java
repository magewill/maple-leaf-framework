package cn.maple.core.framework.api.dto.req;

import cn.maple.core.framework.dto.req.GXBaseReqDto;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * API 请求 DTO 基类，承载跨模块 API 入参对象的公共契约。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class GXBaseApiReqDto extends GXBaseReqDto {
}
