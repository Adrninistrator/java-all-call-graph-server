package com.github.adrninistrator.jacgserver.service.impl;

import com.adrninistrator.jacg.compatibility.diff.CompatDiffResult;
import com.adrninistrator.jacg.compatibility.diff.CompatDiffSection;
import com.github.adrninistrator.jacgserver.model.vo.CompatDiffVO;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

/**
 * T9 diff 审计语义测试（2026-10-24）
 * 覆盖：无层级对比、有新增、前缀解析保留 # 标题行、jar 集合比较、口径结论置空条件。
 */
public class CompatDiffAuditTest {

    private static final String USED_CONFIG = "# 说明\n"
            + "## 6.6. _jacg_jar_compatibility/organization_package_prefixes.properties\n"
            + "- 参数说明\n\n```\n(示例) com.example.\n```\n\n"
            + "- 当前使用参数值\n\n```\ncom.example.\n```\n\n## 6.7. other.properties\n";

    private static final String SCOPE_SECTION_PREFIX = "## 8.1. _jacg_jar_compatibility/project_class_scope.av\n"
            + "- 参数说明\n\n```\n(示例) string.equalsAny(outer_dir_name, 'apps')\n```\n\n"
            + "- 当前使用参数值\n\n```\n";

    private static String usedConfigWithExpression(String expression) {
        return USED_CONFIG + SCOPE_SECTION_PREFIX + expression + "\n```\n";
    }

    private static final String ALL_FILE_HEADER = "引用类名\t引用类在jar文件中的路径\t引用类所在jar文件路径\t被引用的类名\n";
    private static final String ALL_FILE_ROW = "com.foo.A\tdep.jar/com/foo/A.class\tD:/lib/dep.jar\tcom.foo.Missing\n";

    @Test
    public void testAuditPassedAndScopeConsistent() throws Exception {
        File oldDir = createResultDir(true, true);
        File newDir = createResultDir(true, true);
        CompatDiffVO vo = invokeAudit(section(0), null, null, oldDir, newDir);

        Assertions.assertEquals(Boolean.TRUE, vo.getAuditPassed());
        Assertions.assertEquals(Boolean.TRUE, vo.getScopeConsistent());
        Assertions.assertTrue(vo.getScopeNote().contains("一致"));
    }

    @Test
    public void testAddedRecordFailsAudit() throws Exception {
        File oldDir = createResultDir(true, true);
        File newDir = createResultDir(true, true);
        CompatDiffVO vo = invokeAudit(section(2), null, null, oldDir, newDir);

        Assertions.assertEquals(Boolean.FALSE, vo.getAuditPassed());
        Assertions.assertTrue(vo.getAuditMessage().contains("类级新增2"));
    }

    @Test
    public void testNoComparedLevelIsNull() throws Exception {
        File oldDir = createResultDir(true, true);
        File newDir = createResultDir(true, true);
        CompatDiffVO vo = invokeAudit(null, null, null, oldDir, newDir);

        Assertions.assertNull(vo.getAuditPassed());
        Assertions.assertTrue(vo.getAuditMessage().contains("无法审计"));
    }

    @Test
    public void testPrefixUnreadableMakesScopeNull() throws Exception {
        File oldDir = createResultDir(true, true);
        File newDir = createResultDir(false, true);
        CompatDiffVO vo = invokeAudit(section(0), null, null, oldDir, newDir);

        // 前缀未读到、jar 可比较：不能给“口径一致”的确定结论
        Assertions.assertNull(vo.getScopeConsistent());
        Assertions.assertTrue(vo.getScopeNote().contains("未校验前缀口径"));
    }

    @Test
    public void testSameScopeExpressionConsistent() throws Exception {
        String expression = "string.equalsAny(outer_dir_name, 'apps')";
        File oldDir = createResultDir(usedConfigWithExpression(expression), true);
        File newDir = createResultDir(usedConfigWithExpression(expression), true);
        CompatDiffVO vo = invokeAudit(section(0), null, null, oldDir, newDir);

        Assertions.assertEquals(Boolean.TRUE, vo.getScopeConsistent());
        Assertions.assertTrue(vo.getScopeNote().contains("一致"));
    }

    @Test
    public void testDifferentScopeExpressionInconsistent() throws Exception {
        File oldDir = createResultDir(usedConfigWithExpression("string.equalsAny(outer_dir_name, 'apps')"), true);
        File newDir = createResultDir(usedConfigWithExpression(
                "string.equalsAny(outer_dir_name, 'apps') || string.startsWith(class_name, 'com.example.')"), true);
        CompatDiffVO vo = invokeAudit(section(0), null, null, oldDir, newDir);

        Assertions.assertEquals(Boolean.FALSE, vo.getScopeConsistent());
        Assertions.assertTrue(vo.getScopeNote().contains("项目类范围表达式变化"));
    }

    @Test
    public void testOneSideExpressionInconsistent() throws Exception {
        File oldDir = createResultDir(usedConfigWithExpression("string.equalsAny(outer_dir_name, 'apps')"), true);
        File newDir = createResultDir(true, true);
        CompatDiffVO vo = invokeAudit(section(0), null, null, oldDir, newDir);

        Assertions.assertEquals(Boolean.FALSE, vo.getScopeConsistent());
        Assertions.assertTrue(vo.getScopeNote().contains("项目类范围表达式变化"));
    }

    private CompatDiffVO invokeAudit(CompatDiffSection classSection, CompatDiffSection methodSection,
                                     CompatDiffSection fieldSection, File oldDir, File newDir) throws Exception {
        CompatDiffResult diffResult = new CompatDiffResult(classSection, methodSection, fieldSection,
                methodSection == null ? "方法级未对比" : null, fieldSection == null ? "字段级未对比" : null);
        CompatDiffVO vo = new CompatDiffVO();
        CompatServiceImpl service = new CompatServiceImpl();
        Method method = CompatServiceImpl.class.getDeclaredMethod("applyDiffAudit", CompatDiffVO.class,
                CompatDiffResult.class, String.class, String.class);
        method.setAccessible(true);
        method.invoke(service, vo, diffResult, oldDir.getAbsolutePath(), newDir.getAbsolutePath());
        return vo;
    }

    private CompatDiffSection section(int addedNum) {
        return new CompatDiffSection(1, 1 + addedNum, addedNum, 0,
                Collections.emptyMap(), Collections.emptyMap(),
                Collections.emptyList(), Collections.emptyList(),
                Collections.emptySet(), Collections.emptySet());
    }

    private File createResultDir(boolean withUsedConfig, boolean withAllFile) throws Exception {
        return createResultDir(withUsedConfig ? USED_CONFIG : null, withAllFile);
    }

    private File createResultDir(String usedConfigText, boolean withAllFile) throws Exception {
        File dir = Files.createTempDirectory("compat-diff").toFile();
        dir.deleteOnExit();
        if (usedConfigText != null) {
            File usedConfig = new File(dir, "_jacg_used_config.md");
            Files.write(usedConfig.toPath(), usedConfigText.getBytes(StandardCharsets.UTF_8));
            usedConfig.deleteOnExit();
        }
        if (withAllFile) {
            File allFile = new File(dir, "1.被引用的不存在的类信息_全量.md");
            Files.write(allFile.toPath(), (ALL_FILE_HEADER + ALL_FILE_ROW).getBytes(StandardCharsets.UTF_8));
            allFile.deleteOnExit();
        }
        return dir;
    }
}