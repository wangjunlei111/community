package com._596.community.service;

import com._596.community.dto.PageWindow;
import com._596.community.dto.PostComment;
import com._596.community.mapper.PostCommentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PostCommentService {
    private static final int PAGE_SIZE = 20;
    private final PostCommentMapper mapper;

    public List<PostComment> listForPost(long postId) {
        return mapper.findForPost(postId);
    }

    public long countReceived(long accountId) {
        return mapper.countReceived(Long.toString(accountId));
    }

    public ReceivedPage listReceived(long accountId, long requestedPage) {
        long total = countReceived(accountId);
        var pages = PageWindow.of(total, PAGE_SIZE, requestedPage);
        long offset = (pages.currentPage() - 1) * PAGE_SIZE;
        var comments = mapper.findReceived(Long.toString(accountId), offset, PAGE_SIZE);
        return new ReceivedPage(comments, total, pages);
    }

    // 评论和帖子计数在同一个事务中更新。
    @Transactional
    public boolean add(long postId, long accountId, String body) {
        if (mapper.insert(postId, Long.toString(accountId), body, System.currentTimeMillis()) == 0) {
            return false;
        }
        mapper.incrementPostCount(postId);
        return true;
    }

    public record ReceivedPage(List<PostComment> comments, long total, PageWindow pages) {
    }
}
