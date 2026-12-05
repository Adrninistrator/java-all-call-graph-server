package com.github.adrninistrator.jacgserver.service.impl;

import com.adrninistrator.jacg.compatibility.runner.CompatAnalysisPackGenerator;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * query_db_data(compatUnits=true) 对无主库方案生成的 Triage 分析包读取验证。
 * 输入为 test runlocal $test11HybridClassLevel 生成的结果目录（pack 内容已与真实基线完全一致）。
 */
public class CompatUnitsPackTest {

    private static final String HYBRID_ROOT =
            "D:/gitee-dir/pri-code/java-callgraph-dir/java-all-call-graph/build/t11_no_db_poc/hybrid_class_level/_jacg_o_jcc";

    @Test
    public void testQueryCompatUnits() throws Exception {
        File resultDir = findLatestResultDir(new File(HYBRID_ROOT));
        Assumptions.assumeTrue(resultDir != null && new File(resultDir, CompatAnalysisPackGenerator.PACK_FILE_NAME).isFile(),
                "请先执行 TestCompatNoDbPoc.$test11HybridClassLevel");

        CompatServiceImpl service = new CompatServiceImpl();
        List<Map<String, Object>> units = service.queryCompatUnits("poc", resultDir.getAbsolutePath(), Collections.emptyMap());
        int packRows = countDataRows(new File(resultDir, CompatAnalysisPackGenerator.PACK_FILE_NAME));
        Assertions.assertEquals(packRows, units.size(), "compatUnits 数量应与分析包数据行一致");
        Assertions.assertFalse(units.isEmpty());
        Map<String, Object> first = units.get(0);
        Assertions.assertTrue(first.containsKey("单元key"));
        Assertions.assertTrue(first.containsKey("优先级"));
        Assertions.assertTrue(first.containsKey("顶层入口类"));
        Assertions.assertTrue(first.containsKey("缺失根包"));

        // 过滤验证：优先级 P2B + 缺失根包包含 io.micrometer
        Map<String, String> filters = new HashMap<>();
        filters.put("priority", "P2B");
        filters.put("missingRoot", "io.micrometer");
        List<Map<String, Object>> filtered = service.queryCompatUnits("poc", resultDir.getAbsolutePath(), filters);
        Assertions.assertFalse(filtered.isEmpty());
        for (Map<String, Object> unit : filtered) {
            Assertions.assertEquals("P2B", unit.get("优先级"));
            Assertions.assertTrue(String.valueOf(unit.get("缺失根包")).contains("io.micrometer"));
        }
        System.out.println("[compat-units] packRows=" + packRows + " units=" + units.size()
                + " filtered=" + filtered.size());
    }

    private File findLatestResultDir(File root) {
        File[] dirs = root.listFiles(File::isDirectory);
        if (dirs == null || dirs.length == 0) {
            return null;
        }
        Arrays.sort(dirs, (a, b) -> a.getName().compareTo(b.getName()));
        return dirs[dirs.length - 1];
    }

    private int countDataRows(File file) throws Exception {
        List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
        int count = 0;
        for (int i = 1; i < lines.size(); i++) {
            if (!lines.get(i).isEmpty()) {
                count++;
            }
        }
        return count;
    }
}