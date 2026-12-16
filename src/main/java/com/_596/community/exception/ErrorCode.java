package com._596.community.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/** 编号是客户端契约，提示语可以调整，已发布的编号不要复用。 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    NOT_LOGIN(1001, HttpStatus.UNAUTHORIZED, "登录已过期，请重新登录后再发送。"),
    NO_PERMISSION(1002, HttpStatus.FORBIDDEN, "只有作者可以编辑这篇帖子。"),
    COMMENT_TOKEN_EXPIRED(1003, HttpStatus.FORBIDDEN, "评论表单已失效，请刷新帖子后重试。"),
    EDIT_TOKEN_EXPIRED(1004, HttpStatus.FORBIDDEN, "编辑表单已失效，请重新打开编辑页。"),
    ACCOUNT_NOT_FOUND(1005, HttpStatus.UNAUTHORIZED, "社区账号不存在，请重新登录。"),
    PROFILE_NOT_FOUND(1006, HttpStatus.NOT_FOUND, "这个个人中心栏目不存在。"),
    POST_NOT_FOUND(2001, HttpStatus.NOT_FOUND, "这篇帖子不存在。"),
    IMAGE_NOT_FOUND(2002, HttpStatus.NOT_FOUND, "这篇帖子的配图不存在。"),
    COMMENT_NOT_FOUND(3001, HttpStatus.NOT_FOUND, "这条评论不存在，或不属于当前帖子。"),
    COMMENT_INVALID(3002, HttpStatus.BAD_REQUEST, "请输入 1 至 2000 个字符。"),
    COMMENT_CONFLICT(3003, HttpStatus.CONFLICT, "此表单已提交，请刷新后再试。"),
    COMMENT_FORBIDDEN(3004, HttpStatus.FORBIDDEN, "只能删除自己的评论。"),
    TEAM_CLOSED(3100, HttpStatus.CONFLICT, "队伍已满员或招募已结束。"),
    BAD_REQUEST(4000, HttpStatus.BAD_REQUEST, "请求参数有误，请检查后重试。"),
    FORBIDDEN(4003, HttpStatus.FORBIDDEN, "你没有权限执行此操作。"),
    NOT_FOUND(4004, HttpStatus.NOT_FOUND, "你要访问的页面不存在。"),
    METHOD_NOT_ALLOWED(4005, HttpStatus.METHOD_NOT_ALLOWED, "该页面不支持此请求方式。"),
    TOO_LARGE(4013, HttpStatus.valueOf(413), "上传的文件或提交内容过大，请缩小后重试。"),
    UNSUPPORTED_MEDIA(4015, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "提交的内容格式不受支持。"),
    REQUEST_FAILED(4099, HttpStatus.BAD_REQUEST, "请求无法完成，请返回首页。"),
    SYSTEM_ERROR(5001, HttpStatus.INTERNAL_SERVER_ERROR, "服务器暂时无法完成请求，请稍后重试。");

    private final int code;
    private final HttpStatus status;
    private final String message;

    // 框架错误保留实际 HTTP 状态，避免向用户暴露原始异常消息。
    public static ErrorCode forStatus(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> BAD_REQUEST;
            case 403 -> FORBIDDEN;
            case 404 -> NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 413 -> TOO_LARGE;
            case 415 -> UNSUPPORTED_MEDIA;
            default -> status.is5xxServerError() ? SYSTEM_ERROR : REQUEST_FAILED;
        };
    }
}
