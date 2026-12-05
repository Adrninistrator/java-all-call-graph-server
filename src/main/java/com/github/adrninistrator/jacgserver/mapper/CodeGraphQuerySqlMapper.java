package com.github.adrninistrator.jacgserver.mapper;

import com.github.adrninistrator.jacgserver.model.entity.CodeGraphQuerySql;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 代码图谱查询SQL记录 Mapper 接口（§四：仅保留只读查询，写功能已移除）
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Mapper
public interface CodeGraphQuerySqlMapper {

    /**
     * 根据ID查询代码图谱查询SQL记录
     *
     * @param id 主键ID
     * @return 代码图谱查询SQL记录
     */
    CodeGraphQuerySql selectById(Long id);

    /**
     * 根据场景关键字查询代码图谱查询SQL记录列表（模糊匹配，按更新时间倒序）
     *
     * @param scenarioKeyword 场景关键字（模糊匹配）
     * @return 代码图谱查询SQL记录列表
     */
    List<CodeGraphQuerySql> selectByScenarioKeyword(@Param("scenarioKeyword") String scenarioKeyword);

    /**
     * 查询全部代码图谱查询SQL记录列表（按更新时间倒序）
     *
     * @return 代码图谱查询SQL记录列表
     */
    List<CodeGraphQuerySql> selectAll();

    /**
     * 根据ID列表查询代码图谱查询SQL记录（用于第二步按ID取完整SQL正文）
     *
     * @param ids ID列表
     * @return 代码图谱查询SQL记录列表
     */
    List<CodeGraphQuerySql> selectByIds(@Param("ids") List<Long> ids);
}
