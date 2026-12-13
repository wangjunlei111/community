package com._596.community.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.ModelAndView;

@Slf4j
@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(PageException.class)
    public ModelAndView handlePageException(PageException exception) {
        return errorPage(exception.getStatus(), exception.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ModelAndView handleUnexpectedException(Exception exception, HttpServletRequest request,
                                                  HttpServletResponse response) {
        HttpStatusCode status;
        // 保留 Spring MVC 决定的 HTTP 状态和响应头，错误页使用固定提示。
        if (exception instanceof ErrorResponse error) {
            status = error.getStatusCode();
            error.getHeaders().forEach((name, values) -> values.forEach(value -> response.addHeader(name, value)));
        } else if (exception instanceof TypeMismatchException || exception instanceof MultipartException) {
            status = HttpStatus.BAD_REQUEST;
        } else {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }

        if (status.is5xxServerError()) {
            log.error("Request failed: {} {}", request.getMethod(), request.getRequestURI(), exception);
        }
        return errorPage(status, defaultMessage(status));
    }

    private static ModelAndView errorPage(HttpStatusCode status, String message) {
        var page = new ModelAndView("error");
        page.setStatus(status);
        page.addObject("status", status.value());
        page.addObject("errorMessage", message);
        return page;
    }

    private static String defaultMessage(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> "请求参数有误，请检查后重试。";
            case 403 -> "你没有权限执行此操作。";
            case 404 -> "你要访问的页面不存在。";
            case 405 -> "该页面不支持此请求方式。";
            case 413 -> "上传的文件或提交内容过大，请缩小后重试。";
            case 415 -> "提交的内容格式不受支持。";
            default -> status.is5xxServerError() ? "服务器暂时无法完成请求，请稍后重试。" : "请求无法完成，请返回首页。";
        };
    }
}
