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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 删除项目的 MCP Tool
 *
 * 仅允许删除通过MCP创建的项目，用于应对MCP创建错项目的场景。
 * 通过前端页面的HTTP请求删除项目时没有以上限制。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class DeleteProjectTool implements McpToolHandler {

    @Autowired
    private ProjectService projectService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.DELETE_PROJECT,
                "删除项目。仅允许删除通过MCP创建的项目，用于应对MCP创建错项目的场景。" +
                "通过前端页面的HTTP请求删除项目时没有以上限制。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);

        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }

        // 2026-10-16：改用注册记录判断（projectExists按目录判断，目录已丢失的残留记录会误报不存在，导致无法清理注册记录）
        if (!projectService.projectInList(projectId.trim())) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
        }

        try {
            projectService.deleteProjectByMcp(projectId.trim());

            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.PROJECT_ID, projectId.trim());
            data.put(McpResultFields.DELETED, true);

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        } catch (BaseException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }
}
