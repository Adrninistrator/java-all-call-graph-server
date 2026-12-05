package com.github.adrninistrator.jacgserver.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ProjectConfigBackfill 单元测试（2026-10-18）
 * <p>
 * 使用classpath中库自带的真实配置模板（jacg/javacg2 jar内资源）构造"存量项目旧配置"场景，
 * 验证缺失键补齐、已有键保留、幂等性。不依赖Spring上下文，直接实例化被测组件。
 * <p>
 * 断言的键（db.h2.compact/compat.noise.rule/parse.thread.num）为当前库版本模板中存在的键，
 * 库模板未来移除对应键时本测试会失败提示同步调整。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
class ProjectConfigBackfillTest {

    private ProjectConfigBackfill backfill;

    private Path tempDir;

    @BeforeEach
    void setUp() throws IOException {
        backfill = new ProjectConfigBackfill();
        tempDir = Files.createTempDirectory("jacg_backfill_test");
    }

    @AfterEach
    void tearDown() throws IOException {
        deleteRecursively(tempDir);
    }

    /*
        场景1：存量项目配置缺失新键（db.h2.compact等），补齐后：
        - 缺失键以模板默认值追加
        - 已存在的键值不被修改
        - 追加内容带自动补齐说明头
     */
    @Test
    void testBackfillAppendsMissingKeys() throws IOException {
        // 构造存量旧配置：只有db.use.h2一个键（模拟旧版本模板写入的项目）
        Path dbConf = writeConfigFile("_jacg_config/config_db.properties",
                "# 旧配置", "db.use.h2=true");
        // 主配置存在（键较少，触发缺失键补齐）
        writeConfigFile("_jacg_config/config.properties",
                "call.graph.gen.thread.num=20");
        // javacg2配置：已有parse.thread.num用户自定义值
        Path javacg2Conf = writeConfigFile("_javacg2_config/config.properties",
                "parse.thread.num=8");

        int appended = backfill.backfillDir(tempDir.toString());

        // db.h2.compact缺失被补齐（jacg模板中存在且默认true）
        List<String> dbLines = Files.readAllLines(dbConf, StandardCharsets.UTF_8);
        assertTrue(containsKeyWithValue(dbLines, "db.h2.compact", "true"), "db.h2.compact应被补齐为默认值true");
        // 已存在的键不被修改
        assertTrue(containsKeyWithValue(dbLines, "db.use.h2", "true"), "已有键db.use.h2应保留");
        // 补齐说明头存在
        assertTrue(dbLines.stream().anyMatch(l -> l.contains("服务自动补齐")), "应包含自动补齐说明头");
        // 补齐计数正确
        assertTrue(appended >= 1, "补齐键数量应大于等于1，实际: " + appended);

        // javacg2配置：用户自定义值保留，模板中新增键被补齐
        List<String> javacg2Lines = Files.readAllLines(javacg2Conf, StandardCharsets.UTF_8);
        assertTrue(containsKeyWithValue(javacg2Lines, "parse.thread.num", "8"), "用户自定义值parse.thread.num=8应保留");
        // jacg主配置：thread.num缺失被补齐（当前模板存在且默认20）
        Path mainConf = tempDir.resolve("_jacg_config/config.properties");
        List<String> mainLines = Files.readAllLines(mainConf, StandardCharsets.UTF_8);
        assertTrue(containsKeyWithValue(mainLines, "thread.num", "20"), "thread.num应被补齐为默认值20");
        // 2026-11-06：兼容性检查配置已拆分，模板文件缺失时按模板创建
        Path compatConf = tempDir.resolve("_jacg_config/compat.properties");
        assertTrue(Files.exists(compatConf), "compat.properties不存在时应按模板创建");
        List<String> compatLines = Files.readAllLines(compatConf, StandardCharsets.UTF_8);
        assertTrue(containsKeyWithValue(compatLines, "compat.noise.rule", "true"), "compat.noise.rule应使用模板默认值true");
    }

    /*
        场景2：幂等性——第二次执行不追加任何内容
     */
    @Test
    void testBackfillIdempotent() throws IOException {
        Path dbConf = writeConfigFile("_jacg_config/config_db.properties", "db.use.h2=true");
        backfill.backfillDir(tempDir.toString());
        int linesAfterFirst = Files.readAllLines(dbConf, StandardCharsets.UTF_8).size();

        int appendedSecond = backfill.backfillDir(tempDir.toString());
        int linesAfterSecond = Files.readAllLines(dbConf, StandardCharsets.UTF_8).size();

        assertEquals(0, appendedSecond, "第二次执行应补齐0个键");
        assertEquals(linesAfterFirst, linesAfterSecond, "第二次执行后文件行数不应变化");
    }

    /*
        场景3：用户对已有键的修改不被覆盖（键存在即跳过，无论值与模板是否相同）
     */
    @Test
    void testBackfillPreservesUserModification() throws IOException {
        // 用户把新键显式配置为与模板默认不同的值
        Path dbConf = writeConfigFile("_jacg_config/config_db.properties",
                "db.use.h2=true", "db.h2.compact=false");
        // 预先移除主配置与javacg2配置文件（该场景只关心db配置）
        // （backfill对不存在的文件跳过）

        backfill.backfillDir(tempDir.toString());

        List<String> dbLines = Files.readAllLines(dbConf, StandardCharsets.UTF_8);
        assertTrue(containsKeyWithValue(dbLines, "db.h2.compact", "false"),
                "用户自定义值db.h2.compact=false应保留，不应被模板默认值true覆盖");
        // 不应重复追加同一键
        long compactCount = dbLines.stream().filter(l -> l.startsWith("db.h2.compact=")).count();
        assertEquals(1, compactCount, "db.h2.compact应只出现一次");
    }

    /*
        场景4：配置文件不存在的目录安全跳过，不抛异常；
        但独立的 compat.properties 缺失时按模板创建（2026-11-06，避免读取 compat.* 参数时报"读取配置文件出错"）
     */
    @Test
    void testBackfillSkipsMissingFiles() {
        int appended = backfill.backfillDir(tempDir.toString());
        assertTrue(appended >= 0, "无配置文件的目录不应抛异常");
        assertFalse(Files.exists(tempDir.resolve("_jacg_config/config_db.properties")), "不应主动创建 config_db.properties");
        assertTrue(Files.exists(tempDir.resolve("_jacg_config/compat.properties")), "应按模板创建 compat.properties");
        // 兼容性检查 EL/列表配置在旧项目目录中可能不存在，缺失时按模板创建，避免检查时报读取文件失败
        assertTrue(Files.exists(tempDir.resolve("_jacg_jar_compatibility/project_class_scope.av")),
                "应按模板创建 project_class_scope.av");
        assertTrue(Files.exists(tempDir.resolve("_jacg_jar_compatibility/other_h2_db_path.properties")),
                "应按模板创建 other_h2_db_path.properties");
    }

    private Path writeConfigFile(String relativePath, String... lines) throws IOException {
        Path filePath = tempDir.resolve(relativePath);
        Files.createDirectories(filePath.getParent());
        Files.write(filePath, (String.join(System.lineSeparator(), lines) + System.lineSeparator())
                .getBytes(StandardCharsets.UTF_8));
        return filePath;
    }

    private boolean containsKeyWithValue(List<String> lines, String key, String value) {
        return lines.stream().anyMatch(l -> l.trim().equals(key + "=" + value));
    }

    private void deleteRecursively(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (java.util.stream.Stream<Path> walk = Files.walk(path)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.delete(p);
                } catch (IOException ignored) {
                    // 临时目录清理失败不影响测试结果
                }
            });
        }
    }
}
