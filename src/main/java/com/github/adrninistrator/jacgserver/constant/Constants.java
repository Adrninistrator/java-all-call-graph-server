package com.github.adrninistrator.jacgserver.constant;

/**
 * 常量定义
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public final class Constants {

    private Constants() {
    }

    /**
     * 输出根目录JVM参数名
     */
    public static final String JVM_OUTPUT_ROOT_PATH = "jacgserver.output.root.path";

    /**
     * 时间戳格式（响应中 startTime/endTime/createTime/updateTime 等统一使用）
     */
    public static final String TIME_FORMAT = "yyyy-MM-dd HH:mm:ss";

    // query_db_table_info 的 detail 取值
    public static final String DETAIL_CATALOG = "catalog";
    public static final String DETAIL_STRUCTURE = "structure";
    public static final String DETAIL_DDL = "ddl";

    // query_config 的 scene 取值
    public static final String SCENE_PROJECT = "project";
    public static final String SCENE_TEMPLATE = "template";

    // query_config 的 config_type 取值
    public static final String CONFIG_TYPE_MAIN = "main";
    public static final String CONFIG_TYPE_DB = "db";
    public static final String CONFIG_TYPE_LIST = "list";
    public static final String CONFIG_TYPE_SET = "set";
    public static final String CONFIG_TYPE_EL = "el";

    // get_el_usage 的 type 取值
    public static final String EL_TYPE_COMMON = "common";
    public static final String EL_TYPE_JAVACG2 = "javacg2";
    public static final String EL_TYPE_JACG = "jacg";

    // query_code_graph_query_sql 的 mode 取值
    public static final String MODE_BROWSE = "browse";
    public static final String MODE_FETCH = "fetch";

    /**
     * 项目配置目录名
     */
    public static final String PROJECT_CONF_DIR = "project_conf";

    /**
     * 项目列表配置文件名
     */
    public static final String PROJECT_JSON_FILE = "project.json";

    /**
     * 模板目录名
     */
    public static final String TEMPLATES_DIR = "templates";
    public static final String TEMPLATE_INFO_FILE = "template.json";

    /**
     * 执行类型 - 静态分析
     */
    public static final String EXEC_TYPE_ANALYSIS = "analysis";

    /**
     * 执行类型 - 生成调用链
     */
    public static final String EXEC_TYPE_CALLGRAPH = "callgraph";

    /**
     * 执行类型 - 生成调用链根据关键字生成堆栈
     */
    public static final String EXEC_TYPE_FINDSTACK = "findstack";

    /**
     * 执行状态 - 执行中
     */
    public static final String EXEC_STATUS_RUNNING = "running";

    /**
     * 执行状态 - 已完成
     */
    public static final String EXEC_STATUS_COMPLETED = "completed";

    /**
     * 执行状态 - 失败
     */
    public static final String EXEC_STATUS_FAILED = "failed";

    /**
     * 调用链方向 - 向下调用链
     */
    public static final String DIRECTION_4CALLER = "4caller";

    /**
     * 调用链方向 - 向上调用链
     */
    public static final String DIRECTION_4CALLEE = "4callee";

    /**
     * 默认日期时间格式
     */
    public static final String DEFAULT_DATETIME_FORMAT = "yyyy-MM-dd HH:mm:ss";

    /**
     * 日志目录
     */
    public static final String LOG_DIR = "./log";

    /**
     * 默认模板描述与ID - 向上调用链
     */
    public static final String DEFAULT_TEMPLATE_DESC_4EE = "default_template_4ee";

    /**
     * 默认模板描述与ID - 向下调用链
     */
    public static final String DEFAULT_TEMPLATE_DESC_4ER = "default_template_4er";

    /**
     * 默认模板入口类/方法占位符
     * 默认模板的OCFUSE_METHOD_CLASS_4CALLEE/OCFUSE_METHOD_CLASS_4CALLER配置参数使用此占位符，
     * 执行时由MCP工具指定实际的入口类/方法替换
     */
    public static final String DEFAULT_TEMPLATE_ENTRY_PLACEHOLDER = "${place_holder}";

    /**
     * app.name配置参数允许使用的字符正则表达式
     * 仅允许字母、数字、下划线
     */
    public static final String APP_NAME_ALLOWED_PATTERN = "^[a-zA-Z0-9_]+$";

    /**
     * app.name配置参数允许使用的字符说明
     */
    public static final String APP_NAME_ALLOWED_DESC = "仅允许使用字母、数字、下划线";

    /**
     * app.name配置参数默认值
     * 当project.json中的appName为空时使用此默认值
     */
    public static final String APP_NAME_DEFAULT_VALUE = "jacg";

    /** 调用链生成库对未命中入口方法生成的标记文件名后缀（输出目录内，文件名前缀即未命中入口） */
    public static final String NOT_FOUND_FILE_SUFFIX = "!not_found.txt";
}
