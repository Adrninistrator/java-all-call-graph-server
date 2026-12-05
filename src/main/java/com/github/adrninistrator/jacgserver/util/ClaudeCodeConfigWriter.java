package com.github.adrninistrator.jacgserver.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Claude Code 项目 MCP 配置写入（2026-10-19）
 * <p>
 * 参考 chrome_capture_operate 的 webapp.py 中 merge_claude_code_conf 的实现语义：
 * 文件不存在则创建；已存在则增加缺失配置、同名 key 的 value 以本次配置覆盖更新，无关的其他配置保留不动；
 * 全部一致时不写文件（保留原格式）；文件内容不是有效 JSON 时不覆盖（返回错误交人工处理）。
 * <p>
 * 写入两个文件：
 * <ul>
 *   <li>{@code .mcp.json}：mcpServers.jacg-server = {type: sse, url: http://127.0.0.1:<端口>/mcp/sse}</li>
 *   <li>{@code .claude/settings.local.json}：permissions.allow 增加 mcp__jacg-server__*（最小权限，不添加 Bash/Write 等宽泛规则）；
 *       enabledMcpjsonServers 增加 jacg-server；enableAllProjectMcpServers 为 true</li>
 * </ul>
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public final class ClaudeCodeConfigWriter {

    // MCP 服务名（与页面/文档一致）
    public static final String SERVER_NAME = "jacg-server";

    // 允许的 MCP 工具权限规则（最小权限：仅本 MCP 服务；AI 读取结果文件使用其自身的 Read 权限）
    public static final String ALLOW_RULE = "mcp__" + SERVER_NAME + "__*";

    private static final String MCP_JSON_FILE_NAME = ".mcp.json";
    private static final String CLAUDE_DIR_NAME = ".claude";
    private static final String SETTINGS_FILE_NAME = "settings.local.json";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private ClaudeCodeConfigWriter() {
    }

    /**
     * 将 jacg-server 的 MCP 配置合并写入 Claude Code 项目目录
     *
     * @param projectDir Claude Code 项目目录（必须已存在）
     * @param mcpUrl     MCP SSE 地址（如 http://127.0.0.1:34567/mcp/sse）
     * @return 写入结果（路径与变更说明）
     * @throws IllegalArgumentException 目录不存在、文件内容不是有效 JSON / 类型不符合预期
     */
    public static Map<String, Object> merge(String projectDir, String mcpUrl) {
        if (projectDir == null || projectDir.trim().isEmpty()) {
            throw new IllegalArgumentException("需要指定 Claude Code 项目目录完整路径");
        }
        File dir = new File(projectDir.trim());
        if (!dir.isDirectory()) {
            throw new IllegalArgumentException("Claude Code 项目目录不存在: " + projectDir);
        }
        String canonicalDir;
        try {
            canonicalDir = dir.getCanonicalPath();
        } catch (IOException e) {
            throw new IllegalArgumentException("解析项目目录失败: " + e.getMessage());
        }

        // 1. .mcp.json
        File mcpFile = new File(canonicalDir, MCP_JSON_FILE_NAME);
        ObjectNode mcpRoot = loadJsonObject(mcpFile);
        List<String> mcpChanges = mergeMcpServer(mcpRoot, mcpUrl);
        if (!mcpChanges.isEmpty()) {
            saveJson(mcpFile, mcpRoot);
        }

        // 2. .claude/settings.local.json
        File claudeDir = new File(canonicalDir, CLAUDE_DIR_NAME);
        if (!claudeDir.isDirectory() && !claudeDir.mkdirs()) {
            throw new IllegalArgumentException("创建目录失败: " + claudeDir.getAbsolutePath());
        }
        File settingsFile = new File(claudeDir, SETTINGS_FILE_NAME);
        ObjectNode settingsRoot = loadJsonObject(settingsFile);
        List<String> settingsChanges = mergeSettings(settingsRoot);
        if (!settingsChanges.isEmpty()) {
            saveJson(settingsFile, settingsRoot);
        }

        List<String> changeList = new ArrayList<>();
        changeList.addAll(mcpChanges);
        changeList.addAll(settingsChanges);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("projectDir", canonicalDir);
        result.put("mcpJsonPath", mcpFile.getAbsolutePath());
        result.put("settingsPath", settingsFile.getAbsolutePath());
        result.put("changes", changeList);
        result.put("mcpJsonChanged", !mcpChanges.isEmpty());
        result.put("settingsChanged", !settingsChanges.isEmpty());
        result.put("message", "已完成配置（目录 " + canonicalDir + "）："
                + MCP_JSON_FILE_NAME + "：" + (mcpChanges.isEmpty() ? "已一致，未修改" : String.join("；", mcpChanges))
                + "；" + CLAUDE_DIR_NAME + "\\" + SETTINGS_FILE_NAME + "："
                + (settingsChanges.isEmpty() ? "已一致，未修改" : String.join("；", settingsChanges)));
        return result;
    }

    // 合并 mcpServers.jacg-server（不存在新增；存在但内容不同则覆盖；相同不动）
    private static List<String> mergeMcpServer(ObjectNode root, String mcpUrl) {
        List<String> changes = new ArrayList<>();
        JsonNode mcpServersNode = root.get("mcpServers");
        ObjectNode mcpServers;
        if (mcpServersNode == null) {
            mcpServers = root.putObject("mcpServers");
        } else if (!mcpServersNode.isObject()) {
            throw new IllegalArgumentException(MCP_JSON_FILE_NAME + " 的 mcpServers 不是JSON对象");
        } else {
            mcpServers = (ObjectNode) mcpServersNode;
        }
        ObjectNode serverConf = OBJECT_MAPPER.createObjectNode();
        serverConf.put("type", "sse");
        serverConf.put("url", mcpUrl);
        JsonNode oldConf = mcpServers.get(SERVER_NAME);
        if (oldConf == null) {
            mcpServers.set(SERVER_NAME, serverConf);
            changes.add("新增 MCP 服务 " + SERVER_NAME);
        } else if (!oldConf.equals(serverConf)) {
            mcpServers.set(SERVER_NAME, serverConf);
            changes.add("已更新 MCP 服务 " + SERVER_NAME);
        }
        return changes;
    }

    // 合并 .claude/settings.local.json 的权限/启用配置
    private static List<String> mergeSettings(ObjectNode root) {
        List<String> changes = new ArrayList<>();
        // permissions.allow 增加最小权限规则
        JsonNode permissionsNode = root.get("permissions");
        ObjectNode permissions;
        if (permissionsNode == null) {
            permissions = root.putObject("permissions");
        } else if (!permissionsNode.isObject()) {
            throw new IllegalArgumentException(SETTINGS_FILE_NAME + " 的 permissions 不是JSON对象");
        } else {
            permissions = (ObjectNode) permissionsNode;
        }
        JsonNode allowNode = permissions.get("allow");
        ArrayNode allow;
        if (allowNode == null) {
            allow = permissions.putArray("allow");
        } else if (!allowNode.isArray()) {
            throw new IllegalArgumentException(SETTINGS_FILE_NAME + " 的 permissions.allow 不是JSON数组");
        } else {
            allow = (ArrayNode) allowNode;
        }
        if (!containsText(allow, ALLOW_RULE)) {
            allow.add(ALLOW_RULE);
            changes.add("新增权限规则 " + ALLOW_RULE);
        }

        // enabledMcpjsonServers 增加服务名
        JsonNode enabledNode = root.get("enabledMcpjsonServers");
        ArrayNode enabled;
        if (enabledNode == null) {
            enabled = root.putArray("enabledMcpjsonServers");
        } else if (!enabledNode.isArray()) {
            throw new IllegalArgumentException(SETTINGS_FILE_NAME + " 的 enabledMcpjsonServers 不是JSON数组");
        } else {
            enabled = (ArrayNode) enabledNode;
        }
        if (!containsText(enabled, SERVER_NAME)) {
            enabled.add(SERVER_NAME);
            changes.add("新增启用MCP服务 " + SERVER_NAME);
        }

        // enableAllProjectMcpServers 存在但非 true 时改为 true
        boolean hadAllMcp = root.has("enableAllProjectMcpServers");
        JsonNode allMcpNode = root.get("enableAllProjectMcpServers");
        boolean allMcpOk = allMcpNode != null && allMcpNode.isBoolean() && allMcpNode.asBoolean();
        if (!allMcpOk) {
            root.put("enableAllProjectMcpServers", true);
            changes.add(hadAllMcp ? "enableAllProjectMcpServers 已改为 true" : "新增 enableAllProjectMcpServers");
        }
        return changes;
    }

    private static boolean containsText(ArrayNode arrayNode, String text) {
        for (JsonNode item : arrayNode) {
            if (item.isTextual() && text.equals(item.asText())) {
                return true;
            }
        }
        return false;
    }

    /*
        读取 JSON 配置文件为对象：
        文件不存在返回空对象（按“不存在则创建”处理）；
        读取失败/内容不是 JSON 对象时抛出异常，不覆盖损坏文件（交人工处理）
     */
    private static ObjectNode loadJsonObject(File file) {
        if (!file.isFile()) {
            return OBJECT_MAPPER.createObjectNode();
        }
        try {
            JsonNode node = OBJECT_MAPPER.readTree(file);
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException(file.getName() + " 内容不是JSON对象，请人工检查（不会覆盖）");
            }
            return (ObjectNode) node;
        } catch (IOException e) {
            throw new IllegalArgumentException(file.getName() + " 内容不是有效JSON，请人工检查（不会覆盖）: " + e.getMessage());
        }
    }

    // 写入 JSON（UTF-8、缩进2、末尾换行；仅在内容变化时调用）
    private static void saveJson(File file, ObjectNode node) {
        try {
            String text = OBJECT_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(node) + System.lineSeparator();
            Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalArgumentException("写入配置文件失败: " + file.getAbsolutePath() + ", " + e.getMessage());
        }
    }
}