package cn.maple.core.framework.constant;

/**
 * 框架通用常量：分页默认值、数字校验正则、运行环境标识、数据源连接串解密参数与请求头/属性名。
 */
public class GXCommonConstant {
    /** 默认页码，从 1 开始。 */
    public static final int DEFAULT_CURRENT_PAGE = 1;

    /** 默认每页条数。 */
    public static final int DEFAULT_PAGE_SIZE = 20;

    /** 分页大小上限；超过时回退默认每页条数，部分查询（如 ES）也用作未传 pageSize 时的默认值。 */
    public static final int DEFAULT_MAX_PAGE_SIZE = 10000;

    /** 数字校验正则，匹配非 0 开头且至少包含一个非零数字的整数或小数（不匹配 0 与前导零）。 */
    public static final String DIGITAL_REGULAR_EXPRESSION = "^(([1-9]+\\.[0-9]*[1-9][0-9]*)|([0-9]*[1-9][0-9]*\\.[0-9]+)|([0-9]*[1-9][0-9]*))$";

    /** 与调用方 key 拼接后用于 {@code GXCommonUtils.encryptedData/decryptedData} 的固定编码键，仅能视为混淆，不构成安全密钥。 */
    public static final String COMMON_ENCRYPT_KEY = "B78D32BTR1CHEN15AC1F19C46A9B533986";

    /** 日志格式模板：线程与描述信息。 */
    public static final String SHORT_LOGGER_FORMAT = "线程 : {} --> 描述信息 : {}";

    /** 运行环境标识：本地个人开发环境。 */
    public static final String RUN_ENV_LOCAL = "local";

    /** 运行环境标识：开发环境。 */
    public static final String RUN_ENV_DEV = "dev";

    /** 运行环境标识：测试环境。 */
    public static final String RUN_ENV_TEST = "test";

    /** 运行环境标识：预发布环境。 */
    public static final String RUN_ENV_PRE = "pre";

    /** 运行环境标识：生产环境。 */
    public static final String RUN_ENV_PROD = "prod";

    /** 数据源连接串解密密钥的系统属性名（{@code -Dmaple.ds.secret=...}）。 */
    public static final String DATA_SOURCE_SECRET_KEY = "maple.ds.secret";

    /** 数据源连接串解密密钥的环境变量名。 */
    public static final String DATA_SOURCE_SECRET_KEY_ENV = "DS_SECRET_KEY";

    /** 数据对象自定义处理钩子的默认方法名。 */
    public static final String DEFAULT_CUSTOMER_PROCESS_METHOD_NAME = "customizeProcess";

    /** 部署环境请求头名称。 */
    public static final String DEPLOY_ENV_HEADER_NAME = "DEPLOY_ENV";

    /** 请求实际部署环境请求头名称。 */
    public static final String DEPLOY_REQUEST_ENV_HEADER_NAME = "DEPLOY_REQUEST_ENV";

    /** 请求属性中保存 SSO Token 载荷的键名（SSO 模块 {@code GXSSOConstant.SSO_TOKEN_ATTR} 同值）。 */
    public static final String SSO_TOKEN_ATTR = "sso_token_attr";

    /** 数据访问层未查询到记录时的返回值哨兵。 */
    public static final int DB_RECORD_NOT_FOUND = -1;

    /** 服务间调用认证令牌请求头名称。 */
    public static final String X_AUTH_TOKEN = "X-Auth-Token";

    /** HMAC 签名请求头名称。 */
    public static final String X_HMAC_SIGNATURE = "X-HMAC-Signature";

    private GXCommonConstant() {
    }
}
