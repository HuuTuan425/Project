package com.vuhuutuan.Project.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Synchronizer-token CSRF protection: one random token per session, sent back by every
 * state-changing form as the {@value #PARAMETER_NAME} parameter.
 */
@Component
public class CsrfTokenService {
    public static final String PARAMETER_NAME = "_csrf";
    public static final String HEADER_NAME = "X-CSRF-TOKEN";
    private static final String SESSION_ATTRIBUTE = CsrfTokenService.class.getName() + ".TOKEN";

    private final SecureRandom secureRandom = new SecureRandom();

    public String getOrCreateToken(HttpServletRequest request) {
        HttpSession session = request.getSession(true);
        synchronized (session) {
            String token = (String) session.getAttribute(SESSION_ATTRIBUTE);
            if (token == null) {
                byte[] bytes = new byte[32];
                secureRandom.nextBytes(bytes);
                token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
                session.setAttribute(SESSION_ATTRIBUTE, token);
            }
            return token;
        }
    }

    public boolean isValid(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        String expected = session == null ? null : (String) session.getAttribute(SESSION_ATTRIBUTE);
        if (expected == null) {
            return false;
        }
        String actual = request.getHeader(HEADER_NAME);
        if (actual == null) {
            actual = request.getParameter(PARAMETER_NAME);
        }
        return actual != null && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }
}
