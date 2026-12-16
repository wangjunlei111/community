package com._596.community.interceptor;

import com._596.community.dto.GithubUser;
import com._596.community.service.AccessService;
import lombok.RequiredArgsConstructor;
import java.util.UUID;
import org.springframework.web.util.WebUtils;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class SessionInterceptor implements HandlerInterceptor {

    private final AccessService access;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (!(handler instanceof HandlerMethod method)) return true;
        boolean action = method.hasMethodAnnotation(CommunityAction.class);
        var session = request.getSession(false);
        if (session != null && session.getAttribute("user") instanceof GithubUser user && user.getId() != null) {
            var viewer = access.viewer(user.getId().toString());
            if (viewer == null) {
                session.invalidate();
                throw new PageException(ErrorCode.FORBIDDEN);
            }
            request.setAttribute("viewer", viewer);
            synchronized (WebUtils.getSessionMutex(session)) {
                if (session.getAttribute("actionToken") == null) {
                    session.setAttribute("actionToken", UUID.randomUUID().toString());
                }
            }
            if (action && (!"POST".equals(request.getMethod())
                    || !session.getAttribute("actionToken").equals(request.getParameter("actionToken")))) {
                throw new PageException(ErrorCode.FORBIDDEN);
            }
            return true;
        }
        if (!action && !method.hasMethodAnnotation(RequireLogin.class)
                && !method.getBeanType().isAnnotationPresent(RequireLogin.class)) return true;

        if (method.hasMethodAnnotation(ResponseBody.class)
                || "XMLHttpRequest".equals(request.getHeader("X-Requested-With"))) {
            throw new PageException(ErrorCode.NOT_LOGIN);
        }
        response.sendRedirect(request.getContextPath() + "/login/github");
        return false;
    }
}
