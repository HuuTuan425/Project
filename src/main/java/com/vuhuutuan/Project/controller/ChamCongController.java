package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.model.Attendance;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.model.WorkSchedule;
import com.vuhuutuan.Project.repository.AttendanceRepository;
import com.vuhuutuan.Project.repository.WorkScheduleRepository;
import com.vuhuutuan.Project.service.NhanSuService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;

/** Chấm công cá nhân: mọi nhân viên tự bấm Vào ca / Ra ca và xem công của mình. */
@Controller
@RequestMapping("/cham-cong")
public class ChamCongController {
    private final NhanSuService nhanSuService;
    private final AttendanceRepository attendanceRepository;
    private final WorkScheduleRepository workScheduleRepository;

    public ChamCongController(
            NhanSuService nhanSuService,
            AttendanceRepository attendanceRepository,
            WorkScheduleRepository workScheduleRepository
    ) {
        this.nhanSuService = nhanSuService;
        this.attendanceRepository = attendanceRepository;
        this.workScheduleRepository = workScheduleRepository;
    }

    @GetMapping
    public String trang(HttpSession session, Model model) {
        Long accountId = currentUserId(session);
        LocalDate today = LocalDate.now();
        YearMonth month = YearMonth.from(today);
        List<WorkSchedule> todayShifts = workScheduleRepository.findByAccountIdAndWorkDate(accountId, today).stream()
                .sorted(Comparator.comparing(schedule -> schedule.getShift().getStartTime()))
                .toList();
        List<WorkSchedule> upcoming = workScheduleRepository
                .findByAccountIdAndWorkDateBetweenOrderByWorkDateAsc(accountId, today.plusDays(1), today.plusDays(7));
        List<Attendance> entries = attendanceRepository.findByAccountIdAndWorkDateBetweenOrderByCheckInDesc(
                accountId, month.atDay(1), month.atEndOfMonth());
        model.addAttribute("openAttendance", nhanSuService.openAttendance(accountId).orElse(null));
        model.addAttribute("todayShifts", todayShifts);
        model.addAttribute("upcoming", upcoming);
        model.addAttribute("entries", entries);
        model.addAttribute("summary", nhanSuService.workSummaries(month).get(accountId));
        model.addAttribute("todayLabel", today.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        model.addAttribute("monthLabel", "Tháng " + month.getMonthValue() + "/" + month.getYear());
        return "chamcong";
    }

    @PostMapping("/vao")
    public String vaoCa(HttpSession session, RedirectAttributes redirectAttributes) {
        try {
            Attendance attendance = nhanSuService.checkIn(currentUserId(session));
            redirectAttributes.addFlashAttribute("successMessage",
                    "Đã vào ca lúc " + attendance.getCheckIn().toLocalTime() + ". Chúc bạn làm việc vui vẻ!");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/cham-cong";
    }

    @PostMapping("/ra")
    public String raCa(HttpSession session, RedirectAttributes redirectAttributes) {
        try {
            Attendance attendance = nhanSuService.checkOut(currentUserId(session));
            redirectAttributes.addFlashAttribute("successMessage", "Đã ra ca lúc " + attendance.getCheckOut().toLocalTime()
                    + ". Ca này bạn làm " + String.valueOf(attendance.getHours()).replace('.', ',') + " giờ.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/cham-cong";
    }

    private static Long currentUserId(HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        return user.id();
    }
}
