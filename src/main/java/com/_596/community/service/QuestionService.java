package com._596.community.service;

import com._596.community.dto.PageWindow;
import com._596.community.dto.PostImage;
import com._596.community.dto.QuestionFeedItem;
import com._596.community.dto.QuestionTag;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.mapper.QuestionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class QuestionService {
    private static final int PAGE_SIZE = 10;

    private final QuestionMapper questionMapper;

    public QuestionFeedItem requireOwnedPost(long id, long accountId) {
        var post = questionMapper.findPost(id);
        if (post == null) {
            throw new PageException(ErrorCode.POST_NOT_FOUND);
        }
        if (!post.isOwnedBy(accountId)) {
            throw new PageException(ErrorCode.NO_PERMISSION);
        }
        return post;
    }

    public record PostFields(String title, String description, String tag) {
        public static PostFields from(String title, String description, String tag) {
            return new PostFields(title.strip(), description.strip(), tag.strip());
        }
    }

    public boolean publish(PostFields fields, long accountId, UUID submissionId, PostImage image) {
        return questionMapper.insert(fields.title(), fields.description(), fields.tag(), Long.toString(accountId),
                System.currentTimeMillis(), submissionId.toString(),
                image == null ? null : image.contentType(), image == null ? null : image.content()) == 1;
    }

    public void update(long id, long accountId, PostFields fields, boolean removeImage, PostImage replacement) {
        int updated = questionMapper.updateOwned(id, Long.toString(accountId), fields.title(),
                fields.description(), fields.tag(), System.currentTimeMillis(), removeImage || replacement != null,
                replacement == null ? null : replacement.contentType(),
                replacement == null ? null : replacement.content());
        if (updated != 1) {
            throw new PageException(ErrorCode.NO_PERMISSION);
        }
    }

    public QuestionPage listPosts(String tag, long requestedPage) {
        String activeTag = tag.strip();
        String filter = activeTag.isEmpty() ? null : activeTag;
        return listPosts(activeTag, filter, null, requestedPage);
    }

    public QuestionPage listOwnPosts(long accountId, long requestedPage) {
        return listPosts("", null, Long.toString(accountId), requestedPage);
    }

    public long countOwnPosts(long accountId) {
        return questionMapper.countPosts(null, Long.toString(accountId));
    }

    private QuestionPage listPosts(String activeTag, String filter, String accountId, long requestedPage) {
        long totalPosts = questionMapper.countPosts(filter, accountId);
        var pages = PageWindow.of(totalPosts, PAGE_SIZE, requestedPage);
        List<QuestionFeedItem> posts = totalPosts == 0 ? List.of()
                : questionMapper.findRecent(filter, accountId, pages.offset(), PAGE_SIZE);

        // 热门标签用于社区首页，个人帖子列表只需要当前用户的数据。
        List<QuestionTag> popularTags = accountId == null ? questionMapper.findPopularTags() : List.of();
        return new QuestionPage(posts,
                popularTags, activeTag, pages.currentPage(), pages.totalPages(), totalPosts, pages.numbers());
    }

    public record QuestionPage(List<QuestionFeedItem> questions, List<QuestionTag> popularTags,
                               String activeTag, long currentPage, long totalPages, long totalPosts,
                               List<Long> pageNumbers) {
    }
}
