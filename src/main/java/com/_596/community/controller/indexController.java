package com._596.community.controller;

import com._596.community.service.QuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequiredArgsConstructor
public class indexController {
    private final QuestionService questionService;

    @GetMapping("/")
    public String index(@RequestParam(defaultValue = "") String tag,
                        @RequestParam(defaultValue = "1") long page, Model model) {
        var result = questionService.listPosts(tag, page);
        model.addAttribute("questions", result.questions());
        model.addAttribute("popularTags", result.popularTags());
        model.addAttribute("activeTag", result.activeTag());
        model.addAttribute("currentPage", result.currentPage());
        model.addAttribute("totalPages", result.totalPages());
        model.addAttribute("totalPosts", result.totalPosts());
        model.addAttribute("pageNumbers", result.pageNumbers());
        return "index";
    }
}
