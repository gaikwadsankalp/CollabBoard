package com.collabboard.controller;

import com.collabboard.dto.response.DashboardView;
import com.collabboard.service.DashboardService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
public class DashboardController {
    private final DashboardService dashboard;
    public DashboardController(DashboardService dashboard) { this.dashboard = dashboard; }

    @GetMapping("/api/organizations/{org}/dashboard")
    public DashboardView get(@PathVariable UUID org, @AuthenticationPrincipal UUID actor) {
        return dashboard.get(org, actor);
    }
}
