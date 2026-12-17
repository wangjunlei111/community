package com._596.community.service;

import com._596.community.mapper.NotificationMapper;
import com._596.community.dto.PageWindow;
import com._596.community.dto.PostComment;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.mapper.PostCommentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@lombok.extern.slf4j.Slf4j
@RequiredArgsConstructor
public class PostCommentService {
    private static final int RECEIVED_PAGE_SIZE = 20;
    private static final int THREAD_PAGE_SIZE = 10;
    private final PostCommentMapper mapper;
    private final InteractionService interactions;
    private final NotificationMapper notices;

    private static final int REPLY_PAGE_SIZE = 10;

    // 默认只查一级评论。定位到回复时，额外读取目标串中的一页。
    @Transactional(readOnly = true)
    public ThreadPage listForPost(long postId, long requestedPage, Long focus, String viewer) {
        PostComment target = focus == null ? null : requireTarget(postId, focus);
        if (target != null) {
            long root = target.rootId() == null ? target.id() : target.rootId();
            requestedPage = mapper.countNewerRoots(postId, root) / THREAD_PAGE_SIZE + 1;
        }
        long total = mapper.countRoots(postId);
        var pages = PageWindow.of(total, THREAD_PAGE_SIZE, requestedPage);
        List<PostComment> roots = total == 0 ? List.of()
                : mapper.findRoots(postId, viewer, pages.offset(), THREAD_PAGE_SIZE);
        ReplyPage expanded = null;
        if (target != null && target.rootId() != null) {
            long root = target.rootId();
            long page = mapper.countEarlierReplies(postId, root, target.id()) / REPLY_PAGE_SIZE + 1;
            // 列表已经带回各串回复数，定位时无须再次查询根评论。
            var parent = roots.stream().filter(row -> row.id() == root).findFirst()
                    .orElseThrow(() -> new PageException(ErrorCode.COMMENT_NOT_FOUND));
            expanded = replyPage(parent, page, viewer);
        }
        return new ThreadPage(roots, total, pages, expanded);
    }

    @Transactional(readOnly = true)
    public ReplyPage replies(long postId, long rootId, long requestedPage, String viewer) {
        var root = mapper.findRoot(postId, rootId, viewer);
        if (root == null) {
            throw new PageException(ErrorCode.COMMENT_NOT_FOUND);
        }
        return replyPage(root, requestedPage, viewer);
    }

    private ReplyPage replyPage(PostComment root, long requestedPage, String viewer) {
        var pages = PageWindow.of(root.replies(), REPLY_PAGE_SIZE, requestedPage);
        var items = mapper.findReplies(root.postId(), root.id(), viewer, pages.offset(), REPLY_PAGE_SIZE);
        return new ReplyPage(root.id(), items, root.replies(), pages);
    }

    public PostComment requireTarget(long postId, long commentId) {
        var target = mapper.findReplyTarget(postId, commentId, null);
        if (target == null) {
            throw new PageException(ErrorCode.COMMENT_NOT_FOUND);
        }
        return target;
    }

    private int lockAuthor(long postId, long commentId) {
        Integer author = mapper.lockAuthor(postId, commentId);
        if (author == null) {
            throw new PageException(mapper.postExists(postId)
                    ? ErrorCode.COMMENT_NOT_FOUND : ErrorCode.POST_NOT_FOUND);
        }
        return author;
    }

    private int localId(long accountId) {
        Integer id = mapper.userId(Long.toString(accountId));
        if (id == null) {
            throw new PageException(ErrorCode.ACCOUNT_NOT_FOUND);
        }
        return id;
    }

    @Transactional
    public long setLike(long postId, long commentId, long accountId, boolean liked) {
        interactions.lock(postId);
        int receiver = lockAuthor(postId, commentId);
        int userId = localId(accountId);
        if (liked) {
            mapper.like(commentId, userId);
            if (receiver != userId) notices.like(postId, receiver, userId, commentId);
        } else {
            mapper.unlike(commentId, userId);
            notices.unlike(userId, commentId);
        }
        return mapper.countLikes(commentId);
    }

    @Transactional
    public void delete(long postId, long commentId, long accountId) {
        interactions.lock(postId);
        if (lockAuthor(postId, commentId) != localId(accountId)) {
            throw new PageException(ErrorCode.COMMENT_FORBIDDEN);
        }
        remove(postId, commentId);
    }

    @Transactional
    public void moderate(long postId, long commentId, AccessService.Viewer viewer) {
        viewer.requireAdmin();
        interactions.lock(postId);
        lockAuthor(postId, commentId);
        remove(postId, commentId);
    }

    private void remove(long postId, long commentId) {
        mapper.markDeleted(commentId);
        mapper.clearLikes(commentId);
        notices.remove(commentId);
        mapper.decrementPostCount(postId);
        log.info("comment.delete post={} comment={}", postId, commentId);
    }

    @Transactional
    public void edit(long post, long id, int user, String body) {
        interactions.lock(post);
        if (lockAuthor(post, id) != user) throw new PageException(ErrorCode.FORBIDDEN);
        String trimmed = body.strip();
        if (trimmed.isEmpty() || trimmed.length() > 2000) throw new PageException(ErrorCode.COMMENT_INVALID);
        mapper.edit(id, trimmed, System.currentTimeMillis());
        log.info("comment.edit post={} comment={} actor={}", post,id,user);
    }

    public ReceivedPage mine(long accountId, long page) {
        String account = Long.toString(accountId);
        long total = mapper.countMine(account);
        var pages = PageWindow.of(total, RECEIVED_PAGE_SIZE, page);
        return new ReceivedPage(mapper.mine(account, pages.offset(), RECEIVED_PAGE_SIZE), total, pages);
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
        interactions.lock(postId);
        String account = Long.toString(accountId);
        if (replyToId != null) {
            lockAuthor(postId, replyToId);
        }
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
            throw new PageException(ErrorCode.ACCOUNT_NOT_FOUND);
        }
        mapper.incrementPostCount(postId);
        notices.reply(id);
        notices.followers(id);
        log.info("comment.add post={} comment={}", postId, id);
        return id;
    }

    public record ReplyPage(long rootId, List<PostComment> items, long total, PageWindow pages) {
    }

    public record ThreadPage(List<PostComment> roots, long total, PageWindow pages, ReplyPage expanded) {
    }

    public record ReceivedPage(List<PostComment> comments, long total, PageWindow pages) {
    }
}
