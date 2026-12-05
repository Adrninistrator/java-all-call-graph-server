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
import com.github.adrninistrator.jacgserver.service.ConfigService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 获取EL表达式使用说明的 MCP Tool
 *
 * AI 可通过此工具获取EL表达式使用说明文件内容，支持三种类型：
 * - common（默认）：EL表达式通用说明（_el_example/el_usage.md）
 * - javacg2：JavaCG2表达式说明（_el_example/el_usage_javacg2.md）
 * - jacg：JACG表达式说明（_el_example/el_usage_jacg.md）
 * 由于classpath中两个jar包都包含同名资源文件 _el_example/el_usage.md，任意取一个就可以。
 * 该接口仅提供MCP服务方式调用，不提供HTTP接口。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class GetElUsageTool implements McpToolHandler {

    @Autowired
    private ConfigService configService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.GET_EL_USAGE,
                "获取EL表达式使用说明文件内容。" +
                "支持获取三种类型的EL表达式说明：common（EL表达式通用说明）、javacg2（JavaCG2表达式说明）、jacg（JACG表达式说明），通过type参数指定类型。" +
                "支持language参数（zh/en，默认zh）；英文版暂未提供时回退中文并在note字段提示。")
                .addProperty(McpParamEnum.TYPE, "string", "说明类型，可选值：common（EL表达式通用说明，默认）、javacg2（JavaCG2表达式说明）、jacg（JACG表达式说明）", false)
                .addProperty(McpParamEnum.LANGUAGE, "string", "返回语言，可选值：zh（中文，默认）、en（英文，暂未提供时回退中文）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String typeValue = McpToolHelper.getStringArg(arguments, McpParamEnum.TYPE);
        String type = (typeValue == null) ? Constants.EL_TYPE_COMMON : typeValue.toLowerCase();

        // language 参数（zh/en，默认zh），与 get_usage_guide/get_config_guide 保持一致
        String language = McpToolHelper.getStringArg(arguments, McpParamEnum.LANGUAGE);
        if (language == null) {
            language = "zh";
        } else {
            language = language.toLowerCase();
            if (!"zh".equals(language) && !"en".equals(language)) {
                return McpToolHelper.createOperationFailResult(McpMessages.unsupportedLanguage(language, "en".equalsIgnoreCase(language)));
            }
        }

        try {
            String content;
            switch (type) {
                case Constants.EL_TYPE_COMMON:
                    // EL表达式通用说明，由于classpath中两个jar包都包含同名资源文件 _el_example/el_usage.md，任意使用一个
                    content = configService.getElUsageContent(Constants.EL_TYPE_JACG);
                    break;
                case Constants.EL_TYPE_JAVACG2:
                    // JavaCG2表达式说明
                    content = configService.getElUsageComponentContent(Constants.EL_TYPE_JAVACG2);
                    break;
                case Constants.EL_TYPE_JACG:
                    // JACG表达式说明
                    content = configService.getElUsageComponentContent(Constants.EL_TYPE_JACG);
                    break;
                default:
                    return McpToolHelper.createOperationFailResult(McpMessages.unsupportedType(type, "en".equalsIgnoreCase(language)));
            }

            if (content == null) {
                return McpToolHelper.createOperationFailResult(McpMessages.elUsageNotFound(type, "en".equalsIgnoreCase(language)));
            }

            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.TYPE, type);
            data.put(McpResultFields.LANGUAGE, language);
            if ("en".equals(language)) {
                // EL 说明文件暂无英文版，回退中文并提示
                data.put(McpResultFields.NOTE, McpMessages.EL_EN_FALLBACK_NOTE_EN);
            }
            data.put(McpResultFields.CONTENT, content);

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }
}
