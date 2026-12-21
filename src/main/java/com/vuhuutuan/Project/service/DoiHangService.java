package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.controller.InvoiceLineForm;
import com.vuhuutuan.Project.model.HoaDon;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.model.TraHang;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Đổi hàng trong một lần: nhận lại hàng cũ (phiếu trả hàng) và bán hàng mới (hóa đơn mới), chỉ thu hoặc
 * trả phần chênh lệch. Cả hai chứng từ dùng cùng một phương thức thanh toán nên tiền trong két khi chốt ca
 * đúng bằng phần chênh lệch. Lỗi ở bước nào thì không lưu bước nào.
 */
@Service
public class DoiHangService {
    /** Cổng MoMo/ZaloPay phải thanh toán trước khi lập hóa đơn nên không dùng cho đổi hàng. */
    public static final List<PaymentMethod> METHODS =
            List.of(PaymentMethod.TIEN_MAT, PaymentMethod.CHUYEN_KHOAN, PaymentMethod.VIET_QR);

    private final TraHangService traHangService;
    private final HoaDonService hoaDonService;

    public DoiHangService(TraHangService traHangService, HoaDonService hoaDonService) {
        this.traHangService = traHangService;
        this.hoaDonService = hoaDonService;
    }

    /** difference &gt; 0: khách trả thêm; &lt; 0: trả lại khách, trong đó debtOffset được trừ vào nợ của hóa đơn cũ. */
    public record Quote(double refund, double newTotal, double difference, double debtOffset) {
    }


    public record Result(TraHang returned, HoaDon invoice, double difference) {
    }

    @Transactional(readOnly = true)
    public Quote quote(Long invoiceId, Map<Long, Integer> returns, List<InvoiceLineForm> newLines) {
        double refund = traHangService.quoteRefund(invoiceId, returns);
        double total = 0;
        if (!newLines.isEmpty()) {
            var preview = hoaDonService.previewPromotions(newLines, null);
            total = preview.subtotal() - preview.discount();
        }
        double difference = total - refund;
        return new Quote(refund, total, difference, debtOffset(difference, hoaDonService.findById(invoiceId)));

    }

    private double debtOffset(double difference, HoaDon original) {
        return difference >= 0 ? 0 : Math.min(-difference, traHangService.debtLimit(original));
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public Result exchange(
Long invoiceId, Map<Long, Integer> returns, String reason, List<InvoiceLineForm> newLines,
                           PaymentMethod method, Double cashGiven, boolean confirmed, Double expectedDifference,
                           String username, com.vuhuutuan.Project.model.AppUser approver) {
        if (method == null || !METHODS.contains(method)) {
            throw new IllegalArgumentException("Hãy chọn cách thu hoặc trả phần chênh lệch.");
        }
        if (newLines.isEmpty()) {
            throw new IllegalArgumentException("Hãy chọn ít nhất một mặt hàng mới để đổi.");
        }
        if (cashGiven != null && (!Double.isFinite(cashGiven) || cashGiven < 0)) {
            throw new IllegalArgumentException("Tiền khách đưa không hợp lệ.");
        }
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng nhập lý do đổi hàng.");
        }
        HoaDon original = hoaDonService.findById(invoiceId);
        Long customerId = original.getKhachHang() == null ? null : original.getKhachHang().getMaKhachHang();

        TraHang returned = traHangService.createReturn(invoiceId, returns, "Đổi hàng: " + text, username,
                approver, method, false);

        double credit = returned.getRefundTotal();
        boolean cash = method == PaymentMethod.TIEN_MAT;
        // Giá trị hàng trả lại được tính như tiền khách đã đưa trước cho hóa đơn mới.
        HoaDon invoice = hoaDonService.createInvoice(customerId, newLines, 0, method,
                cash ? credit + (cashGiven == null ? 0 : cashGiven) : null, cash || confirmed, username, null);
        double difference = invoice.getTongTien() - credit;
        if (expectedDifference == null || Math.abs(difference - expectedDifference) >= 1) {
            throw new IllegalArgumentException("Giá hoặc khuyến mãi vừa thay đổi. Hãy xem lại phần chênh lệch rồi bấm lại.");
        }
        returned.setTruNo(debtOffset(difference, original));
        returned.setExchangeInvoice(invoice);
        return new Result(returned, invoice, difference);
    }
}
