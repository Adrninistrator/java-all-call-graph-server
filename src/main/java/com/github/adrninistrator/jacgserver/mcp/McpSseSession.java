package com.github.adrninistrator.jacgserver.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * MCP SSE 会话
 *
 * 封装 SSE 连接和会话信息。
 * SSE连接超时属于正常现象，客户端会自动重连。
 * 支持通过 Mcp-Session-Id 头重连已有会话，重新创建 SseEmitter。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public class McpSseSession {

    private static final Logger logger = LoggerFactory.getLogger(McpSseSession.class);

    /** SSE连接超时时间（毫秒），15分钟 */
    // 说明：compat_gen_analysis_pack 传入jdkDir首次执行时，JDK环境库生成（jmod解包+解析+写库）+检查可达10分钟以上，
    // SSE连接超时需覆盖该场景，否则同步工具的响应会在执行完成前随连接超时丢失（客户端可自动重连，会话不失效）
    public static final long SSE_TIMEOUT = 900000L;

    private final String sessionId;
    private volatile SseEmitter emitter;
    private volatile boolean initialized;

    /** 最后活跃时间（每次 handleRequest 更新），用于 reaper 判定会话是否过期（§1.7） */
    private volatile long lastActiveAt;

    /** emitter 是否已挂到 HTTP 响应（GET /mcp/sse 时置 true）；POST-only 会话为 false，靠 reaper 清理 */
    private volatile boolean emitterAttached;

    /** 客户端能力信息 */
    private volatile JsonNode clientCapabilities;

    /** 客户端 locale（U3：从 initialize 的 _meta.locale 解析，用于 tools/list 返回中/英描述） */
    private volatile String locale;

    /** 超时或完成时的回调，用于清理会话。使用AtomicReference保证原子性，避免多个回调同时执行 */
    private final AtomicReference<Runnable> onSessionClose = new AtomicReference<>();

    public McpSseSession(String sessionId) {
        this.sessionId = sessionId;
        this.emitter = createEmitter();
        this.initialized = false;
        this.lastActiveAt = System.currentTimeMillis();
    }

    /**
     * 创建新的 SseEmitter 并注册回调
     */
    private SseEmitter createEmitter() {
        SseEmitter newEmitter = new SseEmitter(SSE_TIMEOUT);
        // 捕获当前 emitter 引用，回调触发时校验其是否仍为当前 emitter，
        // 防止重连后被替换的旧 emitter 延迟触发回调时误删会话
        final SseEmitter currentEmitter = newEmitter;

        newEmitter.onCompletion(() -> {
            logger.info("MCP SSE 连接完成: sessionId={}", sessionId);
            cleanupIfCurrentEmitter(currentEmitter);
        });

        newEmitter.onTimeout(() -> {
            logger.info("MCP SSE 连接超时: sessionId={}，客户端会自动重连", sessionId);
            cleanupIfCurrentEmitter(currentEmitter);
        });

        newEmitter.onError(e -> {
            logger.warn("MCP SSE 连接异常: sessionId={}, error={}", sessionId, e.getMessage());
            cleanupIfCurrentEmitter(currentEmitter);
        });

        return newEmitter;
    }

    /**
     * 仅当指定 emitter 仍为当前 emitter 时执行会话清理。
     * 重连后旧 emitter 被替换，其延迟触发的回调因 this.emitter != currentEmitter 而被跳过，避免误删会话；
     * 当前 emitter 超时/完成时正常清理。onSessionClose 的 getAndSet 保证只执行一次。
     */
    private void cleanupIfCurrentEmitter(SseEmitter expectedEmitter) {
        if (this.emitter != expectedEmitter) {
            return;
        }
        Runnable closeHandler = onSessionClose.getAndSet(null);
        if (closeHandler != null) {
            closeHandler.run();
        }
    }

    /**
     * 刷新 SseEmitter，用于 SSE 重连
     * 客户端通过 Mcp-Session-Id 头重连时调用，创建新的 SseEmitter 替代已超时的旧连接
     */
    public void refreshEmitter() {
        // 先抑制旧 emitter 的清理回调（捕获 removeSession），避免 complete() 同步触发 onCompletion 时误删会话
        Runnable oldClose = onSessionClose.getAndSet(null);
        try {
            this.emitter.complete();
        } catch (Exception e) {
            // 旧 emitter 可能已超时或关闭，忽略异常
        }
        this.emitter = createEmitter();
        // 为新 emitter 重新挂回清理回调；旧 emitter 的延迟回调因 emitter 已替换且 cleanupIfCurrentEmitter 校验而被跳过
        if (oldClose != null) {
            onSessionClose.set(oldClose);
        }
        logger.info("MCP SSE 会话已刷新 SseEmitter: sessionId={}", sessionId);
    }

    /**
     * 设置会话关闭时的回调
     *
     * @param onSessionClose 关闭回调
     */
    public void setOnSessionClose(Runnable onSessionClose) {
        this.onSessionClose.set(onSessionClose);
    }

    /**
     * 发送 SSE 事件
     */
    public void sendEvent(String eventName, String data) throws IOException {
        SseEmitter.SseEventBuilder event = SseEmitter.event()
                .name(eventName)
                .data(data);
        emitter.send(event);
    }

    /**
     * 完成SSE连接
     */
    public void complete() {
        emitter.complete();
    }

    public String getSessionId() {
        return sessionId;
    }

    public SseEmitter getEmitter() {
        return emitter;
    }

    public boolean isInitialized() {
        return initialized;
    }

    public void setInitialized(boolean initialized) {
        this.initialized = initialized;
    }

    public JsonNode getClientCapabilities() {
        return clientCapabilities;
    }

    public void setClientCapabilities(JsonNode clientCapabilities) {
        this.clientCapabilities = clientCapabilities;
    }

    public String getLocale() {
        return locale;
    }

    public void setLocale(String locale) {
        this.locale = locale;
    }

    public void touch() {
        this.lastActiveAt = System.currentTimeMillis();
    }

    public boolean isStale() {
        return !emitterAttached && (System.currentTimeMillis() - lastActiveAt) > SSE_TIMEOUT;
    }

    public void setEmitterAttached(boolean emitterAttached) {
        this.emitterAttached = emitterAttached;
    }
}
