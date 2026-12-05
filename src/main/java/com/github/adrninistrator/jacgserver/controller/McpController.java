package com.github.adrninistrator.jacgserver.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.adrninistrator.jacgserver.config.McpConfig;
import com.github.adrninistrator.jacgserver.mcp.McpRequestHandler;
import com.github.adrninistrator.jacgserver.mcp.McpSseSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * MCP (Model Context Protocol) 控制器
 *
 * 同时支持两种 MCP 传输协议：
 *
 * 1. HTTP+SSE 传输（兼容旧版客户端）：
 *    - GET  /mcp/sse       建立 SSE 连接，客户端通过此连接接收服务端消息
 *    - POST /mcp/message   客户端通过此端点发送 JSON-RPC 请求，响应通过 SSE 连接返回
 *
 * 2. Streamable HTTP 传输（MCP 2025-03-26 版本新增）：
 *    - POST /mcp/sse       客户端发送 JSON-RPC 请求，服务端统一返回 JSON 响应
 *    - GET  /mcp/sse       建立 SSE 连接，支持通过 Mcp-Session-Id 头重连已有会话
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@RestController
@RequestMapping
public class McpController {

    private static final Logger logger = LoggerFactory.getLogger(McpController.class);

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final java.util.concurrent.ScheduledExecutorService sseExecutor = java.util.concurrent.Executors.newScheduledThreadPool(
            Math.max(4, Runtime.getRuntime().availableProcessors()));

    /**
     * Streamable HTTP 传输的会话ID响应头名称
     */
    private static final String MCP_SESSION_ID_HEADER = "Mcp-Session-Id";

    @Autowired
    private McpRequestHandler requestHandler;

    /**
     * SSE 端点 - 建立 SSE 连接
     *
     * 支持两种场景：
     * 1. 新建连接：客户端不带 Mcp-Session-Id 头，服务端创建新会话
     * 2. 重连：客户端携带 Mcp-Session-Id 头，服务端恢复已有会话并刷新 SseEmitter
     */
    @GetMapping(value = McpConfig.SSE_ENDPOINT, produces = "text/event-stream;charset=UTF-8")
    public SseEmitter connectSse(
            HttpServletRequest request,
            @RequestHeader(value = MCP_SESSION_ID_HEADER, required = false) String sessionHeader) {
        String scheme = request.getScheme();
        String serverName = request.getServerName();
        int serverPort = request.getServerPort();
        String contextPath = request.getContextPath();

        McpSseSession session;

        // 支持通过 Mcp-Session-Id 头重连已有会话
        if (sessionHeader != null && !sessionHeader.isEmpty()) {
            session = requestHandler.getSession(sessionHeader);
            if (session != null) {
                session.refreshEmitter();
                logger.info("MCP SSE 重连: sessionId={}", sessionHeader);
            } else {
                logger.warn("MCP SSE 重连失败，会话不存在: sessionId={}，创建新会话", sessionHeader);
                session = requestHandler.createSession();
            }
        } else {
            session = requestHandler.createSession();
        }

        final McpSseSession finalSession = session;
        SseEmitter emitter = finalSession.getEmitter();
        finalSession.setEmitterAttached(true);

        logger.info("收到 MCP SSE 连接请求，服务端口: {}，SSE 端点: {}://{}:{}{}{}，sessionId={}",
                serverPort, scheme, serverName, serverPort, contextPath, McpConfig.SSE_ENDPOINT, finalSession.getSessionId());

        // 构建消息端点 URL
        StringBuilder endpointUrl = new StringBuilder();
        endpointUrl.append(scheme).append("://").append(serverName);
        if (("http".equals(scheme) && serverPort != 80) || ("https".equals(scheme) && serverPort != 443)) {
            endpointUrl.append(":").append(serverPort);
        }
        endpointUrl.append(contextPath).append(McpConfig.MESSAGE_ENDPOINT)
                .append("?sessionId=").append(session.getSessionId());

        // 使用ScheduledExecutorService.schedule延迟发送endpoint事件，替代Thread.sleep
        sseExecutor.schedule(() -> {
            int maxRetries = 5;
            for (int i = 0; i < maxRetries; i++) {
                try {
                    finalSession.sendEvent("endpoint", endpointUrl.toString());
                    logger.info("已发送 MCP endpoint 事件: {}", endpointUrl);
                    return;
                } catch (Exception e) {
                    if (i < maxRetries - 1) {
                        logger.debug("发送 MCP endpoint 事件失败，第{}次重试", i + 1);
                    } else {
                        logger.error("发送 MCP endpoint 事件失败，已重试{}次", maxRetries, e);
                        requestHandler.removeSession(finalSession.getSessionId());
                    }
                }
            }
        }, 50, TimeUnit.MILLISECONDS);

        return emitter;
    }

