package com.github.adrninistrator.jacgserver.mcp;

import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MCP Tool 定义
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public class McpToolDefinition {

    private final String name;
    private final String description;
    private final String category;
    private final Map<String, PropertyDef> properties = new LinkedHashMap<>();
    private final List<String> required = new ArrayList<>();

    public McpToolDefinition(String name, String description) {
        this.name = name;
        this.description = description;
        this.category = null;
    }

    /**
     * 使用 McpToolEnum 枚举创建 MCP Tool 定义
     *
     * @param toolEnum    MCP工具枚举
     * @param description 工具描述
     */
    public McpToolDefinition(McpToolEnum toolEnum, String description) {
        this.name = toolEnum.getName();
        this.description = description;
        this.category = toolEnum.getCategory();
    }

    /**
     * 添加属性定义
     *
     * @param name        属性名
     * @param type        属性类型（string、integer、boolean、array 等）
     * @param description 属性描述
     * @param required    是否必填
     * @return 当前定义对象
     */
    public McpToolDefinition addProperty(String name, String type, String description, boolean required) {
        this.properties.put(name, new PropertyDef(type, description, null));
        if (required) {
            this.required.add(name);
        }
        return this;
    }

    /**
     * 添加属性定义，参数名引 {@link McpParamEnum}，与取参处同源，淘汰字面量参数名。
     *
     * @param param       参数名枚举
     * @param type        属性类型（string、integer、boolean、array 等）
     * @param description 属性描述
     * @param required    是否必填
     * @return 当前定义对象
     */
    public McpToolDefinition addProperty(McpParamEnum param, String type, String description, boolean required) {
        return addProperty(param.getName(), type, description, required);
    }

    /**
     * 添加数组类型属性定义，自动设置 items 字段
     *
     * @param name        属性名
     * @param itemType    数组元素类型（如 "string"、"integer"）
     * @param description 属性描述
     * @param required    是否必填
     * @return 当前定义对象
     */
    public McpToolDefinition addArrayProperty(String name, String itemType, String description, boolean required) {
        this.properties.put(name, new PropertyDef("array", description, itemType));
        if (required) {
            this.required.add(name);
        }
        return this;
    }

    /**
     * 添加数组类型属性定义，参数名引 {@link McpParamEnum}，与取参处同源，淘汰字面量参数名。
     *
     * @param param       参数名枚举
     * @param itemType    数组元素类型（如 "string"、"integer"）
     * @param description 属性描述
     * @param required    是否必填
     * @return 当前定义对象
     */
    public McpToolDefinition addArrayProperty(McpParamEnum param, String itemType, String description, boolean required) {
        return addArrayProperty(param.getName(), itemType, description, required);
    }

    /**
     * 添加对象类型属性定义（用于合并多个相关参数）
     *
     * @param name        属性名
     * @param description 属性描述
     * @param required    是否必填
     * @param objectSchema 对象内部属性定义
     * @return 当前定义对象
     */
    public McpToolDefinition addObjectProperty(String name, String description, boolean required,
                                               McpToolDefinition objectSchema) {
        this.properties.put(name, new PropertyDef("object", description, null, objectSchema));
        if (required) {
            this.required.add(name);
        }
        return this;
    }

    public McpToolDefinition addObjectProperty(McpParamEnum param, String description, boolean required,
                                               McpToolDefinition objectSchema) {
        return addObjectProperty(param.getName(), description, required, objectSchema);
    }

    public Map<String, Object> toJsonSchema() {
        Map<String, Object> schema = new HashMap<>();
        schema.put("type", "object");

        Map<String, Object> props = new HashMap<>();
        for (Map.Entry<String, PropertyDef> entry : properties.entrySet()) {
            Map<String, Object> prop = new HashMap<>();
            PropertyDef propertyDef = entry.getValue();
            prop.put("type", propertyDef.type);
            prop.put("description", propertyDef.description);
            // 对 array 类型添加 items 字段，符合 JSON Schema 规范
            if ("array".equals(propertyDef.type) && propertyDef.itemType != null) {
                Map<String, Object> items = new HashMap<>();
                items.put("type", propertyDef.itemType);
                prop.put("items", items);
            }
            // 对 object 类型递归输出内部 properties/required
            if ("object".equals(propertyDef.type) && propertyDef.objectSchema != null) {
                Map<String, Object> nested = propertyDef.objectSchema.toJsonSchema();
                prop.putAll(nested);
            }
            props.put(entry.getKey(), prop);
        }
        schema.put("properties", props);

        if (!required.isEmpty()) {
            schema.put("required", new ArrayList<>(required));
        }

        return schema;
    }

    /**
     * 生成参数定义列表（供Web页面MCP服务信息展示使用）
     *
     * @return 参数列表，每个元素包含 name/type/itemType/description/required 字段
     */
    public List<Map<String, Object>> toParameterList() {
        List<Map<String, Object>> parameterList = new ArrayList<>();
        for (Map.Entry<String, PropertyDef> entry : properties.entrySet()) {
            PropertyDef propertyDef = entry.getValue();
            Map<String, Object> parameter = new LinkedHashMap<>();
            parameter.put("name", entry.getKey());
            parameter.put("type", propertyDef.type);
            parameter.put("itemType", propertyDef.itemType);
            parameter.put("description", propertyDef.description);
            parameter.put("required", required.contains(entry.getKey()));
            if (propertyDef.objectSchema != null) {
                parameter.put("objectProperties", propertyDef.objectSchema.toParameterList());
            }
            parameterList.add(parameter);
        }
        return parameterList;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getCategory() {
        return category;
    }

    private static class PropertyDef {
        final String type;
        final String description;
        /** 数组元素类型，仅 type=array 时使用 */
        final String itemType;
        /** 对象内部属性，仅 type=object 时使用 */
        final McpToolDefinition objectSchema;

        PropertyDef(String type, String description, String itemType) {
            this(type, description, itemType, null);
        }

        PropertyDef(String type, String description, String itemType, McpToolDefinition objectSchema) {
            this.type = type;
            this.description = description;
            this.itemType = itemType;
            this.objectSchema = objectSchema;
        }
    }
}
