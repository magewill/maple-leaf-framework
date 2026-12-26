package cn.maple.core.framework.constant;

/**
 * SQL 构建常量：条件操作符片段、JOIN 类型、逻辑删除与 JSON 查询标记。
 *
 * <p>操作符常量同时用作表查询条件（{@code Table<列名, 操作符, 值>}）的键，按常量值精确匹配、区分大小写，
 * 调用方应直接引用常量；{@code STR_} 前缀是字符串操作符与数值操作符区分的历史键格式。</p>
 */
public class GXBuilderConstant {
    public static final String SEARCH_CONDITION_NAME = "searchCondition";

    public static final String IS_NULL = "{} IS NULL";

    public static final String EQ = " = {}";

    public static final String NOT_EQ = " != {}";

    public static final String LT = " < {}";

    public static final String LE = " <= {}";

    public static final String GT = " > {}";

    public static final String GE = " >= {}";

    public static final String IN = " IN ({})";

    public static final String NOT_IN = " NOT IN ({})";

    public static final String LEFT_LIKE = " like '%{}'";

    public static final String RIGHT_LIKE = " like '{}%'";

    public static final String LIKE = " like '%{}%'";

    public static final String STR_EQ = "STR_ = '{}'";

    public static final String STR_NOT_EQ = "STR_ != '{}'";

    public static final String STR_IN = "STR_ IN ({})";

    public static final String STR_NOT_IN = "STR_ NOT IN ({})";

    public static final String T_FUNC_MARK = "T_FUNC";

    public static final String LEFT_JOIN_TYPE = "left";

    public static final String RIGHT_JOIN_TYPE = "right";

    public static final String INNER_JOIN_TYPE = "inner";

    public static final String REMOVE_JSON_FIELD_PREFIX_FLAG = "-";

    public static final String DELETED_FLAG_FIELD_NAME = "is_deleted";

    public static final String EXCLUSION_DELETED_CONDITION_FLAG = "exclusion_deleted_condition";

    public static final String JSON_SEARCH_EXPRESSION_TEMPLATE = "{}->'{}' , CAST('[{}]' as JSON)";

    public static final String AND_OP = " AND ";

    public static final String OR_OP = " OR ";

    public static final String JSON_SEARCH_FUNC_ONE = "one";

    public static final String JSON_SEARCH_FUNC_ALL = "all";

    private GXBuilderConstant() {
    }
}
