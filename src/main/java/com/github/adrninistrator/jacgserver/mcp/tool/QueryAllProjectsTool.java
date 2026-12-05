package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.model.vo.ProjectVO;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 查询所有已存在项目信息的 MCP Tool
 *
 * AI 可通过此工具查询服务端所有已存在的项目信息，返回项目列表。
 * 无需指定项目ID，用于在不知项目根目录或不确定项目是否已分析时发现可用的项目，
 * 获取 projectId 后再用于代码图谱查询等后续操作，避免重复创建项目。
 *
 * 返回项目的轻量信息（项目ID、描述、项目根目录、应用名称、是否通过MCP创建、创建时间、更新时间），
 * 不返回完整的配置参数，避免返回数据过大。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class QueryAllProjectsTool implements McpToolHandler {

    @Autowired
    private ProjectService projectService;

    @Autowired
    private com.github.adrninistrator.jacgserver.config.ServerModeService serverModeService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.QUERY_ALL_PROJECTS,
                "查询服务端所有已存在的项目信息，返回项目列表（含项目ID、描述、项目根目录、应用名称、执行模式、是否只读、是否通过MCP创建、创建时间、更新时间）。" +
                "无需指定项目ID。" +
                "执行模式与当前 server.mode 不一致的项目为只读（readOnly=true）：可查询，但写入/执行类操作会被拒绝。" +
                "用于在不知项目根目录或不确定项目是否已分析时发现可用的项目，避免重复创建项目；查询到项目ID后可用于代码图谱查询等后续操作。");
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        try {
            List<ProjectVO> projects = projectService.listProjects();

            ArrayNode projectsArray = objectMapper.createArrayNode();
            if (projects != null) {
                for (ProjectVO project : projects) {
                    ObjectNode projectNode = objectMapper.createObjectNode();
                    projectNode.put(McpResultFields.PROJECT_ID, project.getProjectId());
                    projectNode.put(McpResultFields.DESCRIPTION, project.getDescription());
                    projectNode.put(McpResultFields.PROJECT_ROOT_DIR, project.getProjectRootDir());
                    projectNode.put(McpResultFields.APP_NAME, project.getAppName());
                    projectNode.put(McpResultFields.CREATED_BY_MCP, project.isCreatedByMcp());
                    String projectMode = project.getMode() == null ? "analysis" : project.getMode();
                    projectNode.put(McpResultFields.MODE, projectMode);
                    projectNode.put("readOnly", !projectMode.equalsIgnoreCase(serverModeService.getModeValue()));
                    projectNode.put(McpResultFields.CREATE_TIME, project.getCreateTime());
                    projectNode.put(McpResultFields.UPDATE_TIME, project.getUpdateTime());
                    projectsArray.add(projectNode);
                }
            }

            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.TOTAL_COUNT, projectsArray.size());
            data.set(McpResultFields.ROWS, projectsArray);

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpMessages.QUERY_ALL_PROJECTS_FAIL + McpToolHelper.message(e));
        }
    }
}
