package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.model.entity.CodeGraphQuerySql;
import com.github.adrninistrator.jacgserver.service.CodeGraphQuerySqlService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

/**
 * query_code_graph_query_sql fetch 模式（按 ids）信封字段单元测试：
 * 应与 browse 对齐包含 found/totalCount/truncated。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("query_code_graph_query_sql fetch 信封对齐")
public class CodeGraphQuerySqlFetchEnvelopeTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Mock
    private CodeGraphQuerySqlService codeGraphQuerySqlService;

    @InjectMocks
    private QueryCodeGraphQuerySqlTool tool;

    @Test
    @DisplayName("fetch 返回 found/totalCount/truncated（有记录时 found=true）")
    void fetchEnvelopeAligned() throws Exception {
        CodeGraphQuerySql rec = new CodeGraphQuerySql();
        rec.setId(1L);
        rec.setScenario("s");
        rec.setSqlStatement("SELECT 1");
        when(codeGraphQuerySqlService.selectByIds(anyList())).thenReturn(Collections.singletonList(rec));

        ObjectNode a = MAPPER.createObjectNode();
        a.putArray("ids").add(1L);
        JsonNode result = tool.handle(a);
        JsonNode response = MAPPER.readTree(result.get("content").get(0).get("text").asText());
        JsonNode data = response.get("data");
        assertTrue(response.get("success").asBoolean());
        assertTrue(data.has("found") && data.get("found").asBoolean(), "fetch 应含 found=true");
        assertTrue(data.has("totalCount") && data.get("totalCount").asInt() == 1, "fetch 应含 totalCount");
        assertTrue(data.has("truncated") && !data.get("truncated").asBoolean(), "fetch 应含 truncated=false");
    }

    @Test
    @DisplayName("fetch 无记录时 found=false")
    void fetchEmptyFoundFalse() throws Exception {
        when(codeGraphQuerySqlService.selectByIds(anyList())).thenReturn(Collections.emptyList());
        ObjectNode a = MAPPER.createObjectNode();
        a.putArray("ids").add(999L);
        JsonNode result = tool.handle(a);
        JsonNode response = MAPPER.readTree(result.get("content").get(0).get("text").asText());
        JsonNode data = response.get("data");
        assertTrue(data.has("found") && !data.get("found").asBoolean(), "无记录应 found=false");
        assertFalse(data.get("truncated").asBoolean());
    }
}
