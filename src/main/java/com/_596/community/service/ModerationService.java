package com._596.community.service;

import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.mapper.ModerationMapper;
import com._596.community.mapper.PostCommentMapper;
import com._596.community.service.AccessService.Viewer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Set;

@Service
@lombok.extern.slf4j.Slf4j
@RequiredArgsConstructor
public class ModerationService {
    private final ModerationMapper moderation;
    private final InteractionService posts;
    private final PostCommentService comments;
    private final PostCommentMapper commentMapper;
    private final AccessService access;

    @Transactional
    public void report(long post, Long comment, int user, String reason) {
        String text = reason.strip();
        if (text.isEmpty() || text.length() > 500) throw new PageException(ErrorCode.BAD_REQUEST);
        int owner = posts.lock(post);
        if (comment != null) {
            Integer author = commentMapper.lockAuthor(post, comment);
            if (author == null) throw new PageException(ErrorCode.COMMENT_NOT_FOUND);
            owner = author;
        }
        if (owner == user) throw new PageException(ErrorCode.FORBIDDEN);
        moderation.report(post, comment, user, text);
        log.info("report.create post={} actor={}", post, user);
    }

    @Transactional
    public void review(long id, String decision, Viewer viewer) {
        viewer.requireAdmin();
        if (!Set.of("dismiss","remove").contains(decision)) throw new PageException(ErrorCode.BAD_REQUEST);
        var report = moderation.find(id);
        if (report == null || moderation.review(id, viewer.id(), decision) != 1)
            throw new PageException(ErrorCode.NOT_FOUND);
        log.info("report.review id={} actor={} decision={}", id, viewer.id(), decision);
        if (!report.deleted() && decision.equals("remove")) {
            if (report.commentId() == null) posts.delete(report.postId(), viewer);
            else comments.moderate(report.postId(), report.commentId(), viewer);
        }
    }

    public void ban(int id, boolean banned, Viewer viewer) {
        viewer.requireAdmin();
        String account = moderation.account(id);
        if (account == null) throw new PageException(ErrorCode.NOT_FOUND);
        if (access.isAdmin(account)) throw new PageException(ErrorCode.FORBIDDEN);
        moderation.ban(account, banned);
        log.info("account.ban actor={} target={} banned={}", viewer.id(), id, banned);
    }

    public void flag(long post, String flag, boolean active, Viewer viewer) {
        viewer.requireAdmin();
        int rows = switch (flag) {
            case "pin" -> moderation.pin(post, active);
            case "feature" -> moderation.feature(post, active);
            default -> throw new PageException(ErrorCode.BAD_REQUEST);
        };
        if (rows == 0) throw new PageException(ErrorCode.POST_NOT_FOUND);
    }
}
