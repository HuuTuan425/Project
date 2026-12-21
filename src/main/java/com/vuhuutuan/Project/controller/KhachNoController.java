package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.service.AuditService;
import com.vuhuutuan.Project.service.CaThuNganService;
import com.vuhuutuan.Project.service.KhachNoService;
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
import java.util.Locale;
import java.util.NoSuchElementException;

/** Khách mua nợ: xem ai còn nợ bao nhiêu và ghi nhận tiền khách trả. Ghi nợ mới thì làm ở màn hình bán hàng. */
@Controller
@RequestMapping("/khach-no")
public class KhachNoController {
    private final KhachNoService khachNoService;
    private final CaThuNganService caThuNganService;
    private final AuditService auditService;

    public KhachNoController(KhachNoService khachNoService, CaThuNganService caThuNganService,
                             AuditService auditService) {
        this.khachNoService = khachNoService;
        this.caThuNganService = caThuNganService;
        this.auditService = auditService;
    }

    @GetMapping
    public String danhSach(@RequestParam(defaultValue = "") String q,
                           @RequestParam(defaultValue = "false") boolean tatCa, Model model) {
        List<KhachNoService.DebtRow> all = khachNoService.rows();
        String keyword = q.trim().toLowerCase(Locale.ROOT);
        model.addAttribute("rows", all.stream()
                .filter(row -> tatCa || row.owing() > 0)
                .filter(row -> keyword.isEmpty()
                        || row.customer().getHoTen().toLowerCase(Locale.ROOT).contains(keyword)
                        || row.customer().getSoDienThoai() != null && row.customer().getSoDienThoai().contains(keyword))
                .toList());
        model.addAttribute("totalOwing", all.stream().mapToDouble(row -> Math.max(0, row.owing())).sum());
        model.addAttribute("owingCount", all.stream().filter(row -> row.owing() > 0).count());
        model.addAttribute("overdueCount", all.stream().filter(row -> row.owing() > 0 && row.daysOwing() > 30).count());
        model.addAttribute("q", q.trim());
        model.addAttribute("tatCa", tatCa);
        return "khachhang/khachno";
    }

    @GetMapping("/{id:\\d+}")
    public String chiTiet(@PathVariable Long id, HttpSession session, Model model,
                          RedirectAttributes redirectAttributes) {
        try {
            model.addAttribute("detail", khachNoService.detail(id));
            model.addAttribute("paymentMethods", KhachNoService.PAYMENT_METHODS);
            SessionUser user = currentUser(session);
            model.addAttribute("shiftOpen", !user.isCashier() || caThuNganService.openShift(user.id()).isPresent());
            return "khachhang/khachnochitiet";
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/khach-no";
        }
    }

    @PostMapping("/{id:\\d+}/thu")
    public String thu(@PathVariable Long id, @RequestParam(required = false) String soTien,
                      @RequestParam(required = false) PaymentMethod phuongThuc,
                      @RequestParam(required = false) String ghiChu, HttpSession session,
                      RedirectAttributes redirectAttributes) {
        try {
            var payment = khachNoService.collect(id, parseMoney(soTien), phuongThuc, ghiChu,
                    currentUser(session).username());
            double left = khachNoService.balance(id);
            String remaining = left > 0 ? "Khách còn nợ " + AuditService.vnd(left) + "." : "Khách đã trả hết nợ.";
            auditService.log("Thu nợ khách", payment.getCustomer().getHoTen(), AuditService.vnd(payment.getAmount())
                    + " (" + payment.getMethod().getDisplayName() + "). " + remaining
                    + (payment.getNote() == null ? "" : " " + payment.getNote()));
            redirectAttributes.addFlashAttribute("successMessage",
                    "Đã thu " + AuditService.vnd(payment.getAmount()) + ". " + remaining);
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            redirectAttributes.addFlashAttribute("enteredAmount", soTien);
            redirectAttributes.addFlashAttribute("enteredNote", ghiChu);
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/khach-no";
        }
        return "redirect:/khach-no/" + id;
    }

    @PostMapping("/{id:\\d+}/huy/{paymentId:\\d+}")
    public String huy(@PathVariable Long id, @PathVariable Long paymentId,
                      @RequestParam(required = false) String lyDo, HttpSession session,
                      RedirectAttributes redirectAttributes) {
        try {
            var payment = khachNoService.voidPayment(id, paymentId, lyDo, currentUser(session).username());
            auditService.log("Hủy phiếu thu nợ", "Khách " + id + " · phiếu " + paymentId,
                    AuditService.vnd(payment.getAmount()) + ". Lý do: " + payment.getVoidReason());
            redirectAttributes.addFlashAttribute("successMessage", "Đã hủy phiếu thu "
                    + AuditService.vnd(payment.getAmount()) + ". Số nợ của khách tăng lại như trước.");
        } catch (IllegalArgumentException | NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/khach-no/" + id;
    }

    static Double parseMoney(String value) {
        try {
            return value == null || value.isBlank() ? null : Double.valueOf(value.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Số tiền không hợp lệ.");
        }
    }

    private static SessionUser currentUser(HttpSession session) {
        return (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
    }
}
