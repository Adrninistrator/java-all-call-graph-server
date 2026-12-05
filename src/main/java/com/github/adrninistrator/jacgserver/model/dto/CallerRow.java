package com.github.adrninistrator.jacgserver.model.dto;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * 方法调用行 DTO（§十 结论四）。
 * <p>
 * 替代 {@code MetadataService.query4Callee/query4Caller} 原返回的 {@code Map<String,Object>}：
 * 统一 callers/callees 的行结构，<b>两个角色的 HASH 同时输出</b>（callerMethodHash + calleeMethodHash），
 * 消除原 methodHash 三名（calleeMethodHash / callerMethodHash / methodHash）与 fullMethod 裸名 vs 拆分的不一致。
 * <p>
 * 字段名与原 Map key 一致（callerFullMethod 等），仅统一结构并补全缺失的对方 HASH；null 字段按默认 ALWAYS 序列化为 JSON null，
 * 与原 Map.put(key, null) 行为一致。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@JsonPropertyOrder({"callerFullMethod", "calleeFullMethod", "callerMethodHash", "calleeMethodHash", "callerLineNumber", "callType", "calleeObjType", "actualReturnType"})
public class CallerRow {

    /** 调用方完整方法 */
    private String callerFullMethod;

    /** 被调用方完整方法 */
    private String calleeFullMethod;

    /** 调用方方法HASH */
    private String callerMethodHash;

    /** 被调用方方法HASH */
    private String calleeMethodHash;

    /** 调用方代码行号 */
    private Integer callerLineNumber;

    /** 调用类型（VIR/INT/SPE/STA/DYN） */
    private String callType;

    /** 被调用方对象类型（多态/接口实现线索，§3.2） */
    private String calleeObjType;

    /** 实际返回类型（多态/接口实现线索，§3.2） */
    private String actualReturnType;

    public String getCallerFullMethod() {
        return callerFullMethod;
    }

    public void setCallerFullMethod(String callerFullMethod) {
        this.callerFullMethod = callerFullMethod;
    }

    public String getCalleeFullMethod() {
        return calleeFullMethod;
    }

    public void setCalleeFullMethod(String calleeFullMethod) {
        this.calleeFullMethod = calleeFullMethod;
    }

    public String getCallerMethodHash() {
        return callerMethodHash;
    }

    public void setCallerMethodHash(String callerMethodHash) {
        this.callerMethodHash = callerMethodHash;
    }

    public String getCalleeMethodHash() {
        return calleeMethodHash;
    }

    public void setCalleeMethodHash(String calleeMethodHash) {
        this.calleeMethodHash = calleeMethodHash;
    }

    public Integer getCallerLineNumber() {
        return callerLineNumber;
    }

    public void setCallerLineNumber(Integer callerLineNumber) {
        this.callerLineNumber = callerLineNumber;
    }

    public String getCallType() {
        return callType;
    }

    public void setCallType(String callType) {
        this.callType = callType;
    }

    public String getCalleeObjType() {
        return calleeObjType;
    }

    public void setCalleeObjType(String calleeObjType) {
        this.calleeObjType = calleeObjType;
    }

    public String getActualReturnType() {
        return actualReturnType;
    }

    public void setActualReturnType(String actualReturnType) {
        this.actualReturnType = actualReturnType;
    }
}
