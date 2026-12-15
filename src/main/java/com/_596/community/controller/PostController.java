package com._596.community.controller;

import com._596.community.dto.GithubUser;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.interceptor.RequireLogin;
import com._596.community.mapper.QuestionMapper;
import com._596.community.service.PostCommentService;
import com._596.community.service.PostViewService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Controller
@RequiredArgsConstructor
public class PostController {
    private final QuestionMapper questionMapper;
    private final PostCommentService commentService;
    private final PostViewService viewService;

    @GetMapping("/posts/{id}")
    public String post(@PathVariable long id, @SessionAttribute(name = "user", required = false) GithubUser user,
                       @RequestParam(required = false) Long replyTo,
                       @RequestParam(defaultValue = "1") long commentPage, HttpServletRequest request, Model model) {
        var post = questionMapper.findPost(id);
        if (post == null) {
            throw new PageException(ErrorCode.POST_NOT_FOUND);
        }
        if (user != null) {
            model.addAttribute("commentToken", FormToken.COMMENT.getOrCreate(request.getSession()));
            model.addAttribute("submissionId", UUID.randomUUID());
        }
        if (replyTo != null && user != null) {
            var target = commentService.findReplyTarget(id, replyTo);
            if (target == null) {
                throw new PageException(ErrorCode.COMMENT_NOT_FOUND);
            }
            model.addAttribute("replyTarget", target);
            commentPage = commentService.requirePage(id, replyTo);
        }
        model.addAttribute("question", post);
        model.addAttribute("canEdit", user != null && post.isOwnedBy(user.getId()));
        model.addAttribute("postId", id);
        model.addAttribute("commentCount", post.commentCount());
        model.addAttribute("discussion", commentService.listForPost(id, commentPage));
        if ("GET".equals(request.getMethod())) {
            model.addAttribute("detailViewCount", viewService.recordView(id, request.getSession()));
        }
        return "post";
    }
}
