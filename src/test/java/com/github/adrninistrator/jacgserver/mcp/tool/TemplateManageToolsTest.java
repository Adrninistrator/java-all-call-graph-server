package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.exception.ConfigException;
import com.github.adrninistrator.jacgserver.exception.ExecuteException;
import com.github.adrninistrator.jacgserver.model.vo.TemplateVO;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import com.github.adrninistrator.jacgserver.service.TemplateService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * QueryTemplatesTool / DeleteTemplateTool 单元测试（不启动 Spring 上下文）
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("query_templates / delete_template 工具逻辑")
public class TemplateManageToolsTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PID = "20260101000000001";
    private static final String TID = "default_template_4ee";

    @Mock
    private TemplateService templateService;

    @Mock
    private ProjectService projectService;

    @InjectMocks
    private QueryTemplatesTool queryTemplatesTool;

    @InjectMocks
    private DeleteTemplateTool deleteTemplateTool;

    private JsonNode readText(JsonNode result) throws Exception {
        assertTrue(result.has("content"));
        return MAPPER.readTree(result.get("content").get(0).get("text").asText());
    }

    private ObjectNode args(String projectId, String templateId) {
        ObjectNode a = MAPPER.createObjectNode();
        if (projectId != null) {
            a.put("projectId", projectId);
        }
        if (templateId != null) {
            a.put("templateId", templateId);
        }
        return a;
    }

    private TemplateVO templateVO(String templateId, boolean isDefault) {
        TemplateVO vo = new TemplateVO();
        vo.setTemplateId(templateId);
        vo.setProjectId(PID);
        vo.setDescription(templateId);
        vo.setDirection("4callee");
        vo.setDefaultTemplate(isDefault);
        vo.setCreateTime("2026-01-01 00:00:00");
        return vo;
    }

    // ==================== query_templates ====================

    @Test
    @DisplayName("query_templates 缺 projectId → success=false 且 isError 缺省(false)")
    void queryTemplatesProjectIdEmpty() throws Exception {
        JsonNode response = readText(queryTemplatesTool.handle(args(null, null)));
        assertFalse(response.get("success").asBoolean());
    }

    @Test
    @DisplayName("query_templates 项目不存在 → success=false")
    void queryTemplatesProjectNotFound() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(false);
        JsonNode response = readText(queryTemplatesTool.handle(args(PID, null)));
        assertFalse(response.get("success").asBoolean());
        assertTrue(response.get("error").asText().contains("项目不存在"));
    }

    @Test
    @DisplayName("query_templates 正常返回 rows（含 isDefaultTemplate 字段）")
    void queryTemplatesOk() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        when(templateService.listTemplates(PID)).thenReturn(Arrays.asList(
                templateVO("default_template_4ee", true), templateVO("20260102000000002", false)));
        JsonNode response = readText(queryTemplatesTool.handle(args(PID, null)));
        assertTrue(response.get("success").asBoolean());
        assertEquals(2, response.get("data").get("totalCount").asInt());
        JsonNode rows = response.get("data").get("rows");
        assertEquals(2, rows.size());
        assertTrue(rows.get(0).get("isDefaultTemplate").asBoolean());
        assertFalse(rows.get(1).get("isDefaultTemplate").asBoolean());
        assertEquals("4callee", rows.get(0).get("direction").asText());
    }

    @Test
    @DisplayName("query_templates 空列表 → totalCount=0 且 rows 为空数组")
    void queryTemplatesEmpty() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        when(templateService.listTemplates(PID)).thenReturn(Collections.emptyList());
        JsonNode response = readText(queryTemplatesTool.handle(args(PID, null)));
        assertTrue(response.get("success").asBoolean());
        assertEquals(0, response.get("data").get("totalCount").asInt());
        assertTrue(response.get("data").get("rows").isArray());
    }

    // ==================== delete_template ====================

    @Test
    @DisplayName("delete_template 缺 templateId → success=false")
    void deleteTemplateIdEmpty() throws Exception {
        JsonNode response = readText(deleteTemplateTool.handle(args(PID, null)));
        assertFalse(response.get("success").asBoolean());
    }

    @Test
    @DisplayName("delete_template 正常删除 → deleted:true 且调用服务层")
    void deleteTemplateOk() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        JsonNode response = readText(deleteTemplateTool.handle(args(PID, TID)));
        assertTrue(response.get("success").asBoolean());
        assertTrue(response.get("data").get("deleted").asBoolean());
        assertEquals(TID, response.get("data").get("templateId").asText());
        verify(templateService).deleteTemplate(PID, TID);
    }

    @Test
    @DisplayName("delete_template 模板执行中（服务层业务异常）→ success=false 且 isError 缺省(false)")
    void deleteTemplateExecuting() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        doThrow(new ExecuteException("模板正在执行调用链生成，请稍后再试"))
                .when(templateService).deleteTemplate(PID, TID);
        JsonNode result = deleteTemplateTool.handle(args(PID, TID));
        // 业务失败：isError 不应置 true（确定性失败）
        assertFalse(result.has("isError") && result.get("isError").asBoolean());
        JsonNode response = readText(result);
        assertFalse(response.get("success").asBoolean());
        assertTrue(response.get("error").asText().contains("正在执行"));
    }

    @Test
    @DisplayName("delete_template 模板不存在 → success=false")
    void deleteTemplateNotFound() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        doThrow(new ConfigException("模板不存在: " + TID))
                .when(templateService).deleteTemplate(PID, TID);
        JsonNode response = readText(deleteTemplateTool.handle(args(PID, TID)));
        assertFalse(response.get("success").asBoolean());
        assertTrue(response.get("error").asText().contains("模板不存在"));
    }
}
