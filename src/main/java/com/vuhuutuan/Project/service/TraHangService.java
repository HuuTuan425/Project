package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.model.ChiTietHoaDon;
import com.vuhuutuan.Project.model.ChiTietTraHang;
import com.vuhuutuan.Project.model.HoaDon;
import com.vuhuutuan.Project.model.KhachHang;
import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.model.ProductBatch;
import com.vuhuutuan.Project.model.TraHang;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.repository.HoaDonRepository;
import com.vuhuutuan.Project.repository.KhachHangRepository;
import com.vuhuutuan.Project.repository.MatHangRepository;
import com.vuhuutuan.Project.repository.ProductBatchRepository;
import com.vuhuutuan.Project.repository.TraHangRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.TreeMap;

/**
 * Trả hàng: khách trả lại một phần hoặc toàn bộ hàng đã mua. Hàng được nhập lại đúng lô đã xuất,
 * tiền hoàn tính theo giá thực trả (đã trừ phần giảm giá bằng điểm), điểm thưởng đã cộng được thu hồi tương ứng.
 */
@Service
public class TraHangService {
    private static final BigDecimal POINT_EARNING_THRESHOLD = BigDecimal.valueOf(10_000);

    private final TraHangRepository traHangRepository;
    private final HoaDonRepository hoaDonRepository;
    private final MatHangRepository matHangRepository;
    private final ProductBatchRepository productBatchRepository;
    private final KhachHangRepository khachHangRepository;
    private final AppUserRepository appUserRepository;
    private final KhachNoService khachNoService;

    public TraHangService(

            TraHangRepository traHangRepository,
            HoaDonRepository hoaDonRepository,
            MatHangRepository matHangRepository,
            ProductBatchRepository productBatchRepository,
            KhachHangRepository khachHangRepository,
            AppUserRepository appUserRepository,
            KhachNoService khachNoService
    ) {
        this.khachNoService = khachNoService;

        this.traHangRepository = traHangRepository;
        this.hoaDonRepository = hoaDonRepository;
        this.matHangRepository = matHangRepository;
        this.productBatchRepository = productBatchRepository;
        this.khachHangRepository = khachHangRepository;
        this.appUserRepository = appUserRepository;
    }

    public record ReturnableLine(ChiTietHoaDon line, int sold, int returned, int remaining, double unitRefund) {
    }

    /** debtLimit: tiền hoàn được trừ vào nợ của khách tối đa bấy nhiêu trước khi trả bằng tiền. */
    public record ReturnView(HoaDon invoice, List<ReturnableLine> lines, List<TraHang> history,
                             double refundedTotal, boolean fullyReturned, double debtLimit) {

    }

