package com._596.community.controller;

import com._596.community.service.AccessService.Viewer;
import org.springframework.web.bind.annotation.*;

@ControllerAdvice
public class NavigationAdvice {
    @ModelAttribute("isAdmin")
    public boolean admin(@RequestAttribute(required = false) Viewer viewer) {
        return viewer != null && viewer.admin();
    }
}
