package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpPagedQueryRequest;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.service.CompatService;
import com.github.adrninistrator.jacgserver.service.MetadataService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 执行指定的SQL语句查询数据的 MCP Tool
 *
 * AI 可通过此工具在指定项目的静态分析数据库中执行SQL查询。
 * 仅允许执行SELECT查询语句，禁止INSERT、UPDATE、DELETE、DROP等修改操作。
 * 需要在项目完成静态分析后才能查询到数据。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class QueryDbDataTool implements McpToolHandler {

    @Autowired
    private MetadataService metadataService;

    @Autowired
    private ProjectService projectService;

    @Autowired
    private CompatService compatService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.QUERY_DB_DATA,
                "在项目静态分析后的数据库中执行SQL查询（需先完成静态分析；仅SELECT，Druid校验+参数化防注入，自动LIMIT 1000）。" +
                "调用关系查询优先用 query_4callee/query_4caller（无需手写SQL）；本工具用于自定义复杂查询，" +
                "协同链路（表结构→复用SQL→gen_method_hash→params 绑定）详见 get_usage_guide。" +
                "预置SQL（query_code_graph_query_sql）中的 {appName} 占位会被系统自动替换为项目 appName，可直传，无需手动替换。" +
                "兼容性检查场景：methodLevelDb=false 查询类级库（nodb 模式下 class_* 有数据，method_call 为空，"
                        + "调用关系请用 methodLevelDb=true 的 query_4callee/query_4caller/query_method）；"
                        + "methodLevelDb=true 查询方法级主库（仅完整主库模式 compat.nodb.mode=db 时存在）；"
                        + "表名固定jacg_前缀无项目后缀，{appName}占位替换为空即无后缀语义正确）；"
                        + "compatUnits=true时不执行SQL，结构化返回决策单元（合并2.决策单元_带预取证与4.人工确认清单）；"
                        + "focusedDb=true时按resultDir定位并查询deepDiveUnits生成的focused小库。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true)
                .addProperty(McpParamEnum.SQL, "string", "SQL查询语句，仅允许SELECT语句，参数使用\"?\"指定（compatUnits=true时可省略）", false)
                .addProperty(McpParamEnum.PARAMS, "object", "查询参数，JSON对象格式，key为参数下标（从0开始），value为参数值；例如 {\"0\":\"value1\",\"1\":123}。不指定则无参数（兼容传入JSON字符串形式）", false)
                .addProperty(McpParamEnum.OFFSET, "integer", "起始偏移量（可选，默认0；在自动LIMIT 1000结果内切片，offset超过1000返回空）", false)
                .addProperty(McpParamEnum.LIMIT, "integer", "返回数量上限（可选，默认1000；SQL查询最大1000；compatUnits最大5000）", false)
                .addProperty(McpParamEnum.METHOD_LEVEL_DB, "boolean",
                        "是否查询方法级主库（可选，默认false查询项目配置指向的类级库；true查询兼容性检查方法级主库——"
                                + "仅完整主库模式存在；默认无主库模式请改用 query_4callee/query_4caller/query_method）", false)
                .addProperty(McpParamEnum.FOCUSED_DB, "boolean",
                        "是否查询focused小库（可选，默认false；true时按 resultDir 下的 focused_db_report.md 定位小库，"
                                + "需先传 deepDiveUnits 执行深挖）", false)
                .addProperty(McpParamEnum.RESULT_DIR, "string",
                        "兼容性检查结果目录（时间戳目录名或完整路径；compatUnits/focusedDb 时用于定位，为空取最新结果目录）", false)
                .addProperty(McpParamEnum.COMPAT_UNITS, "boolean",
                        "结构化返回兼容性检查决策单元（可选，默认false；true时不执行SQL，返回 2.决策单元_带预取证 + 4.人工确认清单 合并字段，"
                                + "字段含 单元key/优先级/顶层入口类/入口类归属/组件归属/缺失根包/记录数/声明登记/注解可见性/建议定级(预填)/可达性判定(自动)/疑似噪音类别/涉及jar/样例链）", false)
                .addProperty(McpParamEnum.PRIORITY, "string", "compatUnits 过滤：优先级（P0/P1/P2/P2B/P3，逗号分隔）", false)
                .addProperty(McpParamEnum.ENTRY_CLASS, "string", "compatUnits 过滤：顶层入口类（包含匹配）", false)
                .addProperty(McpParamEnum.MISSING_ROOT, "string", "compatUnits 过滤：缺失根包（前缀/包含匹配）", false)
                .addProperty(McpParamEnum.NOISE_CATEGORY, "string", "compatUnits 过滤：疑似噪音类别（精确匹配；none/无=未命中）", false)
                .addProperty(McpParamEnum.KEYWORD, "string", "compatUnits 过滤：关键字（任一字段包含）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }

        // 检查项目是否存在
        if (!projectService.projectExists(projectId)) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
        }

        String resultDir = McpToolHelper.getStringArg(arguments, McpParamEnum.RESULT_DIR);
        // 2026-10-22 T1：结构化返回兼容性检查决策单元（不执行SQL）
        boolean compatUnits = Boolean.TRUE.equals(McpToolHelper.getBooleanArg(arguments, McpParamEnum.COMPAT_UNITS));
        if (compatUnits) {
            Map<String, String> filters = new HashMap<>();
            putFilterIfNotBlank(filters, "priority", McpParamEnum.PRIORITY, arguments);
            putFilterIfNotBlank(filters, "entryClass", McpParamEnum.ENTRY_CLASS, arguments);
            putFilterIfNotBlank(filters, "missingRoot", McpParamEnum.MISSING_ROOT, arguments);
            putFilterIfNotBlank(filters, "noiseCategory", McpParamEnum.NOISE_CATEGORY, arguments);
            putFilterIfNotBlank(filters, "keyword", McpParamEnum.KEYWORD, arguments);
            Long limit = McpToolHelper.getLongArg(arguments, McpParamEnum.LIMIT);
            if (limit != null) {
                filters.put("limit", String.valueOf(limit));
            }
            try {
                List<Map<String, Object>> unitList = compatService.queryCompatUnits(projectId, resultDir, filters);
                ObjectNode data = objectMapper.createObjectNode();
                data.put("count", unitList.size());
                data.put("resultDir", resultDir == null ? "" : resultDir);
                data.set("units", objectMapper.valueToTree(unitList));
                return McpToolHelper.createDataJsonResult(data);
            } catch (Exception e) {
                return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
            }
        }

        String sql = McpToolHelper.getStringArg(arguments, McpParamEnum.SQL);
        if (sql == null || sql.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.SQL_EMPTY);
        }

        // SQL安全检查由底层库 DbOperWrapper 完成，此处无需重复检查：
        // 1. DbOperWrapper.validateSelectSql 使用 Druid SQL 解析器校验仅允许 SELECT 语句（防止 INSERT/UPDATE/DELETE/DROP 等修改操作）
        // 2. 参数通过 PreparedStatement.setObject() 参数化绑定（防止 SQL 注入）

        // 解析查询参数（对象参数统一用 helper 取原始节点，缺失/null 时跳过）
        Map<Integer, Object> paramMap = null;
        JsonNode paramsNode = McpToolHelper.getRawNode(arguments, McpParamEnum.PARAMS);
        if (paramsNode != null) {
            try {
                // 如果params是字符串，先解析为JSON
                if (paramsNode.isTextual()) {
                    paramsNode = objectMapper.readTree(paramsNode.asText());
                }
                if (paramsNode.isObject()) {
                    paramMap = new HashMap<>();
                    java.util.Iterator<Map.Entry<String, JsonNode>> fields = paramsNode.fields();
                    while (fields.hasNext()) {
                        Map.Entry<String, JsonNode> entry = fields.next();
                        try {
                            int index = Integer.parseInt(entry.getKey());
                            JsonNode valueNode = entry.getValue();
                            Object value;
                            if (valueNode.isInt()) {
                                value = valueNode.asInt();
                            } else if (valueNode.isLong()) {
                                value = valueNode.asLong();
                            } else if (valueNode.isDouble()) {
                                value = valueNode.asDouble();
                            } else if (valueNode.isBoolean()) {
                                value = valueNode.asBoolean();
                            } else {
                                value = valueNode.asText();
                            }
                            paramMap.put(index, value);
                        } catch (NumberFormatException e) {
                            return McpToolHelper.createOperationFailResult(McpMessages.PARAMS_KEY_NOT_NUMBER + entry.getKey());
                        }
                    }
                } else {
                    // params 非对象格式（如数组、标量），明确报错而非静默忽略，避免AI误以为参数已生效而得到错误结果
                    return McpToolHelper.createOperationFailResult(McpMessages.PARAMS_MUST_BE_OBJECT);
                }
            } catch (Exception e) {
                return McpToolHelper.createOperationFailResult(McpMessages.PARAMS_FORMAT_ERROR + McpToolHelper.message(e));
            }
        }

        try {
            // 2026-10-18：可选查询方法级主库（兼容性检查方法级结果库）
            boolean methodLevelDb = Boolean.TRUE.equals(McpToolHelper.getBooleanArg(arguments, McpParamEnum.METHOD_LEVEL_DB));
            // 2026-10-22 T2：可选查询 focused 小库（deepDiveUnits 生成；优先于 methodLevelDb）
            boolean focusedDb = Boolean.TRUE.equals(McpToolHelper.getBooleanArg(arguments, McpParamEnum.FOCUSED_DB));
            List<Map<String, Object>> resultList;
            if (focusedDb) {
                String focusedDbPath = compatService.resolveFocusedDbPath(projectId, resultDir);
                resultList = metadataService.queryDataInDb(projectId, focusedDbPath, sql, paramMap);
            } else {
                resultList = metadataService.queryData(projectId, methodLevelDb, sql, paramMap);
            }
            if (resultList == null) {
                return McpToolHelper.createQueryFailResult(McpMessages.QUERY_DATA_FAIL_CHECK);
            }

            // R2：autoAppendLimit 追加 LIMIT (N+1)=1001；超过 QUERY_MAX_ROWS(1000) 则精确 truncated 并 trim 到 1000
            final int MAX_ROWS = 1000; // §1.11: 与 MetadataServiceImpl.QUERY_MAX_ROWS 同值
            int total = resultList.size();
            boolean truncated = total > MAX_ROWS;
            List<Map<String, Object>> capped = truncated ? resultList.subList(0, MAX_ROWS) : resultList;

            // §1.11: offset/limit 分页（在已封顶的 1000 行内切片）
            McpPagedQueryRequest paging = McpPagedQueryRequest.parse(arguments, MAX_ROWS, MAX_ROWS);
            int offset = paging.getOffset();
            int limit = paging.getLimit();
            int from = Math.min(offset, capped.size());
            int to = Math.min(offset + limit, capped.size());
            List<Map<String, Object>> display = capped.subList(from, to);

            ArrayNode rows = objectMapper.createArrayNode();
            for (Map<String, Object> row : display) {
                ObjectNode rowNode = objectMapper.createObjectNode();
                for (Map.Entry<String, Object> entry : row.entrySet()) {
                    Object value = entry.getValue();
                    if (value == null) {
                        rowNode.putNull(entry.getKey());
                    } else if (value instanceof Integer) {
                        rowNode.put(entry.getKey(), (Integer) value);
                    } else if (value instanceof Long) {
                        rowNode.put(entry.getKey(), (Long) value);
                    } else if (value instanceof java.math.BigDecimal) {
                        rowNode.put(entry.getKey(), (java.math.BigDecimal) value);
                    } else if (value instanceof java.math.BigInteger) {
                        rowNode.put(entry.getKey(), (java.math.BigInteger) value);
                    } else if (value instanceof Float) {
                        rowNode.put(entry.getKey(), (Float) value);
                    } else if (value instanceof Double) {
                        rowNode.put(entry.getKey(), (Double) value);
                    } else if (value instanceof Short) {
                        rowNode.put(entry.getKey(), ((Short) value).intValue());
                    } else if (value instanceof Byte) {
                        rowNode.put(entry.getKey(), ((Byte) value).intValue());
                    } else if (value instanceof Boolean) {
                        rowNode.put(entry.getKey(), (Boolean) value);
                    } else {
                        rowNode.put(entry.getKey(), value.toString());
                    }
                }
                rows.add(rowNode);
            }

            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.PAGE_COUNT, display.size());
            data.put(McpResultFields.FOUND, !display.isEmpty());
            data.put(McpResultFields.TRUNCATED, truncated);
            data.set(McpResultFields.ROWS, rows);

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        } catch (IllegalArgumentException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpMessages.QUERY_DATA_FAIL + McpToolHelper.message(e));
        }
    }

    // compatUnits 过滤参数：仅收录非空值
    private void putFilterIfNotBlank(Map<String, String> filters, String key, McpParamEnum param, JsonNode arguments) {
        String value = McpToolHelper.getStringArg(arguments, param);
        if (value != null && !value.trim().isEmpty()) {
            filters.put(key, value.trim());
        }
    }
}
