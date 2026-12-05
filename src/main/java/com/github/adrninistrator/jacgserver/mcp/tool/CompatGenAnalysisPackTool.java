package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.exception.BaseException;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.model.vo.CompatAnalysisVO;
import com.github.adrninistrator.jacgserver.service.CompatService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 执行jar兼容性检查并生成AI分析包的 MCP Tool
 *
 * 对指定项目执行兼容性检查（快速模式+分层聚合并生成AI分析包），返回结果目录路径与分析总览摘要。
 * 混合异步执行：检查提交单线程执行器（串行限流）后限时等待——同步等待窗口内完成直接返回完整结果，
 * 超窗返回execId+status=running，通过 query_execution_status(type=compat_check) 轮询执行状态与结果。
 *
 * @author adrninistrator
 * @since 1.1.0
 */
@Component
public class CompatGenAnalysisPackTool implements McpToolHandler {

    private static final Logger logger = LoggerFactory.getLogger(CompatGenAnalysisPackTool.class);

    @Autowired
    private CompatService compatService;

    @Autowired
    private ProjectService projectService;

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.COMPAT_GEN_ANALYSIS_PACK,
                "【最简调用】compat_gen_analysis_pack(projectId=<项目ID>, scope=\"class_and_method\", syncWaitSeconds=0)，"
                        + "之后用 query_execution_status(type=\"compat_check\", projectId=..., execId=...) 轮询至 completed 即可；"
                        + "项目环境库已注册时无需 jdk.dir，无需其他参数。"
                        + "scope 可选 class（仅类级检查）或 class_and_method（类级+方法级检查；方法级解析只执行一次，其数据同时用于类级检查，"
                        + "不会重复 class-mode 解析）；未传 scope 时兼容旧参数 methodLevelCheck。"
                        + "对指定项目执行jar兼容性检查（快速模式：仅类模式写库+类级检查）与分层聚合，生成AI分析包"
                        + "（0.分析总览.md、2.决策单元_带预取证.md、人工确认清单等，结果目录内文件可直接读取研判）。"
                        + "混合异步执行：检查提交单线程执行器（串行限流）后限时等待——同步等待窗口（syncWaitSeconds，默认60秒）内完成"
                        + "直接返回完整结果（含execId）；超窗返回status=running+execId，通过 query_execution_status(type=compat_check, execId)"
                        + " 轮询至completed获取resultDirPath与分析总览摘要。同一项目检查执行中重复调用返回进行中任务信息。"
                        + "检查范围：提供的全部jar/目录（多路径）内所有类的引用均会被检查；检测目录会递归扫描，"
                        + "lib、WEB-INF/lib、BOOT-INF/lib 若在检测目录内会自动包含、无需重复加入；"
                        + "仅依赖库位于检测目录之外时才需追加（OCFULE_JAR_DIR支持多路径，可用save_project_config配置），"
                        + "否则依赖库中确实存在的类会被误报为缺失；包含依赖的fat jar可只加应用jar。依赖自身的缺失引用才会被检查；"
                        + "other_h2_db_path环境库（含JDK环境库）仅作类存在性参照、"
                        + "不检查其内部类的引用，仅适用于只查项目库引用的窄口径场景。"
                        + "项目需要已配置jar_dir（可多路径）；项目类范围默认按构建结构识别，"
                        + "需要自定义时在项目目录_jacg_jar_compatibility/project_class_scope.av配置表达式；"
                        + "OCFULE_COMPATIBILITY_ORGANIZATION_PACKAGE_PREFIX仅用于组织内部组件标签与噪音保护。"
                        + "类级/方法级检查均需要JDK环境库（消除java.*类误报）；可传 jdk.dir（JDK根目录/jmods目录/jre/lib目录）自动生成/复用，"
                        + "jmods目录被单独拷贝、Java方式不支持等需要回退jmod程序的场景可另传 jdk.jmodProgramPath（不传时由javacg2按jmod文件路径自动查找），"
                        + "不传时使用项目已注册或缓存中已有的环境库（均不存在时报错提示传 jdk.dir）："
                        + "环境库已生成则注册后直接执行检查（秒级复用；生成走仅类模式，缓存目录名带_oc后缀，"
                        + "存量无后缀兼容模式库为超集可直接回退复用）；未生成则异步启动生成任务（仅类模式，实测约6分钟）并返回"
                        + "generationExecId（本次不执行检查），通过 query_execution_status(type=jdk_env_db) 轮询至 completed 后"
                        + "再次调用本工具（可不传 jdk.dir）执行检查。同一JDK正在解析中重复传入会提示正在解析并返回进行中任务信息；"
                        + "生成期间缓存目录名为最终目录名加_generating后缀（manage_jdk_env_db的list可见），"
                        + "生成完成后自动重命名为最终目录名，生成中断的残留目录会在下次生成前自动清理。"
                        + "jar未变化时可传skip=true跳过写库加速复跑（传入 ignore.prefixes且未显式指定时默认true）。"
                        + "应用忽略前缀（合并自原compat_ignore_apply工具）：传入 ignore.prefixes后通过通用配置修改通道写入项目忽略EL配置"
                        + "（已存在前缀自动跳过）并执行检查出新包，可用compat_result_diff审计忽略效果；"
                        + "注意忽略原因不写入配置文件（整值通道剥离注释），核实证据请记录在调用方并体现在 ignore.reason（写入服务日志）。"
                        + "方法级深挖（传入deepDiveUnits）：检查出包后对指定决策单元自动推导最小jar集合并生成方法级小库，"
                        + "执行可达性判定（框架入口/应用代码路径/零调用方/已知影响/静态证据不足五类结论——直接回答\"会不会执行到\"），"
                        + "报告写入结果目录focused_db_report.md（每单元jar推导依据/链校验/判定表/SQL查询入口）；"
                        + "元素可为范围关键字（review=需人工确认单元/all=全部链非空单元）或\"优先级|顶层入口类|缺失根包\"格式的"
                        + "显式单元key（与4.人工确认清单口径一致）；深挖失败不影响检查结果。"
                        + "返回结果目录路径与分析总览摘要；nextAction指示下一步（poll_jdk_env_db=先轮询环境库生成任务、完成后再调用；"
                        + "poll_compat_check=轮询检查执行状态；null=已同步完成）（传 jdk.dir 时另返回jdkEnvDbPath、jdkEnvDbGenerated与生成任务信息；"
                        + "传deepDiveUnits时另返回focusedReportPath与focusedUnitNum）。"
                        + McpMessages.COMPAT_RESULT_ANALYSIS_GUIDE
                        + "【最终报告标准】生成最终分析报告前调用 get_compat_analysis_guide 获取标准（读取顺序/人工查看判定/定级定义/MD报告模板/硬性要求）并按模板输出。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true)
                .addObjectProperty(McpParamEnum.UPGRADE_PACKAGES,
                        "升级前后全量发布包（可选）：对象 {old, new}，支持目录、.tar/.tar.gz/.tgz/.zip 或单个 jar；"
                                + "old 自动解压并设置 compat.baseline.dir，new 自动解压并按 compat.package.jar.relative.paths 更新项目 jar 路径",
                        false, new McpToolDefinition("upgradePackages", "")
                                .addProperty("old", "string", "升级前全量发布包路径", false)
                                .addProperty("new", "string", "升级后全量发布包路径", false))
                .addProperty(McpParamEnum.SKIP, "boolean", "是否跳过写库步骤（jar未变化时复跑加速，默认false；传 ignore.prefixes 且未显式指定时默认true）", false)
                .addObjectProperty(McpParamEnum.JDK,
                        "JDK 环境库参数（可选）：对象 {dir, jmodProgramPath}；dir 为 JDK 根目录/jmods/jre/lib，"
                                + "传入时自动生成/复用并注册；不传时使用项目已注册或缓存环境库",
                        false, new McpToolDefinition("jdk", "")
                                .addProperty("dir", "string", "JDK根目录/jmods目录/jre/lib目录", false)
                                .addProperty("jmodProgramPath", "string", "jmod程序完整路径（仅在Java方式不支持时回退使用）", false))
                .addProperty(McpParamEnum.SYNC_WAIT_SECONDS, "integer",
                        "同步等待窗口秒数（可选，默认60：窗口内完成直接返回完整结果；超窗转异步返回execId+status=running，"
                                + "通过query_execution_status(type=compat_check)轮询；传0为纯异步）", false)
                .addObjectProperty(McpParamEnum.IGNORE,
                        "忽略参数（可选）：对象 {prefixes, reason}；prefixes 写入项目忽略EL并复跑，只写已核实前缀",
                        false, new McpToolDefinition("ignore", "")
                                .addArrayProperty("prefixes", "string", "需要忽略的包名/类名前缀列表（包前缀必须以.结尾；类前缀写完整类名）", false)
                                .addProperty("reason", "string", "忽略原因说明（仅写入服务日志）", false))
                .addArrayProperty(McpParamEnum.DEEP_DIVE_UNITS, "string",
                        "方法级深挖的决策单元列表（可选）：review/all 或 \"优先级|顶层入口类|缺失根包\"；"
                                + "传入时检查出包后执行 focused 深挖，报告为结果目录 focused_db_report.md", false)
                .addProperty(McpParamEnum.SCOPE, "string",
                        "执行范围（可选）：class=仅类级检查；class_and_method=类级+方法级检查（默认 class；"
                                + "兼容旧参数 methodLevelCheck，仍可传但不再在 schema 中展示）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }

        if (!projectService.projectExists(projectId)) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
        }

