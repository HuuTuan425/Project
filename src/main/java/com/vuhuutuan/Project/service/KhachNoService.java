package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.model.KhachHang;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.model.ThuNoKhach;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.repository.KhachHangRepository;
import com.vuhuutuan.Project.repository.ThuNoKhachRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Khách mua nợ. Còn nợ = tiền ghi nợ trên hóa đơn (chưa hủy) − nợ trừ bằng hàng trả lại − tiền khách đã trả.
 * Tiền khách trả được tính vào hóa đơn cũ nhất trước. Thao tác nào làm thay đổi số nợ đều khóa dòng khách hàng
 * và chạy ở mức READ_COMMITTED để đọc đúng số nợ mới nhất sau khi có khóa.
 */
@Service
public class KhachNoService {
    public static final List<PaymentMethod> PAYMENT_METHODS = List.of(PaymentMethod.TIEN_MAT, PaymentMethod.CHUYEN_KHOAN);

    private final ThuNoKhachRepository repository;
    private final KhachHangRepository khachHangRepository;
    private final AppUserRepository appUserRepository;
    private final CaiDatService caiDatService;
    private volatile boolean menuVisible;
    private volatile long menuCheckedAt;

    public KhachNoService(ThuNoKhachRepository repository, KhachHangRepository khachHangRepository,
                          AppUserRepository appUserRepository, CaiDatService caiDatService) {
        this.caiDatService = caiDatService;
        this.repository = repository;
        this.khachHangRepository = khachHangRepository;
        this.appUserRepository = appUserRepository;
    }

    /** debt: đã ghi nợ; offset: trừ bằng hàng trả lại; remaining: phần chưa trả của riêng hóa đơn này. */
    public record DebtInvoice(Long invoiceId, LocalDateTime time, double debt, double offset, double remaining) {
    }

    public record DebtRow(KhachHang customer, double debt, double offset, double paid, LocalDateTime lastPaidAt,
                          List<DebtInvoice> invoices) {
        public double owing() {
            return Math.round(debt - offset - paid);
        }

        public LocalDateTime oldestUnpaid() {
            return invoices.stream().filter(invoice -> invoice.remaining() >= 1).map(DebtInvoice::time)
                    .findFirst().orElse(null);
        }

        public long daysOwing() {
            LocalDateTime oldest = oldestUnpaid();
            return oldest == null ? 0 : ChronoUnit.DAYS.between(oldest.toLocalDate(), java.time.LocalDate.now());
        }
    }

    public record DebtDetail(DebtRow row, List<ThuNoKhach> payments) {
    }

