package com.github.adrninistrator.jacgserver.service.impl;

import com.adrninistrator.jacg.annotation.attributes.AnnotationAttributesFormatter;
import com.adrninistrator.jacg.common.JACGConstants;
import com.adrninistrator.jacg.common.enums.InputDirEnum;
import com.adrninistrator.jacg.compatibility.CompatBaselineResultEnricher;
import com.adrninistrator.jacg.compatibility.CompatNoDbModeEnum;
import com.adrninistrator.jacg.compatibility.CompatibilityBaselineIndex;
import com.adrninistrator.jacg.compatibility.ParallelTaskGuard;
import com.adrninistrator.jacg.compatibility.archive.CompatArchiveUnpackResult;
import com.adrninistrator.jacg.compatibility.archive.CompatArchiveUnpacker;
import com.adrninistrator.jacg.compatibility.archive.CompatPackagePathResolver;
import com.adrninistrator.jacg.compatibility.diff.CompatDiffResult;
import com.adrninistrator.jacg.compatibility.diff.CompatResultDiff;
import com.adrninistrator.jacg.compatibility.diff.CompatStrictDiffResult;
import com.adrninistrator.jacg.compatibility.handler.CalleeMethodCheckHandler;
import com.adrninistrator.jacg.compatibility.handler.CompatibilityPreflightChecker;
import com.adrninistrator.jacg.compatibility.nodb.CompatNoDbIndex;
import com.adrninistrator.jacg.compatibility.nodb.CompatNoDbQueryIndex;
import com.adrninistrator.jacg.compatibility.nodb.CompatNoDbResultWriter;
import com.adrninistrator.jacg.compatibility.nodb.NoDbCompatClassDataProvider;
import com.adrninistrator.jacg.compatibility.nodb.NoDbHeapEstimator;
import com.adrninistrator.jacg.compatibility.result.CompatFindingsWriter;
import com.adrninistrator.jacg.compatibility.result.CompatResultFileUtil;
import com.adrninistrator.jacg.compatibility.runner.CompatAnalysisPackGenerator;
import com.adrninistrator.jacg.compatibility.runner.RunnerGenFocusedMethodDb;
import com.adrninistrator.jacg.compatibility.runner.RunnerJarCompatibilityCheck;
import com.adrninistrator.jacg.compatibility.runner.RunnerJarCompatibilityCheckFast;
import com.adrninistrator.jacg.compatibility.runner.RunnerJarCompatibilityCheckTriage;
import com.adrninistrator.jacg.conf.ConfigureWrapper;
import com.adrninistrator.jacg.conf.enums.ConfigCompatKeyEnum;
import com.adrninistrator.jacg.conf.enums.ConfigDbKeyEnum;
import com.adrninistrator.jacg.conf.enums.ConfigKeyEnum;
import com.adrninistrator.jacg.conf.enums.OtherConfigFileUseListEnum;
import com.adrninistrator.jacg.dto.compatibility.CompatPreflightCheckItem;
import com.adrninistrator.jacg.el.enums.ElConfigEnum;
import com.adrninistrator.jacg.el.manager.ElManager;
import com.adrninistrator.jacg.runner.RunnerGenEnvH2Db;
import com.adrninistrator.jacg.runner.RunnerWriteDb;
import com.adrninistrator.jacg.runner.RunnerWriteDbOnlyClassMode;
import com.adrninistrator.javacg2.conf.JavaCG2ConfigureWrapper;
import com.adrninistrator.javacg2.conf.enums.JavaCG2ConfigKeyEnum;
import com.adrninistrator.javacg2.conf.enums.JavaCG2OtherConfigFileUseListEnum;
import com.adrninistrator.javacg2.dto.output.JavaCG2OutputInfo;
import com.adrninistrator.javacg2.entry.JavaCG2Entry;
import com.adrninistrator.javacg2.util.JavaCG2FileUtil;
import com.github.adrninistrator.jacgserver.constant.Constants;
import com.github.adrninistrator.jacgserver.enums.NoDbCheckStatusEnum;
import com.github.adrninistrator.jacgserver.exception.BaseException;
import com.github.adrninistrator.jacgserver.exception.ExecuteException;
import com.github.adrninistrator.jacgserver.exception.ProjectNotFoundException;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.model.dto.NoDbCheckOutcome;
import com.github.adrninistrator.jacgserver.model.vo.CompatAnalysisVO;
import com.github.adrninistrator.jacgserver.model.vo.CompatCheckExecVO;
import com.github.adrninistrator.jacgserver.model.vo.CompatDiffVO;
import com.github.adrninistrator.jacgserver.model.vo.CompatPreflightResultVO;
import com.github.adrninistrator.jacgserver.model.vo.CompatUnpackResultVO;
import com.github.adrninistrator.jacgserver.model.vo.JdkEnvDbGenVO;
import com.github.adrninistrator.jacgserver.service.CompatService;
import com.github.adrninistrator.jacgserver.service.ConfigService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import com.github.adrninistrator.jacgserver.util.ExecutionLoggerManager;
import com.github.adrninistrator.jacgserver.util.IdGenerator;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * jar兼容性检查服务实现
 *
 * 执行链：RunnerJarCompatibilityCheckFast（快速模式检查）→ RunnerJarCompatibilityCheckTriage（分层聚合并生成AI分析包）
 * 项目配置从项目目录读取（含 _jacacg_jar_compatibility 下的环境库/组织内部包前缀/忽略EL配置）
 *
 * @author adrninistrator
 * @since 1.1.0
 */
@Service
public class CompatServiceImpl implements CompatService {
    private static final Logger logger = LoggerFactory.getLogger(CompatServiceImpl.class);

    // JSON构造（构造通用配置修改通道的参数）
    private static final com.fasterxml.jackson.databind.ObjectMapper OBJECT_MAPPER = new com.fasterxml.jackson.databind.ObjectMapper();

    // 分析总览摘要的最大返回长度（避免超长响应）
    private static final int OVERVIEW_MAX_LENGTH = 8000;

    // diff 结果示例记录的最大条数
    private static final int DIFF_SAMPLE_MAX_NUM = 20;

    // 兼容性检查结果文件（全量记录，diff 使用）


    // JDK环境库缓存根目录名（输出根目录下，跨项目共享）
    private static final String ENV_H2DB_ROOT_DIR_NAME = "_jacg_o_jcc_env_db";

    // 无主库方法级解析产物根目录名（输出根目录下，按项目隔离；保留用于无主库 MCP 查询索引）
    private static final String NODB_PARSE_ROOT_DIR_NAME = "_jacg_o_nodb_parse";

    // 兼容性检查输入压缩包解压根目录名（输出根目录下）
    private static final String UNPACK_ROOT_DIR_NAME = "_jacg_unpack";

    // 无主库解析产物路径指针文件名（项目目录下，按实例隔离；内容：解析产物目录、结果目录、生成时间）
    private static final String NODB_PARSE_POINTER_FILE_PREFIX = "compat_nodb_parse_path_";
    private static final String NODB_PARSE_POINTER_FILE_SUFFIX = ".txt";

    // 检查+查询合并构建查询索引所需的最小堆（低于该值时不合并，避免 OOM；4GB 堆下不合并，优先保证检查成功）
    private static final long NODB_MERGE_MIN_HEAP_BYTES = 5L * 1024 * 1024 * 1024;

    // 严格文件对比的类级文件过滤（a.* 重复类报告 + 1.*~5.* 分析包）
    private static final java.util.function.Predicate<String> STRICT_CLASS_FILE_FILTER =
            fileName -> fileName.startsWith("a.") || fileName.startsWith("1.") || fileName.startsWith("2.")
                    || fileName.startsWith("3.") || fileName.startsWith("4.") || fileName.startsWith("5.");

    // 严格文件对比的方法级/字段级文件过滤（b.* / c.*）
    private static final java.util.function.Predicate<String> STRICT_METHOD_FILE_FILTER =
            fileName -> fileName.startsWith("b.") || fileName.startsWith("c.");

    // JDK环境库H2文件名（不含.mv.db扩展名，与库侧H2文件路径约定一致）
    private static final String JDK_H2DB_FILE_NAME = "jacg_h2db_env";

    // 仅类模式环境库缓存目录名后缀：带后缀=仅类模式生成（快速检查仅需class_info/jar_info，不含方法/字段表，生成耗时与库体积均明显下降）
    // 无后缀=兼容模式生成（含方法/字段表，完整版检查可用）；存量兼容模式库为超集，快速检查可直接回退复用
    private static final String ENV_DB_OC_SUFFIX = "_oc";

    // 环境库生成过程中的临时目录名后缀：生成期间目录名带后缀标记"正在执行"，生成完毕后重命名为最终目录名
    // 执行生成前若发现临时目录存在且内存中记录了执行中的任务→结束并提醒当前JDK环境正在解析中；
    // 无执行中任务（服务重启或上次失败的残留）→清理残留目录后重新生成
    private static final String ENV_DB_GENERATING_SUFFIX = "_generating";

    // 最近生成任务列表的默认最大返回数量
    private static final int JDK_ENV_DB_GEN_LIST_MAX_NUM = 10;

