package com.github.adrninistrator.jacgserver.mcp.tool;

import com.adrninistrator.javacg2.exceptions.JavaCG2RuntimeException;
import com.fasterxml.jackson.databind.JsonNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.exception.ProjectNotFoundException;
import com.github.adrninistrator.jacgserver.mcp.McpEmptyReasonHelper;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpPagedQueryRequest;
import com.github.adrninistrator.jacgserver.mcp.McpPagedQueryResult;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.model.dto.CallerRow;
import com.github.adrninistrator.jacgserver.service.CompatNoDbQueryService;
import com.github.adrninistrator.jacgserver.service.CompatService;
import com.github.adrninistrator.jacgserver.service.MetadataService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 查找谁调用了指定方法的 MCP Tool（向上调用链）
 * 直接返回调用方列表，无需手写 SQL。需先完成静态分析。
 */
@Component
public class Query4CalleeTool implements McpToolHandler {

    @Autowired
    private MetadataService metadataService;

    @Autowired
    private ProjectService projectService;

    @Autowired
    private CompatService compatService;

    @Autowired
    private CompatNoDbQueryService compatNoDbQueryService;

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.QUERY_4CALLEE,
                "查找谁调用了指定方法（向上调用链）。直接返回调用方列表，无需手写 SQL。"
                        + "支持简单类名或完整类名；同名类须用完整类名，简单类名输入会返回错误。"
                        + "需要在项目完成静态分析后才能查询。同名类先用 query_unique_class_name 消歧取完整类名；查方法完整信息/Hash 用 query_method；查反方向（调用了哪些方法）用 query_4caller。"
                        + "包含外部库方法（如 ObjectNode:put、StringBuilder:append，IDE find-references 看不到）；跨文件聚合调用方，grep 做不到。无 projectId 时先 query_all_projects 取已分析项目。"
                        + "返回行字段：callerFullMethod（调用方完整方法）、calleeFullMethod（被调用方完整方法）、callerMethodHash/calleeMethodHash（两角色方法HASH）、callerLineNumber（调用行号）、"
                        + "callType（VIR=INVOKEVIRTUAL、INT=INVOKEINTERFACE、SPE=INVOKESPECIAL、STA=INVOKESTATIC、DYN=INVOKEDYNAMIC，JavaCG2CallTypeEnum）、"
                        + "calleeObjType（被调用方对象类型，多态/接口实现线索）、actualReturnType（实际返回类型，多态/接口实现线索）。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true)
                .addProperty(McpParamEnum.CLASS_NAME, "string", "类名（支持简单类名或完整类名，同名类须完整）", true)
                .addProperty(McpParamEnum.METHOD_NAME, "string", "方法名", true)
                .addProperty(McpParamEnum.OFFSET, "integer", "起始偏移量（可选，默认0）", false)
                .addProperty(McpParamEnum.LIMIT, "integer", "返回数量上限（可选，默认1000）", false)
                .addProperty(McpParamEnum.METHOD_LEVEL_DB, "boolean",
                        "是否查询方法级结果（可选，默认false查询类级库；true查询方法级检查结果——完整主库或无主库内存索引，"
                                + "需先通过compat_gen_analysis_pack执行方法级检查）", false)
                .addProperty(McpParamEnum.FOCUSED_DB, "boolean",
                        "是否查询focused小库（可选，默认false；true时按 resultDir 下的 focused_db_report.md 定位小库，"
                                + "需先传 deepDiveUnits 执行深挖；优先于 methodLevelDb）", false)
                .addProperty(McpParamEnum.RESULT_DIR, "string",
                        "兼容性检查结果目录（时间戳目录名或完整路径；focusedDb=true 时用于定位，为空取最新结果目录）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        // 2026-10-18：可选查询方法级主库（兼容性检查方法级结果库）
        boolean methodLevelDb = Boolean.TRUE.equals(McpToolHelper.getBooleanArg(arguments, McpParamEnum.METHOD_LEVEL_DB));
        // 2026-10-22 T2：可选查询 focused 小库（优先于 methodLevelDb）
        boolean focusedDb = Boolean.TRUE.equals(McpToolHelper.getBooleanArg(arguments, McpParamEnum.FOCUSED_DB));
        String resultDir = McpToolHelper.getStringArg(arguments, McpParamEnum.RESULT_DIR);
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
        McpPagedQueryRequest paging = McpPagedQueryRequest.parse(arguments, 1000, 1000);
        int offset = paging.getOffset();
        int limit = paging.getLimit();

        try {
            List<CallerRow> callers;
            long totalCount;
            if (focusedDb) {
                String focusedDbPath = compatService.resolveFocusedDbPath(projectId, resultDir);
                callers = metadataService.query4CalleeInDb(projectId, focusedDbPath, className, methodName, offset, limit);
                totalCount = metadataService.count4CalleeInDb(projectId, focusedDbPath, className, methodName);
            } else {
                callers = metadataService.query4Callee(projectId, methodLevelDb, className, methodName, offset, limit);
                // F4：总数与截断标志（单独的 count 方法，不与行查询合并）
                totalCount = metadataService.count4Callee(projectId, methodLevelDb, className, methodName);
            }
            McpPagedQueryResult<CallerRow> result = new McpPagedQueryResult<>();
            result.setClassName(className);
            result.setMethodName(methodName);
            result.setPageCount(callers.size());
            result.setTotalCount(totalCount);
            result.setTruncated(totalCount > (long) offset + (long) callers.size());
            result.setRows(callers);
            // F3：空结果时给出原因（类未参与分析 vs 方法无调用方/方法名有误）
            result.setFound(!callers.isEmpty());
            if (callers.isEmpty()) {
                // 翻页越界（totalCount>0 说明有数据、仅 offset 超出）与"真无数据"区分，避免误报"无调用方"
                if (totalCount > 0) {
                    result.setNote(McpMessages.OFFSET_OUT_OF_RANGE_NOTE);
                } else if (focusedDb) {
                    result.setNote("focused小库仅含深挖单元的最小jar集，未查到该方法（可能不在该单元内）");
                } else {
                    McpEmptyReasonHelper.applyEmptyReason(result, metadataService, compatNoDbQueryService,
                            projectId, methodLevelDb, className, methodName, "无调用方");
                }
            }
            return McpToolHelper.createDataJsonResult(result);
        } catch (IllegalArgumentException | JavaCG2RuntimeException | ProjectNotFoundException e) {
            // N4：同名类等业务异常（JavaCG2RuntimeException）与参数非法都归为业务失败（isError=false），不触发客户端重试
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpMessages.QUERY_4CALLEE_FAIL + McpToolHelper.message(e));
        }
    }

    }
