package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.model.Supplier;
import com.vuhuutuan.Project.model.ThanhToanNhaCungCap;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.repository.PurchaseOrderLineRepository;
import com.vuhuutuan.Project.repository.SupplierRepository;
import com.vuhuutuan.Project.repository.ThanhToanNhaCungCapRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Công nợ nhà cung cấp: số phải trả = giá trị hàng đã thực nhận (số lượng đã nhận × giá nhập),
 * số còn nợ = phải trả − hàng trả lại nhà cung cấp − đã trả.
 */
@Service
public class CongNoService {
    public static final List<PaymentMethod> PAYMENT_METHODS = List.of(PaymentMethod.CHUYEN_KHOAN, PaymentMethod.TIEN_MAT);

    private final SupplierRepository supplierRepository;
    private final PurchaseOrderLineRepository purchaseOrderLineRepository;
    private final ThanhToanNhaCungCapRepository paymentRepository;
    private final AppUserRepository appUserRepository;
    private final com.vuhuutuan.Project.repository.TraHangNccRepository returnRepository;

    public CongNoService(
            SupplierRepository supplierRepository,
            PurchaseOrderLineRepository purchaseOrderLineRepository,
            ThanhToanNhaCungCapRepository paymentRepository,
            AppUserRepository appUserRepository,
            com.vuhuutuan.Project.repository.TraHangNccRepository returnRepository
    ) {
        this.returnRepository = returnRepository;
        this.supplierRepository = supplierRepository;
        this.purchaseOrderLineRepository = purchaseOrderLineRepository;
        this.paymentRepository = paymentRepository;
        this.appUserRepository = appUserRepository;
    }

    public record DebtRow(Supplier supplier, double purchased, double returned, double paid,
                          LocalDateTime lastPaidAt) {
        public double owing() {
            return Math.max(0, Math.round(purchased - returned - paid));
        }

        /** Trả tiền rồi mới trả hàng: nhà cung cấp đang giữ thừa số này, trừ vào các lần nhập sau. */
        public double credit() {
            return Math.max(0, Math.round(paid + returned - purchased));
        }

        public int paidPercent() {
            double due = purchased - returned;
            return due <= 0 ? 100 : (int) Math.min(100, Math.round(paid * 100 / due));
        }
    }

    public record OrderValue(Long orderId, LocalDateTime receivedAt, double value) {
    }

    public record DebtDetail(DebtRow row, List<OrderValue> orders, List<ThanhToanNhaCungCap> payments,
                             List<com.vuhuutuan.Project.model.TraHangNcc> returns) {
    }

    @Transactional(readOnly = true)
    public List<DebtRow> rows() {
        Map<Long, Double> purchased = new HashMap<>();
        for (Object[] r : purchaseOrderLineRepository.sumReceivedValueBySupplier()) {
            purchased.put((Long) r[0], ((Number) r[1]).doubleValue());
        }
        Map<Long, Object[]> paid = new HashMap<>();
        for (Object[] r : paymentRepository.sumPaidBySupplier()) {
            paid.put((Long) r[0], r);
        }
        Map<Long, Double> returned = new HashMap<>();
        for (Object[] r : returnRepository.sumBySupplier()) {
            returned.put((Long) r[0], ((Number) r[1]).doubleValue());
        }
        List<DebtRow> rows = new ArrayList<>();
        for (Supplier supplier : supplierRepository.findAll()) {
            double bought = purchased.getOrDefault(supplier.getId(), 0.0);
            Object[] p = paid.get(supplier.getId());
            // Nhà cung cấp đã ẩn chỉ hiện khi còn lịch sử mua hàng.
            if (supplier.getDeletedAt() != null && bought == 0 && p == null) {
                continue;
            }
            rows.add(new DebtRow(supplier, bought, returned.getOrDefault(supplier.getId(), 0.0), p == null ? 0 : ((Number) p[1]).doubleValue(),
                    p == null ? null : (LocalDateTime) p[2]));
        }
        rows.sort(Comparator.comparingDouble(DebtRow::owing).reversed()
                .thenComparing(row -> row.supplier().getName(), String.CASE_INSENSITIVE_ORDER));
        return rows;
    }

    @Transactional(readOnly = true)
    public DebtDetail detail(Long supplierId) {
        DebtRow row = rows().stream().filter(r -> r.supplier().getId().equals(supplierId)).findFirst()
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy nhà cung cấp."));
        List<OrderValue> orders = purchaseOrderLineRepository.receivedValueByOrder(supplierId).stream()
                .map(r -> new OrderValue((Long) r[0], (LocalDateTime) r[1], ((Number) r[2]).doubleValue()))
                .toList();
        List<ThanhToanNhaCungCap> payments = paymentRepository.findBySupplierIdOrderByPaidAtDesc(supplierId);
        payments.forEach(payment -> payment.getCreatedBy().getFullName());
        return new DebtDetail(row, orders, payments, returnRepository.findBySupplier(supplierId));
    }

    @Transactional
    public ThanhToanNhaCungCap pay(Long supplierId, Double amount, PaymentMethod method, String note, String username) {
        if (amount == null || !Double.isFinite(amount) || amount < 1) {
            throw new IllegalArgumentException("Nhập số tiền trả lớn hơn 0.");
        }
        if (method == null || !PAYMENT_METHODS.contains(method)) {
            throw new IllegalArgumentException("Chọn hình thức trả tiền.");
        }
        String normalizedNote = note == null ? "" : note.trim();
        if (normalizedNote.length() > 500) {
            throw new IllegalArgumentException("Ghi chú tối đa 500 ký tự.");
        }
        DebtRow row = detail(supplierId).row();
        double rounded = Math.round(amount);
        if (rounded > row.owing()) {
            throw new IllegalArgumentException("Số tiền trả vượt quá số còn nợ ("
                    + String.format("%,.0f", row.owing()).replace(',', '.') + " đ).");
        }
        AppUser user = appUserRepository.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản đăng nhập."));
        ThanhToanNhaCungCap payment = new ThanhToanNhaCungCap();
        payment.setSupplier(row.supplier());
        payment.setPaidAt(LocalDateTime.now());
        payment.setAmount(rounded);
        payment.setMethod(method);
        payment.setNote(normalizedNote.isEmpty() ? null : normalizedNote);
        payment.setCreatedBy(user);
        return paymentRepository.save(payment);
    }
}
