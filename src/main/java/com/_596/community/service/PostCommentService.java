package com._596.community.service;

import com._596.community.dto.PageWindow;
import com._596.community.dto.PostComment;
import com._596.community.mapper.PostCommentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PostCommentService {
    private static final int RECEIVED_PAGE_SIZE = 20;
    private static final int THREAD_PAGE_SIZE = 10;
    private final PostCommentMapper mapper;

    @Transactional(readOnly = true)
    public ThreadPage listForPost(long postId, long requestedPage) {
        long total = mapper.countRoots(postId);
        var pages = PageWindow.of(total, THREAD_PAGE_SIZE, requestedPage);
        if (total == 0) {
            return new ThreadPage(List.of(), total, pages);
        }
        long offset = (pages.currentPage() - 1) * THREAD_PAGE_SIZE;
        List<CommentThread> threads = new ArrayList<>();
        Map<Long, CommentThread> threadByCommentId = new HashMap<>();

        // 按 ID 正序处理，先找到上级所在的讨论串，再把回复追加到同一层。
        for (PostComment comment : mapper.findThreadPage(postId, offset, THREAD_PAGE_SIZE)) {
            CommentThread thread;
            if (comment.replyToId() == null) {
                thread = new CommentThread(comment, new ArrayList<>());
                threads.add(thread);
            } else {
                thread = threadByCommentId.get(comment.replyToId());
                thread.replies().add(comment);
            }
            threadByCommentId.put(comment.id(), thread);
        }
        return new ThreadPage(threads.reversed(), total, pages);
    }

    public Long pageContaining(long postId, long commentId) {
        Long newerRoots = mapper.countRootsBeforeComment(postId, commentId);
        return newerRoots == null ? null : newerRoots / THREAD_PAGE_SIZE + 1;
    }

    public PostComment findReplyTarget(long postId, long commentId) {
        return mapper.findReplyTarget(postId, commentId);
    }

    public long countReceived(long accountId) {
        return mapper.countReceived(Long.toString(accountId));
    }

    public ReceivedPage listReceived(long accountId, long requestedPage) {
        long total = countReceived(accountId);
        var pages = PageWindow.of(total, RECEIVED_PAGE_SIZE, requestedPage);
        long offset = (pages.currentPage() - 1) * RECEIVED_PAGE_SIZE;
        var comments = mapper.findReceived(Long.toString(accountId), offset, RECEIVED_PAGE_SIZE);
        return new ReceivedPage(comments, total, pages);
    }

    // 评论和帖子计数在同一个事务中更新。
    @Transactional
    public boolean add(long postId, long accountId, String body, Long replyToId) {
        if (mapper.insert(postId, Long.toString(accountId), body, System.currentTimeMillis(), replyToId) == 0) {
            return false;
        }
        mapper.incrementPostCount(postId);
        return true;
    }

    public record CommentThread(PostComment root, List<PostComment> replies) {
    }

    public record ThreadPage(List<CommentThread> threads, long total, PageWindow pages) {
    }

    public record ReceivedPage(List<PostComment> comments, long total, PageWindow pages) {
    }
}
