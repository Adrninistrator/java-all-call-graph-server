package com.github.adrninistrator.jacgserver.mcp.tool;

import com.adrninistrator.jacg.conf.enums.ConfigCompatKeyEnum;
import com.adrninistrator.jacg.conf.enums.ConfigKeyEnum;
import com.adrninistrator.javacg2.exceptions.JavaCG2ConfigException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.enums.ConfigParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.exception.BaseException;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.model.dto.JACGConfigDTO;
import com.github.adrninistrator.jacgserver.model.dto.TemplateDTO;
import com.github.adrninistrator.jacgserver.service.TemplateService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 修改模板配置参数的 MCP Tool
 *
 * AI 可通过此工具修改指定模板的配置参数，模板只涉及java-all-call-graph组件对应的配置参数。
 * 配置参数使用合并方式更新：仅修改传入的配置项，未传入的配置项保持不变。
 * 不支持通过指定value为null来删除配置项。
 * 该接口仅提供MCP服务方式调用，不提供HTTP接口。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class SaveTemplateConfigTool implements McpToolHandler {

    @Autowired
    private TemplateService templateService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    private static final Set<String> KNOWN_PARAMS;

    static {
        // 在模板配置参数基础上增加projectId（必填，模板所属项目，用于定位模板目录）
        Set<String> params = new HashSet<>(ConfigParamEnum.templateConfigNames());
        params.add(ConfigParamEnum.PROJECT_ID.getName());
        KNOWN_PARAMS = Collections.unmodifiableSet(params);
    }

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.SAVE_TEMPLATE_CONFIG,
                "修改模板配置参数（仅jacg组件；模板不允许改数据库配置，使用项目的）。合并更新：仅修改传入项，未传保持不变；不支持value=null删除；List/Set整体替换。" +
                "key必须用枚举字段名（如CKE_APP_NAME），详见 get_config_guide；可用key与当前值请先 query_config（scene=template，传入templateId和projectId）查询。")
                .addProperty(ConfigParamEnum.TEMPLATE_ID.getName(), "string", "模板ID", true)
                .addProperty(ConfigParamEnum.PROJECT_ID.getName(), "string", "模板所属项目ID", true)
                .addProperty(ConfigParamEnum.JACG_MAIN_CONFIG.getName(), "object", "java-all-call-graph主配置，key使用ConfigKeyEnum枚举字段名（如" + ConfigKeyEnum.CKE_THREAD_NUM.name() + "），格式: {\"枚举字段名\": \"配置值\"}。注意CKE_APP_NAME模板不允许修改", false)
                .addProperty(ConfigParamEnum.JACG_COMPAT_CONFIG.getName(), "object", "java-all-call-graph兼容性检查配置（独立文件 _jacg_config/compat.properties），key使用ConfigCompatKeyEnum枚举字段名（如" + ConfigCompatKeyEnum.CKE_COMPAT_NODB_MODE.name() + "），格式: {\"枚举字段名\": \"配置值\"}", false)
                .addProperty(ConfigParamEnum.JACG_LIST_CONFIG.getName(), "object", "java-all-call-graph List配置（有序列表，顺序有意义），仅支持模板对应的java-all-call-graph可用的List配置项（OtherConfigFileUseListEnum枚举字段名），不支持属于java-callgraph2的配置项（如OCFULE_JAR_DIR），格式: {\"枚举字段名\": [\"值1\", \"值2\"]}", false)
                .addProperty(ConfigParamEnum.JACG_SET_CONFIG.getName(), "object", "java-all-call-graph Set配置（无序集合，自动去重），key使用OtherConfigFileUseSetEnum枚举字段名，格式: {\"枚举字段名\": [\"值1\", \"值2\"]}", false)
                .addProperty(ConfigParamEnum.JACG_EL_CONFIG.getName(), "object", "java-all-call-graph EL表达式配置，key使用ElConfigEnum枚举字段名，格式: {\"枚举字段名\": \"表达式\"}", false);
    }

    @Override
    @SuppressWarnings("unchecked")
    public JsonNode handle(JsonNode arguments) {
        String templateId = McpToolHelper.getStringArg(arguments, ConfigParamEnum.TEMPLATE_ID.getName());
        if (templateId == null || templateId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.TEMPLATE_ID_EMPTY);
        }

        String projectId = McpToolHelper.getStringArg(arguments, ConfigParamEnum.PROJECT_ID.getName());
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }

        try {
            // 检查是否尝试修改不允许修改的配置参数
            if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_MAIN_CONFIG.getName()) != null) {
                JsonNode jacgMainConfig = arguments.get(ConfigParamEnum.JACG_MAIN_CONFIG.getName());
                // CKE_APP_NAME 模板不允许修改，使用项目的值
                if (jacgMainConfig.has(ConfigKeyEnum.CKE_APP_NAME.name())) {
                    return McpToolHelper.createOperationFailResult(McpMessages.TEMPLATE_NO_APP_NAME_MODIFY);
                }
                // CKE_CALL_GRAPH_WRITE_TO_FILE、CKE_CALL_GRAPH_RETURN_IN_MEMORY 不允许修改（query_config返回editable=false）
                if (jacgMainConfig.has(ConfigKeyEnum.CKE_CALL_GRAPH_WRITE_TO_FILE.name())) {
                    return McpToolHelper.createOperationFailResult(McpMessages.configNotModifiable(ConfigKeyEnum.CKE_CALL_GRAPH_WRITE_TO_FILE.getKey()));
                }
                if (jacgMainConfig.has(ConfigKeyEnum.CKE_CALL_GRAPH_RETURN_IN_MEMORY.name())) {
                    return McpToolHelper.createOperationFailResult(McpMessages.configNotModifiable(ConfigKeyEnum.CKE_CALL_GRAPH_RETURN_IN_MEMORY.getKey()));
                }
            }

            // 检查未识别的参数名
            List<String> unrecognizedParams = SaveConfigToolHelper.findUnrecognizedParams(arguments, KNOWN_PARAMS);
            if (!unrecognizedParams.isEmpty()) {
                return McpToolHelper.createOperationFailResult(
                        McpMessages.unrecognizedParams(unrecognizedParams, KNOWN_PARAMS));
            }

            // 检查配置中枚举字段名是否合法
            List<String> unrecognizedEnumKeys = SaveConfigToolHelper.validateTemplateConfigEnumKeys(arguments);
            if (!unrecognizedEnumKeys.isEmpty()) {
                return McpToolHelper.createOperationFailResult(
                        McpMessages.unrecognizedEnumKeys(unrecognizedEnumKeys, "scene=template, definitionOnly=true"));
            }

            // 校验主配置值的类型与范围（区分类型错误/范围越界，先于库的统一"int类型参数值非法"兜底）
            List<String> invalidValues = SaveConfigToolHelper.validateMainConfigValues(arguments, false);
            if (!invalidValues.isEmpty()) {
                return McpToolHelper.createOperationFailResult(String.join("；", invalidValues));
            }

            // 构建增量 JACG 配置（仅包含传入的配置类别，null表示不修改）
            JACGConfigDTO jacgConfig = new JACGConfigDTO();

            if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_MAIN_CONFIG.getName()) != null) {
                Map<String, Object> merged = new HashMap<>();
                SaveConfigToolHelper.mergeMapObject(merged, arguments.get(ConfigParamEnum.JACG_MAIN_CONFIG.getName()));
                jacgConfig.setMainConfig(merged);
            }

            // 模板不允许修改数据库配置参数
            if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_DB_CONFIG.getName()) != null) {
                return McpToolHelper.createOperationFailResult(McpMessages.TEMPLATE_NO_DB_MODIFY);
            }

            if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_COMPAT_CONFIG.getName()) != null) {
                Map<String, Object> merged = new HashMap<>();
                SaveConfigToolHelper.mergeMapObject(merged, arguments.get(ConfigParamEnum.JACG_COMPAT_CONFIG.getName()));
                jacgConfig.setCompatConfig(merged);
            }

            if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_LIST_CONFIG.getName()) != null) {
                Map<String, List<String>> merged = new HashMap<>();
                SaveConfigToolHelper.mergeMapList(merged, arguments.get(ConfigParamEnum.JACG_LIST_CONFIG.getName()));
                jacgConfig.setListConfig(merged);
            }

            if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_SET_CONFIG.getName()) != null) {
                Map<String, List<String>> merged = new HashMap<>();
                SaveConfigToolHelper.mergeMapList(merged, arguments.get(ConfigParamEnum.JACG_SET_CONFIG.getName()));
                jacgConfig.setSetConfig(merged);
            }

            if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_EL_CONFIG.getName()) != null) {
                Map<String, Object> merged = new HashMap<>();
                SaveConfigToolHelper.mergeMapObject(merged, arguments.get(ConfigParamEnum.JACG_EL_CONFIG.getName()));
                jacgConfig.setElConfig(merged);
            }

            // 构建增量 TemplateDTO（基本信息不设，由 Service 层保留当前值）
            TemplateDTO templateDTO = new TemplateDTO();
            templateDTO.setJacgConfig(jacgConfig);

            // 调用 mergeUpdateTemplate：Service 层在锁内读取当前配置 → 合并增量 → 写入
            templateService.mergeUpdateTemplate(projectId, templateId, templateDTO);

            // 构造返回数据
            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.TEMPLATE_ID, templateId);
            data.put(McpResultFields.SUCCESS, true);

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        } catch (BaseException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (JavaCG2ConfigException e) {
            // 配置值非法（类型/范围校验失败，如 CKE_GEN_CALL_GRAPH_DEPTH_LIMIT 传非 int 或负数）是确定性输入错误，
            // 重试同样失败，与参数缺失/非法同级处理（isError=false）
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }
}
