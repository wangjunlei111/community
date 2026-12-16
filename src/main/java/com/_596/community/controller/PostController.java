package com._596.community.controller;

import com._596.community.mapper.TagMapper;
import com._596.community.mapper.TeamMapper;
import com._596.community.mapper.InteractionMapper;
import com._596.community.service.AccessService.Viewer;
import com._596.community.dto.GithubUser;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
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
    private final TagMapper tags;
    private final TeamMapper teams;
    private final InteractionMapper actions;
    private final QuestionMapper questionMapper;
    private final PostCommentService commentService;
    private final PostViewService viewService;

    @GetMapping("/posts/{id}")
    public String post(@PathVariable long id, @RequestAttribute(required = false) Viewer viewer, @SessionAttribute(name = "user", required = false) GithubUser user,
                       @RequestParam(required = false) Long replyTo,
                       @RequestParam(required = false) Long focus,
                       @RequestParam(defaultValue = "false") boolean refreshSession,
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
            model.addAttribute("replyTarget", commentService.requireTarget(id, replyTo));
            focus = replyTo;
        }
        model.addAttribute("selected", viewer == null ? java.util.List.of() : actions.selected(id, viewer.id()));
        model.addAttribute("focus", focus);
        model.addAttribute("question", post);
        model.addAttribute("related", tags.related(id));
        boolean owner = user != null && post.isOwnedBy(user.getId());
        model.addAttribute("canEdit", owner);
        var team = teams.find(id);
        model.addAttribute("team", team);
        if (team != null && viewer != null) {
            model.addAttribute("applications", teams.applications(id, viewer.id(), owner));
        }
        model.addAttribute("postId", id);
        model.addAttribute("commentCount", post.commentCount());
        model.addAttribute("discussion", commentService.listForPost(id, commentPage, focus,
                user == null ? null : user.getId().toString()));
        if (!refreshSession && "GET".equals(request.getMethod())) {
            model.addAttribute("detailViewCount", viewService.recordView(id, request.getSession()));
        }
        return "post";
    }
}
