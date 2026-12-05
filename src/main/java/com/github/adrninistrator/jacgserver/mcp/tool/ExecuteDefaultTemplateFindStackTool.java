package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.config.MethodSeparatorConfig;
import com.github.adrninistrator.jacgserver.constant.Constants;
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

import java.util.List;

/**
 * 执行默认模板并根据关键字生成调用堆栈的 MCP Tool（异步执行）
 *
 * AI 可通过此工具执行指定项目的默认模板（向上或向下），传入入口类/方法列表和关键字列表，
 * 在生成调用链的基础上根据关键字生成调用堆栈，返回执行ID，需要调用 query_execution_status(type=find_stack) 查询执行结果。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class ExecuteDefaultTemplateFindStackTool implements McpToolHandler {

    @Autowired
    private ExecuteService executeService;

    @Autowired
    private ProjectService projectService;

    @Autowired
    private MethodSeparatorConfig methodSeparatorConfig;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.EXECUTE_DEFAULT_TEMPLATE_FIND_STACK,
                "执行默认模板并根据关键字生成调用堆栈（异步执行）。通过direction参数指定方向：4callee（向上调用链）或 4caller（向下调用链）。" +
                "需要指定项目ID、方向、入口类/方法列表和关键字列表，" +
                "使用项目的对应默认模板配置，在生成调用链的基础上根据关键字生成调用堆栈，返回执行ID，" +
                "入口类/方法和关键字会自动替换默认模板中的占位符 ${place_holder}。" +
                "可选 depthLimit 限制调用链深度（仅当次生效，不修改模板配置）。" +
                "需要调用 query_execution_status(type=find_stack) 查询执行结果。" +
                "如果默认模板不存在，返回错误信息。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true)
                .addProperty(McpParamEnum.DIRECTION, "string", "调用链方向：4callee（向上调用链，被调用方视角，查找谁调用了指定方法）或 4caller（向下调用链，调用方视角，查找指定方法调用了哪些方法）", true)
                .addArrayProperty(McpParamEnum.ENTRY_METHODS, "string", "入口类/方法列表，支持以下格式：类名（如: com.example.Controller），解析该类所有方法；" +
                        "完整方法（如: com.example.Service:methodName；服务配置了 jacgserver.method.class-method-separator（如 #）时也可用 com.example.Service#methodName）；" +
                        "带参数的方法（如: com.example.Service:methodName(java.lang.String)）；" +
                        "带参数和返回类型的方法（如: com.example.Service:methodName(java.lang.String):java.lang.String）；" +
                        "代码行号（如: com.example.Service:123）", true)
                .addArrayProperty(McpParamEnum.KEYWORD_LIST, "string", "生成调用堆栈的关键字列表，用于替换默认模板中关键字配置的占位符 ${place_holder}", true)
                .addProperty(McpParamEnum.DEPTH_LIMIT, "integer", "调用链深度限制（可选，大于等于0的整数，0=不限制）。仅当次执行生效、不写入模板配置；不传则使用模板配置的 gen.call.graph.depth.limit 值（默认0不限制）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }

        String direction = McpToolHelper.getStringArg(arguments, McpParamEnum.DIRECTION);
        if (direction != null) {
            direction = direction.trim().toLowerCase();
        }
        if (direction == null || direction.isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.DIRECTION_EMPTY);
        }
        if (!Constants.DIRECTION_4CALLEE.equals(direction) && !Constants.DIRECTION_4CALLER.equals(direction)) {
            return McpToolHelper.createOperationFailResult(McpMessages.DIRECTION_INVALID);
        }

        // 检查项目是否存在
        if (!projectService.projectExists(projectId)) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
        }

        // 入口类/方法列表（数组参数统一用 helper 取值，过滤 NullNode）
        List<String> entryMethods = McpToolHelper.getStringArrayArg(arguments, McpParamEnum.ENTRY_METHODS);
        if (entryMethods == null) {
            return McpToolHelper.createOperationFailResult(McpMessages.ENTRY_METHODS_EMPTY_ARR);
        }
        if (entryMethods.isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.ENTRY_METHODS_EMPTY);
        }
        // 全局配置的类名/方法名分隔符（如 #）归一化为标准 :
        entryMethods = methodSeparatorConfig.normalizeEntryMethods(entryMethods);

        // 解析关键字列表（数组参数统一用 helper 取值，过滤 NullNode）
        List<String> keywordList = McpToolHelper.getStringArrayArg(arguments, McpParamEnum.KEYWORD_LIST);
        if (keywordList == null) {
            return McpToolHelper.createOperationFailResult(McpMessages.KEYWORD_LIST_EMPTY_ARR);
        }
        if (keywordList.isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.KEYWORD_LIST_EMPTY);
        }

        // depthLimit 可选参数：传入时必须为 >=0 的整数（0=不限制；不传则使用模板配置值）
        // 上限校验防 long 超 int 范围经 asInt() 静默截断（如 2^32+1 截为 1）
        JsonNode depthLimitNode = McpToolHelper.getRawNode(arguments, McpParamEnum.DEPTH_LIMIT);
        Integer depthLimit = null;
        if (depthLimitNode != null) {
            if (!depthLimitNode.isNumber() || depthLimitNode.asLong() < 0
                    || depthLimitNode.asLong() > Integer.MAX_VALUE) {
                return McpToolHelper.createOperationFailResult(McpMessages.DEPTH_LIMIT_INVALID);
            }
            depthLimit = depthLimitNode.asInt();
        }

        try {
            ExecutionVO execution = executeService.executeDefaultTemplateFindStack(
                    projectId, direction, entryMethods, keywordList, depthLimit);

            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.EXEC_ID, execution.getExecId());
            data.put(McpResultFields.PROJECT_ID, execution.getProjectId());
            data.put(McpResultFields.TYPE, execution.getType());
            data.put(McpResultFields.STATUS, execution.getStatus());
            if (execution.getStartTime() != null) {
                data.put(McpResultFields.START_TIME, execution.getStartTime());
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
