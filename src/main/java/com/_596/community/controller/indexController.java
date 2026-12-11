package com._596.community.controller;

import com._596.community.mapper.QuestionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequiredArgsConstructor
public class indexController {
    private static final int PAGE_SIZE = 20;

    private final QuestionMapper questionMapper;

    @GetMapping("/")
    public String index(@RequestParam(defaultValue = "") String tag,
                        @RequestParam(defaultValue = "1") int page, Model model) {
        String activeTag = tag.strip();
        int currentPage = Math.max(1, page);
        var questions = questionMapper.findRecent(activeTag.isEmpty() ? null : activeTag,
                (currentPage - 1L) * PAGE_SIZE, PAGE_SIZE + 1);
        boolean hasNext = questions.size() > PAGE_SIZE;
        model.addAttribute("questions", hasNext ? questions.subList(0, PAGE_SIZE) : questions);
        model.addAttribute("popularTags", questionMapper.findPopularTags());
        model.addAttribute("activeTag", activeTag);
        model.addAttribute("currentPage", currentPage);
        model.addAttribute("hasNext", hasNext);
        return "index";
    }
}
