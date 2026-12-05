package com.github.adrninistrator.jacgserver.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.config.McpConfig;
import com.github.adrninistrator.jacgserver.config.ServerModeService;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MCP 请求处理服务
 *
 * 处理 MCP JSON-RPC 请求，包括初始化、工具列表查询和工具调用。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Service
public class McpRequestHandler {

    private static final Logger logger = LoggerFactory.getLogger(McpRequestHandler.class);

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 已注册的 MCP Tool 定义
     */
    private final Map<String, McpToolDefinition> toolDefinitions = new LinkedHashMap<>();

    /**
     * 已注册的 MCP Tool 处理器
     */
    private final Map<String, McpToolHandler> toolHandlers = new HashMap<>();

    /**
     * SSE 会话管理：sessionId -> McpSseSession
     */
    private final Map<String, McpSseSession> sessions = new ConcurrentHashMap<>();

    /**
     * 最大会话数量限制，防止恶意客户端无限创建会话导致内存耗尽
     */
    private static final int MAX_SESSIONS = 1000;

    /** U3：工具名→英文描述（来自 McpToolEnum.descEn），用于 en-locale 客户端的 tools/list */
    private static final Map<String, String> TOOL_DESC_EN_MAP = new HashMap<>();
    static {
        for (McpToolEnum e : McpToolEnum.values()) {
            TOOL_DESC_EN_MAP.put(e.getName(), e.getDescEn());
        }
    }

    @Autowired
    private List<McpToolHandler> autoWiredHandlers;

    @Autowired
    private ServerModeService serverModeService;

    @PostConstruct
    public void init() {
        // 自动注册所有 McpToolHandler 实现
        if (autoWiredHandlers != null) {
            for (McpToolHandler handler : autoWiredHandlers) {
                registerTool(handler);
            }
        }
        logger.info("MCP Server 初始化完成，已注册 {} 个工具", toolDefinitions.size());
    }

    /**
     * 注册 MCP Tool
     */
    public void registerTool(McpToolHandler handler) {
        McpToolDefinition definition = handler.getDefinition();
        toolDefinitions.put(definition.getName(), definition);
        toolHandlers.put(definition.getName(), handler);
        logger.info("注册 MCP Tool: {}", definition.getName());
    }

    /**
     * 获取所有已注册的 MCP Tool 定义（按注册顺序，供Web页面MCP服务信息展示使用）
     *
     * @return 工具定义列表
     */
    public List<McpToolDefinition> getToolDefinitions() {
        return new ArrayList<>(toolDefinitions.values());
    }

    /**
     * 获取实际已注册的 MCP Tool 数量（受模式/可见性过滤，可能与 McpToolEnum 枚举值数量不同）
     */
    public int getToolCount() {
        return toolDefinitions.size();
    }

    /**
     * 创建新的 SSE 会话
     */
    public McpSseSession createSession() {
        // F15：check+put 原子化，避免突发并发建会话短暂超过 MAX_SESSIONS
        synchronized (sessions) {
            // 检查会话数量限制
            if (sessions.size() >= MAX_SESSIONS) {
                logger.warn("MCP 会话数量已达上限: {}/{}，拒绝创建新会话", sessions.size(), MAX_SESSIONS);
                throw new IllegalStateException("会话数量已达上限，请稍后重试");
            }

            String sessionId = UUID.randomUUID().toString();
            McpSseSession session = new McpSseSession(sessionId);

            // 设置会话关闭回调，超时或异常时自动清理会话
            session.setOnSessionClose(() -> removeSession(sessionId));

            sessions.put(sessionId, session);
            logger.info("创建 MCP SSE 会话: {}，当前会话数: {}/{}", sessionId, sessions.size(), MAX_SESSIONS);
            return session;
        }
    }

    /**
     * 获取会话
     */
    public McpSseSession getSession(String sessionId) {
        return sessions.get(sessionId);
    }

    /**
     * 移除会话
     */
    public void removeSession(String sessionId) {
        sessions.remove(sessionId);
        logger.info("移除 MCP SSE 会话: {}", sessionId);
    }

