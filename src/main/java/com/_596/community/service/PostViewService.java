package com._596.community.service;

import com._596.community.mapper.PostViewMapper;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

@Service
@RequiredArgsConstructor
public class PostViewService {
    private static final String VIEWER_KEY = "postViewerKey";
    private static final long VIEW_WINDOW_MILLIS = 30 * 60 * 1000L;
    private final PostViewMapper mapper;

    @Transactional
    public long recordView(long postId, HttpSession session) {
        long now = System.currentTimeMillis();
        byte[] viewerKey = getViewerKey(session);
        int marked;
        try {
            marked = mapper.markVisit(postId, viewerKey, now, now - VIEW_WINDOW_MILLIS);
        } catch (DuplicateKeyException concurrentInsert) {
            // 同一会话的两个首次请求可能同时尝试插入，由写入成功的请求负责累加。
            marked = 0;
        }
        if (marked != 0) {
            return mapper.incrementViewCount(postId);
        }
        return mapper.findViewCount(postId);
    }

    @Scheduled(fixedDelay = VIEW_WINDOW_MILLIS, initialDelay = VIEW_WINDOW_MILLIS)
    public void clearExpiredWindows() {
        mapper.deleteExpired(System.currentTimeMillis() - VIEW_WINDOW_MILLIS);
    }

    private static byte[] getViewerKey(HttpSession session) {
        if (session.getAttribute(VIEWER_KEY) instanceof byte[] stored) {
            return stored;
        }
        try {
            // 存储会话标识的摘要，登录时即使更换会话 ID 也沿用该值。
            byte[] key = MessageDigest.getInstance("SHA-256")
                    .digest(session.getId().getBytes(StandardCharsets.UTF_8));
            session.setAttribute(VIEWER_KEY, key);
            return key;
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