    /** Mọi khách từng mua nợ, nợ nhiều xếp trước. */
    @Transactional(readOnly = true)
    public List<DebtRow> rows() {
        return load(null).stream()
                .sorted(Comparator.comparingDouble(DebtRow::owing).reversed()
                        .thenComparing(row -> row.customer().getHoTen(), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * Menu "Khách nợ" hiện khi cửa hàng cho mua nợ, hoặc đã tắt nhưng còn khách chưa trả hết.
     * Trang nào cũng hỏi nên nhớ kết quả 30 giây.
     */
    public boolean showMenu() {
        long now = System.currentTimeMillis();
        if (menuCheckedAt == 0 || now - menuCheckedAt > 30_000) {
            menuVisible = caiDatService.store().allowDebt() || !balances().isEmpty();
            menuCheckedAt = now;
        }
        return menuVisible;
    }

    public void refreshMenu() {
        menuCheckedAt = 0;
    }

    /** Khách đang còn nợ: mã khách → số tiền. */
    @Transactional(readOnly = true)
    public Map<Long, Double> balances() {
        Map<Long, Double> result = new HashMap<>();
        load(null).stream().filter(row -> row.owing() > 0)
                .forEach(row -> result.put(row.customer().getMaKhachHang(), row.owing()));
        return result;
    }

    @Transactional(readOnly = true)
    public double balance(Long customerId) {
        return customerId == null ? 0 : load(customerId).stream().mapToDouble(DebtRow::owing).findFirst().orElse(0);
    }

    /** Phần nợ của một hóa đơn còn có thể trừ khi khách trả hàng: không quá số khách còn nợ tổng cộng. */
    @Transactional(readOnly = true)
    public double offsetLimit(Long customerId, Long invoiceId) {
        if (customerId == null) {
            return 0;
        }
        for (DebtRow row : load(customerId)) {
            for (DebtInvoice invoice : row.invoices()) {
                if (invoice.invoiceId().equals(invoiceId)) {
                    return Math.max(0, Math.min(invoice.debt() - invoice.offset(), row.owing()));
                }
            }
        }
        return 0;
    }

    @Transactional(readOnly = true)
    public DebtDetail detail(Long customerId) {
        KhachHang customer = khachHangRepository.findById(customerId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy khách hàng."));
        DebtRow row = load(customerId).stream().findFirst()
                .orElse(new DebtRow(customer, 0, 0, 0, null, List.of()));
        return new DebtDetail(row, repository.findByCustomer(customerId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ThuNoKhach collect(Long customerId, Double amount, PaymentMethod method, String note, String username) {
        if (amount == null || !Double.isFinite(amount) || Math.round(amount) < 1) {
            throw new IllegalArgumentException("Nhập số tiền khách trả lớn hơn 0.");
        }
        if (method == null || !PAYMENT_METHODS.contains(method)) {
            throw new IllegalArgumentException("Chọn khách trả bằng tiền mặt hay chuyển khoản.");
        }
        String text = note == null ? "" : note.trim();
        if (text.length() > 500) {
            throw new IllegalArgumentException("Ghi chú tối đa 500 ký tự.");
        }
        KhachHang customer = khachHangRepository.findByIdForUpdate(customerId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy khách hàng."));
        AppUser user = appUserRepository.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản đăng nhập."));
        double rounded = Math.round(amount);
        double owing = balance(customerId);
        if (rounded > owing) {
            throw new IllegalArgumentException(owing <= 0 ? "Khách không còn nợ."
                    : "Số tiền trả vượt quá số khách còn nợ (" + AuditService.vnd(owing) + ").");
        }
        ThuNoKhach payment = new ThuNoKhach();
        payment.setCustomer(customer);
        // Cột DATETIME làm tròn lên có thể thành giờ tương lai và lọt khỏi số liệu ca đang xem.
        payment.setPaidAt(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        payment.setAmount(rounded);
        payment.setMethod(method);
        payment.setNote(text.isEmpty() ? null : text);
        payment.setCreatedBy(user);
        return repository.save(payment);
    }

    /** Hủy phiếu thu ghi nhầm: số nợ của khách tăng lại như trước khi thu. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ThuNoKhach voidPayment(Long customerId, Long paymentId, String reason, String username) {
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty() || text.length() > 500) {
            throw new IllegalArgumentException("Nhập lý do hủy phiếu thu (tối đa 500 ký tự).");
        }
        khachHangRepository.findByIdForUpdate(customerId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy khách hàng."));
        ThuNoKhach payment = repository.findById(paymentId)
                .filter(item -> item.getCustomer().getMaKhachHang().equals(customerId))
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy phiếu thu nợ."));
        if (payment.isVoided()) {
            throw new IllegalArgumentException("Phiếu thu này đã hủy trước đó.");
        }
        payment.setVoidedAt(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        payment.setVoidedBy(appUserRepository.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản đăng nhập.")));
        payment.setVoidReason(text);
        return payment;
    }

    private List<DebtRow> load(Long customerId) {
        Map<Long, Double> offsets = new HashMap<>();
        for (Object[] row : repository.sumOffsetsByInvoice(customerId)) {
            offsets.put((Long) row[0], ((Number) row[1]).doubleValue());
        }
        Map<Long, Object[]> paid = new HashMap<>();
        for (Object[] row : repository.sumPaidByCustomer(customerId)) {
            paid.put((Long) row[0], row);
        }
        Map<Long, List<Object[]>> invoices = new LinkedHashMap<>();
        for (Object[] row : repository.findDebtInvoices(customerId)) {
            invoices.computeIfAbsent((Long) row[0], ignored -> new ArrayList<>()).add(row);
        }
        paid.keySet().forEach(id -> invoices.computeIfAbsent(id, ignored -> new ArrayList<>()));
        Map<Long, KhachHang> customers = new HashMap<>();
        khachHangRepository.findAllById(invoices.keySet())
                .forEach(customer -> customers.put(customer.getMaKhachHang(), customer));
        List<DebtRow> result = new ArrayList<>();
        invoices.forEach((id, list) -> {
            double totalPaid = paid.containsKey(id) ? ((Number) paid.get(id)[1]).doubleValue() : 0;
            double debt = 0;
            double offset = 0;
            double left = totalPaid;
            List<DebtInvoice> lines = new ArrayList<>();
            for (Object[] row : list) {
                double amount = ((Number) row[3]).doubleValue();
                double returned = offsets.getOrDefault((Long) row[1], 0.0);
                double covered = Math.min(left, amount - returned);
                left -= covered;
                debt += amount;
                offset += returned;
                lines.add(new DebtInvoice((Long) row[1], (LocalDateTime) row[2], amount, returned,
                        amount - returned - covered));
            }
            result.add(new DebtRow(customers.get(id), debt, offset, totalPaid,
                    paid.containsKey(id) ? (LocalDateTime) paid.get(id)[2] : null, lines));
        });
        return result;
    }
}
