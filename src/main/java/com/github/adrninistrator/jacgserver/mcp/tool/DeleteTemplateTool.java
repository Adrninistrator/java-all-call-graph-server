package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.exception.BaseException;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import com.github.adrninistrator.jacgserver.service.TemplateService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 删除模板的 MCP Tool
 *
 * AI 可通过此工具删除指定项目下的模板（默认/非默认模板均可删除）。
 * 模板正在执行调用链生成、或所属项目正在执行静态分析时拒绝删除。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class DeleteTemplateTool implements McpToolHandler {

    @Autowired
    private TemplateService templateService;

    @Autowired
    private ProjectService projectService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.DELETE_TEMPLATE,
                "删除项目下的模板（默认/非默认模板均可删除）。需指定项目ID和模板ID（模板ID可先通过 query_templates 查询）。" +
                "模板正在执行调用链生成、或所属项目正在执行静态分析时拒绝删除；删除后不可恢复。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true)
                .addProperty(McpParamEnum.TEMPLATE_ID, "string", "模板ID", true);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }

        String templateId = McpToolHelper.getStringArg(arguments, McpParamEnum.TEMPLATE_ID);
        if (templateId == null || templateId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.TEMPLATE_ID_EMPTY);
        }

        if (!projectService.projectExists(projectId)) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
        }

        try {
            templateService.deleteTemplate(projectId, templateId);

            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.TEMPLATE_ID, templateId);
            data.put(McpResultFields.DELETED, true);

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        } catch (BaseException e) {
            // 模板不存在、模板/项目正在执行等业务错误（确定性失败，isError=false）
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }
}