    // JDK环境库生成任务执行线程池（单线程串行执行：生成过程资源占用大，避免并发生成）
    private static final ExecutorService JDK_ENV_DB_EXECUTOR = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(), runnable -> {
        Thread thread = new Thread(runnable, "jdk-env-db-generator");
        thread.setDaemon(true);
        return thread;
    });

    // 同步等待窗口默认值（毫秒）：兼容性检查混合异步——窗口内完成直接返回完整结果，超窗转异步返回execId供轮询
    private static final long DEFAULT_SYNC_WAIT_MILLIS = 60000L;

    // 兼容性检查执行线程池（单线程串行执行：天然限流，避免并发检查拖垮server内存；检查不再占用HTTP请求线程）
    private static final ExecutorService COMPAT_CHECK_EXECUTOR = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(), runnable -> {
        Thread thread = new Thread(runnable, "compat-check-executor");
        thread.setDaemon(true);
        return thread;
    });

    // JDK环境库生成任务注册表（execId → 任务；服务重启后丢失，重启中断的任务可通过重新调用触发生成）
    private final Map<String, JdkEnvDbGenTask> jdkEnvDbGenTaskMap = new ConcurrentHashMap<>();

    // 运行中/排队中的生成任务按缓存目录名索引（防止同一JDK重复生成）
    private final Map<String, JdkEnvDbGenTask> runningJdkEnvDbGenTaskMap = new ConcurrentHashMap<>();

    // 兼容性检查执行记录注册表（execId → 执行记录；服务重启后丢失，重启中断的执行可通过重新调用触发生成）
    private final Map<String, CompatCheckExecTask> compatCheckTaskMap = new ConcurrentHashMap<>();

    // 执行中的检查任务按项目ID索引（同项目互斥：执行中再次调用返回该任务信息，不排队重复执行）
    private final Map<String, CompatCheckExecTask> compatCheckExecutingProjectMap = new ConcurrentHashMap<>();

    // JDK release文件名（JDK9+存在，含版本信息）
    private static final String JDK_RELEASE_FILE_NAME = "release";

    // JDK release文件中版本行的前缀（格式：JAVA_VERSION="21.0.8"）
    private static final String JDK_VERSION_PREFIX = "JAVA_VERSION=";

    @Autowired
    private ConfigService configService;

    @Autowired
    private ProjectService projectService;

    @Autowired
    private com.github.adrninistrator.jacgserver.util.ProjectConfigBackfill projectConfigBackfill;

    @Autowired
    private com.github.adrninistrator.jacgserver.service.CompatCheckRecordService compatCheckRecordService;

    @Autowired
    private com.github.adrninistrator.jacgserver.service.JdkEnvDbRecordService jdkEnvDbRecordService;

    // 延迟注入：查询服务依赖 CompatService，检查完成时把已构建的查询索引交给它缓存；打破循环依赖
    @org.springframework.context.annotation.Lazy
    @Autowired
    private com.github.adrninistrator.jacgserver.service.CompatNoDbQueryService compatNoDbQueryService;

    // 服务实例标识（多实例共享输出根目录时隔离解析产物/指针）
    @Autowired(required = false)
    private com.github.adrninistrator.jacgserver.config.InstanceIdService instanceIdService;

    private String noDbInstanceId() {
        return instanceIdService != null
                ? instanceIdService.getInstanceId()
                : com.github.adrninistrator.jacgserver.config.InstanceIdService.DEFAULT_INSTANCE_ID;
    }

    private String noDbPointerFileName() {
        return NODB_PARSE_POINTER_FILE_PREFIX + noDbInstanceId() + NODB_PARSE_POINTER_FILE_SUFFIX;
    }

    @Override
    public CompatAnalysisVO executeCompatAnalysis(String projectId, Boolean skipWriteDb, String jdkDir, Long syncWaitMillis,
                                                  List<String> ignoreEntries, String ignoreReason, List<String> deepDiveUnits,
                                                  Boolean methodLevelCheck, String jmodProgramPath) {
        String projectDir = checkProjectExists(projectId);
        // 跨模式项目只读：当前为 compat 模式时，analysis 项目不允许执行兼容性检查
        projectService.assertProjectWritable(projectId);
        boolean skip = Boolean.TRUE.equals(skipWriteDb);
        boolean methodLevel = Boolean.TRUE.equals(methodLevelCheck);
        // 传入忽略前缀且未显式指定skip时默认跳过写库（jar未变化的忽略复跑场景）
        if (skipWriteDb == null && ignoreEntries != null && !ignoreEntries.isEmpty()) {
            skip = true;
        }
        long startTime = System.currentTimeMillis();
        long waitMillis = syncWaitMillis == null ? DEFAULT_SYNC_WAIT_MILLIS : syncWaitMillis;

        CompatAnalysisVO vo = new CompatAnalysisVO();
        vo.setProjectId(projectId);
        // 检查执行记录（环境库就绪后创建；转异步后可通过queryCompatCheckExecution查询执行状态与结果）
        CompatCheckExecTask checkTask = null;
        try {
            // 补齐项目目录缺失的EL配置文件（项目创建早于配置新增时目录内无对应文件，EL配置读取无类路径回退会失败）
            copyMissingElConfigFiles(projectDir);

            // 2026-10-18：补齐配置文件缺失键（库升级新增参数如db.h2.compact要求显式存在，旧项目配置缺键会导致检查失败；
            // 启动时已对全部项目执行，此处兜底覆盖服务运行期间被外部替换/还原的项目目录），需在构造ConfigureWrapper之前完成
            projectConfigBackfill.backfillDir(projectDir);

            // 应用忽略前缀（合并自原compat_ignore_apply工具：通过通用配置修改通道写入项目忽略EL配置）
            // 需在构造ConfigureWrapper之前完成，确保检查读取到更新后的忽略配置
            if (ignoreEntries != null && !ignoreEntries.isEmpty()) {
                applyIgnoreEntries(projectId, projectDir, ignoreEntries, ignoreReason);
            }

            // 方法级深挖参数格式前置校验（调用方错误快速失败；深挖运行期失败才走解耦路径）
            if (deepDiveUnits != null) {
                for (String item : deepDiveUnits) {
                    if (StringUtils.isBlank(item)) {
                        continue;
                    }
                    String trimmed = item.trim();
                    if (!"review".equalsIgnoreCase(trimmed) && !"all".equalsIgnoreCase(trimmed)
                            && trimmed.split("\\|", -1).length != 3) {
                        throw new ExecuteException("deepDiveUnits元素格式错误（应为review/all或 优先级|顶层入口类|缺失根包 格式的单元key）: " + trimmed);
                    }
                }
            }

            // JDK环境库准备（传入jdkDir时：识别JDK目录；环境库已存在则注册后继续，未生成则异步启动生成任务）
            // 需在构造ConfigureWrapper之前完成，避免配置读取与写入的先后顺序问题
            // 类级与方法级检查均需要JDK环境库（类级用仅类模式库，方法级用兼容模式库；兼容模式库为超集，可回退复用）
            boolean envDbReady = true;
            if (StringUtils.isBlank(jdkDir)) {
                // 不传jdkDir时定位已注册/缓存中已有的环境库（找不到时报错提示传入jdkDir）
                if (methodLevel) {
                    resolveMethodLevelEnvDb(projectId, projectDir);
                } else {
                    resolveClassLevelEnvDb(projectId, projectDir);
                }
            }
            if (StringUtils.isNotBlank(jdkDir)) {
                envDbReady = prepareJdkEnvDb(projectId, projectDir, jdkDir.trim(), vo, methodLevel, jmodProgramPath);
            }
            if (!envDbReady) {
                // JDK环境库生成任务已启动/进行中（10分钟级，异步执行）：本次不执行检查，返回生成任务信息
                vo.setSuccess(true);
                vo.setNextAction("poll_jdk_env_db");
                logger.info("JDK环境库生成任务进行中，跳过本次检查: projectId={}, generationExecId={}",
                        projectId, vo.getGenerationExecId());
                vo.setDuration(System.currentTimeMillis() - startTime);
                return vo;
            }

            // 同项目互斥：该项目已有执行中的检查时直接返回该任务信息（不排队重复执行）
            CompatCheckExecTask runningTask = compatCheckExecutingProjectMap.get(projectId);
            if (runningTask != null) {
                vo.setExecId(runningTask.execId);
                vo.setStatus(runningTask.status);
                vo.setSuccess(true);
                vo.setNextAction("poll_compat_check");
                vo.setMessage("该项目兼容性检查正在执行中（execId=" + runningTask.execId
                        + "），请通过 query_execution_status(type=compat_check, execId) 轮询结果");
                vo.setDuration(System.currentTimeMillis() - startTime);
                return vo;
            }

            // 记录本次检查执行（execId，供查询执行状态与结果；内存注册表 + 数据库持久化，服务重启后可恢复）
            checkTask = new CompatCheckExecTask(IdGenerator.generateId(), projectId, skip);
            compatCheckTaskMap.put(checkTask.execId, checkTask);
            // 2026-10-18：持久化running状态执行记录（失败仅记日志不影响检查执行）
            compatCheckRecordService.saveRunning(checkTask.execId, projectId, skip, checkTask.startTime);
            vo.setExecId(checkTask.execId);
            if (compatCheckExecutingProjectMap.putIfAbsent(projectId, checkTask) != null) {
                // 并发兜底：另一请求刚为该项目提交检查
                CompatCheckExecTask existing = compatCheckExecutingProjectMap.get(projectId);
                vo.setExecId(existing.execId);
                vo.setStatus(existing.status);
                vo.setSuccess(true);
                vo.setNextAction("poll_compat_check");
                vo.setMessage("该项目兼容性检查正在执行中（execId=" + existing.execId + "），请通过 query_execution_status(type=compat_check, execId) 轮询结果");
                vo.setDuration(System.currentTimeMillis() - startTime);
                return vo;
            }

            // 提交执行线程（单线程串行，天然限流），限时等待（窗口内完成直接返回完整结果，超窗转异步轮询）
            final CompatCheckExecTask submittedTask = checkTask;
            final boolean submittedSkip = skip;
            final List<String> submittedDeepDiveUnits = deepDiveUnits;
            final boolean submittedMethodLevel = methodLevel;
            java.util.concurrent.Future<CompatAnalysisVO> future = COMPAT_CHECK_EXECUTOR.submit(
                    () -> doExecuteCompatAnalysis(projectId, projectDir, submittedSkip, submittedTask, submittedDeepDiveUnits, submittedMethodLevel));
            if (waitMillis > 0) {
                try {
                    CompatAnalysisVO completedVo = future.get(waitMillis, TimeUnit.MILLISECONDS);
                    // 同步等待窗口内完成：直接返回完整结果（兼容现状"同步执行"语义）
                    completedVo.setDuration(System.currentTimeMillis() - startTime);
                    return completedVo;
                } catch (java.util.concurrent.TimeoutException e) {
                    // 超窗：转异步，通过查询轮询获取结果
                    logger.info("兼容性检查同步等待窗口({}ms)内未完成，转异步执行: projectId={}, execId={}",
                            waitMillis, projectId, checkTask.execId);
                }
            }

            // 纯异步（waitMillis=0）或超窗转异步：返回执行ID与running状态供轮询
            vo.setSuccess(true);
            vo.setStatus(Constants.EXEC_STATUS_RUNNING);
            vo.setNextAction("poll_compat_check");
            vo.setMessage("同步等待窗口(" + waitMillis + "ms)内未完成，已转异步执行（单线程串行），"
                    + "请通过 query_execution_status(type=compat_check, execId=" + checkTask.execId
                    + ") 轮询，completed后获取resultDirPath与分析总览摘要");
            vo.setDuration(System.currentTimeMillis() - startTime);
            return vo;
        } catch (BaseException e) {
            markCheckFailed(checkTask, e.getMessage());
            throw e;
        } catch (Exception e) {
            logger.error("执行兼容性分析失败: projectId={}", projectId, e);
            markCheckFailed(checkTask, e.getMessage());
            throw new ExecuteException("执行兼容性分析失败: " + e.getMessage());
        }
    }

    /**
     * 执行线程内实际执行兼容性检查（慢路径：写库+检查+分层聚合出包，可选方法级检查）
     * 异常不抛出（转失败结果，窗口内调用方直接拿到失败信息，超窗后经queryCompatCheckExecution查询）；
     * 执行完毕移除项目执行中标记
     */
    private CompatAnalysisVO doExecuteCompatAnalysis(String projectId, String projectDir, boolean skip,
                                                     CompatCheckExecTask checkTask, List<String> deepDiveUnits,
                                                     boolean methodLevelCheck) {
        long startTime = System.currentTimeMillis();
        CompatAnalysisVO vo = new CompatAnalysisVO();
        vo.setProjectId(projectId);
        vo.setExecId(checkTask.execId);
        // 新一次检查开始即失效旧的无主库解析产物与查询索引指针（主流程每项目只执行一次，不做解析复用）
        clearNoDbParseArtifacts(projectDir, projectId);
        try {
            // 从项目目录读取配置（jar_dir、主库、环境库、组织内部包前缀、忽略EL等）
            JavaCG2ConfigureWrapper javacg2Wrapper = new JavaCG2ConfigureWrapper(false, projectDir);
            ConfigureWrapper jacgWrapper = new ConfigureWrapper(false, projectDir);
            // 输出根目录与静态分析一致
            jacgWrapper.setMainConfig(ConfigKeyEnum.CKE_OUTPUT_ROOT_PATH, configService.getOutputRootPath());
            // 结果目录名带项目应用名前缀（便于区分不同项目的结果目录；只影响目录命名不影响表名）
            applyOutputDirFlag(jacgWrapper);

            /*
                默认 compat 路径（方法级检查启用 + 无主库路径可用）：
                先执行一次方法级解析，用其产物构建 class-only 数据库，类级检查直接复用，避免重复 class-mode 解析；
                方法级解析失败时回退原 class-mode 解析路径。
             */
            boolean noDbMethodCheck = methodLevelCheck && isNoDbMethodCheckEnabled(projectDir, projectId);
            // 无主库模式下类级与方法级共用同一份解析产物（compat.nodb.mode 已保证两者一致）
            String noDbEnvDbPath = noDbMethodCheck ? findCompatEnvDbPath(projectDir) : null;
            File noDbParserDir = null;
            boolean classDbBuilt = false;
            if (noDbMethodCheck && StringUtils.isNotBlank(noDbEnvDbPath)) {
                try {
                    noDbParserDir = runNoDbMethodParse(projectId, projectDir);
                } catch (Throwable e) {
                    logger.warn("方法级解析或 class-only 数据库构建失败，回退原类级解析路径: projectId={}", projectId, e);
                    noDbParserDir = null;
                }
            }

            // 执行兼容性检查（快速模式：仅类模式写库+类级检查）
            RunnerJarCompatibilityCheckFast fastRunner = new RunnerJarCompatibilityCheckFast(javacg2Wrapper, jacgWrapper);
            if (skip) {
                // skip=true 不再无条件跳过写库：交给 RunnerWriteDb 校验 jar_info 与文件 hash，未变化才跳过，避免 jar 已变时用旧数据出报告
                jacgWrapper.setMainConfig(ConfigKeyEnum.CKE_SKIP_WRITE_DB_WHEN_JAR_NOT_MODIFIED, Boolean.TRUE.toString());
            }
            // 类级无主库模式：Fast 内部直接生成结果文件；失败时回退写 class-only 库
            if (noDbParserDir != null) {
                fastRunner.setNoDbParserOutputDir(noDbParserDir);
            }
            if (!fastRunner.run()) {
                vo.setSuccess(false);
                vo.setStatus(Constants.EXEC_STATUS_FAILED);
                List<CompatPreflightCheckItem> preflightItems = fastRunner.getPreflightCheckItems();
                if (preflightItems != null && !preflightItems.isEmpty()
                        && !com.adrninistrator.jacg.compatibility.handler.CompatibilityPreflightChecker.isAllPass(preflightItems)) {
                    List<Map<String, Object>> preflightMapList = new ArrayList<>();
                    CompatPreflightCheckItem firstFail = null;
                    for (CompatPreflightCheckItem item : preflightItems) {
                        preflightMapList.add(item.toMap());
                        if (firstFail == null && item.getStatus() == CompatPreflightCheckItem.StatusEnum.FAIL) {
                            firstFail = item;
                        }
                    }
                    checkTask.preflightItems = preflightMapList;
                    vo.setErrorMessage(firstFail == null ? "兼容性检查预检失败"
                            : "预检失败: [" + firstFail.getCode() + "] " + firstFail.getItem() + " - " + firstFail.getDetail()
                            + (firstFail.getSuggestion().isEmpty() ? "" : "（建议：" + firstFail.getSuggestion() + "）"));
                } else {
                    vo.setErrorMessage("兼容性检查执行失败（详见应用日志）");
                }
                markCheckFailed(checkTask, vo.getErrorMessage());
                return vo;
            }

            // 定位本次检查的结果目录（输出根目录下最新的时间戳目录）
            String resultDirPath = findLatestResultDir();
            if (resultDirPath == null) {
                vo.setSuccess(false);
                vo.setStatus(Constants.EXEC_STATUS_FAILED);
                vo.setErrorMessage("未找到兼容性检查结果目录");
                markCheckFailed(checkTask, vo.getErrorMessage());
                return vo;
            }
            vo.setResultDirPath(resultDirPath);

            // 执行分层聚合，生成AI分析包（0.分析总览.md + 2.决策单元_带预取证.md 等）
            RunnerJarCompatibilityCheckTriage triageRunner = new RunnerJarCompatibilityCheckTriage(jacgWrapper, resultDirPath);
            // 默认流程已保留方法级解析产物时，自动可达性判定复用该产物（不重新解析jar/不生成focused小库）
            triageRunner.setNoDbParserOutputDir(noDbParserDir);
            // 类级无主库模式：Triage 分析包取证也使用解析产物，不依赖 class-only H2
            if (noDbParserDir != null) {
                try {
                    NoDbCompatClassDataProvider noDbClassDataProvider = new NoDbCompatClassDataProvider(noDbParserDir);
                    noDbClassDataProvider.setProjectClassExpression(
                            com.adrninistrator.jacg.compatibility.ProjectClassExpression.from(jacgWrapper, resultDirPath));
                    noDbClassDataProvider.load();
                    triageRunner.setClassDataProvider(noDbClassDataProvider);
                } catch (Throwable e) {
                    logger.warn("构建无主库类级数据源失败，Triage 回退 class-only 数据库: projectId={}", projectId, e);
                    // 无主库模式下 class-only 库可能未构建；回退前按需补建，保证 Triage 有库可用
                    if (!classDbBuilt) {
                        classDbBuilt = buildClassOnlyDbFromNoDbParse(projectId, javacg2Wrapper, jacgWrapper, noDbParserDir);
                        if (!classDbBuilt) {
                            logger.warn("Triage 回退 class-only 数据库时补建失败: projectId={}", projectId);
                        }
                    }
                }
            }
            if (!triageRunner.run()) {
                vo.setSuccess(false);
                vo.setStatus(Constants.EXEC_STATUS_FAILED);
                vo.setErrorMessage("分层聚合并生成分析包失败（详见应用日志）");
                markCheckFailed(checkTask, vo.getErrorMessage());
                return vo;
            }

            // 类级升级基线报告（compat.baseline.dir 非空时）：1.* 列、8.升级删除清单、9.jar 变更、0.总览基线概况
            writeClassLevelBaselineReports(projectId, resultDirPath, jacgWrapper);
            // 机器可读结果：4.人工确认清单 + 8.升级删除清单（无基线时仅 4）
            CompatFindingsWriter.write(new File(resultDirPath));

            vo.setOverviewSummary(readOverviewSummary(resultDirPath));
            vo.setSuccess(true);
            vo.setStatus(Constants.EXEC_STATUS_COMPLETED);
            if (!methodLevelCheck) {
                // 方法级检查时完成标记移到方法级阶段之后（避免轮询提前看到completed而漏掉方法级结果）
                markCheckCompleted(checkTask, resultDirPath, vo.getOverviewSummary());
            }
            logger.info("兼容性分析执行完成: projectId={}, skip={}, resultDir={}, duration={}ms",
                    projectId, skip, resultDirPath, System.currentTimeMillis() - startTime);

            // 方法级深挖（传入deepDiveUnits时，检查出包后执行；深挖失败不影响检查结果——失败解耦设计）
            if (deepDiveUnits != null && !deepDiveUnits.isEmpty()) {
                // 显式深挖的 jar 推导仍使用 class-only 数据库；类级无主库模式下按需补建
                if (noDbParserDir != null && !classDbBuilt) {
                    classDbBuilt = buildClassOnlyDbFromNoDbParse(projectId, javacg2Wrapper, jacgWrapper, noDbParserDir);
                    if (!classDbBuilt) {
                        logger.warn("显式深挖需要 class-only 数据库，构建失败: projectId={}", projectId);
                    }
                }
                executeFocusedDeepDive(projectId, resultDirPath, jacgWrapper, deepDiveUnits, noDbParserDir, vo);
            }

            // 方法级检查（可选）：类级检查出包后执行完整模式检查（被调用方法/被使用字段存在性判定）
            // 失败解耦：方法级失败不影响类级检查结果，仅记录日志与提示信息
            if (methodLevelCheck) {
                executeMethodLevelCheck(projectId, projectDir, checkTask, vo, noDbParserDir, noDbEnvDbPath);
                // 方法级完成后 0.分析总览 可能已被基线/ABI 后处理更新；重新读取，避免完成态摘要仍是类级旧值
                String overviewDir = vo.getMethodLevelResultDirPath() != null ? vo.getMethodLevelResultDirPath() : resultDirPath;
                vo.setOverviewSummary(readOverviewSummary(overviewDir));
                markCheckCompleted(checkTask, resultDirPath, vo.getOverviewSummary());
            }
            return vo;
        } catch (Throwable e) {
            // 2026-10-16：捕获Throwable而非Exception。异步执行经FutureTask提交，Error（如NoClassDefFoundError）若不被捕获
            // 会被FutureTask吞掉（异步路径无人调用future.get()），执行记录将永远停留在running状态且无任何错误日志
            logger.error("执行兼容性分析失败: projectId={}, execId={}", projectId, checkTask.execId, e);
            vo.setSuccess(false);
            vo.setStatus(Constants.EXEC_STATUS_FAILED);
            vo.setErrorMessage("执行兼容性分析失败: " + e.getMessage());
            markCheckFailed(checkTask, vo.getErrorMessage());
            return vo;
        } finally {
            // 移除项目执行中标记（与提交时的putIfAbsent配对）
            compatCheckExecutingProjectMap.remove(projectId, checkTask);
            vo.setDuration(System.currentTimeMillis() - startTime);
        }
    }

    /**
     * 应用忽略包名/类名前缀：构造合并表达式后通过通用配置修改通道（projectService.updateProjectMerge）写入项目忽略EL配置
     * （复用唯一的通用写入通道，享受ElConfigValidator语法校验；忽略原因不写入配置文件注释——
     * 整值通道读写两侧均剥离##注释，原因记录在服务日志）
     * 已存在的前缀段自动跳过（按表达式段文本包含判断）
     *
     * @param projectId     项目ID
     * @param projectDir    项目目录路径
     * @param ignoreEntries 忽略的包名/类名前缀列表（包前缀必须以.结尾；类前缀写完整类名）
     * @param ignoreReason  忽略原因说明（记录在服务日志，可为空）
     */
    /**
     * 校验忽略前缀（2026-11-21）：
     * - 包前缀必须以 . 结尾，避免 com.foo 误伤 com.foobar；
     * - 类前缀请写完整类名（最后一段首字母大写或包含 $）；
     * - 不支持通配符 *（startsWith 语义下 * 会变成字面量，匹配不到预期类）。
     */
    static void validateIgnorePrefix(String prefix) {
        if (prefix.indexOf('*') >= 0) {
            throw new ExecuteException("忽略前缀不支持通配符 *，请写成包前缀（以.结尾）或完整类名: " + prefix);
        }
        if (prefix.endsWith(".")) {
            return;
        }
        String lastSegment = prefix.substring(prefix.lastIndexOf('.') + 1);
        boolean classLike = !lastSegment.isEmpty()
                && (Character.isUpperCase(lastSegment.charAt(0)) || lastSegment.indexOf('$') >= 0);
        if (!classLike) {
            throw new ExecuteException("包名前缀必须以 . 结尾（如 com.foo.），避免误伤同前缀的其他包: " + prefix
                    + "；类名前缀请写完整类名（如 com.foo.Bar）");
        }
    }

    private void applyIgnoreEntries(String projectId, String projectDir, List<String> ignoreEntries, String ignoreReason) {
        // 构造表达式段（服务端固定模式拼接，单引号拒绝）
        List<String> segmentList = new ArrayList<>();
        for (String entry : ignoreEntries) {
            if (StringUtils.isBlank(entry)) {
                continue;
            }
            String trimmed = entry.trim();
            if (trimmed.startsWith("#")) {
                continue;
            }
            if (trimmed.indexOf('\'') >= 0) {
                throw new ExecuteException("忽略的包名/类名前缀不能包含单引号: " + trimmed);
            }
            validateIgnorePrefix(trimmed);
            // 忽略包前缀/类前缀：被引用类名前缀匹配（包前缀必须以.结尾）
            segmentList.add("string.startsWith(ee_class_name, '" + trimmed + "')");
        }
        if (segmentList.isEmpty()) {
            throw new ExecuteException("忽略的包名/类名前缀列表中没有有效条目");
        }
        // 2026-10-23 T12：同一次请求内的重复前缀去重（保持顺序），避免写入重复表达式段
        segmentList = new ArrayList<>(new LinkedHashSet<>(segmentList));

        // 读取当前忽略表达式（EL配置读取时自动剥离##注释，得到纯表达式；文件不存在时为空）
        ConfigureWrapper readWrapper = new ConfigureWrapper(false, projectDir);
        String currentExpression = readWrapper.getElConfigText(ElConfigEnum.ECE_COMPATIBILITY_CHECK_IGNORE_CLASS_REFERENCE);
        if (currentExpression == null) {
            currentExpression = "";
        }

        // 合并：跳过已存在的前缀段（按表达式段文本包含判断）
        List<String> newSegmentList = new ArrayList<>();
        for (String segment : segmentList) {
            if (currentExpression.contains(segment)) {
                logger.info("忽略前缀已存在，跳过: projectId={}", projectId);
                continue;
            }
            newSegmentList.add(segment);
        }
        if (newSegmentList.isEmpty()) {
            logger.info("忽略前缀均已存在，无需写入: projectId={}", projectId);
            return;
        }
        String mergedExpression = StringUtils.isBlank(currentExpression)
                ? StringUtils.join(newSegmentList, " || ")
                : currentExpression + " || " + StringUtils.join(newSegmentList, " || ");

        // 走通用配置修改通道写入（读-合-写全部配置 + ElConfigValidator表达式校验 + ConfChecker检查）
        com.fasterxml.jackson.databind.node.ObjectNode arguments = OBJECT_MAPPER.createObjectNode();
        com.fasterxml.jackson.databind.node.ObjectNode elConfigNode = arguments.putObject("jacgElConfig");
        elConfigNode.put(ElConfigEnum.ECE_COMPATIBILITY_CHECK_IGNORE_CLASS_REFERENCE.name(), mergedExpression);
        projectService.updateProjectMerge(projectId, arguments);

        logger.info("已通过通用配置通道写入忽略前缀 {} 条（原因: {}）: projectId={}, 合并后表达式: {}",
                newSegmentList.size(), StringUtils.isBlank(ignoreReason) ? "未填写" : ignoreReason, projectId, mergedExpression);
    }

    // ============================================================
    // ============================================================
    // focused方法级深挖（deepDiveUnits参数）：检查出包后按指定决策单元生成方法级小库并做可达性判定，深挖失败不影响检查结果
    // ============================================================

    /**
     * 执行focused方法级深挖（检查出包后调用；失败仅记录日志不影响检查结果——失败解耦）
     *
     * @param projectId     项目ID
     * @param resultDirPath 检查结果目录路径（深挖报告写入其中的focused_db_report.md）
     * @param jacgWrapper   与检查一致的项目配置包装（连接项目主库）
     * @param deepDiveUnits 深挖单元列表（review/all范围关键字或 优先级|顶层入口类|缺失根包 格式单元key）
     * @param vo            执行结果（成功时写入focusedReportPath与focusedUnitNum）
     */
    private void executeFocusedDeepDive(String projectId, String resultDirPath, ConfigureWrapper jacgWrapper,
                                        List<String> deepDiveUnits, File noDbParserDir, CompatAnalysisVO vo) {
        try {
            // 解析深挖单元（范围关键字解析pack文件选单元；显式key校验格式）
            List<String> unitKeyList = CompatResultFileUtil.resolveDeepDiveUnits(new File(resultDirPath), deepDiveUnits);
            if (unitKeyList.isEmpty()) {
                logger.warn("方法级深挖：未解析到任何决策单元（检查结果目录={}），跳过深挖", resultDirPath);
                return;
            }

            // 合并模式执行focused方法级深挖（自动推导jar集合生成方法级小库+可达性判定+写报告）
            RunnerGenFocusedMethodDb focusedRunner = new RunnerGenFocusedMethodDb(jacgWrapper, resultDirPath, null);
            // 已有无主库解析产物时复用，避免显式深挖重新生成 focused 小库（291 jar 约 4–5 分钟）
            if (noDbParserDir != null && noDbParserDir.isDirectory()) {
                focusedRunner.setNoDbParserOutputDir(noDbParserDir);
            }
            focusedRunner.setUnitKeyList(unitKeyList);
            if (!focusedRunner.run()) {
                logger.warn("方法级深挖执行失败（不影响检查结果）: projectId={}, 单元数={}", projectId, unitKeyList.size());
                return;
            }
            // 显式 deepDiveUnits 不回写清单的问题：focused 完成后把可达性判定写回 4.人工确认清单
            CompatResultFileUtil.writeReachabilityToChecklist(new File(resultDirPath), focusedRunner.getUnitReachabilityVerdictMap());

            String reportPath = new File(resultDirPath, RunnerGenFocusedMethodDb.FOCUSED_DB_REPORT_FILE_NAME).getAbsolutePath();
            if (new File(reportPath).isFile()) {
                vo.setFocusedReportPath(reportPath);
                vo.setFocusedUnitNum(unitKeyList.size());
                logger.info("方法级深挖完成: projectId={}, 单元数={}, 报告={}", projectId, unitKeyList.size(), reportPath);
            } else {
                logger.warn("方法级深挖执行完成但未找到报告文件: {}", reportPath);
            }
        } catch (Exception e) {
            // 深挖失败不影响检查结果（失败解耦）：记录日志后返回
            logger.warn("方法级深挖执行异常（不影响检查结果）: projectId={}", projectId, e);
        }
    }

    // JDK环境库（以JDK目录为输入，支持首次执行）
    // ============================================================

    /**
     * 执行方法级检查（类级快速检查+出包完成后调用；失败解耦——方法级失败不影响类级检查结果）
     *
     * <p>优先走无主库索引；按结果状态决定后续：
     * <ul>
     *   <li>成功 → 写 methodLevelResultDirPath；</li>
     *   <li>配置关闭 / 未知异常 → 回退完整主库（全量写库 + RunnerJarCompatibilityCheck）；</li>
     *   <li>前置条件缺失 / 堆不足 → 不回退，记录 methodLevelFallbackReason 并直接结束
     *       （避免无意义的 16–21 分钟写库）。</li>
     * </ul>
     *
     * @param projectId  项目ID
     * @param projectDir 项目目录路径
     * @param checkTask  检查执行记录（方法级结果目录/回退原因写入其中，供异步轮询查询）
     * @param vo         执行结果（成功时写入methodLevelResultDirPath；未执行/回退时写入methodLevelFallbackReason）
     */
    private void executeMethodLevelCheck(String projectId, String projectDir, CompatCheckExecTask checkTask, CompatAnalysisVO vo,
                                         File noDbParserDir, String noDbEnvDbPath) {
        // 优先走无主库索引（compat.nodb.mode!=db）；按结果状态决定是否回退完整主库路径
        String envDbPath = StringUtils.isNotBlank(noDbEnvDbPath) ? noDbEnvDbPath : findCompatEnvDbPath(projectDir);
        NoDbCheckOutcome outcome;
        if (!isNoDbMethodCheckEnabled(projectDir, projectId)) {
            outcome = NoDbCheckOutcome.of(NoDbCheckStatusEnum.DISABLED, "已配置 compat.nodb.mode=db");
        } else if (StringUtils.isBlank(vo.getResultDirPath())) {
            outcome = NoDbCheckOutcome.of(NoDbCheckStatusEnum.PRECONDITION_MISSING, "缺少类级检查结果目录");
        } else if (StringUtils.isBlank(envDbPath)) {
            outcome = NoDbCheckOutcome.of(NoDbCheckStatusEnum.PRECONDITION_MISSING, "未找到兼容模式JDK环境库");
        } else {
            outcome = runNoDbMethodLevelCheck(projectId, projectDir, vo.getResultDirPath(), envDbPath, noDbParserDir);
        }
        if (outcome.isSuccess()) {
            vo.setMethodLevelResultDirPath(vo.getResultDirPath());
            checkTask.methodLevelResultDirPath = vo.getResultDirPath();
            compatCheckRecordService.updateMethodLevelResult(checkTask.execId, vo.getResultDirPath());
            return;
        }
        String reason = outcome.getReason();
        checkTask.methodLevelFallbackReason = reason;
        vo.setMethodLevelFallbackReason(reason);
        if (outcome.getStatus() == NoDbCheckStatusEnum.HEAP_INSUFFICIENT) {
            // 堆不足时给出可直接执行的下一步，避免用户只看到“最大堆”而误判
            vo.setNextAction("release_memory");
        }
        // 持久化，服务重启后 query_execution_status 仍可看到回退原因
        compatCheckRecordService.updateMethodLevelFallbackReason(checkTask.execId, reason);
        if (outcome.isFallbackToFullDb()) {
            // 配置关闭或未知异常：保留原有安全网，回退完整主库模式
            logger.warn("方法级检查改用完整主库模式: projectId={}, status={}, reason={}", projectId, outcome.getStatus(), reason);
            executeMethodLevelCheckFull(projectId, projectDir, checkTask, vo);
            return;
        }
        // 确定性不可用（前置条件缺失/堆不足）：不回退完整主库，避免 16–21 分钟的无谓写库
        String message = "方法级检查未执行：" + reason + "；未回退完整主库模式，类级检查结果不受影响";
        vo.setMessage(message);
        logger.warn("{} projectId={}, status={}", message, projectId, outcome.getStatus());
    }

    /**
     * 无主库解析线程数：项目显式配置 parse.thread.num>1 时沿用，否则默认 4
     */
    private String resolveNoDbParseThreadNum(String projectDir, String projectId) {
        try {
            Integer threadNum = new ConfigureWrapper(false, projectDir).getMainConfig(ConfigKeyEnum.CKE_PARSE_THREAD_NUM);
            if (threadNum != null && threadNum > 1) {
                return String.valueOf(threadNum);
            }
        } catch (Exception e) {
            logger.warn("读取 parse.thread.num 失败，无主库解析按默认线程数处理: projectId={}", projectId, e);
        }
        return "4";
    }

    private boolean isNoDbMethodCheckEnabled(String projectDir, String projectId) {
        return getNoDbMode(projectDir, projectId).isUseMethodCheckNoDb();
    }

    /**
     * 是否保留无主库解析产物（compat.nodb.mode=nodb）
     */
    private boolean isNoDbParseRetainEnabled(String projectDir, String projectId) {
        return getNoDbMode(projectDir, projectId).isRetainParse();
    }

    private CompatNoDbModeEnum getNoDbMode(String projectDir, String projectId) {
        try {
            return CompatNoDbModeEnum.get(new ConfigureWrapper(false, projectDir));
        } catch (Exception e) {
            logger.warn("读取 compat.nodb.mode 失败，按默认 {} 处理: projectId={}", CompatNoDbModeEnum.NODB.getMode(), projectId, e);
            return CompatNoDbModeEnum.NODB;
        }
    }

    /**
     * 执行无主库方法级解析，返回解析产物目录（只解析，不构建索引、不写结果）。
     * 供类级检查复用同一份解析产物构建 class-only 数据库。
     */
    private File runNoDbMethodParse(String projectId, String projectDir) throws Exception {
        return runNoDbMethodParse(projectId, projectDir, null);
    }

    private File runNoDbMethodParse(String projectId, String projectDir, File resultDir) throws Exception {
        File parseRoot = resolveNoDbParseRoot(resultDir, projectId);
        if (parseRoot.exists() && !deleteDirRecursively(parseRoot)) {
            String errorMsg = "删除旧无主库解析目录失败（可能被其他进程/索引占用）: " + parseRoot.getAbsolutePath()
                    + "；请先停止服务或手动清理该目录后重试";
            logger.error(errorMsg);
            throw new ExecuteException(errorMsg);
        }
        if (!parseRoot.mkdirs() && !parseRoot.isDirectory()) {
            throw new ExecuteException("创建无主库解析目录失败: " + parseRoot.getAbsolutePath());
        }
        JavaCG2ConfigureWrapper parseWrapper = new JavaCG2ConfigureWrapper(false, projectDir);
        parseWrapper.setMainConfig(JavaCG2ConfigKeyEnum.CKE_PARSE_ONLY_CLASS_MODE, Boolean.FALSE.toString());
        parseWrapper.setMainConfig(JavaCG2ConfigKeyEnum.CKE_PARSE_METHOD_CALL_TYPE_VALUE, Boolean.FALSE.toString());
        // 项目显式设置 parse.thread.num>1 时沿用；否则默认 4（291 jar 实测 1→4 约 1.17 倍）
        parseWrapper.setMainConfig(JavaCG2ConfigKeyEnum.CKE_PARSE_THREAD_NUM,
                resolveNoDbParseThreadNum(projectDir, projectId));
        parseWrapper.setMainConfig(JavaCG2ConfigKeyEnum.CKE_OUTPUT_ROOT_PATH, parseRoot.getAbsolutePath());
        JavaCG2Entry javaCG2Entry = new JavaCG2Entry(parseWrapper);
        // 与 RunnerWriteDb 写库时保持相同的注解属性格式（类型+值），否则 class_annotation 等文件列数不同，
        // 无法复用同一份解析产物构建 class-only 数据库
        javaCG2Entry.getExtensionsManager().setAnnotationAttributesFormatter(new AnnotationAttributesFormatter());
        if (!javaCG2Entry.run()) {
            throw new ExecuteException("无主库方法级解析失败");
        }
        File parserDir = findParserOutputDir(parseRoot);
        if (parserDir == null) {
            throw new ExecuteException("未找到无主库方法级解析产物: " + parseRoot.getAbsolutePath());
        }
        logger.info("无主库方法级解析完成: projectId={}, parseDir={}", projectId, parserDir.getAbsolutePath());
        return parserDir;
    }

    /**
     * 用已有方法级解析产物构建 class-only 数据库（不解析 jar、只写类级表）
     */
    private boolean buildClassOnlyDbFromNoDbParse(String projectId, JavaCG2ConfigureWrapper javacg2Wrapper,
                                                  ConfigureWrapper jacgWrapper, File parserDir) {
        try {
            jacgWrapper.setMainConfig(ConfigKeyEnum.CKE_SKIP_WRITE_DB_WHEN_JAR_NOT_MODIFIED, Boolean.FALSE.toString());
            RunnerWriteDbOnlyClassMode writer = new RunnerWriteDbOnlyClassMode(javacg2Wrapper, jacgWrapper);
            writer.configSkipCallJavaCG2(new JavaCG2OutputInfo(parserDir.getAbsolutePath(), ".txt"),
                    parserDir.getAbsolutePath() + File.separator);
            writer.setWriteOnlyClassTables(true);
            boolean success = writer.run();
            if (success) {
                logger.info("class-only 数据库已由方法级解析产物构建: projectId={}, parseDir={}",
                        projectId, parserDir.getAbsolutePath());
            }
            return success;
        } catch (Throwable e) {
            logger.error("用方法级解析产物构建 class-only 数据库失败: projectId={}", projectId, e);
            return false;
        }
    }

    /**
     * 无主库方法级检查核心：解析产物 + CompatNoDbIndex/ResultWriter，不写完整方法级主库。
     *
     * @return 检查结果（成功/失败状态与原因；调用方据此决定是否回退完整主库路径）
     */
    NoDbCheckOutcome runNoDbMethodLevelCheck(String projectId, String projectDir, String resultDirPath, String envDbPath) {
        return runNoDbMethodLevelCheck(projectId, projectDir, resultDirPath, envDbPath, null);
    }

    NoDbCheckOutcome runNoDbMethodLevelCheck(String projectId, String projectDir, String resultDirPath, String envDbPath,
                                             File providedParserDir) {
        if (StringUtils.isBlank(resultDirPath)) {
            logger.warn("无主库方法级检查缺少类级结果目录: projectId={}", projectId);
            return NoDbCheckOutcome.of(NoDbCheckStatusEnum.PRECONDITION_MISSING, "缺少类级检查结果目录");
        }
        // 按项目隔离解析目录，避免多项目/多实例并发时互相清理；server 内 COMPAT_CHECK_EXECUTOR 为单线程串行
        // 解析产物保留在输出根目录下（与 clearNoDbParseArtifacts 一致），供无主库 MCP 查询索引复用；检查成功后不再删除
        File resultDir = new File(resultDirPath);
        File parseRoot = resolveNoDbParseRoot(resultDir, projectId);
        boolean retainParse = isNoDbParseRetainEnabled(projectDir, projectId);
        boolean success = false;
        NoDbCheckOutcome outcome = null;
        try {
            // 类级检查前已完成方法级解析时直接复用；否则按原逻辑在方法级阶段解析
            File parserDir = providedParserDir;
            if (parserDir == null) {
                parserDir = runNoDbMethodParse(projectId, projectDir, resultDir);
            } else if (!parserDir.isDirectory()) {
                throw new ExecuteException("已有的无主库解析产物目录不存在: " + parserDir.getAbsolutePath());
            }
            long start = System.currentTimeMillis();
            if (StringUtils.isBlank(envDbPath)) {
                throw new ExecuteException("未找到兼容模式JDK环境库，无法执行无主库方法级检查");
            }
            // 堆预检：按解析产物方法数估算检查索引需求，不足时快速失败（避免索引加载中途 OOM 后回退完整主库）
            outcome = checkNoDbHeap(projectId, parserDir);
            if (outcome != null) {
                return outcome;
            }
            ConfigureWrapper indexWrapper = new ConfigureWrapper(false, projectDir);
            Integer depthConfig = indexWrapper.getMainConfig(ConfigCompatKeyEnum.CKE_COMPAT_TRACE_DEPTH_LIMIT);
            int depth = depthConfig == null || depthConfig <= 0 ? Integer.MAX_VALUE : depthConfig;

            // 检查+查询合并：在同一次 method_call 扫描中构建 MCP 查询索引（堆不足时跳过，改为首次查询时构建）
            boolean mergeQueryIndex = retainParse
                    && Runtime.getRuntime().maxMemory() >= NODB_MERGE_MIN_HEAP_BYTES;
            CompatNoDbQueryIndex queryIndex = null;
            CompatNoDbIndex index = null;
            try (ElManager elManager = new ElManager(indexWrapper, ElConfigEnum.values(), resultDirPath)) {
                // 不合并查询索引时不需要 methodInfoBySimpleKey/parsedMethodHashSet，可显著降低检查阶段堆占用
                index = new CompatNoDbIndex(parserDir, new File(envDbPath), depth, elManager,
                        false, mergeQueryIndex);
                index.setProjectClassExpression(new com.adrninistrator.jacg.compatibility.ProjectClassExpression(elManager));
                index.load();
                if (mergeQueryIndex) {
                    queryIndex = new CompatNoDbQueryIndex(index);
                    // 先构建完整查询索引：结果记录的“调用点可达性(自动)”列需要在写出时按完整 method_call
                    // 反查调用方；若边检查边构建，写出阶段 callNum 仍为 0，会导致该列全部误判为“全图零调用方”
                    try {
                        queryIndex.build(parserDir);
                    } catch (Exception e) {
                        // 索引构建失败不应阻断检查：降级为“证据不足（未构建方法级查询索引）”
                        logger.warn("构建无主库查询索引失败，检查继续（可达性列将输出证据不足）: projectId={}", projectId, e);
                        queryIndex = null;
                    }
                }
                new CompatNoDbResultWriter(index, parserDir, new File(resultDirPath), queryIndex).write();
                // 方法/字段级结果附加升级前基线列（compat.baseline.dir 非空时）
                enrichMethodLevelBaseline(projectId, resultDirPath, indexWrapper);
                if (queryIndex != null) {
                    // 检查已完成，释放检查专用数据，仅保留查询所需结构后交给查询服务缓存
                    index.slimForQuery();
                }
            }

            // 记录解析产物位置，供无主库 MCP 查询索引按项目复用（内容变化即视为新结果，旧内存索引自动失效）
            if (retainParse) {
                String pointerContent = writeNoDbParsePointer(projectDir, parserDir, resultDirPath);
                if (queryIndex != null && compatNoDbQueryService != null && index != null) {
                    compatNoDbQueryService.putIndex(projectId, pointerContent, parserDir, index, queryIndex);
                }
            } else {
                logger.info("按配置不保留无主库解析产物（compat.nodb.mode=nodb-no-retain），methodLevelDb 固定查询将不可用: projectId={}",
                        projectId);
            }
            success = true;
            logger.info("无主库方法级检查完成: projectId={}, resultDir={}, parseDir={}, parseSize={}MB, retainParse={}, mergeQueryIndex={}, duration={}ms",
                    projectId, resultDirPath, parserDir.getAbsolutePath(), genDirSize(parseRoot) / 1024 / 1024,
                    retainParse, queryIndex != null, System.currentTimeMillis() - start);
            return NoDbCheckOutcome.ok();
        } catch (OutOfMemoryError e) {
            // 前置估算未覆盖到的 OOM：不再回退完整主库（代价 16–21 分钟），直接失败并提示增大堆
            String reason = genNoDbHeapReason("索引加载时发生 OutOfMemoryError", countMethodLines(parseRoot));
            outcome = NoDbCheckOutcome.of(NoDbCheckStatusEnum.HEAP_INSUFFICIENT, reason);
            logger.error("无主库方法级检查内存不足，未回退完整主库: projectId={}, reason={}", projectId, reason, e);
            return outcome;
        } catch (Throwable e) {
            outcome = NoDbCheckOutcome.of(NoDbCheckStatusEnum.FAILED, "无主库方法级检查执行异常: " + e.getMessage());
            logger.error("无主库方法级检查失败，回退完整主库路径: projectId={}", projectId, e);
            return outcome;
        } finally {
            // 堆不足时保留解析产物：增大堆后重跑无需重新解析；其余失败/不保留场景照常清理
            boolean keepParseForRetry = outcome != null && outcome.getStatus() == NoDbCheckStatusEnum.HEAP_INSUFFICIENT;
            if ((!success && !keepParseForRetry) || !retainParse) {
                // 失败或按配置不保留时清理解析产物与指针，避免后续查询使用不完整数据
                deleteDirRecursively(parseRoot);
                deleteFileQuietly(new File(projectDir, noDbPointerFileName()));
            }
        }
    }

    /**
     * 无主库方法级检查的堆预检
     *
     * @return null=堆足够可继续；非null=不足，返回失败结果
     */
    private NoDbCheckOutcome checkNoDbHeap(String projectId, File parserDir) {
        File methodInfoFile = new File(parserDir, "method_info.txt");
        long maxHeap = Runtime.getRuntime().maxMemory();
        if (NoDbHeapEstimator.isHeapSufficient(maxHeap, methodInfoFile)) {
            return null;
        }
        String reason = genNoDbHeapReason("解析产物方法数估算", NoDbHeapEstimator.countMethodLines(methodInfoFile));
        logger.warn("无主库方法级检查内存不足，跳过检查且不回退完整主库: projectId={}, reason={}", projectId, reason);
        return NoDbCheckOutcome.of(NoDbCheckStatusEnum.HEAP_INSUFFICIENT, reason);
    }

    // 生成堆不足的原因说明（含方法数、建议堆与实测值）
    private String genNoDbHeapReason(String scene, long methodCount) {
        Runtime runtime = Runtime.getRuntime();
        long maxHeapBytes = runtime.maxMemory();
        long usedHeapBytes = runtime.totalMemory() - runtime.freeMemory();
        long freeHeapBytes = Math.max(0, maxHeapBytes - usedHeapBytes);
        String heapHint = "；建议先调用 release_memory(projectId) 释放无主库查询索引/连接，或增大 -Xmx（291/391 jar 建议 4GB 起）";
        String heapText = String.format("当前最大堆 %dMB，已用 %dMB，剩余 %dMB",
                maxHeapBytes / 1024 / 1024, usedHeapBytes / 1024 / 1024, freeHeapBytes / 1024 / 1024);
        if (methodCount <= 0) {
            return String.format("%s：%s%s", scene, heapText, heapHint);
        }
        long requiredBytes = NoDbHeapEstimator.estimateRequiredBytes(methodCount);
        return String.format("%s：约 %d 个方法预计需要 %dMB；%s%s",
                scene, methodCount, requiredBytes / 1024 / 1024, heapText, heapHint);
    }

    // 统计解析产物目录下 method_info.txt 的方法数（目录下可能有 -output_javacg2 子目录）
    private long countMethodLines(File parseRoot) {
        long count = NoDbHeapEstimator.countMethodLines(new File(parseRoot, "method_info.txt"));
        if (count >= 0) {
            return count;
        }
        File[] children = parseRoot.listFiles(File::isDirectory);
        if (children != null) {
            for (File child : children) {
                count = NoDbHeapEstimator.countMethodLines(new File(child, "method_info.txt"));
                if (count >= 0) {
                    return count;
                }
            }
        }
        return 0L;
    }

    /**
     * 无主库解析产物目录：输出根目录下 `_jacg_o_nodb_parse/<instanceId>/<projectId>`
     * 与 clearNoDbParseArtifacts 使用同一路径规则；直接调用（无 configService）时回退到结果目录上一级
     */
    private File resolveNoDbParseRoot(String projectId) {
        String rootPath = configService != null ? configService.getOutputRootPath() : null;
        if (StringUtils.isBlank(rootPath)) {
            throw new ExecuteException("输出根目录未配置，无法确定无主库解析产物目录");
        }
        return new File(new File(new File(rootPath, NODB_PARSE_ROOT_DIR_NAME), noDbInstanceId()),
                StringUtils.defaultIfBlank(projectId, "default"));
    }

    private File resolveNoDbParseRoot(File resultDir, String projectId) {
        if (configService != null) {
            return resolveNoDbParseRoot(projectId);
        }
        String rootPath = resultDir.getParentFile().getAbsolutePath();
        return new File(new File(new File(rootPath, NODB_PARSE_ROOT_DIR_NAME), noDbInstanceId()),
                StringUtils.defaultIfBlank(projectId, "default"));
    }

    private String writeNoDbParsePointer(String projectDir, File parserDir, String resultDirPath) throws Exception {
        File pointerFile = new File(projectDir, noDbPointerFileName());
        String content = parserDir.getAbsolutePath() + "\n" + resultDirPath + "\n" + System.currentTimeMillis() + "\n";
        Files.write(pointerFile.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return content;
    }

    /**
     * 清理无主库解析产物与指针（新一次检查开始/项目删除时调用；仅清理本实例资源）
     */
    private void clearNoDbParseArtifacts(String projectDir, String projectId) {
        deleteFileQuietly(new File(projectDir, noDbPointerFileName()));
        if (configService == null) {
            return;
        }
        File parseDir = new File(new File(new File(configService.getOutputRootPath(), NODB_PARSE_ROOT_DIR_NAME),
                noDbInstanceId()), StringUtils.defaultIfBlank(projectId, "default"));
        if (parseDir.exists() && !deleteDirRecursively(parseDir)) {
            logger.error("清理无主库解析目录失败（可能被其他进程/索引占用）: {}", parseDir.getAbsolutePath());
        }
    }

    private void deleteFileQuietly(File file) {
        try {
            if (file.isFile()) {
                Files.deleteIfExists(file.toPath());
            }
        } catch (Exception e) {
            logger.warn("删除文件失败: {}", file.getAbsolutePath(), e);
        }
    }

    private File findParserOutputDir(File root) {
        File[] dirs = root.listFiles(File::isDirectory);
        if (dirs == null) {
            return null;
        }
        for (File dir : dirs) {
            if (new File(dir, "method_call.txt").isFile()) {
                return dir;
            }
        }
        return null;
    }

    private void executeMethodLevelCheckFull(String projectId, String projectDir, CompatCheckExecTask checkTask, CompatAnalysisVO vo) {
        try {
            // 方法级主库（独立于类级仅类主库，含method_call等方法级表；jar未变化时写库自动跳过）
            // app.name留空（与快速模式检查/分层聚合runner一致：表名固定为jacg_关键字，与静态分析表名命名空间隔离）
            String methodDbFilePath = projectDir + File.separator + "h2db" + File.separator + "jacg_method_level";
            ConfigureWrapper methodJacgWrapper = new ConfigureWrapper(false, projectDir);
            // 结果目录名带项目应用名前缀（便于区分不同项目的结果目录；只影响目录命名不影响表名）
            applyOutputDirFlag(methodJacgWrapper);
            methodJacgWrapper.useEmptyAppNameH2Db();
            methodJacgWrapper.setMainConfig(ConfigDbKeyEnum.CDKE_DB_H2_FILE_PATH, methodDbFilePath);
            // 检查结果输出到server输出根目录（与类级检查同一输出根目录，方法级结果为其中最新的时间戳目录）
            methodJacgWrapper.setMainConfig(ConfigKeyEnum.CKE_OUTPUT_ROOT_PATH, configService.getOutputRootPath());
            // jar未变化时跳过方法级主库写库（方法级主库独立跟踪jar文件变化）
            methodJacgWrapper.setMainConfig(ConfigKeyEnum.CKE_CHECK_JAR_FILE_UPDATED, Boolean.TRUE.toString());
            methodJacgWrapper.setMainConfig(ConfigKeyEnum.CKE_SKIP_WRITE_DB_WHEN_JAR_NOT_MODIFIED, Boolean.TRUE.toString());
            // 环境库：项目注册的环境库 + 确保包含兼容模式JDK环境库（方法级存在性判定需要方法/字段表，仅类模式库不满足）
            List<String> otherDbPathList = new ArrayList<>(readEnvDbConfActiveLines(new File(projectDir)));
            String compatEnvDbPath = findCompatEnvDbPath(projectDir);
            if (compatEnvDbPath == null) {
                throw new ExecuteException("未找到兼容模式JDK环境库，请传入jdkDir生成（仅类模式库不含方法/字段表，不适用于方法级检查）");
            }
            if (!otherDbPathList.contains(compatEnvDbPath)) {
                otherDbPathList.add(compatEnvDbPath);
            }
            methodJacgWrapper.setOtherConfigList(OtherConfigFileUseListEnum.OCFULE_COMPATIBILITY_OTHER_H2_DB_PATH, otherDbPathList);

            // 完整模式解析（非仅类模式，写入method_call等方法级表）
            // 不解析方法调用的参数类型与值（方法级检查仅需调用关系；实测开启时主库体积从约10GB膨胀至25GB+、写库耗时显著增加）
            // 解析输出与合并jar为一次性中间产物（写库完成后无需保留），输出到系统临时目录下的固定子目录，不落在应用目录；写库前清理上次残留
            File methodLevelWriteDir = new File(System.getProperty("java.io.tmpdir"), "jacg_method_level_write");
            if (!deleteDirRecursively(methodLevelWriteDir) && methodLevelWriteDir.exists()) {
                logger.warn("清理方法级写库临时目录失败: {}", methodLevelWriteDir.getAbsolutePath());
            }
            JavaCG2ConfigureWrapper methodJavacg2Wrapper = new JavaCG2ConfigureWrapper(false, projectDir);
            methodJavacg2Wrapper.setMainConfig(JavaCG2ConfigKeyEnum.CKE_PARSE_ONLY_CLASS_MODE, Boolean.FALSE.toString());
            methodJavacg2Wrapper.setMainConfig(JavaCG2ConfigKeyEnum.CKE_PARSE_METHOD_CALL_TYPE_VALUE, Boolean.FALSE.toString());
            methodJavacg2Wrapper.setMainConfig(JavaCG2ConfigKeyEnum.CKE_OUTPUT_ROOT_PATH, methodLevelWriteDir.getAbsolutePath());

            // 1. 全量主库写库（jar未变化时自动跳过；首次约20分钟，库体积大）
            RunnerWriteDb methodWriteDbRunner = new RunnerWriteDb(methodJavacg2Wrapper, methodJacgWrapper);
            if (!methodWriteDbRunner.run()) {
                throw new ExecuteException("方法级主库写库失败（详见应用日志）");
            }
            // 写库完成后清理中间产物目录（合并jar与解析输出文件，无需保留；失败路径不清理便于排查）
            if (!deleteDirRecursively(methodLevelWriteDir)) {
                logger.warn("清理方法级写库临时目录失败: {}", methodLevelWriteDir.getAbsolutePath());
            }

            // 2. 完整模式检查（传入javacg2配置包装，使解析忽略表达式判定与解析侧保持一致）
            RunnerJarCompatibilityCheck methodCheckRunner = new RunnerJarCompatibilityCheck(methodJacgWrapper);
            methodCheckRunner.setJavaCG2ConfigureWrapper(methodJavacg2Wrapper);
            if (!methodCheckRunner.run()) {
                throw new ExecuteException("方法级检查执行失败（详见应用日志）");
            }

            // 3. 结果目录（方法级检查为本次执行最后写结果目录的步骤，输出根目录下最新时间戳目录即其结果）
            String methodResultDirPath = findLatestResultDir();
            if (methodResultDirPath == null) {
                throw new ExecuteException("未找到方法级检查结果目录");
            }
            vo.setMethodLevelResultDirPath(methodResultDirPath);
            checkTask.methodLevelResultDirPath = methodResultDirPath;
            // 完整主库模式下同样附加升级前基线列（与无主库模式口径一致）
            enrichMethodLevelBaseline(projectId, methodResultDirPath, methodJacgWrapper);
            // 2026-10-18：持久化方法级结果目录（失败仅记日志不影响检查执行）
            compatCheckRecordService.updateMethodLevelResult(checkTask.execId, methodResultDirPath);
            logger.info("方法级检查完成: projectId={}, 结果目录={}", projectId, methodResultDirPath);
        } catch (Throwable e) {
            // 2026-10-16：捕获Throwable而非Exception。方法级写库的解析阶段可能抛Error（如依赖冲突的NoClassDefFoundError），
            // 若仅捕获Exception，Error会向上传播绕过失败解耦逻辑，导致整个执行记录无完成标记（永久running）
            // 失败解耦：方法级检查失败不影响类级检查结果
            logger.error("方法级检查执行失败（不影响类级检查结果）: projectId={}", projectId, e);
            checkTask.errorMessage = "方法级检查执行失败: " + e.getMessage();
            vo.setMessage("方法级检查执行失败: " + e.getMessage() + "（类级检查结果不受影响）");
        }
    }

    /**
     * 方法级检查的环境库解析（不传jdkDir时）：定位已存在的兼容模式JDK环境库并注册到项目
     * 找不到时抛出执行异常（提示传入jdkDir生成）
     *
     * @param projectId  项目ID
     * @param projectDir 项目目录路径
     */
    private void resolveMethodLevelEnvDb(String projectId, String projectDir) {
        String compatEnvDbPath = findCompatEnvDbPath(projectDir);
        if (compatEnvDbPath == null) {
            throw new ExecuteException("方法级检查需要兼容模式JDK环境库（含方法/字段表），当前项目未注册且缓存中不存在，"
                    + "请传入jdkDir生成（每JDK仅一次，约12分钟）");
        }
        registerEnvDbPath(projectId, projectDir, compatEnvDbPath);
    }

    /**
     * 类级检查的环境库解析（不传jdkDir时）：定位已存在的仅类模式/兼容模式JDK环境库并注册到项目
     * 类级与方法级检查均需要JDK环境库；仅类模式库生成更快体积更小，兼容模式库为超集可回退复用
     * 找不到时抛出执行异常（提示传入jdkDir生成）
     *
     * @param projectId  项目ID
     * @param projectDir 项目目录路径
     */
    private void resolveClassLevelEnvDb(String projectId, String projectDir) {
        String envDbPath = findClassLevelEnvDbPath(projectDir);
        if (envDbPath == null) {
            throw new ExecuteException("类级检查需要JDK环境库（消除java.*误报），当前项目未注册且缓存中不存在，"
                    + "请传入jdkDir生成（仅类模式，实测约6分钟）");
        }
        registerEnvDbPath(projectId, projectDir, envDbPath);
    }

    /**
     * 查找可用的兼容模式JDK环境库H2文件路径（不含.mv.db扩展名）
     * 优先级：项目已注册的兼容模式JDK库 > 由已注册的仅类模式JDK库推导（目录名去掉_oc后缀，兼容模式为超集） > 缓存目录中最新
     *
     * @param projectDir 项目目录路径
     * @return 兼容模式JDK环境库路径，未找到返回null
     */
    private String findCompatEnvDbPath(String projectDir) {
        // 已注册的兼容模式JDK环境库
        for (String line : readEnvDbConfActiveLines(new File(projectDir))) {
            if (checkCompatJdkEnvDbPath(line) && new File(line + JACGConstants.H2_FILE_EXT).isFile()) {
                return line;
            }
        }
        // 由已注册的仅类模式JDK环境库推导（路径中的目录名去掉_oc后缀）
        for (String line : readEnvDbConfActiveLines(new File(projectDir))) {
            if (line.contains(ENV_DB_OC_SUFFIX)) {
                String compatPath = StringUtils.replace(line, ENV_DB_OC_SUFFIX, "");
                if (checkCompatJdkEnvDbPath(compatPath) && new File(compatPath + JACGConstants.H2_FILE_EXT).isFile()) {
                    return compatPath;
                }
            }
        }
        // 缓存目录中最新的兼容模式JDK环境库（目录名以jdk_开头且无_oc后缀）
        File envDbRootDir = new File(configService.getOutputRootPath(), ENV_H2DB_ROOT_DIR_NAME);
        File[] cacheDirArray = envDbRootDir.listFiles(File::isDirectory);
        if (cacheDirArray != null) {
            Arrays.sort(cacheDirArray, Comparator.comparingLong(File::lastModified).reversed());
            for (File cacheDir : cacheDirArray) {
                String dirName = cacheDir.getName();
                if (dirName.startsWith("jdk_") && !dirName.endsWith(ENV_DB_OC_SUFFIX)
                        && !dirName.endsWith(ENV_DB_GENERATING_SUFFIX)
                        && new File(cacheDir, JDK_H2DB_FILE_NAME + JACGConstants.H2_FILE_EXT).isFile()) {
                    return new File(cacheDir, JDK_H2DB_FILE_NAME).getAbsolutePath();
                }
            }
        }
        return null;
    }

    /**
     * 查找可用的类级检查JDK环境库H2文件路径（不含.mv.db扩展名）
     * 优先级：项目已注册的仅类模式JDK库 > 缓存目录中最新仅类模式库 > 兼容模式库（超集回退）
     *
     * @param projectDir 项目目录路径
     * @return 类级检查可用的JDK环境库路径，未找到返回null
     */
    private String findClassLevelEnvDbPath(String projectDir) {
        List<String> envDbConfLines = readEnvDbConfActiveLines(new File(projectDir));
        // 1. 项目已注册的仅类模式JDK环境库
        for (String line : envDbConfLines) {
            if (checkClassJdkEnvDbPath(line) && new File(line + JACGConstants.H2_FILE_EXT).isFile()) {
                return line;
            }
        }
        // 2. 项目已注册的兼容模式JDK环境库（超集，可回退复用）
        for (String line : envDbConfLines) {
            if (checkCompatJdkEnvDbPath(line) && new File(line + JACGConstants.H2_FILE_EXT).isFile()) {
                return line;
            }
        }
        // 3. 由已注册的仅类模式JDK库推导兼容模式库
        for (String line : envDbConfLines) {
            if (line.contains(ENV_DB_OC_SUFFIX)) {
                String compatPath = StringUtils.replace(line, ENV_DB_OC_SUFFIX, "");
                if (checkCompatJdkEnvDbPath(compatPath) && new File(compatPath + JACGConstants.H2_FILE_EXT).isFile()) {
                    return compatPath;
                }
            }
        }
        // 4. 缓存目录中最新的仅类模式JDK环境库（优先于缓存中的兼容模式库，生成更快体积更小）
        File envDbRootDir = new File(configService.getOutputRootPath(), ENV_H2DB_ROOT_DIR_NAME);
        File[] cacheDirArray = envDbRootDir.listFiles(File::isDirectory);
        if (cacheDirArray != null) {
            Arrays.sort(cacheDirArray, Comparator.comparingLong(File::lastModified).reversed());
            for (File cacheDir : cacheDirArray) {
                String dirName = cacheDir.getName();
                if (dirName.startsWith("jdk_") && dirName.endsWith(ENV_DB_OC_SUFFIX)
                        && !dirName.endsWith(ENV_DB_GENERATING_SUFFIX)
                        && new File(cacheDir, JDK_H2DB_FILE_NAME + JACGConstants.H2_FILE_EXT).isFile()) {
                    return new File(cacheDir, JDK_H2DB_FILE_NAME).getAbsolutePath();
                }
            }
        }
        // 5. 回退缓存/已注册的兼容模式库（超集）
        return findCompatEnvDbPath(projectDir);
    }

    // 判断环境库路径是否为兼容模式JDK环境库（缓存目录名以jdk_开头且无_oc后缀）
    private boolean checkCompatJdkEnvDbPath(String envDbPath) {
        String dirName = getEnvDbCacheDirName(envDbPath);
        // 生成中的临时目录（_generating）不是可用库，生成完成后会被重命名，绝不能注册/复用
        return dirName.startsWith("jdk_") && !dirName.endsWith(ENV_DB_OC_SUFFIX)
                && !dirName.endsWith(ENV_DB_GENERATING_SUFFIX);
    }

    // 判断环境库路径是否为仅类模式JDK环境库（缓存目录名以jdk_开头且以_oc后缀结尾）
    private boolean checkClassJdkEnvDbPath(String envDbPath) {
        String dirName = getEnvDbCacheDirName(envDbPath);
        return dirName.startsWith("jdk_") && dirName.endsWith(ENV_DB_OC_SUFFIX)
                && !dirName.endsWith(ENV_DB_GENERATING_SUFFIX);
    }

    // 获取环境库路径对应的缓存目录名（兼容传入H2文件路径/不含扩展名路径/缓存目录路径）
    private String getEnvDbCacheDirName(String envDbPath) {
        String normalizedPath = StringUtils.replace(envDbPath, "\\", "/");
        String lastSegment = StringUtils.substringAfterLast(normalizedPath, "/");
        if (JDK_H2DB_FILE_NAME.equals(lastSegment) || lastSegment.endsWith(JACGConstants.H2_FILE_EXT)) {
            // 传入的是环境库H2文件路径，取上一级缓存目录名
            String parentPath = StringUtils.substringBeforeLast(normalizedPath, "/");
            return StringUtils.substringAfterLast(parentPath, "/");
        }
        return lastSegment;
    }

    /**
     * 准备JDK环境库：识别JDK目录；环境库已存在则注册后返回true（可继续执行检查）；
     * 未生成则异步启动生成任务（10分钟级）并返回false（本次跳过检查，通过query_execution_status(type=jdk_env_db)轮询至
     * completed后再次调用本工具执行检查）
     *
     * @param projectId  项目ID
     * @param projectDir 项目目录路径
     * @param jdkDir     JDK目录路径（JDK根目录/jmods目录/jre/lib目录）
     * @param vo         执行结果（写入jdkEnvDbPath、jdkEnvDbGenerated与异步生成任务信息）
     * @param compatMode 是否需要兼容模式环境库（true: 含方法/字段表，方法级检查需要，仅类模式库不满足；
     *                   false: 仅类模式，类级快速检查够用且生成更快体积更小）
     * @param jmodProgramPath 回退使用的jmod程序路径（可选；javacg2默认用Java直接读取jmod，仅在需要回退时使用）
     * @return true: 环境库已就绪，可继续执行检查；false: 生成任务已启动/进行中，本次跳过检查
     */
    private boolean prepareJdkEnvDb(String projectId, String projectDir, String jdkDir, CompatAnalysisVO vo, boolean compatMode,
                                    String jmodProgramPath) {
        // 1. 识别JDK目录形态并计算缓存目录（JDK版本+根目录路径hash+模式标志，同一JDK重复传入时复用，跨项目共享）
        //    compatMode=false（类级检查）：优先仅类模式库（_oc）> 兼容模式旧库（超集回退复用）> 仅类模式目录（新生成）
        //    compatMode=true（方法级检查）：优先兼容模式库（无后缀），不存在则生成兼容模式库（不回退仅类模式——不含方法/字段表）
        ResolvedJdkEnvDb resolvedJdkEnvDb = resolveJdkEnvDb(jdkDir, compatMode);
        File sourceDir = resolvedJdkEnvDb.sourceDir;
        String jdkVersion = resolvedJdkEnvDb.jdkVersion;
        String cacheDirName = resolvedJdkEnvDb.cacheDirName;
        File jdkCacheDir = resolvedJdkEnvDb.jdkCacheDir;
        File h2DbMvFile = new File(jdkCacheDir, JDK_H2DB_FILE_NAME + JACGConstants.H2_FILE_EXT);
        String h2DbFilePath = new File(jdkCacheDir, JDK_H2DB_FILE_NAME).getAbsolutePath();
        vo.setJdkEnvDbPath(h2DbFilePath);

        // 2. 环境库已存在：注册后直接继续执行检查（复用路径，秒级）
        if (h2DbMvFile.isFile()) {
            // 语义：jdkEnvDbGenerated=true 表示库已生成可用；生成中/刚提交时为 false（配 generationStatus=running）
            vo.setJdkEnvDbGenerated(true);
            logger.info("JDK环境库已存在，直接复用（{}）: {}", cacheDirName.endsWith(ENV_DB_OC_SUFFIX) ? "仅类模式" : "兼容模式",
                    h2DbMvFile.getAbsolutePath());
            // 注册到项目环境库配置（未注册时追加；JDK库放最后，追加天然满足）
            registerEnvDbPath(projectId, projectDir, h2DbFilePath);
            return true;
        }

        // 3. 未生成：内存中记录了该JDK执行中的生成任务时结束并提醒（不重复生成；任务刚提交时临时目录可能尚未创建）
        JdkEnvDbGenTask runningTask = runningJdkEnvDbGenTaskMap.get(cacheDirName);
        if (runningTask != null) {
            vo.setJdkEnvDbGenerated(false);
            fillGenerationInfo(vo, runningTask);
            vo.setMessage("该JDK环境正在解析中（generationExecId=" + runningTask.execId
                    + "），请通过 query_execution_status（type=jdk_env_db）轮询，生成完成（status=completed）后再次调用本工具执行检查");
            return false;
        }

        // 3.5 生成临时目录存在但内存中无执行中任务：服务重启或上次生成失败的中断残留，清理后重新生成
        File generatingDir = new File(jdkCacheDir.getParentFile(), cacheDirName + ENV_DB_GENERATING_SUFFIX);
        if (generatingDir.isDirectory()) {
            logger.info("清理JDK环境库生成中断残留的临时目录: {}", generatingDir.getAbsolutePath());
            deleteDirRecursively(generatingDir);
        }

        // 4. 异步启动生成（首次执行：jmod解包+解析+写库为10分钟级，异步执行避免长时间占用同步调用）
        String execId = IdGenerator.generateId();
        File logFile = new File(new File(new File(Constants.LOG_DIR), projectId), "jdk_env_db_" + execId + ".log");
        // 记录调用方指定的jmod程序路径（为空时由javacg2按jmod文件所在目录自动推导）
        JdkEnvDbGenTask task = new JdkEnvDbGenTask(execId, projectId, jdkDir, jdkVersion, cacheDirName,
                sourceDir.getAbsolutePath(), h2DbFilePath, logFile.getAbsolutePath(), compatMode,
                StringUtils.trimToNull(jmodProgramPath));
        if (runningJdkEnvDbGenTaskMap.putIfAbsent(cacheDirName, task) != null) {
            // 并发兜底：另一请求刚启动同一JDK的生成
            vo.setJdkEnvDbGenerated(false);
            fillGenerationInfo(vo, runningJdkEnvDbGenTaskMap.get(cacheDirName));
            return false;
        }
        jdkEnvDbGenTaskMap.put(execId, task);
        // 2026-10-18：持久化running状态任务记录（失败仅记日志不影响任务执行）
        com.github.adrninistrator.jacgserver.model.entity.JdkEnvDbGenRecord envDbRecord =
                new com.github.adrninistrator.jacgserver.model.entity.JdkEnvDbGenRecord();
        envDbRecord.setExecId(task.execId);
        envDbRecord.setProjectId(task.projectId);
        envDbRecord.setJdkDir(task.jdkDir);
        envDbRecord.setJdkVersion(task.jdkVersion);
        envDbRecord.setCacheDirName(task.cacheDirName);
        envDbRecord.setSourceDirPath(task.sourceDirPath);
        envDbRecord.setEnvDbPath(task.envDbPath);
        envDbRecord.setLogFilePath(task.logFilePath);
        envDbRecord.setCompatMode(task.compatMode);
        envDbRecord.setJmodProgramPath(task.jmodProgramPath);
        envDbRecord.setStartTime(new Date(task.startTime));
        jdkEnvDbRecordService.saveRunning(envDbRecord);
        JDK_ENV_DB_EXECUTOR.submit(() -> doGenerateJdkEnvDb(task));

        vo.setJdkEnvDbGenerated(false);
        fillGenerationInfo(vo, task);
        vo.setMessage("JDK环境库生成已异步启动（generationExecId=" + execId + "，"
                + (compatMode ? "兼容模式，含方法/字段表，预计约12分钟" : "仅类模式，预计约6分钟") + "），"
                + "请通过 query_execution_status（type=jdk_env_db）轮询，生成完成（status=completed）后再次调用本工具（可不传jdkDir）执行检查");
        logger.info("JDK环境库生成任务已异步启动: execId={}, jdkDir={}, 版本={}, 模式={}, 目标文件={}",
                execId, jdkDir, jdkVersion, compatMode ? "兼容模式" : "仅类模式", h2DbFilePath);
        return false;
    }

    /**
     * 识别JDK目录形态并计算环境库缓存目录
     *
     * @param jdkDir JDK目录路径（JDK根目录/jmods目录/jre/lib目录）
     * @return 识别结果（JDK根目录、解析源目录、版本、缓存目录名、缓存目录）
     */
    private ResolvedJdkEnvDb resolveJdkEnvDb(String jdkDir) {
        // 类级快速检查：优先仅类模式库，可回退兼容模式旧库（超集）
        return resolveJdkEnvDb(jdkDir, false);
    }

    /**
     * 识别JDK目录形态并计算环境库缓存目录
     *
     * @param jdkDir     JDK目录路径（JDK根目录/jmods目录/jre/lib目录）
     * @param compatMode true: 需要兼容模式库（方法级检查用，不回退仅类模式）；false: 优先仅类模式库（类级检查用，可回退兼容模式）
     * @return 识别结果（JDK根目录、解析源目录、版本、缓存目录名、缓存目录）
     */
    private ResolvedJdkEnvDb resolveJdkEnvDb(String jdkDir, boolean compatMode) {
        // 识别JDK目录形态，得到JDK根目录与解析源目录
        File jdkInputDir = new File(jdkDir);
        if (!jdkInputDir.isDirectory()) {
            throw new ProjectNotFoundException("JDK目录不存在: " + jdkDir);
        }
        File jdkRootDir;
        File sourceDir;
        if (new File(jdkInputDir, "jmods").isDirectory()) {
            // JDK9+根目录：使用jmods目录（runner内部自动调jmod解包）
            jdkRootDir = jdkInputDir;
            sourceDir = new File(jdkInputDir, "jmods");
        } else if (new File(jdkInputDir, "jre/lib").isDirectory()) {
            // JDK8根目录：使用jre/lib目录（rt.jar等所在目录）
            jdkRootDir = jdkInputDir;
            sourceDir = new File(jdkInputDir, "jre/lib");
        } else if ("jmods".equalsIgnoreCase(jdkInputDir.getName())) {
            // 直接传入jmods目录
            jdkRootDir = jdkInputDir.getParentFile();
            sourceDir = jdkInputDir;
        } else if ("lib".equalsIgnoreCase(jdkInputDir.getName()) && jdkInputDir.getParentFile() != null
                && "jre".equalsIgnoreCase(jdkInputDir.getParentFile().getName())) {
            // 直接传入jre/lib目录
            jdkRootDir = jdkInputDir.getParentFile().getParentFile();
            sourceDir = jdkInputDir;
        } else {
            throw new ProjectNotFoundException("无法识别JDK目录（需为JDK根目录、jmods目录或jre/lib目录）: " + jdkDir);
        }

        // 计算缓存目录（JDK版本+根目录路径hash+模式标志，同一JDK重复传入时复用，跨项目共享）
        // 模式标志：_oc后缀=仅类模式（快速检查对环境库仅查询class_info/jar_info，生成不含方法/字段表）；无后缀=兼容模式（含方法/字段表，方法级检查需要）
        String jdkVersion = readJdkVersion(jdkRootDir);
        String baseCacheDirName = "jdk_" + (StringUtils.isBlank(jdkVersion) ? "unknown" : jdkVersion)
                + "_" + genPathHash(jdkRootDir);
        File envDbRootDir = new File(configService.getOutputRootPath(), ENV_H2DB_ROOT_DIR_NAME);
        File ocCacheDir = new File(envDbRootDir, baseCacheDirName + ENV_DB_OC_SUFFIX);
        File legacyCacheDir = new File(envDbRootDir, baseCacheDirName);
        File ocH2DbMvFile = new File(ocCacheDir, JDK_H2DB_FILE_NAME + JACGConstants.H2_FILE_EXT);
        File legacyH2DbMvFile = new File(legacyCacheDir, JDK_H2DB_FILE_NAME + JACGConstants.H2_FILE_EXT);
        File jdkCacheDir;
        if (compatMode) {
            // 兼容模式（方法级检查用）：使用兼容模式目录（已存在则复用，不存在则生成兼容模式库，不回退仅类模式——其不含方法/字段表）
            jdkCacheDir = legacyCacheDir;
        } else if (ocH2DbMvFile.isFile()) {
            // 仅类模式环境库已生成
            jdkCacheDir = ocCacheDir;
        } else if (legacyH2DbMvFile.isFile()) {
            // 回退复用兼容模式旧库（超集：含快速检查所需的class_info/jar_info及方法/字段表）
            jdkCacheDir = legacyCacheDir;
            logger.info("仅类模式JDK环境库不存在，回退复用兼容模式环境库（超集）: {}", legacyCacheDir.getAbsolutePath());
        } else {
            // 两者均不存在：按仅类模式目录生成（生成走_generating临时目录，旧残留目录在发布时清理）
            jdkCacheDir = ocCacheDir;
        }
        String cacheDirName = jdkCacheDir.getName();
        return new ResolvedJdkEnvDb(jdkRootDir, sourceDir, jdkVersion, cacheDirName, jdkCacheDir);
    }

    @Override
    public List<Map<String, Object>> listJdkEnvDbInfo() {
        List<Map<String, Object>> infoList = new ArrayList<>();
        File envDbRootDir = new File(configService.getOutputRootPath(), ENV_H2DB_ROOT_DIR_NAME);
        File[] cacheDirArray = envDbRootDir.listFiles(File::isDirectory);
        if (cacheDirArray == null || cacheDirArray.length == 0) {
            return infoList;
        }
        // 按目录名倒序（最新的JDK版本在前）
        Arrays.sort(cacheDirArray, Comparator.comparing(File::getName).reversed());
        for (File cacheDir : cacheDirArray) {
            String cacheDirName = cacheDir.getName();
            // 解析生成模式（目录名后缀_oc=仅类模式，无后缀=兼容模式）；生成中的临时目录名带_generating后缀，解析前先剥离
            String nameWithoutGenerating = cacheDirName.endsWith(ENV_DB_GENERATING_SUFFIX)
                    ? cacheDirName.substring(0, cacheDirName.length() - ENV_DB_GENERATING_SUFFIX.length()) : cacheDirName;
            boolean onlyClassMode = nameWithoutGenerating.endsWith(ENV_DB_OC_SUFFIX);
            String nameWithoutMode = onlyClassMode
                    ? nameWithoutGenerating.substring(0, nameWithoutGenerating.length() - ENV_DB_OC_SUFFIX.length()) : nameWithoutGenerating;
            // 解析版本（目录名格式：jdk_{版本}_{路径hash}，版本中可含.，取jdk_后到最后一个_之前）
            String jdkVersion = nameWithoutMode.startsWith("jdk_") && nameWithoutMode.lastIndexOf('_') > 4
                    ? nameWithoutMode.substring(4, nameWithoutMode.lastIndexOf('_')) : null;
            File h2DbMvFile = new File(cacheDir, JDK_H2DB_FILE_NAME + JACGConstants.H2_FILE_EXT);
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("cacheDirName", cacheDirName);
            info.put("jdkVersion", jdkVersion);
            // 生成模式：仅类模式=快速检查用（不含方法/字段表，生成快/库小）；兼容模式=含方法/字段表（完整版检查可用）
            info.put("genMode", onlyClassMode ? "only_class" : "compat");
            info.put("cacheDirPath", cacheDir.getAbsolutePath());
            info.put("envDbPath", new File(cacheDir, JDK_H2DB_FILE_NAME).getAbsolutePath());
            info.put("dbFileExists", h2DbMvFile.isFile());
            info.put("dbFileSizeMb", h2DbMvFile.isFile() ? h2DbMvFile.length() / 1024 / 1024 : 0);
            info.put("lastModified", h2DbMvFile.isFile()
                    ? IdGenerator.formatTime(h2DbMvFile.lastModified()) : null);
            // 生成任务状态（进行中的任务优先显示；否则显示最近一次生成任务状态；生成中的临时目录按去除后缀的最终目录名查询）
            JdkEnvDbGenTask runningTask = runningJdkEnvDbGenTaskMap.get(nameWithoutGenerating);
            if (runningTask != null) {
                info.put("generationStatus", runningTask.status);
                info.put("generationExecId", runningTask.execId);
            } else {
                JdkEnvDbGenTask latestTask = null;
                for (JdkEnvDbGenTask task : jdkEnvDbGenTaskMap.values()) {
                    if (!nameWithoutGenerating.equals(task.cacheDirName)) {
                        continue;
                    }
                    if (latestTask == null || task.startTime > latestTask.startTime) {
                        latestTask = task;
                    }
                }
                if (latestTask != null) {
                    info.put("generationStatus", latestTask.status);
                    info.put("generationExecId", latestTask.execId);
                }
            }
            info.put("referencedProjects", findReferencingProjects(nameWithoutGenerating));
            infoList.add(info);
        }
        return infoList;
    }

    @Override
    public Map<String, Object> planJdkEnvDb(String jdkDir) {
        if (StringUtils.isBlank(jdkDir)) {
            throw new ExecuteException("plan操作需要指定jdkDir");
        }
        String trimmedJdkDir = jdkDir.trim();
        // 类级：优先仅类模式（可回退兼容模式旧库）；方法级：必须兼容模式
        ResolvedJdkEnvDb classLevelResolved = resolveJdkEnvDb(trimmedJdkDir, false);
        ResolvedJdkEnvDb methodLevelResolved = resolveJdkEnvDb(trimmedJdkDir, true);

        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("jdkDir", trimmedJdkDir);
        plan.put("jdkRootDir", classLevelResolved.jdkRootDir.getAbsolutePath());
        plan.put("jdkVersion", classLevelResolved.jdkVersion);
        plan.put("sourceDir", classLevelResolved.sourceDir.getAbsolutePath());
        plan.put("classLevel", genJdkEnvDbPlanEntry(classLevelResolved, "类级快速检查约6分钟"));
        plan.put("methodLevel", genJdkEnvDbPlanEntry(methodLevelResolved, "方法级检查约12分钟"));

        boolean classLevelReady = Boolean.TRUE.equals(((Map<?, ?>) plan.get("classLevel")).get("dbFileExists"));
        boolean methodLevelReady = Boolean.TRUE.equals(((Map<?, ?>) plan.get("methodLevel")).get("dbFileExists"));
        plan.put("classLevelReady", classLevelReady);
        plan.put("methodLevelReady", methodLevelReady);
        // 下一步动作：已就绪则无需传jdkDir；否则传入jdkDir触发生成（首次生成只启动任务，需轮询）
        if (classLevelReady && methodLevelReady) {
            plan.put("nextAction", "call_compat_check_without_jdk_dir");
            plan.put("nextActionHint", "类级/方法级环境库均已存在，可直接调用 compat_gen_analysis_pack(projectId) 执行检查");
        } else if (methodLevelReady) {
            plan.put("nextAction", "call_compat_check_without_jdk_dir");
            plan.put("nextActionHint", "兼容模式环境库已存在（类级可直接复用），可直接调用 compat_gen_analysis_pack(projectId)");
        } else {
            plan.put("nextAction", "call_compat_check_with_jdk_dir_and_poll_generation");
            plan.put("nextActionHint", "方法级需要兼容模式环境库：调用 compat_gen_analysis_pack(projectId, jdkDir=...) 会先异步生成"
                    + "（返回 generationExecId），用 query_execution_status(type=jdk_env_db) 轮询完成后再调用一次检查");
        }
        return plan;
    }

    // 生成单个维度的环境库计划条目
    private Map<String, Object> genJdkEnvDbPlanEntry(ResolvedJdkEnvDb resolvedJdkEnvDb, String estimatedCost) {
        File h2DbMvFile = new File(resolvedJdkEnvDb.jdkCacheDir, JDK_H2DB_FILE_NAME + JACGConstants.H2_FILE_EXT);
        File generatingDir = new File(resolvedJdkEnvDb.jdkCacheDir.getParentFile(),
                resolvedJdkEnvDb.cacheDirName + ENV_DB_GENERATING_SUFFIX);
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("genMode", resolvedJdkEnvDb.cacheDirName.endsWith(ENV_DB_OC_SUFFIX) ? "only_class" : "compat");
        entry.put("cacheDirName", resolvedJdkEnvDb.cacheDirName);
        entry.put("cacheDirPath", resolvedJdkEnvDb.jdkCacheDir.getAbsolutePath());
        entry.put("envDbPath", new File(resolvedJdkEnvDb.jdkCacheDir, JDK_H2DB_FILE_NAME).getAbsolutePath());
        entry.put("dbFileExists", h2DbMvFile.isFile());
        entry.put("dbFileSizeMb", h2DbMvFile.isFile() ? h2DbMvFile.length() / 1024 / 1024 : 0);
        entry.put("generating", generatingDir.isDirectory());
        entry.put("estimatedCost", estimatedCost);
        return entry;
    }

    @Override
    public Map<String, Object> deleteJdkEnvDb(String jdkDir, String envDbPath) {
        if (StringUtils.isBlank(jdkDir) && StringUtils.isBlank(envDbPath)) {
            throw new ExecuteException("需要指定jdkDir或envDbPath（二选一）");
        }

        // 定位缓存目录（jdkDir按识别规则定位，最终目录不存在时回退到生成中的临时目录；envDbPath支持H2文件路径/缓存目录路径/缓存目录名）
        File jdkCacheDir;
        String cacheDirName;
        if (StringUtils.isNotBlank(jdkDir)) {
            ResolvedJdkEnvDb resolvedJdkEnvDb = resolveJdkEnvDb(jdkDir.trim());
            jdkCacheDir = resolvedJdkEnvDb.jdkCacheDir;
            cacheDirName = resolvedJdkEnvDb.cacheDirName;
            if (!jdkCacheDir.isDirectory()) {
                // 最终目录不存在时尝试生成中的临时目录（正在生成时删除会被拒绝；中断残留时可删除）
                File generatingDir = new File(jdkCacheDir.getParentFile(), cacheDirName + ENV_DB_GENERATING_SUFFIX);
                if (generatingDir.isDirectory()) {
                    jdkCacheDir = generatingDir;
                    cacheDirName = generatingDir.getName();
                }
            }
        } else {
            String trimmedPath = envDbPath.trim();
            File inputFile = new File(trimmedPath);
            if (!inputFile.isAbsolute()) {
                // 相对路径按缓存目录名处理
                inputFile = new File(new File(configService.getOutputRootPath(), ENV_H2DB_ROOT_DIR_NAME), trimmedPath);
            }
            if (inputFile.isDirectory()) {
                jdkCacheDir = inputFile;
            } else {
                jdkCacheDir = inputFile.getParentFile();
            }
            if (jdkCacheDir == null || !jdkCacheDir.isDirectory() || !jdkCacheDir.getParentFile().getName().equals(ENV_H2DB_ROOT_DIR_NAME)) {
                throw new ProjectNotFoundException("无法定位JDK环境库缓存目录: " + envDbPath
                        + "（可传jdkDir、缓存目录路径/名称或envDbPath，可先通过manage_jdk_env_db(action=list)查询）");
            }
            cacheDirName = jdkCacheDir.getName();
        }
        if (!jdkCacheDir.isDirectory()) {
            throw new ProjectNotFoundException("JDK环境库缓存目录不存在: " + jdkCacheDir.getAbsolutePath()
                    + "（可先通过manage_jdk_env_db(action=list)查询现有缓存）");
        }

        // 安全检查：生成任务进行中时拒绝删除（目录名可能带_generating后缀，按去除后缀的最终目录名检查）
        String nameForTaskCheck = cacheDirName.endsWith(ENV_DB_GENERATING_SUFFIX)
                ? cacheDirName.substring(0, cacheDirName.length() - ENV_DB_GENERATING_SUFFIX.length()) : cacheDirName;
        if (runningJdkEnvDbGenTaskMap.get(nameForTaskCheck) != null) {
            throw new ExecuteException("该JDK环境库正在生成中（execId=" + runningJdkEnvDbGenTaskMap.get(nameForTaskCheck).execId + "），不能删除");
        }
        // 安全检查：有兼容性检查正在执行时拒绝删除（可能占用环境库连接）
        if (!compatCheckExecutingProjectMap.isEmpty()) {
            CompatCheckExecTask executingTask = compatCheckExecutingProjectMap.values().iterator().next();
            throw new ExecuteException("有兼容性检查正在执行（projectId=" + executingTask.projectId
                    + "，execId=" + executingTask.execId + "），可能占用环境库连接，请等待执行完成后再删除");
        }

        // 删除前清理引用项目的环境库注册行（路径失效会导致后续检查体检FAIL；按去除后缀的最终目录名匹配注册行）
        List<String> cleanedProjects = removeEnvDbRegistration(nameForTaskCheck);

        // 统计缓存目录大小并删除
        long freedBytes = genDirSize(jdkCacheDir);
        boolean deleted = deleteDirRecursively(jdkCacheDir);
        if (!deleted) {
            throw new ExecuteException("删除JDK环境库缓存目录失败（可能有文件被占用）: " + jdkCacheDir.getAbsolutePath());
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("cacheDirName", cacheDirName);
        result.put("cacheDirPath", jdkCacheDir.getAbsolutePath());
        result.put("envDbPath", new File(jdkCacheDir, JDK_H2DB_FILE_NAME).getAbsolutePath());
        result.put("freedBytes", freedBytes);
        result.put("freedMb", freedBytes / 1024 / 1024);
        result.put("cleanedProjects", cleanedProjects);
        result.put("message", "已删除JDK环境库缓存目录与 " + cleanedProjects.size()
                + " 个项目的注册行；再次使用时可通过 compat_gen_analysis_pack 传入jdkDir重新生成");
        logger.info("已删除JDK环境库缓存: {}, 释放{}MB, 清理项目注册行{}", jdkCacheDir.getAbsolutePath(),
                freedBytes / 1024 / 1024, cleanedProjects);
        return result;
    }

    // 查找环境库配置中包含指定缓存目录的全部项目ID
    private List<String> findReferencingProjects(String cacheDirName) {
        List<String> projectIdList = new ArrayList<>();
        File projectConfDir = new File(configService.getProjectConfDir());
        File[] projectDirArray = projectConfDir.listFiles(File::isDirectory);
        if (projectDirArray == null) {
            return projectIdList;
        }
        for (File projectDir : projectDirArray) {
            if (readEnvDbConfActiveLines(projectDir).stream().anyMatch(line -> line.contains(cacheDirName))) {
                projectIdList.add(projectDir.getName());
            }
        }
        return projectIdList;
    }

    // 移除全部项目环境库配置中包含指定缓存目录的注册行（删除环境库时顺带清理，避免失效路径）
    private List<String> removeEnvDbRegistration(String cacheDirName) {
        List<String> cleanedProjects = new ArrayList<>();
        File projectConfDir = new File(configService.getProjectConfDir());
        File[] projectDirArray = projectConfDir.listFiles(File::isDirectory);
        if (projectDirArray == null) {
            return cleanedProjects;
        }
        for (File projectDir : projectDirArray) {
            File envDbConfFile = new File(projectDir, InputDirEnum.IDE_COMPATIBILITY.getDirName() + File.separator + "other_h2_db_path.properties");
            if (!envDbConfFile.isFile()) {
                continue;
            }
            try {
                List<String> lines = Files.readAllLines(envDbConfFile.toPath(), StandardCharsets.UTF_8);
                List<String> remainLines = new ArrayList<>();
                boolean changed = false;
                for (String line : lines) {
                    if (!line.trim().isEmpty() && !line.trim().startsWith("#") && line.contains(cacheDirName)) {
                        changed = true;
                        continue;
                    }
                    remainLines.add(line);
                }
                if (changed) {
                    Files.write(envDbConfFile.toPath(), remainLines, StandardCharsets.UTF_8);
                    cleanedProjects.add(projectDir.getName());
                }
            } catch (Exception e) {
                logger.warn("清理项目环境库注册行失败 {}", envDbConfFile.getAbsolutePath(), e);
            }
        }
        return cleanedProjects;
    }

    // 读取项目环境库配置的非注释行
    private List<String> readEnvDbConfActiveLines(File projectDir) {
        File envDbConfFile = new File(projectDir, InputDirEnum.IDE_COMPATIBILITY.getDirName() + File.separator + "other_h2_db_path.properties");
        List<String> activeLines = new ArrayList<>();
        if (!envDbConfFile.isFile()) {
            return activeLines;
        }
        try {
            for (String line : Files.readAllLines(envDbConfFile.toPath(), StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty() && !trimmed.startsWith("#")
                        && !trimmed.contains(ENV_DB_GENERATING_SUFFIX)) {
                    activeLines.add(trimmed);
                }
            }
        } catch (Exception e) {
            logger.warn("读取项目环境库配置失败 {}", envDbConfFile.getAbsolutePath(), e);
        }
        return activeLines;
    }

    // 统计目录总大小（字节，递归）
    private long genDirSize(File dir) {
        long size = 0;
        File[] fileArray = dir.listFiles();
        if (fileArray == null) {
            return size;
        }
        for (File file : fileArray) {
            if (file.isDirectory()) {
                size += genDirSize(file);
            } else {
                size += file.length();
            }
        }
        return size;
    }

    // 递归删除目录
    private boolean deleteDirRecursively(File dir) {
        File[] fileArray = dir.listFiles();
        if (fileArray != null) {
            for (File file : fileArray) {
                if (file.isDirectory()) {
                    if (!deleteDirRecursively(file)) {
                        return false;
                    }
                } else if (!file.delete()) {
                    logger.warn("删除文件失败: {}", file.getAbsolutePath());
                    return false;
                }
            }
        }
        boolean deleted = dir.delete();
        if (!deleted) {
            logger.warn("删除目录失败: {}", dir.getAbsolutePath());
        }
        return deleted;
    }

    // 显式关闭配置包装持有的 H2 数据源，避免 Windows 下文件句柄阻止临时目录删除
    private void closeWrapperDb(ConfigureWrapper configureWrapper, String name) {
        try {
            if (configureWrapper != null && configureWrapper.getDbOperWrapper() != null
                    && !configureWrapper.getDbOperWrapper().getDbOperator().isClosed()) {
                configureWrapper.getDbOperWrapper().getDbOperator().closeDs(this);
                logger.info("已关闭JDK环境库生成使用的数据库连接: {}", name);
            }
        } catch (Exception e) {
            logger.warn("关闭JDK环境库生成使用的数据库连接失败: {}", name, e);
        }
    }

    // JDK环境库识别结果（识别JDK形态后计算出的缓存目录信息）
    private static class ResolvedJdkEnvDb {
        // JDK根目录
        private final File jdkRootDir;
        // 解析源目录（jmods或jre/lib）
        private final File sourceDir;
        // JDK版本（release文件解析，可能为null）
        private final String jdkVersion;
        // 缓存目录名
        private final String cacheDirName;
        // 缓存目录
        private final File jdkCacheDir;

        private ResolvedJdkEnvDb(File jdkRootDir, File sourceDir, String jdkVersion, String cacheDirName, File jdkCacheDir) {
            this.jdkRootDir = jdkRootDir;
            this.sourceDir = sourceDir;
            this.jdkVersion = jdkVersion;
            this.cacheDirName = cacheDirName;
            this.jdkCacheDir = jdkCacheDir;
        }
    }

    /**
     * 执行JDK环境库生成任务（异步线程）
     * 生成期间写入临时目录（目录名带"正在执行"后缀），成功后重命名为最终目录名原子发布，中断/失败残留不会被误复用；
     * 生成过程库侧日志通过ExecutionLoggerManager重定向到任务日志文件
     */
    private void doGenerateJdkEnvDb(JdkEnvDbGenTask task) {
        String logId = "jdk_env_db_" + task.execId;
        File logParentDir = new File(task.logFilePath).getParentFile();
        if (!logParentDir.isDirectory() && !logParentDir.mkdirs()) {
            logger.warn("创建生成任务日志目录失败: {}", logParentDir);
        }
        ExecutionLoggerManager.createLogger(logId, task.logFilePath);

        // 生成期间使用临时目录名（带"正在执行"后缀），生成完毕后重命名为最终目录名
        File finalCacheDir = new File(task.envDbPath).getParentFile();
        File jdkCacheDir = new File(finalCacheDir.getParentFile(),
                finalCacheDir.getName() + ENV_DB_GENERATING_SUFFIX);
        File h2MvFile = new File(jdkCacheDir, JDK_H2DB_FILE_NAME + JACGConstants.H2_FILE_EXT);

        try {
            if (!jdkCacheDir.isDirectory() && !jdkCacheDir.mkdirs()) {
                throw new ExecuteException("创建JDK环境库生成临时目录失败: " + jdkCacheDir);
            }
            logger.info("JDK环境库生成使用临时目录: {}", jdkCacheDir.getAbsolutePath());

            String tmpH2FilePath = new File(jdkCacheDir, JDK_H2DB_FILE_NAME).getAbsolutePath();

            // 生成环境库；两侧输出根目录指向临时生成目录，jmod解包中间目录与runner输出均不污染应用目录
            // 生成模式由任务决定：仅类模式（类级快速检查用，仅解析类与类的注解，不含方法/字段表，生成快体积小）
            // 或兼容模式（方法级检查用，含方法/字段表；仅类模式优先级高于RunnerGenEnvH2Db内部的兼容模式设置）
            JavaCG2ConfigureWrapper envJavacg2Wrapper = new JavaCG2ConfigureWrapper(false, null);
            envJavacg2Wrapper.setMainConfig(JavaCG2ConfigKeyEnum.CKE_OUTPUT_ROOT_PATH, jdkCacheDir.getAbsolutePath());
            envJavacg2Wrapper.setMainConfig(JavaCG2ConfigKeyEnum.CKE_PARSE_ONLY_CLASS_MODE,
                    task.compatMode ? Boolean.FALSE.toString() : Boolean.TRUE.toString());
            if (StringUtils.isNotBlank(task.jmodProgramPath)) {
                // 回退jmod程序：javacg2优先用Java直接读取jmod，仅在Java方式不支持或配置了合并目录忽略表达式时使用
                envJavacg2Wrapper.setMainConfig(JavaCG2ConfigKeyEnum.CKE_JMOD_PROGRAM_PATH, task.jmodProgramPath);
                logger.info("JDK环境库生成回退使用jmod程序: {}", task.jmodProgramPath);
            }
            ConfigureWrapper envJacgWrapper = new ConfigureWrapper(false, null);
            envJacgWrapper.setMainConfig(ConfigKeyEnum.CKE_OUTPUT_ROOT_PATH, jdkCacheDir.getAbsolutePath());
            RunnerGenEnvH2Db genEnvH2DbRunner = new RunnerGenEnvH2Db(envJavacg2Wrapper, envJacgWrapper,
                    task.sourceDirPath, tmpH2FilePath);
            if (!genEnvH2DbRunner.run()) {
                throw new ExecuteException("生成JDK环境库失败（详见任务日志），JDK目录: " + task.jdkDir);
            }
            // 显式关闭数据源，避免 rename/删除临时目录时被 Windows 文件句柄占用
            closeWrapperDb(envJacgWrapper, "envJacgWrapper");
            if (!h2MvFile.isFile()) {
                throw new ExecuteException("生成JDK环境库后未找到H2数据库文件: " + h2MvFile.getAbsolutePath());
            }

            // 原子发布：重命名临时目录为最终目录名（仅成功后对外可见，避免半成品被误复用）
            if (finalCacheDir.isDirectory()) {
                deleteDirRecursively(finalCacheDir);
            }
            if (!jdkCacheDir.renameTo(finalCacheDir)) {
                throw new ExecuteException("发布JDK环境库目录失败: " + finalCacheDir);
            }
            // 成功发布后，若临时目录仍存在（Windows 文件句柄延迟等），再清理一次，避免残留 _generating
            if (jdkCacheDir.exists()) {
                logger.info("清理JDK环境库生成成功后的临时目录: {}", jdkCacheDir.getAbsolutePath());
                boolean deleted = deleteDirRecursively(jdkCacheDir);
                // Windows 下 H2 文件句柄可能延迟释放，最多重试 3 次
                for (int retry = 1; !deleted && retry <= 3; retry++) {
                    try {
                        Thread.sleep(500L);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    deleted = deleteDirRecursively(jdkCacheDir);
                }
                if (!deleted) {
                    logger.warn("清理JDK环境库生成成功后的临时目录失败，将在服务启动/下次生成前重试: {}",
                            jdkCacheDir.getAbsolutePath());
                }
            }

            task.status = Constants.EXEC_STATUS_COMPLETED;
            task.endTime = System.currentTimeMillis();
            // 2026-10-18：持久化任务状态（失败仅记日志不影响任务执行）
            jdkEnvDbRecordService.markCompleted(task.execId, task.endTime);
            logger.info("JDK环境库生成任务完成: execId={}, 文件={}, 耗时{}ms, 版本{}",
                    task.execId, finalCacheDir.getAbsolutePath(), task.endTime - task.startTime, task.jdkVersion);

            // 生成成功后注册到项目环境库配置（失败不影响任务状态，可再次调用检查工具触发注册）
            try {
                String projectDir = configService.getProjectConfDir() + File.separator + task.projectId;
                registerEnvDbPath(task.projectId, projectDir, task.envDbPath);
            } catch (Exception e) {
                logger.warn("注册JDK环境库到项目配置失败（可再次调用compat_gen_analysis_pack触发注册）: execId={}", task.execId, e);
            }
        } catch (Throwable e) {
            // 2026-10-16：捕获Throwable而非Exception，避免Error被FutureTask吞掉导致任务状态永久停留在running（同doExecuteCompatAnalysis）
            task.status = Constants.EXEC_STATUS_FAILED;
            task.endTime = System.currentTimeMillis();
            task.errorMessage = e.getMessage();
            // 2026-10-18：持久化任务状态（失败仅记日志不影响任务执行）
            jdkEnvDbRecordService.markFailed(task.execId, task.endTime, task.errorMessage);
            logger.error("JDK环境库生成任务失败: execId={}", task.execId, e);
            // 清理生成失败的临时目录（无复用价值，残留的临时目录下次生成前也会被清理）
            deleteDirRecursively(jdkCacheDir);
        } finally {
            ExecutionLoggerManager.removeLogger(logId);
            runningJdkEnvDbGenTaskMap.remove(task.cacheDirName);
            // 任务结束后再兜底清理一次 *_generating（启动清理只处理历史残留）
            cleanupStaleGeneratingDirs();
        }
    }

    // 填充异步生成任务信息到执行结果VO
    private void fillGenerationInfo(CompatAnalysisVO vo, JdkEnvDbGenTask task) {
        vo.setGenerationExecId(task.execId);
        vo.setGenerationStatus(task.status);
        vo.setLogFilePath(task.logFilePath);
        vo.setJmodProgramPath(task.jmodProgramPath);
    }

    @Override
    public JdkEnvDbGenVO queryJdkEnvDbGeneration(String execId) {
        if (StringUtils.isBlank(execId)) {
            return null;
        }
        JdkEnvDbGenTask task = jdkEnvDbGenTaskMap.get(execId.trim());
        return task == null ? null : genJdkEnvDbGenVO(task);
    }

    @Override
    public List<JdkEnvDbGenVO> listRecentJdkEnvDbGenerations(int maxNum) {
        List<JdkEnvDbGenTask> taskList = new ArrayList<>(jdkEnvDbGenTaskMap.values());
        taskList.sort(Comparator.comparingLong((JdkEnvDbGenTask task) -> task.startTime).reversed());
        List<JdkEnvDbGenVO> voList = new ArrayList<>();
        for (JdkEnvDbGenTask task : taskList) {
            if (voList.size() >= maxNum) {
                break;
            }
            voList.add(genJdkEnvDbGenVO(task));
        }
        return voList;
    }

    // ============================================================
    // 兼容性检查执行记录（executeCompatAnalysis 每次实际执行检查时记录，供统一状态查询）
    // ============================================================

    @Override
    public CompatCheckExecVO queryCompatCheckExecution(String execId) {
        if (StringUtils.isBlank(execId)) {
            return null;
        }
        CompatCheckExecTask task = compatCheckTaskMap.get(execId.trim());
        return task == null ? null : genCompatCheckExecVO(task, true);
    }

    @Override
    public CompatCheckExecVO queryLatestCompatCheckExecution(String projectId) {
        if (StringUtils.isBlank(projectId)) {
            return null;
        }
        CompatCheckExecTask latest = null;
        for (CompatCheckExecTask task : compatCheckTaskMap.values()) {
            if (!projectId.equals(task.projectId)) {
                continue;
            }
            if (latest == null || task.startTime > latest.startTime) {
                latest = task;
            }
        }
        return latest == null ? null : genCompatCheckExecVO(latest, true);
    }

    /*
        2026-10-18：从数据库恢复持久化的执行记录到内存注册表（服务启动时调用）
        服务重启时仍在running的记录已在CompatCheckRecordService.restoreAfterRestart中标记为失败（中断）
        仅恢复查询所需字段；恢复的任务不进入执行互斥注册表
     */
    public void restorePersistedRecords() {
        try {
            java.util.List<com.github.adrninistrator.jacgserver.model.entity.CompatCheckExecutionRecord> records =
                    compatCheckRecordService.restoreAfterRestart();
            int restored = 0;
            for (com.github.adrninistrator.jacgserver.model.entity.CompatCheckExecutionRecord record : records) {
                if (record.getExecId() == null || compatCheckTaskMap.containsKey(record.getExecId())) {
                    continue;
                }
                CompatCheckExecTask task = new CompatCheckExecTask(record.getExecId(), record.getProjectId(),
                        Boolean.TRUE.equals(record.getSkipWriteDb()),
                        record.getStartTime() != null ? record.getStartTime().getTime() : 0L);
                task.status = record.getStatus() != null ? record.getStatus() : Constants.EXEC_STATUS_FAILED;
                if (record.getEndTime() != null) {
                    task.endTime = record.getEndTime().getTime();
                }
                task.resultDirPath = record.getResultDirPath();
                task.methodLevelResultDirPath = record.getMethodLevelResultDirPath();
                task.methodLevelFallbackReason = record.getMethodLevelFallbackReason();
                task.overviewSummary = record.getOverviewSummary();
                task.errorMessage = record.getErrorMessage();
                compatCheckTaskMap.put(task.execId, task);
                restored++;
            }
            if (restored > 0) {
                logger.info("兼容性检查执行记录恢复完成: 恢复记录数={}", restored);
            }
        } catch (Exception e) {
            logger.warn("恢复兼容性检查执行记录失败（执行状态查询将仅显示本次服务期间的执行）", e);
        }
    }

    @Override
    public Map<String, Object> queryLastParsedJdkInfo() {
        Map<String, Object> result = new LinkedHashMap<>();
        // 最近一次生成任务（含running/failed，供页面展示当前执行状态；无任务时不返回该组字段）
        putLatestJdkEnvDbGenerationInfo(result);
        // 1. 数据库记录：最近一条成功生成的兼容模式环境库（记录含生成时间，语义最准确）
        com.github.adrninistrator.jacgserver.model.entity.JdkEnvDbGenRecord record = jdkEnvDbRecordService.queryLatestCompletedCompat();
        if (record != null) {
            boolean dbFileExists = record.getEnvDbPath() != null
                    && new File(record.getEnvDbPath() + JACGConstants.H2_FILE_EXT).isFile();
            result.put("found", true);
            result.put("source", "db_record");
            result.put("jdkVersion", record.getJdkVersion());
            result.put("jdkDir", record.getJdkDir());
            result.put("cacheDirName", record.getCacheDirName());
            result.put("envDbPath", record.getEnvDbPath());
            result.put("dbFileExists", dbFileExists);
            result.put("lastSuccessTime", record.getEndTime() != null ? IdGenerator.formatTime(record.getEndTime().getTime()) : null);
            result.put("message", dbFileExists
                    ? "上次解析的JDK（最近一次成功生成的兼容模式环境库）"
                    : "存在生成记录但环境库文件已被删除，需要重新生成");
            return result;
        }
        // 2. 回退：缓存目录中最新兼容模式环境库（按H2文件修改时间；无生成任务记录的存量缓存）
        Map<String, Object> latestInfo = null;
        long latestTime = -1L;
        for (Map<String, Object> info : listJdkEnvDbInfo()) {
            if (!"compat".equals(info.get("genMode")) || !Boolean.TRUE.equals(info.get("dbFileExists"))) {
                continue;
            }
            File h2File = new File(String.valueOf(info.get("envDbPath")) + JACGConstants.H2_FILE_EXT);
            if (h2File.lastModified() > latestTime) {
                latestTime = h2File.lastModified();
                latestInfo = info;
            }
        }
        if (latestInfo != null) {
            result.put("found", true);
            result.put("source", "cache_dir");
            result.put("jdkVersion", latestInfo.get("jdkVersion"));
            result.put("jdkDir", null);
            result.put("cacheDirName", latestInfo.get("cacheDirName"));
            result.put("envDbPath", latestInfo.get("envDbPath"));
            result.put("dbFileExists", true);
            result.put("lastSuccessTime", latestInfo.get("lastModified"));
            result.put("message", "上次解析的JDK（缓存目录中最新兼容模式环境库；无生成任务记录）");
            return result;
        }
        result.put("found", false);
        result.put("message", "服务端尚未记录任何兼容模式JDK环境库，请提供JDK目录执行方法级检查（每JDK仅生成一次，约12分钟）");
        return result;
    }

    // 放入最近一次JDK环境库生成任务信息（供页面展示当前执行状态）
    private void putLatestJdkEnvDbGenerationInfo(Map<String, Object> result) {
        JdkEnvDbGenTask latestTask = null;
        for (JdkEnvDbGenTask task : jdkEnvDbGenTaskMap.values()) {
            if (latestTask == null || task.startTime > latestTask.startTime) {
                latestTask = task;
            }
        }
        if (latestTask == null) {
            return;
        }
        result.put("generationExecId", latestTask.execId);
        result.put("generationStatus", latestTask.status);
        result.put("generationJdkDir", latestTask.jdkDir);
        result.put("generationJdkVersion", latestTask.jdkVersion);
        result.put("generationStartTime", IdGenerator.formatTime(latestTask.startTime));
        result.put("generationEndTime", latestTask.endTime > 0 ? IdGenerator.formatTime(latestTask.endTime) : null);
        result.put("generationErrorMessage", latestTask.errorMessage);
        result.put("jmodProgramPath", latestTask.jmodProgramPath);
    }

    @Override
    public java.util.List<CompatCheckExecVO> queryCompatCheckExecutionHistory(String projectId) {
        java.util.List<CompatCheckExecVO> list = new java.util.ArrayList<>();
        for (CompatCheckExecTask task : compatCheckTaskMap.values()) {
            if (projectId.equals(task.projectId)) {
                list.add(genCompatCheckExecVO(task));
            }
        }
        // 按开始时间倒序（execId为毫秒级时间戳，最近在前）
        list.sort((a, b) -> Long.compare(Long.parseLong(b.getExecId()), Long.parseLong(a.getExecId())));
        return list;
    }

    /*
        2026-10-18：从数据库恢复持久化的JDK环境库生成任务记录到内存注册表（服务启动时调用）
        重启时仍在running的任务已在JdkEnvDbRecordService.restoreAfterRestart中标记为失败（中断）
        仅恢复查询所需字段；恢复的任务不进入运行中任务索引（runningJdkEnvDbGenTaskMap，无实际执行线程）
     */
    public void restorePersistedJdkEnvDbRecords() {
        try {
            java.util.List<com.github.adrninistrator.jacgserver.model.entity.JdkEnvDbGenRecord> records =
                    jdkEnvDbRecordService.restoreAfterRestart();
            int restored = 0;
            for (com.github.adrninistrator.jacgserver.model.entity.JdkEnvDbGenRecord record : records) {
                if (record.getExecId() == null || jdkEnvDbGenTaskMap.containsKey(record.getExecId())) {
                    continue;
                }
                JdkEnvDbGenTask task = new JdkEnvDbGenTask(record.getExecId(), record.getProjectId(), record.getJdkDir(),
                        record.getJdkVersion(), record.getCacheDirName(), record.getSourceDirPath(),
                        record.getEnvDbPath(), record.getLogFilePath(), Boolean.TRUE.equals(record.getCompatMode()),
                        record.getJmodProgramPath(),
                        record.getStartTime() != null ? record.getStartTime().getTime() : 0L);
                task.status = record.getStatus() != null ? record.getStatus() : Constants.EXEC_STATUS_FAILED;
                if (record.getEndTime() != null) {
                    task.endTime = record.getEndTime().getTime();
                }
                task.errorMessage = record.getErrorMessage();
                jdkEnvDbGenTaskMap.put(task.execId, task);
                restored++;
            }
            if (restored > 0) {
                logger.info("JDK环境库生成任务记录恢复完成: 恢复记录数={}", restored);
            }
        } catch (Exception e) {
            logger.warn("恢复JDK环境库生成任务记录失败（任务状态查询将仅显示本次服务期间的任务）", e);
        }
        cleanupStaleGeneratingDirs();
    }

    // 清理历史遗留的 *_generating 临时目录（无运行中任务时）
    private void cleanupStaleGeneratingDirs() {
        File envDbRootDir = new File(configService.getOutputRootPath(), ENV_H2DB_ROOT_DIR_NAME);
        File[] dirs = envDbRootDir.listFiles(File::isDirectory);
        if (dirs == null) {
            return;
        }
        for (File dir : dirs) {
            if (!dir.getName().endsWith(ENV_DB_GENERATING_SUFFIX)) {
                continue;
            }
            String finalName = dir.getName().substring(0,
                    dir.getName().length() - ENV_DB_GENERATING_SUFFIX.length());
            if (runningJdkEnvDbGenTaskMap.get(finalName) != null) {
                continue;
            }
            if (deleteDirRecursively(dir)) {
                logger.info("清理历史JDK环境库临时目录: {}", dir.getAbsolutePath());
            } else {
                logger.warn("清理历史JDK环境库临时目录失败: {}", dir.getAbsolutePath());
            }
        }
    }

    // 标记检查执行成功
    private void markCheckCompleted(CompatCheckExecTask task, String resultDirPath, String overviewSummary) {
        task.status = Constants.EXEC_STATUS_COMPLETED;
        task.endTime = System.currentTimeMillis();
        task.resultDirPath = resultDirPath;
        task.overviewSummary = overviewSummary;
        // 2026-10-18：持久化执行状态（失败仅记日志不影响检查结果）
        compatCheckRecordService.markCompleted(task.execId, task.endTime, resultDirPath, overviewSummary);
    }

    // 标记检查执行失败（task为null时忽略，对应检查未实际执行的路径）
    private void markCheckFailed(CompatCheckExecTask task, String errorMessage) {
        if (task == null) {
            return;
        }
        task.status = Constants.EXEC_STATUS_FAILED;
        task.endTime = System.currentTimeMillis();
        task.errorMessage = errorMessage;
        // 2026-10-18：持久化执行状态（失败仅记日志不影响检查结果）
        compatCheckRecordService.markFailed(task.execId, task.endTime, errorMessage);
    }

    // 检查执行记录转查询VO（历史列表不计算下一步建议，避免逐条读取结果文件）
    private CompatCheckExecVO genCompatCheckExecVO(CompatCheckExecTask task) {
        return genCompatCheckExecVO(task, false);
    }

    // 检查执行记录转查询VO（includeNextActions=true 时计算完成后的下一步建议动作）
    private CompatCheckExecVO genCompatCheckExecVO(CompatCheckExecTask task, boolean includeNextActions) {
        CompatCheckExecVO vo = new CompatCheckExecVO();
        vo.setExecId(task.execId);
        vo.setProjectId(task.projectId);
        vo.setStatus(task.status);
        vo.setStartTime(IdGenerator.formatTime(task.startTime));
        vo.setEndTime(task.endTime > 0 ? IdGenerator.formatTime(task.endTime) : null);
        vo.setDuration((task.endTime > 0 ? task.endTime : System.currentTimeMillis()) - task.startTime);
        vo.setSkipWriteDb(task.skipWriteDb);
        vo.setResultDirPath(task.resultDirPath);
        vo.setMethodLevelResultDirPath(task.methodLevelResultDirPath);
        vo.setMethodLevelFallbackReason(task.methodLevelFallbackReason);
        vo.setOverviewSummary(task.overviewSummary);
        vo.setErrorMessage(task.errorMessage);
        vo.setPreflightItems(task.preflightItems);
        vo.setLogFilePath(task.logFilePath);
        vo.setMessage(genCompatCheckMessage(task));
        if (includeNextActions && Constants.EXEC_STATUS_COMPLETED.equals(task.status)) {
            vo.setNextActions(buildNextActions(task));
        }
        return vo;
    }

    /**
     * 生成完成后的下一步建议动作（2026-11-04）
     *
     * @param task 检查执行记录（completed）
     * @return 建议动作列表（action/tool/params/reason）；无可建议项时为空列表
     */
    private List<Map<String, Object>> buildNextActions(CompatCheckExecTask task) {
        if (StringUtils.isBlank(task.resultDirPath)) {
            return new ArrayList<>();
        }
        return genNextActions(task.projectId, task.resultDirPath, task.methodLevelResultDirPath,
                task.methodLevelFallbackReason, countReviewUnits(task.resultDirPath),
                findPreviousCompletedResultDir(task.projectId, task.execId, task.resultDirPath));
    }

    /**
     * 生成下一步建议动作（抽离为静态方法便于单测）
     *
     * @param projectId                项目ID
     * @param resultDirPath            本期类级结果目录
     * @param methodLevelResultDirPath 方法级结果目录（未执行为null）
     * @param methodLevelFallbackReason 方法级回退/未执行原因（未发生为null）
     * @param reviewUnitCount          需人工确认的单元数（>0 时建议深挖）
     * @param previousResultDir        上一期结果目录（无则为null，提供时建议 diff）
     * @return 建议动作列表
     */
    static List<Map<String, Object>> genNextActions(String projectId, String resultDirPath,
                                                    String methodLevelResultDirPath, String methodLevelFallbackReason,
                                                    int reviewUnitCount, String previousResultDir) {
        List<Map<String, Object>> actions = new ArrayList<>();
        if (StringUtils.isBlank(resultDirPath)) {
            return actions;
        }
        actions.add(genNextAction(actions.size() + 1, "read_and_report", "get_compat_analysis_guide",
                new LinkedHashMap<>(),
                "按 guide 的七章模板输出报告；先读 0.分析总览 → 4.人工确认清单 → 2.决策单元 → 1.全量 → 5.预降噪"));
        // 已生成 focused 报告时不再建议深挖：用文件存在性判断，服务重启后仍可靠
        boolean focusedReportExists = new File(resultDirPath, "focused_db_report.md").isFile();
        if (reviewUnitCount > 0 && !focusedReportExists) {
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("projectId", projectId);
            params.put("deepDiveUnits", java.util.Collections.singletonList("review"));
            params.put("syncWaitSeconds", 0);
            actions.add(genNextAction(actions.size() + 1, "deep_dive", "compat_gen_analysis_pack", params,
                    "存在 " + reviewUnitCount + " 个需人工确认的决策单元，建议对 review 范围做可达性深挖"));
        }
        if (methodLevelResultDirPath == null && methodLevelFallbackReason == null) {
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("projectId", projectId);
            params.put("scope", "class_and_method");
            params.put("syncWaitSeconds", 0);
            actions.add(genNextAction(actions.size() + 1, "method_level_check", "compat_gen_analysis_pack", params,
                    "本次未执行方法级检查；若需确认方法/字段级版本差异，可用同一 projectId 追加方法级（约 2–3 分钟）"));
        }
        if (StringUtils.isNotBlank(previousResultDir)) {
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("projectId", projectId);
            params.put("oldResultDir", previousResultDir);
            params.put("newResultDir", resultDirPath);
            params.put("strict", true);
            actions.add(genNextAction(actions.size() + 1, "diff_audit", "compat_result_diff", params,
                    "存在上一期结果，修复/忽略后可逐文件严格对比（strict=true）"));
        }
        return actions;
    }

    private static Map<String, Object> genNextAction(int seq, String action, String tool, Map<String, Object> params, String reason) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("seq", seq);
        item.put("action", action);
        item.put("tool", tool);
        item.put("params", params);
        item.put("reason", reason);
        return item;
    }

    // 统计 4.人工确认清单 的记录数（文件不存在/读取失败返回0）
    private int countReviewUnits(String resultDirPath) {
        File reviewFile = new File(resultDirPath, "4.人工确认清单.md");
        if (!reviewFile.isFile()) {
            return 0;
        }
        try {
            List<String> lines = Files.readAllLines(reviewFile.toPath(), StandardCharsets.UTF_8);
            return Math.max(0, lines.size() - 1);
        } catch (Exception e) {
            logger.warn("读取人工确认清单失败，按无单元处理 {}", reviewFile.getAbsolutePath(), e);
            return 0;
        }
    }

    // 查找同项目上一期已完成的检查结果目录（不同 execId、不同结果目录，取最近一次）
    private String findPreviousCompletedResultDir(String projectId, String currentExecId, String currentResultDir) {
        CompatCheckExecTask previous = null;
        for (CompatCheckExecTask task : compatCheckTaskMap.values()) {
            if (!projectId.equals(task.projectId) || currentExecId.equals(task.execId)
                    || !Constants.EXEC_STATUS_COMPLETED.equals(task.status)
                    || StringUtils.isBlank(task.resultDirPath)
                    || task.resultDirPath.equals(currentResultDir)) {
                continue;
            }
            if (previous == null || task.startTime > previous.startTime) {
                previous = task;
            }
        }
        return previous == null ? null : previous.resultDirPath;
    }

    // 检查执行状态对应的提示信息
    private String genCompatCheckMessage(CompatCheckExecTask task) {
        if (StringUtils.isBlank(task.status)) {
            return null;
        }
        switch (task.status) {
            case Constants.EXEC_STATUS_RUNNING:
                return "兼容性检查执行中（同步执行，分钟级），请继续轮询";
            case Constants.EXEC_STATUS_COMPLETED:
                // 2026-10-18：完成态附带精简版结果分析指引（AI拿到结果目录的同时获得分析口径，完整指引见compat_gen_analysis_pack工具描述）
                return "检查完成，结果目录见resultDirPath，分析总览摘要见overviewSummary"
                        + (task.methodLevelResultDirPath != null ? "，方法级检查结果目录见methodLevelResultDirPath" : "")
                        + (task.methodLevelFallbackReason != null
                        ? "，方法级检查未使用无主库模式（原因见methodLevelFallbackReason）" : "")
                        + "。" + McpMessages.COMPAT_RESULT_ANALYSIS_GUIDE_BRIEF;
            case Constants.EXEC_STATUS_FAILED:
                return "检查失败: " + task.errorMessage;
            default:
                return null;
        }
    }

    // 生成任务转查询VO
    private JdkEnvDbGenVO genJdkEnvDbGenVO(JdkEnvDbGenTask task) {
        JdkEnvDbGenVO vo = new JdkEnvDbGenVO();
        vo.setExecId(task.execId);
        vo.setProjectId(task.projectId);
        vo.setJdkDir(task.jdkDir);
        vo.setJdkVersion(task.jdkVersion);
        vo.setEnvDbPath(task.envDbPath);
        vo.setStatus(task.status);
        vo.setStartTime(IdGenerator.formatTime(task.startTime));
        vo.setEndTime(task.endTime > 0 ? IdGenerator.formatTime(task.endTime) : null);
        vo.setDuration((task.endTime > 0 ? task.endTime : System.currentTimeMillis()) - task.startTime);
        vo.setErrorMessage(task.errorMessage);
        vo.setLogFilePath(task.logFilePath);
        vo.setJmodProgramPath(task.jmodProgramPath);
        vo.setMessage(genJdkEnvDbGenMessage(task));
        return vo;
    }

    // 生成任务状态对应的提示信息
    private String genJdkEnvDbGenMessage(JdkEnvDbGenTask task) {
        if (StringUtils.isBlank(task.status)) {
            return null;
        }
        switch (task.status) {
            case Constants.EXEC_STATUS_RUNNING:
                return "JDK环境库生成中，请继续轮询";
            case Constants.EXEC_STATUS_COMPLETED:
                return "生成完成（已注册到项目" + task.projectId + "环境库配置），调用 compat_gen_analysis_pack 执行检查（可不传jdkDir）";
            case Constants.EXEC_STATUS_FAILED:
                return "生成失败: " + task.errorMessage + "（修正问题后可再次调用 compat_gen_analysis_pack 传入jdkDir重试）";
            default:
                return null;
        }
    }

    // JDK环境库生成任务（内部状态对象，查询时转换为JdkEnvDbGenVO）
    private static class JdkEnvDbGenTask {
        // 执行ID
        private final String execId;
        // 触发生成的项目ID
        private final String projectId;
        // 输入的JDK目录路径
        private final String jdkDir;
        // JDK版本（release文件解析，可能为null）
        private final String jdkVersion;
        // 缓存目录名（用于运行中任务索引）
        private final String cacheDirName;
        // 解析源目录路径（jmods或jre/lib）
        private final String sourceDirPath;
        // 最终H2文件路径（不含.mv.db扩展名）
        private final String envDbPath;
        // 任务日志文件路径
        private final String logFilePath;
        // 生成模式：true=兼容模式（含方法/字段表，方法级检查用），false=仅类模式（类级快速检查用）
        private final boolean compatMode;
        // 生成时使用的jmod程序路径（为空时由javacg2自行查找）
        private final String jmodProgramPath;
        // 开始时间（毫秒）
        private final long startTime;
        // 任务状态：running/completed/failed
        private volatile String status = Constants.EXEC_STATUS_RUNNING;
        // 结束时间（毫秒，未结束为0）
        private volatile long endTime;
        // 失败原因
        private volatile String errorMessage;

        private JdkEnvDbGenTask(String execId, String projectId, String jdkDir, String jdkVersion, String cacheDirName,
                                String sourceDirPath, String envDbPath, String logFilePath, boolean compatMode,
                                String jmodProgramPath) {
            this.execId = execId;
            this.projectId = projectId;
            this.jdkDir = jdkDir;
            this.jdkVersion = jdkVersion;
            this.cacheDirName = cacheDirName;
            this.sourceDirPath = sourceDirPath;
            this.envDbPath = envDbPath;
            this.logFilePath = logFilePath;
            this.compatMode = compatMode;
            this.jmodProgramPath = jmodProgramPath;
            this.startTime = System.currentTimeMillis();
        }

        /*
            从持久化记录恢复（服务启动时）：恢复历史开始时间
            仅用于查询展示，不进入运行中任务索引（无实际执行线程）
         */
        private JdkEnvDbGenTask(String execId, String projectId, String jdkDir, String jdkVersion, String cacheDirName,
                                String sourceDirPath, String envDbPath, String logFilePath, boolean compatMode,
                                String jmodProgramPath, long startTime) {
            this.execId = execId;
            this.projectId = projectId;
            this.jdkDir = jdkDir;
            this.jdkVersion = jdkVersion;
            this.cacheDirName = cacheDirName;
            this.sourceDirPath = sourceDirPath;
            this.envDbPath = envDbPath;
            this.logFilePath = logFilePath;
            this.compatMode = compatMode;
            this.jmodProgramPath = jmodProgramPath;
            this.startTime = startTime;
        }
    }

    // 兼容性检查执行记录（内部状态对象，查询时转换为CompatCheckExecVO）
    private static class CompatCheckExecTask {
        // 执行ID
        private final String execId;
        // 项目ID
        private final String projectId;
        // 是否跳过写库步骤执行
        private final boolean skipWriteDb;
        // 开始时间（毫秒）
        private final long startTime;
        // 执行状态：running/completed/failed
        private volatile String status = Constants.EXEC_STATUS_RUNNING;
        // 结束时间（毫秒，未结束为0）
        private volatile long endTime;
        // 检查结果目录路径（completed时非空）
        private volatile String resultDirPath;
        // 方法级检查结果目录路径（传入methodLevelCheck且方法级检查成功时非空；类级检查完成后异步轮询可见）
        private volatile String methodLevelResultDirPath;
        // 方法级检查回退/未执行原因（已回退完整主库、前置条件不满足或堆内存不足时非空）
        private volatile String methodLevelFallbackReason;
        // 分析总览摘要（completed时可能非空）
        private volatile String overviewSummary;
        // 失败原因
        private volatile String errorMessage;
        // 预检明细（失败时尽量返回）
        private volatile List<Map<String, Object>> preflightItems;
        // 本次检查日志文件路径
        private volatile String logFilePath = new File("log", "java-all-call-graph-server.log").getAbsolutePath();

        private CompatCheckExecTask(String execId, String projectId, boolean skipWriteDb) {
            this.execId = execId;
            this.projectId = projectId;
            this.skipWriteDb = skipWriteDb;
            this.startTime = System.currentTimeMillis();
        }

        /*
            从持久化记录恢复（服务启动时）：恢复历史开始时间与各状态字段
            仅用于查询展示，不进入compatCheckExecutingProjectMap（执行互斥仅针对本服务周期内实际运行的任务）
         */
        private CompatCheckExecTask(String execId, String projectId, boolean skipWriteDb, long startTime) {
            this.execId = execId;
            this.projectId = projectId;
            this.skipWriteDb = skipWriteDb;
            this.startTime = startTime;
        }
    }

    // 读取JDK版本（{JDK根}/release文件的JAVA_VERSION="21.0.8"，读不到返回null）
    private String readJdkVersion(File jdkRootDir) {
        if (jdkRootDir == null) {
            return null;
        }
        File releaseFile = new File(jdkRootDir, JDK_RELEASE_FILE_NAME);
        if (!releaseFile.isFile()) {
            return null;
        }
        try {
            for (String line : Files.readAllLines(releaseFile.toPath(), StandardCharsets.UTF_8)) {
                if (line.startsWith(JDK_VERSION_PREFIX)) {
                    String version = StringUtils.substringAfter(line, JDK_VERSION_PREFIX).trim();
                    version = StringUtils.removeStart(StringUtils.removeEnd(version, "\""), "\"");
                    return StringUtils.isBlank(version) ? null : version;
                }
            }
        } catch (Exception e) {
            logger.warn("读取JDK release文件失败 {}", releaseFile.getAbsolutePath(), e);
        }
        return null;
    }

    
    // 生成JDK根目录canonical路径的MD5前8位（缓存目录名组成部分，区分同版本不同安装路径）
    private String genPathHash(File jdkRootDir) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(jdkRootDir.getCanonicalPath().getBytes(StandardCharsets.UTF_8));
            StringBuilder hashBuilder = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                hashBuilder.append(String.format("%02x", digest[i]));
            }
            return hashBuilder.toString();
        } catch (Exception e) {
            logger.warn("计算JDK目录路径hash失败，使用hashCode替代", e);
            return Integer.toHexString(jdkRootDir.getAbsolutePath().hashCode());
        }
    }

    // 将环境库H2文件路径注册到项目other_h2_db_path.properties（未注册时追加，UTF-8写入）
    private static String canonicalPathOrSelf(String path) {
        if (StringUtils.isBlank(path)) {
            return path;
        }
        try {
            return new File(path.trim()).getCanonicalPath();
        } catch (Exception e) {
            return new File(path.trim()).getAbsolutePath();
        }
    }

    private void registerEnvDbPath(String projectId, String projectDir, String envDbFilePath) {
        File envDbConfFile = new File(projectDir, InputDirEnum.IDE_COMPATIBILITY.getDirName() + File.separator
                + "other_h2_db_path.properties");
        if (!envDbConfFile.getParentFile().isDirectory() && !envDbConfFile.getParentFile().mkdirs()) {
            throw new ExecuteException("创建兼容性检查配置目录失败: " + envDbConfFile.getParent());
        }
        // 读取全部行，同时清理生成中的临时目录（_generating）残留注册（生成完成后路径会被重命名，残留行会导致打开只读空库）
        List<String> remainLines = new ArrayList<>();
        // 按 canonical path 去重：同一环境库可能因 data / .\data 等写法不同被重复注册
        java.util.Set<String> registeredCanonicalPathSet = new java.util.LinkedHashSet<>();
        String targetCanonicalPath = canonicalPathOrSelf(envDbFilePath);
        boolean registered = false;
        boolean changed = false;
        try {
            if (envDbConfFile.isFile()) {
                for (String line : Files.readAllLines(envDbConfFile.toPath(), StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                        remainLines.add(line);
                        continue;
                    }
                    if (trimmed.contains(ENV_DB_GENERATING_SUFFIX)) {
                        changed = true;
                        continue;
                    }
                    String canonicalPath = canonicalPathOrSelf(trimmed);
                    if (!registeredCanonicalPathSet.add(canonicalPath)) {
                        // 同一环境库的重复注册，删除重复行
                        changed = true;
                        continue;
                    }
                    remainLines.add(line);
                    if (canonicalPath.equals(targetCanonicalPath)) {
                        registered = true;
                    }
                }
            }
        } catch (Exception e) {
            throw new ExecuteException("读取环境库配置失败: " + e.getMessage());
        }
        if (registered && !changed) {
            logger.info("JDK环境库已注册，跳过写入: {}", envDbFilePath);
            return;
        }
        if (!registered) {
            remainLines.add("");
            remainLines.add("# JDK环境库（compat_gen_analysis_pack传入jdkDir自动生成注册，"
                    + new SimpleDateFormat(Constants.TIME_FORMAT).format(new Date()) + "）");
            remainLines.add(envDbFilePath);
        }
        try {
            Files.write(envDbConfFile.toPath(), remainLines, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
        } catch (Exception e) {
            throw new ExecuteException("写入环境库配置失败: " + e.getMessage());
        }
        logger.info("已注册JDK环境库到项目配置: projectId={}, path={}", projectId, envDbFilePath);
    }

    @Override
    public CompatDiffVO diffAnalysisPacks(String projectId, String oldResultDir, String newResultDir) {
        return diffAnalysisPacks(projectId, oldResultDir, newResultDir, false);
    }

    @Override
    public CompatDiffVO diffAnalysisPacks(String projectId, String oldResultDir, String newResultDir, boolean strict) {
        checkProjectExists(projectId);

        if (StringUtils.isBlank(oldResultDir) || StringUtils.isBlank(newResultDir)) {
            throw new ExecuteException("需要指定两期分析包结果目录");
        }

        String oldDirPath = resolveResultDir(oldResultDir);
        String newDirPath = resolveResultDir(newResultDir);

        /*
            2026-10-18：对比逻辑迁移至jacg（compatibility.diff.CompatResultDiff），server仅负责：
            目录解析（含执行记录关联的方法级目录解析）+结果映射到VO
            文件名/列布局与写入方同仓维护（jacg演进时同步修改，避免跨仓耦合静默漂移）
         */
        boolean oldIsClassDir = new File(oldDirPath, RunnerJarCompatibilityCheckFast.FILE_NAME_ALL).isFile();
        boolean newIsClassDir = new File(newDirPath, RunnerJarCompatibilityCheckFast.FILE_NAME_ALL).isFile();
        if (oldIsClassDir != newIsClassDir) {
            throw new ExecuteException("两期结果目录类型不一致（一期为类级结果目录，一期为方法级结果目录），无法对比");
        }

        String oldMethodDir;
        String newMethodDir;
        if (oldIsClassDir) {
            // 类级目录入参：方法级结果目录经执行记录（resultDirPath关联methodLevelResultDirPath）解析，可能为null
            oldMethodDir = resolveMethodLevelResultDir(projectId, oldDirPath);
            newMethodDir = resolveMethodLevelResultDir(projectId, newDirPath);
        } else {
            // 方法级目录入参：直接作为方法级目录（类级对比跳过）
            if (!new File(oldDirPath, CalleeMethodCheckHandler.FILE_NAME_ALL).isFile()
                    || !new File(newDirPath, CalleeMethodCheckHandler.FILE_NAME_ALL).isFile()) {
                throw new ProjectNotFoundException("兼容性检查结果目录不含类级或方法级结果文件: " + oldDirPath);
            }
            oldMethodDir = oldDirPath;
            newMethodDir = newDirPath;
        }

        CompatDiffResult diffResult = CompatResultDiff.diff(
                oldIsClassDir ? oldDirPath : null,
                oldIsClassDir ? newDirPath : null,
                oldMethodDir, newMethodDir);

        CompatDiffVO vo = new CompatDiffVO();
        vo.setProjectId(projectId);
        vo.setOldResultDirPath(oldDirPath);
        vo.setNewResultDirPath(newDirPath);
        mapDiffSectionToVO(diffResult.getClassSection(), vo, true);
        mapDiffSectionToVO(diffResult.getMethodSection(), vo, false);
        mapFieldDiffSectionToVO(diffResult.getFieldSection(), vo);
        if (diffResult.getMethodLevelNote() != null) {
            vo.setMethodLevelCompared(false);
            vo.setMethodLevelNote(diffResult.getMethodLevelNote());
        }
        if (diffResult.getFieldLevelNote() != null) {
            vo.setFieldLevelCompared(false);
            vo.setFieldLevelNote(diffResult.getFieldLevelNote());
        }
        // 2026-10-23 T9：审计结论（新增为0）+ 两期口径一致性（项目类范围表达式/组织内部包前缀/jar集合）
        applyDiffAudit(vo, diffResult, oldDirPath, newDirPath);
        if (strict) {
            // 2026-11-04：严格文件对比（逐文件字节级），覆盖 a.* 存在性、catch 守卫后缀、c.* 顺序
            applyStrictFileDiff(vo, oldIsClassDir ? oldDirPath : null, oldIsClassDir ? newDirPath : null,
                    oldMethodDir, newMethodDir);
        }

        logger.info("兼容性分析包diff完成: projectId={}, old={}, new={}, classCompared={}, methodCompared={}, fieldCompared={}, strict={}",
                projectId, oldDirPath, newDirPath, diffResult.getClassSection() != null,
                diffResult.getMethodSection() != null, diffResult.getFieldSection() != null, strict);
        return vo;
    }

    /**
     * 严格文件对比结果映射到VO（类级/方法级目录都对比，文件名不冲突）
     */
    private void applyStrictFileDiff(CompatDiffVO vo, String oldClassDir, String newClassDir,
                                     String oldMethodDir, String newMethodDir) {
        List<String> missingFiles = new ArrayList<>();
        List<String> extraFiles = new ArrayList<>();
        List<String> differentFiles = new ArrayList<>();
        int comparedFiles = 0;
        int identicalFiles = 0;
        if (oldClassDir != null && newClassDir != null) {
            CompatStrictDiffResult classResult = CompatResultDiff.strictFileDiff(oldClassDir, newClassDir, STRICT_CLASS_FILE_FILTER);
            missingFiles.addAll(classResult.getMissingFiles());
            extraFiles.addAll(classResult.getExtraFiles());
            differentFiles.addAll(classResult.getDifferentFiles());
            comparedFiles += classResult.getComparedFiles();
            identicalFiles += classResult.getIdenticalFiles();
        }
        if (oldMethodDir != null && newMethodDir != null) {
            CompatStrictDiffResult methodResult = CompatResultDiff.strictFileDiff(oldMethodDir, newMethodDir, STRICT_METHOD_FILE_FILTER);
            missingFiles.addAll(methodResult.getMissingFiles());
            extraFiles.addAll(methodResult.getExtraFiles());
            differentFiles.addAll(methodResult.getDifferentFiles());
            comparedFiles += methodResult.getComparedFiles();
            identicalFiles += methodResult.getIdenticalFiles();
        }
        vo.setStrictCompared(true);
        vo.setStrictPassed(missingFiles.isEmpty() && extraFiles.isEmpty() && differentFiles.isEmpty());
        vo.setStrictComparedFiles(comparedFiles);
        vo.setStrictIdenticalFiles(identicalFiles);
        vo.setStrictMissingFiles(missingFiles);
        vo.setStrictExtraFiles(extraFiles);
        vo.setStrictDifferentFiles(differentFiles);
    }

    // 类级/方法级对比结果映射到VO（类级用基础字段，方法级用method前缀字段）
    private void mapDiffSectionToVO(com.adrninistrator.jacg.compatibility.diff.CompatDiffSection section, CompatDiffVO vo, boolean classLevel) {
        if (section == null) {
            if (classLevel) {
                vo.setOldRecordNum(0);
                vo.setNewRecordNum(0);
                vo.setAddedNum(0);
                vo.setRemovedNum(0);
                vo.setUnchangedNum(0);
            }
            return;
        }
        if (classLevel) {
            vo.setOldRecordNum(section.getOldRecordNum());
            vo.setNewRecordNum(section.getNewRecordNum());
            vo.setAddedNum(section.getAddedNum());
            vo.setRemovedNum(section.getRemovedNum());
            vo.setUnchangedNum(section.getUnchangedNum());
            vo.setAddedByMissingRoot(section.getAddedByRoot());
            vo.setRemovedByMissingRoot(section.getRemovedByRoot());
            vo.setAddedRecords(section.getAddedSamples());
            vo.setRemovedRecords(section.getRemovedSamples());
        } else {
            vo.setMethodLevelCompared(true);
            vo.setMethodOldRecordNum(section.getOldRecordNum());
            vo.setMethodNewRecordNum(section.getNewRecordNum());
            vo.setMethodAddedNum(section.getAddedNum());
            vo.setMethodRemovedNum(section.getRemovedNum());
            vo.setMethodUnchangedNum(section.getUnchangedNum());
            vo.setMethodAddedByMissingRoot(section.getAddedByRoot());
            vo.setMethodRemovedByMissingRoot(section.getRemovedByRoot());
            vo.setMethodAddedRecords(section.getAddedSamples());
            vo.setMethodRemovedRecords(section.getRemovedSamples());
        }
    }

    // 字段级对比结果映射到VO（field前缀字段）
    private void mapFieldDiffSectionToVO(com.adrninistrator.jacg.compatibility.diff.CompatDiffSection section, CompatDiffVO vo) {
        if (section == null) {
            return;
        }
        vo.setFieldLevelCompared(true);
        vo.setFieldOldRecordNum(section.getOldRecordNum());
        vo.setFieldNewRecordNum(section.getNewRecordNum());
        vo.setFieldAddedNum(section.getAddedNum());
        vo.setFieldRemovedNum(section.getRemovedNum());
        vo.setFieldUnchangedNum(section.getUnchangedNum());
        vo.setFieldAddedByMissingRoot(section.getAddedByRoot());
        vo.setFieldRemovedByMissingRoot(section.getRemovedByRoot());
        vo.setFieldAddedRecords(section.getAddedSamples());
        vo.setFieldRemovedRecords(section.getRemovedSamples());
    }

    /*
        解析某次检查的方法级结果目录（2026-10-18）
        传入目录本身含方法级结果文件（b.2）时返回传入目录（方法级目录入参场景）；
        否则（类级目录入参场景）在执行记录中查找resultDirPath等于传入目录的记录，返回其methodLevelResultDirPath
        找不到返回null（该次检查未执行方法级，或记录未持久化）
     */
    private String resolveMethodLevelResultDir(String projectId, String resultDirPath) {
        if (new File(resultDirPath, CalleeMethodCheckHandler.FILE_NAME_ALL).isFile()) {
            return resultDirPath;
        }
        for (CompatCheckExecTask task : compatCheckTaskMap.values()) {
            if (!projectId.equals(task.projectId)) {
                continue;
            }
            if (resultDirPath.equals(task.resultDirPath) && task.methodLevelResultDirPath != null) {
                return task.methodLevelResultDirPath;
            }
        }
        return null;
    }

    // 检查项目存在，返回项目目录路径
    private String checkProjectExists(String projectId) {
        String projectDir = configService.getProjectConfDir() + File.separator + projectId;
        if (!projectService.projectExists(projectId)) {
            throw new ProjectNotFoundException("项目不存在: " + projectId);
        }
        return projectDir;
    }

    /**
     * 为兼容性检查的结果目录名设置项目应用名前缀（output.dir.flag机制，只影响目录命名不影响数据库表名）
     * 便于在共享的结果目录中区分不同项目的结果（服务重启后执行记录丢失时仍可按目录名识别归属）
     * 注意需在runner执行前调用：runner内部会将app.name置空（数据库表名命名空间与静态分析隔离），需先读取原值；
     * findLatestResultDir按目录名中的时间戳排序，前缀不影响目录定位顺序
     *
     * @param configureWrapper 兼容性检查使用的配置包装（刚从项目目录构造、app.name未被修改时）
     */
    private void applyOutputDirFlag(ConfigureWrapper configureWrapper) {
        String projectAppName = configureWrapper.getMainConfig(ConfigKeyEnum.CKE_APP_NAME);
        if (StringUtils.isNotBlank(projectAppName)) {
            configureWrapper.setMainConfig(ConfigKeyEnum.CKE_OUTPUT_DIR_FLAG, projectAppName);
        }
    }


    /**
     * 补齐项目目录缺失的EL配置文件：项目创建早于配置新增时项目目录内无对应文件，而EL配置读取（无类路径回退）会失败；
     * 从classpath（jacg jar内的配置模板）拷贝缺失文件（幂等，已存在不覆盖）
     *
     * @param projectDir 项目目录路径
     */
    private void copyMissingElConfigFiles(String projectDir) {
        for (ElConfigEnum elConfig : ElConfigEnum.values()) {
            // 配置文件相对路径（形如 _jacg_jar_compatibility/xxx.av，与classpath资源路径一致）
            String relativePath = elConfig.getKey();
            File targetFile = new File(projectDir, relativePath);
            if (targetFile.isFile()) {
                continue;
            }
            try (java.io.InputStream inputStream = getClass().getClassLoader().getResourceAsStream(relativePath)) {
                if (inputStream == null) {
                    continue;
                }
                File parentDir = targetFile.getParentFile();
                if (!parentDir.isDirectory() && !parentDir.mkdirs()) {
                    logger.warn("创建EL配置文件目录失败 {}", parentDir.getAbsolutePath());
                    continue;
                }
                Files.copy(inputStream, targetFile.toPath());
                logger.info("已从classpath补齐缺失的EL配置文件: {}", targetFile.getAbsolutePath());
            } catch (Exception e) {
                logger.warn("补齐EL配置文件失败 {}", relativePath, e);
            }
        }
    }

    // 定位最新的兼容性检查结果目录（输出根目录/_jacg_o_jcc/ 下按目录名中的时间戳倒序取第一个；
    // 目录名可能带{app.name}前缀，按名称排序会错序，需按时间戳部分排序）
    private String findLatestResultDir() {
        File compatRootDir = new File(configService.getOutputRootPath(), JACGConstants.DIR_OUTPUT_JAR_COMPATIBILITY);
        File[] subDirs = compatRootDir.listFiles(File::isDirectory);
        if (subDirs == null || subDirs.length == 0) {
            return null;
        }
        Arrays.sort(subDirs, Comparator.comparing(this::extractDirTimestamp).reversed());
        return subDirs[0].getAbsolutePath();
    }

    /**
     * 定位项目最近一次检查的结果目录（2026-10-24 修正）
     * 不能直接用全局最新目录：同一输出根下可能有多项目的结果目录，会取错项目。
     * 按项目 appName 前缀过滤（结果目录名格式 {appName}_{时间戳}）；appName 为空时退回全局最新。
     */
    private String findLatestResultDir(String projectId) {
        String appName = null;
        try {
            String projectDir = configService.getProjectConfDir() + File.separator + projectId;
            ConfigureWrapper configureWrapper = new ConfigureWrapper(false, projectDir);
            appName = configureWrapper.getMainConfig(ConfigKeyEnum.CKE_APP_NAME);
        } catch (Exception e) {
            logger.warn("读取项目appName失败，按全局最新结果目录回退: projectId={}", projectId, e);
        }
        File compatRootDir = new File(configService.getOutputRootPath(), JACGConstants.DIR_OUTPUT_JAR_COMPATIBILITY);
        File[] subDirs = compatRootDir.listFiles(File::isDirectory);
        if (subDirs == null || subDirs.length == 0) {
            return null;
        }
        List<File> candidateList = new ArrayList<>();
        for (File subDir : subDirs) {
            if (StringUtils.isBlank(appName) || subDir.getName().startsWith(appName + "_")) {
                candidateList.add(subDir);
            }
        }
        if (candidateList.isEmpty()) {
            return null;
        }
        candidateList.sort(Comparator.comparing(this::extractDirTimestamp).reversed());
        return candidateList.get(0).getAbsolutePath();
    }

    // 从目录名中提取时间戳（yyyyMMdd-HHmmss.SSS，取最后一个"_"后的部分；无法识别时返回空串按最旧处理）
    private String extractDirTimestamp(File dir) {
        String name = dir.getName();
        int lastUnderlineIndex = name.lastIndexOf('_');
        String timestamp = lastUnderlineIndex >= 0 ? name.substring(lastUnderlineIndex + 1) : name;
        return timestamp.matches("\\d{8}-\\d{6}\\.\\d{3}") ? timestamp : "";
    }

    // 读取分析总览摘要（0.分析总览.md，超长截断）
    private String readOverviewSummary(String resultDirPath) {
        File overviewFile = new File(resultDirPath, CompatAnalysisPackGenerator.OVERVIEW_FILE_NAME);
        if (!overviewFile.isFile()) {
            return null;
        }
        try {
            List<String> lines = Files.readAllLines(overviewFile.toPath(), StandardCharsets.UTF_8);
            String content = StringUtils.join(lines, "\n");
            if (content.length() > OVERVIEW_MAX_LENGTH) {
                return content.substring(0, OVERVIEW_MAX_LENGTH) + "\n...（超长截断）";
            }
            return content;
        } catch (Exception e) {
            logger.warn("读取分析总览失败 {}", overviewFile.getAbsolutePath(), e);
            return null;
        }
    }

    // ==================== 2026-10-23 T9：diff 审计结论与口径一致性 ====================

    private void applyDiffAudit(CompatDiffVO vo, CompatDiffResult diffResult, String oldDirPath, String newDirPath) {
        List<String> addedParts = new ArrayList<>();
        // 直接使用 section 的新增数，避免依赖“VO 已先映射”的隐含顺序
        if (diffResult.getClassSection() != null && diffResult.getClassSection().getAddedNum() > 0) {
            addedParts.add("类级新增" + diffResult.getClassSection().getAddedNum());
        }
        if (diffResult.getMethodSection() != null && diffResult.getMethodSection().getAddedNum() > 0) {
            addedParts.add("方法级新增" + diffResult.getMethodSection().getAddedNum());
        }
        if (diffResult.getFieldSection() != null && diffResult.getFieldSection().getAddedNum() > 0) {
            addedParts.add("字段级新增" + diffResult.getFieldSection().getAddedNum());
        }
        boolean anyLevelCompared = diffResult.getClassSection() != null || diffResult.getMethodSection() != null
                || diffResult.getFieldSection() != null;
        // 没有任何层级参与对比时不能给“通过”结论，置空表示无法审计
        vo.setAuditPassed(anyLevelCompared ? addedParts.isEmpty() : null);
        List<String> uncheckedParts = new ArrayList<>();
        if (diffResult.getClassSection() == null) {
            uncheckedParts.add("类级");
        }
        if (diffResult.getMethodSection() == null) {
            uncheckedParts.add("方法级");
        }
        if (diffResult.getFieldSection() == null) {
            uncheckedParts.add("字段级");
        }
        String auditBase;
        if (!anyLevelCompared) {
            auditBase = "未执行任何层级的对比，无法审计";
        } else if (addedParts.isEmpty()) {
            auditBase = "审计通过：已对比层级新增均为0";
        } else {
            auditBase = "审计未通过：" + StringUtils.join(addedParts, "，") + "（忽略/修复引入了新记录，需排查）";
        }
        String auditScopeNote = "；口径说明：diff 只比较缺失记录集合，不覆盖 a.* 重复类报告、catch 守卫后缀、c.* 顺序";
        vo.setAuditMessage((uncheckedParts.isEmpty() ? auditBase
                : auditBase + "；未对比层级：" + StringUtils.join(uncheckedParts, "、")) + auditScopeNote);

        List<String> oldPrefixes = CompatResultFileUtil.readOrganizationPackagePrefixes(new File(oldDirPath));
        List<String> newPrefixes = CompatResultFileUtil.readOrganizationPackagePrefixes(new File(newDirPath));
        String oldScopeExpression = CompatResultFileUtil.readProjectClassScopeExpression(new File(oldDirPath));
        String newScopeExpression = CompatResultFileUtil.readProjectClassScopeExpression(new File(newDirPath));
        Set<String> oldJars = CompatResultFileUtil.collectInvolvedJarPaths(new File(oldDirPath));
        Set<String> newJars = CompatResultFileUtil.collectInvolvedJarPaths(new File(newDirPath));

        List<String> notes = new ArrayList<>();
        boolean consistent = true;
        boolean prefixCompared = oldPrefixes != null && newPrefixes != null;
        if (prefixCompared) {
            if (!new HashSet<>(oldPrefixes).equals(new HashSet<>(newPrefixes))) {
                consistent = false;
                notes.add("组织内部包前缀变化：旧=" + oldPrefixes + "，新=" + newPrefixes);
            }
        } else {
            notes.add("未能读取两期组织内部包前缀配置，未校验前缀口径");
        }
        boolean expressionSame = Objects.equals(oldScopeExpression, newScopeExpression);
        if (!expressionSame) {
            consistent = false;
            notes.add("项目类范围表达式变化：旧=" + oldScopeExpression + "，新=" + newScopeExpression);
        }
        // 注意：这里只能收集“出现在缺失记录中的jar”，不是全部参与检查的jar；未出现在记录中的jar变化无法发现
        boolean jarCompared = oldJars != null && newJars != null && !oldJars.isEmpty() && !newJars.isEmpty();
        if (jarCompared) {
            Set<String> addedJars = new HashSet<>(newJars);
            addedJars.removeAll(oldJars);
            Set<String> removedJars = new HashSet<>(oldJars);
            removedJars.removeAll(newJars);
            if (!addedJars.isEmpty() || !removedJars.isEmpty()) {
                consistent = false;
                notes.add("涉及缺失记录的jar集合变化：新增" + addedJars.size() + "个，消失" + removedJars.size() + "个");
            }
        } else {
            notes.add("未能比较两期涉及缺失记录的jar集合（文件缺失或记录为空），未校验jar口径");
        }
        // 只有前缀和jar两个维度都实际比较过，才给出“口径一致/不一致”的确定结论；否则置空并在scopeNote说明
        vo.setScopeConsistent(prefixCompared && jarCompared ? consistent : null);
        vo.setScopeNote(notes.isEmpty() ? "两期口径一致（项目类范围表达式+组织内部包前缀+涉及缺失记录的jar集合）" : StringUtils.join(notes, "；"));
    }

    
    @Override
    public CompatPreflightResultVO preflightCompatInput(String projectId, List<String> jarPaths) {
        boolean hasProjectId = StringUtils.isNotBlank(projectId);
        boolean hasJarPaths = jarPaths != null && !jarPaths.isEmpty();
        if (!hasProjectId && !hasJarPaths) {
            throw new ExecuteException("预检需要指定 projectId（使用项目已配置）或 jarPaths（覆盖输入路径）");
        }
        String projectDir = null;
        if (hasProjectId) {
            checkProjectExists(projectId);
            projectDir = configService.getProjectConfDir() + File.separator + projectId;
        }
        JavaCG2ConfigureWrapper javaCG2ConfigureWrapper = new JavaCG2ConfigureWrapper(false, projectDir);
        ConfigureWrapper jacgWrapper = new ConfigureWrapper(false, projectDir);
        jacgWrapper.setMainConfig(ConfigKeyEnum.CKE_OUTPUT_ROOT_PATH, configService.getOutputRootPath());
        if (hasJarPaths) {
            javaCG2ConfigureWrapper.setOtherConfigList(JavaCG2OtherConfigFileUseListEnum.OCFULE_JAR_DIR, jarPaths);
        }
        // 无 projectId 时只做输入路径预检（jar_dir + 工具能力类），不检查项目级配置
        // 外部预检：同 JVM 持有 H2 锁降为 WARN，避免服务自身连接导致误拦；真实检查仍保持 FAIL
        List<CompatPreflightCheckItem> itemList = new CompatibilityPreflightChecker(
                javaCG2ConfigureWrapper, jacgWrapper, true, hasProjectId, true).check();
        List<Map<String, Object>> itemMapList = new ArrayList<>();
        for (CompatPreflightCheckItem item : itemList) {
            itemMapList.add(item.toMap());
        }
        CompatPreflightResultVO vo = new CompatPreflightResultVO();
        vo.setPassed(CompatibilityPreflightChecker.isAllPass(itemList));
        vo.setItems(itemMapList);
        return vo;
    }

    /**
     * 解压兼容性检查输入压缩包（unpack_compat_input）
     */
    @Override
    public CompatUnpackResultVO unpackCompatInput(String projectId, String archivePath, String unpackDir,
                                                    List<String> jarRelativePaths) {
        if (StringUtils.isBlank(archivePath)) {
            throw new ExecuteException("需要指定 archivePath（.tar/.tar.gz/.tgz/.zip）");
        }
        String outputRootPath = configService.getOutputRootPath();
        File archive = new File(archivePath.trim());
        if (!archive.isAbsolute()) {
            archive = new File(outputRootPath, archivePath.trim());
        }
        if (!archive.isFile()) {
            throw new ExecuteException("压缩包不存在: " + archive.getAbsolutePath());
        }
        if (StringUtils.isNotBlank(projectId)) {
            checkProjectExists(projectId);
        }

        File unpackRoot = new File(outputRootPath, UNPACK_ROOT_DIR_NAME);
        File targetDir;
        if (StringUtils.isNotBlank(unpackDir)) {
            targetDir = new File(unpackDir.trim());
            if (!targetDir.isAbsolute()) {
                targetDir = new File(outputRootPath, unpackDir.trim());
            }
        } else {
            String baseName = archive.getName().replaceAll("(?i)\\.(tar|tar\\.gz|tgz|zip)$", "");
            File parentDir = StringUtils.isNotBlank(projectId) ? new File(unpackRoot, projectId) : unpackRoot;
            targetDir = new File(parentDir, baseName + "_" + System.currentTimeMillis());
        }
        checkUnpackDir(targetDir, unpackRoot);

        try {
            CompatArchiveUnpackResult result = CompatArchiveUnpacker.unpack(archive, targetDir);
            CompatUnpackResultVO vo = new CompatUnpackResultVO();
            vo.setArchivePath(archive.getAbsolutePath());
            vo.setUnpackDir(result.getUnpackDir());
            vo.setFileNum(result.getFileNum());
            vo.setSizeMb(result.getSizeMb());
            vo.setSkippedNum(result.getSkippedNum());
            List<String> relativePaths = jarRelativePaths;
            if (relativePaths == null || relativePaths.isEmpty()) {
                relativePaths = StringUtils.isNotBlank(projectId)
                        ? readPackageRelativePaths(configService.getProjectConfDir() + File.separator + projectId)
                        : new ArrayList<>();
            }
            List<String> suggestedJarPaths = CompatPackagePathResolver.resolve(new File(result.getUnpackDir()), relativePaths);
            vo.setSuggestedJarPaths(suggestedJarPaths);
            vo.setJarDirs(CompatPackagePathResolver.resolveJarDirs(new File(result.getUnpackDir()), relativePaths));
            vo.setMessage("请将 suggestedJarPaths 作为 jarPaths 传给 create_project（建项时）；"
                    + "目录结构可由 compat.package.jar.relative.paths 配置；分析/检查完成后如无需保留，可删除 unpackDir 释放磁盘");
            logger.info("兼容性检查输入压缩包解压完成: projectId={}, archive={}, unpackDir={}, files={}, sizeMb={}, skipped={}, suggestedJarPaths={}",
                    projectId, archive.getAbsolutePath(), result.getUnpackDir(), result.getFileNum(),
                    result.getSizeMb(), result.getSkippedNum(), suggestedJarPaths);
            return vo;
        } catch (ExecuteException e) {
            deleteDirRecursively(targetDir);
            throw e;
        } catch (Throwable e) {
            deleteDirRecursively(targetDir);
            logger.error("兼容性检查输入压缩包解压失败: archive={}", archive.getAbsolutePath(), e);
            throw new ExecuteException("解压失败: " + e.getMessage());
        }
    }

    @Override
    public Map<String, Object> prepareUpgradePackages(String projectId, String oldPackagePath, String newPackagePath) {
        checkProjectExists(projectId);
        String projectDir = configService.getProjectConfDir() + File.separator + projectId;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("projectId", projectId);
        // 发布包目录结构由配置决定（不写死 apps/lib）
        List<String> packageRelativePaths = readPackageRelativePaths(projectDir);

        // 旧包/新包互相独立：内存允许时并行解压与目录识别（大压缩包可明显缩短准备时间），否则回退串行
        boolean hasOld = StringUtils.isNotBlank(oldPackagePath);
        boolean hasNew = StringUtils.isNotBlank(newPackagePath);
        ResolvedUpgradePackage oldPackage = null;
        ResolvedUpgradePackage newPackage = null;
        boolean parallelEnabled = true;
        try {
            Boolean parallelConfig = new ConfigureWrapper(false, projectDir)
                    .getMainConfig(ConfigCompatKeyEnum.CKE_COMPAT_PARALLEL_ENABLE);
            parallelEnabled = parallelConfig == null || parallelConfig;
        } catch (Exception e) {
            logger.warn("读取 compat.parallel.enable 失败，按默认 true 处理", e);
        }

        if (parallelEnabled && hasOld && hasNew && ParallelTaskGuard.allowParallel("升级包解压")) {
            ExecutorService executor = Executors.newFixedThreadPool(2);
            try {
                CompletableFuture<ResolvedUpgradePackage> newFuture = CompletableFuture.supplyAsync(
                        () -> resolveUpgradePackage(projectId, newPackagePath, "new", packageRelativePaths), executor);
                CompletableFuture<ResolvedUpgradePackage> oldFuture = CompletableFuture.supplyAsync(
                        () -> resolveUpgradePackage(projectId, oldPackagePath, "old", packageRelativePaths), executor);
                newPackage = joinUpgradePackage(newFuture);
                oldPackage = joinUpgradePackage(oldFuture);
            } finally {
                executor.shutdownNow();
            }
        } else {
            // 串行：先新包后旧包（旧包仅用于基线，失败时不影响新包准备结果）
            if (hasNew) {
                newPackage = resolveUpgradePackage(projectId, newPackagePath, "new", packageRelativePaths);
            }
            if (hasOld) {
                oldPackage = resolveUpgradePackage(projectId, oldPackagePath, "old", packageRelativePaths);
            }
        }

        if (newPackage != null) {
            List<String> normalizedJarPaths = new ArrayList<>();
            for (String jarPath : newPackage.jarPaths) {
                normalizedJarPaths.add(jarPath.replace('\\', '/'));
            }
            writeJarDirConfig(projectDir, normalizedJarPaths);
            result.put("newPackageRoot", newPackage.rootDir.getAbsolutePath());
            result.put("newJarPaths", normalizedJarPaths);
            logger.info("升级后发布包准备完成: projectId={}, root={}, jarPaths={}", projectId,
                    newPackage.rootDir.getAbsolutePath(), newPackage.jarPaths);
        }
        if (oldPackage != null) {
            writeCompatBaselineConfig(projectDir, oldPackage.rootDir.getAbsolutePath().replace('\\', '/'));
            result.put("oldPackageRoot", oldPackage.rootDir.getAbsolutePath());
            logger.info("升级前发布包准备完成: projectId={}, root={}", projectId, oldPackage.rootDir.getAbsolutePath());
            // 异步预加载旧包索引，与新包解析并行；triage/方法级增强时直接命中缓存
            if (ParallelTaskGuard.allowParallel("旧包基线索引预加载")) {
                CompatibilityBaselineIndex.preload(oldPackage.rootDir);
            }
        }
        // 解压目录清理：至少保留本次使用的旧包/新包目录，其余按配置保留数量清理
        cleanupUnpackDirs(projectId, (hasOld && hasNew) ? 2 : 1);
        return result;
    }

    /**
     * 读取发布包 jar 相对路径配置（compat.package.jar.relative.paths）
     */
    private List<String> readPackageRelativePaths(String projectDir) {
        try {
            String value = new ConfigureWrapper(false, projectDir)
                    .getMainConfig(ConfigCompatKeyEnum.CKE_COMPAT_PACKAGE_JAR_RELATIVE_PATHS);
            return CompatPackagePathResolver.parseRelativePaths(value);
        } catch (Exception e) {
            logger.warn("读取 compat.package.jar.relative.paths 失败，按包根目录处理", e);
            return new ArrayList<>();
        }
    }

    private ResolvedUpgradePackage joinUpgradePackage(CompletableFuture<ResolvedUpgradePackage> future) {
        try {
            return future.join();
        } catch (java.util.concurrent.CompletionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof ExecuteException) {
                throw (ExecuteException) cause;
            }
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            throw new ExecuteException("准备升级发布包失败: " + (cause == null ? e.getMessage() : cause.getMessage()));
        }
    }

    /**
     * 解析升级前后发布包：支持目录、.tar/.tar.gz/.tgz/.zip、单个 jar
     */
    private void cleanupUnpackDirs(String projectId, int minKeep) {
        try {
            File unpackProjectDir = new File(new File(configService.getOutputRootPath(), UNPACK_ROOT_DIR_NAME), projectId);
            File[] dirs = unpackProjectDir.listFiles(File::isDirectory);
            if (dirs == null || dirs.length <= minKeep) {
                return;
            }
            int keepNum = minKeep;
            try {
                Integer configured = new ConfigureWrapper(false,
                        configService.getProjectConfDir() + File.separator + projectId)
                        .getMainConfig(ConfigCompatKeyEnum.CKE_COMPAT_UNPACK_KEEP_NUM);
                if (configured != null && configured > keepNum) {
                    keepNum = configured;
                }
            } catch (Exception e) {
                logger.warn("读取 compat.unpack.keep.num 失败，按最小保留数处理", e);
            }
            List<File> dirList = new ArrayList<>(Arrays.asList(dirs));
            dirList.sort(Comparator.comparingLong(File::lastModified).reversed());
            for (int i = keepNum; i < dirList.size(); i++) {
                File oldDir = dirList.get(i);
                if (deleteDirRecursively(oldDir)) {
                    CompatibilityBaselineIndex.evict(oldDir);
                    logger.info("已清理旧解压目录: {}", oldDir.getAbsolutePath());
                } else {
                    logger.warn("清理旧解压目录失败: {}", oldDir.getAbsolutePath());
                }
            }
        } catch (Exception e) {
            logger.warn("清理旧解压目录失败（不影响检查）: projectId={}", projectId, e);
        }
    }

    private ResolvedUpgradePackage resolveUpgradePackage(String projectId, String packagePath, String tag,
                                                         List<String> packageRelativePaths) {
        String trimmed = packagePath.trim();
        File file = new File(trimmed);
        if (!file.isAbsolute()) {
            file = new File(configService.getOutputRootPath(), trimmed);
        }
        if (!file.exists()) {
            throw new ExecuteException("升级" + ("old".equals(tag) ? "前" : "后") + "发布包不存在: " + file.getAbsolutePath());
        }
        if (file.isFile() && isUpgradeArchive(file.getName())) {
            CompatUnpackResultVO unpackResult = unpackCompatInput(projectId, file.getAbsolutePath(), null);
            File rootDir = new File(unpackResult.getUnpackDir());
            return new ResolvedUpgradePackage(rootDir,
                    CompatPackagePathResolver.resolve(rootDir, packageRelativePaths));
        }
        if (file.isDirectory()) {
            return new ResolvedUpgradePackage(file,
                    CompatPackagePathResolver.resolve(file, packageRelativePaths));
        }
        // 单个 jar/war：根目录即该文件，jar 路径即该文件
        List<String> jarPaths = new ArrayList<>();
        jarPaths.add(file.getAbsolutePath());
        return new ResolvedUpgradePackage(file, jarPaths);
    }

    private boolean isUpgradeArchive(String fileName) {
        String lower = fileName.toLowerCase();
        return lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") || lower.endsWith(".zip");
    }

    // 更新 _javacg2_config/jar_dir.properties：保留注释，替换非注释行
    private void writeJarDirConfig(String projectDir, List<String> jarPaths) {
        File configDir = new File(projectDir, "_javacg2_config");
        if (!configDir.isDirectory() && !configDir.mkdirs()) {
            throw new ExecuteException("创建项目配置目录失败: " + configDir.getAbsolutePath());
        }
        File file = new File(configDir, "jar_dir.properties");
        List<String> lines = new ArrayList<>();
        try {
            if (file.isFile()) {
                for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                    if (line.trim().startsWith("#") || line.trim().isEmpty()) {
                        lines.add(line);
                    }
                }
            }
            lines.addAll(jarPaths);
            Files.write(file.toPath(), lines, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new ExecuteException("更新项目jar路径配置失败: " + e.getMessage());
        }
    }

    // 更新 _jacg_config/compat.properties 中的 compat.baseline.dir
    private void writeCompatBaselineConfig(String projectDir, String baselineDir) {
        // properties 值中的反斜杠会被当作转义符，统一写为 /
        baselineDir = baselineDir.replace('\\', '/');
        File configDir = new File(projectDir, "_jacg_config");
        if (!configDir.isDirectory() && !configDir.mkdirs()) {
            throw new ExecuteException("创建项目配置目录失败: " + configDir.getAbsolutePath());
        }
        File file = new File(configDir, "compat.properties");
        String key = ConfigCompatKeyEnum.CKE_COMPAT_BASELINE_DIR.getKey();
        List<String> lines = new ArrayList<>();
        boolean replaced = false;
        try {
            if (file.isFile()) {
                for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                    if (line.trim().startsWith(key + "=") || line.trim().startsWith(key + " =")) {
                        lines.add(key + "=" + baselineDir);
                        replaced = true;
                    } else {
                        lines.add(line);
                    }
                }
            }
            if (!replaced) {
                lines.add(key + "=" + baselineDir);
            }
            Files.write(file.toPath(), lines, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new ExecuteException("更新升级基线配置失败: " + e.getMessage());
        }
    }

    // 升级发布包解析结果
    private static class ResolvedUpgradePackage {
        private final File rootDir;
        private final List<String> jarPaths;

        private ResolvedUpgradePackage(File rootDir, List<String> jarPaths) {
            this.rootDir = rootDir;
            this.jarPaths = jarPaths;
        }
    }

    /**
     * 类级升级基线报告（compat.baseline.dir 非空时）：与是否执行方法级检查无关
     * - 1.* 类级结果附加基线列；
     * - 8.升级删除清单（带旧包 jar 归属）；
     * - 9.升级jar变更清单；
     * - 0.分析总览追加基线概况。
     */
    private void writeClassLevelBaselineReports(String projectId, String resultDirPath, ConfigureWrapper indexWrapper) {
        try {
            String baselineDir = indexWrapper.getMainConfig(ConfigCompatKeyEnum.CKE_COMPAT_BASELINE_DIR);
            if (StringUtils.isBlank(baselineDir)) {
                return;
            }
            CompatibilityBaselineIndex baseline = CompatibilityBaselineIndex.load(new File(baselineDir.trim()));
            if (baseline == null) {
                return;
            }
            File resultDir = new File(resultDirPath);
            List<File> newRoots = resolveNewPackageRoots(projectId);
            int enrichedFileNum = CompatBaselineResultEnricher.enrichClassLevelResult(resultDir, baseline);
            CompatBaselineResultEnricher.writeUpgradeDeletedList(resultDir, baseline, newRoots);
            CompatBaselineResultEnricher.writeJarChangeReport(resultDir, new File(baselineDir.trim()), newRoots);
            CompatBaselineResultEnricher.appendBaselineOverview(resultDir);
            logger.info("类级升级基线报告生成完成: projectId={}, 文件数={}", projectId, enrichedFileNum);
        } catch (Exception e) {
            logger.warn("生成类级升级基线报告失败（不影响检查结果）", e);
        }
    }

    /**
     * 读取项目配置的升级后 jar 路径（jar_dir，或按 compat.package.jar.relative.paths 解析），用于 jar 级变更对比
     */
    private List<File> resolveNewPackageRoots(String projectId) {
        String projectDir = configService.getProjectConfDir() + File.separator + projectId;
        List<String> jarDirs = new JavaCG2ConfigureWrapper(false, projectDir)
                .getOtherConfigList(JavaCG2OtherConfigFileUseListEnum.OCFULE_JAR_DIR);
        List<File> newRoots = new ArrayList<>();
        if (jarDirs != null) {
            for (String jarDir : jarDirs) {
                if (StringUtils.isNotBlank(jarDir)) {
                    newRoots.add(new File(jarDir));
                }
            }
        }
        return newRoots;
    }

    /**
     * 给方法级/字段级结果文件追加升级前基线列（compat.baseline.dir 非空时）：
     * - 旧包有、新包无 → 升级删除；
     * - 旧包也无 → 历史遗留；
     * - 类存在但方法/字段不存在 → 升级变更/新增（需人工确认）。
     * <p>
     * 文件读写与列计算已下沉到 jacg 的 CompatBaselineResultEnricher，CLI 与 MCP 共用同一套逻辑。
     */
    private void enrichMethodLevelBaseline(String projectId, String resultDirPath, ConfigureWrapper indexWrapper) {
        try {
            String baselineDir = indexWrapper.getMainConfig(ConfigCompatKeyEnum.CKE_COMPAT_BASELINE_DIR);
            if (StringUtils.isBlank(baselineDir)) {
                return;
            }
            CompatibilityBaselineIndex baseline = CompatibilityBaselineIndex.load(new File(baselineDir.trim()));
            if (baseline == null) {
                return;
            }
            int enrichedFileNum = CompatBaselineResultEnricher.enrichMethodLevelResult(new File(resultDirPath), baseline);
            // 方法级增强后重新生成 8（包含类级 + 方法/字段级条目，并带新包同 artifact 信息）
            CompatBaselineResultEnricher.writeUpgradeDeletedList(new File(resultDirPath), baseline, resolveNewPackageRoots(projectId));
            // 方法级基线增强后重建 findings.json（包含 ABI）
            CompatFindingsWriter.write(new File(resultDirPath));
            logger.info("方法级结果升级基线列附加完成: 文件数={}", enrichedFileNum);
        } catch (Exception e) {
            logger.warn("方法级结果附加升级基线列失败（不影响检查结果）", e);
        }
    }

    
    // 解压目录必须位于输出根目录的 _jacg_unpack 下
    private void checkUnpackDir(File targetDir, File unpackRoot) {
        try {
            String rootCanonical = unpackRoot.getCanonicalPath();
            String targetCanonical = targetDir.getCanonicalPath();
            if (!targetCanonical.equals(rootCanonical) && !targetCanonical.startsWith(rootCanonical + File.separator)) {
                throw new ExecuteException("解压目录必须位于 " + rootCanonical + " 下: " + targetCanonical);
            }
        } catch (java.io.IOException e) {
            throw new ExecuteException("解压目录校验失败: " + e.getMessage());
        }
    }

    // ==================== 2026-10-22 T1/T2：结构化决策单元查询 + focused小库路径解析 ====================

    @Override
    public List<Map<String, Object>> queryCompatUnits(String projectId, String resultDir, Map<String, String> filters) {
        String dirPath = StringUtils.isBlank(resultDir) ? findLatestResultDir(projectId) : resolveResultDir(resultDir);
        if (dirPath == null) {
            throw new ProjectNotFoundException("未找到兼容性检查结果目录，请先执行兼容性检查或显式传resultDir");
        }
        File packFile = new File(dirPath, CompatAnalysisPackGenerator.PACK_FILE_NAME);
        if (!packFile.isFile()) {
            throw new ProjectNotFoundException("分析包文件不存在: " + packFile.getAbsolutePath());
        }
        Map<String, Map<String, String>> checklistMap = CompatResultFileUtil.readChecklistMap(new File(dirPath));
        List<Map<String, Object>> unitList = new ArrayList<>();
        List<String> headerList = null;
        int limit = parseCompatUnitsLimit(filters);
        for (String line : JavaCG2FileUtil.readFile2List(packFile.getAbsolutePath())) {
            String[] columns = line.split("\t", -1);
            if (headerList == null) {
                headerList = Arrays.asList(columns);
                continue;
            }
            if (columns.length < 3) {
                continue;
            }
            Map<String, Object> unit = new LinkedHashMap<>();
            for (int i = 0; i < headerList.size() && i < columns.length; i++) {
                unit.put(headerList.get(i), columns[i]);
            }
            String unitKey = compatUnitColumn(unit, "优先级") + "|" + compatUnitColumn(unit, "顶层入口类")
                    + "|" + compatUnitColumn(unit, "缺失根包");
            unit.put("单元key", unitKey);
            // 合并人工确认清单中的建议定级/序号等字段（清单可能不含噪音单元，缺失时跳过）
            Map<String, String> checklistRow = checklistMap.get(unitKey);
            if (checklistRow != null) {
                unit.put("序号", checklistRow.get("序号"));
                unit.put("建议定级(预填)", checklistRow.get("建议定级(预填)"));
                unit.put("人工确认结论", checklistRow.get("人工确认结论"));
                unit.put("备注", checklistRow.get("备注"));
            }
            if (!matchCompatUnitFilters(unit, filters)) {
                continue;
            }
            unitList.add(unit);
            if (unitList.size() >= limit) {
                break;
            }
        }
        return unitList;
    }

    @Override
    public String resolveCompatEnvDbPath(String projectId) {
        String projectDir = configService.getProjectConfDir() + File.separator + projectId;
        if (!new File(projectDir).isDirectory()) {
            return null;
        }
        return findCompatEnvDbPath(projectDir);
    }

    @Override
    public boolean isCompatCheckRunning(String projectId) {
        return projectId != null && compatCheckExecutingProjectMap.containsKey(projectId);
    }

    @Override
    public void clearNoDbParseArtifacts(String projectId) {
        if (StringUtils.isBlank(projectId)) {
            return;
        }
        String projectDir = configService.getProjectConfDir() + File.separator + projectId;
        clearNoDbParseArtifacts(projectDir, projectId);
    }

    @Override
    public String resolveFocusedDbPath(String projectId, String resultDir) {
        String dirPath = StringUtils.isBlank(resultDir) ? findLatestResultDir(projectId) : resolveResultDir(resultDir);
        if (dirPath == null) {
            throw new ProjectNotFoundException("未找到兼容性检查结果目录，请先执行兼容性检查或显式传resultDir");
        }
        File reportFile = new File(dirPath, RunnerGenFocusedMethodDb.FOCUSED_DB_REPORT_FILE_NAME);
        if (!reportFile.isFile()) {
            throw new ProjectNotFoundException("未找到focused深挖报告: " + reportFile.getAbsolutePath()
                    + "，请先通过 compat_gen_analysis_pack 传 deepDiveUnits 执行深挖");
        }
        for (String line : JavaCG2FileUtil.readFile2List(reportFile.getAbsolutePath())) {
            if (!line.contains("小库H2路径")) {
                continue;
            }
            String dbPath = extractBacktickContent(line);
            if (StringUtils.isBlank(dbPath) && line.contains("：")) {
                dbPath = line.substring(line.indexOf('：') + 1).trim();
            }
            if (StringUtils.isBlank(dbPath)) {
                continue;
            }
            if (dbPath.endsWith(".mv.db")) {
                dbPath = dbPath.substring(0, dbPath.length() - ".mv.db".length());
            }
            if (!new File(dbPath + ".mv.db").isFile()) {
                throw new ProjectNotFoundException("focused小库不存在（可能已被删除，报告注“用完可删”）: "
                        + dbPath + ".mv.db，请重新执行 deepDiveUnits");
            }
            return dbPath;
        }
        throw new ProjectNotFoundException("focused_db_report.md 中未找到“小库H2路径”: " + reportFile.getAbsolutePath());
    }

    // 提取行内第一对反引号之间的内容（报告格式：- 小库H2路径：`xxx.mv.db`）
    private String extractBacktickContent(String line) {
        int first = line.indexOf('`');
        if (first < 0) {
            return null;
        }
        int second = line.indexOf('`', first + 1);
        return second > first ? line.substring(first + 1, second).trim() : null;
    }

    private String compatUnitColumn(Map<String, Object> unit, String columnName) {
        Object value = unit.get(columnName);
        return value == null ? "" : value.toString();
    }

    private boolean matchCompatUnitFilters(Map<String, Object> unit, Map<String, String> filters) {
        if (filters == null || filters.isEmpty()) {
            return true;
        }
        String priority = filters.get("priority");
        if (StringUtils.isNotBlank(priority)) {
            boolean matched = false;
            for (String item : priority.split(",")) {
                if (compatUnitColumn(unit, "优先级").equals(item.trim())) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return false;
            }
        }
        String entryClass = filters.get("entryClass");
        if (StringUtils.isNotBlank(entryClass) && !compatUnitColumn(unit, "顶层入口类").contains(entryClass)) {
            return false;
        }
        String missingRoot = filters.get("missingRoot");
        if (StringUtils.isNotBlank(missingRoot)) {
            String currentRoot = compatUnitColumn(unit, "缺失根包");
            if (!currentRoot.startsWith(missingRoot) && !currentRoot.contains(missingRoot)) {
                return false;
            }
        }
        String noiseCategory = filters.get("noiseCategory");
        if (StringUtils.isNotBlank(noiseCategory)) {
            String currentNoise = compatUnitColumn(unit, "疑似噪音类别");
            if ("none".equalsIgnoreCase(noiseCategory) || "无".equals(noiseCategory)) {
                if (StringUtils.isNotBlank(currentNoise)) {
                    return false;
                }
            } else if (!currentNoise.equals(noiseCategory)) {
                return false;
            }
        }
        String baselineStatus = filters.get("baselineStatus");
        if (StringUtils.isNotBlank(baselineStatus)) {
            String currentStatus = compatUnitColumn(unit, "升级前存在性");
            if ("none".equalsIgnoreCase(baselineStatus.trim())) {
                if (StringUtils.isNotBlank(currentStatus)) {
                    return false;
                }
            } else if (!currentStatus.contains(mapBaselineStatusFilter(baselineStatus))) {
                return false;
            }
        }
        String keyword = filters.get("keyword");
        if (StringUtils.isNotBlank(keyword)) {
            boolean matched = false;
            for (Object value : unit.values()) {
                if (value != null && value.toString().contains(keyword)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return false;
            }
        }
        return true;
    }

    // 基线状态过滤值映射（支持英文别名或直接传中文片段）
    private String mapBaselineStatusFilter(String value) {
        String normalized = value.trim();
        if ("upgradeRemoved".equalsIgnoreCase(normalized)) {
            return "升级删除";
        }
        if ("historical".equalsIgnoreCase(normalized)) {
            return "历史遗留";
        }
        if ("jdkNotApplicable".equalsIgnoreCase(normalized)) {
            return "JDK 类";
        }
        if ("mixed".equalsIgnoreCase(normalized)) {
            return "混合";
        }
        return normalized;
    }

    private int parseCompatUnitsLimit(Map<String, String> filters) {
        int defaultLimit = 1000;
        int maxLimit = 5000;
        if (filters == null) {
            return defaultLimit;
        }
        String limitValue = filters.get("limit");
        if (StringUtils.isBlank(limitValue)) {
            return defaultLimit;
        }
        try {
            int limit = Integer.parseInt(limitValue.trim());
            return Math.max(1, Math.min(limit, maxLimit));
        } catch (NumberFormatException e) {
            return defaultLimit;
        }
    }

    // 解析结果目录参数：相对路径（时间戳目录名）按输出根目录/_jacg_o_jcc/ 定位，绝对路径直接使用
    private String resolveResultDir(String input) {
        File dir = new File(input);
        if (!dir.isAbsolute()) {
            dir = new File(new File(configService.getOutputRootPath(), JACGConstants.DIR_OUTPUT_JAR_COMPATIBILITY), input);
        }
        if (!dir.isDirectory()) {
            throw new ProjectNotFoundException("结果目录不存在: " + input);
        }
        return dir.getAbsolutePath();
    }
}
