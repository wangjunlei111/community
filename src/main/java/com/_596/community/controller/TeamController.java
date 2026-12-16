package com._596.community.controller;

import com._596.community.interceptor.CommunityAction;
import com._596.community.service.AccessService.Viewer;
import com._596.community.service.TeamService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

@Controller
@RequestMapping("/posts/{id}/team")
@RequiredArgsConstructor
public class TeamController {
    private final TeamService service;

    @CommunityAction
    @PostMapping("/apply")
    public String apply(@PathVariable long id, @RequestAttribute Viewer viewer) {
        service.apply(id, viewer.id());
        return "redirect:/posts/" + id + "#team";
    }

    @CommunityAction
    @PostMapping("/decide")
    public String decide(@PathVariable long id, @RequestAttribute Viewer viewer,
                         @RequestParam int applicant, @RequestParam boolean accept) {
        service.decide(id, viewer.id(), applicant, accept);
        return "redirect:/posts/" + id + "#team";
    }

    @CommunityAction
    @PostMapping("/close")
    public String close(@PathVariable long id, @RequestAttribute Viewer viewer) {
        service.close(id, viewer.id());
        return "redirect:/posts/" + id + "#team";
    }
}
