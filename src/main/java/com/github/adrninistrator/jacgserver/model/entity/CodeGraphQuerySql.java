package com.github.adrninistrator.jacgserver.model.entity;

import java.io.Serializable;
import java.util.Date;

/**
 * 代码图谱查询SQL记录实体类（H2数据库持久化）
 * 记录查询场景及对应的SQL语句（参数以?形式表示），供AI查询复用
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public class CodeGraphQuerySql implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID（自增）
     */
    private Long id;

    /**
     * 查询场景描述
     */
    private String scenario;

    /**
     * SQL语句（参数以?形式表示）
     */
    private String sqlStatement;

    /**
     * 备注说明
     */
    private String remark;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getScenario() {
        return scenario;
    }

    public void setScenario(String scenario) {
        this.scenario = scenario;
    }

    public String getSqlStatement() {
        return sqlStatement;
    }

    public void setSqlStatement(String sqlStatement) {
        this.sqlStatement = sqlStatement;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }

    public Date getCreateTime() {
        return createTime;
    }

    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    public Date getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(Date updateTime) {
        this.updateTime = updateTime;
    }
}
