package com.github.adrninistrator.jacgserver.mcp.tool;

import com.adrninistrator.jacg.conf.enums.ConfigCompatKeyEnum;
import com.adrninistrator.jacg.conf.enums.ConfigKeyEnum;
import com.adrninistrator.javacg2.conf.enums.JavaCG2ConfigKeyEnum;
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
import com.github.adrninistrator.jacgserver.model.dto.JavaCG2ConfigDTO;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 修改项目配置参数的 MCP Tool
 *
 * AI 可通过此工具修改指定项目的配置参数，支持修改java-callgraph2和java-all-call-graph组件对应的配置。
 * 配置参数使用合并方式更新：仅修改传入的配置项，未传入的配置项保持不变。
 * 不支持通过指定value为null来删除配置项。
 * 该接口仅提供MCP服务方式调用，不提供HTTP接口。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class SaveProjectConfigTool implements McpToolHandler {

    @Autowired
    private ProjectService projectService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    private static final Set<String> KNOWN_PARAMS = ConfigParamEnum.projectConfigNames();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.SAVE_PROJECT_CONFIG,
                "修改项目配置参数（javacg2 + jacg 各类配置，含兼容性检查配置 jacgCompatConfig/compat.properties）。合并更新：仅修改传入项，未传保持不变；不支持value=null删除；List/Set整体替换（保留原值需在数组中包含）。" +
                "key必须用枚举字段名（如CKE_APP_NAME），详见 get_config_guide；可用key与当前值请先 query_config（传入projectId）查询。")
                .addProperty(ConfigParamEnum.PROJECT_ID.getName(), "string", "项目ID", true)
                .addProperty(ConfigParamEnum.JAVACG2_MAIN_CONFIG.getName(), "object", "java-callgraph2主配置，key使用JavaCG2ConfigKeyEnum枚举字段名（如" + JavaCG2ConfigKeyEnum.CKE_PARSE_METHOD_CALL_TYPE_VALUE.name() + "），格式: {\"枚举字段名\": \"配置值\"}", false)
                .addProperty(ConfigParamEnum.JAVACG2_LIST_CONFIG.getName(), "object", "java-callgraph2 List配置（有序列表，顺序有意义），key使用JavaCG2OtherConfigFileUseListEnum枚举字段名，格式: {\"枚举字段名\": [\"值1\", \"值2\"]}", false)
                .addProperty(ConfigParamEnum.JAVACG2_SET_CONFIG.getName(), "object", "java-callgraph2 Set配置（无序集合，自动去重），key使用JavaCG2OtherConfigFileUseSetEnum枚举字段名，格式: {\"枚举字段名\": [\"值1\", \"值2\"]}", false)
                .addProperty(ConfigParamEnum.JAVACG2_EL_CONFIG.getName(), "object", "java-callgraph2 EL表达式配置，key使用JavaCG2ElConfigEnum枚举字段名，格式: {\"枚举字段名\": \"表达式\"}", false)
                .addProperty(ConfigParamEnum.JACG_MAIN_CONFIG.getName(), "object", "java-all-call-graph主配置，key使用ConfigKeyEnum枚举字段名（如" + ConfigKeyEnum.CKE_THREAD_NUM.name() + "），格式: {\"枚举字段名\": \"配置值\"}。注意CKE_APP_NAME项目创建后不允许修改", false)
                .addProperty(ConfigParamEnum.JACG_DB_CONFIG.getName(), "object", "java-all-call-graph数据库配置，key使用ConfigDbKeyEnum枚举字段名，格式: {\"枚举字段名\": \"配置值\"}", false)
                .addProperty(ConfigParamEnum.JACG_COMPAT_CONFIG.getName(), "object", "java-all-call-graph兼容性检查配置（独立文件 _jacg_config/compat.properties），key使用ConfigCompatKeyEnum枚举字段名（如" + ConfigCompatKeyEnum.CKE_COMPAT_NODB_MODE.name() + "），格式: {\"枚举字段名\": \"配置值\"}", false)
                .addProperty(ConfigParamEnum.JACG_LIST_CONFIG.getName(), "object", "java-all-call-graph List配置（有序列表，顺序有意义），key使用OtherConfigFileUseListEnum枚举字段名，格式: {\"枚举字段名\": [\"值1\", \"值2\"]}", false)
                .addProperty(ConfigParamEnum.JACG_SET_CONFIG.getName(), "object", "java-all-call-graph Set配置（无序集合，自动去重），key使用OtherConfigFileUseSetEnum枚举字段名，格式: {\"枚举字段名\": [\"值1\", \"值2\"]}", false)
                .addProperty(ConfigParamEnum.JACG_EL_CONFIG.getName(), "object", "java-all-call-graph EL表达式配置，key使用ElConfigEnum枚举字段名，格式: {\"枚举字段名\": \"表达式\"}", false);
    }

    @Override
    @SuppressWarnings("unchecked")
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, ConfigParamEnum.PROJECT_ID.getName());
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }

        try {
            // 检查项目是否存在
            if (!projectService.projectExists(projectId)) {
                return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
            }

            // 检查是否尝试修改不允许修改的配置参数
            if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_MAIN_CONFIG.getName()) != null) {
                JsonNode jacgMainConfig = arguments.get(ConfigParamEnum.JACG_MAIN_CONFIG.getName());
                // CKE_APP_NAME 项目创建后不允许修改
                if (jacgMainConfig.has(ConfigKeyEnum.CKE_APP_NAME.name())) {
                    return McpToolHelper.createOperationFailResult(McpMessages.APP_NAME_NOT_MODIFY_AFTER_CREATE);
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
            List<String> unrecognizedEnumKeys = SaveConfigToolHelper.validateProjectConfigEnumKeys(arguments);
            if (!unrecognizedEnumKeys.isEmpty()) {
                return McpToolHelper.createOperationFailResult(
                        McpMessages.unrecognizedEnumKeys(unrecognizedEnumKeys, "definitionOnly=true"));
            }

            // 校验主配置值的类型与范围（区分类型错误/范围越界，先于库的统一"int类型参数值非法"兜底）
            List<String> invalidValues = SaveConfigToolHelper.validateMainConfigValues(arguments, true);
            if (!invalidValues.isEmpty()) {
                return McpToolHelper.createOperationFailResult(String.join("；", invalidValues));
            }

            // 使用合并方式更新项目配置（读取→合并→写入在同一个锁内完成，避免并发竞态导致配置丢失）
            projectService.updateProjectMerge(projectId, arguments);

            // 构造返回数据
            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.PROJECT_ID, projectId);
            data.put(McpResultFields.SUCCESS, true);

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        } catch (BaseException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (JavaCG2ConfigException e) {
            // 配置值非法（类型/范围校验失败）是确定性输入错误，重试同样失败，按 isError=false 返回
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }

    public static JavaCG2ConfigDTO mergeJavaCG2Config(JavaCG2ConfigDTO existing, JsonNode arguments) {
        if (existing == null) {
            existing = new JavaCG2ConfigDTO();
        }

        if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JAVACG2_MAIN_CONFIG.getName()) != null) {
            Map<String, Object> merged = existing.getMainConfig() != null ?
                    new HashMap<>(existing.getMainConfig()) : new HashMap<>();
            SaveConfigToolHelper.mergeMapObject(merged, arguments.get(ConfigParamEnum.JAVACG2_MAIN_CONFIG.getName()));
            existing.setMainConfig(merged);
        }

        if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JAVACG2_LIST_CONFIG.getName()) != null) {
            Map<String, List<String>> merged = existing.getListConfig() != null ?
                    new HashMap<>(existing.getListConfig()) : new HashMap<>();
            SaveConfigToolHelper.mergeMapList(merged, arguments.get(ConfigParamEnum.JAVACG2_LIST_CONFIG.getName()));
            existing.setListConfig(merged);
        }

        if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JAVACG2_SET_CONFIG.getName()) != null) {
            Map<String, List<String>> merged = existing.getSetConfig() != null ?
                    new HashMap<>(existing.getSetConfig()) : new HashMap<>();
            SaveConfigToolHelper.mergeMapList(merged, arguments.get(ConfigParamEnum.JAVACG2_SET_CONFIG.getName()));
            existing.setSetConfig(merged);
        }

        if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JAVACG2_EL_CONFIG.getName()) != null) {
            Map<String, Object> merged = existing.getElConfig() != null ?
                    new HashMap<>(existing.getElConfig()) : new HashMap<>();
            SaveConfigToolHelper.mergeMapObject(merged, arguments.get(ConfigParamEnum.JAVACG2_EL_CONFIG.getName()));
            existing.setElConfig(merged);
        }

        return existing;
    }

    public static JACGConfigDTO mergeJACGConfig(JACGConfigDTO existing, JsonNode arguments) {
        if (existing == null) {
            existing = new JACGConfigDTO();
        }

        if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_MAIN_CONFIG.getName()) != null) {
            Map<String, Object> merged = existing.getMainConfig() != null ?
                    new HashMap<>(existing.getMainConfig()) : new HashMap<>();
            SaveConfigToolHelper.mergeMapObject(merged, arguments.get(ConfigParamEnum.JACG_MAIN_CONFIG.getName()));
            existing.setMainConfig(merged);
        }

        if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_DB_CONFIG.getName()) != null) {
            Map<String, Object> merged = existing.getDbConfig() != null ?
                    new HashMap<>(existing.getDbConfig()) : new HashMap<>();
            SaveConfigToolHelper.mergeMapObject(merged, arguments.get(ConfigParamEnum.JACG_DB_CONFIG.getName()));
            existing.setDbConfig(merged);
        }

        if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_COMPAT_CONFIG.getName()) != null) {
            Map<String, Object> merged = existing.getCompatConfig() != null ?
                    new HashMap<>(existing.getCompatConfig()) : new HashMap<>();
            SaveConfigToolHelper.mergeMapObject(merged, arguments.get(ConfigParamEnum.JACG_COMPAT_CONFIG.getName()));
            existing.setCompatConfig(merged);
        }

        if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_LIST_CONFIG.getName()) != null) {
            Map<String, List<String>> merged = existing.getListConfig() != null ?
                    new HashMap<>(existing.getListConfig()) : new HashMap<>();
            SaveConfigToolHelper.mergeMapList(merged, arguments.get(ConfigParamEnum.JACG_LIST_CONFIG.getName()));
            existing.setListConfig(merged);
        }

        if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_SET_CONFIG.getName()) != null) {
            Map<String, List<String>> merged = existing.getSetConfig() != null ?
                    new HashMap<>(existing.getSetConfig()) : new HashMap<>();
            SaveConfigToolHelper.mergeMapList(merged, arguments.get(ConfigParamEnum.JACG_SET_CONFIG.getName()));
            existing.setSetConfig(merged);
        }

        if (McpToolHelper.getRawNode(arguments, ConfigParamEnum.JACG_EL_CONFIG.getName()) != null) {
            Map<String, Object> merged = existing.getElConfig() != null ?
                    new HashMap<>(existing.getElConfig()) : new HashMap<>();
            SaveConfigToolHelper.mergeMapObject(merged, arguments.get(ConfigParamEnum.JACG_EL_CONFIG.getName()));
            existing.setElConfig(merged);
        }

        return existing;
    }
}