    @Transactional(readOnly = true)
    public ReturnView view(Long invoiceId) {
        HoaDon invoice = hoaDonRepository.findById(invoiceId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy hóa đơn số " + invoiceId + "."));
        Map<Long, Integer> returned = returnedByLine(invoiceId);
        BigDecimal ratio = paidRatio(invoice);
        List<ReturnableLine> lines = new ArrayList<>();
        boolean fullyReturned = true;
        for (ChiTietHoaDon line : invoice.getChiTiet()) {
            int sold = line.getSoLuong() == null ? 0 : line.getSoLuong();
            int done = returned.getOrDefault(line.getId(), 0);
            int remaining = Math.max(0, sold - done);
            if (remaining > 0) {
                fullyReturned = false;
            }
            // Giữ 4 chữ số lẻ: hàng cân ký tính theo gam nên làm tròn tới đồng ở đây sẽ lệch khi nhân lên.
            double unitRefund = BigDecimal.valueOf(price(line)).multiply(ratio)
                    .setScale(4, RoundingMode.HALF_UP).doubleValue();
            lines.add(new ReturnableLine(line, sold, done, remaining, unitRefund));
        }
        List<TraHang> history = traHangRepository.findByInvoiceOrderByCreatedAtDesc(invoice);
        history.forEach(t -> t.getLines().size());
        double refunded = history.stream().mapToDouble(TraHang::getRefundTotal).sum();
        return new ReturnView(invoice, lines, history, refunded, fullyReturned, debtLimit(invoice));

    }

    @Transactional(readOnly = true)
    public Page<TraHang> history(Long onlyUserId, Pageable pageable) {
        Page<TraHang> page = onlyUserId == null
                ? traHangRepository.findAllByOrderByCreatedAtDesc(pageable)
                : traHangRepository.findByCreatedByIdOrderByCreatedAtDesc(onlyUserId, pageable);
        page.forEach(t -> {
            t.getLines().size();
            t.getInvoice().getMaHoaDon();
            if (t.getCreatedBy() != null) {
                t.getCreatedBy().getFullName();
            }
        });
        return page;
    }

    double debtLimit(HoaDon invoice) {
        return invoice.isCancelled() || invoice.getKhachHang() == null || invoice.getTienNo() <= 0 ? 0
                : khachNoService.offsetLimit(invoice.getKhachHang().getMaKhachHang(), invoice.getMaHoaDon());
    }

    /** Phiếu trả hàng đã đổi lấy hóa đơn này; null nếu là hóa đơn bán thường. */

    @Transactional(readOnly = true)
    public TraHang exchangeOf(HoaDon invoice) {
        return traHangRepository.findFirstByExchangeInvoice(invoice).orElse(null);
    }

    private record RefundPlan(Map<Long, BigDecimal> lineAmounts, BigDecimal total, boolean returnsEverything) {
    }

    /** Tiền hoàn: giá lúc bán × tỷ lệ khách thực trả (trừ phần giảm bằng điểm), làm tròn đến đồng. */
    private RefundPlan planRefund(HoaDon invoice, Map<Long, Integer> quantities, Map<Long, Integer> returned) {
        BigDecimal ratio = paidRatio(invoice);
        Map<Long, BigDecimal> amounts = new LinkedHashMap<>();
        BigDecimal refund = BigDecimal.ZERO;
        Long lastLine = null;
        boolean returnsEverything = true;
        for (ChiTietHoaDon line : invoice.getChiTiet()) {
            int quantity = quantities.getOrDefault(line.getId(), 0);
            if (returned.getOrDefault(line.getId(), 0) + quantity < line.getSoLuong()) {
                returnsEverything = false;
            }
            if (quantity > 0) {
                BigDecimal amount = BigDecimal.valueOf(price(line)).multiply(BigDecimal.valueOf(quantity))
                        .multiply(ratio).setScale(0, RoundingMode.HALF_UP);
                amounts.put(line.getId(), amount);
                refund = refund.add(amount);
                lastLine = line.getId();
            }
        }
        double refundedBefore = traHangRepository.findByInvoiceOrderByCreatedAtDesc(invoice).stream()
                .mapToDouble(TraHang::getRefundTotal).sum();
        BigDecimal paid = BigDecimal.valueOf(invoice.getTongTien() == null ? 0 : invoice.getTongTien());
        BigDecimal stillRefundable = paid.subtract(BigDecimal.valueOf(refundedBefore)).max(BigDecimal.ZERO);
        if (lastLine != null && (returnsEverything || refund.compareTo(stillRefundable) > 0)) {
            // Trả hết hóa đơn: hoàn đúng phần còn lại để tổng tiền hoàn bằng đúng số khách đã trả.
            amounts.merge(lastLine, stillRefundable.subtract(refund), BigDecimal::add);
            refund = stillRefundable;
        }
        return new RefundPlan(amounts, refund, returnsEverything);
    }

    /** Tính trước tiền hoàn cho số lượng khách định trả, chưa lưu gì. */
    @Transactional(readOnly = true)
    public double quoteRefund(Long invoiceId, Map<Long, Integer> quantities) {
        HoaDon invoice = hoaDonRepository.findById(invoiceId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy hóa đơn số " + invoiceId + "."));
        Map<Long, Integer> returned = returnedByLine(invoiceId);
        for (ChiTietHoaDon line : invoice.getChiTiet()) {
            int quantity = quantities.getOrDefault(line.getId(), 0);
            int remaining = Math.max(0, line.getSoLuong() - returned.getOrDefault(line.getId(), 0));
            if (quantity < 0 || quantity > remaining) {
                throw new IllegalArgumentException("\"" + line.getMatHang().getTenMatHang()
                        + "\" chỉ còn được trả tối đa " + line.getMatHang().formatSoLuong(remaining) + ".");
            }
        }
        return planRefund(invoice, quantities, returned).total().doubleValue();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TraHang createReturn(Long invoiceId, Map<Long, Integer> requested, String reason, String username,
                                AppUser approver) {
        return createReturn(invoiceId, requested, reason, username, approver, null, true);
    }

    /**
     * refundMethod = null: hoàn theo đúng phương thức khách đã trả. offsetDebt: hóa đơn còn nợ thì trừ tiền hoàn
     * vào nợ trước, phần dư mới trả bằng tiền; đổi hàng tự trừ nợ trên phần chênh lệch nên truyền false.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TraHang createReturn(Long invoiceId, Map<Long, Integer> requested, String reason, String username,
                                AppUser approver, PaymentMethod refundMethod, boolean offsetDebt) {

        String normalizedReason = reason == null ? "" : reason.trim();
        if (normalizedReason.isEmpty() || normalizedReason.length() > 500) {
            throw new IllegalArgumentException("Vui lòng nhập lý do trả hàng (tối đa 500 ký tự).");
        }
        HoaDon invoice = hoaDonRepository.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy hóa đơn số " + invoiceId + "."));
        if (invoice.isCancelled()) {
            throw new IllegalStateException("Hóa đơn đã bị hủy, không thể trả hàng.");
        }
        AppUser user = appUserRepository.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản đăng nhập."));

        Map<Long, Integer> quantities = new LinkedHashMap<>();
        requested.forEach((lineId, quantity) -> {
            if (quantity != null && quantity < 0) {
                throw new IllegalArgumentException("Số lượng trả không hợp lệ.");
            }
            if (quantity != null && quantity > 0) {
                quantities.put(lineId, quantity);
            }
        });
        if (quantities.isEmpty()) {
            throw new IllegalArgumentException("Hãy nhập số lượng cho ít nhất một mặt hàng cần trả.");
        }

        Map<Long, ChiTietHoaDon> linesById = new HashMap<>();
        invoice.getChiTiet().forEach(line -> linesById.put(line.getId(), line));
        Map<Long, Integer> returned = returnedByLine(invoiceId);
        Map<Long, Integer> byProduct = new TreeMap<>();
        Map<Long, Integer> byBatch = new TreeMap<>();
        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
            ChiTietHoaDon line = linesById.get(entry.getKey());
            if (line == null) {
                throw new IllegalArgumentException("Có mặt hàng không thuộc hóa đơn này.");
            }
            if (line.getLoHang() == null) {
                throw new IllegalStateException(
                        "Hóa đơn cũ không lưu lô hàng của \"" + line.getMatHang().getTenMatHang()
                                + "\", không thể nhập lại kho.");
            }
            int remaining = line.getSoLuong() - returned.getOrDefault(line.getId(), 0);
            if (entry.getValue() > remaining) {
                throw new IllegalArgumentException("\"" + line.getMatHang().getTenMatHang()
                        + "\" chỉ còn được trả tối đa " + line.getMatHang().formatSoLuong(Math.max(0, remaining)) + ".");
            }
            byProduct.merge(line.getMatHang().getMaMatHang(), entry.getValue(), Math::addExact);
            byBatch.merge(line.getLoHang().getId(), entry.getValue(), Math::addExact);
        }

        // Nhập lại kho: khóa mặt hàng rồi lô hàng theo thứ tự mã để tránh tắc nghẽn.
        for (Map.Entry<Long, Integer> entry : byProduct.entrySet()) {
            MatHang product = matHangRepository.findByIdForUpdate(entry.getKey())
                    .orElseThrow(() -> new IllegalStateException("Không tìm thấy mặt hàng cần nhập lại."));
            int stock = product.getQuantityInStock() == null ? 0 : product.getQuantityInStock();
            product.setQuantityInStock(Math.addExact(stock, entry.getValue()));
        }
        for (Map.Entry<Long, Integer> entry : byBatch.entrySet()) {
            ProductBatch batch = productBatchRepository.findByIdForUpdate(entry.getKey())
                    .orElseThrow(() -> new IllegalStateException("Không tìm thấy lô hàng cần nhập lại."));
            batch.setRemainingQuantity(Math.addExact(batch.getRemainingQuantity(), entry.getValue()));
        }

        RefundPlan plan = planRefund(invoice, quantities, returned);
        BigDecimal refund = plan.total();
        boolean returnsEverything = plan.returnsEverything();
        TraHang traHang = new TraHang();
        traHang.setInvoice(invoice);
        traHang.setCreatedAt(LocalDateTime.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        traHang.setCreatedBy(user);
        traHang.setApprovedBy(approver);
        traHang.setReason(normalizedReason);
        traHang.setRefundMethod(refundMethod != null ? refundMethod : invoice.getPhuongThucThanhToan() == null
                ? PaymentMethod.TIEN_MAT : invoice.getPhuongThucThanhToan());
        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
            ChiTietHoaDon line = linesById.get(entry.getKey());
            ChiTietTraHang detail = new ChiTietTraHang();
            detail.setTraHang(traHang);
            detail.setInvoiceLine(line);
            detail.setProduct(line.getMatHang());
            detail.setQuantity(entry.getValue());
            detail.setUnitPrice(price(line));
            detail.setRefundAmount(plan.lineAmounts().get(entry.getKey()).doubleValue());
            traHang.getLines().add(detail);
        }
        traHang.setRefundTotal(refund.doubleValue());

        // Thu hồi điểm đã cộng tương ứng với số tiền hoàn (không vượt số điểm khách đang có).
        int revoked = 0;
        if (invoice.getKhachHang() != null) {
            KhachHang customer = khachHangRepository.findByIdForUpdate(invoice.getKhachHang().getMaKhachHang())
                    .orElseThrow(() -> new IllegalStateException("Không tìm thấy khách hàng của hóa đơn."));
            int earned = invoice.getDiemThuongCong() == null ? 0 : invoice.getDiemThuongCong();
            int notYetRevoked = (int) Math.max(0, earned - traHangRepository.sumPointsRevoked(invoiceId));
            int target = returnsEverything ? notYetRevoked
                    : Math.min(notYetRevoked, refund.divide(POINT_EARNING_THRESHOLD, 0, RoundingMode.DOWN).intValue());
            int balance = customer.getDiemThuong() == null ? 0 : customer.getDiemThuong();
            revoked = Math.min(target, balance);
            customer.setDiemThuong(balance - revoked);
            if (offsetDebt) {
                traHang.setTruNo(Math.min(refund.doubleValue(), debtLimit(invoice)));
            }

        }
        traHang.setPointsRevoked(revoked);
        return traHangRepository.save(traHang);
    }

    private Map<Long, Integer> returnedByLine(Long invoiceId) {
        Map<Long, Integer> result = new HashMap<>();
        for (Object[] row : traHangRepository.sumReturnedByInvoiceLine(invoiceId)) {
            result.put((Long) row[0], ((Number) row[1]).intValue());
        }
        return result;
    }

    private static double price(ChiTietHoaDon line) {
        return line.getGiaTaiThoiDiem() == null ? 0 : line.getGiaTaiThoiDiem();
    }

    /** Tỷ lệ khách thực trả trên tổng giá trị hàng (nhỏ hơn 1 khi có dùng điểm giảm giá). */
    private static BigDecimal paidRatio(HoaDon invoice) {
        BigDecimal gross = BigDecimal.ZERO;
        for (ChiTietHoaDon line : invoice.getChiTiet()) {
            gross = gross.add(BigDecimal.valueOf(price(line)).multiply(BigDecimal.valueOf(line.getSoLuong())));
        }
        if (gross.signum() <= 0 || invoice.getTongTien() == null) {
            return BigDecimal.ONE;
        }
        return BigDecimal.valueOf(invoice.getTongTien()).divide(gross, 10, RoundingMode.HALF_UP);
    }
}
