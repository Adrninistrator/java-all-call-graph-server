package com.github.adrninistrator.jacgserver.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;

/**
 * MCP 分页查询请求的统一父类（§十 结论三 请求基类）。
 * <p>
 * 封装 {@code offset}/{@code limit} 的默认值与封顶逻辑，消除各分页工具内联的
 * {@code getLongArg + 三元默认 + 封顶} 样板。子类（各工具自身参数）在其上叠加。
 * <p>
 * 用法：{@code McpPagedQueryRequest paging = McpPagedQueryRequest.parse(arguments, defaultLimit, maxLimit);}
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public class McpPagedQueryRequest {

    private final int offset;
    private final int limit;

    private McpPagedQueryRequest(int offset, int limit) {
        this.offset = offset;
        this.limit = limit;
    }

    /**
     * 从 MCP 参数解析分页参数。
     *
     * @param arguments    MCP 工具参数
     * @param defaultLimit limit 缺省/非正时的默认值（如 1000）
     * @param maxLimit     limit 封顶值；{@code <=0} 表示不封顶（默认不封顶）
     * @return 解析后的分页参数
     */
    public static McpPagedQueryRequest parse(JsonNode arguments, int defaultLimit, int maxLimit) {
        Long offsetArg = McpToolHelper.getLongArg(arguments, McpParamEnum.OFFSET);
        int offset = (offsetArg == null || offsetArg < 0) ? 0 : offsetArg.intValue();
        Long limitArg = McpToolHelper.getLongArg(arguments, McpParamEnum.LIMIT);
        int limit = (limitArg == null || limitArg <= 0) ? defaultLimit : limitArg.intValue();
        if (maxLimit > 0 && limit > maxLimit) {
            limit = maxLimit;
        }
        return new McpPagedQueryRequest(offset, limit);
    }

    public int getOffset() {
        return offset;
    }

    public int getLimit() {
        return limit;
    }
}
