package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.config.MethodSeparatorConfig;
import com.github.adrninistrator.jacgserver.model.vo.ExecutionVO;
import com.github.adrninistrator.jacgserver.service.ExecuteService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * execute_default_template / execute_default_template_find_stack 的 depthLimit 参数单元测试
 *（不启动 Spring 上下文）：校验非法值拒绝、合法值透传、缺省传 null。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("execute 工具 depthLimit 参数校验与透传")
public class ExecuteDepthLimitParamTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PID = "20260101000000001";

    @Mock
    private ExecuteService executeService;

    @Mock
    private ProjectService projectService;

    // 默认分隔符（custom=false），归一化原样返回；避免 @InjectMocks 注入 null
    @Spy
    private MethodSeparatorConfig methodSeparatorConfig = new MethodSeparatorConfig();

    @InjectMocks
    private ExecuteDefaultTemplateTool executeTool;

    @InjectMocks
    private ExecuteDefaultTemplateFindStackTool findStackTool;

    private ObjectNode baseArgs() {
        ObjectNode a = MAPPER.createObjectNode();
        a.put("projectId", PID);
        a.put("direction", "4callee");
        a.putArray("entryMethods").add("com.example.Foo:bar()");
        return a;
    }

    private JsonNode readText(JsonNode result) throws Exception {
        assertTrue(result.has("content"));
        return MAPPER.readTree(result.get("content").get(0).get("text").asText());
    }

    private ExecutionVO runningVO() {
        ExecutionVO vo = new ExecutionVO();
        vo.setExecId("e1");
        vo.setProjectId(PID);
        vo.setStatus("running");
        return vo;
    }

    @Test
    @DisplayName("depthLimit 为负数 → success=false 且不调服务层")
    void depthLimitNegative() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        ObjectNode a = baseArgs();
        a.put("depthLimit", -1);
        JsonNode response = readText(executeTool.handle(a));
        assertFalse(response.get("success").asBoolean());
        assertTrue(response.get("error").asText().contains("depthLimit"));
        verify(executeService, never()).executeDefaultTemplate(anyString(), anyString(), anyList(), any());
    }

    @Test
    @DisplayName("depthLimit 为非数字 → success=false 且不调服务层")
    void depthLimitNotNumber() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        ObjectNode a = baseArgs();
        a.put("depthLimit", "abc");
        JsonNode response = readText(executeTool.handle(a));
        assertFalse(response.get("success").asBoolean());
        verify(executeService, never()).executeDefaultTemplate(anyString(), anyString(), anyList(), any());
    }

    @Test
    @DisplayName("depthLimit 超 int 上限（2^32+1）→ success=false 且不调服务层")
    void depthLimitOverflow() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        ObjectNode a = baseArgs();
        a.put("depthLimit", 4294967297L);
        JsonNode response = readText(executeTool.handle(a));
        assertFalse(response.get("success").asBoolean());
        verify(executeService, never()).executeDefaultTemplate(anyString(), anyString(), anyList(), any());
    }

    @Test
    @DisplayName("depthLimit=2 → 透传给服务层")
    void depthLimitPassThrough() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        when(executeService.executeDefaultTemplate(eq(PID), eq("4callee"), anyList(), eq(2)))
                .thenReturn(runningVO());
        ObjectNode a = baseArgs();
        a.put("depthLimit", 2);
        JsonNode response = readText(executeTool.handle(a));
        assertTrue(response.get("success").asBoolean());
        verify(executeService).executeDefaultTemplate(eq(PID), eq("4callee"), anyList(), eq(2));
    }

    @Test
    @DisplayName("depthLimit=0（不限制）→ 以 0 透传")
    void depthLimitZero() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        when(executeService.executeDefaultTemplate(eq(PID), eq("4callee"), anyList(), eq(0)))
                .thenReturn(runningVO());
        ObjectNode a = baseArgs();
        a.put("depthLimit", 0);
        JsonNode response = readText(executeTool.handle(a));
        assertTrue(response.get("success").asBoolean());
        verify(executeService).executeDefaultTemplate(eq(PID), eq("4callee"), anyList(), eq(0));
    }

    @Test
    @DisplayName("不传 depthLimit → 服务层收到 null（使用模板配置）")
    void depthLimitAbsent() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        when(executeService.executeDefaultTemplate(eq(PID), eq("4callee"), anyList(), isNull()))
                .thenReturn(runningVO());
        JsonNode response = readText(executeTool.handle(baseArgs()));
        assertTrue(response.get("success").asBoolean());
        verify(executeService).executeDefaultTemplate(eq(PID), eq("4callee"), anyList(), isNull());
    }

    @Test
    @DisplayName("find_stack：depthLimit 透传 + 非法值拒绝")
    void findStackDepthLimit() throws Exception {
        when(projectService.projectExists(PID)).thenReturn(true);
        // 非法值
        ObjectNode bad = baseArgs();
        bad.putArray("keywordList").add("kw");
        bad.put("depthLimit", -3);
        JsonNode badResp = readText(findStackTool.handle(bad));
        assertFalse(badResp.get("success").asBoolean());
        verify(executeService, never()).executeDefaultTemplateFindStack(anyString(), anyString(), anyList(), anyList(), any());

        // 合法值透传
        when(executeService.executeDefaultTemplateFindStack(eq(PID), eq("4callee"), anyList(), anyList(), eq(1)))
                .thenReturn(runningVO());
        ObjectNode ok = baseArgs();
        ok.putArray("keywordList").add("kw");
        ok.put("depthLimit", 1);
        JsonNode okResp = readText(findStackTool.handle(ok));
        assertTrue(okResp.get("success").asBoolean());
        verify(executeService).executeDefaultTemplateFindStack(eq(PID), eq("4callee"), anyList(), anyList(), eq(1));
    }
}
