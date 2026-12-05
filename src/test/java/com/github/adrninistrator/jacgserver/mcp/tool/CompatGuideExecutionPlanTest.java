package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * get_compat_analysis_guide 的 executionPlan 验证（2026-11-04）
 *
 * <p>要求返回机器可读的一次性执行计划：步骤 → 工具 → 参数 → 说明。
 */
public class CompatGuideExecutionPlanTest {

    @Test
    public void testExecutionPlan() {
        GetCompatAnalysisGuideTool tool = new GetCompatAnalysisGuideTool();
        ObjectNode data = tool.buildGuideData();
        JsonNode plan = data.get("executionPlan");
        Assertions.assertNotNull(plan, "缺少 executionPlan");
        Assertions.assertTrue(plan.isArray());
        Assertions.assertEquals(8, plan.size());

        List<String> tools = new ArrayList<>();
        for (JsonNode step : plan) {
            Assertions.assertTrue(step.hasNonNull("seq"));
            Assertions.assertTrue(step.hasNonNull("name"));
            Assertions.assertTrue(step.hasNonNull("tool"));
            Assertions.assertTrue(step.hasNonNull("params"));
            Assertions.assertTrue(step.hasNonNull("note"));
            tools.add(step.get("tool").asText());
        }
        System.out.println("[guide-plan] tools=" + tools);

        Assertions.assertTrue(tools.contains("manage_jdk_env_db"), "缺少环境库预判步骤");
        Assertions.assertTrue(tools.contains("compat_gen_analysis_pack"), "缺少发起检查/深挖步骤");
        Assertions.assertTrue(tools.contains("query_execution_status"), "缺少轮询步骤");
        Assertions.assertTrue(tools.contains("query_db_data"), "缺少读结果步骤");
        Assertions.assertTrue(tools.contains("compat_result_diff"), "缺少复验步骤");
        Assertions.assertTrue(tools.contains("get_compat_analysis_guide"), "缺少出报告步骤");
        // 深挖步骤应带 review 范围
        JsonNode deepDive = plan.get(4);
        Assertions.assertTrue(deepDive.get("params").get("deepDiveUnits").isArray());
        Assertions.assertEquals("review", deepDive.get("params").get("deepDiveUnits").get(0).asText());
        // 复验步骤应为 strict
        JsonNode diff = plan.get(5);
        Assertions.assertTrue(diff.get("params").get("strict").asBoolean());
    }
}