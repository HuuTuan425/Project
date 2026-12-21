package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.NhomThuChi;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.model.ThuChi;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.repository.ThuChiRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;

/** Sổ thu chi ngoài bán hàng. Quản lý ghi được mọi khoản; thu ngân chỉ ghi khoản lấy từ két ca của mình. */
@Service
public class ThuChiService {
    public static final List<PaymentMethod> PAYMENT_METHODS = List.of(PaymentMethod.TIEN_MAT, PaymentMethod.CHUYEN_KHOAN);
    private static final double MAX_AMOUNT = 100_000_000_000d;

    private final ThuChiRepository repository;
    private final AppUserRepository appUserRepository;
    private final CaThuNganService caThuNganService;

    public ThuChiService(ThuChiRepository repository, AppUserRepository appUserRepository,
                         CaThuNganService caThuNganService) {
        this.repository = repository;
        this.appUserRepository = appUserRepository;
        this.caThuNganService = caThuNganService;
    }

    public record CategoryTotal(NhomThuChi category, double amount) {
    }

    /** income và expense chỉ gồm khoản tính vào lợi nhuận; transfers là rút và thêm tiền két. */
    public record Summary(List<CategoryTotal> categories, double income, double expense,
                          List<CategoryTotal> transfers) {
        public double net() {
            return income - expense;
        }
    }

    public static boolean seesAll(SessionUser user) {
        return user.isAdmin() || user.isManager();
    }

    @Transactional(readOnly = true)
    public Page<ThuChi> search(LocalDate from, LocalDate to, SessionUser user, int page, int size) {
        return repository.search(from, to, seesAll(user) ? null : user.id(), PageRequest.of(Math.max(0, page), size));
    }

    /** user = null: toàn siêu thị. */
    @Transactional(readOnly = true)
    public Summary summarize(LocalDate from, LocalDate to, SessionUser user) {
        List<CategoryTotal> totals = repository
                .sumByCategory(from, to, user == null || seesAll(user) ? null : user.id()).stream()
                .map(row -> new CategoryTotal((NhomThuChi) row[0], ((Number) row[1]).doubleValue()))
                .sorted(Comparator.comparingDouble(CategoryTotal::amount).reversed())
                .toList();
        List<CategoryTotal> counted = totals.stream().filter(row -> row.category().isAffectsProfit()).toList();
        return new Summary(counted,
                counted.stream().filter(row -> row.category().isIncome()).mapToDouble(CategoryTotal::amount).sum(),
                counted.stream().filter(row -> !row.category().isIncome()).mapToDouble(CategoryTotal::amount).sum(),
                totals.stream().filter(row -> !row.category().isAffectsProfit()).toList());
    }

