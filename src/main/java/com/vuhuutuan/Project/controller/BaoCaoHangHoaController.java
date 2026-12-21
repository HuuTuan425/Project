package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.repository.DanhMucRepository;
import com.vuhuutuan.Project.service.BaoCaoHangHoaService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.util.Map;

/** Hàng bán chạy, bán chậm: nên nhập thêm món nào, món nào đang đọng vốn. */
@Controller
public class BaoCaoHangHoaController {
    private static final int MAX_ROWS = 100;
    private static final Map<String, BaoCaoHangHoaService.Order> ORDERS = Map.of(
            "so-luong", BaoCaoHangHoaService.Order.SO_LUONG, "doanh-thu", BaoCaoHangHoaService.Order.DOANH_THU,
            "loi-nhuan", BaoCaoHangHoaService.Order.LOI_NHUAN, "ban-cham", BaoCaoHangHoaService.Order.BAN_CHAM);

    private final BaoCaoHangHoaService service;
    private final DanhMucRepository danhMucRepository;

    public BaoCaoHangHoaController(BaoCaoHangHoaService service, DanhMucRepository danhMucRepository) {
        this.service = service;
        this.danhMucRepository = danhMucRepository;
    }

    static BaoCaoHangHoaService.Order order(String value) {
        return ORDERS.getOrDefault(value, BaoCaoHangHoaService.Order.SO_LUONG);
    }

    @GetMapping("/hoa-don/bao-cao/hang-hoa")
    public String page(@RequestParam(required = false) LocalDate tuNgay,
                       @RequestParam(required = false) LocalDate denNgay,
                       @RequestParam(required = false) Long danhMuc,
                       @RequestParam(defaultValue = "so-luong") String xep, Model model) {
        LocalDate today = LocalDate.now();
        LocalDate from = tuNgay == null ? today.minusDays(29) : tuNgay;
        LocalDate to = denNgay == null ? today : denNgay;
        String sort = ORDERS.containsKey(xep) ? xep : "so-luong";
        model.addAttribute("tuNgay", from);
        model.addAttribute("denNgay", to);
        model.addAttribute("danhMuc", danhMuc);
        model.addAttribute("xep", sort);
        model.addAttribute("categories", danhMucRepository.findAll());
        if (from.isAfter(to)) {
            model.addAttribute("errorMessage", "Từ ngày phải trước hoặc bằng đến ngày.");
            return "hoadon/hanghoa";
        }
        var report = service.report(from, to, danhMuc, order(sort));
        model.addAttribute("report", report);
        model.addAttribute("rows", report.rows().stream().limit(MAX_ROWS).toList());
        return "hoadon/hanghoa";
    }
}
