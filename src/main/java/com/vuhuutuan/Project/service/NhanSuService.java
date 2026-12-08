package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.AccountRole;
import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.model.Attendance;
import com.vuhuutuan.Project.model.EmployeeSalary;
import com.vuhuutuan.Project.model.SalaryType;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.repository.AttendanceRepository;
import com.vuhuutuan.Project.repository.EmployeeSalaryRepository;
import com.vuhuutuan.Project.repository.HoaDonRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Nhân sự: chấm công, tính lương và hoa hồng. */
@Service
public class NhanSuService {
    /** Số ngày công chuẩn trong tháng, dùng chia lương tháng theo ngày công thực tế. */
    public static final int STANDARD_WORK_DAYS = 26;

    private final AppUserRepository appUserRepository;
    private final EmployeeSalaryRepository employeeSalaryRepository;
    private final AttendanceRepository attendanceRepository;
    private final HoaDonRepository hoaDonRepository;
    private final com.vuhuutuan.Project.repository.TraHangRepository traHangRepository;

    public NhanSuService(
            AppUserRepository appUserRepository,
            EmployeeSalaryRepository employeeSalaryRepository,
            AttendanceRepository attendanceRepository,
            HoaDonRepository hoaDonRepository,
            com.vuhuutuan.Project.repository.TraHangRepository traHangRepository
    ) {
        this.traHangRepository = traHangRepository;
        this.appUserRepository = appUserRepository;
        this.employeeSalaryRepository = employeeSalaryRepository;
        this.attendanceRepository = attendanceRepository;
        this.hoaDonRepository = hoaDonRepository;
    }

    /** Nhân viên: các tài khoản đang dùng (trừ tài khoản không còn phân quyền). */
    public List<AppUser> employees() {
        return appUserRepository.findAllByDeletedAtIsNullOrderByUsernameAsc().stream()
                .filter(account -> account.getRole() != AccountRole.KHAC)
                .toList();
    }

    public Map<Long, EmployeeSalary> salarySettings() {
        Map<Long, EmployeeSalary> result = new HashMap<>();
        employeeSalaryRepository.findAll().forEach(setting -> result.put(setting.getAccountId(), setting));
        return result;
    }

    public EmployeeSalary salaryOf(Map<Long, EmployeeSalary> settings, Long accountId) {
        EmployeeSalary setting = settings.get(accountId);
        if (setting == null) {
            setting = new EmployeeSalary();
            setting.setAccountId(accountId);
        }
        return setting;
    }

    @Transactional
    public void saveSalary(Long accountId, SalaryType type, Double amount, Double commissionRate) {
        if (amount == null || amount < 0 || !Double.isFinite(amount)) {
            throw new IllegalArgumentException("Mức lương không hợp lệ.");
        }
        if (commissionRate == null || commissionRate < 0 || commissionRate > 100 || !Double.isFinite(commissionRate)) {
            throw new IllegalArgumentException("Tỷ lệ hoa hồng phải từ 0 đến 100%.");
        }
        EmployeeSalary setting = employeeSalaryRepository.findById(accountId).orElseGet(() -> {
            EmployeeSalary created = new EmployeeSalary();
            created.setAccountId(accountId);
            return created;
        });
        setting.setSalaryType(type == null ? SalaryType.THEO_GIO : type);
        setting.setSalaryAmount(amount);
        setting.setCommissionRate(commissionRate);
        employeeSalaryRepository.save(setting);
    }

    // ===== Chấm công =====

    public Optional<Attendance> openAttendance(Long accountId) {
        return attendanceRepository.findFirstByAccountIdAndCheckOutIsNullOrderByCheckInDesc(accountId);
    }

    @Transactional
    public Attendance checkIn(Long accountId) {
        if (openAttendance(accountId).isPresent()) {
            throw new IllegalArgumentException("Bạn đang trong ca làm việc, hãy bấm Ra ca trước khi vào ca mới.");
        }
        LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
        Attendance attendance = new Attendance();
        attendance.setAccountId(accountId);
        attendance.setWorkDate(now.toLocalDate());
        attendance.setCheckIn(now);
        return attendanceRepository.save(attendance);
    }

    @Transactional
    public Attendance checkOut(Long accountId) {
        Attendance attendance = openAttendance(accountId)
                .orElseThrow(() -> new IllegalArgumentException("Bạn chưa vào ca nên chưa thể ra ca."));
        LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
        attendance.setCheckOut(now.isAfter(attendance.getCheckIn()) ? now : attendance.getCheckIn().plusMinutes(1));
        return attendanceRepository.save(attendance);
    }

    /** Quản lý thêm hoặc sửa một lần chấm công (khi nhân viên quên chấm). */
    @Transactional
    public Attendance saveAttendance(Long id, Long accountId, LocalDateTime checkIn, LocalDateTime checkOut, String note) {
        if (checkIn == null) {
            throw new IllegalArgumentException("Vui lòng nhập giờ vào.");
        }
        if (checkOut != null && !checkOut.isAfter(checkIn)) {
            throw new IllegalArgumentException("Giờ ra phải sau giờ vào.");
        }
        if (checkOut != null && checkOut.isAfter(checkIn.plusHours(24))) {
            throw new IllegalArgumentException("Một lần chấm công không được dài quá 24 giờ.");
        }
        appUserRepository.findById(accountId).orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhân viên."));
        Attendance attendance = id == null ? new Attendance() : attendanceRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy lần chấm công."));
        attendance.setAccountId(accountId);
        attendance.setWorkDate(checkIn.toLocalDate());
        attendance.setCheckIn(checkIn.withSecond(0).withNano(0));
        attendance.setCheckOut(checkOut == null ? null : checkOut.withSecond(0).withNano(0));
        attendance.setNote(note == null || note.isBlank() ? null : note.trim());
        return attendanceRepository.save(attendance);
    }

