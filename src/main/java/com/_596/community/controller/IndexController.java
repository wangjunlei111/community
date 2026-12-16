package com._596.community.controller;

import com._596.community.service.TagService;
import com._596.community.mapper.InteractionMapper;
import com._596.community.exception.PageException;
import com._596.community.exception.ErrorCode;
import com._596.community.service.AccessService.Viewer;
import org.springframework.web.bind.annotation.RequestAttribute;
import com._596.community.service.QuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequiredArgsConstructor
public class IndexController {
    private final QuestionService questionService;

    private final InteractionMapper actions;

    @GetMapping("/")
    public String index(@RequestParam(defaultValue = "") String tag,
                        @RequestParam(defaultValue = "") String q,
                        @RequestParam(defaultValue = "new") String sort,
                        @RequestParam(required = false) Long board,
                        @RequestAttribute(required = false) Viewer viewer,
                        @RequestParam(defaultValue = "1") long page, Model model) {
        var boards = actions.boards(viewer == null ? -1 : viewer.id());
        if (board != null) {
            model.addAttribute("currentBoard", boards.stream().filter(b -> b.id() == board).findFirst()
                    .orElseThrow(() -> new PageException(ErrorCode.NOT_FOUND)));
        }
        var result = questionService.search(tag, q, board, sort, page);
        model.addAttribute("boards", boards);
        model.addAttribute("boardId", board);
        var trending = questionService.trending(board);
        // 冷清的分区仍可浏览往期热帖，筛选时不混入无关结果。
        boolean older = trending.isEmpty() && q.isBlank() && tag.isBlank() && sort.equals("new");
        model.addAttribute("older", older);
        model.addAttribute("trending", older ? questionService.popular(board) : trending);
        model.addAttribute("keyword", q.strip());
        model.addAttribute("sort", sort);
        model.addAttribute("questions", result.questions());
        model.addAttribute("popularTags", result.popularTags());
        model.addAttribute("activeTag", result.activeTag());
        model.addAttribute("selectedTags", TagService.split(result.activeTag()));
        model.addAttribute("currentPage", result.currentPage());
        model.addAttribute("totalPages", result.totalPages());
        model.addAttribute("totalPosts", result.totalPosts());
        model.addAttribute("pageNumbers", result.pageNumbers());
        return "index";
    }
}
