package com.github.adrninistrator.jacgserver.model.vo;

import java.util.List;
import java.util.Map;

/**
 * 两期兼容性检查分析包的差异（compat_result_diff 工具返回）
 *
 * @author adrninistrator
 * @since 1.1.0
 */
public class CompatDiffVO {

    // 项目ID
    private String projectId;

    // 旧分析包结果目录
    private String oldResultDirPath;

    // 新分析包结果目录
    private String newResultDirPath;

    // 旧期全量记录数
    private int oldRecordNum;

    // 新期全量记录数
    private int newRecordNum;

    // 新增记录数（新有旧无——修复后不应再出现的风险回归）
    private int addedNum;

    // 消失记录数（旧有新无——已修复或已忽略）
    private int removedNum;

    // 不变记录数
    private int unchangedNum;

    // 新增记录按缺失根包聚合（根包 → 数量）
    private Map<String, Integer> addedByMissingRoot;

    // 消失记录按缺失根包聚合（根包 → 数量）
    private Map<String, Integer> removedByMissingRoot;

    // 新增记录示例（引用类 -> 缺失类，最多20条）
    private List<String> addedRecords;

    // 消失记录示例（引用类 -> 缺失类，最多20条）
    private List<String> removedRecords;

    // ==================== 方法级对比（2026-10-18新增） ====================

    // 是否执行了方法级对比（两期均存在方法级结果文件时true；某期未执行方法级检查时false）
    private Boolean methodLevelCompared;

    // 未执行方法级对比时的说明
    private String methodLevelNote;

    // 旧期方法级记录数（b.2问题+b.3噪音合并口径）
    private int methodOldRecordNum;

    // 新期方法级记录数
    private int methodNewRecordNum;

    // 方法级新增记录数（新有旧无——缺失被调用方法的回归需排查）
    private int methodAddedNum;

    // 方法级消失记录数（旧有新无——已修复或已忽略）
    private int methodRemovedNum;

    // 方法级不变记录数
    private int methodUnchangedNum;

    // 方法级新增记录按缺失类根包聚合（根包 → 数量）
    private Map<String, Integer> methodAddedByMissingRoot;

    // 方法级消失记录按缺失类根包聚合（根包 → 数量）
    private Map<String, Integer> methodRemovedByMissingRoot;

    // 方法级新增记录示例（记录类型 调用方法 -> 被调用方法，最多20条）
    private List<String> methodAddedRecords;

    // 方法级消失记录示例（记录类型 调用方法 -> 被调用方法，最多20条）
    private List<String> methodRemovedRecords;

    // ==================== 字段级对比（2026-10-18新增） ====================

    // 是否执行了字段级对比（两期均存在字段级结果文件时true）
    private Boolean fieldLevelCompared;

    // 未执行字段级对比时的说明
    private String fieldLevelNote;

    // 旧期字段级记录数（c.2问题+c.3噪音合并口径）
    private int fieldOldRecordNum;

    // 新期字段级记录数
    private int fieldNewRecordNum;

    // 字段级新增记录数（新有旧无——缺失字段的回归需排查）
    private int fieldAddedNum;

    // 字段级消失记录数（旧有新无——已修复或已忽略）
    private int fieldRemovedNum;

    // 字段级不变记录数
    private int fieldUnchangedNum;

    // 字段级新增记录按字段所在类根包聚合（根包 → 数量）
    private Map<String, Integer> fieldAddedByMissingRoot;

    // 字段级消失记录按字段所在类根包聚合（根包 → 数量）
    private Map<String, Integer> fieldRemovedByMissingRoot;

    // 字段级新增记录示例（使用字段的方法 -> 字段所在类.字段名，最多20条）
    private List<String> fieldAddedRecords;

    // 字段级消失记录示例（使用字段的方法 -> 字段所在类.字段名，最多20条）
    private List<String> fieldRemovedRecords;

    // ==================== 审计结论（2026-10-23，T9） ====================

    // 审计是否通过：类级/方法级/字段级（仅已对比的层级）新增数均为0
    private Boolean auditPassed;

    // 审计说明（未通过时指出哪一级有新增）
    private String auditMessage;

    // 两期口径是否一致（项目类范围表达式 + 组织内部包前缀 + 参与检查的jar路径集合）；null=无法判断
    private Boolean scopeConsistent;

    // 口径检查说明（不一致时列出前缀/jar差异）
    private String scopeNote;

    // ==================== 严格文件对比（2026-11-04，strict=true） ====================

    // 是否执行了严格文件对比（逐文件字节级）
    private Boolean strictCompared;

    // 严格对比是否通过：无缺失、无新增、无内容差异
    private Boolean strictPassed;

    // 严格对比的文件总数（两期同名的 .md/.tsv 结果文件）
    private Integer strictComparedFiles;

    // 严格对比内容完全一致的文件数
    private Integer strictIdenticalFiles;

