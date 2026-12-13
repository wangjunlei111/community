package com._596.community.interceptor;

import com._596.community.dto.GithubUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

@Component
public class SessionInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (!(handler instanceof HandlerMethod method)
                || !(method.hasMethodAnnotation(RequireLogin.class)
                    || method.getBeanType().isAnnotationPresent(RequireLogin.class))) {
            return true;
        }

        // 只读取既有会话，访客的登录检查不创建新会话。
        var session = request.getSession(false);
        if (session != null && session.getAttribute("user") instanceof GithubUser user && user.getId() != null) {
            return true;
        }

        response.sendRedirect(request.getContextPath() + "/login/github");
        return false;
    }
}
