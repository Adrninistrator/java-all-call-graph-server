package com.github.adrninistrator.jacgserver.service.impl;

import com.adrninistrator.jacg.compatibility.nodb.NoDbHeapEstimator;
import com.adrninistrator.jacg.conf.JACGConfigBackfill;
import com.github.adrninistrator.jacgserver.enums.NoDbCheckStatusEnum;
import com.github.adrninistrator.jacgserver.model.dto.NoDbCheckOutcome;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

/**
 * 无主库方法级检查的堆预检接线验证（2026-11-04）
 *
 * <p>验证点：
 * <ol>
 *   <li>解析产物方法数估算超过当前最大堆时，检查在索引加载前快速返回 HEAP_INSUFFICIENT；</li>
 *   <li>该状态不标记为“回退完整主库”（避免 16–21 分钟无谓写库）；</li>
 *   <li>失败原因包含建议 -Xmx 的可操作提示；</li>
 *   <li>堆不足时保留解析产物（便于增大堆后重跑）。</li>
 * </ol>
 *
 * <p>运行：{@code gradlew test --tests "...CompatNoDbHeapGuardTest"}
 */
public class CompatNoDbHeapGuardTest {

    @Test
    public void testHeapInsufficientFastFail() throws Exception {
        File workDir = java.nio.file.Files.createTempDirectory("nodb-heap-guard").toFile();
        File parserDir = new File(workDir, "parse");
        File resultDir = new File(workDir, "result");
        Assertions.assertTrue(parserDir.mkdirs() || parserDir.isDirectory());
        Assertions.assertTrue(resultDir.mkdirs() || resultDir.isDirectory());
        // 项目配置文件必需（ConfigureWrapper 读取缺失会抛错）
        File configDir = new File(workDir, "_jacg_config");
        Assertions.assertTrue(configDir.mkdirs() || configDir.isDirectory());
        Assertions.assertTrue(new File(configDir, "config.properties").createNewFile());
        // 兼容性检查配置已拆分到独立的 compat.properties；backfill 应按模板创建缺失文件
        JACGConfigBackfill.backfillDir(workDir.getAbsolutePath());
        Assertions.assertTrue(new File(configDir, "compat.properties").isFile(), "backfill 应创建 compat.properties");

        long maxHeap = Runtime.getRuntime().maxMemory();
        // 构造方法数，使估算需求超过当前最大堆
        long methodCount = 0L;
        while (NoDbHeapEstimator.estimateRequiredBytes(methodCount) <= maxHeap) {
            methodCount += 100_000L;
        }
        File methodInfoFile = new File(parserDir, "method_info.txt");
        writeMethodInfo(methodInfoFile, methodCount);
        System.out.printf("[heap-guard] maxHeap=%dMB methodCount=%d required=%dMB%n",
                maxHeap / 1024 / 1024, methodCount,
                NoDbHeapEstimator.estimateRequiredBytes(methodCount) / 1024 / 1024);

        try {
            CompatServiceImpl service = new CompatServiceImpl();
            NoDbCheckOutcome outcome = service.runNoDbMethodLevelCheck("poc", workDir.getAbsolutePath(),
                    resultDir.getAbsolutePath(), "dummy_env_db", parserDir);

            System.out.printf("[heap-guard] status=%s fallback=%s reason=%s%n",
                    outcome.getStatus(), outcome.isFallbackToFullDb(), outcome.getReason());
            Assertions.assertEquals(NoDbCheckStatusEnum.HEAP_INSUFFICIENT, outcome.getStatus());
            Assertions.assertFalse(outcome.isSuccess());
            Assertions.assertFalse(outcome.isFallbackToFullDb(), "堆不足不应回退完整主库");
            Assertions.assertNotNull(outcome.getReason());
            Assertions.assertTrue(outcome.getReason().contains("-Xmx"), "原因应包含增大堆的建议: " + outcome.getReason());
            Assertions.assertTrue(methodInfoFile.isFile(), "堆不足时应保留解析产物");
        } finally {
            deleteRecursively(workDir);
        }
    }

    @Test
    public void testFallbackPolicy() {
        // 只有“未启用/未知异常”回退完整主库
        Assertions.assertTrue(NoDbCheckStatusEnum.DISABLED.isFallbackToFullDb());
        Assertions.assertTrue(NoDbCheckStatusEnum.FAILED.isFallbackToFullDb());
        Assertions.assertFalse(NoDbCheckStatusEnum.PRECONDITION_MISSING.isFallbackToFullDb());
        Assertions.assertFalse(NoDbCheckStatusEnum.HEAP_INSUFFICIENT.isFallbackToFullDb());
        Assertions.assertFalse(NoDbCheckStatusEnum.OK.isFallbackToFullDb());
    }

    private void writeMethodInfo(File file, long lineCount) throws Exception {
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8))) {
            String line = "a.b.C\t0\tm\tI\t0\t0\t0\t0\n";
            for (long i = 0; i < lineCount; i++) {
                writer.write(line);
            }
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