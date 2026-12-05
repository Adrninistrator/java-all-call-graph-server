package com.github.adrninistrator.jacgserver.mcp.tool;

import com.adrninistrator.jacg.conf.enums.ConfigCompatKeyEnum;
import com.adrninistrator.jacg.conf.enums.ConfigDbKeyEnum;
import com.adrninistrator.jacg.conf.enums.ConfigKeyEnum;
import com.adrninistrator.jacg.conf.enums.OtherConfigFileUseListEnum;
import com.adrninistrator.jacg.conf.enums.OtherConfigFileUseSetEnum;
import com.adrninistrator.jacg.el.enums.ElConfigEnum;
import com.adrninistrator.javacg2.conf.enums.JavaCG2ConfigKeyEnum;
import com.adrninistrator.javacg2.conf.enums.JavaCG2OtherConfigFileUseListEnum;
import com.adrninistrator.javacg2.conf.enums.JavaCG2OtherConfigFileUseSetEnum;
import com.adrninistrator.javacg2.conf.enums.interfaces.MainConfigInterface;
import com.adrninistrator.javacg2.el.enums.JavaCG2ElConfigEnum;
import com.fasterxml.jackson.databind.JsonNode;
import com.github.adrninistrator.jacgserver.enums.ConfigParamEnum;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 配置保存工具的共享方法
 * 提取自 SaveProjectConfigTool 和 SaveTemplateConfigTool 的公共逻辑
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public final class SaveConfigToolHelper {

    private SaveConfigToolHelper() {
    }

    // === 枚举字段名合法值集合 ===

    /** JavaCG2主配置枚举字段名 */
    private static final Set<String> JAVACG2_MAIN_CONFIG_KEYS = enumNames(JavaCG2ConfigKeyEnum.values());
    /** JavaCG2 List配置枚举字段名 */
    private static final Set<String> JAVACG2_LIST_CONFIG_KEYS = enumNames(JavaCG2OtherConfigFileUseListEnum.values());
    /** JavaCG2 Set配置枚举字段名 */
    private static final Set<String> JAVACG2_SET_CONFIG_KEYS = enumNames(JavaCG2OtherConfigFileUseSetEnum.values());
    /** JavaCG2 EL配置枚举字段名（排除示例项） */
    private static final Set<String> JAVACG2_EL_CONFIG_KEYS = enumNamesExcluding(JavaCG2ElConfigEnum.values(), "ECE_EXAMPLE");

    /** JACG主配置枚举字段名（含兼容性检查配置，兼容旧调用方把 compat.* 放在 jacgMainConfig 中） */
    private static final Set<String> JACG_MAIN_CONFIG_KEYS = unionEnumNames(
            ConfigKeyEnum.values(), ConfigCompatKeyEnum.values());
    /** JACG数据库配置枚举字段名 */
    private static final Set<String> JACG_DB_CONFIG_KEYS = enumNames(ConfigDbKeyEnum.values());
    /** JACG兼容性检查配置枚举字段名（独立文件 compat.properties） */
    private static final Set<String> JACG_COMPAT_CONFIG_KEYS = enumNames(ConfigCompatKeyEnum.values());
    /** JACG List配置枚举字段名 */
    private static final Set<String> JACG_LIST_CONFIG_KEYS = enumNames(OtherConfigFileUseListEnum.values());
    /** JACG Set配置枚举字段名 */
    private static final Set<String> JACG_SET_CONFIG_KEYS = enumNames(OtherConfigFileUseSetEnum.values());
    /** JACG EL配置枚举字段名（排除示例项） */
    private static final Set<String> JACG_EL_CONFIG_KEYS = enumNamesExcluding(ElConfigEnum.values(), "ECE_EXAMPLE");

    /**
     * 获取枚举常量名集合
     */
    private static Set<String> enumNames(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).collect(Collectors.toSet());
    }

    /**
     * 合并多个枚举常量名集合
     */
    private static Set<String> unionEnumNames(Enum<?>[]... valuesArray) {
        Set<String> result = new HashSet<>();
        for (Enum<?>[] values : valuesArray) {
            result.addAll(enumNames(values));
        }
        return result;
    }

    /**
     * 获取枚举常量名集合，排除指定名称
     */
    private static Set<String> enumNamesExcluding(Enum<?>[] values, String... excludeNames) {
        Set<String> excludeSet = Arrays.stream(excludeNames).collect(Collectors.toSet());
        return Arrays.stream(values)
                .map(Enum::name)
                .filter(name -> !excludeSet.contains(name))
                .collect(Collectors.toSet());
    }

    /**
     * 校验项目配置中的枚举字段名
     *
     * @param arguments MCP工具参数
     * @return 未识别的枚举字段名列表，为空表示全部合法
     */
    public static List<String> validateProjectConfigEnumKeys(JsonNode arguments) {
        List<String> unrecognized = new ArrayList<>();
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JAVACG2_MAIN_CONFIG, JAVACG2_MAIN_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JAVACG2_LIST_CONFIG, JAVACG2_LIST_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JAVACG2_SET_CONFIG, JAVACG2_SET_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JAVACG2_EL_CONFIG, JAVACG2_EL_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JACG_MAIN_CONFIG, JACG_MAIN_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JACG_DB_CONFIG, JACG_DB_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JACG_COMPAT_CONFIG, JACG_COMPAT_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JACG_LIST_CONFIG, JACG_LIST_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JACG_SET_CONFIG, JACG_SET_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JACG_EL_CONFIG, JACG_EL_CONFIG_KEYS, unrecognized);
        return unrecognized;
    }

    /**
     * 校验模板配置中的枚举字段名
     * 模板只涉及JACG配置，不涉及JavaCG2配置
     *
     * @param arguments MCP工具参数
     * @return 未识别的枚举字段名列表，为空表示全部合法
     */
    public static List<String> validateTemplateConfigEnumKeys(JsonNode arguments) {
        List<String> unrecognized = new ArrayList<>();
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JACG_MAIN_CONFIG, JACG_MAIN_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JACG_DB_CONFIG, JACG_DB_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JACG_COMPAT_CONFIG, JACG_COMPAT_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JACG_LIST_CONFIG, JACG_LIST_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JACG_SET_CONFIG, JACG_SET_CONFIG_KEYS, unrecognized);
        validateConfigCategoryKeys(arguments, ConfigParamEnum.JACG_EL_CONFIG, JACG_EL_CONFIG_KEYS, unrecognized);
        return unrecognized;
    }

    /**
     * 校验单个配置类别中的枚举字段名
     */
    private static void validateConfigCategoryKeys(JsonNode arguments, ConfigParamEnum configParam,
                                                    Set<String> validKeys, List<String> unrecognized) {
        String paramName = configParam.getName();
        JsonNode configNode = McpToolHelper.getRawNode(arguments, paramName);
        if (configNode == null) {
            return;
        }
        Iterator<String> fieldNames = configNode.fieldNames();
        while (fieldNames.hasNext()) {
            String key = fieldNames.next();
            if (!validKeys.contains(key)) {
                unrecognized.add(paramName + "." + key);
            }
        }
    }

    /**
     * 合并Map类型配置（mainConfig/dbConfig/elConfig）
     * JSON null值不处理该配置项（不支持通过指定value为null来删除配置项）
     */
    public static void mergeMapObject(java.util.Map<String, Object> target, JsonNode source) {
        Iterator<String> fieldNames = source.fieldNames();
        while (fieldNames.hasNext()) {
            String key = fieldNames.next();
            JsonNode value = source.get(key);
            if (value.isNull()) {
                // JSON null值不处理该配置项（不支持通过指定value为null来删除配置项）
                continue;
            } else if (value.isTextual()) {
                target.put(key, value.asText());
            } else if (value.isBoolean()) {
                target.put(key, value.asBoolean());
            } else if (value.isInt()) {
                target.put(key, value.asInt());
            } else if (value.isLong()) {
                target.put(key, value.asLong());
            } else if (value.isDouble()) {
                target.put(key, value.asDouble());
            } else {
                target.put(key, value.asText());
            }
        }
    }

    /**
     * 合并List类型配置（listConfig/setConfig）
     */
    public static void mergeMapList(java.util.Map<String, List<String>> target, JsonNode source) {
        Iterator<String> fieldNames = source.fieldNames();
        while (fieldNames.hasNext()) {
            String key = fieldNames.next();
            JsonNode array = source.get(key);
            if (array.isArray()) {
                List<String> list = new ArrayList<>();
                for (JsonNode item : array) {
                    list.add(item.asText());
                }
                target.put(key, list);
            }
        }
    }

    /**
     * 查找未识别的参数名
     */
    public static List<String> findUnrecognizedParams(JsonNode arguments, Set<String> knownParams) {
        List<String> unrecognized = new ArrayList<>();
        Iterator<String> fieldNames = arguments.fieldNames();
        while (fieldNames.hasNext()) {
            String fieldName = fieldNames.next();
            if (!knownParams.contains(fieldName)) {
                unrecognized.add(fieldName);
            }
        }
        return unrecognized;
    }

    // === 主配置值类型/范围前置校验 ===

    /**
     * 校验主配置值的类型与范围（须在枚举字段名校验通过后调用，键合法性已有保证）。
     * <p>
     * 区分"类型错误"与"范围越界"，比依赖库统一的"int类型参数值非法"文案更精确（库逻辑：
     * Integer 键仅查全数字 isNumStr、Boolean 键仅接受 true/false 忽略大小写，本方法与之对齐并补充
     * int 上限检查，避免"保存成功但执行时 Integer.parseInt 失败"）。
     * <p>
     * 数值/布尔以字符串形式兼容（配置文件为文本格式，"10"、"true" 合法），与库行为一致；
     * JSON null 值跳过（merge 语义为不处理该配置项）。
     *
     * @param arguments       MCP 工具参数
     * @param includeJavacg2  是否校验 javacg2MainConfig 与 jacgDbConfig（项目配置 true；模板配置 false，
     *                        模板的 db 配置在工具层单独拒绝）
     * @return 错误信息列表，为空表示全部合法
     */
    public static List<String> validateMainConfigValues(JsonNode arguments, boolean includeJavacg2) {
        List<String> errors = new ArrayList<>();
        if (includeJavacg2) {
            validateMainConfigCategory(arguments, ConfigParamEnum.JAVACG2_MAIN_CONFIG, JavaCG2ConfigKeyEnum.class, errors);
            validateMainConfigCategory(arguments, ConfigParamEnum.JACG_DB_CONFIG, ConfigDbKeyEnum.class, errors);
        }
        validateMainConfigCategory(arguments, ConfigParamEnum.JACG_MAIN_CONFIG, ConfigKeyEnum.class, errors);
        validateMainConfigCategory(arguments, ConfigParamEnum.JACG_COMPAT_CONFIG, ConfigCompatKeyEnum.class, errors);
        return errors;
    }

    /**
     * 校验单个主配置类别的值
     */
    private static <E extends Enum<E> & MainConfigInterface> void validateMainConfigCategory(
            JsonNode arguments, ConfigParamEnum configParam, Class<E> enumClass, List<String> errors) {
        JsonNode configNode = McpToolHelper.getRawNode(arguments, configParam.getName());
        if (configNode == null || !configNode.isObject()) {
            return;
        }
        Iterator<String> fieldNames = configNode.fieldNames();
        while (fieldNames.hasNext()) {
            String key = fieldNames.next();
            E configEnum;
            try {
                configEnum = Enum.valueOf(enumClass, key);
            } catch (IllegalArgumentException e) {
                // jacgMainConfig 允许携带 compat.* 键（兼容旧调用方），按兼容性检查枚举校验值类型
                if (configParam == ConfigParamEnum.JACG_MAIN_CONFIG) {
                    try {
                        validateMainConfigValue(key, ConfigCompatKeyEnum.valueOf(key), configNode.get(key), errors);
                    } catch (IllegalArgumentException ignored) {
                        // 键合法性由 validateProjectConfigEnumKeys/validateTemplateConfigEnumKeys 前置拦截，理论不可达；防御跳过
                    }
                }
                continue;
            }
            validateMainConfigValue(key, configEnum, configNode.get(key), errors);
        }
    }

    /**
     * 校验单个主配置值的类型/范围
     */
    private static void validateMainConfigValue(String key, MainConfigInterface configEnum, JsonNode value, List<String> errors) {
        if (value == null || value.isNull()) {
            // JSON null 不处理该配置项（merge 语义），与 mergeMapObject 一致
            return;
        }
        if (!value.isValueNode()) {
            errors.add("配置值类型错误: " + key + " 不接受对象/数组值");
            return;
        }
        Class<?> type = configEnum.getType();
        // 不 trim：库的 isNumStr/equalsAnyIgnoreCase 按原始串校验，带空格的值在库侧同样被拒，
        // 此处与库保持一致（前置拦截时报"类型错误"更精确，但放行标准不能比库宽松）
        String text = value.asText();
        if (Integer.class.equals(type)) {
            validateIntegerValue(key, text, errors);
        } else if (Boolean.class.equals(type)) {
            if (!"true".equalsIgnoreCase(text) && !"false".equalsIgnoreCase(text)) {
                errors.add("配置值类型错误: " + key + " 应为布尔值 true/false（当前值: " + text + "）");
            }
        }
        // String 类型任意值均可（库不校验）
    }

    /**
     * 校验 Integer 类型配置值：全数字为合法（与库 isNumStr 对齐）；
     * 带负号判范围越界（库同样拒绝但文案归为"类型非法"，此处区分为范围问题）；
     * 超过 int 上限判范围越界（库接受保存但执行时 parseInt 失败，前置拦截）。
     */
    private static void validateIntegerValue(String key, String text, List<String> errors) {
        if (text.matches("-\\d+")) {
            errors.add("配置值超出范围: " + key + " 不允许负值（当前值: " + text + "）");
            return;
        }
        if (!text.matches("\\d+")) {
            errors.add("配置值类型错误: " + key + " 应为整数（当前值: " + text + "）");
            return;
        }
        try {
            long num = Long.parseLong(text);
            if (num > Integer.MAX_VALUE) {
                errors.add("配置值超出范围: " + key + " 超过int上限 " + Integer.MAX_VALUE + "（当前值: " + text + "）");
            }
        } catch (NumberFormatException e) {
            errors.add("配置值超出范围: " + key + " 超过int上限 " + Integer.MAX_VALUE + "（当前值: " + text + "）");
        }
    }
}
