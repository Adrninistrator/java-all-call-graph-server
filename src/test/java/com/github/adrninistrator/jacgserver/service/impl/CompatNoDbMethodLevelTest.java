package com.github.adrninistrator.jacgserver.service.impl;

import com.github.adrninistrator.jacgserver.model.dto.NoDbCheckOutcome;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * 无主库方法级检查端到端验证：真实项目配置 → 解析 → CompatNoDbIndex → 结果文件。
 */
public class CompatNoDbMethodLevelTest {

    // 私有项目配置不写死在测试代码中，通过环境变量指定后执行
    private static final String PROJECT_DIR = System.getenv("JACG_TEST_PROJECT_DIR");
    private static final String ENV_DB = "_jacg_o_jcc_env_db/jdk_21.0.4_d0cdc645/jacg_h2db_env";
    private static final String RESULT_DIR = "build/nodb_method_e2e";

    @Test
    public void testNoDbMethodLevel() throws Exception {
        Assumptions.assumeTrue(PROJECT_DIR != null && !PROJECT_DIR.trim().isEmpty(),
                "未指定测试项目目录，设置环境变量 JACG_TEST_PROJECT_DIR 后执行");
        File projectDir = new File(PROJECT_DIR);
        File envDb = new File(ENV_DB);
        Assumptions.assumeTrue(projectDir.isDirectory(), "项目配置不存在: " + projectDir.getAbsolutePath());
        Assumptions.assumeTrue(new File(envDb.getAbsolutePath() + ".mv.db").isFile(), "环境库不存在: " + envDb);
        File resultDir = new File(RESULT_DIR);
        deleteRecursively(resultDir);
        Assertions.assertTrue(resultDir.mkdirs() || resultDir.isDirectory());

        // 直接实例化时实例标识回退 default
        File pointerFile = new File(projectDir, "compat_nodb_parse_path_default.txt");
        CompatServiceImpl service = new CompatServiceImpl();
        long start = System.currentTimeMillis();
        NoDbCheckOutcome outcome = service.runNoDbMethodLevelCheck("poc", projectDir.getAbsolutePath(),
                resultDir.getAbsolutePath(), envDb.getAbsolutePath());
        try {
            Assertions.assertTrue(outcome.isSuccess(), "无主库方法级检查失败: status=" + outcome.getStatus()
                    + ", reason=" + outcome.getReason());
            Assertions.assertTrue(pointerFile.isFile(), "未生成无主库解析产物指针: " + pointerFile.getAbsolutePath());
            String parseDir = Files.readAllLines(pointerFile.toPath(), StandardCharsets.UTF_8).get(0);
            Assertions.assertTrue(new File(parseDir, "method_call.txt").isFile(), "解析产物未保留: " + parseDir);
        } finally {
            // 清理指针，避免测试影响真实项目（解析产物保留在构建目录下）
            Assertions.assertTrue(pointerFile.delete() || !pointerFile.exists());
        }
        System.out.println("[nodb-e2e] cost=" + (System.currentTimeMillis() - start) + "ms");

        assertRows("b.1.方法调用中被调用类未找到_全量.md");
        assertRows("b.2.被调用方法存在问题_全量.md");
        assertRows("b.3.被调用方法为编译器产物_全量.md");
        assertRows("c.1.被使用字段所在类未找到.md");
        // c.2 可能为空（取决于项目），存在即可
        Assertions.assertTrue(new File(resultDir, "c.2.被使用字段存在问题.md").isFile());
    }

    private void assertRows(String fileName) throws Exception {
        File file = new File(RESULT_DIR, fileName);
        Assertions.assertTrue(file.isFile(), "结果文件不存在: " + fileName);
        List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
        Assertions.assertTrue(lines.size() > 1, "结果文件无数据: " + fileName);
        System.out.println("[nodb-e2e] " + fileName + " rows=" + (lines.size() - 1));
    }

    private void deleteRecursively(File file) {
        if (!file.exists()) {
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