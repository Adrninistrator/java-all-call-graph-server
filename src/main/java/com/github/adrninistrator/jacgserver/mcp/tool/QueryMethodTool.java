package com.github.adrninistrator.jacgserver.mcp.tool;

import com.adrninistrator.javacg2.exceptions.JavaCG2RuntimeException;
import com.fasterxml.jackson.databind.JsonNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpPagedQueryRequest;
import com.github.adrninistrator.jacgserver.mcp.McpPagedQueryResult;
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
 * 根据类名与方法名查询方法信息的 MCP Tool
 *
 * 属于代码图谱查询的具体场景工具。支持简单类名或完整类名；
 * 可选择是否同时查找不在被解析的 jar 中的方法（从 method_call 表）。
 * 需要在项目完成静态分析后才能查询到数据。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class QueryMethodTool implements McpToolHandler {

    @Autowired
    private MetadataService metadataService;

    @Autowired
    private ProjectService projectService;

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.QUERY_METHOD,
                "根据类名与方法名查询方法信息（属于代码图谱查询）。支持简单类名或完整类名，同名类须用完整类名（简单名会返回错误，可用 query_unique_class_name 消歧）；"
                        + "默认不含外部库方法（includeNotInJar=false）；查外部库（如 Jackson/Spring）方法传 includeNotInJar=true（从 method_call 表查）。"
                        + "返回字段：uniqueClassName（唯一类名）、fullClassName（完整类名）、methodName（方法名）、methodArgs（方法参数 List<String>）、fullMethod（完整方法）、returnType（返回类型）、methodHash（方法HASH）、inParsedJar（是否在被解析jar中）。"
                        + "需要在项目完成静态分析后才能查询到数据。"
                        + "配合 query_4callee/query_4caller 可进一步查询调用方/被调用方；同名类先用 query_unique_class_name 消歧取完整类名。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true)
                .addProperty(McpParamEnum.CLASS_NAME, "string", "类名（支持简单类名或完整类名）", true)
                .addProperty(McpParamEnum.METHOD_NAME, "string", "方法名", true)
                .addProperty(McpParamEnum.INCLUDE_NOT_IN_JAR, "boolean", "是否同时查找不在被解析的jar中的方法（默认false）", false)
                .addProperty(McpParamEnum.OFFSET, "integer", "起始偏移量（可选，默认0）", false)
                .addProperty(McpParamEnum.LIMIT, "integer", "返回数量上限（可选，默认1000）", false)
                .addProperty(McpParamEnum.METHOD_LEVEL_DB, "boolean",
                        "是否查询方法级结果（可选，默认false查询类级库；true查询方法级检查结果——完整主库或无主库内存索引，"
                                + "需先通过compat_gen_analysis_pack执行方法级检查）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        // 2026-10-18：可选查询方法级主库（兼容性检查方法级结果库）
        boolean methodLevelDb = Boolean.TRUE.equals(McpToolHelper.getBooleanArg(arguments, McpParamEnum.METHOD_LEVEL_DB));
        if (projectId == null) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }
        if (!projectService.projectExists(projectId)) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
        }

        String className = McpToolHelper.getStringArg(arguments, McpParamEnum.CLASS_NAME);
        if (className == null) {
            return McpToolHelper.createOperationFailResult(McpMessages.CLASS_NAME_EMPTY);
        }
        String methodName = McpToolHelper.getStringArg(arguments, McpParamEnum.METHOD_NAME);
        if (methodName == null) {
            return McpToolHelper.createOperationFailResult(McpMessages.METHOD_NAME_EMPTY);
        }
        Boolean includeNotInJarArg = McpToolHelper.getBooleanArg(arguments, McpParamEnum.INCLUDE_NOT_IN_JAR);
        boolean includeNotInJar = includeNotInJarArg != null && includeNotInJarArg;

        try {
            // U5：同名类简单名报错（与 query_4callee 一致），提示用 query_unique_class_name 消歧
            if (className.indexOf('.') < 0) {
                String unique = metadataService.queryUniqueClassName(projectId, methodLevelDb, className);
                if (unique != null && !className.equals(unique)) {
                    return McpToolHelper.createOperationFailResult(McpMessages.sameNameClass(className));
                }
            }
            List<Map<String, Object>> methods = metadataService.queryMethod(projectId, methodLevelDb, className, methodName, includeNotInJar);

            // 分页（offset/limit）：queryMethod 已 autoAppendLimit 封顶，此处对已取列表切片；
            // totalCount 为下方 countMethod 单独 count 去重的精确值，truncated 据其判断是否还有未取。
            McpPagedQueryRequest paging = McpPagedQueryRequest.parse(arguments, 1000, 0);
            int offset = paging.getOffset();
            int limit = paging.getLimit();
            int total = methods.size();
            int from = Math.min(offset, total);
            int to = Math.min(offset + limit, total);
            List<Map<String, Object>> page = methods.subList(from, to);
            // R1/F8：totalCount（精确，countMethod 单独 count 去重）；truncated 用精确 totalCount 判断
            long totalCount = metadataService.countMethod(projectId, methodLevelDb, className, methodName, includeNotInJar);

            McpPagedQueryResult<Map<String, Object>> result = new McpPagedQueryResult<>();
            result.setClassName(className);
            result.setMethodName(methodName);
            result.setIncludeNotInJar(includeNotInJar);
            result.setPageCount(page.size());
            result.setFound(!page.isEmpty());
            if (page.isEmpty()) {
                // 翻页越界（totalCount>0 说明方法存在、仅 offset 超出）与"真未查到"区分，避免误报"未查到方法"；
                // 真未查到再按 includeNotInJar 分流：已传 true 仍空不再重复提示"传 includeNotInJar=true"（v12 §1.2）
                result.setNote(totalCount > 0 ? McpMessages.OFFSET_OUT_OF_RANGE_NOTE
                        : (includeNotInJar ? McpMessages.METHOD_NOT_FOUND_EXTERNAL_NOTE : McpMessages.METHOD_NOT_FOUND_NOTE));
            }
            result.setTotalCount(totalCount);
            result.setTruncated(totalCount > (long) offset + page.size());
            result.setRows(page);
            return McpToolHelper.createDataJsonResult(result);
        } catch (IllegalArgumentException | JavaCG2RuntimeException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpMessages.QUERY_METHOD_FAIL + McpToolHelper.message(e));
        }
    }
}
