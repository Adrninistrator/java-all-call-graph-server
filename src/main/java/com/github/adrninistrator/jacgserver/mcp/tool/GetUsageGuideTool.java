package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import org.springframework.stereotype.Component;

/**
 * 获取当前项目使用说明的 MCP Tool
 *
 * AI 可通过此工具获取当前项目的使用说明，包括所有 MCP 服务的功能说明及推荐使用流程。
 * 该接口仅提供MCP服务方式调用，不提供HTTP接口。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class GetUsageGuideTool implements McpToolHandler {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.GET_USAGE_GUIDE,
                "获取 JACG-SERVER 的全局使用说明（所有 MCP 工具功能 + 推荐流程），与 tools/list 互补（本指南给 workflow 与协作链路，tools/list 给逐工具长描述）。")
                .addProperty(McpParamEnum.LANGUAGE, "string", "返回语言，可选值：zh（中文，默认）、en（英文）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String language = McpToolHelper.getStringArg(arguments, McpParamEnum.LANGUAGE);
        if (language == null) {
            language = "zh";
        }
        if (!"zh".equalsIgnoreCase(language) && !"en".equalsIgnoreCase(language)) {
            return McpToolHelper.createOperationFailResult(McpMessages.unsupportedLanguage(language, "en".equalsIgnoreCase(language)));
        }
        boolean isEn = "en".equalsIgnoreCase(language);

        try {
            ObjectNode data = objectMapper.createObjectNode();

            // 顶部定位：点明与 IDE 跳转的差异化价值
            data.put(McpResultFields.POSITIONING, isEn
                    ? "JACG-SERVER provides a static call-graph query: key capabilities beyond IDE go-to-definition — external-library method calls visible, cross-file call chains, Spring/MyBatis metadata."
                    : "JACG-SERVER 提供静态调用关系图谱查询，区别于 IDE 跳转的关键能力：外部库方法调用可见、跨文件调用链、Spring/MyBatis 元数据查询。");

            // 项目说明
            data.put(McpResultFields.PROJECT_NAME, "java-all-call-graph-server");
            data.put(McpResultFields.PROJECT_DESC, isEn
                    ? "Java call graph analysis service, supports static analysis of Java projects and generates method call chains"
                    : "Java调用链分析服务，支持对Java项目进行静态分析并生成方法调用链");

            // MCP 服务列表（按分类分组，每项含 category/name/desc，便于 AI 定位）
            ArrayNode services = objectMapper.createArrayNode();
            String[] categoryOrder = {"项目", "分析执行", "状态查询", "模板", "配置", "调用关系", "方法·类元信息", "辅助", "数据库", "图谱SQL", "系统说明"};
            for (String category : categoryOrder) {
                for (McpToolEnum tool : McpToolEnum.values()) {
                    if (!category.equals(tool.getCategory())) {
                        continue;
                    }
                    ObjectNode service = objectMapper.createObjectNode();
                    service.put(McpResultFields.CATEGORY, category);
                    service.put(McpResultFields.NAME, tool.getName());
                    service.put(McpResultFields.DESC, isEn ? tool.getDescEn() : tool.getDesc());
                    services.add(service);
                }
            }
            data.set(McpResultFields.SERVICES, services);

            // 推荐使用流程
            ArrayNode workflow = objectMapper.createArrayNode();
            if (isEn) {
                workflow.add("1. Call " + McpToolEnum.CHECK_PROJECT_DESCRIPTION.getName() + " to check if project description is available");
                workflow.add("2. Call " + McpToolEnum.CREATE_PROJECT.getName() + " to create a project (specify description, jar paths, project root directory)");
                workflow.add("3. Call " + McpToolEnum.EXECUTE_ANALYSIS.getName() + " to execute static analysis on the project");
                workflow.add("4. Call " + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + " (type=analysis) to check if static analysis is complete");
                workflow.add("5. Call " + McpToolEnum.QUERY_DEFAULT_TEMPLATE_INFO.getName() + " to check if default templates exist");
                workflow.add("6. If default templates do not exist, call " + McpToolEnum.CREATE_DEFAULT_TEMPLATE.getName() + " (direction=4callee/4caller) to create them");
                workflow.add("7. Call " + McpToolEnum.EXECUTE_DEFAULT_TEMPLATE.getName() + " (direction=4callee/4caller, specify entry methods) to generate call chains (async execution, returns exec ID)");
                workflow.add("8. Call " + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + " (type=call_graph, direction=4callee/4caller, pass execId) to check call chain generation status and results (including call graph file path map)");
                workflow.add("9. Call " + McpToolEnum.EXECUTE_DEFAULT_TEMPLATE_FIND_STACK.getName() + " (direction=4callee/4caller, specify entry methods and keywordList) to generate call chains and find call stacks by keywords (async execution, returns exec ID)");
                workflow.add("10. Call " + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + " (type=find_stack, direction=4callee/4caller, pass execId) to check find stack execution status and results");
                workflow.add("11. To modify configuration parameters, first call " + McpToolEnum.GET_CONFIG_GUIDE.getName() + " to understand the config structure, then call " + McpToolEnum.QUERY_CONFIG.getName() + " (with projectId or templateId) to check current values, then call " + McpToolEnum.SAVE_PROJECT_CONFIG.getName() + " or " + McpToolEnum.SAVE_TEMPLATE_CONFIG.getName());
                workflow.add("12. For EL expression type parameters, use " + McpToolEnum.QUERY_CONFIG.getName() + " to check the allowedVariables field (available variables, types, descriptions, examples), and use " + McpToolEnum.GET_EL_USAGE.getName() + " (type=common for general guide, type=javacg2 for JavaCG2 guide, type=jacg for JACG guide) to get expression usage examples before modifying");
                workflow.add("13. " + McpToolEnum.QUERY_CONFIG.getName() + " returns complete parameter descriptions, including enum options, numeric ranges, and allowed variables for EL expression parameters");
                workflow.add("14. After static analysis is complete, prefer semantic code graph query tools (no SQL needed): " + McpToolEnum.QUERY_UNIQUE_CLASS_NAME.getName() + " to disambiguate same-name classes; " + McpToolEnum.QUERY_METHOD.getName() + " for method info (methodHash, inParsedJar); " + McpToolEnum.QUERY_4CALLEE.getName() + " (class+method) for who calls it (upstream); " + McpToolEnum.QUERY_4CALLER.getName() + " for what it calls (downstream). Support offset/limit paging; empty results include a note explaining the cause");
                workflow.add("15. When the semantic query is insufficient (custom/complex query needed), use " + McpToolEnum.QUERY_DB_TABLE_INFO.getName() + " (detail=catalog for table list+description+keyword, structure for fields+indexes, ddl for full DDL) and " + McpToolEnum.QUERY_DB_DATA.getName() + " to execute SQL (SELECT only, auto LIMIT 1000)");
                workflow.add("16. Before " + McpToolEnum.QUERY_DB_DATA.getName() + ", call " + McpToolEnum.QUERY_CODE_GRAPH_QUERY_SQL.getName() + " to browse the built-in read-only SQL library (two-step): step 1, omit ids and browse by scenarioKeyword to get {id,scenario,remark} (no SQL body, saves tokens); step 2, pass ids to fetch the full SQL; then pass it directly to query_db_data (SQL uses ? params bound via params; {appName} placeholder is auto-replaced by the system with the project table-name suffix, no manual replacement needed; library is read-only, no insert/update/delete)");
                workflow.add("17. For tables with method_hash fields, " + McpToolEnum.GEN_METHOD_HASH.getName() + " (fullMethod + returnType) computes the HASH to use as query condition (indexed, faster than by method name); usually query_method already returns methodHash, so this is rarely needed directly");
                workflow.add("18. Use query_project_id to find an existing project's ID by its root directory (if root is known, more direct than query_all_projects)");
                workflow.add("19. Use delete_project to delete MCP-created projects (only MCP-created can be deleted)");
                workflow.add("20. Jar compatibility check (simplest: " + McpToolEnum.COMPAT_GEN_ANALYSIS_PACK.getName() + "(projectId, scope=\"class_and_method\", syncWaitSeconds=0), then poll "
                        + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + " type=compat_check; no jdkDir needed when the env DB is registered): call "
                        + McpToolEnum.COMPAT_GEN_ANALYSIS_PACK.getName() + " to execute class-level (+optional method-level) compatibility check and generate the AI analysis pack; poll " + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + " (type=compat_check) until completed, then analyze the result directory per the analysis guide in the tool description (class-level real signals = 4.人工确认清单 + 2.决策单元; method-level real signals = b.2/c.2 manual-review files only; b.3/c.3 are compiler-product noise downgraded files, skip; records suffixed with \"疑似被守护\" mean the caller catches class-not-found exceptions, lower priority). Before generating the final report, call " + McpToolEnum.GET_COMPAT_ANALYSIS_GUIDE.getName() + " to get the AI analysis standard (reading order, human-review criteria, grading, MD report template, hard rules) and follow its template");
            } else {
                workflow.add("1. 调用 " + McpToolEnum.CHECK_PROJECT_DESCRIPTION.getName() + " 检查项目描述是否可用");
                workflow.add("2. 调用 " + McpToolEnum.CREATE_PROJECT.getName() + " 创建项目（需要指定项目描述、jar路径、项目根目录）");
                workflow.add("3. 调用 " + McpToolEnum.EXECUTE_ANALYSIS.getName() + " 对项目执行静态分析");
                workflow.add("4. 调用 " + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + "（type=analysis）查询静态分析是否完成");
                workflow.add("5. 调用 " + McpToolEnum.QUERY_DEFAULT_TEMPLATE_INFO.getName() + " 查询项目是否已有默认模板");
                workflow.add("6. 若默认模板不存在，调用 " + McpToolEnum.CREATE_DEFAULT_TEMPLATE.getName() + "（direction=4callee/4caller）创建默认模板");
                workflow.add("7. 调用 " + McpToolEnum.EXECUTE_DEFAULT_TEMPLATE.getName() + "（direction=4callee/4caller，指定入口类/方法）执行调用链生成（异步执行，返回执行ID）");
                workflow.add("8. 调用 " + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + "（type=call_graph，direction=4callee/4caller，传入execId）查询调用链生成状态及结果（包含调用链文件路径Map）");
                workflow.add("9. 调用 " + McpToolEnum.EXECUTE_DEFAULT_TEMPLATE_FIND_STACK.getName() + "（direction=4callee/4caller，指定入口类/方法和关键字列表）在生成调用链基础上根据关键字生成调用堆栈（异步执行，返回执行ID）");
                workflow.add("10. 调用 " + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + "（type=find_stack，direction=4callee/4caller，传入execId）查询根据关键字生成调用堆栈的执行状态及结果");
                workflow.add("11. 如需修改配置参数，先调用 " + McpToolEnum.GET_CONFIG_GUIDE.getName() + " 了解配置参数结构，再调用 " + McpToolEnum.QUERY_CONFIG.getName() + "（传入projectId或templateId）查询配置参数定义及当前值，最后调用 " + McpToolEnum.SAVE_PROJECT_CONFIG.getName() + " 或 " + McpToolEnum.SAVE_TEMPLATE_CONFIG.getName() + " 修改");
                workflow.add("12. 对于表达式类型的配置参数，修改前需要通过 " + McpToolEnum.QUERY_CONFIG.getName() + " 查看返回的 allowedVariables 字段（可使用的变量、类型、描述、示例），并通过 " + McpToolEnum.GET_EL_USAGE.getName() + "（type=common获取通用说明，type=javacg2获取JavaCG2表达式说明，type=jacg获取JACG表达式说明）获取表达式使用说明示例后再修改");
                workflow.add("13. " + McpToolEnum.QUERY_CONFIG.getName() + " 返回完整的参数说明，包括枚举选项、数值范围，以及表达式参数允许使用的变量信息");
                workflow.add("14. 静态分析完成后，优先使用代码图谱语义查询工具（无需手写SQL）：" + McpToolEnum.QUERY_UNIQUE_CLASS_NAME.getName() + " 消歧同名类；" + McpToolEnum.QUERY_METHOD.getName() + " 查方法信息（methodHash、inParsedJar）；" + McpToolEnum.QUERY_4CALLEE.getName() + "（类名+方法名）查谁调用了它（向上）；" + McpToolEnum.QUERY_4CALLER.getName() + " 查它调用了什么（向下）。支持 offset/limit 分页，空结果带 note 说明原因");
                workflow.add("15. 当语义查询不够（需自定义复杂查询）时，用 " + McpToolEnum.QUERY_DB_TABLE_INFO.getName() + "（detail=catalog 获得表名+说明+keyword，structure 获得字段+索引，ddl 获得建表语句），" + McpToolEnum.QUERY_DB_DATA.getName() + " 执行SQL查询（仅SELECT，自动LIMIT 1000）");
                workflow.add("16. 执行 " + McpToolEnum.QUERY_DB_DATA.getName() + " 前，建议先调用 " + McpToolEnum.QUERY_CODE_GRAPH_QUERY_SQL.getName() + " 查预置只读SQL库（两步法）：第一步不传 ids、按 scenarioKeyword 浏览返回 {id,scenario,remark}（不含SQL省token）；第二步传 ids 取完整 SQL；命中后可直接传给 query_db_data 执行（SQL 用 ? 参数化、通过 params 绑定；{appName} 占位由系统自动替换为项目表名后缀，无需手动替换；预置库只读，无 insert/update/delete）");
                workflow.add("17. 按方法查含 method_hash 字段的表时，" + McpToolEnum.GEN_METHOD_HASH.getName() + "（fullMethod + returnType）计算HASH作查询条件（已建索引，效率高于按方法名）；通常 query_method 已返回 methodHash，通常无需直接调用");
                workflow.add("18. 可用 query_project_id 根据项目根目录直接查已分析项目的 projectId（如已知根目录，比 query_all_projects 更直接）");
                workflow.add("19. 可用 delete_project 删除通过MCP创建的项目（仅MCP创建可删）");
                workflow.add("20. jar兼容性检查（最简：" + McpToolEnum.COMPAT_GEN_ANALYSIS_PACK.getName() + "(projectId, scope=\"class_and_method\", syncWaitSeconds=0)，"
                        + "再轮询 " + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + " type=compat_check；环境库已注册时无需 jdkDir）：调用 "
                        + McpToolEnum.COMPAT_GEN_ANALYSIS_PACK.getName() + " 执行类级（可选方法级）兼容性检查并生成AI分析包，"
                        + "通过 " + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + "（type=compat_check）轮询至completed后按结果目录分析；"
                        + "结果分析口径（类级真实信号=4.人工确认清单+2.决策单元，方法级真实信号仅b.2/c.2人工复核，b.3/c.3为编译器噪音降级可跳过，"
                        + "记录尾部\"疑似被守护\"=调用方已捕获类找不到异常可降优先级）详见compat_gen_analysis_pack工具描述中的结果分析指引；"
                        + "生成最终报告前调用 " + McpToolEnum.GET_COMPAT_ANALYSIS_GUIDE.getName() + " 获取AI分析标准（读取顺序/人工查看判定/定级/报告模板/硬性要求）并按模板输出");
            }
            data.set(McpResultFields.WORKFLOW, workflow);

            // 重要说明
            ArrayNode notes = objectMapper.createArrayNode();
            if (isEn) {
                notes.add("Tool routing: 'who calls X' → query_4callee (upstream); 'what does X call' → query_4caller (downstream); 'method signature/Hash' → query_method; 'disambiguate same-name class' → query_unique_class_name; 'custom SQL on graph data' → query_db_data; 'full call chain' → execute_default_template (4callee=upstream/4caller=downstream). Text search → grep; single-point navigation/refactoring → IDE MCP (e.g. intellij-index). JACG's edge: external-library methods visible + cross-file aggregation, which grep/IDE find-references cannot do.");
                notes.add("Compatibility check in no-db mode (compat.nodb.mode=nodb): query_db_data with methodLevelDb=false queries the class-level H2 (class_*/class_reference available; method_call is empty); for method-level call relations use query_4callee/query_4caller/query_method with methodLevelDb=true (in-memory index); method-level arbitrary SQL is supported only in full method-level DB mode (compat.nodb.mode=db), or use focusedDb=true with resultDir to query the focused small DB generated by deepDiveUnits");
                notes.add("When querying constructors with query_4callee/query_4caller/query_method, use <init> as methodName (e.g. java.util.ArrayList:<init>)");
                notes.add("get_system_info with projectId returns a compatNoDb block (parseDir/queryIndexBuilt/heapUsedMb), useful to confirm whether the no-db method-level index is available");
                notes.add("Response envelope convention: success=true means the payload is under the top-level data object; success=false means the call failed and the reason is in the top-level error field (isError=true, treated by MCP clients as an error, no data wrapper). 'Not found' is a normal query result: success=true, data.found=false, with a data.note explaining the cause. The top-level error (tool-level failure, e.g. bad arguments) is distinct from data.errorMessage (which carries errors from the execution/analysis process, e.g. execute_analysis/execute_default_template, returned under data when the execution itself records a failure) — different layers, do not conflate");
                notes.add("Default template call chain generation is async; returns exec ID, use " + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + " (type=call_graph, direction=4callee/4caller, pass execId) to check results");
                notes.add("Default template find call stack is async; returns exec ID, use " + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + " (type=find_stack, direction=4callee/4caller, pass execId) to check results");
                notes.add("Default template find call stack requires keywordList parameter, which replaces the ${place_holder} placeholder in the default template's keyword configuration; use " + McpToolEnum.EXECUTE_DEFAULT_TEMPLATE_FIND_STACK.getName() + " tool for find stack operation, " + McpToolEnum.EXECUTE_DEFAULT_TEMPLATE.getName() + " does not support keywordList");
                notes.add("Project static analysis and template call chain generation MCP services return the corresponding log file path (logFilePath), which can be used to analyze execution details");
                notes.add("Project description must be globally unique; recommend calling " + McpToolEnum.CHECK_PROJECT_DESCRIPTION.getName() + " before creating a project");
                notes.add("To query all analyzed projects on the server, call " + McpToolEnum.QUERY_ALL_PROJECTS.getName() + " to get the project list (projectId, description, project root directory, app name, created by MCP, create/update time); use this first when the project root directory is unknown or you are unsure whether the project has been analyzed, then use the returned projectId for code graph queries etc., avoiding duplicate project creation");
                notes.add("Project root directory represents the root directory of the project being analyzed, must be globally unique");
                notes.add("When performing static analysis on Java project compiled class files, you can specify the build output directory generated by build tools such as Maven (e.g. target/classes), Gradle (e.g. build/classes/java/main) as the jar file path or directory path when creating a project");
                notes.add("After executing static analysis, wait for completion before generating call chains");
                notes.add("Each project can only have one 4callee default template and one 4caller default template");
                notes.add("Entry methods support class name (e.g. com.example.Controller) or full method (e.g. com.example.Service:processOrder); if the server sets jacgserver.method.class-method-separator (e.g. #), com.example.Service#processOrder is also accepted and normalized to ':', while ':' remains supported");
                notes.add("Default template entry method config uses placeholders; actual entry methods are specified by MCP tools at execution time");
                notes.add("Default template keyword config also uses placeholders; actual keywords are specified by MCP tools at execution time (for find stack operation)");
                notes.add("Default template Set config OCFUSE_METHOD_CLASS_4CALLEE/OCFUSE_METHOD_CLASS_4CALLER cannot be modified (frontend and MCP interface both forbidden)");
                notes.add("Template management: use " + McpToolEnum.QUERY_TEMPLATES.getName() + " to list all templates of a project (including non-default ones), use " + McpToolEnum.DELETE_TEMPLATE.getName() + " to delete a template (rejected while the template or its project is executing)");
                notes.add(McpToolEnum.EXECUTE_DEFAULT_TEMPLATE.getName() + " and " + McpToolEnum.EXECUTE_DEFAULT_TEMPLATE_FIND_STACK.getName() + " support optional depthLimit parameter (integer >= 0, 0 = no limit) to cap call chain depth for that single execution only (not persisted to template); for a persistent limit set CKE_GEN_CALL_GRAPH_DEPTH_LIMIT via " + McpToolEnum.SAVE_TEMPLATE_CONFIG.getName() + "; recommended 2~3 for hotspot entry methods to prevent output explosion");
                notes.add(McpToolEnum.GET_SYSTEM_INFO.getName() + " returns only app name and MCP protocol version by default; pass includePath=true for output root directory and app root directory path info");
                notes.add("Configuration parameters are updated using merge: only modified parameters are updated, unmodified parameters remain unchanged");
                notes.add("To use configuration parameters: first call " + McpToolEnum.GET_CONFIG_GUIDE.getName() + " to understand the config parameter structure and formats, then call " + McpToolEnum.QUERY_CONFIG.getName() + " (with projectId or templateId) to query config parameter definitions and current values");
                notes.add("When modifying EL expression type configuration parameters, use " + McpToolEnum.QUERY_CONFIG.getName() + " to check the allowedVariables field for available variables and their usage, and use " + McpToolEnum.GET_EL_USAGE.getName() + " (type=common for general guide, type=javacg2 for JavaCG2 guide, type=jacg for JACG guide) to get EL expression usage examples");
                notes.add("Use " + McpToolEnum.GET_EL_USAGE.getName() + " with type parameter: common (EL expression general guide), javacg2 (JavaCG2 expression guide), jacg (JACG expression guide)");
                notes.add("When deciding whether to execute or re-execute static analysis on a project: " +
                        "if the current project has no successful static analysis execution record, static analysis needs to be executed; " +
                        "otherwise, compare the project's most recent compilation time with the most recent successful static analysis execution record. " +
                        "To determine the project's most recent compilation time: " +
                        "jar files: use the file modification time; " +
                        "class files: Gradle project reads the modification time of build/tmp/compileJava/previous-compilation-data.bin file; " +
                        "Maven project scans the modification time of the latest .class file under target/classes directory; " +
                        "if neither exists, scan the modification time of the latest .class file under build/classes/java/main, out/production, bin directories in order; " +
                        "other directories: get the most recent modification time of jar and class files in the directory; " +
                        "do NOT use the directory's own modification time (incremental compilation overwriting files does not update directory mtime). " +
                        "If the most recent compilation time is later than the most recent successful static analysis execution time, static analysis needs to be re-executed");
                notes.add("Database query tools (" + McpToolEnum.QUERY_DB_TABLE_INFO.getName() + ", " + McpToolEnum.QUERY_DB_DATA.getName() + ", " + McpToolEnum.QUERY_METHOD.getName() + ", " + McpToolEnum.QUERY_UNIQUE_CLASS_NAME.getName() + ", " + McpToolEnum.QUERY_4CALLEE.getName() + ", " + McpToolEnum.QUERY_4CALLER.getName() + ") require the project to have completed static analysis first; " + McpToolEnum.QUERY_DB_DATA.getName() + " only allows SELECT queries, INSERT/UPDATE/DELETE/DROP etc. are forbidden");
                notes.add("tools/list gives brief tool descriptions (with [category] tags); this guide (get_usage_guide) gives the full workflow and tool collaboration; consult both. For en-locale clients, tools/list appends an English summary (| EN: ...) per tool.");
                notes.add("When generating SQL via " + McpToolEnum.QUERY_DB_DATA.getName() + " to query code graph data, prefer indexed columns (e.g. method_hash, call_id) as query conditions to avoid full table scans, and use LIMIT as needed to avoid returning too many rows");
            } else {
                notes.add("工具路由：'谁调用 X' → query_4callee（向上）；'X 调用了什么' → query_4caller（向下）；'方法签名/Hash' → query_method；'同名类消歧' → query_unique_class_name；'自定义 SQL 查图谱' → query_db_data；'完整调用链' → execute_default_template（4callee=向上/4caller=向下）。文本搜 → grep；单点跳转/重构 → IDE MCP（如 intellij-index）。JACG 的优势：外部库方法可见 + 跨文件聚合，grep/IDE find-references 做不到。");
                notes.add("兼容性检查无主库模式（compat.nodb.mode=nodb）：query_db_data(methodLevelDb=false) 查询类级 H2（class_*/class_reference 有数据，method_call 为空）；方法级调用关系用 query_4callee/query_4caller/query_method(methodLevelDb=true) 走内存索引；方法级任意 SQL 仅完整方法级主库模式（compat.nodb.mode=db）支持，或传 focusedDb=true + resultDir 查询 deepDiveUnits 生成的 focused 小库");
                notes.add("query_4callee/query_4caller/query_method 查询构造方法时 methodName 使用 <init>（如 java.util.ArrayList:<init>）");
                notes.add("get_system_info 传入 projectId 会返回 compatNoDb 块（parseDir/queryIndexBuilt/heapUsedMb），可用于确认无主库方法级索引是否可用");
                notes.add("响应信封约定：success=true 表示载荷在顶层 data 对象内；success=false 表示调用失败，原因在顶层 error 字段（isError=true，MCP 客户端视为错误，无 data 包裹）。'未找到' 属查询的正常结果：success=true、data.found=false，并附 data.note 说明原因。顶层 error（工具级失败，如参数错误）与 data.errorMessage（执行/分析过程的错误，如 execute_analysis/execute_default_template 执行记录的失败，随 data 返回）是不同层级不同概念，勿混用");
                notes.add("默认模板调用链生成为异步执行，返回执行ID，需要调用 " + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + "（type=call_graph，direction=4callee/4caller，传入execId）查询执行结果");
                notes.add("默认模板根据关键字生成调用堆栈为异步执行，返回执行ID，需要调用 " + McpToolEnum.QUERY_EXECUTION_STATUS.getName() + "（type=find_stack，direction=4callee/4caller，传入execId）查询执行结果");
                notes.add("默认模板根据关键字生成调用堆栈需要指定keywordList参数，用于替换默认模板中关键字配置的占位符 ${place_holder}；根据关键字生成调用堆栈使用 " + McpToolEnum.EXECUTE_DEFAULT_TEMPLATE_FIND_STACK.getName() + " 工具，" + McpToolEnum.EXECUTE_DEFAULT_TEMPLATE.getName() + " 不支持keywordList参数");
                notes.add("项目执行静态分析和模板生成调用链的MCP服务会返回对应的日志文件路径（logFilePath），可用于查看执行过程详情");
                notes.add("项目描述在全局范围内唯一，创建项目前建议先调用 " + McpToolEnum.CHECK_PROJECT_DESCRIPTION.getName() + " 检查");
                notes.add("查询服务端已分析过的所有项目，可调用 " + McpToolEnum.QUERY_ALL_PROJECTS.getName() + " 获取项目列表（含 projectId、描述、项目根目录、应用名称、是否通过MCP创建、创建/更新时间）；在不知项目根目录或不确定项目是否已分析时优先使用，获取 projectId 后再用于代码图谱查询等操作，避免重复创建项目");
                notes.add("项目根目录代表被解析的代码对应项目的根目录，在全局范围内唯一");
                notes.add("当需要对Java项目编译的class文件进行静态分析时，可以在创建项目时指定Maven（如target/classes）、Gradle（如build/classes/java/main）等构建工具生成的编译输出目录作为分析的jar文件路径或目录路径");
                notes.add("执行静态分析后需要等待分析完成，才能执行调用链生成");
                notes.add("每个项目只能有一个向上的默认模板和一个向下的默认模板");
                notes.add("执行默认模板时，入口类/方法支持类名（如 com.example.Controller）或完整方法（如 com.example.Service:processOrder）；服务配置 jacgserver.method.class-method-separator（如 #）后，也可用 com.example.Service#processOrder，: 仍兼容");
                notes.add("默认模板的入口类/方法配置使用占位符，执行时由MCP工具指定实际的入口类/方法");
                notes.add("默认模板的关键字配置也使用占位符，执行时由MCP工具指定实际的关键字（用于根据关键字生成调用堆栈操作）");
                notes.add("默认模板的Set配置 OCFUSE_METHOD_CLASS_4CALLEE/OCFUSE_METHOD_CLASS_4CALLER 不允许修改（前端页面和MCP服务接口都禁止修改）");
                notes.add("模板管理：" + McpToolEnum.QUERY_TEMPLATES.getName() + " 查询项目全部模板（含非默认模板，HTTP 前端创建的也可见），" + McpToolEnum.DELETE_TEMPLATE.getName() + " 删除模板（模板或其项目正在执行时拒绝，删除后不可恢复）");
                notes.add(McpToolEnum.EXECUTE_DEFAULT_TEMPLATE.getName() + "/" + McpToolEnum.EXECUTE_DEFAULT_TEMPLATE_FIND_STACK.getName() + " 支持可选 depthLimit 参数限制调用链深度（大于等于0的整数，0=不限制），仅当次执行生效、不写入模板配置；持久限制经 " + McpToolEnum.SAVE_TEMPLATE_CONFIG.getName() + " 设置 CKE_GEN_CALL_GRAPH_DEPTH_LIMIT；热点入口方法建议设 2~3 防止输出爆炸");
                notes.add(McpToolEnum.GET_SYSTEM_INFO.getName() + " 默认只返回应用名称和MCP协议版本；传入 includePath=true 可获取输出根目录和应用根目录等路径信息");
                notes.add("配置参数修改使用合并方式更新：仅修改传入的配置项，未传入的配置项保持不变");
                notes.add("配置参数使用方式：首先调用 " + McpToolEnum.GET_CONFIG_GUIDE.getName() + " 获取配置参数使用说明（了解参数结构、格式等），再调用 " + McpToolEnum.QUERY_CONFIG.getName() + "（传入projectId或templateId）查询项目或模板的配置参数定义及当前值");
                notes.add("修改表达式类型的配置参数时，需要通过 " + McpToolEnum.QUERY_CONFIG.getName() + " 查看返回的 allowedVariables 字段了解可使用的变量及用法，再通过 " + McpToolEnum.GET_EL_USAGE.getName() + "（type=common获取通用说明，type=javacg2获取JavaCG2表达式说明，type=jacg获取JACG表达式说明）获取表达式使用说明和示例");
                notes.add("通过 " + McpToolEnum.GET_EL_USAGE.getName() + " 的type参数获取不同类型的EL表达式说明：common（EL表达式通用说明）、javacg2（JavaCG2表达式说明）、jacg（JACG表达式说明）");
                notes.add("判断是否需要对当前项目执行静态分析时：若当前项目没有静态分析执行成功的记录，则需要执行静态分析；" +
                        "否则需要比较项目最近编译时间与最近一次成功的静态分析执行记录。" +
                        "获取项目最近编译时间的方法：" +
                        "指定分析jar文件：通过文件修改时间获得最近编译时间；" +
                        "指定分析项目编译目录：Gradle项目读取build/tmp/compileJava/previous-compilation-data.bin文件的修改时间；" +
                        "Maven项目扫描target/classes目录下最新.class文件的修改时间；" +
                        "二者皆不存在时依次扫描build/classes/java/main、out/production、bin等目录下最新.class文件的修改时间；" +
                        "指定分析其他目录：获取目录中jar、class文件的最近修改时间；" +
                        "切勿使用目录本身的修改时间（增量编译覆盖文件不会更新目录mtime）。" +
                        "若项目最近编译时间晚于最近一次成功的静态分析执行时间，则需要重新执行静态分析");
                notes.add("数据库查询工具（" + McpToolEnum.QUERY_DB_TABLE_INFO.getName() + "、" + McpToolEnum.QUERY_DB_DATA.getName() + "、" + McpToolEnum.QUERY_METHOD.getName() + "、" + McpToolEnum.QUERY_UNIQUE_CLASS_NAME.getName() + "、" + McpToolEnum.QUERY_4CALLEE.getName() + "、" + McpToolEnum.QUERY_4CALLER.getName() + "）需要项目完成静态分析后才能查询；" + McpToolEnum.QUERY_DB_DATA.getName() + " 仅允许执行SELECT查询，禁止INSERT/UPDATE/DELETE/DROP等修改操作");
                notes.add("tools/list 给简要工具描述（带 [分类] 标签），本指南（get_usage_guide）给完整 workflow 与工具协作链路，二者互补；英文 locale 客户端 tools/list 会为每个工具追加英文摘要（| EN: ...）。");
                notes.add("项目创建时默认使用H2数据库（嵌入式数据库，无需单独部署），创建项目时无需指定数据库配置参数；H2数据库适合大多数场景，如需使用MySQL或PostgreSQL等其他数据库，可在项目创建后通过 " + McpToolEnum.SAVE_PROJECT_CONFIG.getName() + " 修改 jacgDbConfig 配置参数（将 CDKE_DB_USE_H2 设为 false，并指定 CDKE_DB_DRIVER_NAME、CDKE_DB_URL、CDKE_DB_USERNAME、CDKE_DB_PASSWORD）");
                notes.add("关于配置参数的详细说明、命名规则及格式说明，请调用 " + McpToolEnum.GET_CONFIG_GUIDE.getName() + " 获取");
                notes.add("调用 " + McpToolEnum.QUERY_DB_DATA.getName() + " 生成SQL查询代码图谱数据时，应尽量使用已建索引的列（如 method_hash、call_id 等索引列）作为查询条件，避免全表扫描；并按需使用 LIMIT 限制返回行数，避免返回过多数据");
            }
            data.set(McpResultFields.NOTES, notes);

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }
}
