package com.github.adrninistrator.jacgserver.enums;

/**
 * MCP 工具枚举
 * 维护所有 MCP 服务的名称和说明，方便在使用说明的服务中使用
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public enum McpToolEnum {

    CHECK_PROJECT_DESCRIPTION("check_project_description", "判断项目描述是否已存在", "Check if project description already exists", "项目"),
    CREATE_PROJECT("create_project", "创建项目", "Create a project", "项目"),
    DELETE_PROJECT("delete_project", "删除项目（仅允许删除通过MCP创建的项目）", "Delete a project (only MCP-created projects can be deleted)", "项目"),
    QUERY_PROJECT_ID("query_project_id", "根据项目根目录查询项目ID", "Query project ID by project root directory", "项目"),
    QUERY_ALL_PROJECTS("query_all_projects", "查询所有已存在的项目信息", "Query all existing projects", "项目"),
    EXECUTE_ANALYSIS("execute_analysis", "对项目执行静态分析", "Execute static analysis on a project", "分析执行"),
    QUERY_EXECUTION_STATUS("query_execution_status", "统一执行状态查询（type=analysis静态分析/call_graph调用链/find_stack调用堆栈/jdk_env_db JDK环境库生成/compat_check兼容性检查；合并原query_analysis_status/query_call_graph_status/query_find_stack_status/query_jdk_env_db_status四个工具，支持execId/方向/项目维度查询）", "Unified execution status query (type=analysis static analysis/call_graph/find_stack/jdk_env_db JDK env DB generation/compat_check compatibility check; merges the previous 4 status query tools, supports execId/direction/project dimensions)", "状态查询"),
    QUERY_DEFAULT_TEMPLATE_INFO("query_default_template_info", "查询项目下的默认模板信息", "Query default template info for a project", "模板"),
    QUERY_TEMPLATES("query_templates", "查询项目下的模板列表（含默认/非默认模板）", "Query all templates of a project (default and non-default)", "模板"),
    DELETE_TEMPLATE("delete_template", "删除项目下的模板（执行中的模板不能删除）", "Delete a template of a project (executing template cannot be deleted)", "模板"),
    CREATE_DEFAULT_TEMPLATE("create_default_template", "创建默认模板（通过direction参数区分向上4callee/向下4caller）", "Create default template (use direction parameter: 4callee/4caller)", "模板"),
    EXECUTE_DEFAULT_TEMPLATE("execute_default_template", "执行默认模板（异步执行，返回执行ID，通过direction参数区分向上4callee/向下4caller）", "Execute default template (async, returns exec ID, use direction parameter: 4callee/4caller)", "分析执行"),
    GET_SYSTEM_INFO("get_system_info", "获取系统信息（传入includePath=true可获取路径信息）", "Get system info (pass includePath=true for path info)", "系统说明"),
    RELEASE_MEMORY("release_memory", "释放服务内存缓存（无主库查询索引、H2连接与表缓存等）：传 projectId 只释放该项目，不传释放全部；不删除磁盘上的结果与解析产物，后续查询会按需重建", "Release server memory caches (no-db query index, H2 connections/table caches): pass projectId for one project, omit to release all; disk results/parse artifacts are kept and rebuilt lazily", "系统说明"),
    GET_USAGE_GUIDE("get_usage_guide", "获取 JACG-SERVER 全局使用说明", "Get usage guide for JACG-SERVER", "系统说明"),
    GET_CONFIG_GUIDE("get_config_guide", "获取配置参数使用说明", "Get configuration parameter guide", "配置"),
    SAVE_PROJECT_CONFIG("save_project_config", "修改项目配置参数", "Save project configuration parameters", "配置"),
    SAVE_TEMPLATE_CONFIG("save_template_config", "修改模板配置参数", "Save template configuration parameters", "配置"),
    QUERY_CONFIG("query_config", "查询项目或模板的配置参数定义及当前值", "Query project or template configuration parameter definitions and current values", "配置"),
    EXECUTE_DEFAULT_TEMPLATE_FIND_STACK("execute_default_template_find_stack", "执行默认模板并根据关键字生成调用堆栈（异步执行，返回执行ID，通过direction参数区分向上4callee/向下4caller）", "Execute default template and find call stack by keywords (async, returns exec ID, use direction parameter: 4callee/4caller)", "分析执行"),
    GET_EL_USAGE("get_el_usage", "获取EL表达式使用说明（type=common通用说明/javacg2 JavaCG2说明/jacg JACG说明）", "Get EL expression usage guide (type=common general/javacg2 JavaCG2/jacg JACG)", "配置"),
    QUERY_DB_TABLE_INFO("query_db_table_info", "获得数据库表信息（detail=catalog/structure/ddl，合并原names/structure/ddl）", "Get database table info (detail=catalog/structure/ddl, merged names/structure/ddl)", "数据库"),
    QUERY_DB_DATA("query_db_data", "在项目静态分析后的数据库中执行SQL查询（仅允许SELECT）", "Execute SQL query on project database after static analysis (SELECT only)", "数据库"),
    QUERY_CODE_GRAPH_QUERY_SQL("query_code_graph_query_sql", "根据场景关键字查询代码图谱查询SQL记录（预置只读模板库）", "Query code graph query SQL records by scenario keyword (built-in read-only SQL library)", "图谱SQL"),
    GEN_METHOD_HASH("gen_method_hash", "根据完整方法与返回类型计算方法HASH", "Compute method HASH from full method and return type", "辅助"),
    QUERY_METHOD("query_method", "根据类名与方法名查询方法信息（完整方法、返回类型、方法HASH、是否在被解析的jar中）", "Query method info by class name and method name (full method, return type, method hash, whether in parsed jar)", "方法·类元信息"),
    QUERY_UNIQUE_CLASS_NAME("query_unique_class_name", "根据类名查询唯一类名（同名类时返回完整类名，否则返回简单类名）", "Query unique class name by class name (full if duplicate, simple if unique)", "方法·类元信息"),
    QUERY_4CALLEE("query_4callee", "查找谁调用了指定方法（向上调用链），直接返回调用方列表", "Find who calls the specified method (upstream call chain), returns caller list directly", "调用关系"),
    QUERY_4CALLER("query_4caller", "查找指定方法调用了哪些方法（向下调用链），直接返回被调用方列表", "Find what the specified method calls (downstream call chain), returns callee list directly", "调用关系"),
    QUERY_CALL_CHAIN("query_call_chain", "多跳调用链/可达性查询：从指定方法沿调用图向上（up）或向下（down）遍历，返回路径、可达性结论与停止原因", "Multi-hop call chain/reachability query: traverse up/down from the specified method, returning paths, reachability verdict and stop reason", "调用关系"),
    COMPAT_GEN_ANALYSIS_PACK("compat_gen_analysis_pack", "对指定项目执行jar兼容性检查（快速模式+分层聚合）并生成AI分析包，返回结果目录路径与分析总览摘要（混合异步：同步等待窗口（syncWaitSeconds默认60s）内完成直接返回完整结果，超窗转异步返回execId+status=running，通过query_execution_status(type=compat_check)轮询）；类级/方法级检查均需要JDK环境库（消除java.*误报）；可传jdk.dir自动生成/复用，不传时使用项目已注册或缓存中已有的环境库（均不存在时报错）：未生成时异步启动生成任务并返回generationExecId（本次不执行检查），通过query_execution_status(type=jdk_env_db)轮询至completed后再次调用执行检查。检查范围为用户提供的全部jar/目录（多路径）内的类引用；检测目录会递归扫描，lib、WEB-INF/lib、BOOT-INF/lib 若在检测目录内会自动包含、无需重复加入；仅依赖库位于检测目录之外时才需追加，否则依赖库中存在的类会被误报缺失；fat jar可只加应用jar；项目类范围默认按构建结构识别，需要自定义时配置project_class_scope.av表达式；组织内部包名前缀（OCFULE_COMPATIBILITY_ORGANIZATION_PACKAGE_PREFIX）仅用于组织内部组件标签与噪音保护；环境库仅作存在性参照、不检查其内部引用。可传ignore.prefixes应用AI核实过的忽略前缀（通过通用配置通道写入项目忽略EL配置并复跑，已存在自动跳过，合并自原compat_ignore_apply工具）", "Execute jar compatibility check (fast mode + triage) and generate the AI analysis pack, returns result dir path and overview summary (hybrid async: returns full result within the sync wait window (syncWaitSeconds, default 60s), beyond it switches to async execId+status=running, poll query_execution_status(type=compat_check)); both class-level and method-level checks require the JDK env DB (removes java.* false positives); pass jdk.dir to auto-generate/reuse, or omit it to use an already registered/cached env DB (error if none exists): if not generated yet, an async generation task starts and returns generationExecId (check skipped this call), poll query_execution_status(type=jdk_env_db) until completed then call again to run the check. Scope: all classes under the provided jar paths are checked (multi-path supported) - detection directories are scanned recursively, so lib/WEB-INF/lib/BOOT-INF/lib inside them are included automatically and need not be listed again; add dependency paths explicitly only when they are outside the detection directories, otherwise classes present in dependencies are falsely reported as missing; for fat jars the application jar alone is sufficient; project class scope defaults to build-structure detection and can be customized via project_class_scope.av; the organization package prefixes (OCFULE_COMPATIBILITY_ORGANIZATION_PACKAGE_PREFIX) are only for organization-internal component labeling and noise protection; env DBs are existence references only, their internal references are not checked. Pass ignore.prefixes to apply AI-verified ignore prefixes (written to the project ignore EL config via the generic config channel then re-run, existing ones skipped, merged from the former compat_ignore_apply tool)", "兼容性分析"),
    GET_COMPAT_ANALYSIS_GUIDE("get_compat_analysis_guide", "获取兼容性检查AI分析标准：结果文件读取顺序、哪些数据需要人工查看（判定标准）、定级定义、最终MD报告模板与硬性要求", "Get AI analysis standard for compatibility check results: file reading order, which data requires human review, grading definitions, final MD report template and hard rules", "兼容性分析"),
    COMPAT_RESULT_DIFF("compat_result_diff", "对比两期兼容性检查分析包差异（只报新增/消失的缺失记录，按缺失根包聚合）", "Diff two compatibility analysis packs (report added/removed missing records, aggregated by missing root package)", "兼容性分析"),
    COMPAT_PREFLIGHT("compat_preflight", "兼容性检查完整预检（不提交检查）：jar_dir/主库锁/环境库/内嵌容器/focus/no-db/基线/能力类；返回 passed 与 items（item/status/code/detail/suggestion），可传 projectId 或 jarPaths", "Full compatibility preflight (no check submitted): jar dir, main DB lock, env DBs, embedded container, focus, no-db mode, baseline, capability classes; returns passed and items (item/status/code/detail/suggestion), pass projectId or jarPaths", "兼容性分析"),
        UNPACK_COMPAT_INPUT("unpack_compat_input", "解压输入压缩包（.tar/.tar.gz/.tgz/.zip）到服务输出根目录下，返回解压目录与探测到的建议jarPaths；兼容性检查与静态分析模式均可用，用于 AI 收到压缩包后先解压再建项/分析", "Unpack an input archive (.tar/.tar.gz/.tgz/.zip) under the server output root, returning the unpack dir and detected suggested jarPaths; available in both compatibility-check and analysis modes, use it before creating a project or running analysis", "辅助"),
    MANAGE_JDK_ENV_DB("manage_jdk_env_db", "管理JDK环境库缓存（action=list列出全部缓存：版本、缓存目录、H2文件存在性/大小/修改时间、生成任务状态、引用项目；action=delete删除指定缓存目录并清理引用项目的注册行：传jdkDir或envDbPath二选一，生成任务进行中或有兼容性检查执行中时拒绝，删除后可再次传jdkDir重新生成；action 默认 list）", "Manage JDK env DB caches (action=list all caches with version, cache dir, H2 file existence/size/mtime, generation task status, referenced projects; action=delete removes the cache dir and cleans registration lines in referencing projects: pass jdkDir or envDbPath, rejected while a generation task or compatibility check is running, re-generate later by passing jdkDir again)", "兼容性分析");

    private final String name;
    private final String desc;
    private final String descEn;
    private final String category;

    McpToolEnum(String name, String desc, String descEn, String category) {
        this.name = name;
        this.desc = desc;
        this.descEn = descEn;
        this.category = category;
    }

    public String getName() {
        return name;
    }

    public String getDesc() {
        return desc;
    }

    public String getDescEn() {
        return descEn;
    }

    public String getCategory() {
        return category;
    }

    /** 中文分类 → 英文分类映射（en-locale 的 tools/list 用英文分类前缀，W3.4/v12 §2.3） */
    private static final java.util.Map<String, String> CATEGORY_EN_MAP = new java.util.HashMap<>();

    static {
        CATEGORY_EN_MAP.put("项目", "Project");
        CATEGORY_EN_MAP.put("分析执行", "Execution");
        CATEGORY_EN_MAP.put("状态查询", "Status");
        CATEGORY_EN_MAP.put("模板", "Template");
        CATEGORY_EN_MAP.put("系统说明", "System");
        CATEGORY_EN_MAP.put("配置", "Config");
        CATEGORY_EN_MAP.put("数据库", "Database");
        CATEGORY_EN_MAP.put("图谱SQL", "Graph SQL");
        CATEGORY_EN_MAP.put("辅助", "Auxiliary");
        CATEGORY_EN_MAP.put("调用关系", "Call Relations");
        CATEGORY_EN_MAP.put("方法·类元信息", "Method/Class Metadata");
    }

    /**
     * 取中文分类对应的英文分类；未收录时原样返回（兜底，不丢信息）。
     *
     * @param zhCategory 中文分类（{@link #getCategory()}）
     * @return 英文分类
     */
    public static String categoryEn(String zhCategory) {
        if (zhCategory == null) {
            return null;
        }
        return CATEGORY_EN_MAP.getOrDefault(zhCategory, zhCategory);
    }

    // 工具名称 → 枚举实例映射（供按工具名称查询中文描述等使用）
    private static final java.util.Map<String, McpToolEnum> NAME_MAP = new java.util.HashMap<>();

    static {
        for (McpToolEnum toolEnum : values()) {
            NAME_MAP.put(toolEnum.name, toolEnum);
        }
    }

    /**
     * 按MCP工具名称查找枚举实例
     *
     * @param toolName MCP工具名称（{@link #getName()}）
     * @return 对应枚举实例，未找到返回null
     */
    public static McpToolEnum getByName(String toolName) {
        return toolName == null ? null : NAME_MAP.get(toolName);
    }
}
