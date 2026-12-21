package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.DesktopLauncher;
import com.vuhuutuan.Project.config.UpdateChecker;
import com.vuhuutuan.Project.config.UpdateInstaller;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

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
