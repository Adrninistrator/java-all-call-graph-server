package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.model.entity.CallGraphExecutionRecord;
import com.github.adrninistrator.jacgserver.model.entity.FindStackExecutionRecord;
import com.github.adrninistrator.jacgserver.model.vo.CompatCheckExecVO;
import com.github.adrninistrator.jacgserver.service.CompatService;
import com.github.adrninistrator.jacgserver.service.ExecuteService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import com.github.adrninistrator.jacgserver.service.TemplateExecutionRecordService;
import com.github.adrninistrator.jacgserver.service.impl.ExecuteServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.nio.file.Path;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * query_execution_status（统一执行状态查询）单元测试：
 * type=call_graph/find_stack（按 execId）的 notFoundFiles 字段行为（输出目录存在 !not_found.txt
 * 标记文件时应返回文件名列表，不存在时不返回该字段），type=compat_check 的执行状态查询行为。
 *
 * @author adrninistrator
 * @since 1.2.0
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("query_execution_status - 统一执行状态查询")
public class QueryExecutionStatusToolTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PID = "20260101000000001";
    private static final String EXEC_ID = "20260101000000002";
    private static final String FS_EXEC_ID = "20260101000000003";
    private static final String COMPAT_EXEC_ID = "20260101000000004";

    @Mock
    private ExecuteService executeService;

    @Mock
    private ExecuteServiceImpl executeServiceImpl;

    @Mock
    private ProjectService projectService;

    @Mock
    private TemplateExecutionRecordService templateExecutionRecordService;

    @Mock
    private CompatService compatService;

    @InjectMocks
    private QueryExecutionStatusTool tool;

    @TempDir
    Path tempDir;

    private JsonNode callTool(String type, String projectId, String execId) throws Exception {
        ObjectNode a = MAPPER.createObjectNode();
        a.put("type", type);
        if (projectId != null) {
            a.put("projectId", projectId);
        }
        if (execId != null) {
            a.put("execId", execId);
        }
        JsonNode result = tool.handle(a);
        assertTrue(result.has("content"));
        return MAPPER.readTree(result.get("content").get(0).get("text").asText());
    }

    private CallGraphExecutionRecord callGraphRecord(String outputDir) {
        CallGraphExecutionRecord r = new CallGraphExecutionRecord();
        r.setId(1L);
        r.setExecId(EXEC_ID);
        r.setProjectId(PID);
        r.setDirection("4callee");
        r.setStatus("completed");
        r.setOutputDir(outputDir);
        return r;
    }

    // ============================================================
    // type=call_graph：notFoundFiles 标记文件扫描（原 query_call_graph_status 行为）
    // ============================================================

    @Test
    @DisplayName("type=call_graph：输出目录含 !not_found.txt → 返回 notFoundFiles 文件名列表")
    void callGraphNotFoundFilesPresent() throws Exception {
        File nf = tempDir.resolve("no.such.Clazz@foo()!not_found.txt").toFile();
        assertTrue(nf.createNewFile());
        // 干扰文件：正常调用链文件不应被纳入
        File normal = tempDir.resolve("Foo@bar@hash#02c.txt").toFile();
        assertTrue(normal.createNewFile());

        when(projectService.projectExists(PID)).thenReturn(true);
        when(templateExecutionRecordService.getCallGraphRecordByExecId(EXEC_ID))
                .thenReturn(callGraphRecord(tempDir.toString()));
        when(templateExecutionRecordService.getCallGraphFileInfoByRecordId(1L))
                .thenReturn(Collections.emptyList());

        JsonNode response = callTool("call_graph", PID, EXEC_ID);
        assertTrue(response.get("success").asBoolean());
        JsonNode notFound = response.get("data").get("notFoundFiles");
        assertTrue(notFound != null && notFound.isArray(), "notFoundFiles 应存在");
        boolean found = false;
        for (JsonNode n : notFound) {
            if ("no.such.Clazz@foo()!not_found.txt".equals(n.asText())) {
                found = true;
            }
            assertTrue(n.asText().endsWith("!not_found.txt"), "不应包含非标记文件: " + n.asText());
        }
        assertTrue(found, "应包含标记文件名");
    }

    @Test
    @DisplayName("type=call_graph：输出目录无标记文件 → 不返回 notFoundFiles 字段")
    void callGraphNotFoundFilesAbsent() throws Exception {
        File normal = tempDir.resolve("Foo@bar@hash#02c.txt").toFile();
        assertTrue(normal.createNewFile());

        when(projectService.projectExists(PID)).thenReturn(true);
        when(templateExecutionRecordService.getCallGraphRecordByExecId(EXEC_ID))
                .thenReturn(callGraphRecord(tempDir.toString()));
        when(templateExecutionRecordService.getCallGraphFileInfoByRecordId(1L))
                .thenReturn(Collections.emptyList());

        JsonNode response = callTool("call_graph", PID, EXEC_ID);
        assertTrue(response.get("success").asBoolean());
        assertFalse(response.get("data").has("notFoundFiles"), "无标记文件时不应有 notFoundFiles 字段");
    }

    // ============================================================
    // type=find_stack：notFoundFiles 标记文件扫描（原 query_find_stack_status 行为）
    // ============================================================

    @Test
    @DisplayName("type=find_stack：输出目录含 !not_found.txt → 返回 notFoundFiles；无则不返回")
    void findStackNotFoundFiles() throws Exception {
        FindStackExecutionRecord r = new FindStackExecutionRecord();
        r.setId(1L);
        r.setExecId(FS_EXEC_ID);
        r.setProjectId(PID);
        r.setDirection("4callee");
        r.setStatus("completed");
        r.setOutputDir(tempDir.toString());

        File nf = tempDir.resolve("no.such.Clazz@foo()!not_found.txt").toFile();
        assertTrue(nf.createNewFile());

        when(projectService.projectExists(PID)).thenReturn(true);
        when(templateExecutionRecordService.getFindStackRecordByExecId(FS_EXEC_ID)).thenReturn(r);

        JsonNode response = callTool("find_stack", PID, FS_EXEC_ID);
        assertTrue(response.get("success").asBoolean());
        JsonNode notFound = response.get("data").get("notFoundFiles");
        assertTrue(notFound != null && notFound.isArray() && notFound.size() == 1,
                "notFoundFiles 应存在且恰 1 条");
        assertTrue(notFound.get(0).asText().endsWith("!not_found.txt"));

        // 删除标记文件后不再返回该字段
        assertTrue(nf.delete());
        JsonNode response2 = callTool("find_stack", PID, FS_EXEC_ID);
        assertFalse(response2.get("data").has("notFoundFiles"), "无标记文件时不应有 notFoundFiles 字段");
    }

    // ============================================================
    // type=compat_check：兼容性检查执行状态查询（新增行为）
    // ============================================================

    @Test
    @DisplayName("type=compat_check：未传execId返回项目最近一次检查，completed含结果目录")
    void compatCheckLatestCompleted() throws Exception {
        CompatCheckExecVO vo = new CompatCheckExecVO();
        vo.setExecId(COMPAT_EXEC_ID);
        vo.setProjectId(PID);
        vo.setStatus("completed");
        vo.setResultDirPath("D:/compat/result_dir");
        vo.setMessage("检查完成，结果目录见resultDirPath，分析总览摘要见overviewSummary");

        when(projectService.projectExists(PID)).thenReturn(true);
        when(compatService.queryLatestCompatCheckExecution(PID)).thenReturn(vo);

        JsonNode response = callTool("compat_check", PID, null);
        assertTrue(response.get("success").asBoolean());
        assertEquals(COMPAT_EXEC_ID, response.get("data").get("execId").asText());
        assertEquals("completed", response.get("data").get("status").asText());
        assertEquals("D:/compat/result_dir", response.get("data").get("resultDirPath").asText());
    }

    @Test
    @DisplayName("type=compat_check：项目无执行记录 → found=false + note")
    void compatCheckNoExecution() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        when(compatService.queryLatestCompatCheckExecution(PID)).thenReturn(null);

        JsonNode response = callTool("compat_check", PID, null);
        assertTrue(response.get("success").asBoolean());
        assertFalse(response.get("data").get("found").asBoolean());
        assertTrue(response.get("data").has("note"));
    }

    @Test
    @DisplayName("type=compat_check：执行记录不属于该项目 → success=false")
    void compatCheckRecordNotBelong() throws Exception {
        CompatCheckExecVO vo = new CompatCheckExecVO();
        vo.setExecId(COMPAT_EXEC_ID);
        vo.setProjectId("20260101000000099");
        vo.setStatus("completed");

        when(projectService.projectExists(PID)).thenReturn(true);
        when(compatService.queryCompatCheckExecution(COMPAT_EXEC_ID)).thenReturn(vo);

        JsonNode response = callTool("compat_check", PID, COMPAT_EXEC_ID);
        assertFalse(response.get("success").asBoolean());
        assertTrue(response.has("error"));
    }

    // ============================================================
    // type 参数校验
    // ============================================================

    @Test
    @DisplayName("type值无效 → success=false（isError=false，业务错误）")
    void invalidType() throws Exception {
        JsonNode response = callTool("invalid_type", PID, null);
        assertFalse(response.get("success").asBoolean());
        assertTrue(response.has("error"));
        assertTrue(response.get("error").asText().contains("invalid_type"));
    }

    @Test
    @DisplayName("type=call_graph未传direction/execId → success=false 提示direction不能为空")
    void callGraphDirectionRequiredWithoutExecId() throws Exception {
        JsonNode response = callTool("call_graph", PID, null);
        assertFalse(response.get("success").asBoolean());
        assertTrue(response.get("error").asText().contains("direction"));
    }

    @Test
    @DisplayName("type=analysis：按projectId查询当前执行状态")
    void analysisByProject() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        when(executeService.isProjectExecuting(PID)).thenReturn(true);

        com.github.adrninistrator.jacgserver.model.vo.ExecutionVO execVo =
                new com.github.adrninistrator.jacgserver.model.vo.ExecutionVO();
        execVo.setStatus("running");
        execVo.setExecId(EXEC_ID);
        when(executeService.getProjectExecutionInfo(anyString())).thenReturn(execVo);

        JsonNode response = callTool("analysis", PID, null);
        assertTrue(response.get("success").asBoolean());
        assertTrue(response.get("data").get("executing").asBoolean());
        assertEquals("running", response.get("data").get("status").asText());
        assertEquals(EXEC_ID, response.get("data").get("execId").asText());
    }
}
