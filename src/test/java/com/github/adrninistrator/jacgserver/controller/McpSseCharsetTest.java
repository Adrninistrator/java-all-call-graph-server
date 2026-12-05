package com.github.adrninistrator.jacgserver.controller;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;

import javax.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.util.Arrays;

/**
 * 验证 MCP SSE 端点声明了 UTF-8 charset。
 *
 * <p>说明：SseEmitter 的实际响应头由 Spring 的 ResponseBodyEmitterReturnValueHandler 写入，
 * 该测试先验证 Controller 的 produces 声明；实际响应头可用
 * curl -D - -sN --max-time 3 http://127.0.0.1:34567/mcp/sse 复核。
 */
public class McpSseCharsetTest {

    @Test
    void testSseProducesCharset() throws Exception {
        Method method = McpController.class.getMethod("connectSse", HttpServletRequest.class, String.class);
        GetMapping mapping = method.getAnnotation(GetMapping.class);
        Assertions.assertNotNull(mapping, "connectSse 应有 @GetMapping");
        Assertions.assertTrue(Arrays.asList(mapping.produces()).contains("text/event-stream;charset=UTF-8"),
                "SSE produces 应包含 text/event-stream;charset=UTF-8，实际=" + Arrays.toString(mapping.produces()));
    }
}
