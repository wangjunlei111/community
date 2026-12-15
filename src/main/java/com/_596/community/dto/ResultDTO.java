package com._596.community.dto;

import com._596.community.exception.ErrorCode;

public record ResultDTO<T>(boolean success, int code, String message, T data) {
    public static <T> ResultDTO<T> ok(T data) {
        return new ResultDTO<>(true, 0, "请求成功", data);
    }

    public static ResultDTO<Void> error(ErrorCode error) {
        return new ResultDTO<>(false, error.getCode(), error.getMessage(), null);
    }
}
