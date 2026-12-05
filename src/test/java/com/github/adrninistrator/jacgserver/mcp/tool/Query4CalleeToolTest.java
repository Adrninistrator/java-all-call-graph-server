package com.github.adrninistrator.jacgserver.mcp.tool;

import com.adrninistrator.javacg2.exceptions.JavaCG2RuntimeException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.model.dto.CallerRow;
import com.github.adrninistrator.jacgserver.service.CompatNoDbQueryService;
import com.github.adrninistrator.jacgserver.service.MetadataService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Query4CalleeTool 单元测试
 * <p>
 * 验证工具层逻辑（不启动 Spring 上下文、不访问数据库）：
 * - offset/limit 默认值与透传（经 McpPagedQueryRequest.parse）
 * - F3 空结果诊断 note（类未参与分析 vs 类存在但无调用方）
 * - 正常非空结果不含 note（found=true）
 * - 服务层抛异常时返回错误结果
 * <p>
 * 响应形状（§十 结论二/四）：{found,pageCount,totalCount,truncated,[note],rows:[CallerRow...],className,methodName}
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Query4CalleeTool - offset/limit 透传与空结果诊断")
public class Query4CalleeToolTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Mock
    private MetadataService metadataService;

    @Mock
    private ProjectService projectService;

    @Mock
    private CompatNoDbQueryService compatNoDbQueryService;

    @InjectMocks
    private Query4CalleeTool tool;

    private ObjectNode args(String projectId, String className, String methodName) {
        ObjectNode a = MAPPER.createObjectNode();
        a.put("projectId", projectId);
        a.put("className", className);
        a.put("methodName", methodName);
        return a;
    }

    private CallerRow callerRow() {
        CallerRow r = new CallerRow();
        r.setCallerFullMethod("com.example.Foo:bar()");
        r.setCalleeFullMethod("com.example.Bar:baz()");
        r.setCallerMethodHash("ch");
        r.setCalleeMethodHash("eh");
        r.setCallerLineNumber(10);
        r.setCallType("INT");
        return r;
    }

    /**
     * 解析工具返回的 MCP 结果，取出 content[0].text 并解析为 JSON
     */
    private JsonNode parseData(JsonNode mcpResult) throws Exception {
        String innerJson = mcpResult.get("content").get(0).get("text").asText();
        return MAPPER.readTree(innerJson).get("data");
    }

    private boolean isError(JsonNode mcpResult) {
        return mcpResult.has("isError") && mcpResult.get("isError").asBoolean();
    }

    @BeforeEach
    void setUp() {
        when(projectService.projectExists("p1")).thenReturn(true);
    }

    @Test
    @DisplayName("未传 offset/limit 时使用默认 0/1000 并透传给服务层")
    void defaultOffsetLimit() throws Exception {
        List<CallerRow> rows = Collections.singletonList(callerRow());
        when(metadataService.query4Callee(eq("p1"), eq(false), eq("Foo"), eq("bar"), eq(0), eq(1000))).thenReturn(rows);
        when(metadataService.count4Callee(eq("p1"), eq(false), eq("Foo"), eq("bar"))).thenReturn(1L);

        JsonNode result = tool.handle(args("p1", "Foo", "bar"));

        assertFalse(isError(result));
        JsonNode data = parseData(result);
        assertEquals(1, data.get("pageCount").asInt());
        assertEquals(1L, data.get("totalCount").asLong());
        assertTrue(data.get("found").asBoolean(), "非空应 found=true");
        assertFalse(data.get("truncated").asBoolean(), "总数 1 == 0+1，不应截断");
        assertEquals(1, data.get("rows").size(), "行列表应为 rows 字段");
        // 确认默认值透传
        verify(metadataService).query4Callee("p1", false, "Foo", "bar", 0, 1000);
    }

    @Test
    @DisplayName("F4：返回 totalCount 与 truncated，总数大于本页行数时 truncated=true")
    void totalCount_truncated() throws Exception {
        List<CallerRow> rows = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            rows.add(callerRow());
        }
        when(metadataService.query4Callee(eq("p1"), eq(false), eq("Foo"), eq("bar"), eq(0), eq(5))).thenReturn(rows);
        when(metadataService.count4Callee(eq("p1"), eq(false), eq("Foo"), eq("bar"))).thenReturn(316L);

        ObjectNode a = args("p1", "Foo", "bar");
        a.put("offset", 0);
        a.put("limit", 5);
        JsonNode data = parseData(tool.handle(a));

        assertEquals(5, data.get("pageCount").asInt());
        assertEquals(316L, data.get("totalCount").asLong());
        assertTrue(data.get("truncated").asBoolean(), "总数 316 > 0+5，应标记截断");
    }

    @Test
    @DisplayName("F4：总数恰好等于 offset+本页行数时 truncated=false（不误报截断）")
    void totalCount_exactFit_notTruncated() throws Exception {
        List<CallerRow> rows = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            rows.add(callerRow());
        }
        when(metadataService.query4Callee(eq("p1"), eq(false), eq("Foo"), eq("bar"), eq(0), eq(5))).thenReturn(rows);
        when(metadataService.count4Callee(eq("p1"), eq(false), eq("Foo"), eq("bar"))).thenReturn(5L);

        ObjectNode a = args("p1", "Foo", "bar");
        a.put("offset", 0);
        a.put("limit", 5);
        JsonNode data = parseData(tool.handle(a));

        assertEquals(5L, data.get("totalCount").asLong());
        assertFalse(data.get("truncated").asBoolean(), "总数 5 == 0+5，不应截断");
    }

    @Test
    @DisplayName("传入 offset/limit 时透传实际值")
    void customOffsetLimit() throws Exception {
        when(metadataService.query4Callee(eq("p1"), eq(false), eq("Foo"), eq("bar"), eq(10), eq(5)))
                .thenReturn(Collections.emptyList());
        when(metadataService.queryUniqueClassName("p1", false, "Foo")).thenReturn("Foo");

        ObjectNode a = args("p1", "Foo", "bar");
        a.put("offset", 10);
        a.put("limit", 5);
        tool.handle(a);

        verify(metadataService).query4Callee("p1", false, "Foo", "bar", 10, 5);
    }

    @Test
    @DisplayName("非法 offset/limit（负数/0）回退默认值")
    void invalidOffsetLimit_fallsBack() throws Exception {
        when(metadataService.query4Callee(eq("p1"), eq(false), eq("Foo"), eq("bar"), eq(0), eq(1000)))
                .thenReturn(Collections.emptyList());
        when(metadataService.queryUniqueClassName("p1", false, "Foo")).thenReturn(null);

        ObjectNode a = args("p1", "Foo", "bar");
        a.put("offset", -5);
        a.put("limit", 0);
        tool.handle(a);

        verify(metadataService).query4Callee("p1", false, "Foo", "bar", 0, 1000);
    }

    @Test
    @DisplayName("空结果 + 类未参与分析 → note 提示类未参与分析")
    void emptyResult_classNotFound() throws Exception {
        when(metadataService.query4Callee(anyString(), eq(false), anyString(), anyString(), anyInt(), anyInt()))
                .thenReturn(Collections.emptyList());
        when(metadataService.queryUniqueClassName("p1", false, "NonExist")).thenReturn(null);

        JsonNode result = tool.handle(args("p1", "NonExist", "foo"));
        JsonNode data = parseData(result);

        assertEquals(0, data.get("pageCount").asInt());
        assertFalse(data.get("found").asBoolean(), "空结果应 found=false");
        assertTrue(data.get("note").asText().contains("类未参与静态分析"),
                () -> "note 应提示类未参与分析，实际: " + data.get("note").asText());
    }

    @Test
    @DisplayName("空结果 + 类存在 → note 提示方法无调用方")
    void emptyResult_classExistsNoCaller() throws Exception {
        when(metadataService.query4Callee(anyString(), eq(false), anyString(), anyString(), anyInt(), anyInt()))
                .thenReturn(Collections.emptyList());
        when(metadataService.queryUniqueClassName("p1", false, "Foo")).thenReturn("Foo");
        when(metadataService.isClassDefined("p1", false, "Foo")).thenReturn(true);
        when(compatNoDbQueryService.isAvailable("p1")).thenReturn(false);
        // D9：类已定义且方法存在时，才判定为“方法存在但无调用方”
        when(metadataService.queryMethod("p1", false, "Foo", "bar", false))
                .thenReturn(Collections.singletonList(new HashMap<>()));

        JsonNode result = tool.handle(args("p1", "Foo", "bar"));
        JsonNode data = parseData(result);

        assertFalse(data.get("found").asBoolean());
        assertEquals("noCallEdge", data.get("reason").asText());
        assertTrue(data.get("note").asText().contains("无调用方"),
                () -> "note 应提示无调用方，实际: " + data.get("note").asText());
    }

    @Test
    @DisplayName("非空结果 found=true 且不输出 note")
    void nonEmptyResult_noNote() throws Exception {
        List<CallerRow> rows = Collections.singletonList(callerRow());
        when(metadataService.query4Callee(eq("p1"), eq(false), eq("Foo"), eq("bar"), eq(0), eq(1000))).thenReturn(rows);

        JsonNode data = parseData(tool.handle(args("p1", "Foo", "bar")));

        assertTrue(data.get("found").asBoolean(), "非空结果应 found=true");
        assertFalse(data.has("note"), "非空结果不应有 note 字段");
        verify(metadataService, never()).queryUniqueClassName(anyString(), eq(false), anyString());
    }

    @Test
    @DisplayName("N4：服务层抛 JavaCG2RuntimeException（同名类）→ 业务失败（isError=false）")
    void serviceThrows_businessFailResult() throws Exception {
        when(metadataService.query4Callee(anyString(), eq(false), anyString(), anyString(), anyInt(), anyInt()))
                .thenThrow(new JavaCG2RuntimeException("类名 SameNameClass1 存在同名类，请使用完整类名形式"));

        JsonNode result = tool.handle(args("p1", "SameNameClass1", "test1"));

        assertFalse(isError(result), "同名类应为业务失败（operationFail），非 isError");
        String innerJson = result.get("content").get(0).get("text").asText();
        JsonNode inner = MAPPER.readTree(innerJson);
        assertFalse(inner.get("success").asBoolean());
        assertTrue(inner.get("error").asText().contains("同名类"),
                () -> "error 应包含同名类提示，实际: " + inner.get("error").asText());
    }

    @Test
    @DisplayName("NPE 等未知异常 → isError=true（message(e) 兜底类名）")
    void serviceThrows_nullPointer_errorResult() throws Exception {
        when(metadataService.query4Callee(anyString(), eq(false), anyString(), anyString(), anyInt(), anyInt()))
                .thenThrow(new NullPointerException());

        JsonNode result = tool.handle(args("p1", "Foo", "bar"));

        assertTrue(isError(result), "未知异常应返回错误结果");
        String innerJson = result.get("content").get(0).get("text").asText();
        JsonNode inner = MAPPER.readTree(innerJson);
        // e.getMessage() 为 null 时 message(e) 兜底为类简单名，不返回字面 "null"
        assertTrue(inner.get("error").asText().contains("NullPointerException"),
                () -> "error 应兜底为异常类名，实际: " + inner.get("error").asText());
    }
}
