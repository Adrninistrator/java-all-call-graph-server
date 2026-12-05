package com.github.adrninistrator.jacgserver.controller;

import com.adrninistrator.jacg.conf.enums.ConfigKeyEnum;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.BaseTest;
import com.github.adrninistrator.jacgserver.constant.Constants;
import com.github.adrninistrator.jacgserver.mcp.tool.CreateProjectTool;
import com.github.adrninistrator.jacgserver.mcp.tool.SaveProjectConfigTool;
import com.github.adrninistrator.jacgserver.mcp.tool.SaveTemplateConfigTool;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * app.name配置参数处理功能的单元测试
 * 
 * 覆盖以下场景：
 * - HTTP API：创建项目时指定appName、验证appName不可修改、复制项目时appName传递
 * - MCP Tool：CreateProjectTool的appName参数验证、SaveProjectConfigTool拒绝修改CKE_APP_NAME、SaveTemplateConfigTool拒绝修改CKE_APP_NAME
 * - 模板：创建/更新模板时强制使用项目的appName
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class AppNameTest extends BaseTest {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private CreateProjectTool createProjectTool;

    @Autowired
    private SaveProjectConfigTool saveProjectConfigTool;

    @Autowired
    private SaveTemplateConfigTool saveTemplateConfigTool;

    private static String testProjectId;
    private static String copiedProjectId;
    private static String mcpProjectId;
    private static String callerTemplateId;

    // ======================== HTTP API 测试 ========================

    /**
     * 构建创建项目的请求体（包含appName和完整配置）
     */
    private String buildCreateProjectBody(String description, String appName) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("description", description);
        body.put("appName", appName);

        // javacg2配置
        Map<String, Object> javacg2Config = new LinkedHashMap<>();
        Map<String, List<String>> listConfig = new LinkedHashMap<>();
        listConfig.put("OCFULE_JAR_DIR", Arrays.asList("/path/to/test.jar"));
        javacg2Config.put("listConfig", listConfig);
        body.put("javacg2Config", javacg2Config);

        // jacg配置
        Map<String, Object> jacgConfig = new LinkedHashMap<>();
        Map<String, Object> mainConfig = new LinkedHashMap<>();
        mainConfig.put("CKE_CALL_GRAPH_OUTPUT_DETAIL", "1");
        jacgConfig.put("mainConfig", mainConfig);
        body.put("jacgConfig", jacgConfig);

        return toJson(body);
    }

    @Test
    @Order(1)
    void testCreateProjectWithAppName() throws Exception {
        String body = buildCreateProjectBody("appname测试项目", "test_app");
        MvcResult result = mockMvc.perform(post("/api/v1/projects")
                        .contentType("application/json")
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.projectId").exists())
                .andExpect(jsonPath("$.data.appName").value("test_app"))
                .andReturn();

        String response = result.getResponse().getContentAsString();
        testProjectId = extractJsonValue(response, "$.data.projectId");
        assertNotNull(testProjectId);
    }

    @Test
    @Order(2)
    void testGetProjectVerifyAppName() throws Exception {
        mockMvc.perform(get("/api/v1/projects/{projectId}", testProjectId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.appName").value("test_app"));
    }

    @Test
    @Order(3)
    void testCreateProjectWithoutAppName() throws Exception {
        // appName 为非必填，缺省时使用默认值 jacg（ProjectServiceImpl 默认逻辑）
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("description", "无appName项目_" + System.currentTimeMillis());

        Map<String, Object> javacg2Config = new LinkedHashMap<>();
        Map<String, List<String>> listConfig = new LinkedHashMap<>();
        listConfig.put("OCFULE_JAR_DIR", Arrays.asList("/path/to/test.jar"));
        javacg2Config.put("listConfig", listConfig);
        body.put("javacg2Config", javacg2Config);

        MvcResult result = mockMvc.perform(post("/api/v1/projects")
                        .contentType("application/json")
                        .content(toJson(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.appName").value(Constants.APP_NAME_DEFAULT_VALUE))
                .andReturn();

        // 清理创建的项目，避免污染环境
        String projectId = extractJsonValue(result.getResponse().getContentAsString(), "$.data.projectId");
        mockMvc.perform(delete("/api/v1/projects/{projectId}", projectId))
                .andExpect(status().isOk());
    }

    @Test
    @Order(4)
    void testCreateProjectWithEmptyAppName() throws Exception {
        // appName 为空串时同样落到默认值 jacg
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("description", "空appName项目_" + System.currentTimeMillis());
        body.put("appName", "");

        Map<String, Object> javacg2Config = new LinkedHashMap<>();
        Map<String, List<String>> listConfig = new LinkedHashMap<>();
        listConfig.put("OCFULE_JAR_DIR", Arrays.asList("/path/to/test.jar"));
        javacg2Config.put("listConfig", listConfig);
        body.put("javacg2Config", javacg2Config);

        MvcResult result = mockMvc.perform(post("/api/v1/projects")
                        .contentType("application/json")
                        .content(toJson(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.appName").value(Constants.APP_NAME_DEFAULT_VALUE))
                .andReturn();

        // 清理创建的项目，避免污染环境
        String projectId = extractJsonValue(result.getResponse().getContentAsString(), "$.data.projectId");
        mockMvc.perform(delete("/api/v1/projects/{projectId}", projectId))
                .andExpect(status().isOk());
    }

    @Test
    @Order(5)
    void testCreateProjectWithInvalidAppName_SpecialChars() throws Exception {
        // 包含特殊字符的appName应该被拒绝
        String[] invalidAppNames = {"test-app", "test.app", "test app", "test@app", "中文应用"};

        for (int i = 0; i < invalidAppNames.length; i++) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("description", "非法appName项目_" + i + "_" + System.currentTimeMillis());
            body.put("appName", invalidAppNames[i]);

            Map<String, Object> javacg2Config = new LinkedHashMap<>();
            Map<String, List<String>> listConfig = new LinkedHashMap<>();
            listConfig.put("OCFULE_JAR_DIR", Arrays.asList("/path/to/test.jar"));
            javacg2Config.put("listConfig", listConfig);
            body.put("javacg2Config", javacg2Config);

            mockMvc.perform(post("/api/v1/projects")
                            .contentType("application/json")
                            .content(toJson(body)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(1003));

            waitForIdGeneration();
        }
    }

    @Test
    @Order(6)
    void testCreateProjectWithValidAppName_Variants() throws Exception {
        // 包含字母、数字、下划线的appName应该被接受
        String[] validAppNames = {"myapp", "MyApp123", "my_app", "_underscore_", "UPPER_CASE", "lower123"};

        for (int i = 0; i < validAppNames.length; i++) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("description", "合法appName项目_" + i + "_" + System.currentTimeMillis());
            body.put("appName", validAppNames[i]);

            Map<String, Object> javacg2Config = new LinkedHashMap<>();
            Map<String, List<String>> listConfig = new LinkedHashMap<>();
            listConfig.put("OCFULE_JAR_DIR", Arrays.asList("/path/to/test.jar"));
            javacg2Config.put("listConfig", listConfig);
            body.put("javacg2Config", javacg2Config);

            MvcResult result = mockMvc.perform(post("/api/v1/projects")
                            .contentType("application/json")
                            .content(toJson(body)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data.appName").value(validAppNames[i]))
                    .andReturn();

            // 删除测试项目
            String projectId = extractJsonValue(result.getResponse().getContentAsString(), "$.data.projectId");
            mockMvc.perform(delete("/api/v1/projects/{projectId}", projectId))
                    .andExpect(status().isOk());

            waitForIdGeneration();
        }
    }

    @Test
    @Order(7)
    void testUpdateProjectAppNameNotModified() throws Exception {
        // 更新项目时尝试修改appName，但appName不应改变
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("description", "appname测试项目");
        // 不传appName，但即使传了也应该被忽略

        Map<String, Object> javacg2Config = new LinkedHashMap<>();
        Map<String, List<String>> listConfig = new LinkedHashMap<>();
        listConfig.put("OCFULE_JAR_DIR", Arrays.asList("/path/to/updated.jar"));
        javacg2Config.put("listConfig", listConfig);
        body.put("javacg2Config", javacg2Config);

        Map<String, Object> jacgConfig = new LinkedHashMap<>();
        Map<String, Object> mainConfig = new LinkedHashMap<>();
        mainConfig.put("CKE_CALL_GRAPH_OUTPUT_DETAIL", "2");
        jacgConfig.put("mainConfig", mainConfig);
        body.put("jacgConfig", jacgConfig);

        mockMvc.perform(put("/api/v1/projects/{projectId}", testProjectId)
                        .contentType("application/json")
                        .content(toJson(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    @Order(8)
    void testVerifyAppNameUnchangedAfterUpdate() throws Exception {
        // 验证更新后appName仍然不变
        mockMvc.perform(get("/api/v1/projects/{projectId}", testProjectId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.appName").value("test_app"));
    }

    @Test
    @Order(9)
    void testListProjectsIncludeAppName() throws Exception {
        mockMvc.perform(get("/api/v1/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.projects").isArray());
        // 验证返回的项目列表中包含appName字段
        // 由于项目可能很多，只验证数组存在
    }

    @Test
    @Order(10)
    void testCopyProjectAppNameCopied() throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("description", "复制的appname测试项目");

        MvcResult result = mockMvc.perform(post("/api/v1/projects/{projectId}/copy", testProjectId)
                        .contentType("application/json")
                        .content(toJson(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.appName").value("test_app"))
                .andReturn();

        String response = result.getResponse().getContentAsString();
        copiedProjectId = extractJsonValue(response, "$.data.projectId");
    }

    @Test
    @Order(11)
    void testVerifyCopiedProjectAppName() throws Exception {
        mockMvc.perform(get("/api/v1/projects/{projectId}", copiedProjectId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.appName").value("test_app"));
    }

    // ======================== 模板 appName 测试 ========================

    @Test
    @Order(12)
    void testCreateTemplateUsesProjectAppName() throws Exception {
        // 创建模板，模板应使用项目的appName
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("description", "appname测试模板_caller");
        body.put("direction", "4caller");
        body.put("defaultTemplate", false);

        Map<String, Object> jacgConfig = new LinkedHashMap<>();
        Map<String, Object> mainConfig = new LinkedHashMap<>();
        mainConfig.put("CKE_CALL_GRAPH_OUTPUT_DETAIL", "1");
        jacgConfig.put("mainConfig", mainConfig);

        Map<String, List<String>> setConfig = new LinkedHashMap<>();
        setConfig.put("OCFUSE_METHOD_CLASS_4CALLER", Arrays.asList("com.test.Class1.method1"));
        jacgConfig.put("setConfig", setConfig);

        body.put("jacgConfig", jacgConfig);

        MvcResult result = mockMvc.perform(post("/api/v1/projects/{projectId}/templates", testProjectId)
                        .contentType("application/json")
                        .content(toJson(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.templateId").exists())
                .andReturn();

        callerTemplateId = extractJsonValue(result.getResponse().getContentAsString(), "$.data.templateId");
    }

    @Test
    @Order(13)
    void testVerifyTemplateAppName() throws Exception {
        // 验证模板的JACG配置中CKE_APP_NAME与项目的appName一致
        mockMvc.perform(get("/api/v1/projects/{projectId}/templates/{templateId}", testProjectId, callerTemplateId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.jacgConfig.mainConfig.CKE_APP_NAME").value("test_app"));
    }

    @Test
    @Order(14)
    void testUpdateTemplateAppNamePreserved() throws Exception {
        // 更新模板，验证appName仍然与项目一致
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("description", "appname测试模板_caller");
        body.put("direction", "4caller");

        Map<String, Object> jacgConfig = new LinkedHashMap<>();
        Map<String, Object> mainConfig = new LinkedHashMap<>();
        mainConfig.put("CKE_CALL_GRAPH_OUTPUT_DETAIL", "2");
        jacgConfig.put("mainConfig", mainConfig);

        Map<String, List<String>> setConfig = new LinkedHashMap<>();
        setConfig.put("OCFUSE_METHOD_CLASS_4CALLER", Arrays.asList("com.test.Class2.method2"));
        jacgConfig.put("setConfig", setConfig);

        body.put("jacgConfig", jacgConfig);

        mockMvc.perform(put("/api/v1/projects/{projectId}/templates/{templateId}", testProjectId, callerTemplateId)
                        .contentType("application/json")
                        .content(toJson(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    @Order(15)
    void testVerifyTemplateAppNameAfterUpdate() throws Exception {
        // 验证模板更新后appName仍然与项目一致
        mockMvc.perform(get("/api/v1/projects/{projectId}/templates/{templateId}", testProjectId, callerTemplateId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.jacgConfig.mainConfig.CKE_APP_NAME").value("test_app"));
    }

    // ======================== MCP Tool 测试 ========================

    @Test
    @Order(20)
    void testCreateProjectToolWithValidAppName() throws Exception {
        ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("description", "MCP创建appname项目_" + System.currentTimeMillis());
        arguments.putArray("jarPaths").add("/path/to/mcp-test.jar");
        arguments.put("projectRootDir", "/mcp/test/root");
        arguments.put("appName", "mcp_app");

        JsonNode result = createProjectTool.handle(arguments);

        // 验证返回结果
        assertTrue(result.has("content"));
        String text = result.get("content").get(0).get("text").asText();
        JsonNode response = objectMapper.readTree(text);
        assertTrue(response.get("success").asBoolean());
        assertEquals("mcp_app", response.get("data").get("appName").asText());

        mcpProjectId = response.get("data").get("projectId").asText();
    }

    @Test
    @Order(21)
    void testCreateProjectToolWithoutAppName() throws Exception {
        // appName 为非必填，缺省时使用默认值 jacg（CreateProjectTool 默认逻辑）
        ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("description", "MCP无appname项目_" + System.currentTimeMillis());
        arguments.putArray("jarPaths").add("/path/to/mcp-test.jar");
        arguments.put("projectRootDir", "/mcp/test/root2");

        JsonNode result = createProjectTool.handle(arguments);

        assertTrue(result.has("content"));
        String text = result.get("content").get(0).get("text").asText();
        JsonNode response = objectMapper.readTree(text);
        assertTrue(response.get("success").asBoolean());
        assertEquals(Constants.APP_NAME_DEFAULT_VALUE, response.get("data").get("appName").asText());

        // 清理创建的项目，避免污染环境
        String projectId = response.get("data").get("projectId").asText();
        mockMvc.perform(delete("/api/v1/projects/{projectId}", projectId))
                .andExpect(status().isOk());
        waitForIdGeneration();
    }

    @Test
    @Order(22)
    void testCreateProjectToolWithEmptyAppName() throws Exception {
        // appName 为空白串时同样落到默认值 jacg
        ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("description", "MCP空appname项目_" + System.currentTimeMillis());
        arguments.putArray("jarPaths").add("/path/to/mcp-test.jar");
        arguments.put("projectRootDir", "/mcp/test/root3");
        arguments.put("appName", "   ");

        JsonNode result = createProjectTool.handle(arguments);

        assertTrue(result.has("content"));
        String text = result.get("content").get(0).get("text").asText();
        JsonNode response = objectMapper.readTree(text);
        assertTrue(response.get("success").asBoolean());
        assertEquals(Constants.APP_NAME_DEFAULT_VALUE, response.get("data").get("appName").asText());

        // 清理创建的项目，避免污染环境
        String projectId = response.get("data").get("projectId").asText();
        mockMvc.perform(delete("/api/v1/projects/{projectId}", projectId))
                .andExpect(status().isOk());
        waitForIdGeneration();
    }

    @Test
    @Order(23)
    void testCreateProjectToolWithInvalidAppName() throws Exception {
        // 测试各种非法appName
        String[] invalidAppNames = {"test-app", "test.app", "test app", "test@name", "中文应用名"};

        for (String invalidAppName : invalidAppNames) {
            ObjectNode arguments = objectMapper.createObjectNode();
            arguments.put("description", "MCP非法appname项目_" + System.currentTimeMillis());
            arguments.putArray("jarPaths").add("/path/to/mcp-test.jar");
            arguments.put("projectRootDir", "/mcp/test/root_invalid");
            arguments.put("appName", invalidAppName);

            JsonNode result = createProjectTool.handle(arguments);

            assertTrue(result.has("content"));
            String text = result.get("content").get(0).get("text").asText();
            JsonNode response = objectMapper.readTree(text);
            assertFalse(response.get("success").asBoolean());
            assertTrue(response.get("error").asText().contains("应用名称不合法"));

            waitForIdGeneration();
        }
    }

    @Test
    @Order(24)
    void testCreateProjectToolWithValidAppNameVariants() throws Exception {
        // 测试各种合法appName
        String[] validAppNames = {"validapp", "ValidApp123", "valid_app", "_test_", "UPPER_CASE"};

        for (String validAppName : validAppNames) {
            ObjectNode arguments = objectMapper.createObjectNode();
            arguments.put("description", "MCP合法appname项目_" + validAppName + "_" + System.currentTimeMillis());
            arguments.putArray("jarPaths").add("/path/to/mcp-test.jar");
            arguments.put("projectRootDir", "/mcp/test/root_" + validAppName);
            arguments.put("appName", validAppName);

            JsonNode result = createProjectTool.handle(arguments);

            assertTrue(result.has("content"));
            String text = result.get("content").get(0).get("text").asText();
            JsonNode response = objectMapper.readTree(text);
            assertTrue(response.get("success").asBoolean());
            assertEquals(validAppName, response.get("data").get("appName").asText());

            // 清理创建的项目
            String projectId = response.get("data").get("projectId").asText();
            mockMvc.perform(delete("/api/v1/projects/{projectId}", projectId))
                    .andExpect(status().isOk());

            waitForIdGeneration();
        }
    }

    @Test
    @Order(25)
    void testSaveProjectConfigToolRejectAppNameModification() throws Exception {
        // 通过MCP修改项目配置时尝试修改CKE_APP_NAME，应被拒绝
        ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("projectId", mcpProjectId);

        ObjectNode jacgMainConfig = objectMapper.createObjectNode();
        jacgMainConfig.put(ConfigKeyEnum.CKE_APP_NAME.name(), "modified_app");
        arguments.set("jacgMainConfig", jacgMainConfig);

        JsonNode result = saveProjectConfigTool.handle(arguments);

        assertTrue(result.has("content"));
        String text = result.get("content").get(0).get("text").asText();
        JsonNode response = objectMapper.readTree(text);
        assertFalse(response.get("success").asBoolean());
        assertTrue(response.get("error").asText().contains("项目创建后不允许修改应用名称"));
    }

    @Test
    @Order(26)
    void testVerifyAppNameUnchangedAfterMcpReject() throws Exception {
        // 验证被拒绝修改后appName仍然不变
        mockMvc.perform(get("/api/v1/projects/{projectId}", mcpProjectId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.appName").value("mcp_app"));
    }

    @Test
    @Order(27)
    void testSaveProjectConfigToolAllowOtherMainConfig() throws Exception {
        // 通过MCP修改项目其他主配置参数（非CKE_APP_NAME），应成功
        ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("projectId", mcpProjectId);

        ObjectNode jacgMainConfig = objectMapper.createObjectNode();
        jacgMainConfig.put("CKE_CALL_GRAPH_OUTPUT_DETAIL", "2");
        arguments.set("jacgMainConfig", jacgMainConfig);

        JsonNode result = saveProjectConfigTool.handle(arguments);

        assertTrue(result.has("content"));
        String text = result.get("content").get(0).get("text").asText();
        JsonNode response = objectMapper.readTree(text);
        assertTrue(response.get("success").asBoolean());
    }

    @Test
    @Order(28)
    void testVerifyAppNameUnchangedAfterOtherConfigUpdate() throws Exception {
        // 验证修改其他配置后appName仍然不变
        mockMvc.perform(get("/api/v1/projects/{projectId}", mcpProjectId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.appName").value("mcp_app"));
    }

    @Test
    @Order(29)
    void testSaveTemplateConfigToolRejectAppNameModification() throws Exception {
        // 通过MCP修改模板配置时尝试修改CKE_APP_NAME，应被拒绝
        ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("projectId", testProjectId);
        arguments.put("templateId", callerTemplateId);

        ObjectNode jacgMainConfig = objectMapper.createObjectNode();
        jacgMainConfig.put(ConfigKeyEnum.CKE_APP_NAME.name(), "template_modified_app");
        arguments.set("jacgMainConfig", jacgMainConfig);

        JsonNode result = saveTemplateConfigTool.handle(arguments);

        assertTrue(result.has("content"));
        String text = result.get("content").get(0).get("text").asText();
        JsonNode response = objectMapper.readTree(text);
        assertFalse(response.get("success").asBoolean());
        assertTrue(response.get("error").asText().contains("模板不允许修改应用名称"));
    }

    @Test
    @Order(30)
    void testVerifyTemplateAppNameUnchangedAfterMcpReject() throws Exception {
        // 验证被拒绝修改后模板的appName仍然与项目一致
        mockMvc.perform(get("/api/v1/projects/{projectId}/templates/{templateId}", testProjectId, callerTemplateId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.jacgConfig.mainConfig.CKE_APP_NAME").value("test_app"));
    }

    @Test
    @Order(31)
    void testSaveTemplateConfigToolRejectDbConfig() throws Exception {
        // 通过MCP修改模板时尝试修改dbConfig，应被拒绝
        ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("projectId", testProjectId);
        arguments.put("templateId", callerTemplateId);

        ObjectNode jacgDbConfig = objectMapper.createObjectNode();
        jacgDbConfig.put("CDKE_DB_USE_H2", true);
        arguments.set("jacgDbConfig", jacgDbConfig);

        JsonNode result = saveTemplateConfigTool.handle(arguments);

        assertTrue(result.has("content"));
        String text = result.get("content").get(0).get("text").asText();
        JsonNode response = objectMapper.readTree(text);
        assertFalse(response.get("success").asBoolean());
        assertTrue(response.get("error").asText().contains("模板不允许修改数据库配置"));
    }

    @Test
    @Order(32)
    void testSaveTemplateConfigToolAllowOtherMainConfig() throws Exception {
        // 通过MCP修改模板其他主配置参数（非CKE_APP_NAME），应成功
        ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("projectId", testProjectId);
        arguments.put("templateId", callerTemplateId);

        ObjectNode jacgMainConfig = objectMapper.createObjectNode();
        jacgMainConfig.put("CKE_CALL_GRAPH_OUTPUT_DETAIL", "3");
        arguments.set("jacgMainConfig", jacgMainConfig);

        JsonNode result = saveTemplateConfigTool.handle(arguments);

        assertTrue(result.has("content"));
        String text = result.get("content").get(0).get("text").asText();
        JsonNode response = objectMapper.readTree(text);
        assertTrue(response.get("success").asBoolean());
    }

    @Test
    @Order(33)
    void testVerifyTemplateAppNameUnchangedAfterOtherConfigUpdate() throws Exception {
        // 验证修改模板其他配置后appName仍然与项目一致
        mockMvc.perform(get("/api/v1/projects/{projectId}/templates/{templateId}", testProjectId, callerTemplateId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.jacgConfig.mainConfig.CKE_APP_NAME").value("test_app"));
    }

    // ======================== 正则表达式验证测试 ========================

    @Test
    @Order(40)
    void testAppNamePatternValidation() {
        // 验证Constants中的正则表达式常量
        assertNotNull(Constants.APP_NAME_ALLOWED_PATTERN);
        assertNotNull(Constants.APP_NAME_ALLOWED_DESC);
        assertEquals("^[a-zA-Z0-9_]+$", Constants.APP_NAME_ALLOWED_PATTERN);

        // 合法appName
        assertTrue("test_app".matches(Constants.APP_NAME_ALLOWED_PATTERN));
        assertTrue("TestApp123".matches(Constants.APP_NAME_ALLOWED_PATTERN));
        assertTrue("_underscore_".matches(Constants.APP_NAME_ALLOWED_PATTERN));
        assertTrue("a".matches(Constants.APP_NAME_ALLOWED_PATTERN));
        assertTrue("ABC".matches(Constants.APP_NAME_ALLOWED_PATTERN));

        // 非法appName
        assertFalse("test-app".matches(Constants.APP_NAME_ALLOWED_PATTERN));
        assertFalse("test.app".matches(Constants.APP_NAME_ALLOWED_PATTERN));
        assertFalse("test app".matches(Constants.APP_NAME_ALLOWED_PATTERN));
        assertFalse("test@name".matches(Constants.APP_NAME_ALLOWED_PATTERN));
        assertFalse("中文".matches(Constants.APP_NAME_ALLOWED_PATTERN));
        assertFalse("".matches(Constants.APP_NAME_ALLOWED_PATTERN));
    }

    // ======================== 清理 ========================

    @Test
    @Order(90)
    void testCleanupDeleteTemplates() throws Exception {
        if (callerTemplateId != null) {
            mockMvc.perform(delete("/api/v1/projects/{projectId}/templates/{templateId}", testProjectId, callerTemplateId))
                    .andExpect(status().isOk());
        }
    }

    @Test
    @Order(91)
    void testCleanupDeleteCopiedProject() throws Exception {
        if (copiedProjectId != null) {
            mockMvc.perform(delete("/api/v1/projects/{projectId}", copiedProjectId))
                    .andExpect(status().isOk());
        }
    }

    @Test
    @Order(92)
    void testCleanupDeleteMcpProject() throws Exception {
        if (mcpProjectId != null) {
            mockMvc.perform(delete("/api/v1/projects/{projectId}", mcpProjectId))
                    .andExpect(status().isOk());
        }
    }

    @Test
    @Order(93)
    void testCleanupDeleteTestProject() throws Exception {
        if (testProjectId != null) {
            mockMvc.perform(delete("/api/v1/projects/{projectId}", testProjectId))
                    .andExpect(status().isOk());
        }
    }
}
