package com.github.adrninistrator.jacgserver.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ClaudeCodeConfigWriter 单元测试（2026-10-19）
 * 覆盖参考实现（webapp.py merge_claude_code_conf）的语义：
 * 不存在创建、同名覆盖、无关配置保留、全部一致不写、非法JSON不覆盖
 *
 * @author adrninistrator
 * @since 1.0.0
 */
class ClaudeCodeConfigWriterTest {

    private static final String MCP_URL = "http://127.0.0.1:34567/mcp/sse";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private Path tempDir;

    @BeforeEach
    void setUp() throws IOException {
        tempDir = Files.createTempDirectory("claude_code_conf_test");
    }

    @AfterEach
    void tearDown() throws IOException {
        deleteRecursively(tempDir);
    }

    /*
        场景1：目录中无配置文件时创建 .mcp.json 与 .claude/settings.local.json
     */
    @Test
    void testCreateWhenMissing() throws IOException {
        Map<String, Object> result = ClaudeCodeConfigWriter.merge(tempDir.toString(), MCP_URL);

        assertTrue((Boolean) result.get("mcpJsonChanged"));
        assertTrue((Boolean) result.get("settingsChanged"));

        JsonNode mcpRoot = OBJECT_MAPPER.readTree(tempDir.resolve(".mcp.json").toFile());
        JsonNode serverConf = mcpRoot.get("mcpServers").get(ClaudeCodeConfigWriter.SERVER_NAME);
        assertNotNull(serverConf);
        assertEquals("sse", serverConf.get("type").asText());
        assertEquals(MCP_URL, serverConf.get("url").asText());

        JsonNode settings = OBJECT_MAPPER.readTree(tempDir.resolve(".claude/settings.local.json").toFile());
        assertTrue(containsText(settings.get("permissions").get("allow"), ClaudeCodeConfigWriter.ALLOW_RULE));
        assertTrue(containsText(settings.get("enabledMcpjsonServers"), ClaudeCodeConfigWriter.SERVER_NAME));
        assertTrue(settings.get("enableAllProjectMcpServers").asBoolean());
    }

    /*
        场景2：已有配置时保留无关配置，同名 jacg-server 覆盖更新
     */
    @Test
    void testMergePreservesUnrelatedConfig() throws IOException {
        writeFile(tempDir.resolve(".mcp.json"), "{\n"
                + "  \"mcpServers\": {\n"
                + "    \"other-server\": {\"type\": \"sse\", \"url\": \"http://127.0.0.1:9999/mcp/sse\"},\n"
                + "    \"jacg-server\": {\"type\": \"sse\", \"url\": \"http://127.0.0.1:1111/mcp/sse\"}\n"
                + "  },\n"
                + "  \"otherTopLevel\": true\n"
                + "}");
        writeFile(tempDir.resolve(".claude/settings.local.json"), "{\n"
                + "  \"permissions\": {\"allow\": [\"Bash(*)\"]},\n"
                + "  \"enabledMcpjsonServers\": [\"other-server\"],\n"
                + "  \"enableAllProjectMcpServers\": true,\n"
                + "  \"otherSetting\": 123\n"
                + "}");

        Map<String, Object> result = ClaudeCodeConfigWriter.merge(tempDir.toString(), MCP_URL);

        assertTrue((Boolean) result.get("mcpJsonChanged"));
        assertTrue((Boolean) result.get("settingsChanged"));

        JsonNode mcpRoot = OBJECT_MAPPER.readTree(tempDir.resolve(".mcp.json").toFile());
        // 无关服务与顶层配置保留
        assertEquals("http://127.0.0.1:9999/mcp/sse",
                mcpRoot.get("mcpServers").get("other-server").get("url").asText());
        assertTrue(mcpRoot.get("otherTopLevel").asBoolean());
        // jacg-server 已更新
        assertEquals(MCP_URL, mcpRoot.get("mcpServers").get("jacg-server").get("url").asText());

        JsonNode settings = OBJECT_MAPPER.readTree(tempDir.resolve(".claude/settings.local.json").toFile());
        // 已有权限保留，新增本服务规则
        assertTrue(containsText(settings.get("permissions").get("allow"), "Bash(*)"));
        assertTrue(containsText(settings.get("permissions").get("allow"), ClaudeCodeConfigWriter.ALLOW_RULE));
        assertTrue(containsText(settings.get("enabledMcpjsonServers"), "other-server"));
        assertTrue(containsText(settings.get("enabledMcpjsonServers"), ClaudeCodeConfigWriter.SERVER_NAME));
        assertEquals(123, settings.get("otherSetting").asInt());
    }

    /*
        场景3：幂等——第二次执行无变化（不写文件）
     */
    @Test
    void testIdempotent() {
        ClaudeCodeConfigWriter.merge(tempDir.toString(), MCP_URL);
        Map<String, Object> secondResult = ClaudeCodeConfigWriter.merge(tempDir.toString(), MCP_URL);
        assertFalse((Boolean) secondResult.get("mcpJsonChanged"));
        assertFalse((Boolean) secondResult.get("settingsChanged"));
        List<?> changes = (List<?>) secondResult.get("changes");
        assertTrue(changes == null || changes.isEmpty());
    }

    /*
        场景4：非法JSON不覆盖，抛出异常
     */
    @Test
    void testInvalidJsonRejected() throws IOException {
        Path mcpFile = tempDir.resolve(".mcp.json");
        writeFile(mcpFile, "{ not valid json");
        String before = new String(Files.readAllBytes(mcpFile), StandardCharsets.UTF_8);

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ClaudeCodeConfigWriter.merge(tempDir.toString(), MCP_URL));
        assertTrue(e.getMessage().contains("不是有效JSON"));
        // 文件内容未被覆盖
        assertEquals(before, new String(Files.readAllBytes(mcpFile), StandardCharsets.UTF_8));
        // 未创建 settings 文件（在 mcp.json 校验失败后中止）
        assertFalse(Files.exists(tempDir.resolve(".claude/settings.local.json")));
    }

    /*
        场景5：mcpServers 非对象时拒绝
     */
    @Test
    void testWrongTypeRejected() throws IOException {
        writeFile(tempDir.resolve(".mcp.json"), "{\"mcpServers\": []}");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ClaudeCodeConfigWriter.merge(tempDir.toString(), MCP_URL));
        assertTrue(e.getMessage().contains("mcpServers"));
    }

    /*
        场景6：目录不存在时拒绝
     */
    @Test
    void testMissingDirRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> ClaudeCodeConfigWriter.merge(tempDir.resolve("not_exists").toString(), MCP_URL));
    }

    private boolean containsText(JsonNode arrayNode, String text) {
        if (arrayNode == null || !arrayNode.isArray()) {
            return false;
        }
        for (JsonNode item : arrayNode) {
            if (item.isTextual() && text.equals(item.asText())) {
                return true;
            }
        }
        return false;
    }

    private void writeFile(Path path, String content) throws IOException {
        Files.createDirectories(path.getParent());
        Files.write(path, content.getBytes(StandardCharsets.UTF_8));
    }

    private void deleteRecursively(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (java.util.stream.Stream<Path> walk = Files.walk(path)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.delete(p);
                } catch (IOException ignored) {
                    // 临时目录清理失败不影响测试结果
                }
            });
        }
    }
}