    @Transactional
    public ThuChi create(NhomThuChi category, Double amount, LocalDate date, PaymentMethod method, boolean fromTill,
                         String note, SessionUser user) {
        if (category == null) {
            throw new IllegalArgumentException("Hãy chọn khoản thu hoặc chi.");
        }
        if (amount == null || !Double.isFinite(amount) || Math.round(amount) < 1) {
            throw new IllegalArgumentException("Nhập số tiền lớn hơn 0.");
        }
        if (amount > MAX_AMOUNT) {
            throw new IllegalArgumentException("Số tiền quá lớn, hãy kiểm tra lại.");
        }
        String text = note == null ? "" : note.trim();
        if (text.length() > 500) {
            throw new IllegalArgumentException("Ghi chú tối đa 500 ký tự.");
        }
        boolean manager = seesAll(user);
        if (!manager && !category.isAllowedAtTill()) {
            throw new IllegalArgumentException("Khoản \"" + category.getDisplayName() + "\" do quản lý ghi.");
        }
        if ((category == NhomThuChi.CHI_KHAC || category == NhomThuChi.THU_KHAC) && text.isEmpty()) {
            throw new IllegalArgumentException("Hãy ghi rõ đây là khoản gì ở ô Ghi chú.");
        }
        boolean till = fromTill || !manager || !category.isAffectsProfit();
        LocalDate today = LocalDate.now();
        ThuChi entry = new ThuChi();
        if (till) {
            var shift = caThuNganService.openShift(user.id()).orElseThrow(() -> new IllegalArgumentException(
                    "Bạn chưa mở ca. Hãy mở ca trước khi lấy tiền từ két hoặc thêm tiền vào két."));
            double available = caThuNganService.summarize(shift, LocalDateTime.now()).expectedCash();
            if (!category.isIncome() && Math.round(amount) > available) {
                throw new IllegalArgumentException("Két chỉ còn " + AuditService.vnd(Math.max(0, available))
                        + ", không đủ để chi " + AuditService.vnd(amount) + ".");
            }
            entry.setMethod(PaymentMethod.TIEN_MAT);
            entry.setDate(today);
        } else {
            if (method == null || !PAYMENT_METHODS.contains(method)) {
                throw new IllegalArgumentException("Hãy chọn tiền mặt hay chuyển khoản.");
            }
            if (date == null || date.isAfter(today) || date.getYear() < 2000) {
                throw new IllegalArgumentException("Ngày không hợp lệ. Chỉ ghi khoản đã thu hoặc đã chi.");
            }
            entry.setMethod(method);
            entry.setDate(date);
        }
        entry.setCategory(category);
        entry.setAmount((double) Math.round(amount));
        entry.setFromTill(till);
        entry.setNote(text.isEmpty() ? null : text);
        entry.setCreatedAt(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        entry.setCreatedBy(appUserRepository.findById(user.id())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản đăng nhập.")));
        return repository.save(entry);
    }

    /** Khoản chi lương đã ghi từ bảng lương của tháng này, bỏ qua khoản đã hủy. */
    @Transactional(readOnly = true)
    public java.util.Optional<ThuChi> payrollEntry(YearMonth month) {
        return repository.findPayroll(month.toString()).filter(entry -> !entry.isVoided());
    }

    /** Ghi tổng lương của một tháng vào sổ. Mỗi tháng một lần; hủy khoản cũ trong sổ thì ghi lại được. */
    @Transactional
    public ThuChi recordPayroll(YearMonth month, double total, long employees, LocalDate date, PaymentMethod method,
                                SessionUser user) {
        if (month.isAfter(YearMonth.now())) {
            throw new IllegalArgumentException("Tháng này chưa tới, chưa có lương để ghi.");
        }
        if (total < 1) {
            throw new IllegalArgumentException("Bảng lương tháng này đang bằng 0, không có gì để ghi.");
        }
        repository.findPayroll(month.toString()).ifPresent(existing -> {
            if (!existing.isVoided()) {
                throw new IllegalArgumentException("Lương tháng này đã ghi vào sổ rồi.");
            }
            // Khoản cũ bị hủy bằng phiên bản phần mềm chưa biết tháng lương: nhường chỗ cho khoản mới.
            existing.setPayrollMonth(null);
            repository.flush();
        });
        ThuChi entry = create(NhomThuChi.LUONG, total, date, method, false, "Lương tháng " + month.getMonthValue()
                + "/" + month.getYear() + " (" + employees + " nhân viên), ghi từ bảng lương", user);
        entry.setPayrollMonth(month.toString());
        repository.flush();
        return entry;
    }

    /** Quản lý hủy được mọi khoản; thu ngân chỉ hủy khoản mình ghi trong ca đang mở. */
    @Transactional
    public ThuChi voidEntry(Long id, String reason, SessionUser user) {
        ThuChi entry = repository.findById(id)
                .filter(item -> seesAll(user) || item.getCreatedBy().getId().equals(user.id()))
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy khoản thu chi."));
        if (entry.isVoided()) {
            throw new IllegalArgumentException("Khoản này đã hủy trước đó.");
        }
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty() || text.length() > 500) {
            throw new IllegalArgumentException("Nhập lý do hủy (tối đa 500 ký tự).");
        }
        if (!seesAll(user) && caThuNganService.openShift(user.id())
                .filter(shift -> !entry.getCreatedAt().isBefore(shift.getOpenedAt())).isEmpty()) {
            throw new IllegalArgumentException("Ca này đã chốt. Hãy nhờ quản lý hủy khoản này.");
        }
        entry.setVoidedAt(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        entry.setVoidedBy(appUserRepository.findById(user.id())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản đăng nhập.")));
        entry.setVoidReason(text);
        entry.setPayrollMonth(null);
        return entry;
    }
}
