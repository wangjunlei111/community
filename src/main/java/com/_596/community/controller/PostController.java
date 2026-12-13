package com._596.community.controller;

import com._596.community.dto.GithubUser;
import com._596.community.exception.PageException;
import com._596.community.interceptor.RequireLogin;
import com._596.community.mapper.QuestionMapper;
import com._596.community.service.PostCommentService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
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
                       @RequestParam(required = false) Long replyTo,
                       @RequestParam(defaultValue = "1") long commentPage, HttpSession session, Model model) {
        var post = questionMapper.findPost(id);
        if (post == null) {
            throw new PageException(HttpStatus.NOT_FOUND, "这篇帖子不存在。");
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
                throw new PageException(HttpStatus.NOT_FOUND, "这条评论不存在，或不属于当前帖子。");
            }
            model.addAttribute("replyTarget", target);
            commentPage = requireCommentPage(id, replyTo);
        }
        model.addAttribute("question", post);
        model.addAttribute("canEdit", user != null && post.isOwnedBy(user.getId()));
        model.addAttribute("discussion", commentService.listForPost(id, commentPage));
        return "post";
    }

    @GetMapping("/posts/{id}/comments/{commentId}")
    public String locateComment(@PathVariable long id, @PathVariable long commentId,
                                RedirectAttributes redirect) {
        // 每次点击定位链接时重新计算页码，避免新评论改变旧讨论串所在页。
        redirect.addAttribute("commentPage", requireCommentPage(id, commentId));
        return "redirect:/posts/" + id + "#comment-" + commentId;
    }

    private long requireCommentPage(long postId, long commentId) {
        Long page = commentService.pageContaining(postId, commentId);
        if (page == null) {
            throw new PageException(HttpStatus.NOT_FOUND, "这条评论不存在，或不属于当前帖子。");
        }
        return page;
    }

    @RequireLogin
    @PostMapping("/posts/{id}/comments")
    public String comment(@PathVariable long id, @SessionAttribute("user") GithubUser user,
                          @RequestParam(defaultValue = "") String body, @RequestParam(defaultValue = "") String token,
                          @RequestParam(required = false) Long replyTo,
                          @RequestParam(defaultValue = "1") long commentPage,
                          HttpSession session, RedirectAttributes redirect) {
        // 校验与当前登录会话绑定的表单令牌。
        if (!token.equals(session.getAttribute(COMMENT_TOKEN))) {
            throw new PageException(HttpStatus.FORBIDDEN, "评论表单已失效，请刷新帖子后重试。");
        }

        String content = body.strip();
        if (content.isEmpty() || content.length() > 2000) {
            redirect.addFlashAttribute("commentError", "请输入 1 至 2000 个字符。");
            redirect.addFlashAttribute("commentDraft", content.length() > 2000 ? "" : body);
            if (replyTo != null) {
                redirect.addAttribute("replyTo", replyTo);
            }
            redirect.addAttribute("commentPage", commentPage);
            return "redirect:/posts/" + id + "#comment-form";
        }
        if (!commentService.add(id, user.getId(), content, replyTo)) {
            throw new PageException(HttpStatus.NOT_FOUND, "帖子、回复目标或社区账号不存在，无法提交评论。");
        }
        return replyTo == null ? "redirect:/posts/" + id + "#comments"
                : "redirect:/posts/" + id + "/comments/" + replyTo;
    }
}