        Boolean skip = McpToolHelper.getBooleanArg(arguments, McpParamEnum.SKIP);
        // 合并参数：jdk {dir, jmodProgramPath}；兼容旧平铺参数
        JsonNode jdkNode = arguments.get(McpParamEnum.JDK.getName());
        String jdkDir = McpToolHelper.getStringArg(jdkNode, "dir");
        if (jdkDir == null) {
            jdkDir = McpToolHelper.getStringArg(arguments, McpParamEnum.JDK_DIR);
        }
        String jmodProgramPath = McpToolHelper.getStringArg(jdkNode, "jmodProgramPath");
        if (jmodProgramPath == null) {
            jmodProgramPath = McpToolHelper.getStringArg(arguments, McpParamEnum.JMOD_PROGRAM_PATH);
        }
        Long syncWaitSeconds = McpToolHelper.getLongArg(arguments, McpParamEnum.SYNC_WAIT_SECONDS);
        Long syncWaitMillis = syncWaitSeconds == null ? null : syncWaitSeconds * 1000;
        // 合并参数：ignore {prefixes, reason}；兼容旧平铺参数
        JsonNode ignoreNode = arguments.get(McpParamEnum.IGNORE.getName());
        List<String> ignoreEntries = McpToolHelper.getStringArrayArg(ignoreNode, "prefixes");
        if (ignoreEntries == null) {
            ignoreEntries = McpToolHelper.getStringArrayArg(arguments, McpParamEnum.IGNORE_ENTRIES);
        }
        String ignoreReason = McpToolHelper.getStringArg(ignoreNode, "reason");
        if (ignoreReason == null) {
            ignoreReason = McpToolHelper.getStringArg(arguments, McpParamEnum.IGNORE_REASON);
        }
        if (jdkNode == null && (McpToolHelper.getStringArg(arguments, McpParamEnum.JDK_DIR) != null
                || McpToolHelper.getStringArg(arguments, McpParamEnum.JMOD_PROGRAM_PATH) != null)) {
            logger.warn("compat_gen_analysis_pack 使用了已弃用的平铺参数 jdkDir/jmodProgramPath，建议改用 jdk:{dir,jmodProgramPath}");
        }
        if (ignoreNode == null && (McpToolHelper.getStringArrayArg(arguments, McpParamEnum.IGNORE_ENTRIES) != null
                || McpToolHelper.getStringArg(arguments, McpParamEnum.IGNORE_REASON) != null)) {
            logger.warn("compat_gen_analysis_pack 使用了已弃用的平铺参数 ignoreEntries/ignoreReason，建议改用 ignore:{prefixes,reason}");
        }
        List<String> deepDiveUnits = McpToolHelper.getStringArrayArg(arguments, McpParamEnum.DEEP_DIVE_UNITS);
        Boolean legacyMethodLevelCheck = McpToolHelper.getBooleanArg(arguments, McpParamEnum.METHOD_LEVEL_CHECK);
        Boolean methodLevelCheck;
        String scope = McpToolHelper.getStringArg(arguments, McpParamEnum.SCOPE);
        if (scope != null && !scope.trim().isEmpty()) {
            String normalizedScope = scope.trim().toLowerCase();
            if (legacyMethodLevelCheck != null) {
                logger.warn("compat_gen_analysis_pack 同时传了 scope 与 methodLevelCheck，scope 优先");
            }
            if ("class".equals(normalizedScope)) {
                methodLevelCheck = false;
            } else if ("class_and_method".equals(normalizedScope) || "class+method".equals(normalizedScope)
                    || "all".equals(normalizedScope)) {
                methodLevelCheck = true;
            } else {
                return McpToolHelper.createOperationFailResult(
                        "scope 参数非法: " + scope + "，可选值: class、class_and_method");
            }
        } else if (legacyMethodLevelCheck != null) {
            methodLevelCheck = legacyMethodLevelCheck;
            logger.warn("compat_gen_analysis_pack 使用了已弃用的参数 methodLevelCheck，建议改用 scope");
        } else {
            // 保持旧默认：仅类级检查
            methodLevelCheck = false;
        }

