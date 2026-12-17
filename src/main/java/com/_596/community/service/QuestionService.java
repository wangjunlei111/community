package com._596.community.service;

import org.springframework.transaction.annotation.Transactional;
import com._596.community.dto.PageWindow;
import com._596.community.dto.FeedFilter;
import java.util.Set;
import com._596.community.dto.PostImage;
import com._596.community.dto.QuestionFeedItem;
import com._596.community.dto.QuestionTag;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.mapper.QuestionMapper;
import com._596.community.mapper.DraftMapper;
import com._596.community.mapper.TeamMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@lombok.extern.slf4j.Slf4j
@RequiredArgsConstructor
public class QuestionService {
    private static final int PAGE_SIZE = 10;

    private final QuestionMapper questionMapper;
    private final TagService tags;
    private final DraftMapper drafts;
    private final TeamMapper teams;
    private final com._596.community.storage.MediaStore storage;
    private final GalleryService gallery;
    private final InlineImageService inline;
    private final InteractionService interactions;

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

    public record PostFields(String title, String description, String tag, boolean markdown) {
        public PostFields(String title, String description, String tag) {
            this(title, description, tag, false);
        }

        public static PostFields from(String title, String description, String tag) {
            return from(title, description, tag, false);
        }

        public static PostFields from(String title, String description, String tag, boolean markdown) {
            return new PostFields(title.strip(), markdown ? description : description.strip(), tag.strip(), markdown);
        }
    }

    @Transactional
    public boolean publish(PostFields fields, long accountId, UUID submissionId, PostImage image) {
        return publishBundle(fields, accountId, submissionId, image == null ? List.of() : List.of(image), null);
    }

    @Transactional
    public boolean publishBundle(PostFields fields, long accountId, UUID submissionId,
                                 List<PostImage> images, TeamMapper.Team team) {
        PostImage image = images.isEmpty() ? null : images.getFirst();
        String normalized = tags.normalize(fields.tag());
        Long id = questionMapper.insert(fields.title(), fields.description(), normalized, Long.toString(accountId),
                System.currentTimeMillis(), submissionId.toString(),
                image == null ? null : image.contentType(), image == null ? null : storage.save(image), fields.markdown());
        if (id == null) {
            org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return false;
        }
        tags.link(id, normalized);
        inline.bind(id, fields.description(), fields.markdown());
        saveExtras(id, images);
        if (team != null) teams.create(id, team);
        drafts.published(id, submissionId);
        log.info("post.create post={} images={}", id, images.size());
        return true;
    }

    @Transactional
    public void update(long id, long accountId, PostFields fields, boolean removeImage, PostImage replacement) {
        updateBundle(id, accountId, fields, removeImage, replacement == null ? List.of() : List.of(replacement));
    }

    private void saveExtras(long id, List<PostImage> images) {
        for (int i = 1; i < images.size(); i++) {
            var image = images.get(i);
            questionMapper.addImage(id, i + 1, image.contentType(), storage.save(image));
        }
    }

    @Transactional
    public void updateBundle(long id, long accountId, PostFields fields, boolean removeImage, List<PostImage> images) {
        PostImage replacement = images.isEmpty() ? null : images.getFirst();
        String normalized = tags.normalize(fields.tag());
        if (removeImage || replacement != null) {
            requireOwnedPost(id, accountId);
            interactions.lock(id);
            gallery.replacing(id);
        }
        int updated = questionMapper.updateOwned(id, Long.toString(accountId), fields.title(),
                fields.description(), normalized, System.currentTimeMillis(), removeImage || replacement != null,
                replacement == null ? null : replacement.contentType(),
                replacement == null ? null : storage.save(replacement), fields.markdown());
        if (updated != 1) {
            throw new PageException(ErrorCode.NO_PERMISSION);
        }
        tags.replace(id, normalized);
        inline.bind(id, fields.description(), fields.markdown());
        log.info("post.edit post={}", id);
        if (removeImage || replacement != null) {
            questionMapper.clearImages(id);
            saveExtras(id, images);
        }
    }

    public QuestionPage listPosts(String tag, long requestedPage) {
        return search(tag, "", null, "new", requestedPage);
    }

    public QuestionPage search(String tag, String keyword, Long board, String sort, long page) {
        var selected = TagService.split(tag);
        if (selected.size() > 5 || tag.length() > 100 || keyword.length() > 100 || FeedFilter.terms(keyword).size() > 10
                || !Set.of("new", "hot", "featured").contains(sort)) throw new PageException(ErrorCode.BAD_REQUEST);
        return listPosts(new FeedFilter(selected, keyword.strip(), board, sort, null, null, 0), page);
    }

    public List<QuestionFeedItem> popular(Long board) {
        return questionMapper.findRecent(new FeedFilter(List.of(), "", board, "hot", null, null, 0), 0, 5);
    }

    public List<QuestionFeedItem> trending(Long board) {
        long cutoff = System.currentTimeMillis() - 86_400_000L;
        return questionMapper.findRecent(new FeedFilter(List.of(), "", board, "hot", null, null, cutoff), 0, 5);
    }

    public QuestionPage listOwnPosts(long accountId, long requestedPage) {
        return listPosts(FeedFilter.personal(Long.toString(accountId), null), requestedPage);
    }

    public QuestionPage saved(long accountId, String kind, long page) {
        return listPosts(FeedFilter.personal(Long.toString(accountId), kind), page);
    }

    public long countOwnPosts(long accountId) {
        return questionMapper.countPosts(FeedFilter.personal(Long.toString(accountId), null));
    }

    private QuestionPage listPosts(FeedFilter filter, long requestedPage) {
        long totalPosts = questionMapper.countPosts(filter);
        var pages = PageWindow.of(totalPosts, PAGE_SIZE, requestedPage);
        List<QuestionFeedItem> posts = totalPosts == 0 ? List.of()
                : questionMapper.findRecent(filter, pages.offset(), PAGE_SIZE);
        List<QuestionTag> popularTags = filter.account() == null ? questionMapper.findPopularTags() : List.of();
        return new QuestionPage(posts, popularTags, String.join(",", filter.tags()),
                pages.currentPage(), pages.totalPages(), totalPosts, pages.numbers());
    }

    public record QuestionPage(List<QuestionFeedItem> questions, List<QuestionTag> popularTags,
                               String activeTag, long currentPage, long totalPages, long totalPosts,
                               List<Long> pageNumbers) {
    }
}
