package com._596.community.exception;

import com._596.community.dto.ResultDTO;
import org.springframework.http.ResponseEntity;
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

    @ExceptionHandler(value = PageException.class, produces = "application/json")
    public ResponseEntity<ResultDTO<Void>> jsonPageError(PageException exception) {
        var error = exception.getErrorCode();
        return ResponseEntity.status(error.getStatus()).body(ResultDTO.error(error));
    }

    @ExceptionHandler(value = Exception.class, produces = "application/json")
    public ResponseEntity<ResultDTO<Void>> jsonError(Exception exception, HttpServletRequest request,
                                                      HttpServletResponse response) {
        var status = resolveStatus(exception, request, response);
        return ResponseEntity.status(status).body(ResultDTO.error(ErrorCode.forStatus(status)));
    }

    @ExceptionHandler(PageException.class)
    public ModelAndView handlePageException(PageException exception) {
        var error = exception.getErrorCode();
        return errorPage(error.getStatus(), error);
    }

    @ExceptionHandler(Exception.class)
    public ModelAndView handleUnexpectedException(Exception exception, HttpServletRequest request,
                                                  HttpServletResponse response) {
        var status = resolveStatus(exception, request, response);
        return errorPage(status, ErrorCode.forStatus(status));
    }

    private HttpStatusCode resolveStatus(Exception exception, HttpServletRequest request,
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
        return status;
    }

    private static ModelAndView errorPage(HttpStatusCode status, ErrorCode error) {
        var page = new ModelAndView("error");
        page.setStatus(status);
        page.addObject("status", status.value());
        page.addObject("errorCode", error.getCode());
        page.addObject("errorMessage", error.getMessage());
        return page;
    }
}
