package com.github.adrninistrator.jacgserver.model.vo;

import java.util.List;

/**
 * 兼容性检查输入压缩包解压结果（unpack_compat_input 返回）
 *
 * @author adrninistrator
 * @since 1.4.0
 */
public class CompatUnpackResultVO {

    // 原始压缩包路径
    private String archivePath;

    // 解压目录（绝对路径）
    private String unpackDir;

    // 解压出的文件数
    private Integer fileNum;

    // 解压出的总大小（MB）
    private Long sizeMb;

    // 因安全限制跳过的条目数（绝对路径/../符号链接等）
    private Integer skippedNum;

    // 建议输入路径（按 compat.package.jar.relative.paths 配置；未配置时为单个 jar 或解压根目录）
    private List<String> suggestedJarPaths;

    // 检测到的含 jar 子目录及 jar 数（如 apps:1、lib:290）
    private List<com.adrninistrator.jacg.compatibility.archive.JarDirInfo> jarDirs;

    // 使用提示
    private String message;

    public String getArchivePath() {
        return archivePath;
    }

    public void setArchivePath(String archivePath) {
        this.archivePath = archivePath;
    }

    public String getUnpackDir() {
        return unpackDir;
    }

    public void setUnpackDir(String unpackDir) {
        this.unpackDir = unpackDir;
    }

    public Integer getFileNum() {
        return fileNum;
    }

    public void setFileNum(Integer fileNum) {
        this.fileNum = fileNum;
    }

    public Long getSizeMb() {
        return sizeMb;
    }

    public void setSizeMb(Long sizeMb) {
        this.sizeMb = sizeMb;
    }

    public Integer getSkippedNum() {
        return skippedNum;
    }

    public void setSkippedNum(Integer skippedNum) {
        this.skippedNum = skippedNum;
    }

    public List<String> getSuggestedJarPaths() {
        return suggestedJarPaths;
    }

    public void setSuggestedJarPaths(List<String> suggestedJarPaths) {
        this.suggestedJarPaths = suggestedJarPaths;
    }

    public List<com.adrninistrator.jacg.compatibility.archive.JarDirInfo> getJarDirs() {
        return jarDirs;
    }

    public void setJarDirs(List<com.adrninistrator.jacg.compatibility.archive.JarDirInfo> jarDirs) {
        this.jarDirs = jarDirs;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}