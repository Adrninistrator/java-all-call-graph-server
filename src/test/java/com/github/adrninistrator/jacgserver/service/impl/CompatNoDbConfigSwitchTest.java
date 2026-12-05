package com.github.adrninistrator.jacgserver.service.impl;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * 无主库模式配置验证（compat.nodb.mode）。
 * <p>
 * 2026-11-06 起兼容性检查参数独立保存在 _jacg_config/compat.properties；
 * 2026-11-09 起原 class.check.nodb / method.check.nodb / nodb.retain.parse 三个开关合并为 nodb.mode。
 */
public class CompatNoDbConfigSwitchTest {

    private File projectDir;
    private File configFile;
    private CompatServiceImpl service;

    @BeforeEach
    public void setUp() throws Exception {
        projectDir = Files.createTempDirectory("nodb-config-switch").toFile();
        File configDir = new File(projectDir, "_jacg_config");
        Assertions.assertTrue(configDir.mkdirs());
        // 兼容性检查参数已拆分到独立的 compat.properties
        configFile = new File(configDir, "compat.properties");
        service = new CompatServiceImpl();
    }

    @AfterEach
    public void tearDown() {
        deleteRecursively(projectDir);
    }

    @Test
    public void testNoDbMode() throws Exception {
        // db：方法级写完整主库，类级 class-only H2，不保留解析产物
        writeConfig("compat.nodb.mode=db\n");
        Assertions.assertEquals(Boolean.FALSE, invoke("isNoDbMethodCheckEnabled"));
        Assertions.assertEquals(Boolean.FALSE, invoke("isNoDbParseRetainEnabled"));

        // nodb：方法级无主库，保留解析产物（类级与方法级共用同一 mode，见 TestCompatNoDbModeEnum）
        writeConfig("compat.nodb.mode=nodb\n");
        Assertions.assertEquals(Boolean.TRUE, invoke("isNoDbMethodCheckEnabled"));
        Assertions.assertEquals(Boolean.TRUE, invoke("isNoDbParseRetainEnabled"));

        // nodb-no-retain：无主库但不保留解析产物
        writeConfig("compat.nodb.mode=nodb-no-retain\n");
        Assertions.assertEquals(Boolean.TRUE, invoke("isNoDbMethodCheckEnabled"));
        Assertions.assertEquals(Boolean.FALSE, invoke("isNoDbParseRetainEnabled"));

        // 未配置时按默认 nodb 处理
        writeConfig("");
        Assertions.assertEquals(Boolean.TRUE, invoke("isNoDbMethodCheckEnabled"));
        Assertions.assertEquals(Boolean.TRUE, invoke("isNoDbParseRetainEnabled"));
    }

    private Object invoke(String methodName) {
        return ReflectionTestUtils.invokeMethod(service, methodName, projectDir.getAbsolutePath(), "p1");
    }

    private void writeConfig(String content) throws Exception {
        Files.write(configFile.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }

    private void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }
}