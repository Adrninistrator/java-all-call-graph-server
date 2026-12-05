package com.github.adrninistrator.jacgserver.config;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 为 MCP SSE 响应强制声明 UTF-8 charset。
 *
 * <p>Spring 的 SseEmitter 返回路径会写入 Content-Type: text/event-stream（不带 charset），
 * 部分 HTTP 客户端按 latin-1 解码会切碎中文。这里在进入 handler 前设置，
 * 并包装 response，拦截 handler 后续 setContentType 覆盖，保留 charset。
 */
@Component
public class SseCharsetFilter extends OncePerRequestFilter {

    private static final String SSE_CONTENT_TYPE = "text/event-stream;charset=UTF-8";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (!request.getRequestURI().endsWith("/mcp/sse")) {
            filterChain.doFilter(request, response);
            return;
        }
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(SSE_CONTENT_TYPE);
        filterChain.doFilter(request, new HttpServletResponseWrapper(response) {
            @Override
            public void setContentType(String type) {
                if (type != null && type.toLowerCase().startsWith("text/event-stream")
                        && !type.toLowerCase().contains("charset")) {
                    type = SSE_CONTENT_TYPE;
                }
                super.setContentType(type);
            }
        });
    }
}