    @Transactional
    public void deleteAttendance(Long id) {
        attendanceRepository.deleteById(id);
    }

    /** Tổng hợp công của từng nhân viên trong tháng. */
    public record WorkSummary(double hours, int days, Map<Integer, Double> hoursByDay) {
    }

    public Map<Long, WorkSummary> workSummaries(YearMonth month) {
        Map<Long, Map<Integer, Double>> byDay = new HashMap<>();
        for (Attendance attendance : attendanceRepository.findByWorkDateBetweenOrderByCheckInAsc(
                month.atDay(1), month.atEndOfMonth())) {
            if (attendance.getCheckOut() == null) {
                continue;
            }
            byDay.computeIfAbsent(attendance.getAccountId(), key -> new HashMap<>())
                    .merge(attendance.getWorkDate().getDayOfMonth(), attendance.getHours(), Double::sum);
        }
        Map<Long, WorkSummary> result = new HashMap<>();
        byDay.forEach((accountId, days) -> {
            double hours = days.values().stream().mapToDouble(Double::doubleValue).sum();
            result.put(accountId, new WorkSummary(Math.round(hours * 100) / 100.0, days.size(), days));
        });
        return result;
    }

    // ===== Lương và hoa hồng =====

    public record CommissionRow(AppUser employee, long invoiceCount, double revenue, double rate, double commission) {
    }

    public record PayrollRow(AppUser employee, EmployeeSalary setting, double hours, int days,
                             double baseSalary, double revenue, double commission, double total) {
    }

    public List<CommissionRow> commissions(YearMonth month) {
        Map<Long, Object[]> revenue = revenueByCashier(month);
        Map<Long, EmployeeSalary> settings = salarySettings();
        return employees().stream()
                .filter(employee -> revenue.containsKey(employee.getId())
                        || salaryOf(settings, employee.getId()).getCommissionRate() > 0)
                .map(employee -> {
                    Object[] row = revenue.get(employee.getId());
                    long count = row == null ? 0 : ((Number) row[1]).longValue();
                    double amount = row == null ? 0 : ((Number) row[2]).doubleValue();
                    double rate = salaryOf(settings, employee.getId()).getCommissionRate();
                    return new CommissionRow(employee, count, amount, rate, roundMoney(amount * rate / 100));
                })
                .sorted((a, b) -> Double.compare(b.revenue(), a.revenue()))
                .toList();
    }

    public List<PayrollRow> payroll(YearMonth month) {
        Map<Long, WorkSummary> work = workSummaries(month);
        Map<Long, Object[]> revenue = revenueByCashier(month);
        Map<Long, EmployeeSalary> settings = salarySettings();
        return employees().stream().map(employee -> {
            EmployeeSalary setting = salaryOf(settings, employee.getId());
            WorkSummary summary = work.getOrDefault(employee.getId(), new WorkSummary(0, 0, Map.of()));
            double base = setting.getSalaryType() == SalaryType.THEO_THANG
                    ? setting.getSalaryAmount() * summary.days() / STANDARD_WORK_DAYS
                    : setting.getSalaryAmount() * summary.hours();
            Object[] row = revenue.get(employee.getId());
            double sales = row == null ? 0 : ((Number) row[2]).doubleValue();
            double commission = roundMoney(sales * setting.getCommissionRate() / 100);
            base = roundMoney(base);
            return new PayrollRow(employee, setting, summary.hours(), summary.days(), base, sales, commission,
                    base + commission);
        }).toList();
    }

    /** Doanh thu bán theo nhân viên trong tháng, đã trừ tiền hoàn của hàng khách trả lại. */
    private Map<Long, Object[]> revenueByCashier(YearMonth month) {
        LocalDateTime from = month.atDay(1).atStartOfDay();
        LocalDateTime until = month.plusMonths(1).atDay(1).atStartOfDay();
        Map<Long, Object[]> result = new HashMap<>();
        for (Object[] row : hoaDonRepository.sumRevenueByCashier(from, until)) {
            result.put((Long) row[0], new Object[]{row[0], row[1], ((Number) row[2]).doubleValue()});
        }
        for (Object[] refund : traHangRepository.sumRefundsBySeller(from, until)) {
            Object[] row = result.computeIfAbsent((Long) refund[0], id -> new Object[]{id, 0L, 0.0});
            row[2] = Math.max(0, ((Number) row[2]).doubleValue() - ((Number) refund[1]).doubleValue());
        }
        return result;
    }

    private static double roundMoney(double amount) {
        return Math.round(amount);
    }

    /** Các ngày trong tháng có người làm (dùng tô màu cuối tuần trên bảng chấm công). */
    public static Set<Integer> weekendDays(YearMonth month) {
        Set<Integer> days = new HashSet<>();
        for (int day = 1; day <= month.lengthOfMonth(); day++) {
            LocalDate date = month.atDay(day);
            if (date.getDayOfWeek().getValue() >= 6) {
                days.add(day);
            }
        }
        return days;
    }
}