    /**
     * Streamable HTTP 传输端点 - 接收客户端 JSON-RPC 请求
     *
     * 统一返回 JSON 响应（SSE 传输由 GET /mcp/sse 提供；未按 Accept 头分支——
     * 因 @PostMapping 未声明 produces=text/event-stream，SseEmitter 无 HttpMessageConverter 会 500）。
     *
     * 通过 Mcp-Session-Id 头管理会话：
     * - 首次请求（通常为 initialize）不带 Mcp-Session-Id 头，服务端创建新会话
     * - 后续请求携带 Mcp-Session-Id 头，服务端关联已有会话
     */
    @PostMapping(value = McpConfig.SSE_ENDPOINT)
    public ResponseEntity<?> handleStreamableHttp(
            @RequestBody String body,
            @RequestHeader(value = MCP_SESSION_ID_HEADER, required = false) String sessionHeader,
            @RequestHeader(value = "Accept", required = false) String acceptHeader) {

        // F6：通知类请求（无 id，如 notifications/initialized）为 fire-and-forget，不依赖会话，直接返回 202，
        // 避免会话注册时序导致 getSession 返回 null 进而 400（严格客户端可能据此断连）
        try {
            JsonNode preParse = objectMapper.readTree(body);
            // W3.11：JSON-RPC batch（数组）请求不支持，显式拒绝而非落入"通知"分支静默 202
            if (preParse.isArray()) {
                return ResponseEntity.badRequest()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"jsonrpc\":\"2.0\",\"error\":{\"code\":-32600,\"message\":\"Invalid Request: batch (array) requests are not supported\"}}");
            }
            if (!preParse.has("id") || preParse.get("id").isNull()) {
                if (sessionHeader != null && !sessionHeader.isEmpty()) {
                    McpSseSession existSession = requestHandler.getSession(sessionHeader);
                    if (existSession != null) {
                        // 会话存在则正常处理（如标记 initialized），handleRequest 对通知返回 null
                        requestHandler.handleRequest(preParse, existSession);
                    }
                }
                return ResponseEntity.accepted().build();
            }
        } catch (IOException ignore) {
            // 解析失败则走原流程
        }

