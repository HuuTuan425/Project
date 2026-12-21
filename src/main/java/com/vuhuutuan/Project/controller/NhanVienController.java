package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.AccountRole;
import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.model.Attendance;
import com.vuhuutuan.Project.model.SalaryType;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.model.WorkSchedule;
import com.vuhuutuan.Project.model.WorkShift;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.repository.AttendanceRepository;
import com.vuhuutuan.Project.repository.WorkScheduleRepository;
import com.vuhuutuan.Project.repository.WorkShiftRepository;
import com.vuhuutuan.Project.service.NhanSuService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Nhân viên: danh sách, lịch làm việc, bảng chấm công, bảng lương, hoa hồng, thiết lập. */
@Controller
@RequestMapping("/nhan-vien")
public class NhanVienController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.AuditService auditService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.ThuChiService thuChiService;

    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.AnhNhanVienService anhNhanVienService;

    private static final String[] WEEKDAY_LABELS = {"Thứ 2", "Thứ 3", "Thứ 4", "Thứ 5", "Thứ 6", "Thứ 7", "Chủ nhật"};

    private final NhanSuService nhanSuService;
    private final WorkShiftRepository workShiftRepository;
    private final WorkScheduleRepository workScheduleRepository;
    private final AttendanceRepository attendanceRepository;
    private final AppUserRepository appUserRepository;

    public NhanVienController(
            NhanSuService nhanSuService,
            WorkShiftRepository workShiftRepository,
            WorkScheduleRepository workScheduleRepository,
            AttendanceRepository attendanceRepository,
            AppUserRepository appUserRepository
    ) {
        this.nhanSuService = nhanSuService;
        this.workShiftRepository = workShiftRepository;
        this.workScheduleRepository = workScheduleRepository;
        this.attendanceRepository = attendanceRepository;
        this.appUserRepository = appUserRepository;
    }

    // ===== Danh sách nhân viên =====
    @GetMapping
    public String danhSach(Model model) {
        YearMonth month = YearMonth.now();
        model.addAttribute("employees", nhanSuService.employees());
        model.addAttribute("settings", nhanSuService.salarySettings());
        model.addAttribute("work", nhanSuService.workSummaries(month));
        model.addAttribute("month", month);
        model.addAttribute("anhNhanVien", anhNhanVienService.urls());
        return "nhanvien/danhsach";
    }

    // ===== Ảnh nhân viên =====
    @GetMapping("/{id:\\d+}/anh")
    public ResponseEntity<byte[]> anh(@PathVariable Long id) {
        return anhNhanVienService.find(id)
                .map(image -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate())
                        .body(image.getData()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/{id:\\d+}/anh")
    public String luuAnh(@PathVariable Long id, @RequestParam(name = "anh", required = false) MultipartFile file,
                         @RequestParam(defaultValue = "false") boolean xoa, HttpSession session,
                         RedirectAttributes redirectAttributes) {
        try {
            AppUser employee = appUserRepository.findById(id).filter(user -> !user.isDeleted())
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhân viên."));
            SessionUser current = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
            if (employee.getRole() == AccountRole.ADMIN && !current.isAdmin()) {
                throw new IllegalArgumentException("Chỉ quản trị viên đổi được ảnh của quản trị viên.");
            }
            String name = employee.getFullName() == null || employee.getFullName().isBlank()
                    ? employee.getUsername() : employee.getFullName();
            if (xoa) {
                anhNhanVienService.delete(id);
            } else {
                if (file == null || file.isEmpty()) {
                    throw new IllegalArgumentException("Hãy chọn ảnh trước khi lưu.");
                }
                anhNhanVienService.save(id, file.getBytes());
            }
            auditService.log(xoa ? "Xóa ảnh nhân viên" : "Đổi ảnh nhân viên", name, null);
            redirectAttributes.addFlashAttribute("successMessage",
                    (xoa ? "Đã xóa ảnh của " : "Đã lưu ảnh của ") + name + ".");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        } catch (java.io.IOException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không nhận được ảnh. Hãy chọn lại ảnh.");
        }
        return "redirect:/nhan-vien";
    }

    // ===== Thiết lập: lương, hoa hồng, ca làm việc =====
    @GetMapping("/thiet-lap")
    public String thietLap(Model model) {
        model.addAttribute("employees", nhanSuService.employees());
        model.addAttribute("settings", nhanSuService.salarySettings());
        model.addAttribute("salaryTypes", SalaryType.values());
        model.addAttribute("shifts", workShiftRepository.findAllByOrderByStartTimeAscIdAsc());
        model.addAttribute("standardDays", NhanSuService.STANDARD_WORK_DAYS);
        return "nhanvien/thietlap";
    }

    @PostMapping("/thiet-lap")
    public String luuThietLap(@RequestParam Map<String, String> params, RedirectAttributes redirectAttributes) {
        int saved = 0;
        try {
            // Kiểm tra hết các dòng trước, chỉ lưu khi tất cả hợp lệ
            List<Object[]> rows = new ArrayList<>();
            for (AppUser employee : nhanSuService.employees()) {
                Long id = employee.getId();
                if (!params.containsKey("muc_" + id)) {
                    continue;
                }
                SalaryType type = "THEO_THANG".equals(params.get("loai_" + id)) ? SalaryType.THEO_THANG : SalaryType.THEO_GIO;
                Double amount = parseNumber(params.get("muc_" + id));
                Double rate = parseNumber(params.get("hh_" + id));
                String name = employee.getFullName() != null && !employee.getFullName().isBlank()
                        ? employee.getFullName() : employee.getUsername();
                if (amount < 0 || !Double.isFinite(amount)) {
                    throw new IllegalArgumentException("Mức lương của " + name + " không hợp lệ.");
                }
                if (rate < 0 || rate > 100 || !Double.isFinite(rate)) {
                    throw new IllegalArgumentException("Tỷ lệ hoa hồng của " + name + " phải từ 0 đến 100%.");
                }
                rows.add(new Object[]{id, type, amount, rate});
            }
            for (Object[] row : rows) {
                nhanSuService.saveSalary((Long) row[0], (SalaryType) row[1], (Double) row[2], (Double) row[3]);
                saved++;
            }
        } catch (NumberFormatException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", "Mức lương và tỷ lệ hoa hồng phải là số.");
            return "redirect:/nhan-vien/thiet-lap";
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/nhan-vien/thiet-lap";
        }
        auditService.log("Thiết lập lương", saved + " nhân viên", null);
        redirectAttributes.addFlashAttribute("successMessage", "Đã lưu thiết lập lương cho " + saved + " nhân viên.");
        return "redirect:/nhan-vien/thiet-lap";
    }

    @PostMapping("/ca")
    public String themCa(
            @RequestParam(defaultValue = "") String tenCa,
            @RequestParam(defaultValue = "") String batDau,
            @RequestParam(defaultValue = "") String ketThuc,
            RedirectAttributes redirectAttributes
    ) {
        try {
            if (tenCa.isBlank() || tenCa.trim().length() > 50) {
                throw new IllegalArgumentException("Tên ca không được để trống và tối đa 50 ký tự.");
            }
            WorkShift shift = new WorkShift();
            shift.setName(tenCa.trim());
            shift.setStartTime(LocalTime.parse(batDau));
            shift.setEndTime(LocalTime.parse(ketThuc));
            if (shift.getStartTime().equals(shift.getEndTime())) {
                throw new IllegalArgumentException("Giờ kết thúc phải khác giờ bắt đầu.");
            }
            workShiftRepository.save(shift);
            redirectAttributes.addFlashAttribute("successMessage", "Đã thêm " + shift.getLabel() + ".");
        } catch (DateTimeParseException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", "Vui lòng nhập giờ bắt đầu và giờ kết thúc của ca.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/nhan-vien/thiet-lap";
    }

    @PostMapping("/ca/{id}/xoa")
    public String xoaCa(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        WorkShift shift = workShiftRepository.findById(id).orElse(null);
        if (shift == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy ca làm việc.");
        } else if (workScheduleRepository.existsByShift(shift)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Ca \"" + shift.getName() + "\" đã được xếp lịch nên không xóa được.");
        } else {
            workShiftRepository.delete(shift);
            redirectAttributes.addFlashAttribute("successMessage", "Đã xóa ca \"" + shift.getName() + "\".");
        }
        return "redirect:/nhan-vien/thiet-lap";
    }

    // ===== Lịch làm việc theo tuần =====
    public record WeekDay(LocalDate date, String label, boolean today) {
    }

    @GetMapping("/lich-lam-viec")
    public String lichLamViec(@RequestParam(name = "tuan", required = false) String week, Model model) {
        LocalDate monday = mondayOf(week);
        LocalDate sunday = monday.plusDays(6);
        List<WeekDay> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate date = monday.plusDays(i);
            days.add(new WeekDay(date, WEEKDAY_LABELS[i], date.equals(LocalDate.now())));
        }
        Set<String> assigned = new HashSet<>();
        for (WorkSchedule schedule : workScheduleRepository.findByWorkDateBetween(monday, sunday)) {
            assigned.add(slotKey(schedule.getAccountId(), schedule.getWorkDate(), schedule.getShift().getId()));
        }
        model.addAttribute("employees", nhanSuService.employees());
        model.addAttribute("shifts", workShiftRepository.findAllByOrderByStartTimeAscIdAsc());
        model.addAttribute("days", days);
        model.addAttribute("assigned", assigned);
        model.addAttribute("monday", monday);
        model.addAttribute("sunday", sunday);
        model.addAttribute("previousWeek", monday.minusWeeks(1));
        model.addAttribute("nextWeek", monday.plusWeeks(1));
        return "nhanvien/lichlamviec";
    }

    @PostMapping("/lich-lam-viec")
    @Transactional
    public String luuLichLamViec(
            @RequestParam(name = "tuan") String week,
            @RequestParam(name = "slot", required = false) List<String> slots,
            RedirectAttributes redirectAttributes
    ) {
        LocalDate monday = mondayOf(week);
        LocalDate sunday = monday.plusDays(6);
        Map<Long, WorkShift> shifts = new java.util.HashMap<>();
        workShiftRepository.findAll().forEach(shift -> shifts.put(shift.getId(), shift));
        Set<Long> employeeIds = new HashSet<>();
        nhanSuService.employees().forEach(employee -> employeeIds.add(employee.getId()));

        workScheduleRepository.deleteByWorkDateBetween(monday, sunday);
        int count = 0;
        Set<String> seen = new HashSet<>();
        for (String slot : slots == null ? List.<String>of() : slots) {
            // slot = <mã nhân viên>_<ngày yyyy-MM-dd>_<mã ca>
            String[] parts = slot.split("_");
            if (parts.length != 3 || !seen.add(slot)) {
                continue;
            }
            try {
                Long accountId = Long.valueOf(parts[0]);
                LocalDate date = LocalDate.parse(parts[1]);
                WorkShift shift = shifts.get(Long.valueOf(parts[2]));
                if (shift == null || !employeeIds.contains(accountId) || date.isBefore(monday) || date.isAfter(sunday)) {
                    continue;
                }
                WorkSchedule schedule = new WorkSchedule();
                schedule.setAccountId(accountId);
                schedule.setWorkDate(date);
                schedule.setShift(shift);
                workScheduleRepository.save(schedule);
                count++;
            } catch (NumberFormatException | DateTimeParseException ignored) {
                // Bỏ qua ô không hợp lệ
            }
        }
        redirectAttributes.addFlashAttribute("successMessage", "Đã lưu lịch làm việc tuần này (" + count + " ca).");
        return "redirect:/nhan-vien/lich-lam-viec?tuan=" + monday;
    }

    // ===== Bảng chấm công =====
    @GetMapping("/cham-cong")
    public String bangChamCong(@RequestParam(name = "thang", required = false) String monthText, Model model) {
        YearMonth month = parseMonth(monthText);
        List<Integer> days = new ArrayList<>();
        for (int day = 1; day <= month.lengthOfMonth(); day++) {
            days.add(day);
        }
        model.addAttribute("employees", nhanSuService.employees());
        model.addAttribute("work", nhanSuService.workSummaries(month));
        model.addAttribute("days", days);
        model.addAttribute("weekendDays", NhanSuService.weekendDays(month));
        addMonthNavigation(model, month);
        return "nhanvien/bangchamcong";
    }

    @GetMapping("/cham-cong/{accountId}")
    public String chamCongNhanVien(
            @PathVariable Long accountId,
            @RequestParam(name = "thang", required = false) String monthText,
            @RequestParam(name = "sua", required = false) Long editingId,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        AppUser employee = appUserRepository.findById(accountId).orElse(null);
        if (employee == null || employee.isDeleted()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy nhân viên.");
            return "redirect:/nhan-vien/cham-cong";
        }
        YearMonth month = parseMonth(monthText);
        List<Attendance> entries = attendanceRepository.findByAccountIdAndWorkDateBetweenOrderByCheckInDesc(
                accountId, month.atDay(1), month.atEndOfMonth());
        model.addAttribute("employee", employee);
        model.addAttribute("entries", entries);
        model.addAttribute("summary", nhanSuService.workSummaries(month).get(accountId));
        model.addAttribute("editing", editingId == null ? null
                : entries.stream().filter(entry -> entry.getId().equals(editingId)).findFirst().orElse(null));
        addMonthNavigation(model, month);
        return "nhanvien/chamcongchitiet";
    }

    @PostMapping("/cham-cong/luu")
    public String luuChamCong(
            @RequestParam Long accountId,
            @RequestParam(required = false) Long id,
            @RequestParam(defaultValue = "") String gioVao,
            @RequestParam(defaultValue = "") String gioRa,
            @RequestParam(required = false) String ghiChu,
            RedirectAttributes redirectAttributes
    ) {
        String back = "redirect:/nhan-vien/cham-cong/" + accountId;
        try {
            LocalDateTime checkIn = gioVao.isBlank() ? null : LocalDateTime.parse(gioVao);
            LocalDateTime checkOut = gioRa.isBlank() ? null : LocalDateTime.parse(gioRa);
            Attendance saved = nhanSuService.saveAttendance(id, accountId, checkIn, checkOut, ghiChu);
            redirectAttributes.addFlashAttribute("successMessage", id == null ? "Đã thêm lần chấm công." : "Đã cập nhật chấm công.");
            return back + "?thang=" + YearMonth.from(saved.getWorkDate());
        } catch (DateTimeParseException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", "Giờ vào / giờ ra không hợp lệ.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return back;
    }

    @PostMapping("/cham-cong/{id}/xoa")
    public String xoaChamCong(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        Attendance attendance = attendanceRepository.findById(id).orElse(null);
        if (attendance == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy lần chấm công.");
            return "redirect:/nhan-vien/cham-cong";
        }
        nhanSuService.deleteAttendance(id);
        redirectAttributes.addFlashAttribute("successMessage", "Đã xóa lần chấm công.");
        return "redirect:/nhan-vien/cham-cong/" + attendance.getAccountId() + "?thang=" + YearMonth.from(attendance.getWorkDate());
    }

    // ===== Bảng lương và bảng hoa hồng =====
    @GetMapping("/bang-luong")
    public String bangLuong(@RequestParam(name = "thang", required = false) String monthText, Model model) {
        YearMonth month = parseMonth(monthText);
        List<NhanSuService.PayrollRow> rows = nhanSuService.payroll(month);
        model.addAttribute("rows", rows);
        model.addAttribute("totalBase", rows.stream().mapToDouble(NhanSuService.PayrollRow::baseSalary).sum());
        model.addAttribute("totalCommission", rows.stream().mapToDouble(NhanSuService.PayrollRow::commission).sum());
        model.addAttribute("totalPay", rows.stream().mapToDouble(NhanSuService.PayrollRow::total).sum());
        model.addAttribute("standardDays", NhanSuService.STANDARD_WORK_DAYS);
        model.addAttribute("payrollEntry", thuChiService.payrollEntry(month).orElse(null));
        model.addAttribute("canRecord", !month.isAfter(YearMonth.now()));
        model.addAttribute("monthOpen", !month.isBefore(YearMonth.now()));
        model.addAttribute("today", java.time.LocalDate.now());
        addMonthNavigation(model, month);
        return "nhanvien/bangluong";
    }

    /** Ghi tổng lương của tháng thành một khoản chi trong Sổ thu chi. Số tiền tính lại ở máy chủ. */
    @PostMapping("/bang-luong/ghi-so")
    public String ghiLuongVaoSo(
            @RequestParam(name = "thang") String monthText,
            @RequestParam(required = false) String ngay,
            @RequestParam(defaultValue = "") String phuongThuc,
            @RequestParam(required = false) Double tongTien,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        YearMonth month = parseMonth(monthText);
        try {
            List<NhanSuService.PayrollRow> rows = nhanSuService.payroll(month);
            double total = rows.stream().mapToDouble(NhanSuService.PayrollRow::total).sum();
            if (tongTien == null || Math.abs(tongTien - total) >= 1) {
                throw new IllegalArgumentException("Bảng lương vừa thay đổi. Hãy xem lại tổng lương rồi bấm lại.");
            }
            java.time.LocalDate date;
            try {
                date = ngay == null || ngay.isBlank() ? null : java.time.LocalDate.parse(ngay);
            } catch (DateTimeParseException exception) {
                date = null;
            }
            var method = com.vuhuutuan.Project.service.ThuChiService.PAYMENT_METHODS.stream()
                    .filter(item -> item.name().equals(phuongThuc)).findFirst().orElse(null);
            var entry = thuChiService.recordPayroll(month, total, rows.stream().filter(row -> row.total() > 0).count(),
                    date, method, (com.vuhuutuan.Project.model.SessionUser) session.getAttribute(
                            com.vuhuutuan.Project.config.SessionAuthInterceptor.SESSION_USER_ATTRIBUTE));
            auditService.log("Ghi thu chi", "TC" + entry.getId(), entry.getNote() + ": "
                    + com.vuhuutuan.Project.service.AuditService.vnd(entry.getAmount())
                    + " (" + entry.getMethod().getDisplayName() + ")");
            redirectAttributes.addFlashAttribute("successMessage", "Đã ghi "
                    + com.vuhuutuan.Project.service.AuditService.vnd(entry.getAmount()) + " tiền lương vào Sổ thu chi.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        } catch (org.springframework.dao.DataIntegrityViolationException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", "Lương tháng này đã ghi vào sổ rồi.");
        }
        return "redirect:/nhan-vien/bang-luong?thang=" + month;
    }

    @GetMapping("/hoa-hong")
    public String hoaHong(@RequestParam(name = "thang", required = false) String monthText, Model model) {
        YearMonth month = parseMonth(monthText);
        List<NhanSuService.CommissionRow> rows = nhanSuService.commissions(month);
        model.addAttribute("rows", rows);
        model.addAttribute("totalRevenue", rows.stream().mapToDouble(NhanSuService.CommissionRow::revenue).sum());
        model.addAttribute("totalCommission", rows.stream().mapToDouble(NhanSuService.CommissionRow::commission).sum());
        addMonthNavigation(model, month);
        return "nhanvien/hoahong";
    }

    private static void addMonthNavigation(Model model, YearMonth month) {
        model.addAttribute("thang", month.toString());
        model.addAttribute("monthLabel", "Tháng " + month.getMonthValue() + "/" + month.getYear());
        model.addAttribute("previousMonth", month.minusMonths(1).toString());
        model.addAttribute("nextMonth", month.plusMonths(1).toString());
    }

    private static YearMonth parseMonth(String text) {
        try {
            return text == null || text.isBlank() ? YearMonth.now() : YearMonth.parse(text);
        } catch (DateTimeParseException exception) {
            return YearMonth.now();
        }
    }

    private static LocalDate mondayOf(String text) {
        LocalDate date;
        try {
            date = text == null || text.isBlank() ? LocalDate.now() : LocalDate.parse(text);
        } catch (DateTimeParseException exception) {
            date = LocalDate.now();
        }
        return date.with(DayOfWeek.MONDAY);
    }

    public static String slotKey(Long accountId, LocalDate date, Long shiftId) {
        return accountId + "_" + date + "_" + shiftId;
    }

    private static Double parseNumber(String text) {
        if (text == null || text.isBlank()) {
            return 0.0;
        }
        return Double.valueOf(text.trim());
    }
}
