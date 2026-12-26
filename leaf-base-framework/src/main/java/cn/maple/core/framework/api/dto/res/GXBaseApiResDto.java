package cn.maple.core.framework.api.dto.res;

import cn.maple.core.framework.dto.res.GXBaseResDto;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * API 响应 DTO 基类，承载跨模块 API 出参对象的公共契约（含容器 Bean 获取辅助方法）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class GXBaseApiResDto extends GXBaseResDto {
}
