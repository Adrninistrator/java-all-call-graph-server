package com.github.adrninistrator.jacgserver.startup;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import static com.github.adrninistrator.jacgserver.config.McpConfig.PROTOCOL_VERSION;
import static com.github.adrninistrator.jacgserver.config.McpConfig.SSE_ENDPOINT;

/**
 * 真实 HTTP + MCP 服务启动测试基类（RANDOM_PORT，非 MockMvc）。
 *
 * <p>验证：服务真实监听端口 → REST 模式接口 → MCP Streamable HTTP：
 * initialize（获取 Mcp-Session-Id）→ notifications/initialized → tools/list → tools/call(get_system_info)。
 */
public abstract class AbstractMcpStartupTest {

    @LocalServerPort
    protected int port;

    @Autowired
    protected TestRestTemplate restTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();

    protected abstract String expectedMode();

    protected abstract String expectedPresentTool();

    protected abstract String expectedAbsentTool();

    @Test
    void testHttpModeEndpoint() throws Exception {
        ResponseEntity<String> response = restTemplate.getForEntity("/api/v1/system/mode", String.class);
        Assertions.assertEquals(200, response.getStatusCodeValue());
        JsonNode root = objectMapper.readTree(response.getBody());
        Assertions.assertEquals(expectedMode(), root.path("data").path("mode").asText());
    }

    @Test
    void testMcpInitializeToolsListAndCall() throws Exception {
        // 1. initialize：创建会话并拿到 Mcp-Session-Id
        String initBody = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{"
                + "\"protocolVersion\":\"" + PROTOCOL_VERSION + "\",\"capabilities\":{},"
                + "\"clientInfo\":{\"name\":\"startup-test\",\"version\":\"1.0\"}}}";
        ResponseEntity<String> initResponse = postJson(initBody, null);
        Assertions.assertEquals(200, initResponse.getStatusCodeValue());
        String sessionId = initResponse.getHeaders().getFirst("Mcp-Session-Id");
        Assertions.assertNotNull(sessionId, "initialize 响应应返回 Mcp-Session-Id");
        JsonNode initResult = objectMapper.readTree(initResponse.getBody());
        Assertions.assertEquals("java-all-call-graph-server",
                initResult.path("result").path("serverInfo").path("name").asText());

        // 2. notifications/initialized：通知，202
        ResponseEntity<String> initializedResponse = postJson(
                "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}", sessionId);
        Assertions.assertEquals(202, initializedResponse.getStatusCodeValue());

        // 3. tools/list：按模式过滤
        ResponseEntity<String> listResponse = postJson(
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\",\"params\":{}}", sessionId);
        Assertions.assertEquals(200, listResponse.getStatusCodeValue());
        JsonNode listResult = objectMapper.readTree(listResponse.getBody());
        Set<String> toolNames = new HashSet<>();
        listResult.path("result").path("tools").forEach(node -> toolNames.add(node.path("name").asText()));
        Assertions.assertTrue(toolNames.contains(expectedPresentTool()),
                "应包含工具 " + expectedPresentTool() + "，实际 " + toolNames);
        Assertions.assertFalse(toolNames.contains(expectedAbsentTool()),
                "不应包含工具 " + expectedAbsentTool() + "，实际 " + toolNames);

        // 4. tools/call：调用两种模式共用的 get_system_info
        ResponseEntity<String> callResponse = postJson(
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{"
                        + "\"name\":\"get_system_info\",\"arguments\":{}}}", sessionId);
        Assertions.assertEquals(200, callResponse.getStatusCodeValue());
        JsonNode callResult = objectMapper.readTree(callResponse.getBody());
        Assertions.assertFalse(callResult.has("error"), "tools/call 不应返回 JSON-RPC error");
        Assertions.assertTrue(callResult.path("result").toString().contains("java-all-call-graph-server"),
                "get_system_info 应返回应用名称");
    }

    private ResponseEntity<String> postJson(String body, String sessionId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(Collections.singletonList(MediaType.APPLICATION_JSON));
        if (sessionId != null) {
            headers.set("Mcp-Session-Id", sessionId);
        }
        return restTemplate.postForEntity(SSE_ENDPOINT, new HttpEntity<>(body, headers), String.class);
    }
}