    // 仅旧期存在（新期缺失）的文件，如 a.* 未产出
    private List<String> strictMissingFiles;

    // 仅新期存在（旧期没有）的文件
    private List<String> strictExtraFiles;

    // 两期同名但内容不同（含 catch 守卫后缀、行顺序、表头差异）
    private List<String> strictDifferentFiles;

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public String getOldResultDirPath() {
        return oldResultDirPath;
    }

    public void setOldResultDirPath(String oldResultDirPath) {
        this.oldResultDirPath = oldResultDirPath;
    }

    public String getNewResultDirPath() {
        return newResultDirPath;
    }

    public void setNewResultDirPath(String newResultDirPath) {
        this.newResultDirPath = newResultDirPath;
    }

    public int getOldRecordNum() {
        return oldRecordNum;
    }

    public void setOldRecordNum(int oldRecordNum) {
        this.oldRecordNum = oldRecordNum;
    }

    public int getNewRecordNum() {
        return newRecordNum;
    }

    public void setNewRecordNum(int newRecordNum) {
        this.newRecordNum = newRecordNum;
    }

    public int getAddedNum() {
        return addedNum;
    }

    public void setAddedNum(int addedNum) {
        this.addedNum = addedNum;
    }

    public int getRemovedNum() {
        return removedNum;
    }

    public void setRemovedNum(int removedNum) {
        this.removedNum = removedNum;
    }

    public int getUnchangedNum() {
        return unchangedNum;
    }

    public void setUnchangedNum(int unchangedNum) {
        this.unchangedNum = unchangedNum;
    }

    public Map<String, Integer> getAddedByMissingRoot() {
        return addedByMissingRoot;
    }

    public void setAddedByMissingRoot(Map<String, Integer> addedByMissingRoot) {
        this.addedByMissingRoot = addedByMissingRoot;
    }

    public Map<String, Integer> getRemovedByMissingRoot() {
        return removedByMissingRoot;
    }

    public void setRemovedByMissingRoot(Map<String, Integer> removedByMissingRoot) {
        this.removedByMissingRoot = removedByMissingRoot;
    }

    public List<String> getAddedRecords() {
        return addedRecords;
    }

    public void setAddedRecords(List<String> addedRecords) {
        this.addedRecords = addedRecords;
    }

    public List<String> getRemovedRecords() {
        return removedRecords;
    }

    public void setRemovedRecords(List<String> removedRecords) {
        this.removedRecords = removedRecords;
    }

    public Boolean getMethodLevelCompared() {
        return methodLevelCompared;
    }

    public void setMethodLevelCompared(Boolean methodLevelCompared) {
        this.methodLevelCompared = methodLevelCompared;
    }

    public String getMethodLevelNote() {
        return methodLevelNote;
    }

    public void setMethodLevelNote(String methodLevelNote) {
        this.methodLevelNote = methodLevelNote;
    }

    public int getMethodOldRecordNum() {
        return methodOldRecordNum;
    }

    public void setMethodOldRecordNum(int methodOldRecordNum) {
        this.methodOldRecordNum = methodOldRecordNum;
    }

    public int getMethodNewRecordNum() {
        return methodNewRecordNum;
    }

    public void setMethodNewRecordNum(int methodNewRecordNum) {
        this.methodNewRecordNum = methodNewRecordNum;
    }

    public int getMethodAddedNum() {
        return methodAddedNum;
    }

    public void setMethodAddedNum(int methodAddedNum) {
        this.methodAddedNum = methodAddedNum;
    }

    public int getMethodRemovedNum() {
        return methodRemovedNum;
    }

    public void setMethodRemovedNum(int methodRemovedNum) {
        this.methodRemovedNum = methodRemovedNum;
    }

    public int getMethodUnchangedNum() {
        return methodUnchangedNum;
    }

    public void setMethodUnchangedNum(int methodUnchangedNum) {
        this.methodUnchangedNum = methodUnchangedNum;
    }

    public Map<String, Integer> getMethodAddedByMissingRoot() {
        return methodAddedByMissingRoot;
    }

    public void setMethodAddedByMissingRoot(Map<String, Integer> methodAddedByMissingRoot) {
        this.methodAddedByMissingRoot = methodAddedByMissingRoot;
    }

    public Map<String, Integer> getMethodRemovedByMissingRoot() {
        return methodRemovedByMissingRoot;
    }

    public void setMethodRemovedByMissingRoot(Map<String, Integer> methodRemovedByMissingRoot) {
        this.methodRemovedByMissingRoot = methodRemovedByMissingRoot;
    }

    public List<String> getMethodAddedRecords() {
        return methodAddedRecords;
    }

    public void setMethodAddedRecords(List<String> methodAddedRecords) {
        this.methodAddedRecords = methodAddedRecords;
    }

    public List<String> getMethodRemovedRecords() {
        return methodRemovedRecords;
    }

    public void setMethodRemovedRecords(List<String> methodRemovedRecords) {
        this.methodRemovedRecords = methodRemovedRecords;
    }

