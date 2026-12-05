package com.github.adrninistrator.jacgserver.model.vo;

import java.io.Serializable;

/**
 * 代码图谱数据库表信息视图对象
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public class CodeGraphTableVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 表名
     */
    private String tableName;

    /**
     * 表注释
     */
    private String comment;

    /**
     * 行数（可选，异步加载时为null）
     */
    private Long rowCount;

    public CodeGraphTableVO() {
    }

    public CodeGraphTableVO(String tableName, String comment) {
        this.tableName = tableName;
        this.comment = comment;
    }

    public String getTableName() {
        return tableName;
    }

    public void setTableName(String tableName) {
        this.tableName = tableName;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public Long getRowCount() {
        return rowCount;
    }

    public void setRowCount(Long rowCount) {
        this.rowCount = rowCount;
    }
}
