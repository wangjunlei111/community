package com._596.community.service;

import com._596.community.dto.QuestionFeedItem;
import com._596.community.dto.QuestionTag;
import com._596.community.mapper.QuestionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.LongStream;

@Service
@RequiredArgsConstructor
public class QuestionService {
    private static final int PAGE_SIZE = 10;
    private static final int PAGE_LINKS = 5;

    private final QuestionMapper questionMapper;

    public QuestionPage listPosts(String tag, long requestedPage) {
        String activeTag = tag.strip();
        String filter = activeTag.isEmpty() ? null : activeTag;
        long totalPosts = questionMapper.countPosts(filter);
        long totalPages = Math.ceilDiv(totalPosts, PAGE_SIZE);
        long currentPage = Math.max(1, Math.min(requestedPage, totalPages));
        long offset = (currentPage - 1) * PAGE_SIZE;

        // Center the page links around the current page, shifting them inward at either end.
        long firstPage = Math.max(1, Math.min(currentPage - PAGE_LINKS / 2, totalPages - PAGE_LINKS + 1));
        long lastPage = Math.min(totalPages, firstPage + PAGE_LINKS - 1);
        List<Long> pageNumbers = LongStream.rangeClosed(firstPage, lastPage).boxed().toList();

        return new QuestionPage(questionMapper.findRecent(filter, offset, PAGE_SIZE),
                questionMapper.findPopularTags(), activeTag, currentPage, totalPages, totalPosts, pageNumbers);
    }

    public record QuestionPage(List<QuestionFeedItem> questions, List<QuestionTag> popularTags,
                               String activeTag, long currentPage, long totalPages, long totalPosts,
                               List<Long> pageNumbers) {
    }
}
