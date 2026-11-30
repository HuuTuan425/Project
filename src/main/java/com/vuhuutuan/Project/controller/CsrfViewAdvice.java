package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.CsrfTokenService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Exposes the CSRF token to views for forms whose action is set by JavaScript. */
@ControllerAdvice
public class CsrfViewAdvice {
    private final CsrfTokenService csrfTokenService;

    public CsrfViewAdvice(CsrfTokenService csrfTokenService) {
        this.csrfTokenService = csrfTokenService;
    }

    @ModelAttribute("csrfToken")
    public String csrfToken(HttpServletRequest request) {
        return csrfTokenService.getOrCreateToken(request);
    }
}
