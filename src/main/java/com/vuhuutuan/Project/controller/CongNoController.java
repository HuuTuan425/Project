package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.service.CongNoService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.NoSuchElementException;

/** Công nợ nhà cung cấp: theo dõi số tiền siêu thị còn phải trả và ghi nhận các lần trả tiền. */
@Controller
@RequestMapping("/nhap-hang/cong-no")
public class CongNoController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.AuditService auditService;

    private final CongNoService congNoService;

    public CongNoController(CongNoService congNoService) {
        this.congNoService = congNoService;
    }

    @GetMapping
    public String danhSach(Model model) {
        List<CongNoService.DebtRow> rows = congNoService.rows();
        model.addAttribute("rows", rows);
        model.addAttribute("totalPurchased", rows.stream().mapToDouble(CongNoService.DebtRow::purchased).sum());
        model.addAttribute("totalReturned", rows.stream().mapToDouble(CongNoService.DebtRow::returned).sum());
        model.addAttribute("totalPaid", rows.stream().mapToDouble(CongNoService.DebtRow::paid).sum());
        model.addAttribute("totalOwing", rows.stream().mapToDouble(CongNoService.DebtRow::owing).sum());
        model.addAttribute("owingCount", rows.stream().filter(row -> row.owing() > 0).count());
        return "nhaphang/congno";
    }

    @GetMapping("/{id:\\d+}")
    public String chiTiet(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        try {
            model.addAttribute("detail", congNoService.detail(id));
            model.addAttribute("paymentMethods", CongNoService.PAYMENT_METHODS);
            return "nhaphang/congnochitiet";
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/nhap-hang/cong-no";
        }
    }

    @PostMapping("/{id:\\d+}/tra-tien")
    public String traTien(
            @PathVariable Long id,
            @RequestParam(required = false) String soTien,
            @RequestParam(required = false) PaymentMethod phuongThuc,
            @RequestParam(required = false) String ghiChu,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Double amount;
            try {
                amount = soTien == null || soTien.isBlank() ? null : Double.parseDouble(soTien.trim());
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("Số tiền không hợp lệ.");
            }
            SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
            var payment = congNoService.pay(id, amount, phuongThuc, ghiChu, user == null ? "" : user.username());
            auditService.log("Trả tiền NCC", payment.getSupplier().getName(),
                    com.vuhuutuan.Project.service.AuditService.vnd(payment.getAmount())
                            + (payment.getMethod() == null ? "" : " (" + payment.getMethod().getDisplayName() + ")")
                            + (payment.getNote() == null ? "" : ". " + payment.getNote()));
            redirectAttributes.addFlashAttribute("successMessage", "Đã ghi nhận trả "
                    + String.format("%,.0f", payment.getAmount()).replace(',', '.') + " đ cho nhà cung cấp.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            redirectAttributes.addFlashAttribute("enteredAmount", soTien);
            redirectAttributes.addFlashAttribute("enteredNote", ghiChu);
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/nhap-hang/cong-no";
        }
        return "redirect:/nhap-hang/cong-no/" + id;
    }
}
