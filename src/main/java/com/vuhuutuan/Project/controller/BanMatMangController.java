package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.BanMatMang;
import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.AccountRole;
import com.vuhuutuan.Project.model.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Map;

/**
 * Bán hàng khi mất mạng và màn hình cho khách xem. Không đụng tới cơ sở dữ liệu (xem BanMatMang),
 * nên vẫn chạy được khi mất Internet; tự kiểm tra đăng nhập bằng vé (đầu X-Ve) thay cho phiên.
 */
@RestController
public class BanMatMangController {
    private static final int MAX_BODY = 1_000_000;

    @RequestMapping({"/man-hinh-khach", "/man-hinh-khach/gui.js", "/ban-mat-mang", "/ban-mat-mang/**"})
    public ResponseEntity<byte[]> handle(HttpServletRequest request) throws IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        BanMatMang.Reply reply;
        if (path.equals("/ban-mat-mang/ve") && request.getMethod().equals("GET")) {
            reply = ticketFromSession(request.getSession(false));
        } else {
            byte[] body = request.getInputStream().readNBytes(MAX_BODY);
            reply = BanMatMang.handle(request.getMethod(), path, request.getHeader("X-Ve"),
                    request.getHeader("Origin"), body);
        }
        return ResponseEntity.status(reply.status())
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(reply.contentType()))
                .body(reply.body());
    }

    /** Thu ngân đang đăng nhập phần mềm thì vào bán khi mất mạng luôn, không phải nhập lại mật khẩu. */
    private static BanMatMang.Reply ticketFromSession(HttpSession session) {
        Object user = session == null ? null : session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        if (user instanceof SessionUser sessionUser && sessionUser.role() == AccountRole.CASHIER) {
            return new BanMatMang.Reply(200, "application/json;charset=UTF-8", BanMatMang.JSON.writeValueAsBytes(
                    Map.of("ve", BanMatMang.issueTicket(sessionUser.username()), "ten", sessionUser.username())));
        }
        return new BanMatMang.Reply(401, "application/json;charset=UTF-8",
                BanMatMang.JSON.writeValueAsBytes(Map.of("error", "Cần đăng nhập.")));
    }
}
