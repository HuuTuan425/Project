package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.DesktopLauncher;
import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.service.AuditService;
import com.vuhuutuan.Project.service.SaoLuuService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.unit.DataSize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;

/** Sao lưu và khôi phục dữ liệu; chỉ quản trị viên (SessionAuthInterceptor chặn các vai trò khác). */
@Controller
@RequestMapping("/sao-luu")
public class SaoLuuController {
    private static final Logger LOG = LoggerFactory.getLogger(SaoLuuController.class);
    static final String CONFIRM_TEXT = "KHOI PHUC";

    private final SaoLuuService saoLuuService;
    private final AuditService auditService;
    private final PasswordEncoder passwordEncoder;
    private final DataSize maxUpload;

    public SaoLuuController(SaoLuuService saoLuuService, AuditService auditService, PasswordEncoder passwordEncoder,
                            @Value("${spring.servlet.multipart.max-file-size}") DataSize maxUpload) {
        this.saoLuuService = saoLuuService;
        this.auditService = auditService;
        this.passwordEncoder = passwordEncoder;
        this.maxUpload = maxUpload;
    }

    @GetMapping
    public String page(Model model) {
        model.addAttribute("desktop", DesktopLauncher.isDesktop());
        model.addAttribute("directory", saoLuuService.directory());
        model.addAttribute("files", saoLuuService.storedFiles());
        model.addAttribute("confirmText", CONFIRM_TEXT);
        model.addAttribute("maxUpload", maxUpload.toBytes());
        return "saoluu";
    }

    /** Ghi ra tệp tạm trước khi gửi: nếu đang đọc dữ liệu mà lỗi thì người dùng không nhận tệp thiếu. */
    @GetMapping("/tai-ve")
    public void download(HttpServletResponse response) throws IOException {
        Path temporary = Files.createTempFile("sieuthi-sao-luu", ".zip");
        try {
            try (var output = Files.newOutputStream(temporary)) {
                saoLuuService.write(output);
            } catch (IOException | SQLException | RuntimeException exception) {
                LOG.error("Không tạo được bản sao lưu", exception);
                response.sendRedirect("/sao-luu?loi");
                return;
            }
            auditService.log("Tải bản sao lưu", "Toàn bộ dữ liệu", null);
            send(response, temporary, SaoLuuService.newFileName());
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    @GetMapping("/ban-luu/tai-ve")
    public void downloadStored(@RequestParam("ten") String name, HttpServletResponse response) throws IOException {
        Path file;
        try {
            file = saoLuuService.storedFile(name);
        } catch (IllegalArgumentException exception) {
            response.sendRedirect("/sao-luu?loi");
            return;
        }
        auditService.log("Tải bản sao lưu", name, null);
        send(response, file, name);
    }

    private static void send(HttpServletResponse response, Path file, String name) throws IOException {
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + name + "\"");
        response.setHeader("Cache-Control", "no-store");
        response.setContentLengthLong(Files.size(file));
        Files.copy(file, response.getOutputStream());
    }

    @PostMapping("/khoi-phuc")
    public String restore(@RequestParam(name = "tep", required = false) MultipartFile upload,
                          @RequestParam(name = "banLuu", required = false) String storedName,
                          @RequestParam(name = "xacNhan", defaultValue = "") String confirmation,
                          @RequestParam(name = "matKhau", defaultValue = "") String password,
                          HttpSession session, RedirectAttributes redirectAttributes) throws IOException {
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        Path temporary = null;
        try {
            if (!CONFIRM_TEXT.equalsIgnoreCase(confirmation.trim())) {
                throw new IllegalArgumentException("Hãy gõ " + CONFIRM_TEXT + " để xác nhận.");
            }
            if (user == null || !passwordEncoder.matches(password, user.passwordHash())) {
                throw new IllegalArgumentException("Mật khẩu của bạn không đúng.");
            }
            Path source;
            String name;
            if (storedName != null && !storedName.isBlank()) {
                source = saoLuuService.storedFile(storedName);
                name = storedName;
            } else {
                if (upload == null || upload.isEmpty()) {
                    throw new IllegalArgumentException("Hãy chọn tệp sao lưu (.zip).");
                }
                temporary = Files.createTempFile("sieuthi-khoi-phuc", ".zip");
                upload.transferTo(temporary);
                source = temporary;
                name = upload.getOriginalFilename();
            }
            SaoLuuService.BackupInfo info = saoLuuService.inspect(source);
            String safetyCopy = saoLuuService.restore(source);
            auditService.log("Khôi phục dữ liệu", name, "Bản sao lưu lúc " + info.createdAt().replace('T', ' ')
                    + ", " + info.totalRows() + " dòng. Dữ liệu cũ lưu ở " + safetyCopy);
            redirectAttributes.addFlashAttribute("successMessage", "Đã khôi phục dữ liệu lúc "
                    + info.createdAt().replace('T', ' ') + ": " + info.rowsOf("mat_hang") + " mặt hàng, "
                    + info.rowsOf("hoa_don") + " hóa đơn. Dữ liệu ngay trước khi khôi phục được lưu ở " + safetyCopy + ".");
        } catch (IllegalArgumentException | IllegalStateException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        } catch (IOException | SQLException exception) {
            LOG.error("Không khôi phục được dữ liệu", exception);
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Không khôi phục được. Dữ liệu hiện tại vẫn giữ nguyên.");
        } finally {
            if (temporary != null) {
                Files.deleteIfExists(temporary);
            }
        }
        return "redirect:/sao-luu";
    }
}
