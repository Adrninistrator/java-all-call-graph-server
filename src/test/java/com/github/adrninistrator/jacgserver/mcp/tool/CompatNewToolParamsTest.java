package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.model.vo.CompatDiffVO;
import com.github.adrninistrator.jacgserver.service.CompatService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 兼容性检查工具新增参数/动作的单元测试（2026-11-04，不启动 Spring 上下文）
 *
 * <p>覆盖：
 * <ol>
 *   <li>`compat_result_diff` 的 `strict` 参数（true/false 透传）；</li>
 *   <li>`manage_jdk_env_db(action=plan)` 的调用与必填 jdkDir 校验。</li>
 * </ol>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("compat_result_diff strict / manage_jdk_env_db plan")
public class CompatNewToolParamsTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PID = "20260101000000001";

    @Mock
    private CompatService compatService;

    @Mock
    private ProjectService projectService;

    @InjectMocks
    private CompatResultDiffTool compatResultDiffTool;

    @InjectMocks
    private ManageJdkEnvDbTool manageJdkEnvDbTool;

    @Test
    @DisplayName("strict=true 透传给 diffAnalysisPacks")
    public void testStrictTruePassedThrough() {
        when(projectService.projectExists(PID)).thenReturn(true);
        when(compatService.diffAnalysisPacks(PID, "old", "new", true)).thenReturn(new CompatDiffVO());

        ObjectNode args = MAPPER.createObjectNode();
        args.put("projectId", PID);
        args.put("oldResultDir", "old");
        args.put("newResultDir", "new");
        args.put("strict", true);
        compatResultDiffTool.handle(args);

        verify(compatService).diffAnalysisPacks(PID, "old", "new", true);
    }

    @Test
    @DisplayName("未传 strict 时按 false 透传")
    public void testStrictDefaultFalse() {
        when(projectService.projectExists(PID)).thenReturn(true);
        when(compatService.diffAnalysisPacks(PID, "old", "new", false)).thenReturn(new CompatDiffVO());

        ObjectNode args = MAPPER.createObjectNode();
        args.put("projectId", PID);
        args.put("oldResultDir", "old");
        args.put("newResultDir", "new");
        compatResultDiffTool.handle(args);

        verify(compatService).diffAnalysisPacks(PID, "old", "new", false);
        verify(compatService, never()).diffAnalysisPacks(PID, "old", "new", true);
    }

    @Test
    @DisplayName("action=plan 调用 planJdkEnvDb")
    public void testPlanAction() {
        when(compatService.planJdkEnvDb("/opt/jdk21"))
                .thenReturn(Collections.singletonMap("nextAction", "call_compat_check_without_jdk_dir"));

        ObjectNode args = MAPPER.createObjectNode();
        args.put("action", "plan");
        args.put("jdkDir", "/opt/jdk21");
        JsonNode result = manageJdkEnvDbTool.handle(args);

        verify(compatService).planJdkEnvDb("/opt/jdk21");
        assertTrue(result.toString().contains("nextAction"), result.toString());
    }

    @Test
    @DisplayName("action=plan 缺少 jdkDir 时拒绝且不调用服务")
    public void testPlanMissingJdkDir() {
        ObjectNode args = MAPPER.createObjectNode();
        args.put("action", "plan");
        JsonNode result = manageJdkEnvDbTool.handle(args);

        assertTrue(result.toString().contains("jdkDir"), result.toString());
        verifyNoInteractions(compatService);
    }
}