        // 获取或创建会话
        McpSseSession session;
        if (sessionHeader != null && !sessionHeader.isEmpty()) {
            session = requestHandler.getSession(sessionHeader);
            if (session == null) {
                logger.warn("Streamable HTTP 传输：未找到 MCP 会话: sessionId={}", sessionHeader);
                return ResponseEntity.badRequest()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"jsonrpc\":\"2.0\",\"error\":{\"code\":-32001,\"message\":\"Session not found\"}}");
            }
        } else {
            // 非initialize请求缺少session头应返回错误，仅initialize请求创建新会话
            try {
                JsonNode request = objectMapper.readTree(body);
                String method = request.has("method") ? request.get("method").asText() : null;
                if ("initialize".equals(method)) {
                    session = requestHandler.createSession();
                    logger.info("Streamable HTTP 传输：创建新会话: sessionId={}", session.getSessionId());
                } else {
                    logger.warn("Streamable HTTP 传输：非initialize请求缺少Mcp-Session-Id头");
                    return ResponseEntity.badRequest()
                            .contentType(MediaType.APPLICATION_JSON)
                            .body("{\"jsonrpc\":\"2.0\",\"error\":{\"code\":-32001,\"message\":\"Session not found. Only initialize requests can create new sessions.\"}}");
                }
            } catch (IOException e) {
                logger.error("Streamable HTTP 传输：解析请求体失败", e);
                return ResponseEntity.badRequest()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"jsonrpc\":\"2.0\",\"error\":{\"code\":-32700,\"message\":\"Parse error\"}}");
            }
        }

        try {
            JsonNode request = objectMapper.readTree(body);
            // 传入 session，使 handleRequest 能关联会话
            JsonNode response = requestHandler.handleRequest(request, session);

            // 设置会话ID响应头
            HttpHeaders headers = new HttpHeaders();
            headers.set(MCP_SESSION_ID_HEADER, session.getSessionId());

            // 如果是通知类型请求（无id），不需要响应
            if (response == null) {
                return ResponseEntity.accepted().headers(headers).build();
            }

            String responseJson = objectMapper.writeValueAsString(response);

            // F20：统一返回 JSON（不再按 Accept 头走 SSE 分支）
            // 原因：@PostMapping 未声明 produces=text/event-stream，SseEmitter 无 HttpMessageConverter 会 500
            // 统一 JSON 兼容所有 MCP 客户端（GET /mcp/sse 仍提供 SSE 传输）
            return ResponseEntity.ok().headers(headers)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(responseJson);
        } catch (IOException e) {
            // W3.12：JSON 解析失败返回 JSON-RPC -32700 错误体（此前为 400 空体）
            logger.error("Streamable HTTP 传输：JSON 解析失败: sessionId={}", session.getSessionId(), e);
            return ResponseEntity.badRequest()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("{\"jsonrpc\":\"2.0\",\"error\":{\"code\":-32700,\"message\":\"Parse error\"}}");
        } catch (Exception e) {
            logger.error("Streamable HTTP 传输：处理 MCP 消息异常: sessionId={}", session.getSessionId(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 消息端点 - 接收客户端 JSON-RPC 请求（HTTP+SSE 传输方式）
     *
     * 客户端通过此端点发送 JSON-RPC 请求，服务端处理后将响应通过 SSE 连接返回。
     */
    @PostMapping(value = McpConfig.MESSAGE_ENDPOINT)
    public ResponseEntity<Void> handleMessage(
            @RequestParam("sessionId") String sessionId,
            @RequestBody String body) {

        logger.debug("收到 MCP 消息: sessionId={}", sessionId);

        McpSseSession session = requestHandler.getSession(sessionId);
        if (session == null) {
            logger.warn("未找到 MCP 会话: sessionId={}", sessionId);
            return ResponseEntity.badRequest().build();
        }

        try {
            JsonNode request = objectMapper.readTree(body);
            JsonNode response = requestHandler.handleRequest(request, session);

            // 如果是通知类型请求（无id），不需要响应
            if (response == null) {
                return ResponseEntity.accepted().build();
            }

            // 通过 SSE 连接发送响应
            String responseJson = objectMapper.writeValueAsString(response);
            session.sendEvent("message", responseJson);

            logger.debug("MCP 响应已发送: sessionId={}", sessionId);
            return ResponseEntity.accepted().build();
        } catch (IOException e) {
            logger.error("处理 MCP 消息异常: sessionId={}", sessionId, e);
            return ResponseEntity.badRequest().build();
        } catch (Exception e) {
            logger.error("处理 MCP 消息异常: sessionId={}", sessionId, e);
            return ResponseEntity.internalServerError().build();
        }
    }
}
