package com.github.adrninistrator.jacgserver.service;

import com.github.adrninistrator.jacgserver.model.vo.CompatAnalysisVO;
import com.github.adrninistrator.jacgserver.model.vo.CompatCheckExecVO;
import com.github.adrninistrator.jacgserver.model.vo.CompatDiffVO;
import com.github.adrninistrator.jacgserver.model.vo.JdkEnvDbGenVO;

import java.util.List;
import java.util.Map;

/**
 * jar兼容性检查服务（MCP工具 compat_gen_analysis_pack / compat_ignore_apply / compat_result_diff 的底层实现）
 * 设计见 prompt/依赖库兼容性问题分析优化/07_jacg-server侧MCP最小工具集（分析包方案）.md
 *
 * @author adrninistrator
 * @since 1.1.0
 */
public interface CompatService {

    /**
     * 对指定项目执行jar兼容性检查（快速模式+分层聚合并生成AI分析包），混合异步执行
     * 检查提交到单线程执行器（串行限流）后限时等待：同步等待窗口内完成直接返回完整结果（兼容现状语义）；
     * 超窗口返回status=running+execId，由调用方通过queryCompatCheckExecution轮询（syncWaitMillis=0为纯异步）。
     * 每次实际执行检查会记录执行信息（execId/status/结果目录等，内存注册表，服务重启后丢失）
     *
     * @param projectId       项目ID
     * @param skipWriteDb     是否跳过写库步骤（jar未变化时复跑加速；传入ignoreEntries且未显式指定时默认true）
     * @param jdkDir          JDK目录路径（支持JDK根目录/jmods目录/jre/lib目录；类级/方法级检查均需要JDK环境库：
     *                        传入时环境库已存在则注册复用后执行检查，未生成则异步启动生成任务并返回generationExecId
     *                        （本次不执行检查，通过queryJdkEnvDbGeneration轮询至completed后再次调用执行检查）；
     *                        不传时使用项目已注册或缓存中已有的环境库（类级优先仅类模式库、可回退兼容模式库；
     *                        方法级使用兼容模式库），均不存在时报错提示传入jdkDir）
     * @param syncWaitMillis  同步等待窗口（毫秒，null使用默认60秒，0=纯异步）：窗口内完成直接返回完整结果，超窗转异步返回execId
     * @param ignoreEntries   需要忽略的包名/类名前缀列表（可选，合并自原compat_ignore_apply工具：
     *                        通过通用配置修改通道写入项目忽略EL配置后执行检查，已存在前缀自动跳过；
     *                        注意忽略原因不写入配置文件注释——整值通道剥离注释，核实证据记录在服务日志与调用方）
     * @param ignoreReason    忽略原因说明（可选，记录在服务日志，不落配置文件）
     * @param deepDiveUnits   方法级深挖的决策单元列表（可选：元素为范围关键字review=需人工确认单元/all=全部链非空单元，
     *                        或"优先级|顶层入口类|缺失根包"格式的显式单元key；传入时检查出包后执行focused方法级深挖，
     *                        报告写入结果目录focused_db_report.md，深挖失败不影响检查结果）
     * @param methodLevelCheck 是否执行方法级检查（可选，默认false：在类级快速检查+出包完成后，另执行完整模式检查
     *                        （被调用方法/被使用字段存在性），需要兼容模式JDK环境库（含方法/字段表，仅类模式库不满足）——
     *                        传jdkDir时自动生成兼容模式库（约12分钟，每JDK一次），不传jdkDir时使用已注册的兼容模式库；
     *                        默认走无主库模式（compat.nodb.mode=nodb）：解析产物+内存索引，291 jar约2–3分钟，
     *                        保留解析产物供 methodLevelDb=true 的固定查询使用，但不支持 query_db_data 任意SQL；
     *                        设为 false 回退完整主库模式（首次写库约20分钟、库体积大，检查本体约30分钟）；
     *                        检查失败不影响类级检查结果，方法级失败仅记录日志）
     * @param jmodProgramPath 回退使用的jmod程序完整路径（可选；javacg2默认用Java直接读取jmod，
     *                        仅在Java方式不支持或配置了合并目录忽略表达式时使用；为空时按jmod文件路径自动查找）
     * @return 执行结果（含执行ID、状态、结果目录路径与分析总览摘要；传jdkDir时含JDK环境库路径与异步生成任务信息；
     *         传deepDiveUnits时含focusedReportPath与focusedUnitNum；传methodLevelCheck时含methodLevelResultDirPath）
     */
    CompatAnalysisVO executeCompatAnalysis(String projectId, Boolean skipWriteDb, String jdkDir, Long syncWaitMillis,
                                           List<String> ignoreEntries, String ignoreReason, List<String> deepDiveUnits,
                                           Boolean methodLevelCheck, String jmodProgramPath);

