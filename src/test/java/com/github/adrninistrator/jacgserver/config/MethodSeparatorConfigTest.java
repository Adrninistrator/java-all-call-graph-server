package com.github.adrninistrator.jacgserver.config;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.util.Arrays;
import java.util.List;

/**
 * 类名/方法名分隔符配置验证（2026-11-19）
 */
public class MethodSeparatorConfigTest {

    @Test
    public void testDefaultColon() throws Exception {
        MethodSeparatorConfig config = newConfig(":");
        Assertions.assertEquals(':', config.getSeparator());
        Assertions.assertEquals("com.example.Foo:bar()", config.normalizeFullMethod("com.example.Foo:bar()"));
    }

    @Test
    public void testCustomSeparatorAndColonCompatible() throws Exception {
        MethodSeparatorConfig config = newConfig("#");
        Assertions.assertEquals('#', config.getSeparator());
        // 自定义分隔符
        Assertions.assertEquals("com.example.Foo:bar(java.lang.String)",
                config.normalizeFullMethod("com.example.Foo#bar(java.lang.String)"));
        // 原 : 仍兼容
        Assertions.assertEquals("com.example.Foo:bar(java.lang.String)",
                config.normalizeFullMethod("com.example.Foo:bar(java.lang.String)"));

        List<String> normalized = config.normalizeEntryMethods(Arrays.asList(
                "com.example.Foo#bar(java.lang.String)",
                "com.example.Foo:bar(java.lang.String)",
                "com.example.Foo"));
        Assertions.assertEquals(Arrays.asList(
                "com.example.Foo:bar(java.lang.String)",
                "com.example.Foo:bar(java.lang.String)",
                "com.example.Foo"), normalized);
    }

    @Test
    public void testInvalidSeparatorFallsBackToColon() throws Exception {
        MethodSeparatorConfig config = newConfig("##");
        Assertions.assertEquals(':', config.getSeparator());
        Assertions.assertEquals("com.example.Foo:bar()", config.normalizeFullMethod("com.example.Foo:bar()"));
    }

    @Test
    public void testUpdatePersistsAndOverridesYml() throws Exception {
        File file = File.createTempFile("method-separator", ".properties");
        Assertions.assertTrue(file.delete());

        MethodSeparatorConfig config = newConfigWithPath(":", file);
        config.updateSeparator("#");
        Assertions.assertEquals('#', config.getSeparator());
        Assertions.assertTrue(file.isFile());

        // 重新初始化：页面保存的文件优先于 application.yml
        MethodSeparatorConfig reread = newConfigWithPath(":", file);
        Assertions.assertEquals('#', reread.getSeparator());
    }

    @Test
    public void testUpdateInvalidRejected() throws Exception {
        MethodSeparatorConfig config = newConfig(":");
        Assertions.assertThrows(IllegalArgumentException.class, () -> config.updateSeparator("##"));
        Assertions.assertEquals(':', config.getSeparator());
    }

    private MethodSeparatorConfig newConfig(String separator) throws Exception {
        File file = File.createTempFile("method-separator", ".properties");
        Assertions.assertTrue(file.delete());
        return newConfigWithPath(separator, file);
    }

    private MethodSeparatorConfig newConfigWithPath(String separator, File file) {
        GlobalConfigService globalConfigService = new GlobalConfigService();
        ReflectionTestUtils.setField(globalConfigService, "globalConfigPath", file.getAbsolutePath());
        globalConfigService.init();

        MethodSeparatorConfig config = new MethodSeparatorConfig();
        ReflectionTestUtils.setField(config, "configuredSeparator", separator);
        ReflectionTestUtils.setField(config, "globalConfigService", globalConfigService);
        config.init();
        return config;
    }
}