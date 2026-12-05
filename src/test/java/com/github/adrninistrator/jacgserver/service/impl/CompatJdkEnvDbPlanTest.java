package com.github.adrninistrator.jacgserver.service.impl;

import com.github.adrninistrator.jacgserver.service.ConfigService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;

/**
 * manage_jdk_env_db(action=plan) 的计划计算验证（2026-11-04）
 *
 * <p>验证点：
 * <ol>
 *   <li>识别 JDK 根目录/版本/jmods 源目录；</li>
 *   <li>类级计划优先仅类模式（_oc），方法级计划使用兼容模式（无后缀）；</li>
 *   <li>环境库不存在时 nextAction=需要传 jdkDir 并轮询生成；存在后 nextAction=可直接检查。</li>
 * </ol>
 */
public class CompatJdkEnvDbPlanTest {

    @Test
    @SuppressWarnings("unchecked")
    public void testPlanJdkEnvDb() throws Exception {
        File outputRoot = Files.createTempDirectory("jdk-plan").toFile();
        File jdkDir = new File(outputRoot, "jdk-21.0.4");
        Assertions.assertTrue(new File(jdkDir, "jmods").mkdirs());
        Files.write(new File(jdkDir, "release").toPath(),
                "JAVA_VERSION=\"21.0.4\"\n".getBytes(StandardCharsets.UTF_8));

        CompatServiceImpl service = new CompatServiceImpl();
        ConfigService configService = Mockito.mock(ConfigService.class);
        Mockito.when(configService.getOutputRootPath()).thenReturn(outputRoot.getAbsolutePath());
        ReflectionTestUtils.setField(service, "configService", configService);

        try {
            Map<String, Object> plan = service.planJdkEnvDb(jdkDir.getAbsolutePath());
            System.out.println("[jdk-plan] " + plan);
            Assertions.assertEquals("21.0.4", plan.get("jdkVersion"));
            Assertions.assertEquals(new File(jdkDir, "jmods").getAbsolutePath(), plan.get("sourceDir"));

            Map<String, Object> classLevel = (Map<String, Object>) plan.get("classLevel");
            Map<String, Object> methodLevel = (Map<String, Object>) plan.get("methodLevel");
            Assertions.assertEquals("only_class", classLevel.get("genMode"));
            Assertions.assertEquals("compat", methodLevel.get("genMode"));
            Assertions.assertFalse((Boolean) classLevel.get("dbFileExists"));
            Assertions.assertFalse((Boolean) methodLevel.get("dbFileExists"));
            Assertions.assertTrue(((String) classLevel.get("cacheDirName")).endsWith("_oc"));
            Assertions.assertFalse(((String) methodLevel.get("cacheDirName")).endsWith("_oc"));
            Assertions.assertEquals("call_compat_check_with_jdk_dir_and_poll_generation", plan.get("nextAction"));

            // 创建兼容模式库文件后，方法级应判定为已就绪
            String methodEnvDbPath = (String) methodLevel.get("envDbPath");
            File compatDbFile = new File(methodEnvDbPath + ".mv.db");
            Assertions.assertTrue(compatDbFile.getParentFile().mkdirs() || compatDbFile.getParentFile().isDirectory());
            Files.write(compatDbFile.toPath(), new byte[]{1});
            Map<String, Object> plan2 = service.planJdkEnvDb(jdkDir.getAbsolutePath());
            System.out.println("[jdk-plan] after compat db created: " + plan2);
            Assertions.assertTrue((Boolean) ((Map<String, Object>) plan2.get("methodLevel")).get("dbFileExists"));
            Assertions.assertEquals("call_compat_check_without_jdk_dir", plan2.get("nextAction"));
        } finally {
            deleteRecursively(outputRoot);
        }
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