    /**
     * 查询JDK环境库生成任务状态
     *
     * @param execId 生成任务执行ID（为空时返回null）
     * @return 任务状态（任务不存在返回null）
     */
    JdkEnvDbGenVO queryJdkEnvDbGeneration(String execId);

    /**
     * 查询最近的JDK环境库生成任务列表（按开始时间倒序）
     *
     * @param maxNum 最大返回数量
     * @return 任务列表
     */
    List<JdkEnvDbGenVO> listRecentJdkEnvDbGenerations(int maxNum);

    /**
     * 按执行ID查询兼容性检查执行状态
     *
     * @param execId 检查执行ID（compat_gen_analysis_pack / compat_ignore_apply 返回的execId）
     * @return 执行状态（completed时含结果目录路径与分析总览摘要；执行ID不存在返回null）
     */
    CompatCheckExecVO queryCompatCheckExecution(String execId);

    /**
     * 查询项目最近一次兼容性检查执行状态
     *
     * @param projectId 项目ID
     * @return 执行状态（completed时含结果目录路径与分析总览摘要；该项目从未执行过检查返回null）
     */
    CompatCheckExecVO queryLatestCompatCheckExecution(String projectId);

    /**
     * 查询项目全部兼容性检查执行记录（2026-10-18，按开始时间倒序，含持久化恢复的历史记录）
     *
     * @param projectId 项目ID
     * @return 执行记录列表（该项目从未执行过检查返回空列表）
     */
    java.util.List<CompatCheckExecVO> queryCompatCheckExecutionHistory(String projectId);

    /**
     * 从数据库恢复持久化的执行记录到内存注册表（2026-10-18，服务启动时由CompatCheckRecordRestoreRunner调用）
     * 服务重启时仍在执行中的记录会被标记为失败（中断说明）
     */
    void restorePersistedRecords();

    /**
     * 从数据库恢复持久化的JDK环境库生成任务记录到内存注册表（2026-10-18，服务启动时由CompatCheckRecordRestoreRunner调用）
     * 服务重启时仍在执行中的任务会被标记为失败（中断说明）
     */
    void restorePersistedJdkEnvDbRecords();

    /**
     * 查询“上次解析的JDK”信息（2026-10-19，供前端提示词预填/展示与AI参考）
     * 数据源：最近一条成功生成的兼容模式环境库记录（jdk_env_db_gen_record），回退缓存目录中最新兼容模式环境库
     *
     * @return 包含 found/source/jdkVersion/jdkDir/cacheDirName/envDbPath/dbFileExists/lastSuccessTime/message 的Map
     */
    java.util.Map<String, Object> queryLastParsedJdkInfo();

    /**
     * 对比两期兼容性检查分析包差异（只报新增/消失的缺失记录，按缺失根包聚合）
     *
     * @param projectId    项目ID
     * @param oldResultDir 旧的分析包结果目录（时间戳目录名或完整路径）
     * @param newResultDir 新的分析包结果目录（时间戳目录名或完整路径）
     * @return 差异结果
     */
    CompatDiffVO diffAnalysisPacks(String projectId, String oldResultDir, String newResultDir);

    /**
     * JDK环境库生成计划（不实际生成）：列出类级/方法级所需的缓存目录、是否已存在、预计耗时与下一步动作
     *
     * @param jdkDir JDK目录路径（JDK根目录/jmods目录/jre/lib目录）
     * @return 计划信息
     */
    java.util.Map<String, Object> planJdkEnvDb(String jdkDir);

    /**
     * 对比两期兼容性检查分析包差异（可选严格文件对比）
     *
     * @param projectId    项目ID
     * @param oldResultDir 旧的分析包结果目录（时间戳目录名或完整路径）
     * @param newResultDir 新的分析包结果目录（时间戳目录名或完整路径）
     * @param strict       true=额外执行逐文件字节级对比（覆盖 a.* 存在性、catch 守卫后缀、c.* 顺序）
     * @return 差异结果
     */
    CompatDiffVO diffAnalysisPacks(String projectId, String oldResultDir, String newResultDir, boolean strict);

    /**
     * 结构化查询兼容性检查的决策单元（2026-10-22，T1）
     * 数据源：结果目录下 2.决策单元_带预取证.md（全部单元）+ 4.人工确认清单.md（建议定级/序号等）；
     * 每行包含原表头字段，另加“单元key”（优先级|顶层入口类|缺失根包）与清单合并字段
     *
     * @param projectId 项目ID
     * @param resultDir 结果目录（时间戳目录名或完整路径；为空时取输出根目录下最新结果目录）
     * @param filters   过滤条件（priority/entryClass/missingRoot/noiseCategory/keyword/limit，均可为空）
     * @return 决策单元列表
     */
    List<Map<String, Object>> queryCompatUnits(String projectId, String resultDir, Map<String, String> filters);

