package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.constant.Constants;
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
 * 查询项目下的默认模板信息的 MCP Tool
 *
 * AI 可通过此工具查询指定项目的默认模板信息，向上与向下的默认模板都返回。
 * 该接口仅提供MCP服务方式调用，不提供HTTP接口。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class QueryDefaultTemplateInfoTool implements McpToolHandler {

    @Autowired
    private TemplateService templateService;

    @Autowired
    private ProjectService projectService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.QUERY_DEFAULT_TEMPLATE_INFO,
                "查询项目下的默认模板信息，向上与向下的默认模板都返回。" +
                "仅返回默认模板信息，不返回非默认模板。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }

        try {
            // 检查项目是否存在
            if (!projectService.projectExists(projectId)) {
                return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
            }

            ObjectNode data = objectMapper.createObjectNode();

            // 获取项目下所有模板
            List<TemplateVO> templates = templateService.listTemplates(projectId);

            // 查找向上默认模板（4callee）
            TemplateVO template4Callee = null;
            TemplateVO template4Caller = null;
            for (TemplateVO template : templates) {
                if (Boolean.TRUE.equals(template.getDefaultTemplate())) {
                    if (Constants.DIRECTION_4CALLEE.equals(template.getDirection())) {
                        template4Callee = template;
                    } else if (Constants.DIRECTION_4CALLER.equals(template.getDirection())) {
                        template4Caller = template;
                    }
                }
            }

            // 构建向上默认模板（4callee）数据
            ObjectNode node4Callee = objectMapper.createObjectNode();
            node4Callee.put(McpResultFields.FOUND, template4Callee != null);
            if (template4Callee != null) {
                node4Callee.put(McpResultFields.TEMPLATE_ID, template4Callee.getTemplateId());
                node4Callee.put(McpResultFields.DESCRIPTION, template4Callee.getDescription() != null ? template4Callee.getDescription() : "");
            }
            data.set(McpResultFields.TEMPLATE_4CALLEE, node4Callee);

            // 构建向下默认模板（4caller）数据
            ObjectNode node4Caller = objectMapper.createObjectNode();
            node4Caller.put(McpResultFields.FOUND, template4Caller != null);
            if (template4Caller != null) {
                node4Caller.put(McpResultFields.TEMPLATE_ID, template4Caller.getTemplateId());
                node4Caller.put(McpResultFields.DESCRIPTION, template4Caller.getDescription() != null ? template4Caller.getDescription() : "");
            }
            data.set(McpResultFields.TEMPLATE_4CALLER, node4Caller);

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }
}
