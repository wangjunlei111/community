package com._596.community.controller;

import jakarta.servlet.http.HttpSession;
import org.springframework.web.util.WebUtils;

import java.util.UUID;

enum FormToken {
    PUBLISH("publishToken"), COMMENT("postCommentToken");

    private final String key;

    FormToken(String key) {
        this.key = key;
    }

    String getOrCreate(HttpSession session) {
        synchronized (WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(key) == null) {
                session.setAttribute(key, UUID.randomUUID().toString());
            }
            return (String) session.getAttribute(key);
        }
    }

    boolean matches(HttpSession session, String token) {
        return token != null && !token.isBlank() && token.equals(session.getAttribute(key));
    }
}
