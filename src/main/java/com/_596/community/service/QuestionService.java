package com._596.community.service;

import com._596.community.dto.PageWindow;
import com._596.community.dto.QuestionFeedItem;
import com._596.community.dto.QuestionTag;
import com._596.community.mapper.QuestionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class QuestionService {
    private static final int PAGE_SIZE = 10;

    private final QuestionMapper questionMapper;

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
        long offset = (pages.currentPage() - 1) * PAGE_SIZE;

        // 热门标签用于社区首页，个人帖子列表只需要当前用户的数据。
        List<QuestionTag> popularTags = accountId == null ? questionMapper.findPopularTags() : List.of();
        return new QuestionPage(questionMapper.findRecent(filter, accountId, offset, PAGE_SIZE),
                popularTags, activeTag, pages.currentPage(), pages.totalPages(), totalPosts, pages.numbers());
    }

    public record QuestionPage(List<QuestionFeedItem> questions, List<QuestionTag> popularTags,
                               String activeTag, long currentPage, long totalPages, long totalPosts,
                               List<Long> pageNumbers) {
    }
}
