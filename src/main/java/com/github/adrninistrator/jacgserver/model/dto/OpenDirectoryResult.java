package com.github.adrninistrator.jacgserver.model.dto;

/**
 * 打开目录的结果
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public class OpenDirectoryResult {
    private final boolean success;
    private final String message;

    public OpenDirectoryResult(boolean success, String message) {
        this.success = success;
        this.message = message;
    }

    public boolean isSuccess() {
        return success;
    }

    public String getMessage() {
        return message;
    }
}
