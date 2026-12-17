package com._596.community.service;

import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.mapper.InteractionMapper;
import com._596.community.mapper.NotificationMapper;
import com._596.community.service.AccessService.Viewer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Set;

@Service
@lombok.extern.slf4j.Slf4j
@RequiredArgsConstructor
public class InteractionService {
    private final InteractionMapper actions;
    private final NotificationMapper notices;

    public int lock(long post) {
        Integer owner = actions.lockPost(post);
        if (owner == null) throw new PageException(ErrorCode.POST_NOT_FOUND);
        return owner;
    }

    @Transactional
    public void delete(long post, Viewer viewer) {
        if (lock(post) != viewer.id()) viewer.requireAdmin();
        actions.delete(post);
        notices.removePost(post);
        log.info("post.delete post={} actor={}", post, viewer.id());
    }

    @Transactional
    public void change(long post, int user, String kind, boolean active) {
        if (!Set.of("like","favorite","follow").contains(kind)) throw new PageException(ErrorCode.BAD_REQUEST);
        int owner = lock(post);
        if (active) actions.selectAction(post, user, kind);
        else actions.unselect(post, user, kind);
        if (kind.equals("like") && owner != user) {
            if (active) notices.event(post, owner, user, "postlike");
            else notices.unlikePost(post, user);
        }
        if (kind.equals("follow")) actions.syncFollowers(post);
    }
}
