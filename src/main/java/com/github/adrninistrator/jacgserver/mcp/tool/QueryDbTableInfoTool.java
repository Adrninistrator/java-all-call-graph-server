package com.github.adrninistrator.jacgserver.mcp.tool;

import com.adrninistrator.jacg.dto.db.TableColumnInfo;
import com.adrninistrator.jacg.dto.db.TableIndexInfo;
import com.adrninistrator.jacg.dto.db.TableStructureInfo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.constant.Constants;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.service.MetadataService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 获得数据库表信息的 MCP Tool（合并原 query_db_table_names/structure/ddl）
 *
 * 通过 detail 参数控制返回详略，统一身份块 {tableName, keyword, extraDesc, comment}：
 * - catalog（默认，轻量）：每表身份块，不含字段/索引/建表语句
 * - structure：身份块 + 字段 + 索引
 * - ddl：身份块 + 建表语句
 * keyword（逻辑名，如 method_call）让 jacg_<keyword>_<appName> 命名约定数据自解释；
 * extraDesc 说明每张表存什么数据。不指定 tableName 时返回全部表。
 */
@Component
public class QueryDbTableInfoTool implements McpToolHandler {

    @Autowired
    private MetadataService metadataService;

    @Autowired
    private ProjectService projectService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.QUERY_DB_TABLE_INFO,
                "获得指定项目静态分析后的数据库表信息（合并原 query_db_table_names/structure/ddl）。"
                        + "统一身份块 {tableName, keyword, extraDesc, comment}：keyword 为逻辑名（如 method_call），"
                        + "让 jacg_<keyword>_<appName> 命名约定数据自解释；extraDesc 说明每张表存什么。"
                        + "detail=catalog（默认，轻量目录）仅返回身份块；structure 再加 fields[]+indexes[]；ddl 再加 createTableSql。"
                        + "不指定 tableName 时返回全部表。需先完成静态分析。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true)
                .addProperty(McpParamEnum.TABLE_NAME, "string", "表名（不指定时返回全部表）", false)
                .addProperty(McpParamEnum.DETAIL, "string", "返回详略：catalog（默认，轻量目录）/structure（字段+索引）/ddl（建表语句）", false)
                .addProperty(McpParamEnum.METHOD_LEVEL_DB, "boolean",
                        "是否查询方法级主库（可选，默认false查询类级库；true查询兼容性检查方法级主库——"
                                + "仅完整主库模式（compat.nodb.mode=db）存在；默认无主库模式没有方法级库）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        // 2026-10-18：可选查询方法级主库（兼容性检查方法级结果库）
        boolean methodLevelDb = Boolean.TRUE.equals(McpToolHelper.getBooleanArg(arguments, McpParamEnum.METHOD_LEVEL_DB));
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }
        if (!projectService.projectExists(projectId)) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
        }
        String tableName = McpToolHelper.getStringArg(arguments, McpParamEnum.TABLE_NAME);
        String detail = McpToolHelper.getStringArg(arguments, McpParamEnum.DETAIL);
        if (detail == null) {
            detail = Constants.DETAIL_CATALOG;
        }
        if (!Constants.DETAIL_CATALOG.equals(detail) && !Constants.DETAIL_STRUCTURE.equals(detail) && !Constants.DETAIL_DDL.equals(detail)) {
            return McpToolHelper.createOperationFailResult(McpMessages.DETAIL_INVALID);
        }

        try {
            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.DETAIL, detail);

            if (tableName != null && !tableName.trim().isEmpty()) {
                ObjectNode tableNode = buildSingleTableNode(projectId, methodLevelDb, tableName.trim(), detail);
                if (tableNode == null) {
                    return McpToolHelper.createNotFoundResult(McpMessages.TABLE_NOT_FOUND + tableName);
                }
                data.put(McpResultFields.TOTAL_COUNT, 1);
                data.set(McpResultFields.ROWS, objectMapper.createArrayNode().add(tableNode));
            } else {
                ArrayNode rows = buildAllTablesNode(projectId, methodLevelDb, detail);
                data.put(McpResultFields.TOTAL_COUNT, rows.size());
                data.set(McpResultFields.ROWS, rows);
                if (rows.isEmpty()) {
                    data.put(McpResultFields.NOTE, McpMessages.NO_TABLES_NOTE);
                }
            }

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);
            return McpToolHelper.createJsonResult(response);
        } catch (IllegalArgumentException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpMessages.QUERY_TABLE_INFO_FAIL + McpToolHelper.message(e));
        }
    }

    /** 单表：身份块 + 按 detail 补 fields/indexes 或 createTableSql；表不存在返回 null，
     *  detail 子查询失败时返回身份块 + note（不当作"不存在"，与全表模式一致） */
    private ObjectNode buildSingleTableNode(String projectId, boolean methodLevelDb, String tableName, String detail) {
        if (!metadataService.tableExists(projectId, methodLevelDb, tableName)) {
            return null;
        }
        String comment = getComment(projectId, methodLevelDb, tableName);
        return buildDetailNode(tableName, projectId, methodLevelDb, comment, detail);
    }

    /**
     * §1.14：公共方法——建身份块 + 按 detail 取 structure/ddl，失败加 note（不丢表）。
     * 单表路径（tableExists 通过后）与全表路径（nameCommentMap 逐表）共用。
     */
    private ObjectNode buildDetailNode(String tableName, String projectId, boolean methodLevelDb, String comment, String detail) {
        ObjectNode node = buildIdentityNode(tableName, projectId, methodLevelDb, comment != null ? comment : "");
        if (Constants.DETAIL_STRUCTURE.equals(detail)) {
            TableStructureInfo info = metadataService.queryTableStructureInfo(projectId, methodLevelDb, tableName, true, false);
            if (info == null) {
                node.put(McpResultFields.NOTE, McpMessages.TABLE_STRUCTURE_FAIL_NOTE);
                return node;
            }
            node.put(McpResultFields.EXTRA_DESC, info.getExtraDesc() != null ? info.getExtraDesc() : "");
            node.set(McpResultFields.FIELDS, buildFieldsNode(info.getFieldList()));
            node.set(McpResultFields.INDEXES, buildIndexesNode(info.getIndexList()));
        } else if (Constants.DETAIL_DDL.equals(detail)) {
            String createTableSql = metadataService.getCreateTableSql(projectId, methodLevelDb, tableName);
            if (createTableSql == null) {
                node.put(McpResultFields.NOTE, McpMessages.TABLE_DDL_FAIL_NOTE);
                return node;
            }
            node.put(McpResultFields.CREATE_TABLE_SQL, createTableSql);
        }
        return node;
    }

    /** 全部表：遍历 nameCommentMap 逐表调 buildDetailNode（不丢表，§1.14） */
    private ArrayNode buildAllTablesNode(String projectId, boolean methodLevelDb, String detail) {
        Map<String, String> nameCommentMap = metadataService.getTableNameAndCommentMap(projectId, methodLevelDb);
        ArrayNode tables = objectMapper.createArrayNode();
        if (nameCommentMap == null || nameCommentMap.isEmpty()) {
            return tables;
        }
        for (Map.Entry<String, String> entry : nameCommentMap.entrySet()) {
            tables.add(buildDetailNode(entry.getKey(), projectId, methodLevelDb, entry.getValue(), detail));
        }
        return tables;
    }

    /** 取某表的 comment；表不在结果集或无注释时返回 null（存在性已由 tableExists 判定，此处仅取注释值） */
    private String getComment(String projectId, boolean methodLevelDb, String tableName) {
        Map<String, String> map = metadataService.getTableNameAndCommentMap(projectId, methodLevelDb);
        if (map == null || !map.containsKey(tableName)) {
            return null;
        }
        return map.get(tableName);
    }

    /** 身份块 {tableName, keyword, extraDesc, comment}（extraDesc 默认填，structure 模式后续覆盖为 info 值） */
    private ObjectNode buildIdentityNode(String tableName, String projectId, boolean methodLevelDb, String comment) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put(McpResultFields.TABLE_NAME, tableName != null ? tableName : "");
        String keyword = metadataService.getTableKeyword(projectId, methodLevelDb, tableName);
        node.put(McpResultFields.KEYWORD, keyword != null ? keyword : "");
        String extraDesc = metadataService.getTableExtraDesc(projectId, methodLevelDb, tableName);
        node.put(McpResultFields.EXTRA_DESC, extraDesc != null ? extraDesc : "");
        node.put(McpResultFields.COMMENT, comment != null ? comment : "");
        return node;
    }

    private ArrayNode buildFieldsNode(List<TableColumnInfo> fields) {
        ArrayNode arr = objectMapper.createArrayNode();
        if (fields == null) {
            return arr;
        }
        for (TableColumnInfo f : fields) {
            ObjectNode fn = objectMapper.createObjectNode();
            fn.put(McpResultFields.COLUMN_NAME, f.getColumnName() != null ? f.getColumnName() : "");
            fn.put(McpResultFields.COLUMN_TYPE, f.getColumnType() != null ? f.getColumnType() : "");
            fn.put(McpResultFields.COLUMN_COMMENT, f.getColumnComment() != null ? f.getColumnComment() : "");
            fn.put(McpResultFields.PRECISION, f.getPrecision());
            fn.put(McpResultFields.SCALE, f.getScale());
            arr.add(fn);
        }
        return arr;
    }

    private ArrayNode buildIndexesNode(List<TableIndexInfo> indexes) {
        ArrayNode arr = objectMapper.createArrayNode();
        if (indexes == null) {
            return arr;
        }
        for (TableIndexInfo idx : indexes) {
            ObjectNode in = objectMapper.createObjectNode();
            in.put(McpResultFields.INDEX_TYPE, idx.getIndexType() != null ? idx.getIndexType().name() : "");
            in.put(McpResultFields.INDEX_NAME, idx.getIndexName() != null ? idx.getIndexName() : "");
            ArrayNode cols = objectMapper.createArrayNode();
            if (idx.getColumnNames() != null) {
                for (String c : idx.getColumnNames()) {
                    cols.add(c != null ? c : "");
                }
            }
            in.set(McpResultFields.COLUMN_NAMES, cols);
            arr.add(in);
        }
        return arr;
    }
}