    /**
     * §1.7：定期清理过期 POST-only 会话（emitter 从未挂载、onTimeout 永不触发）。
     * 每 60s 扫描，移除 emitterAttached=false 且 lastActiveAt 早于 SSE_TIMEOUT 的会话。
     */
    @Scheduled(fixedDelay = 60000)
    public void cleanupStaleSessions() {
        int removed = 0;
        for (Map.Entry<String, McpSseSession> entry : sessions.entrySet()) {
            if (entry.getValue().isStale()) {
                sessions.remove(entry.getKey());
                removed++;
                logger.info("Reaper 清理过期会话: {}", entry.getKey());
            }
        }
        if (removed > 0) {
            logger.info("Reaper 清理完成: 移除 {} 个过期会话，剩余 {}/{}", removed, sessions.size(), MAX_SESSIONS);
        }
    }

    /**
     * 处理 JSON-RPC 请求（Streamable HTTP 传输方式，需要关联会话）
     *
     * @param request JSON-RPC 请求
     * @param session 当前会话
     * @return JSON-RPC 响应，通知类型返回 null
     */
    public JsonNode handleRequest(JsonNode request, McpSseSession session) {
        session.touch();
        String method = request.has("method") ? request.get("method").asText() : null;
        JsonNode id = request.get("id");
        JsonNode params = request.get("params");

        logger.debug("处理 MCP 请求: method={}, id={}", method, id);

        try {
            JsonNode result;

            switch (method) {
                case "initialize":
                    result = handleInitialize(params, session);
                    break;
                case "notifications/initialized":
                    // 客户端初始化完成通知，标记会话为已初始化
                    if (session != null) {
                        session.setInitialized(true);
                        logger.info("MCP 会话已初始化: sessionId={}", session.getSessionId());
                    }
                    return null;
                case "tools/list":
                    result = handleToolsList(session);
                    break;
                case "tools/call":
                    result = handleToolsCall(params);
                    break;
                case "ping":
                    result = objectMapper.createObjectNode();
                    break;
                default:
                    return createErrorResponse(id, -32601, "Method not found: " + method);
            }

            return createSuccessResponse(id, result);
        } catch (Exception e) {
            logger.error("处理 MCP 请求异常: method={}", method, e);
            return createErrorResponse(id, -32603, "Internal error: " + e.getMessage());
        }
    }

    /**
     * 处理 JSON-RPC 请求（HTTP+SSE 传输方式，不需要关联会话）
     */
    public JsonNode handleRequest(JsonNode request) {
        return handleRequest(request, null);
    }

    /**
     * 处理 initialize 请求
     */
    private ObjectNode handleInitialize(JsonNode params, McpSseSession session) {
        // 检查客户端协议版本兼容性
        if (params != null && params.has("protocolVersion")) {
            String clientProtocolVersion = params.get("protocolVersion").asText();
            if (!McpConfig.PROTOCOL_VERSION.equals(clientProtocolVersion)) {
                logger.warn("客户端协议版本不匹配: client={}, server={}", clientProtocolVersion, McpConfig.PROTOCOL_VERSION);
            }
        }

        // 保存客户端能力信息
        if (session != null && params != null && params.has("capabilities")) {
            session.setClientCapabilities(params.get("capabilities"));
            logger.debug("已保存客户端能力信息: sessionId={}", session.getSessionId());
        }

        // U3：解析客户端 locale（initialize 的 _meta.locale），用于 tools/list 中/英描述切换
        if (session != null && params != null && params.has("_meta") && params.get("_meta").has("locale")) {
            session.setLocale(params.get("_meta").get("locale").asText());
        }

        ObjectNode result = objectMapper.createObjectNode();

        ObjectNode serverInfo = objectMapper.createObjectNode();
        serverInfo.put("name", McpConfig.SERVER_NAME);
        serverInfo.put("version", McpConfig.SERVER_VERSION);
        result.set("serverInfo", serverInfo);
        result.put("protocolVersion", McpConfig.PROTOCOL_VERSION);

        ObjectNode capabilities = objectMapper.createObjectNode();
        capabilities.set("tools", objectMapper.createObjectNode());
        result.set("capabilities", capabilities);

        return result;
    }

