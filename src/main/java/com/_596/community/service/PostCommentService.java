package com._596.community.service;

import com._596.community.dto.PageWindow;
import com._596.community.dto.PostComment;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.mapper.PostCommentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
        List<CommentThread> threads = new ArrayList<>();
        Map<Long, CommentThread> threadByCommentId = new HashMap<>();

        // 按 ID 正序处理，先找到上级所在的讨论串，再把回复追加到同一层。
        for (PostComment comment : mapper.findThreadPage(postId, pages.offset(), THREAD_PAGE_SIZE)) {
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

    public long requirePage(long postId, long commentId) {
        Long newerRoots = mapper.countRootsBeforeComment(postId, commentId);
        if (newerRoots == null) {
            throw new PageException(ErrorCode.COMMENT_NOT_FOUND);
        }
        return newerRoots / THREAD_PAGE_SIZE + 1;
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
        List<PostComment> comments = total == 0 ? List.of()
                : mapper.findReceived(Long.toString(accountId), pages.offset(), RECEIVED_PAGE_SIZE);
        return new ReceivedPage(comments, total, pages);
    }

    // 评论和帖子计数在同一个事务中更新。
    @Transactional
    public long add(long postId, long accountId, String body, Long replyToId, UUID submissionId) {
        String account = Long.toString(accountId);
        Long id;
        try {
            id = mapper.insert(postId, account, body, System.currentTimeMillis(), replyToId, submissionId);
        } catch (DuplicateKeyException duplicate) {
            // 网络超时重试时返回第一次写入的 ID，避免重复增加评论数。
            Long existing = mapper.findSubmission(postId, account, submissionId, body, replyToId);
            if (existing != null) {
                return existing;
            }
            throw new PageException(ErrorCode.COMMENT_CONFLICT);
        }
        if (id == null) {
            // 仅写入失败时进一步定位原因，成功路径无需提前查询。
            if (!mapper.postExists(postId)) {
                throw new PageException(ErrorCode.POST_NOT_FOUND);
            }
            if (replyToId != null && mapper.findReplyTarget(postId, replyToId) == null) {
                throw new PageException(ErrorCode.COMMENT_NOT_FOUND);
            }
            throw new PageException(ErrorCode.ACCOUNT_NOT_FOUND);
        }
        mapper.incrementPostCount(postId);
        return id;
    }

    public record CommentThread(PostComment root, List<PostComment> replies) {
    }

    public record ThreadPage(List<CommentThread> threads, long total, PageWindow pages) {
    }

    public record ReceivedPage(List<PostComment> comments, long total, PageWindow pages) {
    }
}
