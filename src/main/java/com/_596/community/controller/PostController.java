package com._596.community.controller;

import com._596.community.dto.GithubUser;
import com._596.community.interceptor.RequireLogin;
import com._596.community.mapper.QuestionMapper;
import com._596.community.service.PostCommentService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.WebUtils;

import java.util.UUID;

@Controller
@RequiredArgsConstructor
public class PostController {
    private static final String COMMENT_TOKEN = "postCommentToken";
    private final QuestionMapper questionMapper;
    private final PostCommentService commentService;

    @GetMapping("/posts/{id}")
    public String post(@PathVariable long id, @SessionAttribute(name = "user", required = false) GithubUser user,
                       @RequestParam(required = false) Long replyTo, HttpSession session, Model model) {
        var post = questionMapper.findPost(id);
        if (post == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (user != null) {
            synchronized (WebUtils.getSessionMutex(session)) {
                if (session.getAttribute(COMMENT_TOKEN) == null) {
                    session.setAttribute(COMMENT_TOKEN, UUID.randomUUID().toString());
                }
                model.addAttribute("commentToken", session.getAttribute(COMMENT_TOKEN));
            }
        }
        if (replyTo != null && user != null) {
            var target = commentService.findReplyTarget(id, replyTo);
            if (target == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            model.addAttribute("replyTarget", target);
        }
        model.addAttribute("question", post);
        model.addAttribute("comments", commentService.listForPost(id));
        return "post";
    }

    @RequireLogin
    @PostMapping("/posts/{id}/comments")
    public String comment(@PathVariable long id, @SessionAttribute("user") GithubUser user,
                          @RequestParam(defaultValue = "") String body, @RequestParam(defaultValue = "") String token,
                          @RequestParam(required = false) Long replyTo,
                          HttpSession session, RedirectAttributes redirect) {
        // 校验与当前登录会话绑定的表单令牌。
        if (!token.equals(session.getAttribute(COMMENT_TOKEN))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        String content = body.strip();
        if (content.isEmpty() || content.length() > 2000) {
            redirect.addFlashAttribute("commentError", "请输入 1 至 2000 个字符。");
            redirect.addFlashAttribute("commentDraft", content.length() > 2000 ? "" : body);
            if (replyTo != null) {
                redirect.addAttribute("replyTo", replyTo);
            }
            return "redirect:/posts/" + id + "#comment-form";
        }
        if (!commentService.add(id, user.getId(), content, replyTo)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return "redirect:/posts/" + id + (replyTo == null ? "#comments" : "#comment-" + replyTo);
    }
}
