package com.github.adrninistrator.jacgserver.mcp.tool;

import com.adrninistrator.jacg.compatibility.NoiseCategoryEnum;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.CompatAnalysisStandard;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import org.springframework.stereotype.Component;

/**
 * 兼容性检查 AI 分析标准 MCP Tool（2026-10-19）
 * <p>
 * AI 生成类/方法级兼容性检测最终结果时调用本工具获取标准要求：
 * 结果文件读取顺序（类级/方法级）、哪些数据需要人工查看（判定标准）、定级定义、最终MD报告模板、硬性要求。
 * 该接口仅提供MCP服务方式调用，不提供HTTP接口。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class GetCompatAnalysisGuideTool implements McpToolHandler {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.GET_COMPAT_ANALYSIS_GUIDE,
                "获取兼容性检查 AI 分析标准（生成类/方法级兼容性检测最终结果时必须遵循）。"
                        + "返回 quickStart（最简执行流程，按此即可完成完整检查，无需额外参数）："
                        + "①结果文件读取顺序（类级resultDirPath/方法级methodLevelResultDirPath）；"
                        + "②哪些数据需要人工查看（必看A级/优先级原则/按缺失根包聚合/可跳过清单/catch守护与入口类列语义/判定动作）；"
                        + "③定级定义（A必须确认/B建议确认/C可降级/D噪音）；"
                        + "④最终MD报告模板（七章节结构，含结论摘要/分级清单/证据路径/配置变更/局限）；"
                        + "⑤硬性要求（证据引用/不得计入项/needs-runtime-check/ignoreEntries红线等）；"
                        + "⑥噪音类别字典（名称/判定依据/包前缀白名单，报告中的类别名以此为准）；"
                        + "⑦executionPlan（一次性执行计划：步骤→工具→参数→说明，含环境库预判/检查/轮询/读结果/深挖/复验/报告/查询）。"
                        + "典型流程：compat_gen_analysis_pack → query_execution_status轮询 → 本工具取标准 → 按标准读取结果文件分析 → 按模板输出最终报告。");
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        return McpToolHelper.createDataJsonResult(buildGuideData());
    }

    // 构建标准内容（抽离便于单测）
    ObjectNode buildGuideData() {
        ObjectNode data = objectMapper.createObjectNode();
        // 最简执行流程：新会话按此即可完成完整检查，无需复杂提示词
        java.util.List<String> quickStart = new java.util.ArrayList<>();
        quickStart.add("1) 确认项目ID（未知时调用 query_all_projects）；项目需已配置 jar 目录，环境库已注册时无需 jdkDir。"
                + "首次执行前可用 manage_jdk_env_db(action=\"plan\", jdkDir=...) 预判环境库是否已存在与预计耗时（不实际生成）。"
                + "如果输入是 .tar/.tar.gz/.tgz/.zip，先调用 unpack_compat_input(archivePath) 解压，把返回的 suggestedJarPaths 作为 jarPaths 传 create_project。");
        quickStart.add("2) 调用 compat_gen_analysis_pack(projectId, scope=\"class_and_method\", syncWaitSeconds=0)，记录 execId。");
        quickStart.add("3) 用 query_execution_status(type=\"compat_check\", projectId, execId) 轮询至 completed；记录 duration、resultDirPath、methodLevelResultDirPath。");
        quickStart.add("4) 按 readingOrderClassLevel / readingOrderMethodLevel 读取结果文件，按 reportTemplate 输出最终报告。");
        quickStart.add("5) 两期结果对比调用 compat_result_diff(oldResultDir, newResultDir)；需要逐文件完全一致（a.* 存在性/catch 守卫后缀/c.* 顺序）时加 strict=true，看 strictPassed 与差异文件列表；方法级固定查询用 query_4callee/query_4caller/query_method(methodLevelDb=true)。");
        quickStart.add("说明：默认无主库模式不支持 query_db_data 任意SQL；需要任意SQL时使用完整主库模式（项目配置 compat.nodb.mode=db）。");
        data.set("quickStart", toArrayNode(quickStart));
        // 2026-11-04：一次性执行计划（机器可读步骤+工具+参数），AI 照此执行即可，减少人工补充要求
        data.set("executionPlan", genExecutionPlan());
        data.set("readingOrderClassLevel", toArrayNode(CompatAnalysisStandard.READING_ORDER_CLASS_LEVEL));
        data.set("readingOrderMethodLevel", toArrayNode(CompatAnalysisStandard.READING_ORDER_METHOD_LEVEL));
        data.set("reviewCriteria", toArrayNode(CompatAnalysisStandard.REVIEW_CRITERIA));
        data.set("gradingDefinitions", toArrayNode(CompatAnalysisStandard.GRADING_DEFINITIONS));
        data.put("reportTemplate", CompatAnalysisStandard.REPORT_TEMPLATE);
        data.set("hardRules", toArrayNode(CompatAnalysisStandard.HARD_RULES));
        // 2026-10-23 T10：噪音类别字典（名称/判定依据/包前缀白名单），避免AI自创类别名
        ArrayNode noiseCategories = objectMapper.createArrayNode();
        for (NoiseCategoryEnum noiseCategory : NoiseCategoryEnum.values()) {
            ObjectNode categoryNode = objectMapper.createObjectNode();
            categoryNode.put("category", noiseCategory.getCategoryName());
            categoryNode.put("reason", noiseCategory.getReason());
            categoryNode.set("prefixes", objectMapper.valueToTree(noiseCategory.getEePackagePrefixes()));
            noiseCategories.add(categoryNode);
        }
        data.set("noiseCategories", noiseCategories);
        data.put("note", "最终报告必须按reportTemplate的七章节结构生成，且遵守hardRules；"
                + "方法级读取顺序仅在执行了方法级检查（methodLevelResultDirPath非空）时适用；"
                + "可达性判定(自动)列空白说明未启用compat.auto.deep.dive（可传deepDiveUnits显式补判）");
        return data;
    }

    /**
     * 生成一次性执行计划（步骤 → 工具 → 参数 → 说明）
     */
    private ArrayNode genExecutionPlan() {
        ArrayNode plan = objectMapper.createArrayNode();

        ObjectNode planParams = objectMapper.createObjectNode();
        planParams.put("action", "plan");
        planParams.put("jdkDir", "<JDK根目录>");
        plan.add(genPlanStep(0, "预判环境库", "manage_jdk_env_db", planParams,
                "首次执行或不确定环境库是否存在时调用；返回 classLevelReady/methodLevelReady 与 nextAction，不实际生成"));

        ObjectNode checkParams = objectMapper.createObjectNode();
        checkParams.put("projectId", "<projectId>");
        checkParams.put("scope", "class_and_method");
        checkParams.put("syncWaitSeconds", 0);
        plan.add(genPlanStep(1, "发起检查", "compat_gen_analysis_pack", checkParams,
                "类级+方法级一次执行；环境库未生成时会先异步生成并返回 generationExecId"));

        ObjectNode pollParams = objectMapper.createObjectNode();
        pollParams.put("type", "compat_check");
        pollParams.put("projectId", "<projectId>");
        pollParams.put("execId", "<execId>");
        plan.add(genPlanStep(2, "轮询状态", "query_execution_status", pollParams,
                "返回 nextAction=poll_jdk_env_db 时先轮询 type=jdk_env_db，完成后重新发起检查；completed 时返回 nextActions"));

        ObjectNode readParams = objectMapper.createObjectNode();
        readParams.put("compatUnits", true);
        readParams.put("resultDir", "<resultDirPath>");
        plan.add(genPlanStep(3, "读结果", "query_db_data", readParams,
                "结构化决策单元；同时按 readingOrderClassLevel/MethodLevel 逐文件读取"));

        ObjectNode deepDiveParams = objectMapper.createObjectNode();
        deepDiveParams.put("projectId", "<projectId>");
        deepDiveParams.set("deepDiveUnits", objectMapper.valueToTree(java.util.Collections.singletonList("review")));
        deepDiveParams.put("syncWaitSeconds", 0);
        plan.add(genPlanStep(4, "深挖可达性", "compat_gen_analysis_pack", deepDiveParams,
                "对需人工确认的单元做可达性判定；无需深挖时可跳过"));

        ObjectNode diffParams = objectMapper.createObjectNode();
        diffParams.put("projectId", "<projectId>");
        diffParams.put("oldResultDir", "<上一期resultDirPath>");
        diffParams.put("newResultDir", "<本期resultDirPath>");
        diffParams.put("strict", true);
        plan.add(genPlanStep(5, "复验对比", "compat_result_diff", diffParams,
                "修复/忽略后必做；strict=true 覆盖 a.* 存在性、catch 后缀、c.* 顺序"));

        ObjectNode reportParams = objectMapper.createObjectNode();
        plan.add(genPlanStep(6, "出报告", "get_compat_analysis_guide", reportParams,
                "按七章模板与 hardRules 生成报告；每条结论带证据，需运行期验证的标 needs-runtime-check"));

        ObjectNode queryParams = objectMapper.createObjectNode();
        queryParams.put("methodLevelDb", true);
        plan.add(genPlanStep(7, "调用关系查询（可选）", "query_4callee / query_4caller", queryParams,
                "方法级复核时补充调用关系与参数；query_db_data 任意SQL 仅完整主库模式可用"));
        return plan;
    }

    private ObjectNode genPlanStep(int seq, String name, String tool, ObjectNode params, String note) {
        ObjectNode step = objectMapper.createObjectNode();
        step.put("seq", seq);
        step.put("name", name);
        step.put("tool", tool);
        step.set("params", params);
        step.put("note", note);
        return step;
    }

    private ArrayNode toArrayNode(java.util.List<String> list) {
        ArrayNode arrayNode = objectMapper.createArrayNode();
        for (String item : list) {
            arrayNode.add(item);
        }
        return arrayNode;
    }
}