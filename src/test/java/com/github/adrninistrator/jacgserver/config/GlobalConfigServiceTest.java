package com.github.adrninistrator.jacgserver.config;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;

/**
 * 全局配置文件读写验证（2026-11-19）
 */
public class GlobalConfigServiceTest {

    @Test
    public void testSetAndReload() throws Exception {
        File file = File.createTempFile("global-config", ".properties");
        Assertions.assertTrue(file.delete());

        GlobalConfigService service = newService(file);
        Assertions.assertNull(service.get(GlobalConfigService.KEY_METHOD_SEPARATOR));

        service.set(GlobalConfigService.KEY_METHOD_SEPARATOR, "#");
        service.set(GlobalConfigService.KEY_NODB_CACHE_PROJECTS, "3");
        Assertions.assertEquals("#", service.get(GlobalConfigService.KEY_METHOD_SEPARATOR));
        Assertions.assertEquals(3, service.getInt(GlobalConfigService.KEY_NODB_CACHE_PROJECTS, 2));

        // 重新加载：模拟服务重启
        GlobalConfigService reloaded = newService(file);
        Assertions.assertEquals("#", reloaded.get(GlobalConfigService.KEY_METHOD_SEPARATOR));
        Assertions.assertEquals(3, reloaded.getInt(GlobalConfigService.KEY_NODB_CACHE_PROJECTS, 2));
    }

    private GlobalConfigService newService(File file) {
        GlobalConfigService service = new GlobalConfigService();
        ReflectionTestUtils.setField(service, "globalConfigPath", file.getAbsolutePath());
        service.init();
        return service;
    }
}