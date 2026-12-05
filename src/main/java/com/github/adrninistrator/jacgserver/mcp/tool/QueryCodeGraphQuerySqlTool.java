package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.constant.Constants;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpPagedQueryRequest;
import com.github.adrninistrator.jacgserver.mcp.McpPagedQueryResult;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.model.entity.CodeGraphQuerySql;
import com.github.adrninistrator.jacgserver.service.CodeGraphQuerySqlService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;

/**
 * 查询预置代码图谱查询SQL模板的 MCP Tool（两步法：浏览→取用）
 *
 * AI 可先浏览预置场景（{id,scenario,remark}），再按 id 取完整 SQL 复用，避免重复造 SQL。
 * 无需指定 projectId，不依赖项目静态分析。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class QueryCodeGraphQuerySqlTool implements McpToolHandler {

    @Autowired
    private CodeGraphQuerySqlService codeGraphQuerySqlService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.QUERY_CODE_GRAPH_QUERY_SQL,
                "查询预置代码图谱查询SQL模板（两步法）。无需指定 projectId，不依赖项目静态分析。" +
                "第一步（浏览）：不传 ids，按 scenarioKeyword 模糊匹配返回 {id, scenario, remark}（不含 SQL 正文，省 token）；scenarioKeyword 可省略以列全部。" +
                "第二步（取用）：传 ids（数组）返回这些记录的完整 SQL 正文（sqlStatement 用 ? 参数化、{appName} 占位由系统自动替换为项目表名后缀，可直接用于 query_db_data，无需手动替换）。" +
                "AI 先浏览选场景，再按 id 取 SQL 复用，避免重复生成。使用 LIKE '%关键字%' 模糊匹配场景描述，H2 默认大小写敏感。")
                .addProperty(McpParamEnum.SCENARIO_KEYWORD, "string", "场景关键字（可选），第一步浏览时模糊匹配场景描述；传 ids 时忽略", false)
                .addArrayProperty(McpParamEnum.IDS, "integer", "记录ID列表（可选），第二步按ID取完整SQL正文；不传则走第一步浏览", false)
                .addProperty(McpParamEnum.OFFSET, "integer", "起始偏移量（可选，默认0，仅浏览模式生效）", false)
                .addProperty(McpParamEnum.LIMIT, "integer", "返回数量上限（可选，默认1000，仅浏览模式生效）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        // 第二步：解析 ids（按ID取完整SQL正文；数组参数统一用 helper 取值，缺失/null/非数组视为未提供 → 空列表）
        List<Long> ids = McpToolHelper.getLongArrayArg(arguments, McpParamEnum.IDS);
        if (ids == null) {
            ids = new ArrayList<>();
        }

        SimpleDateFormat sdf = new SimpleDateFormat(Constants.TIME_FORMAT);

        try {
            // 第二步：按 ids 返回完整记录（含 sqlStatement）
            if (!ids.isEmpty()) {
                List<CodeGraphQuerySql> records = codeGraphQuerySqlService.selectByIds(ids);
                ArrayNode rows = objectMapper.createArrayNode();
                for (CodeGraphQuerySql record : records) {
                    ObjectNode row = objectMapper.createObjectNode();
                    row.put(McpResultFields.ID, record.getId());
                    row.put(McpResultFields.SCENARIO, record.getScenario());
                    row.put(McpResultFields.SQL_STATEMENT, record.getSqlStatement());
                    row.put(McpResultFields.REMARK, record.getRemark() != null ? record.getRemark() : "");
                    row.put(McpResultFields.CREATE_TIME, record.getCreateTime() != null ? sdf.format(record.getCreateTime()) : "");
                    row.put(McpResultFields.UPDATE_TIME, record.getUpdateTime() != null ? sdf.format(record.getUpdateTime()) : "");
                    rows.add(row);
                }
                ObjectNode data = objectMapper.createObjectNode();
                data.put(McpResultFields.MODE, Constants.MODE_FETCH);
                data.put(McpResultFields.PAGE_COUNT, records.size());
                // 与 browse 模式信封对齐：found/totalCount/truncated（fetch 按 ids 精确取，totalCount=pageCount，无截断）
                data.put(McpResultFields.TOTAL_COUNT, records.size());
                data.put(McpResultFields.TRUNCATED, false);
                data.put(McpResultFields.FOUND, !records.isEmpty());
                data.set(McpResultFields.ROWS, rows);
                ObjectNode response = objectMapper.createObjectNode();
                response.put(McpResultFields.SUCCESS, true);
                response.set(McpResultFields.DATA, data);
                return McpToolHelper.createJsonResult(response);
            }

            // 第一步：浏览（不返回 sqlStatement，省 token）
            String scenarioKeyword = McpToolHelper.getStringArg(arguments, McpParamEnum.SCENARIO_KEYWORD);
            List<CodeGraphQuerySql> records = (scenarioKeyword != null && !scenarioKeyword.trim().isEmpty())
                    ? codeGraphQuerySqlService.selectByScenarioKeyword(scenarioKeyword.trim())
                    : codeGraphQuerySqlService.selectAll();

            McpPagedQueryRequest paging = McpPagedQueryRequest.parse(arguments, 1000, 0);
            int offset = paging.getOffset();
            int limit = paging.getLimit();
            int total = records == null ? 0 : records.size();
            int from = Math.min(offset, total);
            int to = Math.min(offset + limit, total);
            List<CodeGraphQuerySql> page = (records == null) ? new ArrayList<>() : records.subList(from, to);

            List<ObjectNode> rowList = new ArrayList<>();
            for (CodeGraphQuerySql record : page) {
                ObjectNode row = objectMapper.createObjectNode();
                row.put(McpResultFields.ID, record.getId());
                row.put(McpResultFields.SCENARIO, record.getScenario());
                row.put(McpResultFields.REMARK, record.getRemark() != null ? record.getRemark() : "");
                // 浏览模式不返回 sqlStatement，省 token
                rowList.add(row);
            }

            McpPagedQueryResult<ObjectNode> result = new McpPagedQueryResult<>();
            result.setMode(Constants.MODE_BROWSE);
            result.setTotalCount(total);
            result.setPageCount(page.size());
            result.setTruncated(total > to);
            result.setFound(!page.isEmpty());
            result.setRows(rowList);
            return McpToolHelper.createDataJsonResult(result);
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpMessages.QUERY_CODE_GRAPH_SQL_FAIL + McpToolHelper.message(e));
        }
    }
}
