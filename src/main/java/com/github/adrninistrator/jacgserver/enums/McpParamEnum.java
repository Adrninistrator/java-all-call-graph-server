package com.github.adrninistrator.jacgserver.enums;

/**
 * MCP 请求参数名枚举
 * <p>
 * 统一管理非 save_project_config/save_template_config 类工具的请求参数名，使
 * {@code McpToolDefinition.addProperty}/{@code addArrayProperty}（schema 定义）与
 * {@code McpToolHelper.getStringArg}/{@code getLongArg}/{@code getBooleanArg}（取参）同源引用，
 * 淘汰散落的字面量参数名，避免 schema 定义与取参处名称静默漂移。
 * <p>
 * save_project_config/save_template_config 的配置参数名仍由 {@link ConfigParamEnum} 管理
 * （二者均覆盖 projectId/templateId，解析值一致）。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public enum McpParamEnum {

    PROJECT_ID("projectId", "项目ID"),
    TEMPLATE_ID("templateId", "模板ID"),

    CLASS_NAME("className", "类名"),
    METHOD_NAME("methodName", "方法名"),
    FULL_METHOD("fullMethod", "完整方法"),
    RETURN_TYPE("returnType", "返回类型"),
    INCLUDE_NOT_IN_JAR("includeNotInJar", "是否同时查找不在被解析jar中的方法"),

    DIRECTION("direction", "调用链方向"),
    EXEC_ID("execId", "执行ID"),
    OFFSET("offset", "起始偏移量"),
    LIMIT("limit", "返回数量上限"),

    TABLE_NAME("tableName", "表名"),
    DETAIL("detail", "返回详略"),
    SCENARIO_KEYWORD("scenarioKeyword", "场景关键字"),
    IDS("ids", "记录ID列表"),

    SCENE("scene", "配置场景"),
    CONFIG_TYPE("configType", "配置类别过滤"),
    CONFIG_KEYS("configKeys", "配置参数key列表"),
    DEFINITION_ONLY("definitionOnly", "仅返回定义"),

    INCLUDE_PATH("includePath", "是否包含目录路径"),
    ENTRY_METHODS("entryMethods", "入口类/方法列表"),
    KEYWORD_LIST("keywordList", "关键字列表"),
    DEPTH_LIMIT("depthLimit", "调用链深度限制（当次执行生效）"),
    JAR_PATHS("jarPaths", "jar路径列表"),
    JAR_RELATIVE_PATHS("jarRelativePaths", "发布包内 jar 所在目录的相对路径列表（如 apps,lib；为空时读取项目配置或回退包根目录）"),
    PROJECT_ROOT_DIR("projectRootDir", "项目根目录"),
    APP_NAME("appName", "应用名称"),

    SQL("sql", "SQL查询语句"),
    PARAMS("params", "查询参数"),

    LANGUAGE("language", "返回语言"),
    TYPE("type", "说明类型"),
    DESCRIPTION("description", "项目描述"),
    SKIP("skip", "是否跳过写库步骤（jar未变化时复跑加速）"),
    UPGRADE_PACKAGES("upgradePackages", "升级前后全量发布包（对象：old/new）"),
    JDK("jdk", "JDK 环境库参数（对象：dir/jmodProgramPath）"),
    IGNORE("ignore", "忽略参数（对象：prefixes/reason）"),
    JDK_DIR("jdkDir", "JDK目录路径（JDK根目录/jmods目录/jre/lib目录；类级/方法级检查均需要JDK环境库，传入时自动生成/复用，不传时使用项目已注册或缓存中已有的环境库，均不存在时报错）"),
    JMOD_PROGRAM_PATH("jmodProgramPath", "jmod程序完整路径（可选；javacg2默认用Java直接读取jmod，仅在Java方式不支持或配置了合并目录忽略表达式时回退使用。不传时由javacg2按jmod文件路径自动查找）"),
    SYNC_WAIT_SECONDS("syncWaitSeconds", "同步等待窗口秒数（默认60：窗口内完成直接返回完整结果；超窗转异步返回execId+status=running，通过query_execution_status(type=compat_check)轮询；传0为纯异步）"),
    ACTION("action", "操作类型（list/delete）"),
    ENV_DB_PATH("envDbPath", "JDK环境库H2文件路径或缓存目录路径/名称"),
    IGNORE_ENTRIES("ignoreEntries", "需要忽略的包名/类名前缀列表（包前缀必须以.结尾；类前缀写完整类名）"),
    DEEP_DIVE_UNITS("deepDiveUnits", "方法级深挖的决策单元列表（review/all范围关键字或 优先级|顶层入口类|缺失根包 格式的单元key）"),
    SCOPE("scope", "执行范围：class=仅类级检查；class_and_method=类级+方法级检查（方法级解析数据同时供类级使用，只解析一次）。未传时兼容旧参数 methodLevelCheck"),
    METHOD_LEVEL_CHECK("methodLevelCheck", "【兼容旧参数，建议改用 scope】是否执行方法级检查（需要兼容模式JDK环境库；true 等价 scope=class_and_method，false 等价 scope=class）"),
    LIST_ALL("listAll", "是否返回全部历史执行记录（compat_check省略execId时返回项目全部检查记录）"),
    METHOD_LEVEL_DB("methodLevelDb", "查询方法级结果（兼容性检查 scope=class_and_method 执行后的结果；默认模式为无主库内存索引，query_4callee/4caller/query_method/unique 可用；完整主库模式（compat.nodb.mode=db）下为含方法/字段表的完整库，可用query_db_data任意SQL。默认false查询类级库）"),
    IGNORE_REASON("ignoreReason", "忽略原因说明（仅写入服务日志，不写入配置文件）"),
    OLD_RESULT_DIR("oldResultDir", "旧的分析包结果目录（时间戳目录名或完整路径）"),
    NEW_RESULT_DIR("newResultDir", "新的分析包结果目录（时间戳目录名或完整路径）"),
    STRICT("strict", "是否执行严格文件对比（逐文件字节级，覆盖 a.* 存在性、catch 守卫后缀、c.* 顺序；默认false）"),
    OLD_PACKAGE_PATH("oldPackagePath", "升级前全量发布包路径（目录、.tar/.tar.gz/.tgz/.zip 或单个 jar/war）；传入后自动解压并设置 compat.baseline.dir"),
    NEW_PACKAGE_PATH("newPackagePath", "升级后全量发布包路径（目录、.tar/.tar.gz/.tgz/.zip 或单个 jar/war）；传入后自动解压并更新项目 jar 路径"),
    ARCHIVE_PATH("archivePath", "兼容性检查输入压缩包路径（.tar/.tar.gz/.tgz/.zip）"),
    UNPACK_DIR("unpackDir", "解压目标目录（可选；必须在服务输出根目录的 _jacg_unpack 下，默认为 _jacg_unpack/<压缩包名>_<时间戳>）"),
    RESULT_DIR("resultDir", "兼容性检查结果目录（时间戳目录名或完整路径；为空时取最新结果目录）"),
    COMPAT_UNITS("compatUnits", "结构化返回兼容性检查决策单元（不执行SQL；与4.人工确认清单/2.决策单元口径一致）"),
    PRIORITY("priority", "优先级过滤（P0/P1/P2/P2B/P3，逗号分隔）"),
    ENTRY_CLASS("entryClass", "顶层入口类过滤（包含匹配）"),
    MISSING_ROOT("missingRoot", "缺失根包过滤（前缀/包含匹配）"),
    NOISE_CATEGORY("noiseCategory", "疑似噪音类别过滤（精确匹配；none/无=未命中噪音）"),
    KEYWORD("keyword", "关键字过滤（任一字段包含）"),
    FOCUSED_DB("focusedDb", "是否查询focused小库（deepDiveUnits深挖后生成，需配合resultDir定位）");

    private final String name;
    private final String desc;

    McpParamEnum(String name, String desc) {
        this.name = name;
        this.desc = desc;
    }

    /**
     * 获取参数名（camelCase，与响应字段大小写一致，用于 schema 定义与取参同源引用）
     *
     * @return 参数名
     */
    public String getName() {
        return name;
    }

    /**
     * 获取参数描述（简短说明，详细描述以各工具 addProperty 传入为准）
     *
     * @return 参数描述
     */
    public String getDesc() {
        return desc;
    }
}
