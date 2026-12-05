package com.github.adrninistrator.jacgserver.model.vo;

import java.util.List;
import java.util.Map;

/**
 * 兼容性检查预检结果（compat_preflight 返回）
 *
 * @author adrninistrator
 * @date 2026/11/18
 */
public class CompatPreflightResultVO {

    // 是否无 FAIL 项
    private boolean passed;

    // 明细：item/status/code/detail/suggestion
    private List<Map<String, Object>> items;

    public boolean isPassed() {
        return passed;
    }

    public void setPassed(boolean passed) {
        this.passed = passed;
    }

    public List<Map<String, Object>> getItems() {
        return items;
    }

    public void setItems(List<Map<String, Object>> items) {
        this.items = items;
    }
}