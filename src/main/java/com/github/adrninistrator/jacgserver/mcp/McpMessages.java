package com.github.adrninistrator.jacgserver.mcp;

/**
 * MCP 错误/提示消息常量（消除散落在各工具 createErrorResult/createOperationFailResult/createNotFoundResult/createQueryFailResult
 * 与 data.put(NOTE,...) 中的文案字面量，统一来源）。
 * <p>
 * 每条消息提供中文（zh，主用）与英文（EN）两种形式：<b>zh</b> 用于无 language 入参的错误路径（默认）；
 * <b>EN</b> 在带 language 入参的 guide 类工具（get_usage_guide/get_el_usage/get_config_guide）按 language=en 切换时使用
 * （见各工具 isEn 分支调用 {@link #get(String, String)} / {@link #unsupportedLanguage(String, boolean)} 等动态方法），
 * 其余错误路径的 EN 为目录兜底（待后续引入 locale 机制后 selectable）。
 * <p>
 * 动态拼接（含变量）的消息用静态方法封装，避免散落字面量；静态/前缀消息用常量。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public final class McpMessages {

    private McpMessages() {
    }

    // ==================== 项目相关 ====================

    public static final String PROJECT_ID_EMPTY = "项目ID不能为空";
    public static final String PROJECT_ID_EMPTY_EN = "Project ID cannot be empty";

    /** 前缀，调用方拼接 projectId */
    public static final String PROJECT_NOT_FOUND = "项目不存在: ";
    public static final String PROJECT_NOT_FOUND_EN = "Project not found: ";

    public static final String PROJECT_DESC_EMPTY = "项目描述不能为空";
    public static final String PROJECT_DESC_EMPTY_EN = "Project description cannot be empty";

    public static final String PROJECT_ROOT_DIR_EMPTY = "项目根目录不能为空";
    public static final String PROJECT_ROOT_DIR_EMPTY_EN = "Project root directory cannot be empty";

    /** 前缀，调用方拼接 appName + "，" + Constants.APP_NAME_ALLOWED_DESC */
    public static final String APP_NAME_INVALID = "应用名称不合法: ";
    public static final String APP_NAME_INVALID_EN = "Invalid app name: ";

    public static final String APP_NAME_NOT_MODIFY_AFTER_CREATE = "项目创建后不允许修改应用名称（app.name），该参数在项目创建时指定";
    public static final String APP_NAME_NOT_MODIFY_AFTER_CREATE_EN =
            "App name (app.name) cannot be modified after project creation; it is specified when creating the project";

    /** 前缀，调用方拼接 McpToolHelper.message(e) */
    public static final String QUERY_ALL_PROJECTS_FAIL = "查询所有项目信息失败: ";
    public static final String QUERY_ALL_PROJECTS_FAIL_EN = "Failed to query all projects: ";

    public static final String QUERY_PROJECT_ID_FAIL = "查询项目ID失败: ";
    public static final String QUERY_PROJECT_ID_FAIL_EN = "Failed to query project ID: ";

    public static final String QUERY_PROJECT_DESC_EXISTS_FAIL = "查询项目描述是否存在失败: ";
    public static final String QUERY_PROJECT_DESC_EXISTS_FAIL_EN = "Failed to check project description existence: ";

    public static final String GET_SYSTEM_INFO_FAIL = "获取系统信息失败: ";
    public static final String GET_SYSTEM_INFO_FAIL_EN = "Failed to get system info: ";
    public static final String RELEASE_MEMORY_FAIL = "释放内存失败: ";

    // ==================== 方法 / HASH ====================

    public static final String FULL_METHOD_EMPTY = "完整方法不能为空";
    public static final String FULL_METHOD_EMPTY_EN = "Full method cannot be empty";

    public static final String RETURN_TYPE_EMPTY = "返回类型不能为空";
    public static final String RETURN_TYPE_EMPTY_EN = "Return type cannot be empty";

    public static final String CLASS_NAME_EMPTY = "类名不能为空";
    public static final String CLASS_NAME_EMPTY_EN = "Class name cannot be empty";

    public static final String METHOD_NAME_EMPTY = "方法名不能为空";
    public static final String METHOD_NAME_EMPTY_EN = "Method name cannot be empty";

    public static final String RETURN_TYPE_NO_SPACE =
            "returnType 不能含空格，如 \"java.lang.String int\" 不合法；应为单个类型如 java.lang.String、int[]、void";
    public static final String RETURN_TYPE_NO_SPACE_EN =
            "returnType must not contain spaces, e.g. \"java.lang.String int\" is invalid; use a single type such as java.lang.String, int[], void";

    public static final String FULL_METHOD_INVALID =
            "fullMethod 格式不合规，应为 完整类名:方法名(参数类型列表)，各部分无空格，如 com.example.Foo:bar(java.lang.String,int)；建议先用 query_method 查询核对 fullMethod";
    public static final String FULL_METHOD_INVALID_EN =
            "Invalid fullMethod format; expected fullClassName:methodName(paramTypeList) with no spaces, e.g. com.example.Foo:bar(java.lang.String,int); verify fullMethod via query_method first";

    public static final String GEN_METHOD_HASH_FAIL = "计算方法HASH失败: ";
    public static final String GEN_METHOD_HASH_FAIL_EN = "Failed to compute method HASH: ";

    // ==================== 查询失败前缀（调用方拼接 McpToolHelper.message(e)） ====================

    public static final String QUERY_METHOD_FAIL = "查询方法信息失败: ";
    public static final String QUERY_METHOD_FAIL_EN = "Failed to query method info: ";

    public static final String QUERY_4CALLEE_FAIL = "查询调用方失败: ";
    public static final String QUERY_4CALLEE_FAIL_EN = "Failed to query callers: ";

    public static final String QUERY_4CALLER_FAIL = "查询被调用方失败: ";
    public static final String QUERY_4CALLER_FAIL_EN = "Failed to query callees: ";

    public static final String QUERY_DATA_FAIL = "查询数据失败: ";
    public static final String QUERY_DATA_FAIL_EN = "Failed to query data: ";

    public static final String QUERY_UNIQUE_CLASS_NAME_FAIL = "查询唯一类名失败: ";
    public static final String QUERY_UNIQUE_CLASS_NAME_FAIL_EN = "Failed to query unique class name: ";

    public static final String QUERY_TABLE_INFO_FAIL = "查询表信息失败: ";
    public static final String QUERY_TABLE_INFO_FAIL_EN = "Failed to query table info: ";

    public static final String QUERY_CODE_GRAPH_SQL_FAIL = "查询代码图谱查询SQL记录失败: ";
    public static final String QUERY_CODE_GRAPH_SQL_FAIL_EN = "Failed to query code-graph SQL records: ";

    // ==================== SQL / 数据库 ====================

    public static final String SQL_EMPTY = "SQL语句不能为空";
    public static final String SQL_EMPTY_EN = "SQL statement cannot be empty";

    public static final String QUERY_DATA_FAIL_CHECK = "查询数据失败，请检查SQL语句是否正确";
    public static final String QUERY_DATA_FAIL_CHECK_EN = "Query failed, please check the SQL statement";

    /** 前缀，调用方拼接 entry.getKey() */
    public static final String PARAMS_KEY_NOT_NUMBER = "查询参数的key必须为数字（参数下标从0开始）: ";
    public static final String PARAMS_KEY_NOT_NUMBER_EN = "Query parameter key must be a number (param index starts at 0): ";

    /** 前缀，调用方拼接 McpToolHelper.message(e) */
    public static final String PARAMS_FORMAT_ERROR = "查询参数格式错误，应为JSON对象格式: ";
    public static final String PARAMS_FORMAT_ERROR_EN = "Query parameter format error, expected JSON object: ";

    public static final String PARAMS_MUST_BE_OBJECT =
            "查询参数 params 必须为 JSON 对象格式，如 {\"0\":\"value1\",\"1\":123}，当前传入类型不被支持";
    public static final String PARAMS_MUST_BE_OBJECT_EN =
            "Query parameter params must be a JSON object, e.g. {\"0\":\"value1\",\"1\":123}; the provided type is not supported";

    /** 前缀，调用方拼接 tableName */
    public static final String TABLE_NOT_FOUND = "表不存在: ";
    public static final String TABLE_NOT_FOUND_EN = "Table not found: ";

    // ==================== 模板 ====================

    public static final String TEMPLATE_ID_EMPTY = "模板ID不能为空";
    public static final String TEMPLATE_ID_EMPTY_EN = "Template ID cannot be empty";

    /** depthLimit 参数值非法（应为大于等于0的整数） */
    public static final String DEPTH_LIMIT_INVALID = "depthLimit参数值非法，应为大于等于0的整数（0表示不限制）";
    public static final String DEPTH_LIMIT_INVALID_EN = "Invalid depthLimit value: must be an integer >= 0 (0 means no limit)";

    /** 前缀，调用方拼接 templateId */
    public static final String TEMPLATE_NOT_FOUND = "模板不存在: ";
    public static final String TEMPLATE_NOT_FOUND_EN = "Template not found: ";

    public static final String TEMPLATE_NO_DB_MODIFY = "模板不允许修改数据库配置参数，模板使用项目的数据库配置";
    public static final String TEMPLATE_NO_DB_MODIFY_EN =
            "Template cannot modify database config; the template uses the project's database config";

    public static final String TEMPLATE_NO_APP_NAME_MODIFY = "模板不允许修改应用名称（app.name），模板使用项目的应用名称";
    public static final String TEMPLATE_NO_APP_NAME_MODIFY_EN =
            "Template cannot modify app name (app.name); the template uses the project's app name";

    // ==================== 入口方法 / 关键字 / jar ====================

    public static final String ENTRY_METHODS_EMPTY = "入口类/方法列表不能为空";
    public static final String ENTRY_METHODS_EMPTY_EN = "Entry class/method list cannot be empty";

    public static final String ENTRY_METHODS_EMPTY_ARR = "入口类/方法列表不能为空（参数 entryMethods 应为非空字符串数组）";
    public static final String ENTRY_METHODS_EMPTY_ARR_EN =
            "Entry class/method list cannot be empty (parameter entryMethods must be a non-empty string array)";

    public static final String KEYWORD_LIST_EMPTY = "关键字列表不能为空";
    public static final String KEYWORD_LIST_EMPTY_EN = "Keyword list cannot be empty";

    public static final String KEYWORD_LIST_EMPTY_ARR = "关键字列表不能为空（参数 keywordList 应为非空字符串数组）";
    public static final String KEYWORD_LIST_EMPTY_ARR_EN =
            "Keyword list cannot be empty (parameter keywordList must be a non-empty string array)";

    public static final String JAR_PATHS_EMPTY = "jar文件路径或目录路径不能为空";
    public static final String JAR_PATHS_EMPTY_EN = "Jar file path or directory path cannot be empty";

    public static final String JAR_PATHS_EMPTY_ARR = "jar文件路径或目录路径不能为空（参数 jarPaths 应为非空字符串数组）";
    public static final String JAR_PATHS_EMPTY_ARR_EN =
            "Jar file path or directory path cannot be empty (parameter jarPaths must be a non-empty string array)";

    // ==================== 执行记录 ====================

    /** 前缀，调用方拼接 execId */
    public static final String EXEC_RECORD_NOT_FOUND = "执行记录不存在: ";
    public static final String EXEC_RECORD_NOT_FOUND_EN = "Execution record not found: ";

    public static final String EXEC_RECORD_NOT_BELONG = "执行记录不属于该项目";
    public static final String EXEC_RECORD_NOT_BELONG_EN = "Execution record does not belong to the project";

    // ==================== direction（Top/状态类） ====================

    public static final String DIRECTION_EMPTY =
            "direction参数不能为空，需要指定4callee（向上调用链）或4caller（向下调用链）";
    public static final String DIRECTION_EMPTY_EN =
            "The direction parameter cannot be empty; specify 4callee (upstream call chain) or 4caller (downstream call chain)";

    public static final String DIRECTION_EMPTY_WITH_EXECID =
            "direction参数不能为空，需要指定4callee（向上调用链）或4caller（向下调用链），或指定execId查询指定执行";
    public static final String DIRECTION_EMPTY_WITH_EXECID_EN =
            "The direction parameter cannot be empty; specify 4callee, 4caller, or an execId to query a specific execution";

    public static final String DIRECTION_INVALID =
            "direction参数值无效，需要指定4callee（向上调用链）或4caller（向下调用链）";
    public static final String DIRECTION_INVALID_EN =
            "Invalid direction value; specify 4callee (upstream call chain) or 4caller (downstream call chain)";

    // ==================== query_execution_status 查询类型 ====================

    public static final String QUERY_TYPE_EMPTY =
            "type参数不能为空，需要指定analysis、call_graph、find_stack、jdk_env_db或compat_check";
    public static final String QUERY_TYPE_EMPTY_EN =
            "The type parameter cannot be empty; specify analysis, call_graph, find_stack, jdk_env_db, or compat_check";

    public static final String QUERY_TYPE_INVALID =
            "type参数值无效，可选值：analysis（静态分析）、call_graph（默认模板调用链）、find_stack（关键字调用堆栈）、jdk_env_db（JDK环境库生成任务）、compat_check（兼容性检查）";
    public static final String QUERY_TYPE_INVALID_EN =
            "Invalid type value; options: analysis (static analysis), call_graph (default template call graph), find_stack (find call stack by keywords), jdk_env_db (JDK env DB generation task), compat_check (compatibility check)";

    /** 兼容性检查无执行记录（2026-10-18起执行记录已持久化，重启不丢；此提示代表项目从未执行过检查或记录加载失败） */
    public static final String COMPAT_CHECK_NO_EXECUTION =
            "当前无兼容性检查执行记录（该项目可能尚未执行过检查；历史执行记录已持久化，服务重启后仍可查询）";
    public static final String COMPAT_CHECK_NO_EXECUTION_EN =
            "No compatibility check execution record (the project may not have been checked yet; execution records are persisted and survive service restarts)";

    // ==================== 配置参数值校验 ====================

    public static final String SCENE_INVALID = "scene参数值无效，可选值：project、template";
    public static final String SCENE_INVALID_EN = "Invalid scene value; options: project, template";

    public static final String CONFIG_TYPE_INVALID = "configType参数值无效，可选值：main、db、list、set、el";
    public static final String CONFIG_TYPE_INVALID_EN = "Invalid configType value; options: main, db, list, set, el";

    public static final String DETAIL_INVALID = "detail 参数值无效，可选值：catalog（默认）、structure、ddl";
    public static final String DETAIL_INVALID_EN = "Invalid detail value; options: catalog (default), structure, ddl";

    public static final String TEMPLATE_ID_ONLY_IN_TEMPLATE = "templateId参数仅在scene为template时可使用";
    public static final String TEMPLATE_ID_ONLY_IN_TEMPLATE_EN = "templateId can only be used when scene is template";

    public static final String TEMPLATE_SCENE_PROJECT_ID_REQUIRED = "模板场景下查询配置当前值时projectId不能为空";
    public static final String TEMPLATE_SCENE_PROJECT_ID_REQUIRED_EN =
            "projectId cannot be empty when querying config current values in template scene";

    public static final String TEMPLATE_SCENE_TEMPLATE_ID_REQUIRED = "模板场景下查询配置当前值时templateId不能为空";
    public static final String TEMPLATE_SCENE_TEMPLATE_ID_REQUIRED_EN =
            "templateId cannot be empty when querying config current values in template scene";

    // ==================== NOTE 提示 ====================

    /*
        兼容性检查结果分析指引（AI 分析最终结果的标准口径）
        2026-10-18 随 jacg 编译器产物噪音规则（b.3/c.3）与 catch 守护标注同步制定：
        - 注入点1：compat_gen_analysis_pack 工具描述（AI 选择/调用工具时可见）
        - 注入点2：query_execution_status 完成态 message（AI 拿到结果目录路径的同时可见）
        - 注入点3：get_usage_guide 工作流（步骤级提示）
     */
    public static final String COMPAT_RESULT_ANALYSIS_GUIDE =
            "结果分析指引（AI分析兼容性检查最终结果的标准口径）："
            + "【类级包（resultDirPath）阅读顺序】0.分析总览.md（检查范围与统计）→ 4.人工确认清单.md（需确认的决策单元，通常个位数条）"
            + "→ 2.决策单元_带预取证.md（每单元的优先级/顶层入口类/预取证调用链）→ 1.被引用的不存在的类信息_人工复核.md；"
            + "各*_全量.md与*_链空汇总.md为审计底稿，不需逐条分析。"
            + "【方法级（methodLevelResultDirPath）真实信号仅两个】b.2.被调用方法存在问题_人工复核.md（最高优先级，通常个位数条）"
            + "与c.2.被使用字段存在问题.md；b.1与类级1.重复可整体跳过；"
            + "b.3.被调用方法为编译器产物.md与c.3.被使用字段为编译期常量疑似.md为编译器噪音降级文件"
            + "（动态代理类$$/access$与lambda$合成方法/枚举values与valueOf/桥接签名差异/常量内联疑似），已从人工复核排除，整体跳过仅审计。"
            + "【标注语义】记录尾部“;调用点位于catch X的try块内…疑似被守护”代表调用方已捕获类找不到相关异常"
            + "（ClassNotFoundException/NoClassDefFoundError/LinkageError），运行期大概率被容错处理，建议降低确认优先级（不降级，仍需终审）；"
            + "“入口类满足要求”列：满足=向上调用链可追溯到满足表达式的入口类（可能被实际调用到，重点确认）、"
            + "链空=未追溯到项目类、未配置=未配置入口类表达式（此时该列不提供信息）。"
            + "【b.2 零调用方≠死代码】b.2/c.2 的“零调用方/不可达”只表示静态调用图无调用方；接口 default 方法、父类覆盖方法可能由框架/容器回调调起"
            + "（抽象接口方法有_ITF边可追溯，default方法没有）。遇到零调用方且类有接口/父类时，先查extends_impl.txt；命中回调特征按needs-runtime-check处理，勿直接降C。"
            + "【定级建议惯例】可达（框架入口触发）→A（重点确认）；静态不可达（使用点零调用方，死代码或仅反射/SPI可达）→C（需运行期确认）；"
            + "静态证据不足→建议补jar重跑，或用compat_gen_analysis_pack的deepDiveUnits参数对存疑单元做focused可达性深挖"
            + "（报告focused_db_report.md直接回答“会不会执行到”）。"
            + "【忽略前缀】仅对已核实确不需要的包使用ignoreEntries；包前缀必须以.结尾（如 com.foo.），类前缀写完整类名（如 com.foo.Bar），避免 com.foo 误伤 com.foobar（javax/jakarta迁移类与组织内部包缺失不应忽略）。"
            + "【最终报告标准】生成最终分析报告前必须调用 get_compat_analysis_guide 获取标准（文件读取顺序/人工查看判定/定级定义/报告模板/硬性要求），并按其中的MD报告模板输出。";

    /** 完成态 message 使用的精简版（完整指引见 compat_gen_analysis_pack 工具描述） */
    public static final String COMPAT_RESULT_ANALYSIS_GUIDE_BRIEF =
            "结果分析指引：类级真实信号=4.人工确认清单+2.决策单元（0.分析总览先读）；方法级真实信号仅b.2/c.2人工复核"
            + "（b.1与类级重复可跳过，b.3/c.3为编译器噪音已降级可整体跳过）；b.2/c.2零调用方≠死代码（接口default/父类覆盖回调可能被框架调起，先查extends_impl，按needs-runtime-check处理）；记录尾部“疑似被守护”=调用方已捕获类找不到异常可降低优先级；"
            + "完整指引（含入口类满足要求列语义、定级建议A/B/C口径、deepDiveUnits深挖）见compat_gen_analysis_pack工具描述；"
            + "最终报告的格式与判定标准必须调用 get_compat_analysis_guide 获取并按其中的MD模板输出。";

    public static final String METHOD_HASH_PLACEHOLDER_NOTE = "方法使用了占位符，不生成HASH";
    public static final String METHOD_HASH_PLACEHOLDER_NOTE_EN = "Method uses a placeholder; HASH not generated";

    public static final String TABLE_DDL_FAIL_NOTE = "表存在但建表语句查询失败";
    public static final String TABLE_DDL_FAIL_NOTE_EN = "Table exists but DDL query failed";

    public static final String TABLE_STRUCTURE_FAIL_NOTE = "表存在但字段/索引信息查询失败";
    public static final String TABLE_STRUCTURE_FAIL_NOTE_EN = "Table exists but field/index info query failed";

    public static final String NO_TABLES_NOTE = "未查询到数据库表，请确认项目已完成静态分析";
    public static final String NO_TABLES_NOTE_EN = "No database tables found; confirm the project has completed static analysis";

    public static final String CLASS_NOT_ANALYZED_NOTE = "类未参与静态分析，请确认类名或分析是否完成";
    public static final String CLASS_NOT_ANALYZED_NOTE_EN = "Class was not included in static analysis; verify the class name or that analysis completed";

    public static final String METHOD_NOT_FOUND_NOTE =
            "未查到方法。若查外部库（如 Jackson/Spring）方法，请传 includeNotInJar=true；若类名可能重复，请先用 query_unique_class_name 消歧取完整类名";
    public static final String METHOD_NOT_FOUND_NOTE_EN =
            "Method not found. For external-library (e.g. Jackson/Spring) methods, pass includeNotInJar=true; if the class name may be duplicated, disambiguate via query_unique_class_name first";

    /** includeNotInJar=true 仍空：方法不存在（已含外部库），与"未传 includeNotInJar"区分（v12 §1.2，避免重复提示已做的事） */
    public static final String METHOD_NOT_FOUND_EXTERNAL_NOTE =
            "未查到方法（已含外部库方法仍无匹配）。请确认方法名/类名是否正确、类是否参与静态分析；若类名可能重复，请先用 query_unique_class_name 消歧取完整类名";
    public static final String METHOD_NOT_FOUND_EXTERNAL_NOTE_EN =
            "Method not found (no match even including external-library methods). Check the method/class name and whether the class was analyzed; if the class name may be duplicated, disambiguate via query_unique_class_name first";

    /** 翻页越界：offset 超出 totalCount（数据存在、仅本页为空），区别于"未找到/无数据" */
    public static final String OFFSET_OUT_OF_RANGE_NOTE = "offset 超出范围（数据存在，仅当前页为空），请减小 offset 后重试";
    public static final String OFFSET_OUT_OF_RANGE_NOTE_EN = "offset out of range (data exists, only the current page is empty); decrease offset and retry";

    public static final String EL_EN_FALLBACK_NOTE = "英文版暂未提供，以下为中文内容";
    public static final String EL_EN_FALLBACK_NOTE_EN = "English version not yet available; showing Chinese content below";

    /** query_unique_class_name 空结果 note：类不在被解析jar的类表中（可能为外部库类），引导外部库类直接用完整类名调 query_4callee/query_4caller（v13 §3，避免误报"未参与分析"让 AI 放弃可用类） */
    public static final String UNIQUE_CLASS_NAME_NOT_FOUND_NOTE =
            "类不在被解析jar的类表中。若为外部库类（如 Jackson/Spring/JDK），可直接用完整类名调 query_4callee/query_4caller（默认含外部库），无需经本工具消歧；若为项目内类，请确认已完成静态分析";
    public static final String UNIQUE_CLASS_NAME_NOT_FOUND_NOTE_EN =
            "Class not in the parsed-jar class table. For external-library classes (e.g. Jackson/Spring/JDK), call query_4callee/query_4caller directly with the full class name (they include external libraries by default) — no disambiguation needed; for project classes, ensure static analysis completed";

    /** query_execution_status(type=find_stack)：堆栈文件路径解析失败告警（data 层 note，zh） */
    public static final String STACK_FILE_PATH_PARSE_WARNING = "堆栈文件路径数据解析失败，原始数据可能已损坏";
    public static final String STACK_FILE_PATH_PARSE_WARNING_EN = "Stack file path data parsing failed, original data may be corrupted";

    /** query_execution_status(type=find_stack)：其他堆栈目录路径解析失败告警（data 层 note，zh） */
    public static final String OTHER_FORMS_STACK_DIR_PATH_PARSE_WARNING = "其他堆栈目录路径数据解析失败，原始数据可能已损坏";
    public static final String OTHER_FORMS_STACK_DIR_PATH_PARSE_WARNING_EN = "Other forms stack directory path data parsing failed, original data may be corrupted";

    // ==================== 动态消息（含变量 / guide locale 切换） ====================

    /**
     * 按 language 取中/英文常量（"en" 返回 EN，其余返回 zh）。供 guide 类工具按 language 切换时使用。
     */
    public static String get(String zh, String en, String language) {
        return "en".equalsIgnoreCase(language) ? en : zh;
    }

    /** guide 工具：不支持的 language 参数值 */
    public static String unsupportedLanguage(String language, boolean isEn) {
        return isEn
                ? "Unsupported language value: " + language + ", options: zh, en"
                : "不支持的language参数值: " + language + "，可选值：zh（中文）、en（英文）";
    }

    /** get_el_usage：不支持的 type 参数值 */
    public static String unsupportedType(String type, boolean isEn) {
        return isEn
                ? "Unsupported type value: " + type + ", options: common, javacg2, jacg"
                : "不支持的type参数值: " + type + "，可选值：common、javacg2、jacg";
    }

    /** get_el_usage：未找到 EL 说明文件 */
    public static String elUsageNotFound(String type, boolean isEn) {
        return isEn
                ? "EL expression usage file not found: " + type
                : "未找到EL表达式使用说明文件: " + type;
    }

    /** query_method：同名类提示（无 locale，zh） */
    public static String sameNameClass(String className) {
        return "存在同名类[" + className + "]，须用完整类名；请先用 query_unique_class_name 查询完整类名消歧";
    }

    /** save_*：不允许修改的配置项（无 locale，zh） */
    public static String configNotModifiable(String configKey) {
        return "不允许修改 " + configKey + " 参数";
    }

    /** query_execution_status(type=call_graph/find_stack)：无执行记录引导（无 locale，zh，拼接工具名 + 动作） */
    public static String noExecutionRecord(String toolName, String action) {
        return "当前无执行记录，请先调用 " + toolName + " " + action;
    }

    /** save_project_config/save_template_config：未识别的参数名（无 locale，zh） */
    public static String unrecognizedParams(Object unrecognizedParams, Object knownParams) {
        return "存在未识别的参数名: " + unrecognizedParams + "，可用的参数名: " + knownParams;
    }

    /** save_project_config/save_template_config：未识别的枚举字段名（无 locale，zh；queryConfigArg 为 query_config 调用参数提示） */
    public static String unrecognizedEnumKeys(Object unrecognizedEnumKeys, String queryConfigArg) {
        return "存在未识别的枚举字段名: " + unrecognizedEnumKeys + "，完整的枚举字段名称列表请通过 query_config（" + queryConfigArg + "）查询";
    }

    /** query_4callee/query_4caller diagnoseEmpty：类存在但该方法无调用方/被调用方（无 locale，zh） */
    public static String classExistsButNoResult(String emptyDesc) {
        return "类存在但该方法" + emptyDesc + "或方法名有误";
    }

    /** query_4callee/query_4caller diagnoseEmpty：未获取到结果（无 locale，zh） */
    public static String noResult(String emptyDesc) {
        return "未获取到结果（" + emptyDesc + "）";
    }
}
