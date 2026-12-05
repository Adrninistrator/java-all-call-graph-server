package com.github.adrninistrator.jacgserver.model.vo;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * 代码图谱数据库表分页数据视图对象
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public class CodeGraphDataVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 表名
     */
    private String tableName;

    /**
     * 当前页码（从1开始）
     */
    private Integer pageNum;

    /**
     * 每页数量
     */
    private Integer pageSize;

    /**
     * 总行数
     */
    private Long total;

    /**
     * 数据行，每个Map代表一行，key为列名，value为列值
     */
    private List<Map<String, Object>> rows;

    public String getTableName() {
        return tableName;
    }

    public void setTableName(String tableName) {
        this.tableName = tableName;
    }

    public Integer getPageNum() {
        return pageNum;
    }

    public void setPageNum(Integer pageNum) {
        this.pageNum = pageNum;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public void setPageSize(Integer pageSize) {
        this.pageSize = pageSize;
    }

    public Long getTotal() {
        return total;
    }

    public void setTotal(Long total) {
        this.total = total;
    }

    public List<Map<String, Object>> getRows() {
        return rows;
    }

    public void setRows(List<Map<String, Object>> rows) {
        this.rows = rows;
    }
}
