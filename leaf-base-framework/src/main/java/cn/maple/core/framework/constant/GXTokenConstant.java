package cn.maple.core.framework.constant;

/**
 * Token 头名、载荷字段名、缓存桶名、有效期/续期阈值与密钥常量。
 *
 * <p>所有 {@code *_EXPIRE*}、{@code *_RENEWAL} 与刷新阈值常量单位均为秒；
 * 源码内的默认密钥仅用于开发或兼容，生产部署必须显式覆盖（见 {@code specs/013-sso} 与模块 AGENTS）。</p>
 */
public class GXTokenConstant {
    /** Token 请求头名称（用户端/管理端共用）。 */
    public static final String TOKEN_NAME = "token";

    /** 永不过期标记值；{@code GXAuthCodeUtils} 将其视为永不过期，{@code GXTokenManagerUtils} 拒绝生成 {@code <= 0} 的过期时间。 */
    public static final Integer TOKEN_NEVER_EXPIRE = 0;

    /** 用户端 Token 有效期（秒），默认 15 天。 */
    public static final int USER_EXPIRE = 24 * 60 * 60 * 15;

    /** 用户端 Token 即将过期刷新阈值（秒），默认 3 天。 */
    public static final int USER_EXPIRE_REFRESH_THRESHOLD = 24 * 60 * 60 * 3;

    /** 用户端 Token 续期时长（秒），默认 7 天。 */
    public static final int USER_TOKEN_RENEWAL = 24 * 60 * 60 * 7;

    /** Feign/WebClient 认证 Token 默认有效期（秒），150 秒。 */
    public static final int WEB_CLIENT_TOKEN_EXPIRE = 5 * 30;

    /** 用户端 Token 缓存桶名称（Redisson）。 */
    public static final String USER_CACHE_BUCKET_NAME = "user-cache-bucket";

    /** 与 {@link #TOKEN_NAME} 同值的历史别名，保留以兼容既有调用方。 */
    public static final String USER_TOKEN_NAME = "token";

    /** Token 载荷中存放用户 ID 的字段名。 */
    public static final String TOKEN_USER_ID_FIELD_NAME = "userId";

    /** Token 载荷中存放用户名的字段名。 */
    public static final String TOKEN_USER_NAME_FIELD_NAME = "userName";

    /** 管理端 Token 缓存桶名称（Redisson）。 */
    public static final String MANAGER_CACHE_BUCKET_NAME = "admin-cache-bucket";

    /** 用户端默认 Token 密钥，仅用于开发或兼容，生产须显式传入密钥。 */
    public static final String USER_TOKEN_SECRET_KEY = "6A3EDD4768E3669B5";

    /** 管理端默认 Token 密钥，仅用于开发或兼容，生产须显式传入密钥。 */
    public static final String ADMIN_TOKEN_SECRET_KEY = "C0180A90D3931D";

    /** SSO 默认 Token 密钥，生产 profile 下未覆盖时启动校验会拒绝。 */
    public static final String TOKEN_SECRET_KEY = "31D0D393D3EAF5";

    /** 管理端 Token 即将过期刷新阈值（秒）。 */
    public static final int ADMIN_EXPIRE_REFRESH_THRESHOLD = 24 * 60;

    /** 管理端 Token 续期时长（秒）。 */
    public static final int ADMIN_TOKEN_RENEWAL = 12 * 60 * 60;

    /** Token 载荷中存放登录时间的字段名。 */
    public static final String LOGIN_AT_FIELD_NAME = "loginAt";

    /** Token 载荷中存放登录平台的字段名。 */
    public static final String PLATFORM = "platform";

    /** 跨服务调用时标识 Token 来源平台的字段名。 */
    public static final String FROM_PLATFORM = "from_platform";

    private GXTokenConstant() {
    }
}
