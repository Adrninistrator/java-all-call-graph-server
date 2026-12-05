package com.github.adrninistrator.jacgserver.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.BaseTest;
import com.github.adrninistrator.jacgserver.mcp.McpRequestHandler;
import com.github.adrninistrator.jacgserver.mcp.McpSseSession;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * compat 启动模式下 MCP 工具过滤验证。
 */
@SpringBootTest(properties = "server.mode=compat")
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class ServerModeCompatTest extends BaseTest {

    @Autowired
    private McpRequestHandler requestHandler;

    @Test
    void testMcpToolsListFiltered() {
        ObjectMapper objectMapper = new ObjectMapper();
        ObjectNode request = objectMapper.createObjectNode();
        request.put("jsonrpc", "2.0");
        request.put("id", 1);
        request.put("method", "tools/list");
        request.set("params", objectMapper.createObjectNode());
        McpSseSession session = requestHandler.createSession();
        JsonNode response;
        try {
            response = requestHandler.handleRequest(request, session);
        } finally {
            requestHandler.removeSession(session.getSessionId());
        }
        JsonNode tools = response.path("result").path("tools");
        java.util.Set<String> names = new java.util.HashSet<>();
        tools.forEach(node -> names.add(node.path("name").asText()));
        Assertions.assertTrue(names.contains("compat_gen_analysis_pack"));
        Assertions.assertTrue(names.contains("compat_preflight"));
        Assertions.assertFalse(names.contains("execute_analysis"));
        Assertions.assertFalse(names.contains("save_template_config"));
    }

    @Test
    void testCompatModeAndTools() throws Exception {
        mockMvc.perform(get("/api/v1/system/mode"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.mode").value("compat"));

        mockMvc.perform(get("/api/v1/system/mcp-tools"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(result -> {
                    String body = result.getResponse().getContentAsString();
                    com.fasterxml.jackson.databind.JsonNode tools = new com.fasterxml.jackson.databind.ObjectMapper()
                            .readTree(body).path("data").path("tools");
                    java.util.Set<String> names = new java.util.HashSet<>();
                    tools.forEach(node -> names.add(node.path("name").asText()));
                    Assertions.assertTrue(names.contains("compat_gen_analysis_pack"),
                            "compat 模式应暴露 compat_gen_analysis_pack");
                    Assertions.assertTrue(names.contains("manage_jdk_env_db"),
                            "compat 模式应暴露 manage_jdk_env_db");
                    Assertions.assertTrue(names.contains("compat_preflight"),
                            "compat 模式应暴露 compat_preflight");
                    Assertions.assertFalse(names.contains("execute_analysis"),
                            "compat 模式不应暴露 execute_analysis");
                    Assertions.assertFalse(names.contains("create_default_template"),
                            "compat 模式不应暴露 create_default_template");
                    Assertions.assertFalse(names.contains("save_template_config"),
                            "compat 模式不应暴露 save_template_config");
                });
    }

    @Test
    void testTemplateWriteRejectedInCompatMode() throws Exception {
        mockMvc.perform(post("/api/v1/projects/dummy/templates")
                        .contentType("application/json").content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("analysis")));
        mockMvc.perform(put("/api/v1/projects/dummy/templates/dummy")
                        .contentType("application/json").content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(delete("/api/v1/projects/dummy/templates/dummy"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(post("/api/v1/projects/dummy/templates/dummy/copy")
                        .contentType("application/json").content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void testExecuteRejectedInCompatMode() throws Exception {
        mockMvc.perform(post("/api/v1/projects/dummy/execute/analysis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(post("/api/v1/projects/dummy/templates/dummy/execute/callgraph"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(post("/api/v1/projects/dummy/templates/dummy/execute/findstack"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
    }
}