package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.NhomThuChi;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.model.ThuChi;
import com.vuhuutuan.Project.service.AuditService;
import com.vuhuutuan.Project.service.CaThuNganService;
import com.vuhuutuan.Project.service.ThuChiService;
import jakarta.servlet.http.HttpSession;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.NoSuchElementException;

/** Sổ thu chi: tiền điện, mặt bằng, chi lặt vặt, rút tiền két. */
@Controller
@RequestMapping("/thu-chi")
public class ThuChiController {
    private static final int PAGE_SIZE = 50;

    private final ThuChiService thuChiService;
    private final CaThuNganService caThuNganService;
    private final AuditService auditService;

    public ThuChiController(ThuChiService thuChiService, CaThuNganService caThuNganService,
                            AuditService auditService) {
        this.thuChiService = thuChiService;
        this.caThuNganService = caThuNganService;
        this.auditService = auditService;
    }

    @GetMapping
    public String danhSach(@RequestParam(required = false) LocalDate tuNgay,
                           @RequestParam(required = false) LocalDate denNgay,
                           @RequestParam(defaultValue = "0") int trang, HttpSession session, Model model) {
        SessionUser user = currentUser(session);
        LocalDate today = LocalDate.now();
        LocalDate from = tuNgay == null ? today.withDayOfMonth(1) : tuNgay;
        LocalDate to = denNgay == null ? today : denNgay;
        if (from.isAfter(to)) {
            LocalDate swap = from;
            from = to;
            to = swap;
        }
        boolean manager = ThuChiService.seesAll(user);
        model.addAttribute("tuNgay", from);
        model.addAttribute("denNgay", to);
        model.addAttribute("today", today);
        model.addAttribute("manager", manager);
        model.addAttribute("shiftOpen", caThuNganService.openShift(user.id()).isPresent());
        model.addAttribute("entries", thuChiService.search(from, to, user, trang, PAGE_SIZE));
        model.addAttribute("summary", thuChiService.summarize(from, to, user));
        var allowed = Arrays.stream(NhomThuChi.values()).filter(item -> manager || item.isAllowedAtTill()).toList();
        model.addAttribute("expenseGroups", allowed.stream().filter(item -> !item.isIncome()).toList());
        model.addAttribute("incomeGroups", allowed.stream().filter(NhomThuChi::isIncome).toList());
        model.addAttribute("paymentMethods", ThuChiService.PAYMENT_METHODS);
        return "thuchi";
    }

    @PostMapping
    public String them(@RequestParam(required = false) String nhom,
                       @RequestParam(required = false) String soTien,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ngay,
                       @RequestParam(required = false) String nguonTien,
                       @RequestParam(required = false) String ghiChu,
                       HttpSession session, RedirectAttributes redirectAttributes) {
        try {
            boolean till = "KET".equals(nguonTien);
            PaymentMethod method = "TIEN_MAT".equals(nguonTien) ? PaymentMethod.TIEN_MAT
                    : "CHUYEN_KHOAN".equals(nguonTien) ? PaymentMethod.CHUYEN_KHOAN : null;
            ThuChi entry = thuChiService.create(readGroup(nhom), KhachNoController.parseMoney(soTien), ngay, method,
                    till, ghiChu, currentUser(session));
            auditService.log(entry.getCategory().isIncome() ? "Ghi khoản thu" : "Ghi khoản chi",
                    entry.getCategory().getDisplayName(), AuditService.vnd(entry.getAmount())
                            + (entry.isFromTill() ? " (tiền két)" : " (" + entry.getMethod().getDisplayName() + ")")
                            + (entry.getNote() == null ? "" : ". " + entry.getNote()));
            redirectAttributes.addFlashAttribute("successMessage", "Đã ghi "
                    + (entry.getCategory().isIncome() ? "thu " : "chi ") + AuditService.vnd(entry.getAmount())
                    + " · " + entry.getCategory().getDisplayName() + ".");
            if (entry.getDate().isBefore(LocalDate.now().withDayOfMonth(1))) {
                // Khoản của tháng trước: mở đúng tháng đó để người ghi thấy ngay.
                redirectAttributes.addAttribute("tuNgay", entry.getDate().withDayOfMonth(1));
                redirectAttributes.addAttribute("denNgay", entry.getDate().withDayOfMonth(entry.getDate().lengthOfMonth()));
            }
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            redirectAttributes.addFlashAttribute("enteredGroup", nhom);
            redirectAttributes.addFlashAttribute("enteredAmount", soTien);
            redirectAttributes.addFlashAttribute("enteredDate", ngay);
            redirectAttributes.addFlashAttribute("enteredSource", nguonTien);
            redirectAttributes.addFlashAttribute("enteredNote", ghiChu);
        }
        return "redirect:/thu-chi";
    }

    @PostMapping("/{id:\\d+}/huy")
    public String huy(@PathVariable Long id, @RequestParam(required = false) String lyDo, HttpSession session,
                      RedirectAttributes redirectAttributes) {
        try {
            ThuChi entry = thuChiService.voidEntry(id, lyDo, currentUser(session));
            auditService.log("Hủy khoản thu chi", entry.getCategory().getDisplayName(),
                    AuditService.vnd(entry.getAmount()) + ". Lý do: " + entry.getVoidReason());
            redirectAttributes.addFlashAttribute("successMessage", "Đã hủy khoản "
                    + AuditService.vnd(entry.getAmount()) + " · " + entry.getCategory().getDisplayName() + ".");
        } catch (IllegalArgumentException | NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/thu-chi";
    }

    private static NhomThuChi readGroup(String value) {
        return Arrays.stream(NhomThuChi.values()).filter(item -> item.name().equals(value)).findFirst().orElse(null);
    }

    private static SessionUser currentUser(HttpSession session) {
        return (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
    }
}
