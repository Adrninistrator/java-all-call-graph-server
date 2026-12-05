package com.github.adrninistrator.jacgserver.mcp.tool;

import com.adrninistrator.jacg.conf.enums.ConfigKeyEnum;
import com.adrninistrator.jacg.conf.enums.OtherConfigFileUseListEnum;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.constant.ConfigCategoryEnum;
import com.github.adrninistrator.jacgserver.constant.Constants;
import com.github.adrninistrator.jacgserver.enums.ConfigSceneEnum;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.exception.BaseException;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.model.dto.JACGConfigDTO;
import com.github.adrninistrator.jacgserver.model.dto.JavaCG2ConfigDTO;
import com.github.adrninistrator.jacgserver.model.entity.TemplateInfoEntity;
import com.github.adrninistrator.jacgserver.model.vo.ConfigDefinitionVO;
import com.github.adrninistrator.jacgserver.model.vo.ConfigItemVO;
import com.github.adrninistrator.jacgserver.model.vo.ElAllowedVariableVO;
import com.github.adrninistrator.jacgserver.model.vo.EnumOptionVO;
import com.github.adrninistrator.jacgserver.model.vo.JACGConfigDefinitionVO;
import com.github.adrninistrator.jacgserver.model.vo.JavaCG2ConfigDefinitionVO;
import com.github.adrninistrator.jacgserver.model.vo.OtherConfigItemVO;
import com.github.adrninistrator.jacgserver.service.ConfigService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import com.github.adrninistrator.jacgserver.service.TemplateService;
import com.github.adrninistrator.jacgserver.util.ConfigReaderUtil;
import com.github.adrninistrator.jacgserver.util.JsonUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 查询配置参数的 MCP Tool
 *
 * AI 可通过此工具查询项目或模板的配置参数定义及当前值。
 * 当指定projectId或templateId时，每个配置参数会同时返回当前值。
 * 配置参数的key使用枚举字段的名称（如ConfigKeyEnum.CKE_APP_NAME）。
 * 返回完整的参数说明，包括完整描述、枚举选项、数值范围等。
 * 返回required（参数值是否不能为空）和editable（是否可编辑）字段。
 * 不返回visible、dependsOn字段。
 * 该接口仅提供MCP服务方式调用，不提供HTTP接口。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class QueryConfigTool implements McpToolHandler {

    @Autowired
    private ConfigService configService;

    @Autowired
    private ProjectService projectService;

    @Autowired
    private TemplateService templateService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    // 默认模板中不允许修改的List配置项
    private static final Set<String> DEFAULT_TEMPLATE_READ_ONLY_LIST_KEYS = new HashSet<>(java.util.Arrays.asList(
            OtherConfigFileUseListEnum.OCFULE_FIND_STACK_KEYWORD_4ER.name(),
            OtherConfigFileUseListEnum.OCFULE_FIND_STACK_KEYWORD_4EE.name()
    ));

    // mainConfig中不允许修改的key（项目与模板均不允许修改，MCP查询时editable=false）
    // CKE_OUTPUT_ROOT_PATH、CKE_OUTPUT_DIR_FLAG、CKE_OUTPUT_DIR_NAME 前端与MCP都允许修改，不在此集合中
    private static final Set<String> MAIN_CONFIG_READ_ONLY_KEYS = new HashSet<>(java.util.Arrays.asList(
            ConfigKeyEnum.CKE_APP_NAME.name(),
            ConfigKeyEnum.CKE_CALL_GRAPH_WRITE_TO_FILE.name(),
            ConfigKeyEnum.CKE_CALL_GRAPH_RETURN_IN_MEMORY.name()
    ));

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.QUERY_CONFIG,
                "查询项目或模板的配置参数定义及当前值（含完整描述、枚举选项、数值范围）。" +
                "指定 projectId/templateId 时同时返回当前值；definitionOnly=true 时仅返回定义、不校验存在性。" +
                "兼容性检查配置（ConfigCompatKeyEnum，compat.*）归入 main 类别返回，通过 fileName=_jacg_config/compat.properties 区分。" +
                "修改配置前先用本工具查看，再 save_project_config/save_template_config（兼容性检查配置用 jacgCompatConfig 参数）。")
                .addProperty(McpParamEnum.SCENE, "string", "配置场景，可选值：project（项目配置，默认）、template（模板配置）", false)
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID。definitionOnly=true时可省略（不校验存在性）；scene=template且definitionOnly=false时必填（用于定位模板目录）；scene=project且definitionOnly=false时必填", false)
                .addProperty(McpParamEnum.TEMPLATE_ID, "string", "模板ID。scene=template且definitionOnly=false时必填（返回该模板当前配置值）；definitionOnly=true或scene=project时可省略", false)
                .addProperty(McpParamEnum.DEFINITION_ONLY, "boolean", "仅返回配置参数定义，不返回当前值（默认false，设为true时不会校验项目/模板是否存在，projectId可传入任意值或不指定）", false)
                .addProperty(McpParamEnum.CONFIG_TYPE, "string", "配置类别过滤，可选值：main（主配置，含兼容性检查配置 ConfigCompatKeyEnum）、db（数据库配置）、list（List配置）、set（Set配置）、el（EL表达式配置），不指定则返回全部。当同时指定configType和configKeys时，先按configType过滤类别，再在结果中按configKeys过滤具体参数（即取交集）", false)
                .addArrayProperty(McpParamEnum.CONFIG_KEYS, "string", "需要查询的配置参数枚举字段名称列表，可跨类别指定（main/db/list/set/el中的key均可混合指定），不指定则查询全部。与configType同时指定时取交集（详见configType说明），如[\"" + ConfigKeyEnum.CKE_APP_NAME.name() + "\", \"" + ConfigKeyEnum.CKE_THREAD_NUM.name() + "\"]", false);
    }

    // scene参数允许的值（引 ConfigSceneEnum，与响应 scene 字段同源）
    private static final Set<String> VALID_SCENE_VALUES = new HashSet<>(java.util.Arrays.asList(
            ConfigSceneEnum.PROJECT.getCode(), ConfigSceneEnum.TEMPLATE.getCode()));
    // configType参数允许的值（引 Constants，淘汰字面量）
    private static final Set<String> VALID_CONFIG_TYPE_VALUES = new HashSet<>(java.util.Arrays.asList(
            Constants.CONFIG_TYPE_MAIN, Constants.CONFIG_TYPE_DB, Constants.CONFIG_TYPE_LIST, Constants.CONFIG_TYPE_SET, Constants.CONFIG_TYPE_EL));

    @Override
    public JsonNode handle(JsonNode arguments) {
        String sceneStr = McpToolHelper.getStringArg(arguments, McpParamEnum.SCENE);
        if (sceneStr == null) {
            sceneStr = ConfigSceneEnum.PROJECT.getCode();
        }

        // scene参数校验
        if (!VALID_SCENE_VALUES.contains(sceneStr.toLowerCase())) {
            return McpToolHelper.createOperationFailResult(McpMessages.SCENE_INVALID);
        }

        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        Boolean definitionOnlyArg = McpToolHelper.getBooleanArg(arguments, McpParamEnum.DEFINITION_ONLY);
        boolean definitionOnly = definitionOnlyArg != null && definitionOnlyArg;

        // definitionOnly=true时projectId可选，其他情况必填
        if (!definitionOnly && (projectId == null || projectId.trim().isEmpty())) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }

        String templateId = McpToolHelper.getStringArg(arguments, McpParamEnum.TEMPLATE_ID);
        String configType = McpToolHelper.getStringArg(arguments, McpParamEnum.CONFIG_TYPE);

        // configType参数校验
        if (configType != null && !VALID_CONFIG_TYPE_VALUES.contains(configType.toLowerCase())) {
            return McpToolHelper.createOperationFailResult(McpMessages.CONFIG_TYPE_INVALID);
        }

        // configKeys 数组参数统一用 helper 取值（缺失/null/非数组视为未指定；空数组或全空元素也为未指定）
        Set<String> configKeys = null;
        List<String> configKeyList = McpToolHelper.getStringArrayArg(arguments, McpParamEnum.CONFIG_KEYS);
        if (configKeyList != null && !configKeyList.isEmpty()) {
            configKeys = new HashSet<>(configKeyList);
        }

        try {
            ConfigSceneEnum scene = ConfigSceneEnum.TEMPLATE.getCode().equalsIgnoreCase(sceneStr)
                    ? ConfigSceneEnum.TEMPLATE : ConfigSceneEnum.PROJECT;

            // 参数校验
            if (templateId != null && !templateId.trim().isEmpty() && scene != ConfigSceneEnum.TEMPLATE) {
                return McpToolHelper.createOperationFailResult(McpMessages.TEMPLATE_ID_ONLY_IN_TEMPLATE);
            }

            // 使用ignoreVisibility=true，MCP接口返回所有配置参数
            ConfigDefinitionVO definitions = configService.getConfigDefinitions(scene, true);

            // 读取当前配置值（definitionOnly=true时跳过）
            JavaCG2ConfigDTO javacg2Config = null;
            JACGConfigDTO jacgConfig = null;
            String configDir = null;

            if (!definitionOnly) {
                if (scene == ConfigSceneEnum.PROJECT) {
                    // 检查项目是否存在
                    if (!projectService.projectExists(projectId)) {
                        return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
                    }
                    configDir = configService.getProjectConfDir() + File.separator + projectId;
                    javacg2Config = ConfigReaderUtil.readJavaCG2Config(configDir);
                    jacgConfig = ConfigReaderUtil.readJACGConfig(configDir);
                } else if (scene == ConfigSceneEnum.TEMPLATE) {
                    // 模板场景下projectId必填
                    if (projectId == null || projectId.trim().isEmpty()) {
                        return McpToolHelper.createOperationFailResult(McpMessages.TEMPLATE_SCENE_PROJECT_ID_REQUIRED);
                    }
                    // templateId必填
                    if (templateId == null || templateId.trim().isEmpty()) {
                        return McpToolHelper.createOperationFailResult(McpMessages.TEMPLATE_SCENE_TEMPLATE_ID_REQUIRED);
                    }
                    // 使用projectId精确查找模板目录
                    String templateDir = configService.findTemplateDir(templateId, projectId);
                    if (templateDir == null) {
                        return McpToolHelper.createOperationFailResult(McpMessages.TEMPLATE_NOT_FOUND + templateId);
                    }
                    configDir = templateDir;
                    jacgConfig = ConfigReaderUtil.readJACGConfig(configDir);
                }
            }

            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.SCENE, scene.getCode());
            data.put(McpResultFields.SCENE_DESC, scene.getDesc());

            if (scene == ConfigSceneEnum.PROJECT && projectId != null) {
                data.put(McpResultFields.PROJECT_ID, projectId);
            }
            if (templateId != null && !templateId.trim().isEmpty()) {
                data.put(McpResultFields.TEMPLATE_ID, templateId);
            }
            if (scene == ConfigSceneEnum.TEMPLATE && projectId != null) {
                data.put(McpResultFields.PROJECT_ID, projectId);
            }

            // 处理JavaCG2配置定义（仅在项目场景下）
            if (scene == ConfigSceneEnum.PROJECT && definitions.getJavacg2() != null) {
                ObjectNode javacg2Node = buildJavaCG2ConfigNode(definitions.getJavacg2(), configKeys, javacg2Config, configType);
                if (javacg2Node != null) {
                    data.set(McpResultFields.JAVACG2, javacg2Node);
                }
            }

            // 处理JACG配置定义
            if (definitions.getJacg() != null) {
                // 检测是否为默认模板（用于标记editable=false）
                boolean isDefaultTemplate = false;
                if (scene == ConfigSceneEnum.TEMPLATE && !definitionOnly && templateId != null && configDir != null) {
                    isDefaultTemplate = checkDefaultTemplate(configDir);
                }
                ObjectNode jacgNode = buildJacgConfigNode(definitions.getJacg(), configKeys, jacgConfig, scene, configType, isDefaultTemplate);
                if (jacgNode != null) {
                    data.set(McpResultFields.JACG, jacgNode);
                }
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

    private ObjectNode buildJavaCG2ConfigNode(JavaCG2ConfigDefinitionVO javacg2, Set<String> configKeys,
                                              JavaCG2ConfigDTO currentConfig, String configType) {
        ObjectNode node = objectMapper.createObjectNode();

        if (configType == null || Constants.CONFIG_TYPE_MAIN.equalsIgnoreCase(configType)) {
            ArrayNode mainConfig = convertConfigItems(javacg2.getMainConfig(), configKeys,
                    currentConfig != null ? currentConfig.getMainConfig() : null, false);
            if (mainConfig != null) {
                node.set(ConfigCategoryEnum.MAIN_CONFIG.getValue(), mainConfig);
            }
        }
        if (configType == null || Constants.CONFIG_TYPE_LIST.equalsIgnoreCase(configType)) {
            ArrayNode listConfig = convertOtherConfigItems(javacg2.getListConfig(), configKeys,
                    currentConfig != null ? currentConfig.getListConfig() : null, ConfigSceneEnum.PROJECT, false);
            if (listConfig != null) {
                node.set(ConfigCategoryEnum.LIST_CONFIG.getValue(), listConfig);
            }
        }
        if (configType == null || Constants.CONFIG_TYPE_SET.equalsIgnoreCase(configType)) {
            ArrayNode setConfig = convertOtherConfigItems(javacg2.getSetConfig(), configKeys,
                    currentConfig != null ? currentConfig.getSetConfig() : null, ConfigSceneEnum.PROJECT, false);
            if (setConfig != null) {
                node.set(ConfigCategoryEnum.SET_CONFIG.getValue(), setConfig);
            }
        }
        if (configType == null || Constants.CONFIG_TYPE_EL.equalsIgnoreCase(configType)) {
            ArrayNode elConfig = convertElConfigItems(javacg2.getElConfig(), configKeys,
                    currentConfig != null ? currentConfig.getElConfig() : null);
            if (elConfig != null) {
                node.set(ConfigCategoryEnum.EL_CONFIG.getValue(), elConfig);
            }
        }
        return node.size() > 0 ? node : null;
    }

    private ObjectNode buildJacgConfigNode(JACGConfigDefinitionVO jacg, Set<String> configKeys,
                                           JACGConfigDTO currentConfig, ConfigSceneEnum scene, String configType,
                                           boolean isDefaultTemplate) {
        ObjectNode node = objectMapper.createObjectNode();

        if (configType == null || Constants.CONFIG_TYPE_MAIN.equalsIgnoreCase(configType)) {
            ArrayNode mainConfig = convertConfigItems(jacg.getMainConfig(), configKeys,
                    currentConfig != null ? currentConfig.getMainConfig() : null, false);
            if (mainConfig != null) {
                node.set(ConfigCategoryEnum.MAIN_CONFIG.getValue(), mainConfig);
            }
        }
        // 模板场景下dbConfig为只读，继承自项目
        if (configType == null || Constants.CONFIG_TYPE_DB.equalsIgnoreCase(configType)) {
            ArrayNode dbConfig = convertConfigItems(jacg.getDbConfig(), configKeys,
                    currentConfig != null ? currentConfig.getDbConfig() : null, scene == ConfigSceneEnum.TEMPLATE);
            if (dbConfig != null) {
                node.set(ConfigCategoryEnum.DB_CONFIG.getValue(), dbConfig);
            }
        }
        if (configType == null || Constants.CONFIG_TYPE_LIST.equalsIgnoreCase(configType)) {
            ArrayNode listConfig = convertOtherConfigItems(jacg.getListConfig(), configKeys,
                    currentConfig != null ? currentConfig.getListConfig() : null, scene, isDefaultTemplate);
            if (listConfig != null) {
                node.set(ConfigCategoryEnum.LIST_CONFIG.getValue(), listConfig);
            }
        }
        if (configType == null || Constants.CONFIG_TYPE_SET.equalsIgnoreCase(configType)) {
            ArrayNode setConfig = convertOtherConfigItems(jacg.getSetConfig(), configKeys,
                    currentConfig != null ? currentConfig.getSetConfig() : null, scene, isDefaultTemplate);
            if (setConfig != null) {
                node.set(ConfigCategoryEnum.SET_CONFIG.getValue(), setConfig);
            }
        }
        // JACG的elConfig仅在configType为el或未指定时返回（configType=main不应包含elConfig）
        if (configType == null || Constants.CONFIG_TYPE_EL.equalsIgnoreCase(configType)) {
            ArrayNode elConfig = convertElConfigItems(jacg.getElConfig(), configKeys,
                    currentConfig != null ? currentConfig.getElConfig() : null);
            if (elConfig != null) {
                node.set(ConfigCategoryEnum.EL_CONFIG.getValue(), elConfig);
            }
        }
        return node.size() > 0 ? node : null;
    }

    /**
     * 转换EL配置项列表为JSON数组，并附带当前值
     * EL配置的currentValue为字符串（非数组），与List/Set配置不同
     * 返回EL表达式允许使用的变量信息，使AI理解当前表达式怎样使用
     *
     * @param items         配置项定义列表
     * @param configKeys    需要过滤的key集合
     * @param currentValues 当前值Map（key为枚举字段名称，value为当前值）
     */
    private ArrayNode convertElConfigItems(List<OtherConfigItemVO> items, Set<String> configKeys, Map<String, Object> currentValues) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        ArrayNode array = objectMapper.createArrayNode();
        for (OtherConfigItemVO item : items) {
            if (configKeys != null && !configKeys.isEmpty() && !configKeys.contains(item.getKey())) {
                continue;
            }
            ObjectNode node = objectMapper.createObjectNode();
            node.put(McpResultFields.KEY, item.getKey());
            node.put(McpResultFields.NAME, item.getName());
            // 返回完整描述
            if (item.getDescription() != null && !item.getDescription().isEmpty()) {
                ArrayNode descArray = objectMapper.createArrayNode();
                for (String desc : item.getDescription()) {
                    descArray.add(desc);
                }
                node.set(McpResultFields.DESCRIPTION, descArray);
            }
            // EL配置项当前均可编辑，与List/Set配置项对齐返回editable字段，避免同类响应schema不一致
            node.put(McpResultFields.EDITABLE, true);
            // 返回EL表达式允许使用的变量信息
            if (item.getElAllowedVariables() != null && !item.getElAllowedVariables().isEmpty()) {
                ArrayNode varsArray = objectMapper.createArrayNode();
                for (ElAllowedVariableVO varVO : item.getElAllowedVariables()) {
                    ObjectNode varNode = objectMapper.createObjectNode();
                    varNode.put(McpResultFields.ENUM_CONSTANT_NAME, varVO.getEnumConstantName());
                    varNode.put(McpResultFields.VARIABLE_NAME, varVO.getVariableName());
                    varNode.put(McpResultFields.TYPE, varVO.getType());
                    varNode.put(McpResultFields.PREFIX_WITH_NUM, varVO.isPrefixWithNum());
                    if (varVO.getDescriptions() != null && !varVO.getDescriptions().isEmpty()) {
                        ArrayNode varDescArray = objectMapper.createArrayNode();
                        for (String desc : varVO.getDescriptions()) {
                            varDescArray.add(desc);
                        }
                        varNode.set(McpResultFields.DESCRIPTIONS, varDescArray);
                    }
                    if (varVO.getValueExamples() != null && !varVO.getValueExamples().isEmpty()) {
                        ArrayNode exampleArray = objectMapper.createArrayNode();
                        for (String example : varVO.getValueExamples()) {
                            exampleArray.add(example);
                        }
                        varNode.set(McpResultFields.VALUE_EXAMPLES, exampleArray);
                    }
                    varsArray.add(varNode);
                }
                node.set(McpResultFields.ALLOWED_VARIABLES, varsArray);
            }
            // EL配置的当前值为字符串
            if (currentValues != null && currentValues.containsKey(item.getKey())) {
                Object value = currentValues.get(item.getKey());
                node.put(McpResultFields.CURRENT_VALUE, value != null ? value.toString() : "");
            }
            array.add(node);
        }
        return array.size() > 0 ? array : null;
    }

    /**
     * 转换ConfigItemVO列表为JSON数组，并附带当前值
     * 返回完整的参数说明，包括完整描述、枚举选项、数值范围
     * 返回required（参数值是否不能为空）和editable（是否可编辑）字段
     * 不返回visible、dependsOn字段
     *
     * @param items        配置项定义列表
     * @param configKeys   需要过滤的key集合
     * @param currentValues 当前值Map（key为枚举字段名称，value为当前值）
     * @param readOnly     是否为只读（模板场景下dbConfig为只读）
     */
    private ArrayNode convertConfigItems(List<ConfigItemVO> items, Set<String> configKeys, Map<String, Object> currentValues, boolean readOnly) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        ArrayNode array = objectMapper.createArrayNode();
        for (ConfigItemVO item : items) {
            if (configKeys != null && !configKeys.isEmpty() && !configKeys.contains(item.getKey())) {
                continue;
            }
            ObjectNode node = objectMapper.createObjectNode();
            node.put(McpResultFields.KEY, item.getKey());
            node.put(McpResultFields.NAME, item.getName());
            node.put(McpResultFields.TYPE, item.getType());
            node.put(McpResultFields.DEFAULT_VALUE, item.getDefaultValue() != null ? item.getDefaultValue() : "");
            // 返回完整描述（所有行）
            if (item.getDescription() != null && !item.getDescription().isEmpty()) {
                ArrayNode descArray = objectMapper.createArrayNode();
                for (String desc : item.getDescription()) {
                    descArray.add(desc);
                }
                node.set(McpResultFields.DESCRIPTION, descArray);
            }
            // 返回枚举选项
            if (item.getEnumOptions() != null && !item.getEnumOptions().isEmpty()) {
                ArrayNode enumArray = objectMapper.createArrayNode();
                for (EnumOptionVO option : item.getEnumOptions()) {
                    ObjectNode optionNode = objectMapper.createObjectNode();
                    optionNode.put(McpResultFields.VALUE, option.getValue());
                    optionNode.put(McpResultFields.DESCRIPTION, option.getDescription());
                    enumArray.add(optionNode);
                }
                node.set(McpResultFields.ENUM_OPTIONS, enumArray);
            }
            // 返回数值范围
            if (item.getMinValue() != null) {
                node.put(McpResultFields.MIN_VALUE, item.getMinValue());
            }
            if (item.getMaxValue() != null) {
                node.put(McpResultFields.MAX_VALUE, item.getMaxValue());
            }
            // 添加当前值
            if (currentValues != null && currentValues.containsKey(item.getKey())) {
                Object value = currentValues.get(item.getKey());
                node.put(McpResultFields.CURRENT_VALUE, value != null ? value.toString() : "");
            }
            // 只读判断：综合 传入的readOnly标志、MAIN_CONFIG_READ_ONLY_KEYS集合、ConfigItemVO.editable 三者
            // 增加 item.getEditable() 判断，使MCP返回与前端ConfigItemVO.editable一致
            boolean isReadOnly = readOnly
                    || MAIN_CONFIG_READ_ONLY_KEYS.contains(item.getKey())
                    || (item.getEditable() != null && !item.getEditable());
            // 必填性（参数值不能为空，基于底层枚举的notBlank属性）
            node.put(McpResultFields.REQUIRED, item.getNotBlank() != null && item.getNotBlank());
            // 可编辑性（不可编辑时为false）
            node.put(McpResultFields.EDITABLE, !isReadOnly);
            array.add(node);
        }
        return array.size() > 0 ? array : null;
    }

    /**
     * 转换OtherConfigItemVO列表为JSON数组，并附带当前值
     * 返回完整的参数说明，包括完整描述
     * 不返回visible字段
     * 返回editable字段（模板场景下不可编辑的配置项、默认模板中指定的List配置项，editable为false）
     *
     * @param items         配置项定义列表
     * @param configKeys    需要过滤的key集合
     * @param currentValues 当前值Map（key为枚举字段名称，value为当前值列表）
     * @param scene         配置场景（模板场景下不可编辑的配置项editable为false）
     */
    private ArrayNode convertOtherConfigItems(List<OtherConfigItemVO> items, Set<String> configKeys, Map<String, List<String>> currentValues, ConfigSceneEnum scene, boolean isDefaultTemplate) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        ArrayNode array = objectMapper.createArrayNode();
        for (OtherConfigItemVO item : items) {
            if (configKeys != null && !configKeys.isEmpty() && !configKeys.contains(item.getKey())) {
                continue;
            }
            ObjectNode node = objectMapper.createObjectNode();
            node.put(McpResultFields.KEY, item.getKey());
            node.put(McpResultFields.NAME, item.getName());
            // 返回完整描述（所有行）
            if (item.getDescription() != null && !item.getDescription().isEmpty()) {
                ArrayNode descArray = objectMapper.createArrayNode();
                for (String desc : item.getDescription()) {
                    descArray.add(desc);
                }
                node.set(McpResultFields.DESCRIPTION, descArray);
            }
            // 可编辑性（合并为单一editable标志，与前端一致，不再返回readOnly避免重复）
            // 模板场景下不可编辑的配置项、默认模板中指定的List配置项，editable为false
            boolean isOtherReadOnly = (scene == ConfigSceneEnum.TEMPLATE && item.getEditable() != null && !item.getEditable())
                    || (isDefaultTemplate && DEFAULT_TEMPLATE_READ_ONLY_LIST_KEYS.contains(item.getKey()));
            node.put(McpResultFields.EDITABLE, !isOtherReadOnly);
            // 添加当前值（List/Set/EL配置的当前值为列表形式）
            if (currentValues != null && currentValues.containsKey(item.getKey())) {
                ArrayNode currentValueArray = objectMapper.createArrayNode();
                for (String val : currentValues.get(item.getKey())) {
                    currentValueArray.add(val);
                }
                node.set(McpResultFields.CURRENT_VALUE, currentValueArray);
            }
            array.add(node);
        }
        return array.size() > 0 ? array : null;
    }

    /**
     * 检查模板是否为默认模板
     *
     * @param templateDir 模板目录路径
     * @return true表示为默认模板
     */
    private boolean checkDefaultTemplate(String templateDir) {
        try {
            File templateInfoFile = new File(templateDir, Constants.TEMPLATE_INFO_FILE);
            if (!templateInfoFile.exists()) {
                return false;
            }
            TemplateInfoEntity infoEntity = JsonUtil.fromFile(templateInfoFile, TemplateInfoEntity.class);
            return infoEntity != null && infoEntity.getDefaultTemplate() != null && infoEntity.getDefaultTemplate();
        } catch (Exception e) {
            return false;
        }
    }
}
