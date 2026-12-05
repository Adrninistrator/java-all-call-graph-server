package com.github.adrninistrator.jacgserver.mcp.tool;

import com.github.adrninistrator.jacgserver.util.FileUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FileUtil.isSafePathSegment 单元测试：防 projectId/templateId 路径穿越。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@DisplayName("路径段安全校验（防 ../ 穿越）")
public class PathSegmentSafetyTest {

    @Test
    @DisplayName("合法 ID：时间戳、default_template_*、含短横线")
    void safeIds() {
        assertTrue(FileUtil.isSafePathSegment("20260619202516417"));
        assertTrue(FileUtil.isSafePathSegment("default_template_4ee"));
        assertTrue(FileUtil.isSafePathSegment("default_template_4er"));
        assertTrue(FileUtil.isSafePathSegment("a-b_c-1"));
        assertTrue(FileUtil.isSafePathSegment("ABC"));
    }

    @Test
    @DisplayName("穿越/非法：..、分隔符、反斜杠、空白、null、点")
    void unsafeIds() {
        assertFalse(FileUtil.isSafePathSegment(null));
        assertFalse(FileUtil.isSafePathSegment(""));
        assertFalse(FileUtil.isSafePathSegment(".."));
        assertFalse(FileUtil.isSafePathSegment("../x"));
        assertFalse(FileUtil.isSafePathSegment("../../20260621174416377/templates/default_template_4ee"));
        assertFalse(FileUtil.isSafePathSegment("../build/libs/project_conf/20260606223947009"));
        assertFalse(FileUtil.isSafePathSegment("a/b"));
        assertFalse(FileUtil.isSafePathSegment("a\\b"));
        assertFalse(FileUtil.isSafePathSegment("a b"));
        assertFalse(FileUtil.isSafePathSegment("a.b"));
        assertFalse(FileUtil.isSafePathSegment(" a"));
        assertFalse(FileUtil.isSafePathSegment("a "));
    }
}
