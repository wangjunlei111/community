package com._596.community.controller;

import com._596.community.dto.PageWindow;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.interceptor.CommunityAction;
import com._596.community.interceptor.RequireLogin;
import com._596.community.mapper.ModerationMapper;
import com._596.community.service.AccessService;
import com._596.community.service.AccessService.Viewer;
import com._596.community.service.ModerationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequiredArgsConstructor
@RequireLogin
public class ModerationController {
    private final ModerationService service;
    private final ModerationMapper moderation;
    private final AccessService access;

    @CommunityAction
    @PostMapping("/posts/{id}/report")
    public String report(@PathVariable long id, @RequestParam(required = false) Long comment,
                         @RequestParam String reason, @RequestAttribute Viewer viewer, RedirectAttributes flash) {
        service.report(id, comment, viewer.id(), reason);
        flash.addFlashAttribute("reported", true);
        return "redirect:/posts/" + id;
    }

    @GetMapping("/admin")
    public String admin(@RequestAttribute Viewer viewer, @RequestParam(defaultValue = "reports") String tab,
                        @RequestParam(defaultValue = "1") long page, @RequestParam(defaultValue = "") String q, Model model) {
        viewer.requireAdmin();
        if ((!tab.equals("reports") && !tab.equals("users")) || q.length() > 100)
            throw new PageException(ErrorCode.BAD_REQUEST);
        boolean users = tab.equals("users");
        long total = users ? moderation.countUsers(q) : moderation.countPending();
        var pages = PageWindow.of(total, 15, page);
        model.addAttribute("tab", tab);
        model.addAttribute("query", q);
        model.addAttribute("total", total);
        model.addAttribute("pages", pages);
        if (users) {
            var accounts = moderation.users(q, pages.offset());
            model.addAttribute("accounts", accounts);
            model.addAttribute("protectedIds", accounts.stream().filter(a -> access.isAdmin(a.account()))
                    .map(ModerationMapper.Account::id).toList());
        } else model.addAttribute("reports", moderation.pending(pages.offset()));
        return "admin";
    }

    @CommunityAction
    @PostMapping("/admin/reports/{id}")
    public String review(@PathVariable long id, @RequestParam String decision, @RequestAttribute Viewer viewer) {
        service.review(id, decision, viewer);
        return "redirect:/admin";
    }

    @CommunityAction
    @PostMapping("/admin/users/{id}/ban")
    public String ban(@PathVariable int id, @RequestParam boolean banned, @RequestAttribute Viewer viewer) {
        service.ban(id, banned, viewer);
        return "redirect:/admin?tab=users";
    }

    @CommunityAction
    @PostMapping("/admin/posts/{id}/{flag}")
    public String flag(@PathVariable long id, @PathVariable String flag, @RequestParam boolean active,
                       @RequestAttribute Viewer viewer) {
        service.flag(id, flag, active, viewer);
        return "redirect:/posts/" + id;
    }
}