    public Boolean getFieldLevelCompared() {
        return fieldLevelCompared;
    }

    public void setFieldLevelCompared(Boolean fieldLevelCompared) {
        this.fieldLevelCompared = fieldLevelCompared;
    }

    public String getFieldLevelNote() {
        return fieldLevelNote;
    }

    public void setFieldLevelNote(String fieldLevelNote) {
        this.fieldLevelNote = fieldLevelNote;
    }

    public int getFieldOldRecordNum() {
        return fieldOldRecordNum;
    }

    public void setFieldOldRecordNum(int fieldOldRecordNum) {
        this.fieldOldRecordNum = fieldOldRecordNum;
    }

    public int getFieldNewRecordNum() {
        return fieldNewRecordNum;
    }

    public void setFieldNewRecordNum(int fieldNewRecordNum) {
        this.fieldNewRecordNum = fieldNewRecordNum;
    }

    public int getFieldAddedNum() {
        return fieldAddedNum;
    }

    public void setFieldAddedNum(int fieldAddedNum) {
        this.fieldAddedNum = fieldAddedNum;
    }

    public int getFieldRemovedNum() {
        return fieldRemovedNum;
    }

    public void setFieldRemovedNum(int fieldRemovedNum) {
        this.fieldRemovedNum = fieldRemovedNum;
    }

    public int getFieldUnchangedNum() {
        return fieldUnchangedNum;
    }

    public void setFieldUnchangedNum(int fieldUnchangedNum) {
        this.fieldUnchangedNum = fieldUnchangedNum;
    }

    public Map<String, Integer> getFieldAddedByMissingRoot() {
        return fieldAddedByMissingRoot;
    }

    public void setFieldAddedByMissingRoot(Map<String, Integer> fieldAddedByMissingRoot) {
        this.fieldAddedByMissingRoot = fieldAddedByMissingRoot;
    }

    public Map<String, Integer> getFieldRemovedByMissingRoot() {
        return fieldRemovedByMissingRoot;
    }

    public void setFieldRemovedByMissingRoot(Map<String, Integer> fieldRemovedByMissingRoot) {
        this.fieldRemovedByMissingRoot = fieldRemovedByMissingRoot;
    }

    public List<String> getFieldAddedRecords() {
        return fieldAddedRecords;
    }

    public void setFieldAddedRecords(List<String> fieldAddedRecords) {
        this.fieldAddedRecords = fieldAddedRecords;
    }

    public List<String> getFieldRemovedRecords() {
        return fieldRemovedRecords;
    }

    public void setFieldRemovedRecords(List<String> fieldRemovedRecords) {
        this.fieldRemovedRecords = fieldRemovedRecords;
    }

    public Boolean getAuditPassed() {
        return auditPassed;
    }

    public void setAuditPassed(Boolean auditPassed) {
        this.auditPassed = auditPassed;
    }

    public String getAuditMessage() {
        return auditMessage;
    }

    public void setAuditMessage(String auditMessage) {
        this.auditMessage = auditMessage;
    }

    public Boolean getScopeConsistent() {
        return scopeConsistent;
    }

    public void setScopeConsistent(Boolean scopeConsistent) {
        this.scopeConsistent = scopeConsistent;
    }

    public String getScopeNote() {
        return scopeNote;
    }

    public void setScopeNote(String scopeNote) {
        this.scopeNote = scopeNote;
    }

    public Boolean getStrictCompared() {
        return strictCompared;
    }

    public void setStrictCompared(Boolean strictCompared) {
        this.strictCompared = strictCompared;
    }

    public Boolean getStrictPassed() {
        return strictPassed;
    }

    public void setStrictPassed(Boolean strictPassed) {
        this.strictPassed = strictPassed;
    }

    public Integer getStrictComparedFiles() {
        return strictComparedFiles;
    }

    public void setStrictComparedFiles(Integer strictComparedFiles) {
        this.strictComparedFiles = strictComparedFiles;
    }

    public Integer getStrictIdenticalFiles() {
        return strictIdenticalFiles;
    }

    public void setStrictIdenticalFiles(Integer strictIdenticalFiles) {
        this.strictIdenticalFiles = strictIdenticalFiles;
    }

    public List<String> getStrictMissingFiles() {
        return strictMissingFiles;
    }

    public void setStrictMissingFiles(List<String> strictMissingFiles) {
        this.strictMissingFiles = strictMissingFiles;
    }

    public List<String> getStrictExtraFiles() {
        return strictExtraFiles;
    }

    public void setStrictExtraFiles(List<String> strictExtraFiles) {
        this.strictExtraFiles = strictExtraFiles;
    }

    public List<String> getStrictDifferentFiles() {
        return strictDifferentFiles;
    }

    public void setStrictDifferentFiles(List<String> strictDifferentFiles) {
        this.strictDifferentFiles = strictDifferentFiles;
    }
}