package com.github.adrninistrator.jacgserver.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 项目配置文件缺失键自动补齐（2026-10-18）
 * <p>
 * 背景：jacg/javacg2 新版本会新增配置参数，其中部分参数（如 {@code db.h2.compact}）要求在配置文件中显式指定；
 * 存量项目的配置文件由旧版本模板写入、缺少新增键，新版本运行时会报
 * "需要使用的配置参数未在配置文件中指定" 导致检查/分析/查询全部不可用。
 * <p>
 * 处理方式：以 classpath 中库自带的标准配置模板为参照，将项目中缺失的键（连同其注释块）以模板默认值追加到
 * 配置文件末尾。只追加缺失键，不修改已存在的键（用户对已有参数的修改全部保留）。幂等，可重复执行。
 * <p>
 * 调用时机：
 * 1. 服务启动时（{@code ProjectConfigBackfillRunner}）对所有注册项目及其模板目录执行一次；
 * 2. 兼容性检查入口（executeCompatAnalysis）兜底执行（覆盖服务运行期间被外部替换/还原的项目目录）。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class ProjectConfigBackfill {

    private static final Logger logger = LoggerFactory.getLogger(ProjectConfigBackfill.class);

    /*
        需要检查补齐的配置文件（相对项目目录路径，与classpath中的模板资源路径一致）
        - _jacg_config/config.properties：jacg主配置（ConfigKeyEnum）
        - _jacg_config/config_db.properties：jacg数据库配置（ConfigDbKeyEnum，db.h2.compact等要求显式存在）
        - _jacg_config/compat.properties：jacg兼容性检查配置（ConfigCompatKeyEnum，2026-11-06 拆分；文件缺失时按模板创建）
        - _javacg2_config/config.properties：javacg2主配置（JavaCG2ConfigKeyEnum）
        其余配置文件（jar_dir等List/Set/EL配置）为项目数据文件、非模板默认值，不补齐；EL配置文件缺失由copyMissingElConfigFiles处理
     */
    private static final String[] CONFIG_FILE_PATHS = {
            "_jacg_config/config.properties",
            "_jacg_config/config_db.properties",
            "_javacg2_config/config.properties"
    };

    private static final String BACKFILL_HEADER = "# 以下配置参数由服务自动补齐（库版本升级新增参数，使用默认值，可按需修改）";

    /**
     * 对一个目录补齐缺失的配置键（项目目录或模板目录）
     *
     * @param dir 目录路径
     * @return 补齐的键数量
     */
    public int backfillDir(String dir) {
        // 2026-10-18：补齐逻辑迁移至jacg（com.adrninistrator.jacg.conf.JACGConfigBackfill），
        // 模板读取/键解析/注释块追加与库同仓维护；本类保留为server侧入口（启动Runner与检查入口调用）
        return com.adrninistrator.jacg.conf.JACGConfigBackfill.backfillDir(dir);
    }
}
