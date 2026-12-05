package com.github.adrninistrator.jacgserver.service.impl;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

/**
 * 检查完成态下一步建议动作生成验证（2026-11-04）
 */
public class CompatNextActionsTest {

    @Test
    public void testClassLevelOnlyWithReviewUnits() {
        List<Map<String, Object>> actions = CompatServiceImpl.genNextActions(
                "p1", "/result", null, null, 3, null);
        Assertions.assertEquals(3, actions.size());
        Assertions.assertEquals("read_and_report", actions.get(0).get("action"));
        Assertions.assertEquals("get_compat_analysis_guide", actions.get(0).get("tool"));
        Assertions.assertEquals("deep_dive", actions.get(1).get("action"));
        Assertions.assertEquals("compat_gen_analysis_pack", actions.get(1).get("tool"));
        Assertions.assertEquals("method_level_check", actions.get(2).get("action"));
        // 未传上一期目录时不应建议 diff
        Assertions.assertFalse(actions.stream().anyMatch(a -> "diff_audit".equals(a.get("action"))));
    }

    @Test
    public void testMethodLevelDoneWithPreviousPeriod() {
        List<Map<String, Object>> actions = CompatServiceImpl.genNextActions(
                "p1", "/result-new", "/result-new", null, 0, "/result-old");
        Assertions.assertEquals(2, actions.size());
        Assertions.assertEquals("read_and_report", actions.get(0).get("action"));
        Assertions.assertEquals("diff_audit", actions.get(1).get("action"));
        @SuppressWarnings("unchecked")
        Map<String, Object> diffParams = (Map<String, Object>) actions.get(1).get("params");
        Assertions.assertEquals("/result-old", diffParams.get("oldResultDir"));
        Assertions.assertEquals("/result-new", diffParams.get("newResultDir"));
        Assertions.assertEquals(Boolean.TRUE, diffParams.get("strict"));
        // 方法级已有结果 / 无待确认单元 → 不建议深挖与方法级
        Assertions.assertFalse(actions.stream().anyMatch(a -> "deep_dive".equals(a.get("action"))));
        Assertions.assertFalse(actions.stream().anyMatch(a -> "method_level_check".equals(a.get("action"))));
    }

    @Test
    public void testMethodLevelFallbackShouldNotSuggestMethodLevel() {
        List<Map<String, Object>> actions = CompatServiceImpl.genNextActions(
                "p1", "/result", null, "堆内存不足", 0, null);
        Assertions.assertEquals(1, actions.size());
        Assertions.assertEquals("read_and_report", actions.get(0).get("action"));
    }

    @Test
    public void testBlankResultDir() {
        Assertions.assertTrue(CompatServiceImpl.genNextActions(
                "p1", null, null, null, 0, null).isEmpty());
    }

    /**
     * P1-3：focused_db_report.md 已存在时不再建议 deep_dive。
     */
    @Test
    public void testDeepDiveSkippedWhenFocusedReportExists() throws Exception {
        File resultDir = Files.createTempDirectory("compat-next-actions").toFile();
        try {
            List<Map<String, Object>> actions = CompatServiceImpl.genNextActions(
                    "p1", resultDir.getAbsolutePath(), null, null, 3, null);
            Assertions.assertTrue(containsAction(actions, "deep_dive"),
                    "未生成 focused 报告时应建议深挖: " + actions);

            Files.write(new File(resultDir, "focused_db_report.md").toPath(), new byte[0]);

            actions = CompatServiceImpl.genNextActions(
                    "p1", resultDir.getAbsolutePath(), null, null, 3, null);
            Assertions.assertFalse(containsAction(actions, "deep_dive"),
                    "已生成 focused 报告后不应再建议深挖: " + actions);
            Assertions.assertTrue(containsAction(actions, "read_and_report"));
        } finally {
            deleteRecursively(resultDir);
        }
    }

    private static boolean containsAction(List<Map<String, Object>> actions, String action) {
        for (Map<String, Object> item : actions) {
            if (action.equals(item.get("action"))) {
                return true;
            }
        }
        return false;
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