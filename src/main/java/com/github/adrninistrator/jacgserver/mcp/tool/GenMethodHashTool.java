package com.github.adrninistrator.jacgserver.mcp.tool;

import com.adrninistrator.jacg.common.JACGConstants;
import com.adrninistrator.jacg.util.JACGClassMethodUtil;
import com.adrninistrator.javacg2.exceptions.JavaCG2Error;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.config.MethodSeparatorConfig;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 计算方法HASH的 MCP Tool
 *
 * java-all-call-graph 在数据库表记录方法相关信息时，会计算并存储方法HASH（MD5+长度），
 * 以减少直接使用方法查询的数据长度，并便于对方法HASH列建立索引加速查询。
 *
 * AI 可通过此工具根据完整方法与返回类型计算方法HASH。
 * 当数据库表中存在 method_hash 字段（如 jacg_method_call_info_{appName}.caller_method_hash、
 * 各表的 method_hash 列）时，可先用本工具计算目标方法的HASH，
 * 再在 query_db_data 的SQL中以该HASH作为查询条件（method_hash 列已建索引，查询效率高于按完整方法名查询）。
 *
 * 方法HASH计算方式见 java-all-call-graph 依赖库：
 * com.adrninistrator.jacg.util.JACGClassMethodUtil#genMethodHashWithLen
 * com.adrninistrator.jacg.util.JACGUtil#genHashWithLen
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class GenMethodHashTool implements McpToolHandler {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private MethodSeparatorConfig methodSeparatorConfig;

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.GEN_METHOD_HASH,
                "根据完整方法与返回类型计算方法HASH。method_hash 列已建索引，作 query_db_data 查询条件效率高于按方法名查询。" +
                "（高级/兜底工具，通常无需直接调用——query_method 已返回 methodHash）。" +
                "fullMethod/returnType 须与静态分析时格式完全一致，参数格式与示例详见 get_usage_guide。")
                .addProperty(McpParamEnum.FULL_METHOD, "string",
                        "完整方法。必须与静态分析时格式完全一致，否则 HASH 不匹配。" +
                        "格式：完整类名:方法名(参数类型列表)。" +
                        "格式规则：完整类名与方法名之间使用 : 分隔（服务配置了 jacgserver.method.class-method-separator（如 #）时也可使用该分隔符，内部会归一化为 :）；方法参数之间使用 , 分隔（逗号后不能有空格）；" +
                        "类名、方法名、参数类型等均区分大小写；各部分中间不能有空格；必须为含包名的完整方法，不能用简单类名。" +
                        "完整类名含包名，嵌套类/匿名类用 $ 连接；方法名中构造方法用 <init>、静态初始化用 <clinit>；" +
                        "参数类型列表无参写 ()，有参为全限定类型、逗号分隔、无空格。" +
                        "不确定时可先从 jacg_method_info_{appName} 表查询 fullMethod 核对。" +
                        "示例：test.callgraph.annotation.MethodWithAnnotation:test1()、" +
                        "test.callgraph.awt.TestActionListener$1:actionPerformed(java.awt.event.ActionEvent)、" +
                        "com.example.Foo:bar(java.lang.String,int)、" +
                        "test.callgraph.annotation.CallMethodWithAnnotation:<init>()", true)
                .addProperty(McpParamEnum.RETURN_TYPE, "string",
                        "返回类型。必须与静态分析时格式完全一致。" +
                        "类型区分大小写，不能含空格。" +
                        "无返回值（含构造方法）用 void；基本类型用 int/boolean/long/char 等（小写）；" +
                        "对象类型用全限定类名，如 java.lang.String、java.lang.Object；" +
                        "数组在类型后加 []，如 int[]、java.lang.String[]，多维 int[][]；泛型已擦除，如 java.lang.Class。" +
                        "示例：void、int、java.lang.String、int[]、java.lang.String[]、int[][]", true);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        // 获取完整方法
        String fullMethod = McpToolHelper.getStringArg(arguments, McpParamEnum.FULL_METHOD);
        if (fullMethod == null || fullMethod.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.FULL_METHOD_EMPTY);
        }
        // 获取返回类型
        String returnType = McpToolHelper.getStringArg(arguments, McpParamEnum.RETURN_TYPE);
        if (returnType == null || returnType.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.RETURN_TYPE_EMPTY);
        }
        // 校验返回类型不能含内部空格（描述要求"不能含空格"，仅 trim 不能拦截如 "java.lang.String int"）
        if (returnType.contains(" ")) {
            return McpToolHelper.createOperationFailResult(McpMessages.RETURN_TYPE_NO_SPACE);
        }

        // 占位符场景提前识别（与库 JACGClassMethodUtil.genMethodHashWithLen 的占位符判定一致）：
        // fullMethod 同时含 @class_place_holder@ 与 @method_place_holder@ 时库会返空串（不生成 HASH），
        // 但该 fullMethod 类名段无 "." 会被下方格式校验先拒为"格式不合规"，使占位符 note 不可达——提前在此返回明确提示。
        if (fullMethod.contains(JACGConstants.CLASS_PLACE_HOLDER) && fullMethod.contains(JACGConstants.METHOD_PLACE_HOLDER)) {
            return McpToolHelper.createOperationFailResult(McpMessages.METHOD_HASH_PLACEHOLDER_NOTE);
        }
        // 全局配置的类名/方法名分隔符（如 #）归一化为标准 :（放在占位符检查之后，避免与占位符字符冲突）
        fullMethod = methodSeparatorConfig.normalizeFullMethod(fullMethod.trim());

        // G3：校验 fullMethod 格式，避免格式不匹配生成"错误但有效"的 HASH 导致静默无匹配
        if (!isValidFullMethodFormat(fullMethod)) {
            return McpToolHelper.createOperationFailResult(McpMessages.FULL_METHOD_INVALID);
        }

        try {
            String methodHash = JACGClassMethodUtil.genMethodHashWithLen(fullMethod.trim(), returnType.trim());

            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.FULL_METHOD, fullMethod.trim());
            data.put(McpResultFields.RETURN_TYPE, returnType.trim());
            data.put(McpResultFields.METHOD_HASH, methodHash != null ? methodHash : "");

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        } catch (JavaCG2Error e) {
            // returnType 为空等底层错误（理论上前面已拦截，兜底处理）
            return McpToolHelper.createErrorResult(McpMessages.GEN_METHOD_HASH_FAIL + McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpMessages.GEN_METHOD_HASH_FAIL + McpToolHelper.message(e));
        }
    }

    /**
     * G3：校验 fullMethod 格式（完整类名:方法名(参数类型列表)）
     * 各部分无空格、含 : 与 ()、方法名非空。不合规返回 false（由调用方返回可读提示）
     */
    private boolean isValidFullMethodFormat(String fullMethod) {
        int colon = fullMethod.indexOf(':');
        int lp = fullMethod.indexOf('(');
        int rp = fullMethod.lastIndexOf(')');
        if (colon <= 0 || lp <= colon || rp <= lp) {
            return false;
        }
        // 各部分中间不能有空格
        if (fullMethod.indexOf(' ') >= 0) {
            return false;
        }
        // 方法名非空（: 与 ( 之间）
        if (lp - colon <= 1) {
            return false;
        }
        // 类名段（: 前）须含 .（包名），否则生成的 HASH 不会命中任何分析行（静态分析存储含包名全限定名）
        String classSegment = fullMethod.substring(0, colon);
        if (classSegment.indexOf('.') < 0) {
            return false;
        }
        return true;
    }
}
