package com.vuhuutuan.Project.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/** Rejects state-changing requests that do not carry the session's CSRF token. */
@Component
public class CsrfFilter extends OncePerRequestFilter {
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    private final CsrfTokenService csrfTokenService;

    public CsrfFilter(CsrfTokenService csrfTokenService) {
        this.csrfTokenService = csrfTokenService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        // Bán khi mất mạng: chống giả mạo bằng vé trong đầu X-Ve và kiểm tra Origin (xem BanMatMang).
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (SAFE_METHODS.contains(request.getMethod()) || SessionAuthInterceptor.isOfflinePath(path)
                || csrfTokenService.isValid(request)) {
            filterChain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("text/html;charset=UTF-8");
        response.getWriter().write("""
                <!doctype html><html lang="vi"><head><meta charset="UTF-8">
                <title>Phiên làm việc hết hạn</title></head><body>
                <p>Phiên làm việc đã hết hạn hoặc yêu cầu không hợp lệ.
                Vui lòng quay lại, tải lại trang và thử lại.</p>
                <p><a href="%s/">Về trang chính</a></p></body></html>
                """.formatted(request.getContextPath()));
    }
}
