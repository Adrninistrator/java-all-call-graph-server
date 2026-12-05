package com.github.adrninistrator.jacgserver.service.impl;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * JDK 环境库注册去重测试（2026-11-22）。
 * <p>
 * 同一环境库可能因 data / .\data 等路径写法不同被重复写入 other_h2_db_path.properties；
 * 注册时应按 canonical path 去重。
 */
public class CompatEnvDbRegistrationTest {

    @Test
    public void testDuplicateEquivalentPathRemoved() throws Exception {
        File projectDir = Files.createTempDirectory("compat-envdb-dedupe").toFile();
        try {
            File confDir = new File(projectDir, "_jacg_jar_compatibility");
            Assertions.assertTrue(confDir.mkdirs() || confDir.isDirectory());
            File confFile = new File(confDir, "other_h2_db_path.properties");
            String path = new File(projectDir, "jdk").getAbsolutePath();
            String samePathWithDot = new File(projectDir, "." + File.separator + "jdk").getAbsolutePath();
            Files.write(confFile.toPath(), ("# header\n" + path + "\n" + samePathWithDot + "\n").getBytes(StandardCharsets.UTF_8));

            invokeRegister(projectDir, path);

            List<String> activeLines = readActiveLines(confFile);
            Assertions.assertEquals(1, activeLines.size(), "等价路径应去重: " + activeLines);
            Assertions.assertEquals(new File(path).getCanonicalPath(), new File(activeLines.get(0)).getCanonicalPath());
        } finally {
            deleteRecursively(projectDir);
        }
    }

    @Test
    public void testDifferentPathAppended() throws Exception {
        File projectDir = Files.createTempDirectory("compat-envdb-append").toFile();
        try {
            File confDir = new File(projectDir, "_jacg_jar_compatibility");
            Assertions.assertTrue(confDir.mkdirs() || confDir.isDirectory());
            File confFile = new File(confDir, "other_h2_db_path.properties");
            String path1 = new File(projectDir, "jdk1").getAbsolutePath();
            String path2 = new File(projectDir, "jdk2").getAbsolutePath();
            Files.write(confFile.toPath(), ("# header\n" + path1 + "\n").getBytes(StandardCharsets.UTF_8));

            invokeRegister(projectDir, path2);

            List<String> activeLines = readActiveLines(confFile);
            Assertions.assertEquals(2, activeLines.size(), "不同路径应追加: " + activeLines);
        } finally {
            deleteRecursively(projectDir);
        }
    }

    private static void invokeRegister(File projectDir, String path) throws Exception {
        Method method = CompatServiceImpl.class.getDeclaredMethod("registerEnvDbPath",
                String.class, String.class, String.class);
        method.setAccessible(true);
        method.invoke(new CompatServiceImpl(), "test", projectDir.getAbsolutePath(), path);
    }

    private static List<String> readActiveLines(File file) throws Exception {
        List<String> result = new java.util.ArrayList<>();
        for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                result.add(trimmed);
            }
        }
        return result;
    }

    private static void deleteRecursively(File file) {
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