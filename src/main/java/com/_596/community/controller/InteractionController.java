package com._596.community.controller;

import com._596.community.dto.GithubUser;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.interceptor.CommunityAction;
import com._596.community.mapper.InteractionMapper;
import com._596.community.mapper.UserMapper;
import com._596.community.service.AccessService.Viewer;
import com._596.community.service.InteractionService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

@Controller
@RequiredArgsConstructor
public class InteractionController {
    private final InteractionService service;
    private final InteractionMapper actions;
    private final UserMapper users;

    @CommunityAction
    @PostMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/";
    }

    @CommunityAction
    @PostMapping("/profile/details")
    public String details(@RequestAttribute Viewer viewer, @SessionAttribute GithubUser user,
                          @RequestParam String name, @RequestParam(defaultValue = "") String bio, HttpSession session) {
        name = name.strip();
        bio = bio.strip();
        if (name.isEmpty() || name.length() > 50 || bio.length() > 500) throw new PageException(ErrorCode.BAD_REQUEST);
        if (users.updateProfile(viewer.id(), name, bio, (int)(System.currentTimeMillis()/1000)) != 1)
            throw new PageException(ErrorCode.FORBIDDEN);
        user.setName(name);
        user.setBio(bio);
        session.setAttribute("user", user);
        return "redirect:/profile/details";
    }

    @CommunityAction
    @PostMapping("/posts/{id}/delete")
    public String delete(@PathVariable long id, @RequestAttribute Viewer viewer) {
        service.delete(id, viewer);
        return "redirect:/";
    }

    @CommunityAction
    @PostMapping("/posts/{id}/actions/{kind}")
    public String action(@PathVariable long id, @PathVariable String kind, @RequestParam boolean active,
                         @RequestAttribute Viewer viewer) {
        service.change(id, viewer.id(), kind, active);
        return "redirect:/posts/" + id + "#actions";
    }

    @CommunityAction
    @PostMapping("/boards/{id}/follow")
    public String board(@PathVariable long id, @RequestParam boolean active, @RequestAttribute Viewer viewer) {
        if (active) {
            if (actions.followBoard(id, viewer.id()) == 0) throw new PageException(ErrorCode.NOT_FOUND);
        } else actions.leaveBoard(id, viewer.id());
        return "redirect:/?board=" + id;
    }
}
