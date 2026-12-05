package com.github.adrninistrator.jacgserver.mcp.tool;

import com.adrninistrator.javacg2.exceptions.JavaCG2RuntimeException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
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

/**
 * 根据类名查询唯一类名的 MCP Tool
 *
 * 属于代码图谱查询的具体场景工具。支持简单类名或完整类名；
 * 若存在包名不同但简单类名相同的类则返回完整类名，否则返回简单类名。
 * 需要在项目完成静态分析后才能查询。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class QueryUniqueClassNameTool implements McpToolHandler {

    @Autowired
    private MetadataService metadataService;

    @Autowired
    private ProjectService projectService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.QUERY_UNIQUE_CLASS_NAME,
                "根据类名查询唯一类名（属于代码图谱查询）。支持简单类名或完整类名；"
                        + "若存在包名不同但简单类名相同的类则返回完整类名，否则返回简单类名。"
                        + "需要在项目完成静态分析后才能查询。仅覆盖被解析jar中的类；"
                        + "外部库类（如 Jackson/Spring/JDK）不在此表，可直接用完整类名调 query_4callee/query_4caller（默认含外部库），无需经本工具消歧。"
                        + "返回完整类名后可用 query_method/query_4callee/query_4caller 进一步查询调用方/被调用方/方法信息。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true)
                .addProperty(McpParamEnum.CLASS_NAME, "string", "类名（支持简单类名或完整类名）", true)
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

        try {
            String uniqueClassName = metadataService.queryUniqueClassName(projectId, methodLevelDb, className);

            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.CLASS_NAME, className);
            data.put(McpResultFields.UNIQUE_CLASS_NAME, uniqueClassName);
            data.put(McpResultFields.FOUND, uniqueClassName != null);
            if (uniqueClassName == null) {
                data.put(McpResultFields.NOTE, McpMessages.UNIQUE_CLASS_NAME_NOT_FOUND_NOTE);
            }

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);
            return McpToolHelper.createJsonResult(response);
        } catch (IllegalArgumentException | JavaCG2RuntimeException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpMessages.QUERY_UNIQUE_CLASS_NAME_FAIL + McpToolHelper.message(e));
        }
    }
}
