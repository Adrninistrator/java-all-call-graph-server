package com.github.adrninistrator.jacgserver.mcp.tool;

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
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 根据项目根目录查询项目ID的 MCP Tool
 *
 * AI 可通过此工具根据项目根目录查询对应的项目ID和项目信息。
 * 请求参数中的项目根目录会使用 File.getCanonicalPath() 规范化。
 * 返回数据使用JSON格式。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class QueryProjectIdTool implements McpToolHandler {

    @Autowired
    private ProjectService projectService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.QUERY_PROJECT_ID,
                "根据项目根目录查询项目ID和项目信息。项目根目录代表被解析的代码对应项目的根目录。" +
                "若查找到匹配的项目则返回对应的项目ID及其他项目信息，若未查找到则返回未查找到。")
                .addProperty(McpParamEnum.PROJECT_ROOT_DIR, "string", "项目根目录路径，代表被解析的代码对应项目的根目录", true);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectRootDir = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ROOT_DIR);

        if (projectRootDir == null || projectRootDir.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ROOT_DIR_EMPTY);
        }

        Map<String, Object> queryResult;
        try {
            queryResult = projectService.queryProjectByRootDir(projectRootDir);
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpMessages.QUERY_PROJECT_ID_FAIL + McpToolHelper.message(e));
        }
        boolean found = Boolean.TRUE.equals(queryResult.get(McpResultFields.FOUND));

        ObjectNode data = objectMapper.createObjectNode();
        data.put(McpResultFields.FOUND, found);

        if (found) {
            Object projectIdVal = queryResult.get(McpResultFields.PROJECT_ID);
            if (projectIdVal != null) {
                data.put(McpResultFields.PROJECT_ID, projectIdVal.toString());
            }
            Object descriptionVal = queryResult.get(McpResultFields.DESCRIPTION);
            if (descriptionVal != null) {
                data.put(McpResultFields.DESCRIPTION, descriptionVal.toString());
            }
            Object projectRootDirVal = queryResult.get(McpResultFields.PROJECT_ROOT_DIR);
            if (projectRootDirVal != null) {
                data.put(McpResultFields.PROJECT_ROOT_DIR, projectRootDirVal.toString());
            }
            Object createTimeVal = queryResult.get(McpResultFields.CREATE_TIME);
            if (createTimeVal != null) {
                data.put(McpResultFields.CREATE_TIME, createTimeVal.toString());
            }
            Object updateTimeVal = queryResult.get(McpResultFields.UPDATE_TIME);
            if (updateTimeVal != null) {
                data.put(McpResultFields.UPDATE_TIME, updateTimeVal.toString());
            }
        }

        ObjectNode response = objectMapper.createObjectNode();
        response.put(McpResultFields.SUCCESS, true);
        response.set(McpResultFields.DATA, data);

        return McpToolHelper.createJsonResult(response);
    }
}
