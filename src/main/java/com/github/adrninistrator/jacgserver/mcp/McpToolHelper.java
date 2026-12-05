package com.github.adrninistrator.jacgserver.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;

import java.util.ArrayList;
import java.util.List;

/**
 * MCP Tool 结果工具类
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public final class McpToolHelper {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    private McpToolHelper() {
    }

    /**
     * 创建文本类型的结果
     */
    public static ObjectNode createTextResult(String text) {
        ObjectNode result = objectMapper.createObjectNode();
        ArrayNode content = objectMapper.createArrayNode();
        ObjectNode textContent = objectMapper.createObjectNode();
        textContent.put(McpResultFields.TYPE, "text");
        textContent.put(McpResultFields.TEXT, text);
        content.add(textContent);
        result.set(McpResultFields.CONTENT, content);
        return result;
    }

    /**
     * 创建JSON类型的结果
     * 返回数据使用JSON格式，content中type为text，text为JSON字符串
     */
    public static ObjectNode createJsonResult(ObjectNode jsonData) {
        try {
            String jsonText = objectMapper.writeValueAsString(jsonData);
            return createTextResult(jsonText);
        } catch (Exception e) {
            // JSON序列化失败时，降级为纯文本错误信息
            ObjectNode errorData = objectMapper.createObjectNode();
            errorData.put(McpResultFields.SUCCESS, false);
            errorData.put(McpResultFields.ERROR, "JSON序列化失败: " + e.getMessage());
            try {
                return createTextResult(objectMapper.writeValueAsString(errorData));
            } catch (Exception ex) {
                return createTextResult("{\"success\":false,\"error\":\"JSON序列化失败\"}");
            }
        }
    }

    /**
     * 创建以 DTO 为 data 载荷的 JSON 结果（信封 {success:true, data:&lt;dto&gt;}）。
     * <p>
     * 用于 {@link McpPagedQueryResult} 等结构化载荷：DTO 经 ObjectMapper 序列化（引其
     * {@code @JsonInclude}/@JsonPropertyOrder），再包入信封后文本化，与 {@link #createJsonResult(ObjectNode)} 一致。
     *
     * @param dataDto 作为 data 载荷的 DTO（如 McpPagedQueryResult）
     * @return 文本化 JSON 结果（content.type=text，text 为 JSON 字符串）
     */
    public static ObjectNode createDataJsonResult(Object dataDto) {
        ObjectNode response = objectMapper.createObjectNode();
        response.put(McpResultFields.SUCCESS, true);
        response.set(McpResultFields.DATA, objectMapper.valueToTree(dataDto));
        return createJsonResult(response);
    }

    /**
     * 创建错误结果（JSON格式）
     * 用于系统级/协议级错误的返回，isError=true，MCP客户端会将其视为错误（可能触发重试）。
     * 适用场景：内部异常、未知错误等"重试可能成功"的系统级失败。
     * 注意：确定性输入错误（缺少必填参数、参数值非法等）不在此列——重试同样失败，
     * 应使用 {@link #createOperationFailResult(String)}（isError=false），避免客户端无谓重试。
     */
    public static ObjectNode createErrorResult(String errorMessage) {
        ObjectNode errorData = objectMapper.createObjectNode();
        errorData.put(McpResultFields.SUCCESS, false);
        errorData.put(McpResultFields.ERROR, errorMessage);
        ObjectNode result = createJsonResult(errorData);
        result.put(McpResultFields.IS_ERROR, true);
        return result;
    }

    /**
     * 创建查询失败结果（JSON格式）
     * 用于查询类接口在资源不存在时的返回，isError=false，success=false
     * "查询不到"是查询的正常结果之一，不应视为错误
     */
    public static ObjectNode createQueryFailResult(String message) {
        ObjectNode failData = objectMapper.createObjectNode();
        failData.put(McpResultFields.SUCCESS, false);
        failData.put(McpResultFields.ERROR, message);
        return createJsonResult(failData);
    }

    /**
     * 创建"未找到"结果（JSON格式）
     * 用于查询类接口在资源不存在时的返回，isError=false，success=true，data.found=false
     * "查不到"是查询的正常结果之一，统一为 success:true + found:false + note，便于 AI 按 found 字段判断
     */
    public static ObjectNode createNotFoundResult(String note) {
        ObjectNode data = objectMapper.createObjectNode();
        data.put(McpResultFields.FOUND, false);
        data.put(McpResultFields.NOTE, note);
        ObjectNode response = objectMapper.createObjectNode();
        response.put(McpResultFields.SUCCESS, true);
        response.set(McpResultFields.DATA, data);
        return createJsonResult(response);
    }

    /**
     * 创建操作失败结果（JSON格式）
     * 用于操作类接口在业务逻辑错误时的返回，isError=false，success=false
     * 适用场景：项目不存在、模板不存在、资源已存在、操作执行失败等业务逻辑错误
     * 与查询类接口保持一致，业务逻辑错误不视为工具执行错误
     */
    public static ObjectNode createOperationFailResult(String message) {
        ObjectNode failData = objectMapper.createObjectNode();
        failData.put(McpResultFields.SUCCESS, false);
        failData.put(McpResultFields.ERROR, message);
        return createJsonResult(failData);
    }

    /**
     * 读取字符串参数，在一个方法中完成"存在性 + 非 null + 非空"检查与取值。
     * <p>
     * 参数缺失、为 JSON null、或 trim 后为空串时返回 null；否则返回 trim 后的值。
     * <p>
     * 使用本方法而非直接 {@code arguments.get(name).asText()}，可避免 Jackson 的
     * {@code NullNode.asText()} 返回字面量字符串 "null" 的问题（传入 JSON null 会被当作字符串 "null"）。
     * 调用方据此区分"未提供"(返回 null) 与"已提供"(返回非 null)，再按必填/可选决定处理方式。
     *
     * @param arguments MCP 工具参数
     * @param name      参数名
     * @return trim 后的参数值；参数缺失/null/空串时返回 null
     */
    public static String getStringArg(JsonNode arguments, String name) {
        if (arguments == null || !arguments.has(name) || arguments.get(name).isNull()) {
            return null;
        }
        String value = arguments.get(name).asText("");
        return (value == null || value.trim().isEmpty()) ? null : value.trim();
    }

    /**
     * 读取整数参数，在一个方法中完成"存在性 + 非 null"检查与取值。
     * <p>
     * 参数缺失或为 JSON null 时返回 null；否则返回 {@code asLong()} 的值（非数字节点返回 0）。
     * 调用方需对返回值做业务校验（如主键 ID 需 {@code > 0}）。
     * 避免直接 {@code arguments.get(name).asLong()} 对 NullNode 返回 0 的问题。
     *
     * @param arguments MCP 工具参数
     * @param name      参数名
     * @return 参数值（Long）；参数缺失/null 时返回 null
     */
    public static Long getLongArg(JsonNode arguments, String name) {
        if (arguments == null || !arguments.has(name) || arguments.get(name).isNull()) {
            return null;
        }
        return arguments.get(name).asLong();
    }

    /**
     * 读取布尔参数，在一个方法中完成"存在性 + 非 null"检查与取值。
     * <p>
     * 参数缺失或为 JSON null 时返回 null；否则返回 {@code asBoolean()} 的值。
     * 调用方据此区分"未提供"(返回 null) 与"已提供"，再按默认值决定处理方式。
     *
     * @param arguments MCP 工具参数
     * @param name      参数名
     * @return 参数值（Boolean）；参数缺失/null 时返回 null
     */
    public static Boolean getBooleanArg(JsonNode arguments, String name) {
        if (arguments == null || !arguments.has(name) || arguments.get(name).isNull()) {
            return null;
        }
        return arguments.get(name).asBoolean();
    }

    /**
     * {@link #getStringArg(JsonNode, String)} 的枚举重载，参数名引 {@link McpParamEnum}，与 schema 定义同源。
     */
    public static String getStringArg(JsonNode arguments, McpParamEnum param) {
        return getStringArg(arguments, param.getName());
    }

    /**
     * {@link #getLongArg(JsonNode, String)} 的枚举重载，参数名引 {@link McpParamEnum}，与 schema 定义同源。
     */
    public static Long getLongArg(JsonNode arguments, McpParamEnum param) {
        return getLongArg(arguments, param.getName());
    }

    /**
     * {@link #getBooleanArg(JsonNode, String)} 的枚举重载，参数名引 {@link McpParamEnum}，与 schema 定义同源。
     */
    public static Boolean getBooleanArg(JsonNode arguments, McpParamEnum param) {
        return getBooleanArg(arguments, param.getName());
    }

    /**
     * 读取原始节点（未经转换），在一个方法中完成"存在性 + 非 null"检查。
     * <p>
     * 参数缺失或为 JSON null 时返回 null；否则返回原始 {@link JsonNode}（调用方按 isObject/isTextual 等自行解析）。
     * 替代内联 {@code arguments.has(name) && !arguments.get(name).isNull()} + {@code arguments.get(name)} 模式。
     *
     * @param arguments MCP 工具参数
     * @param name      参数名
     * @return 原始节点；参数缺失/null 时返回 null
     */
    public static JsonNode getRawNode(JsonNode arguments, String name) {
        if (arguments == null || !arguments.has(name) || arguments.get(name).isNull()) {
            return null;
        }
        return arguments.get(name);
    }

    /**
     * {@link #getRawNode(JsonNode, String)} 的枚举重载。
     */
    public static JsonNode getRawNode(JsonNode arguments, McpParamEnum param) {
        return getRawNode(arguments, param.getName());
    }

    /**
     * 读取字符串数组参数。
     * <p>
     * 参数缺失、为 JSON null、或非数组类型时返回 null（调用方据此判"未提供或类型不符"）；
     * 为数组时返回 trim 后非空的文本元素列表（过滤 NullNode，避免 asText() 返回字面量 "null"），数组为空或全空元素时返回空列表。
     *
     * @param arguments MCP 工具参数
     * @param name      参数名
     * @return 字符串列表；缺失/null/非数组时返回 null，空数组返回空列表
     */
    public static List<String> getStringArrayArg(JsonNode arguments, String name) {
        JsonNode node = getRawNode(arguments, name);
        if (node == null || !node.isArray()) {
            return null;
        }
        List<String> list = new ArrayList<>();
        for (JsonNode element : node) {
            String value = element.isTextual() ? element.asText() : null;
            if (value != null && !value.trim().isEmpty()) {
                list.add(value.trim());
            }
        }
        return list;
    }

    /**
     * {@link #getStringArrayArg(JsonNode, String)} 的枚举重载。
     */
    public static List<String> getStringArrayArg(JsonNode arguments, McpParamEnum param) {
        return getStringArrayArg(arguments, param.getName());
    }

    /**
     * 读取整数（Long）数组参数。
     * <p>
     * 参数缺失、为 JSON null、或非数组类型时返回 null；为数组时返回数值元素列表（仅取 isNumber 元素）。
     *
     * @param arguments MCP 工具参数
     * @param name      参数名
     * @return Long 列表；缺失/null/非数组时返回 null，空数组返回空列表
     */
    public static List<Long> getLongArrayArg(JsonNode arguments, String name) {
        JsonNode node = getRawNode(arguments, name);
        if (node == null || !node.isArray()) {
            return null;
        }
        List<Long> list = new ArrayList<>();
        for (JsonNode element : node) {
            if (element.isNumber()) {
                list.add(element.asLong());
            }
        }
        return list;
    }

    /**
     * {@link #getLongArrayArg(JsonNode, String)} 的枚举重载。
     */
    public static List<Long> getLongArrayArg(JsonNode arguments, McpParamEnum param) {
        return getLongArrayArg(arguments, param.getName());
    }

    /**
     * 安全获取异常信息，避免 e.getMessage() 为 null 时回传字面量 "null" 丢失根因。
     * <p>
     * NPE 等异常的 getMessage() 可能为 null，直接传给 createErrorResult/createOperationFailResult
     * 会让 AI 看到 "null" 字符串。本方法在 message 为 null 时回退为异常类简单名（如 "NullPointerException"）。
     *
     * @param e 异常
     * @return 非 null 的异常描述：优先 getMessage()，为 null 时用类简单名
     */
    public static String message(Throwable e) {
        if (e == null) {
            return "unknown error";
        }
        String msg = e.getMessage();
        return (msg != null && !msg.isEmpty()) ? msg : e.getClass().getSimpleName();
    }

    /**
     * 扫描输出目录中的入口未命中标记文件（{@code !not_found.txt}）。
     * <p>
     * 调用链/堆栈生成库对数据库中不存在的入口方法会生成 {@code <入口>@!not_found.txt} 标记文件
     * （文件名即未命中入口），本方法返回这些文件名列表，使 AI 无需自行翻目录即可识别
     * "执行 completed 但入口未命中"的情况。供 query_call_graph_status / query_find_stack_status 共用。
     *
     * @param outputDir 执行输出目录（null 或不存在时返回 null）
     * @return 标记文件名列表（ArrayNode）；无标记文件或目录不可读时返回 null
     */
    public static com.fasterxml.jackson.databind.node.ArrayNode scanNotFoundFiles(String outputDir) {
        if (outputDir == null) {
            return null;
        }
        java.io.File outDirFile = new java.io.File(outputDir);
        java.io.File[] notFoundFiles = outDirFile.listFiles(
                (dir, name) -> name.endsWith(com.github.adrninistrator.jacgserver.constant.Constants.NOT_FOUND_FILE_SUFFIX));
        if (notFoundFiles == null || notFoundFiles.length == 0) {
            return null;
        }
        com.fasterxml.jackson.databind.node.ArrayNode notFoundNode = objectMapper.createArrayNode();
        for (java.io.File f : notFoundFiles) {
            notFoundNode.add(f.getName());
        }
        return notFoundNode;
    }
}
