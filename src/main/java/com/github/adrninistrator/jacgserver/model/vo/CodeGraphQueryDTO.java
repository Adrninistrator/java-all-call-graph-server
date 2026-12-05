package com.github.adrninistrator.jacgserver.model.vo;

import java.io.Serializable;
import java.util.Map;

/**
 * 代码图谱自定义查询请求 DTO
 * 与 MCP 工具 query_db_data 的参数格式一致
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public class CodeGraphQueryDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * SQL查询语句，仅允许SELECT语句，参数使用"?"指定
     */
    private String sql;

    /**
     * 查询参数，key为参数下标（从0开始），value为参数值；可为null
     */
    private Map<String, Object> params;

    /**
     * 每页数量（可选），当SQL未指定LIMIT时自动添加LIMIT使用此值，默认20，上限100
     */
    private Integer pageSize;

    public String getSql() {
        return sql;
    }

    public void setSql(String sql) {
        this.sql = sql;
    }

    public Map<String, Object> getParams() {
        return params;
    }

    public void setParams(Map<String, Object> params) {
        this.params = params;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public void setPageSize(Integer pageSize) {
        this.pageSize = pageSize;
    }
}