    /**
     * 解析 focused 小库的H2文件路径（2026-10-22，T2）
     * 从结果目录下 focused_db_report.md 的“小库H2路径”定位；返回不含 .mv.db 后缀的路径
     *
     * @param projectId 项目ID
     * @param resultDir 结果目录（时间戳目录名或完整路径；为空时取最新结果目录）
     * @return focused小库H2路径（不含 .mv.db）
     */
    String resolveFocusedDbPath(String projectId, String resultDir);

    /**
     * 解析项目可用的兼容模式JDK环境库H2文件路径（不含.mv.db扩展名，2026-11-01）
     * 供无主库方法级检查与无主库 MCP 查询索引复用；未找到返回 null
     *
     * @param projectId 项目ID
     * @return 兼容模式环境库路径（不含扩展名），未找到返回 null
     */
    String resolveCompatEnvDbPath(String projectId);

    /**
     * 指定项目是否正在执行兼容性检查（2026-11-01，供无主库查询索引避免与检查清理/重建并发）
     *
     * @param projectId 项目ID
     * @return true: 正在执行
     */
    boolean isCompatCheckRunning(String projectId);

    /**
     * 清理指定项目的无主库解析产物与指针（2026-11-01，项目删除时调用）
     *
     * @param projectId 项目ID
     */
    void clearNoDbParseArtifacts(String projectId);

    
    /**
     * 解压兼容性检查输入压缩包（.tar.gz / .tgz / .zip）到服务输出根目录下（2026-11-11）
     *
     * <p>安全约束：解压目标必须在输出根目录的 _jacg_unpack 下；拒绝路径穿越/符号链接/超限压缩包。
     *
     * @param projectId   项目ID（可选；指定时解压到 _jacg_unpack/&lt;projectId&gt; 下）
     * @param archivePath 压缩包路径（绝对路径；相对路径按输出根目录解析）
     * @param unpackDir   自定义解压目录（可选；必须位于 _jacg_unpack 下）
     * @return 解压结果（解压目录、文件数、大小、跳过的条目、建议 jarPaths）
     */
    default com.github.adrninistrator.jacgserver.model.vo.CompatUnpackResultVO unpackCompatInput(String projectId,
                                                                                                 String archivePath,
                                                                                                 String unpackDir) {
        return unpackCompatInput(projectId, archivePath, unpackDir, null);
    }

    com.github.adrninistrator.jacgserver.model.vo.CompatUnpackResultVO unpackCompatInput(String projectId,
                                                                                         String archivePath,
                                                                                         String unpackDir,
                                                                                         java.util.List<String> jarRelativePaths);

    /**
     * 兼容性检查完整预检（不提交检查）
     *
     * @param projectId 项目ID（可选；提供 projectId 或 jarPaths 至少一个）
     * @param jarPaths  覆盖项目 jar_dir（可选）
     * @return passed + items（item/status/code/detail/suggestion）
     */
    com.github.adrninistrator.jacgserver.model.vo.CompatPreflightResultVO preflightCompatInput(String projectId,
                                                                                                 java.util.List<String> jarPaths);

    /**
     * 准备升级前后的全量发布包（2026-11-14）
     * <p>
     * 支持目录、.tar/.tar.gz/.tgz/.zip、单个 jar；自动解压、更新项目 jar 路径、设置 compat.baseline.dir。
     *
     * @param projectId      项目ID
     * @param oldPackagePath 升级前包路径（可选）
     * @param newPackagePath 升级后包路径（可选）
     * @return 解析结果（新包根目录、旧包根目录、新包 jar 路径列表）
     */
    java.util.Map<String, Object> prepareUpgradePackages(String projectId, String oldPackagePath, String newPackagePath);

    /**
     * 列出全部JDK环境库缓存信息（manage_jdk_env_db action=list）
     *
     * @return 缓存信息列表（版本、缓存目录、H2文件路径/存在性/大小/修改时间、生成任务状态、引用项目）
     */
    List<java.util.Map<String, Object>> listJdkEnvDbInfo();

    /**
     * 删除JDK环境库缓存（manage_jdk_env_db action=delete）：删除缓存目录（含H2文件与生成中间产物）
     * 并清理引用项目的环境库注册行。安全检查：生成任务进行中、有兼容性检查执行中时拒绝
     *
     * @param jdkDir     JDK目录路径（与envDbPath二选一，按目录识别定位缓存目录）
     * @param envDbPath  环境库H2文件路径/缓存目录路径/缓存目录名（与jdkDir二选一）
     * @return 删除结果（envDbPath、释放空间、已清理注册行的项目ID列表、提示信息）
     */
    java.util.Map<String, Object> deleteJdkEnvDb(String jdkDir, String envDbPath);
}
