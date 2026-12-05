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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * analysis 启动模式验证（与 {@link ServerModeCompatTest} 分别对应两种模式）。
 * <p>
 * 显式指定 server.mode=analysis，不依赖默认值，避免默认值变化时失去覆盖。
 */
@SpringBootTest(properties = "server.mode=analysis")
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class ServerModeAnalysisTest extends BaseTest {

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
        Assertions.assertTrue(names.contains("execute_analysis"));
        Assertions.assertFalse(names.contains("compat_gen_analysis_pack"));
        Assertions.assertFalse(names.contains("compat_preflight"),
                "analysis 模式不应暴露 compat_preflight");
    }

    @Test
    void testAnalysisModeAndTools() throws Exception {
        mockMvc.perform(get("/api/v1/system/mode"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.mode").value("analysis"));

        mockMvc.perform(get("/api/v1/system/mcp-tools"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(result -> {
                    String body = result.getResponse().getContentAsString();
                    JsonNode tools = new ObjectMapper().readTree(body).path("data").path("tools");
                    java.util.Set<String> names = new java.util.HashSet<>();
                    tools.forEach(node -> names.add(node.path("name").asText()));
                    Assertions.assertTrue(names.contains("execute_analysis"),
                            "analysis 模式应暴露 execute_analysis");
                    Assertions.assertTrue(names.contains("query_4callee"),
                            "analysis 模式应暴露共用查询工具");
                    Assertions.assertFalse(names.contains("compat_gen_analysis_pack"),
                            "analysis 模式不应暴露 compat_gen_analysis_pack");
                    Assertions.assertFalse(names.contains("manage_jdk_env_db"),
                            "analysis 模式不应暴露 manage_jdk_env_db");
                    Assertions.assertFalse(names.contains("compat_preflight"),
                            "analysis 模式不应暴露 compat_preflight");
                });
    }
}