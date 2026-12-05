package com.github.adrninistrator.jacgserver.service;

import com.adrninistrator.jacg.dto.db.SqlInfo;
import com.adrninistrator.jacg.dto.db.TableColumnInfo;
import com.adrninistrator.jacg.dto.db.TableStructureInfo;
import com.github.adrninistrator.jacgserver.model.dto.CallerRow;

import java.util.List;
import java.util.Map;

/**
 * 元数据查询服务接口
 * 提供数据库元数据查询功能，包括表名、建表语句、SQL查询等
 * <p>
 * 2026-10-18：查询方法增加 {@code methodLevelDb} 参数（projectId之后），支持查询项目的两套H2库：
 * <ul>
 *   <li>{@code false}（默认）：类级库——项目配置 db.h2.file.path 指向的库（兼容性检查类级结果库或静态分析库）</li>
 *   <li>{@code true}：方法级结果——兼容性检查 methodLevelCheck=true 执行后产生：
 *       默认“无主库”模式使用内存索引（解析产物 + CompatNoDbQueryService，支持 query_4callee/4caller/query_method/unique，
 *       不支持任意SQL）；完整主库模式（compat.nodb.mode=db）为
 *       {@code project_conf/<projectId>/h2db/jacg_method_level}（含 method_call 等方法/字段表，表名固定 jacg_ 前缀无项目后缀）。
 *       两者都不存在时抛出 IllegalArgumentException 提示先执行方法级检查。
 *       预置SQL的 {appName} 占位符在方法级库下替换为空（表名无后缀），语义自动正确</li>
 * </ul>
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public interface MetadataService {

    /**
     * 获得指定项目的全部数据库表名及注释
     *
     * @param projectId 项目ID
     * @return key: 表名, value: 表注释
     */
    Map<String, String> getTableNameAndCommentMap(String projectId, boolean methodLevelDb);

    /**
     * 判断指定表是否存在
     * 委托库 DbOperator.checkTableExists（直查 INFORMATION_SCHEMA.TABLES），不依赖表注释值，
     * 避免"表存在但注释为 null"被误判为不存在。用于单表查询的存在性判定。
     *
     * @param projectId 项目ID
     * @param tableName 表名
     * @return true=表存在
     */
    boolean tableExists(String projectId, boolean methodLevelDb, String tableName);

    /**
     * 获取表的关键字（逻辑名，如 method_call），来自 DbTableInfoEnum.tableNameKeyword
     * 用于让 AI 理解 jacg_<keyword>_<appName> 命名约定（U6）
     *
     * @param projectId 项目ID
     * @param tableName 真实表名
     * @return 关键字；未匹配 DbTableInfoEnum 返回 null
     */
    String getTableKeyword(String projectId, boolean methodLevelDb, String tableName);

    /**
     * 获取表的额外描述（该表存储的数据及作用），来自 DbTableInfoEnum.extraDesc
     *
     * @param projectId 项目ID
     * @param tableName 真实表名
     * @return 额外描述；未匹配返回空串
     */
    String getTableExtraDesc(String projectId, boolean methodLevelDb, String tableName);

    /**
     * 获得指定表的建表语句
     *
     * @param projectId 项目ID
     * @param tableName 表名
     * @return 建表语句，若表不存在返回null
     */
    String getCreateTableSql(String projectId, boolean methodLevelDb, String tableName);

    /**
     * 获得全部表的建表语句
     *
     * @param projectId 项目ID
     * @return key: 表名, value: 建表语句
     */
    Map<String, String> getAllCreateTableSqlMap(String projectId);

    /**
     * 获得指定表的结构化信息（字段 + 索引 + 建表语句，按需返回）
     * 直接委托 DbOperWrapper.queryTableStructureInfo，适配 H2/MySQL/PostgreSQL
     *
     * @param projectId            项目ID
     * @param tableName            表名
     * @param returnFieldAndIndex  是否返回字段信息与索引信息
     * @param returnCreateTableSql 是否返回建表语句
     * @return 表结构信息（未请求的部分对应字段为 null）；表不存在或查询失败返回 null
     */
    TableStructureInfo queryTableStructureInfo(String projectId, boolean methodLevelDb, String tableName, boolean returnFieldAndIndex, boolean returnCreateTableSql);

    /**
     * 获得全部表的结构化信息（字段 + 索引 + 建表语句，按需返回）
     * 遍历全部表名，逐表调用 queryTableStructureInfo
     *
     * @param projectId            项目ID
     * @param returnFieldAndIndex  是否返回字段信息与索引信息
     * @param returnCreateTableSql 是否返回建表语句
     * @return 全部表结构信息列表；查询失败返回空列表
     */
    List<TableStructureInfo> getAllTableStructureInfo(String projectId, boolean returnFieldAndIndex, boolean returnCreateTableSql);

    /**
     * 根据类名与方法名查询方法信息（代码图谱查询）
     * 支持简单类名或完整类名；可选择是否同时查找不在被解析的 jar 中的方法（从 method_call 表）
     * 使用 DbOperWrapper.querySimpleClassNameInTask 解析唯一类名、formatSql 替换 {appName}、queryData 执行
     *
     * @param projectId       项目ID
     * @param className       类名（简单类名或完整类名）
     * @param methodName      方法名
     * @param includeNotInJar 是否同时查找不在被解析的 jar 中的方法
     * @return 方法信息列表，每项含 fullClassName/methodName/methodArgs(List<String>)/fullMethod/returnType/methodHash/inParsedJar
     */
    List<Map<String, Object>> queryMethod(String projectId, boolean methodLevelDb, String className, String methodName, boolean includeNotInJar);

    /**
     * 统计匹配的方法总数（method_info + method_call 去重，R1/F8 totalCount）
     * method_call 部分按 callee_method_hash NOT IN method_info 去重，与 queryMethod 的合并去重逻辑一致
     *
     * @param projectId       项目ID
     * @param className       类名（简单或完整）
     * @param methodName      方法名
     * @param includeNotInJar 是否含不在被解析 jar 中的方法（method_call）
     * @return 匹配的方法总数
     */
    long countMethod(String projectId, boolean methodLevelDb, String className, String methodName, boolean includeNotInJar);

    /**
     * 根据类名查询唯一类名（同名类时返回完整类名，否则返回简单类名）
     * 使用 DbOperWrapper.querySimpleClassNameInTask
     *
     * @param projectId 项目ID
     * @param className 类名（简单类名或完整类名）
     * @return 唯一类名；未找到返回 null
     */
    String queryUniqueClassName(String projectId, boolean methodLevelDb, String className);

    /**
     * 判断类是否被实际定义（class_info/环境库），而不是仅出现在 class_reference 中
     */
    boolean isClassDefined(String projectId, boolean methodLevelDb, String className);

    /**
     * 查找谁调用了指定方法（向上调用链）
     * 委托库 MethodCallHandler.queryCallers，直接查 method_call 表（按 callee_simple_class_name + method_name），
     * 不依赖 method_info，外部库方法也能查到（修复 F1）。同名类简单类名输入会抛 JavaCG2RuntimeException。
     *
     * @param projectId  项目ID
     * @param className  类名（简单或完整，同名类须完整）
     * @param methodName 方法名
     * @param offset     起始偏移量（从 0 开始）
     * @param limit      返回数量上限
     * @return 调用方列表（CallerRow），每项含 callerFullMethod/calleeFullMethod/callerMethodHash/calleeMethodHash/callerLineNumber/callType
     */
    List<CallerRow> query4Callee(String projectId, boolean methodLevelDb, String className, String methodName, int offset, int limit);

    /**
     * 查找指定方法调用了哪些方法（向下调用链）
     * 委托库 MethodCallHandler.queryCallees，直接查 method_call 表（按 caller_simple_class_name + method_name）。
     * 同名类简单类名输入会抛 JavaCG2RuntimeException。
     *
     * @param projectId  项目ID
     * @param className  类名（简单或完整，同名类须完整）
     * @param methodName 方法名
     * @param offset     起始偏移量（从 0 开始）
     * @param limit      返回数量上限
     * @return 被调用方列表（CallerRow），每项含 callerFullMethod/calleeFullMethod/callerMethodHash/calleeMethodHash/callerLineNumber/callType
     */
    List<CallerRow> query4Caller(String projectId, boolean methodLevelDb, String className, String methodName, int offset, int limit);

    /**
     * 统计谁调用了指定方法（向上调用链）的记录总数（F4 totalCount）
     * 委托库 MethodCallHandler.countCallers，与 query4Callee 同 WHERE 的 SELECT COUNT(*)。
     * 同名类简单类名输入会抛 JavaCG2RuntimeException（与 query4Callee 同步）。
     *
     * @param projectId  项目ID
     * @param className  类名（简单或完整，同名类须完整）
     * @param methodName 方法名
     * @return 调用方记录总数
     */
    long count4Callee(String projectId, boolean methodLevelDb, String className, String methodName);

    /**
     * 统计指定方法调用了哪些方法（向下调用链）的记录总数（F4 totalCount）
     * 委托库 MethodCallHandler.countCallees，与 query4Caller 同 WHERE 的 SELECT COUNT(*)。
     * 同名类简单类名输入会抛 JavaCG2RuntimeException（与 query4Caller 同步）。
     *
     * @param projectId  项目ID
     * @param className  类名（简单或完整，同名类须完整）
     * @param methodName 方法名
     * @return 被调用方记录总数
     */
    long count4Caller(String projectId, boolean methodLevelDb, String className, String methodName);

    /**
     * 执行指定的SQL语句查询数据
     *
     * @param projectId 项目ID
     * @param sql       SQL语句，参数使用"?"指定
     * @param paramMap  参数Map，key为参数下标（从0开始），value为参数值；可为null
     * @return 查询结果，List中每个Map代表一行数据；查询失败返回null
     */
    List<Map<String, Object>> queryData(String projectId, boolean methodLevelDb, String sql, Map<Integer, Object> paramMap);

    /**
     * 在指定的H2数据库文件上执行SQL查询（2026-10-22，T2：用于查询focused小库）
     *
     * @param projectId  项目ID（用于复用项目数据库配置）
     * @param dbFilePath H2文件路径（不含.mv.db）
     * @param sql        SELECT语句
     * @param paramMap   参数
     * @return 查询结果
     */
    List<Map<String, Object>> queryDataInDb(String projectId, String dbFilePath, String sql, Map<Integer, Object> paramMap);

    /**
     * 在指定的H2数据库文件上查询调用方（2026-10-22，T2：focused小库）
     */
    List<CallerRow> query4CalleeInDb(String projectId, String dbFilePath, String className, String methodName, int offset, int limit);

    /**
     * 在指定的H2数据库文件上查询被调用方（2026-10-22，T2：focused小库）
     */
    List<CallerRow> query4CallerInDb(String projectId, String dbFilePath, String className, String methodName, int offset, int limit);

    /**
     * 在指定的H2数据库文件上统计调用方数量（2026-10-22，T2：focused小库）
     */
    long count4CalleeInDb(String projectId, String dbFilePath, String className, String methodName);

    /**
     * 在指定的H2数据库文件上统计被调用方数量（2026-10-22，T2：focused小库）
     */
    long count4CallerInDb(String projectId, String dbFilePath, String className, String methodName);

    /**
     * 获得指定表的行数
     * 通过执行 SELECT COUNT(1) 查询获得，调用方应确保 tableName 已通过白名单校验
     *
     * @param projectId 项目ID
     * @param tableName 表名（需为当前项目真实表）
     * @return 行数，查询失败返回0
     */
    long getRowCount(String projectId, String tableName);

    /**
     * 获得指定表的字段（列）信息
     * 直接委托 DbOperWrapper.queryTableColumnInfo，适配 H2/PostgreSQL/MySQL，并内置白名单过滤
     *
     * @param projectId     项目ID
     * @param tableNameList 表名列表，为空/null 时查询当前项目全部表的字段；非空时只查询指定表（自动过滤不属于当前项目的表）
     * @return 表字段信息列表，每项含 tableName/columnName/columnType/columnComment；查询失败返回null
     */
    List<TableColumnInfo> getTableColumnInfo(String projectId, List<String> tableNameList);

    /**
     * 解析SQL语句，获取被操作的表名及SQL语句类型（增删改查）
     * 使用Druid SQL Parser解析，根据当前数据库类型选择对应的方言
     *
     * @param projectId 项目ID
     * @param sql       需要解析的SQL语句
     * @return SQL语句解析信息列表，每个元素包含被操作的表名及SQL语句类型；SQL语句不合法时返回null
     */
    List<SqlInfo> parseSqlInfo(String projectId, String sql);

    /**
     * 关闭指定项目的数据库连接并移除缓存
     *
     * @param projectId 项目ID
     */
    void closeDbOperWrapper(String projectId);

    /**
     * 释放全部项目的数据库连接、表缓存与无主库查询索引（2026-11-01，内存释放）
     * <p>
     * 不删除磁盘文件；后续查询会重新建立连接/索引。
     */
    void closeAllDbOperWrapper();

    /**
     * 释放指定项目代码图谱相关的数据库表缓存（表名+注释、表结构信息）
     * 不关闭数据库连接（连接仅在项目删除时关闭），仅清理元数据缓存以释放内存。
     * 前端关闭代码图谱页面时调用。操作幂等，未缓存时不报错。
     *
     * @param projectId 项目ID
     */
    void clearCodeGraphCache(String projectId);
}
