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
 * Chốt ca thu ngân. Tiền mặt dự kiến trong két = tiền đầu ca + tiền mặt bán được − tiền mặt hoàn cho khách trả hàng
 * + tiền mặt khách trả nợ + tiền thêm vào két − tiền chi từ két.

 * Hóa đơn đã hủy không được tính (tiền đã trả lại khách khi hủy).
 */
@Service
public class CaThuNganService {
    private final CaThuNganRepository caThuNganRepository;
    private final HoaDonRepository hoaDonRepository;
    private final TraHangRepository traHangRepository;
    private final AppUserRepository appUserRepository;
    private final com.vuhuutuan.Project.repository.ThuNoKhachRepository thuNoKhachRepository;
    private final com.vuhuutuan.Project.repository.ThuChiRepository thuChiRepository;

    public CaThuNganService(

            CaThuNganRepository caThuNganRepository,
            HoaDonRepository hoaDonRepository,
            TraHangRepository traHangRepository,
            AppUserRepository appUserRepository,
            com.vuhuutuan.Project.repository.ThuNoKhachRepository thuNoKhachRepository,
            com.vuhuutuan.Project.repository.ThuChiRepository thuChiRepository
    ) {
        this.thuNoKhachRepository = thuNoKhachRepository;
        this.thuChiRepository = thuChiRepository;

        this.caThuNganRepository = caThuNganRepository;
        this.hoaDonRepository = hoaDonRepository;
        this.traHangRepository = traHangRepository;
        this.appUserRepository = appUserRepository;
    }

    public record MethodRow(PaymentMethod method, long invoiceCount, double amount) {
    }

    /**
     * debtSales: tiền khách mua nợ trong ca; debtCash, debtNonCash: nợ cũ khách trả trong ca;
     * tillIn, tillOut: tiền thêm vào và chi ra từ két (tiền điện, rút bớt tiền...).
     */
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
            long debtSaleCount,
            double debtSales,
            double debtCash,
            double debtNonCash,
            double tillIn,
            double tillOut,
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
        shift.setOpenedAt(LocalDateTime.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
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
        double debtSales = 0;
        long debtSaleCount = 0;
        // Hóa đơn trả nhiều cách được tách ra: phần chuyển khoản cộng vào dòng Chuyển khoản, phần nợ để riêng.
        java.util.Map<PaymentMethod, double[]> byMethod = new java.util.EnumMap<>(PaymentMethod.class);
        for (Object[] row : hoaDonRepository.sumByCashierAndMethod(cashierId, from, end)) {
            PaymentMethod method = row[0] == null ? PaymentMethod.TIEN_MAT : (PaymentMethod) row[0];
            long count = ((Number) row[1]).longValue();
            double amount = ((Number) row[2]).doubleValue();
            double transfer = ((Number) row[3]).doubleValue();
            double debt = ((Number) row[5]).doubleValue();
            double own = amount - transfer - debt;
            addTo(byMethod, method, count - ((Number) row[7]).longValue(), own);
            addTo(byMethod, PaymentMethod.CHUYEN_KHOAN, ((Number) row[4]).longValue(), transfer);
            invoices += count;
            revenue += amount;
            debtSales += debt;
            debtSaleCount += ((Number) row[6]).longValue();
            if (method == PaymentMethod.TIEN_MAT) {
                cash += own;
            }
        }
        byMethod.forEach((method, sums) -> methods.add(new MethodRow(method, (long) sums[0], sums[1])));
        double debtCash = 0;
        double debtNonCash = 0;
        for (Object[] row : thuNoKhachRepository.sumByUserAndMethod(cashierId, from, end)) {
            double amount = ((Number) row[1]).doubleValue();
            if (row[0] == PaymentMethod.TIEN_MAT) {
                debtCash += amount;
            } else {
                debtNonCash += amount;
            }
        }
        double tillIn = 0;
        double tillOut = 0;
        for (Object[] row : thuChiRepository.sumTillByCategory(cashierId, from, end)) {
            double amount = ((Number) row[1]).doubleValue();
            if (((com.vuhuutuan.Project.model.NhomThuChi) row[0]).isIncome()) {
                tillIn += amount;
            } else {
                tillOut += amount;
            }
        }

        long returns = traHangRepository.countByUserBetween(cashierId, from, end);
        double cashRefunds = traHangRepository.sumRefundsByUserAndMethod(cashierId, PaymentMethod.TIEN_MAT, from, end);
        double allRefunds = 0;
        for (PaymentMethod method : PaymentMethod.values()) {
            allRefunds += traHangRepository.sumRefundsByUserAndMethod(cashierId, method, from, end);
        }
        double opening = shift.getOpeningCash() == null ? 0 : shift.getOpeningCash();
        return new ShiftSummary(shift, until, invoices, revenue, methods, cash, revenue - cash - debtSales, returns,
                cashRefunds, allRefunds - cashRefunds, debtSaleCount, debtSales, debtCash, debtNonCash, tillIn, tillOut,
                opening + cash - cashRefunds + debtCash + tillIn - tillOut);
    }

    private static void addTo(java.util.Map<PaymentMethod, double[]> totals, PaymentMethod method, long count,
                              double amount) {
        if (count > 0) {
            double[] sums = totals.computeIfAbsent(method, ignored -> new double[2]);
            sums[0] += count;
            sums[1] += amount;
        }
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