        try {
            // 升级前后全量包（可选）：合并参数 upgradePackages {old, new}；兼容旧平铺参数
            JsonNode upgradeNode = arguments.get(McpParamEnum.UPGRADE_PACKAGES.getName());
            String oldPackagePath = McpToolHelper.getStringArg(upgradeNode, "old");
            if (oldPackagePath == null) {
                oldPackagePath = McpToolHelper.getStringArg(arguments, McpParamEnum.OLD_PACKAGE_PATH);
            }
            String newPackagePath = McpToolHelper.getStringArg(upgradeNode, "new");
            if (newPackagePath == null) {
                newPackagePath = McpToolHelper.getStringArg(arguments, McpParamEnum.NEW_PACKAGE_PATH);
            }
            if ((oldPackagePath != null && !oldPackagePath.trim().isEmpty())
                    || (newPackagePath != null && !newPackagePath.trim().isEmpty())) {
                compatService.prepareUpgradePackages(projectId, oldPackagePath, newPackagePath);
            }
            CompatAnalysisVO vo = compatService.executeCompatAnalysis(projectId, skip, jdkDir, syncWaitMillis,
                    ignoreEntries, ignoreReason, deepDiveUnits, methodLevelCheck, jmodProgramPath);
            return McpToolHelper.createDataJsonResult(vo);
        } catch (BaseException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }
}
