package com.github.adrninistrator.jacgserver.mcp;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.util.List;

/**
 * MCP 分页查询返回的统一父类（§十 结论三）。
 * <p>
 * 作为 {@code data} 载荷（信封 {@code {success,data}} 仍由 {@link McpToolHelper#createJsonResult} / {@link #createDataJsonResult} 包裹）。
 * 泛型 {@code <T>} 吸收行类型：{@code Map<String,Object>} 或后续的行 DTO（如 CallerRow）。
 * <p>
 * 字段顺序固定为 {@code found,pageCount,totalCount,truncated,note,rows} + 各工具回显字段；
 * {@code @JsonInclude(NON_NULL)} 使未设置的回显字段与空 note 自动省略，保持响应精简。
 * <p>
 * 注：按 §十 结论二目标契约，行列表统一用 {@code rows} 字段（原 query_method/query_callers/query_callees
 * 的 methods/callers/callees 统一为 rows，破坏性 cutover）。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonPropertyOrder({"found", "pageCount", "totalCount", "truncated", "note", "reason", "rows",
        "className", "methodName", "includeNotInJar", "direction", "mode"})
public class McpPagedQueryResult<T> {

    /** 是否有数据（始终出现，正极性） */
    private boolean found;

    /** 本页条数 */
    private int pageCount;

    /** 满足条件的总数 */
    private long totalCount;

    /** 是否还有更多 */
    private boolean truncated;

    /** 咨询性提示（空结果原因等），null 时省略 */
    private String note;

    /** 结构化原因（空结果时）：classNotFound/classReferencedOnly/noCallEdge/classLevelNoMethodCallData/methodNameNotFound */
    private String reason;

    /** 行列表（统一字段名 rows） */
    private List<T> rows;

    // === 各工具回显字段（可选，未设置即 null → 省略） ===

    private String className;
    private String methodName;
    private Boolean includeNotInJar;
    private String direction;
    private String mode;

    public boolean isFound() {
        return found;
    }

    public void setFound(boolean found) {
        this.found = found;
    }

    public int getPageCount() {
        return pageCount;
    }

    public void setPageCount(int pageCount) {
        this.pageCount = pageCount;
    }

    public long getTotalCount() {
        return totalCount;
    }

    public void setTotalCount(long totalCount) {
        this.totalCount = totalCount;
    }

    public boolean isTruncated() {
        return truncated;
    }

    public void setTruncated(boolean truncated) {
        this.truncated = truncated;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public List<T> getRows() {
        return rows;
    }

    public void setRows(List<T> rows) {
        this.rows = rows;
    }

    public String getClassName() {
        return className;
    }

    public void setClassName(String className) {
        this.className = className;
    }

    public String getMethodName() {
        return methodName;
    }

    public void setMethodName(String methodName) {
        this.methodName = methodName;
    }

    public Boolean getIncludeNotInJar() {
        return includeNotInJar;
    }

    public void setIncludeNotInJar(Boolean includeNotInJar) {
        this.includeNotInJar = includeNotInJar;
    }

    public String getDirection() {
        return direction;
    }

    public void setDirection(String direction) {
        this.direction = direction;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }
}
