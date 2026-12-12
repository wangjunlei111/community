package com._596.community.controller;

import com._596.community.dto.GithubUser;
import com._596.community.service.PostCommentService;
import com._596.community.service.QuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.server.ResponseStatusException;

@Controller
@RequiredArgsConstructor
public class ProfileController {
    private final QuestionService questionService;
    private final PostCommentService commentService;

    @GetMapping("/profile")
    public String profile() {
        return "redirect:/profile/questions";
    }

    @GetMapping("/profile/{action}")
    public String profile(@PathVariable String action,
                          @SessionAttribute(name = "user", required = false) GithubUser user,
                          @RequestParam(defaultValue = "1") long page,
                          Model model) {
        if (user == null || user.getId() == null) {
            return "redirect:/login/github";
        }

        // 仅使用当前会话中的 GitHub 账号查询个人数据。
        long postCount;
        long replyCount;
        String title;
        switch (action) {
            case "questions" -> {
                var posts = questionService.listOwnPosts(user.getId(), page);
                model.addAttribute("posts", posts);
                postCount = posts.totalPosts();
                replyCount = commentService.countReceived(user.getId());
                title = "我的帖子";
            }
            case "replies" -> {
                var replies = commentService.listReceived(user.getId(), page);
                model.addAttribute("replies", replies);
                replyCount = replies.total();
                postCount = questionService.countOwnPosts(user.getId());
                title = "回复我的评论";
            }
            case "details" -> {
                postCount = questionService.countOwnPosts(user.getId());
                replyCount = commentService.countReceived(user.getId());
                title = "个人资料";
            }
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        model.addAttribute("section", action);
        model.addAttribute("postCount", postCount);
        model.addAttribute("replyCount", replyCount);
        model.addAttribute("profileTitle", title);
        return "profile";
    }
}
