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
import com.github.adrninistrator.jacgserver.model.vo.ExecutionVO;
import com.github.adrninistrator.jacgserver.service.ExecuteService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 执行静态分析的 MCP Tool
 *
 * AI 可通过此工具对指定项目执行静态分析。
 * 该接口同时支持HTTP接口和MCP服务接口调用。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class ExecuteAnalysisTool implements McpToolHandler {

    @Autowired
    private ExecuteService executeService;

    @Autowired
    private ProjectService projectService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.EXECUTE_ANALYSIS,
                "对指定项目执行异步静态分析，立即返回执行ID与初始状态（非终态）。需用 query_execution_status(type=analysis, projectId) 轮询至状态为完成后再做代码图谱查询（query_method/query_4callee 等）。需要指定项目ID。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true);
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

        try {
            ExecutionVO execution = executeService.executeAnalysis(projectId);

            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.EXEC_ID, execution.getExecId());
            data.put(McpResultFields.PROJECT_ID, execution.getProjectId());
            data.put(McpResultFields.TYPE, execution.getType());
            data.put(McpResultFields.STATUS, execution.getStatus());
            if (execution.getStartTime() != null) {
                data.put(McpResultFields.START_TIME, execution.getStartTime());
            }
            if (execution.getEndTime() != null) {
                data.put(McpResultFields.END_TIME, execution.getEndTime());
            }
            if (execution.getOutputDir() != null) {
                data.put(McpResultFields.OUTPUT_DIR, execution.getOutputDir());
            }
            if (execution.getErrorMessage() != null) {
                data.put(McpResultFields.ERROR_MESSAGE, execution.getErrorMessage());
            }
            if (execution.getDuration() != null) {
                data.put(McpResultFields.DURATION, execution.getDuration());
            }
            if (execution.getLogFilePath() != null) {
                data.put(McpResultFields.LOG_FILE_PATH, execution.getLogFilePath());
            }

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
