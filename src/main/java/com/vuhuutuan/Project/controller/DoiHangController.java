package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.service.AuditService;
import com.vuhuutuan.Project.service.DoiHangService;
import com.vuhuutuan.Project.service.MatHangService;
import com.vuhuutuan.Project.service.TraHangService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/** Đổi hàng: khách mang hàng đã mua đến đổi lấy hàng khác, chỉ thu hoặc trả phần chênh lệch. */
@Controller
public class DoiHangController {
    private final DoiHangService doiHangService;
    private final TraHangService traHangService;
    private final MatHangService matHangService;
    private final AuditService auditService;
    private final com.vuhuutuan.Project.service.DuyetTraHangService duyetTraHangService;

    public DoiHangController(DoiHangService doiHangService, TraHangService traHangService,
                             MatHangService matHangService, AuditService auditService,
                             com.vuhuutuan.Project.service.DuyetTraHangService duyetTraHangService) {
        this.duyetTraHangService = duyetTraHangService;
        this.doiHangService = doiHangService;
        this.traHangService = traHangService;
        this.matHangService = matHangService;
        this.auditService = auditService;
    }

    @GetMapping("/hoa-don/{id:\\d+}/doi-hang")
    public String form(@PathVariable Long id, HttpSession session, Model model,
                       RedirectAttributes redirectAttributes) {
        try {
            addOptions(id, session, model);
            return "trahang/doihang";
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/tra-hang";
        }
    }

    /** Màn hình đổi hàng hỏi phần chênh lệch mỗi khi thay đổi số lượng. */
    @GetMapping("/hoa-don/{id:\\d+}/doi-hang/tinh-thu")
    @ResponseBody
    public Map<String, Object> quote(@PathVariable Long id, @RequestParam Map<String, String> params) {
        Map<String, Object> result = new HashMap<>();
        try {
            var quote = doiHangService.quote(id, TraHangController.readReturnQuantities(traHangService, id, params),
                    readNewLines(params));
            result.put("refund", quote.refund());
            result.put("newTotal", quote.newTotal());
            result.put("difference", quote.difference());
            result.put("debtOffset", quote.debtOffset());

        } catch (IllegalArgumentException | NoSuchElementException exception) {
            result.put("error", exception.getMessage());
        }
        return result;
    }

    @PostMapping("/hoa-don/{id:\\d+}/doi-hang")
    public String save(@PathVariable Long id, @RequestParam Map<String, String> params, HttpSession session,
                       Model model, RedirectAttributes redirectAttributes) {
        try {
            SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
            var approver = duyetTraHangService.approve(user, params.get("nguoiDuyet"), params.get("matKhauDuyet"));
            PaymentMethod method = readMethod(params.get("phuongThuc"));
            var result = doiHangService.exchange(id,
                    TraHangController.readReturnQuantities(traHangService, id, params), params.get("lyDo"),
                    readNewLines(params), method, readNumber(params.get("tienKhachDua")),
                    params.get("daXacNhan") != null, readNumber(params.get("chenhLech")),
                    user == null ? "" : user.username(), approver);
            double difference = result.difference();
            double debtOffset = result.returned().getTruNo();
            double payable = Math.abs(difference) - debtOffset;
            String settlement = Math.abs(difference) < 1 ? "Hai bên bằng tiền, không phải thu thêm."
                    : (debtOffset > 0 ? "Trừ vào nợ của khách " + AuditService.vnd(debtOffset) + ". " : "")
                    + (payable < 1 ? "Không phải trả tiền cho khách."
                    : (difference > 0 ? "Thu thêm của khách " : "Trả lại khách ")
                    + AuditService.vnd(payable) + " (" + method.getDisplayName() + ").");
            auditService.log("Đổi hàng", "HĐ " + id + " → HĐ " + result.invoice().getMaHoaDon(),
                    "Phiếu TH" + result.returned().getId() + ". " + settlement
                            + " Lý do: " + result.returned().getReason()
                            + (approver == null ? "" : ". Duyệt: " + approver.getUsername()));
            redirectAttributes.addFlashAttribute("successMessage", "Đã đổi hàng. " + settlement);
            return "redirect:/hoa-don/" + result.invoice().getMaHoaDon();
        } catch (IllegalArgumentException | IllegalStateException exception) {
            model.addAttribute("errorMessage", exception.getMessage());
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/tra-hang";
        }
        addOptions(id, session, model);
        model.addAttribute("entered", TraHangController.withoutPassword(params));
        return "trahang/doihang";
    }

    private void addOptions(Long id, HttpSession session, Model model) {
        model.addAttribute("needApproval", duyetTraHangService.isRequired(
                (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE)));
        model.addAttribute("view", traHangService.view(id));
        List<MatHang> products = matHangService.findAvailable();
        Map<Long, Double> prices = new HashMap<>();
        LocalDateTime now = LocalDateTime.now();
        products.forEach(product -> prices.put(product.getMaMatHang(), product.getGiaApDung(now)));
        model.addAttribute("products", products);
        model.addAttribute("prices", prices);
        model.addAttribute("methods", DoiHangService.METHODS);
    }

    /** Hàng mới: các ô moi_{thứ tự}, sl_{thứ tự}, dv_{thứ tự}. */
    private static List<InvoiceLineForm> readNewLines(Map<String, String> params) {
        List<InvoiceLineForm> lines = new ArrayList<>();
        params.forEach((name, value) -> {
            if (!name.startsWith("moi_") || value == null || value.isBlank()) {
                return;
            }
            String index = name.substring(4);
            InvoiceLineForm line = new InvoiceLineForm();
            try {
                line.setProductId(Long.valueOf(value));
                String quantity = params.getOrDefault("sl_" + index, "");
                line.setQuantity(quantity.isBlank() ? null : new BigDecimal(quantity.trim().replace(',', '.')));
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("Hàng mới hoặc số lượng không hợp lệ.");
            }
            line.setUnit(params.get("dv_" + index));
            lines.add(line);
        });
        return lines;
    }

    private static PaymentMethod readMethod(String value) {
        try {
            return value == null || value.isBlank() ? null : PaymentMethod.valueOf(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static Double readNumber(String value) {
        try {
            return value == null || value.isBlank() ? null : Double.valueOf(value.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Số tiền không hợp lệ.");
        }
    }
}