    /**
     * 处理 tools/list 请求
     */
    private ObjectNode handleToolsList(McpSseSession session) {
        ObjectNode result = objectMapper.createObjectNode();
        ArrayNode tools = objectMapper.createArrayNode();
        boolean enLocale = session != null && "en".equalsIgnoreCase(session.getLocale());

        for (McpToolDefinition definition : toolDefinitions.values()) {
            if (!serverModeService.isToolAllowed(definition.getName())) {
                continue;
            }
            ObjectNode tool = objectMapper.createObjectNode();
            tool.put("name", definition.getName());
            // 描述首增加分类标签，便于 AI 在 tools/list 中按类定位（U1）
            String category = definition.getCategory();
            String desc = definition.getDescription();
            // §2.5：en-locale 以英文描述为主（来自 McpToolEnum.descEn），zh-locale 维持中文长描述
            if (enLocale) {
                String descEn = TOOL_DESC_EN_MAP.get(definition.getName());
                if (descEn != null && !descEn.isEmpty()) {
                    desc = descEn;
                }
            }
            if (category != null && !category.isEmpty()) {
                // W3.4：en-locale 用英文分类前缀（McpToolEnum.categoryEn），zh-locale 维持中文
                desc = "[" + (enLocale ? McpToolEnum.categoryEn(category) : category) + "] " + desc;
            }
            tool.put("description", desc);
            tool.set("inputSchema", objectMapper.valueToTree(definition.toJsonSchema()));
            // §5.8: 2025-03-26 tool annotations（向后兼容，旧客户端忽略）
            String toolName = definition.getName();
            ObjectNode annotations = objectMapper.createObjectNode();
            boolean readOnly = toolName.startsWith("query_") || toolName.startsWith("get_") || toolName.startsWith("check_");
            annotations.put("readOnlyHint", readOnly);
            annotations.put("destructiveHint", toolName.startsWith("delete_"));
            annotations.put("idempotentHint", readOnly);
            annotations.put("openWorldHint", false);
            tool.set("annotations", annotations);
            tools.add(tool);
        }

        result.set("tools", tools);
        return result;
    }

    /**
     * 处理 tools/call 请求
     */
    private JsonNode handleToolsCall(JsonNode params) {
        String toolName = params.has("name") ? params.get("name").asText() : null;
        JsonNode arguments = params.has("arguments") ? params.get("arguments") : objectMapper.createObjectNode();

        if (toolName == null || toolName.isEmpty()) {
            // W3.10：与工具报错信封一致（{success:false,error:...}，isError=true），不再返回裸文本
            return McpToolHelper.createErrorResult("Missing tool name");
        }
        if (!serverModeService.isToolAllowed(toolName)) {
            return McpToolHelper.createErrorResult(serverModeService.unsupportedMessage(toolName));
        }

        McpToolHandler handler = toolHandlers.get(toolName);
        if (handler == null) {
            return McpToolHelper.createErrorResult("Unknown tool: " + toolName);
        }

        try {
            return handler.handle(arguments);
        } catch (Exception e) {
            logger.error("执行 MCP Tool 异常: tool={}", toolName, e);
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }

    /**
     * 创建成功响应
     */
    private ObjectNode createSuccessResponse(JsonNode id, JsonNode result) {
        ObjectNode response = objectMapper.createObjectNode();
        response.put("jsonrpc", "2.0");
        if (id != null) {
            response.set("id", id);
        }
        response.set("result", result);
        return response;
    }

    /**
     * 创建错误响应
     */
    private ObjectNode createErrorResponse(JsonNode id, int code, String message) {
        ObjectNode response = objectMapper.createObjectNode();
        response.put("jsonrpc", "2.0");
        if (id != null) {
            response.set("id", id);
        }
        ObjectNode error = objectMapper.createObjectNode();
        error.put("code", code);
        error.put("message", message);
        response.set("error", error);
        return response;
    }
}
