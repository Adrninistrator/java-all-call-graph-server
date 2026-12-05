package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.model.vo.TemplateVO;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import com.github.adrninistrator.jacgserver.service.TemplateService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 查询项目下模板列表的 MCP Tool
 *
 * AI 可通过此工具查询指定项目下的全部模板（含默认/非默认模板），
 * 返回模板ID、描述、方向、是否默认模板、创建/更新时间。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class QueryTemplatesTool implements McpToolHandler {

    @Autowired
    private TemplateService templateService;

    @Autowired
    private ProjectService projectService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.QUERY_TEMPLATES,
                "查询项目下的模板列表（含默认/非默认模板），返回模板ID、描述、调用链方向（4callee向上/4caller向下）、是否默认模板、创建/更新时间。" +
                "非默认模板只能通过本工具或HTTP前端看到；查默认模板用 query_default_template_info；删除模板用 delete_template。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }
        if (!projectService.projectExists(projectId)) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
        }

        try {
            List<TemplateVO> templates = templateService.listTemplates(projectId);

            ArrayNode templatesArray = objectMapper.createArrayNode();
            if (templates != null) {
                for (TemplateVO template : templates) {
                    ObjectNode templateNode = objectMapper.createObjectNode();
                    templateNode.put(McpResultFields.TEMPLATE_ID, template.getTemplateId());
                    templateNode.put(McpResultFields.DESCRIPTION, template.getDescription());
                    templateNode.put(McpResultFields.DIRECTION, template.getDirection());
                    templateNode.put(McpResultFields.IS_DEFAULT_TEMPLATE, Boolean.TRUE.equals(template.getDefaultTemplate()));
                    if (template.getCreateTime() != null) {
                        templateNode.put(McpResultFields.CREATE_TIME, template.getCreateTime());
                    }
                    if (template.getUpdateTime() != null) {
                        templateNode.put(McpResultFields.UPDATE_TIME, template.getUpdateTime());
                    }
                    templatesArray.add(templateNode);
                }
            }

            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.TOTAL_COUNT, templatesArray.size());
            data.set(McpResultFields.ROWS, templatesArray);

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }
}
