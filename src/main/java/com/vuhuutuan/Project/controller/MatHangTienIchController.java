package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.service.AnhMatHangService;
import com.vuhuutuan.Project.service.AuditService;
import com.vuhuutuan.Project.service.InTemService;
import com.vuhuutuan.Project.service.MatHangService;
import com.vuhuutuan.Project.service.NhapExcelService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/** Ảnh mặt hàng, nhập mặt hàng từ Excel và in tem mã vạch. */
@Controller
@RequestMapping("/mat-hang")
public class MatHangTienIchController {
    private static final String IMPORT_PLAN = "matHangImportPlan";
    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final MatHangService matHangService;
    private final AnhMatHangService anhMatHangService;
    private final NhapExcelService nhapExcelService;
    private final InTemService inTemService;
    private final AuditService auditService;

    public MatHangTienIchController(MatHangService matHangService, AnhMatHangService anhMatHangService,
                                    NhapExcelService nhapExcelService, InTemService inTemService,
                                    AuditService auditService) {
        this.matHangService = matHangService;
        this.anhMatHangService = anhMatHangService;
        this.nhapExcelService = nhapExcelService;
        this.inTemService = inTemService;
        this.auditService = auditService;
    }

    @GetMapping("/{id:\\d+}/anh")
    public ResponseEntity<byte[]> image(@PathVariable Long id) {
        return anhMatHangService.find(id)
                .map(image -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate())
                        .body(image.getData()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/nhap-excel")
    public String importPage(HttpSession session, Model model) {
        model.addAttribute("plan", session.getAttribute(IMPORT_PLAN));
        model.addAttribute("columns", NhapExcelService.titles());
        return "mathang/nhapexcel";
    }

    @GetMapping({"/nhap-excel/mau/excel", "/nhap-excel/dang-co/excel"})
    public ResponseEntity<byte[]> template(jakarta.servlet.http.HttpServletRequest request) {
        boolean withProducts = request.getRequestURI().contains("/dang-co/");
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(withProducts ? "mat-hang-" + LocalDate.now() + ".xlsx" : "mau-nhap-mat-hang.xlsx")
                        .build().toString())
                .body(nhapExcelService.template(withProducts));
    }

    @PostMapping("/nhap-excel")
    public String upload(@RequestParam("tep") MultipartFile file,
                         @RequestParam(name = "capNhat", required = false) String update,
                         HttpSession session, RedirectAttributes redirectAttributes) throws IOException {
        session.removeAttribute(IMPORT_PLAN);
        if (file.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Hãy chọn tệp Excel (.xlsx).");
            return "redirect:/mat-hang/nhap-excel";
        }
        try {
            session.setAttribute(IMPORT_PLAN,
                    nhapExcelService.read(file.getOriginalFilename(), file.getInputStream(), update != null));
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/mat-hang/nhap-excel";
    }

    @PostMapping("/nhap-excel/luu")
    public String saveImport(HttpSession session, RedirectAttributes redirectAttributes) {
        NhapExcelService.Plan plan = (NhapExcelService.Plan) session.getAttribute(IMPORT_PLAN);
        session.removeAttribute(IMPORT_PLAN);
        if (plan == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Hãy chọn lại tệp Excel.");
            return "redirect:/mat-hang/nhap-excel";
        }
        try {
            int[] result = nhapExcelService.apply(plan);
            auditService.log("Nhập mặt hàng từ Excel", plan.fileName(),
                    "Thêm " + result[0] + ", cập nhật " + result[1] + " mặt hàng.");
            redirectAttributes.addFlashAttribute("successMessage", "Đã thêm " + result[0] + " và cập nhật "
                    + result[1] + " mặt hàng từ Excel." + (result[0] > 0
                    ? " Hàng mới có tồn kho 0, tồn kho tăng khi nhận phiếu nhập." : ""));
            return "redirect:/mat-hang";
        } catch (IllegalArgumentException | NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        } catch (org.springframework.dao.DataAccessException exception) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Không lưu được, chưa có mặt hàng nào thay đổi. Dữ liệu có thể vừa được sửa ở máy khác, hãy tải tệp lên lại.");
        }
        return "redirect:/mat-hang/nhap-excel";
    }

    @PostMapping("/nhap-excel/huy")
    public String cancelImport(HttpSession session) {
        session.removeAttribute(IMPORT_PLAN);
        return "redirect:/mat-hang/nhap-excel";
    }

    @GetMapping("/tem")
    public String labelPage(@RequestParam(name = "ma", required = false) Long selected, Model model) {
        addLabelOptions(model);
        model.addAttribute("selected", selected);
        return "mathang/tem";
    }

    private void addLabelOptions(Model model) {
        List<MatHang> products = matHangService.findAll();
        model.addAttribute("products", products);
        model.addAttribute("layouts", InTemService.Layout.values());
        model.addAttribute("now", java.time.LocalDateTime.now());
    }

    @PostMapping("/tem/pdf")
    public Object printLabels(@RequestParam Map<String, String> params, Model model) throws IOException {
        try {
            List<InTemService.Request> requests = new ArrayList<>();
            for (Map.Entry<String, String> entry : params.entrySet()) {
                if (!entry.getKey().startsWith("sl_") || entry.getValue().isBlank()) {
                    continue;
                }
                String id = entry.getKey().substring(3);
                int copies = Integer.parseInt(entry.getValue().trim());
                if (copies < 0 || copies > InTemService.MAX_LABELS) {
                    throw new IllegalArgumentException("Số tem mỗi mặt hàng từ 0 đến " + InTemService.MAX_LABELS + ".");
                }
                if (copies == 0) {
                    continue;
                }
                String weight = params.getOrDefault("kg_" + id, "");
                int grams = weight.isBlank() ? 0 : new BigDecimal(weight.trim().replace(',', '.'))
                        .movePointRight(3).setScale(0, RoundingMode.HALF_UP).intValueExact();
                if (!weight.isBlank() && grams <= 0) {
                    throw new IllegalArgumentException("Cân nặng phải lớn hơn 0.");
                }
                requests.add(new InTemService.Request(Long.valueOf(id), copies, grams));
            }
            InTemService.Layout layout = InTemService.Layout.valueOf(params.getOrDefault("kho", "CUON_50X30"));
            String skip = params.getOrDefault("boQua", "");
            byte[] pdf = inTemService.create(requests, layout, skip.isBlank() ? 0 : Integer.parseInt(skip.trim()));
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_PDF)
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"tem-ma-vach.pdf\"")
                    .body(pdf);
        } catch (NumberFormatException | ArithmeticException exception) {
            model.addAttribute("errorMessage", "Số tem hoặc cân nặng không hợp lệ.");
        } catch (IllegalArgumentException | NoSuchElementException exception) {
            model.addAttribute("errorMessage", exception.getMessage());
        }
        addLabelOptions(model);
        return "mathang/tem";
    }
}
