package com.github.adrninistrator.jacgserver.service;

import com.adrninistrator.jacg.compatibility.nodb.CompatNoDbIndex;
import com.adrninistrator.jacg.compatibility.nodb.CompatNoDbQueryIndex;
import com.github.adrninistrator.jacgserver.model.dto.CallerRow;

import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * 无主库方法级检查结果的 MCP 查询服务（2026-11-01）。
 *
 * <p>数据源：无主库方法级检查保留的 javacg2 解析产物 + 兼容模式 JDK 环境库，
 * 首次查询时在内存中构建索引（约 0.7–2GB 堆），按项目缓存；不依赖完整方法级主库。
 *
 * <p>覆盖 query_4callee / query_4caller / query_method / query_unique_class_name；
 * 任意 SQL（query_db_data）仍需紧凑 H2 或查询层，不在本服务范围。
 */
public interface CompatNoDbQueryService {

    /**
     * 项目是否存在可用的无主库解析产物（执行过无主库方法级检查且未被后续检查清理）
     */
    boolean isAvailable(String projectId);

    List<CallerRow> query4Callee(String projectId, String className, String methodName, int offset, int limit);

    long count4Callee(String projectId, String className, String methodName);

    List<CallerRow> query4Caller(String projectId, String className, String methodName, int offset, int limit);

    long count4Caller(String projectId, String className, String methodName);

    /**
     * 查询方法信息（与 MetadataService.queryMethod 的返回字段一致）
     *
     * @param includeNotInJar 是否同时返回不在被解析 jar 中的方法（来自 method_call）
     */
    List<Map<String, Object>> queryMethod(String projectId, String className, String methodName, boolean includeNotInJar);

    /**
     * 方法去重计数（与 MetadataService.countMethod 口径一致）
     */
    long countMethod(String projectId, String className, String methodName, boolean includeNotInJar);

    /**
     * 查询唯一类名（不存在返回 null）
     */
    String queryUniqueClassName(String projectId, String className);

    /**
     * 判断类是否被实际定义（而非仅出现在 class_reference 中）
     */
    boolean isClassDefined(String projectId, String className);

    /**
     * 判断类是否仅出现在 class_reference 中
     */
    boolean isClassReferenced(String projectId, String className);

    /**
     * 方法级向上可达性判定（D10 query_call_chain 的 up 方向）
     * 复用 FocusedReachabilityAnalyzer：框架入口/应用入口/零调用方/深度耗尽
     *
     * @return reachability/endType/endEvidence/path/stopReason/rootMethod
     */
    Map<String, Object> analyzeMethodReachability(String projectId, String className, String methodName, int maxDepth);

    /**
     * 接收检查阶段合并构建完成的索引（检查+查询单次扫描）
     * <p>
     * 索引应已调用 {@link CompatNoDbIndex#slimForQuery()} 释放检查专用数据；指针内容需与磁盘指针文件一致，
     * 使首次查询直接命中缓存。不匹配时下次查询会自动重建。
     */
    void putIndex(String projectId, String pointerContent, File parserDir,
                  CompatNoDbIndex index, CompatNoDbQueryIndex queryIndex);

    /**
     * 查询无主库查询索引状态（Web/MCP 可观测性）
     *
     * @return available/parseDir/parseSizeMb/cached/queryIndexBuilt/checkRunning/instanceId/heap 等
     */
    Map<String, Object> getStatus(String projectId);

    /**
     * 当前生效的无主库查询索引缓存项目数（全局参数，可在页面修改）
     */
    int getMaxCachedProjects();

    /**
     * 释放指定项目的内存索引（项目删除/新检查开始时调用）
     */
    void evict(String projectId);

    /**
     * 释放全部无主库查询索引缓存（内存释放；不影响磁盘结果，后续查询按需重建）
     */
    void evictAll();
}