package cn.maple.core.framework.constant;

/**
 * 实体生命周期事件名称常量，成对提供前置（{@code *ING}）与后置（{@code *ED}）名称，
 * 供事件发布与订阅方作为事件类型字符串使用。
 */
public class GXEventNameConstant {
    public static final String CREATED = "created";

    public static final String CREATING = "creating";

    public static final String UPDATED = "updated";

    public static final String UPDATING = "updating";

    public static final String SAVED = "saved";

    public static final String SAVING = "saving";

    public static final String DELETED = "deleted";

    public static final String DELETING = "deleting";

    public static final String RESTORED = "restored";

    public static final String RESTORING = "restoring";

    private GXEventNameConstant() {
    }
}
