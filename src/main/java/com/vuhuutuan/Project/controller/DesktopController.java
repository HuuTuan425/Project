package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.DesktopLauncher;
import com.vuhuutuan.Project.config.UpdateChecker;
import com.vuhuutuan.Project.config.UpdateInstaller;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.ModelAndView;

/** Bản cài đặt .exe: các trang gửi tín hiệu "cửa sổ vẫn đang mở" để phần mềm biết lúc nào tự tắt. */
@RestController
public class DesktopController {
    @GetMapping("/desktop/heartbeat")
    public ResponseEntity<Void> heartbeat() {
        if (DesktopLauncher.isDesktop()) {
            DesktopLauncher.heartbeat();
        }
        return ResponseEntity.noContent().build();
    }

    /** Khung cửa sổ phần mềm; "den" là trang nội bộ cần mở bên trong. */
    @GetMapping("/desktop/khung")
    public ModelAndView window(@RequestParam(name = "den", defaultValue = "/") String path) {
        // Chỉ nhận đường dẫn nội bộ, không cho nhúng trang web khác.
        String framePath = path.matches("/(?![/\\\\]).*") && !path.startsWith("/desktop/") ? path : "/";
        if (!DesktopLauncher.isDesktop()) {
            return new ModelAndView("redirect:/");
        }
        UpdateChecker.checkSoon();
        return new ModelAndView("khungphanmem", "framePath", framePath);
    }

    @PostMapping("/desktop/cap-nhat")
    public UpdateInstaller.Status startUpdate() {
        return UpdateInstaller.start();
    }

    @GetMapping("/desktop/cap-nhat")
    public UpdateInstaller.Status updateStatus() {
        return UpdateInstaller.status();
    }

    /** Cho các trang biết đang chạy trong bản .exe để chèn đoạn gửi tín hiệu. */
    @ControllerAdvice
    public static class DesktopModeAdvice {
        @ModelAttribute("desktopMode")
        public boolean desktopMode() {
            return DesktopLauncher.isDesktop();
        }

        /** Bản mới hơn trên trang phát hành (null nếu không có); bản web không bao giờ có. */
        @ModelAttribute("availableUpdate")
        public UpdateChecker.Update availableUpdate() {
            return UpdateChecker.available();
        }
    }
}
