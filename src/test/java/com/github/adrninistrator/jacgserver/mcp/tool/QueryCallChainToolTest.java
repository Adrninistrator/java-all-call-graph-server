package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.adrninistrator.jacgserver.model.dto.CallerRow;
import com.github.adrninistrator.jacgserver.service.CompatNoDbQueryService;
import com.github.adrninistrator.jacgserver.service.MetadataService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class QueryCallChainToolTest {

    @Mock
    private MetadataService metadataService;

    @Mock
    private ProjectService projectService;

    @Mock
    private CompatNoDbQueryService compatNoDbQueryService;

    @InjectMocks
    private QueryCallChainTool tool;

    @Test
    void testUpChain() throws Exception {
        when(projectService.projectExists("p")).thenReturn(true);
        when(metadataService.queryUniqueClassName("p", true, "A")).thenReturn("A");
        when(metadataService.isClassDefined("p", true, "A")).thenReturn(true);
        CallerRow row = new CallerRow();
        row.setCallerFullMethod("B:b()");
        when(metadataService.query4Callee(eq("p"), eq(true), eq("A"), eq("a"), anyInt(), anyInt()))
                .thenReturn(Collections.singletonList(row));
        when(metadataService.query4Callee(eq("p"), eq(true), eq("B"), eq("b"), anyInt(), anyInt()))
                .thenReturn(Collections.emptyList());

        JsonNode args = new ObjectMapper().readTree("{\"projectId\":\"p\",\"className\":\"A\",\"methodName\":\"a\"}");
        JsonNode result = unwrap(tool.handle(args));
        assertTrue(result.path("success").asBoolean(), result.toString());
        assertEquals("REACHABLE_APP", result.path("data").path("reachability").asText());
        assertEquals(1, result.path("data").path("pathCount").asInt());
        assertEquals("B:b()", result.path("data").path("paths").get(0).get(1).asText());
    }

    /**
     * 无主库 up 方向分支需与普通 BFS 分支返回一致的结构（paths/pathCount/truncated/direction）（D10）
     */
    @Test
    void testNoDbUpResultStructure() throws Exception {
        when(projectService.projectExists("p")).thenReturn(true);
        when(compatNoDbQueryService.isAvailable("p")).thenReturn(true);
        Map<String, Object> noDbResult = new LinkedHashMap<>();
        noDbResult.put("rootMethod", "A:a");
        noDbResult.put("reachability", "REACHABLE_APP");
        noDbResult.put("stopReason", "app-entry");
        noDbResult.put("path", new ArrayList<>(Collections.singletonList("B:b()")));
        when(compatNoDbQueryService.analyzeMethodReachability("p", "A", "a", 20)).thenReturn(noDbResult);

        JsonNode args = new ObjectMapper().readTree("{\"projectId\":\"p\",\"className\":\"A\",\"methodName\":\"a\"}");
        JsonNode result = unwrap(tool.handle(args));
        JsonNode data = result.path("data");
        assertTrue(result.path("success").asBoolean(), result.toString());
        assertEquals("up", data.path("direction").asText());
        assertEquals(1, data.path("pathCount").asInt());
        assertEquals(1, data.path("paths").size());
        assertEquals("B:b()", data.path("paths").get(0).get(0).asText());
        assertEquals(false, data.path("truncated").asBoolean());
        assertTrue(data.path("path").isArray(), "保留原有 path 字段以兼容旧调用方");
    }

    /**
     * 命中路径但被 limit 截断时，stopReason 仍应是 paths-found，而不是 no-path
     */
    @Test
    void testTruncatedPathsStopReason() throws Exception {
        when(projectService.projectExists("p")).thenReturn(true);
        when(metadataService.queryUniqueClassName("p", true, "A")).thenReturn("A");
        when(metadataService.isClassDefined("p", true, "A")).thenReturn(true);
        CallerRow row1 = new CallerRow();
        row1.setCallerFullMethod("B:b()");
        CallerRow row2 = new CallerRow();
        row2.setCallerFullMethod("C:c()");
        when(metadataService.query4Callee(eq("p"), eq(true), eq("A"), eq("a"), anyInt(), anyInt()))
                .thenReturn(java.util.Arrays.asList(row1, row2));

        JsonNode args = new ObjectMapper().readTree("{\"projectId\":\"p\",\"className\":\"A\",\"methodName\":\"a\",\"limit\":1}");
        JsonNode data = unwrap(tool.handle(args)).path("data");
        assertEquals("paths-found", data.path("stopReason").asText());
        assertEquals(1, data.path("pathCount").asInt());
        assertTrue(data.path("truncated").asBoolean());
    }

    /**
     * 重载方法不能被合并：B:b(int) 只能沿 calleeFullMethod 匹配的边继续，不能吃到 B:b(String) 的调用方
     */
    @Test
    void testOverloadNotMerged() throws Exception {
        when(projectService.projectExists("p")).thenReturn(true);
        when(metadataService.queryUniqueClassName("p", true, "A")).thenReturn("A");
        when(metadataService.isClassDefined("p", true, "A")).thenReturn(true);

        CallerRow intCaller = new CallerRow();
        intCaller.setCallerFullMethod("B:b(int)");
        intCaller.setCalleeFullMethod("A:a()");
        CallerRow stringCaller = new CallerRow();
        stringCaller.setCallerFullMethod("B:b(java.lang.String)");
        stringCaller.setCalleeFullMethod("A:a()");
        when(metadataService.query4Callee(eq("p"), eq(true), eq("A"), eq("a"), anyInt(), anyInt()))
                .thenReturn(java.util.Arrays.asList(intCaller, stringCaller));

        CallerRow intUpstream = new CallerRow();
        intUpstream.setCallerFullMethod("C:c(int)");
        intUpstream.setCalleeFullMethod("B:b(int)");
        CallerRow stringUpstream = new CallerRow();
        stringUpstream.setCallerFullMethod("D:d(java.lang.String)");
        stringUpstream.setCalleeFullMethod("B:b(java.lang.String)");
        when(metadataService.query4Callee(eq("p"), eq(true), eq("B"), eq("b"), anyInt(), anyInt()))
                .thenReturn(java.util.Arrays.asList(intUpstream, stringUpstream));

        JsonNode args = new ObjectMapper().readTree("{\"projectId\":\"p\",\"className\":\"A\",\"methodName\":\"a\"}");
        JsonNode data = unwrap(tool.handle(args)).path("data");
        String paths = data.path("paths").toString();
        assertTrue(paths.contains("B:b(int)") && paths.contains("C:c(int)"), paths);
        assertTrue(paths.contains("B:b(java.lang.String)") && paths.contains("D:d(java.lang.String)"), paths);
        assertFalse(paths.contains("B:b(int)\",\"D:d(java.lang.String)")
                        || paths.contains("B:b(java.lang.String)\",\"C:c(int)"),
                "重载边不应交叉: " + paths);
    }

    /**
     * down 方向没有后继方法只说明当前是叶子方法，不能返回 STATIC_UNREACHABLE
     */
    @Test
    void testDownLeafInconclusive() throws Exception {
        when(projectService.projectExists("p")).thenReturn(true);
        when(metadataService.queryUniqueClassName("p", true, "A")).thenReturn("A");
        when(metadataService.isClassDefined("p", true, "A")).thenReturn(true);
        when(metadataService.query4Caller(eq("p"), eq(true), eq("A"), eq("a"), anyInt(), anyInt()))
                .thenReturn(Collections.emptyList());
        when(metadataService.queryMethod(eq("p"), eq(true), eq("A"), eq("a"), eq(false)))
                .thenReturn(Collections.singletonList(new HashMap<>()));

        JsonNode args = new ObjectMapper().readTree("{\"projectId\":\"p\",\"className\":\"A\",\"methodName\":\"a\",\"direction\":\"down\"}");
        JsonNode data = unwrap(tool.handle(args)).path("data");
        assertEquals("INCONCLUSIVE", data.path("reachability").asText());
        assertEquals("zero-callers", data.path("stopReason").asText());
    }

    private JsonNode unwrap(JsonNode result) throws Exception {
        String text = result.path("content").get(0).path("text").asText();
        return new ObjectMapper().readTree(text);
    }
}