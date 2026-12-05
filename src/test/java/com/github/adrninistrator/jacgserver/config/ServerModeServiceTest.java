package com.github.adrninistrator.jacgserver.config;

import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.enums.ServerModeEnum;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

/**
 * 启动模式与 MCP 工具白名单单元测试。
 */
public class ServerModeServiceTest {

    @Test
    public void testAnalysisMode() throws Exception {
        ServerModeService service = newService("analysis");
        Assertions.assertEquals(ServerModeEnum.ANALYSIS, service.getMode());
        Assertions.assertTrue(service.isToolAllowed(McpToolEnum.EXECUTE_ANALYSIS));
        Assertions.assertTrue(service.isToolAllowed(McpToolEnum.QUERY_4CALLEE));
        Assertions.assertFalse(service.isToolAllowed(McpToolEnum.COMPAT_GEN_ANALYSIS_PACK));
        Assertions.assertFalse(service.isToolAllowed(McpToolEnum.MANAGE_JDK_ENV_DB));
        Assertions.assertFalse(service.isToolAllowed(McpToolEnum.COMPAT_PREFLIGHT));
        // unpack_compat_input 两种模式共用（analysis 也可用压缩包输入）
        Assertions.assertTrue(service.isToolAllowed(McpToolEnum.UNPACK_COMPAT_INPUT));
    }

    @Test
    public void testCompatMode() throws Exception {
        ServerModeService service = newService("compat");
        Assertions.assertEquals(ServerModeEnum.COMPAT, service.getMode());
        Assertions.assertTrue(service.isToolAllowed(McpToolEnum.COMPAT_GEN_ANALYSIS_PACK));
        Assertions.assertTrue(service.isToolAllowed(McpToolEnum.MANAGE_JDK_ENV_DB));
        Assertions.assertTrue(service.isToolAllowed(McpToolEnum.COMPAT_PREFLIGHT));
        Assertions.assertTrue(service.isToolAllowed(McpToolEnum.QUERY_4CALLEE));
        Assertions.assertFalse(service.isToolAllowed(McpToolEnum.EXECUTE_ANALYSIS));
        Assertions.assertFalse(service.isToolAllowed(McpToolEnum.CREATE_DEFAULT_TEMPLATE));
    }

    @Test
    public void testInvalidMode() throws Exception {
        ServerModeService service = new ServerModeService();
        Field field = ServerModeService.class.getDeclaredField("modeValue");
        field.setAccessible(true);
        field.set(service, "all");
        Assertions.assertThrows(IllegalArgumentException.class, service::init);
    }

    private ServerModeService newService(String mode) throws Exception {
        ServerModeService service = new ServerModeService();
        Field field = ServerModeService.class.getDeclaredField("modeValue");
        field.setAccessible(true);
        field.set(service, mode);
        service.init();
        return service;
    }
}