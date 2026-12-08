package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.model.CaThuNgan;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.repository.CaThuNganRepository;
import com.vuhuutuan.Project.repository.HoaDonRepository;
import com.vuhuutuan.Project.repository.TraHangRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Chốt ca thu ngân. Tiền mặt dự kiến trong két = tiền đầu ca + tiền mặt bán được − tiền mặt hoàn cho khách trả hàng.
 * Hóa đơn đã hủy không được tính (tiền đã trả lại khách khi hủy).
 */
@Service
public class CaThuNganService {
    private final CaThuNganRepository caThuNganRepository;
    private final HoaDonRepository hoaDonRepository;
    private final TraHangRepository traHangRepository;
    private final AppUserRepository appUserRepository;

    public CaThuNganService(
            CaThuNganRepository caThuNganRepository,
            HoaDonRepository hoaDonRepository,
            TraHangRepository traHangRepository,
            AppUserRepository appUserRepository
    ) {
        this.caThuNganRepository = caThuNganRepository;
        this.hoaDonRepository = hoaDonRepository;
        this.traHangRepository = traHangRepository;
        this.appUserRepository = appUserRepository;
    }

    public record MethodRow(PaymentMethod method, long invoiceCount, double amount) {
    }

    public record ShiftSummary(
            CaThuNgan shift,
            LocalDateTime until,
            long invoiceCount,
            double revenue,
            List<MethodRow> methods,
            double cashSales,
            double nonCashSales,
            long returnCount,
            double cashRefunds,
            double nonCashRefunds,
            double expectedCash
    ) {
    }

    @Transactional(readOnly = true)
    public Optional<CaThuNgan> openShift(Long cashierId) {
        return cashierId == null ? Optional.empty()
                : caThuNganRepository.findFirstByCashierIdAndClosedAtIsNullOrderByOpenedAtDesc(cashierId);
    }

    @Transactional(readOnly = true)
    public Optional<CaThuNgan> lastClosedShift(Long cashierId) {
        return caThuNganRepository.findFirstByCashierIdAndClosedAtIsNotNullOrderByClosedAtDesc(cashierId);
    }

    @Transactional
    public CaThuNgan open(Long cashierId, Double openingCash) {
        if (openingCash == null || !Double.isFinite(openingCash) || openingCash < 0) {
            throw new IllegalArgumentException("Nhập số tiền lẻ có trong két lúc mở ca (0 nếu không có).");
        }
        AppUser cashier = appUserRepository.findById(cashierId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản đăng nhập."));
        if (caThuNganRepository.findFirstLockedByCashierIdAndClosedAtIsNullOrderByOpenedAtDesc(cashierId).isPresent()) {
            throw new IllegalStateException("Bạn đang có một ca chưa chốt. Hãy chốt ca đó trước khi mở ca mới.");
        }
        CaThuNgan shift = new CaThuNgan();
        shift.setCashier(cashier);
        shift.setOpenedAt(LocalDateTime.now());
        shift.setOpeningCash((double) Math.round(openingCash));
        return caThuNganRepository.save(shift);
    }

    @Transactional
    public CaThuNgan close(Long cashierId, Double countedCash, String note) {
        if (countedCash == null || !Double.isFinite(countedCash) || countedCash < 0) {
            throw new IllegalArgumentException("Nhập số tiền mặt đếm được trong két.");
        }
        String normalizedNote = note == null ? "" : note.trim();
        if (normalizedNote.length() > 500) {
            throw new IllegalArgumentException("Ghi chú tối đa 500 ký tự.");
        }
        CaThuNgan shift = caThuNganRepository.findFirstLockedByCashierIdAndClosedAtIsNullOrderByOpenedAtDesc(cashierId)
                .orElseThrow(() -> new IllegalStateException("Bạn chưa mở ca nào để chốt."));
        LocalDateTime now = LocalDateTime.now();
        ShiftSummary summary = summarize(shift, now);
        double counted = Math.round(countedCash);
        double difference = counted - summary.expectedCash();
        if (Math.abs(difference) >= 1 && normalizedNote.isEmpty()) {
            throw new IllegalArgumentException("Tiền đếm được lệch so với hệ thống. Hãy ghi chú lý do chênh lệch.");
        }
        shift.setClosedAt(now);
        shift.setInvoiceCount((int) summary.invoiceCount());
        shift.setRevenue(summary.revenue());
        shift.setCashSales(summary.cashSales());
        shift.setNonCashSales(summary.nonCashSales());
        shift.setReturnCount((int) summary.returnCount());
        shift.setCashRefunds(summary.cashRefunds());
        shift.setExpectedCash(summary.expectedCash());
        shift.setCountedCash(counted);
        shift.setDifference(difference);
        shift.setNote(normalizedNote.isEmpty() ? null : normalizedNote);
        return shift;
    }

    /** Số liệu của ca từ lúc mở tới thời điểm until (ca đã chốt: tới lúc chốt). */
    @Transactional(readOnly = true)
    public ShiftSummary summarize(CaThuNgan shift, LocalDateTime until) {
        Long cashierId = shift.getCashier().getId();
        LocalDateTime from = shift.getOpenedAt();
        LocalDateTime end = until.plusNanos(1);
        List<MethodRow> methods = new ArrayList<>();
        long invoices = 0;
        double revenue = 0;
        double cash = 0;
        for (Object[] row : hoaDonRepository.sumByCashierAndMethod(cashierId, from, end)) {
            PaymentMethod method = row[0] == null ? PaymentMethod.TIEN_MAT : (PaymentMethod) row[0];
            long count = ((Number) row[1]).longValue();
            double amount = ((Number) row[2]).doubleValue();
            methods.add(new MethodRow(method, count, amount));
            invoices += count;
            revenue += amount;
            if (method == PaymentMethod.TIEN_MAT) {
                cash += amount;
            }
        }
        methods.sort((a, b) -> a.method().compareTo(b.method()));
        long returns = traHangRepository.countByUserBetween(cashierId, from, end);
        double cashRefunds = traHangRepository.sumRefundsByUserAndMethod(cashierId, PaymentMethod.TIEN_MAT, from, end);
        double allRefunds = 0;
        for (PaymentMethod method : PaymentMethod.values()) {
            allRefunds += traHangRepository.sumRefundsByUserAndMethod(cashierId, method, from, end);
        }
        double opening = shift.getOpeningCash() == null ? 0 : shift.getOpeningCash();
        return new ShiftSummary(shift, until, invoices, revenue, methods, cash, revenue - cash, returns,
                cashRefunds, allRefunds - cashRefunds, opening + cash - cashRefunds);
    }

    @Transactional(readOnly = true)
    public Page<CaThuNgan> history(Long onlyCashierId, Pageable pageable) {
        Page<CaThuNgan> page = onlyCashierId == null
                ? caThuNganRepository.findAllByOrderByOpenedAtDesc(pageable)
                : caThuNganRepository.findByCashierIdOrderByOpenedAtDesc(onlyCashierId, pageable);
        page.forEach(shift -> shift.getCashier().getFullName());
        return page;
    }
}
