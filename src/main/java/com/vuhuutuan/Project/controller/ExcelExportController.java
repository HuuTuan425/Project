package com.vuhuutuan.Project.controller;

import static com.vuhuutuan.Project.service.ExcelWriter.bold;
import static com.vuhuutuan.Project.service.ExcelWriter.money;

import com.vuhuutuan.Project.model.HoaDon;
import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.model.ProductBatch;
import com.vuhuutuan.Project.repository.ChiTietHoaDonRepository;
import com.vuhuutuan.Project.repository.ProductBatchRepository;
import com.vuhuutuan.Project.service.CongNoService;
import com.vuhuutuan.Project.service.ExcelWriter;
import com.vuhuutuan.Project.service.HoaDonService;
import com.vuhuutuan.Project.service.MatHangService;
import com.vuhuutuan.Project.service.NhanSuService;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Xuất báo cáo ra Excel. Mỗi đường dẫn nằm dưới trang báo cáo tương ứng nên quyền truy cập giống trang đó:
 * doanh thu (quản lý), tồn kho (thủ kho, mua hàng), bảng lương (quản lý), công nợ (mua hàng, quản lý).
 */
@Controller
public class ExcelExportController {
    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final int MAX_INVOICES = 50_000;

    private final HoaDonService hoaDonService;
    private final MatHangService matHangService;
    private final NhanSuService nhanSuService;
    private final CongNoService congNoService;
    private final ChiTietHoaDonRepository chiTietHoaDonRepository;
    private final ProductBatchRepository productBatchRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.repository.ThongTinXuatHoaDonRepository thongTinXuatHoaDonRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.repository.TraHangRepository traHangRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.ThuChiService thuChiService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.KhachNoService khachNoService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.BaoCaoHangHoaService baoCaoHangHoaService;


    public ExcelExportController(HoaDonService hoaDonService, MatHangService matHangService,
                                 NhanSuService nhanSuService, CongNoService congNoService,
                                 ChiTietHoaDonRepository chiTietHoaDonRepository,
                                 ProductBatchRepository productBatchRepository) {
        this.hoaDonService = hoaDonService;
        this.matHangService = matHangService;
        this.nhanSuService = nhanSuService;
        this.congNoService = congNoService;
        this.chiTietHoaDonRepository = chiTietHoaDonRepository;
        this.productBatchRepository = productBatchRepository;
    }

    @GetMapping("/hoa-don/bao-cao/excel")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> revenue(
            @RequestParam(required = false) LocalDate tuNgay,
            @RequestParam(required = false) LocalDate denNgay
    ) {
        LocalDate today = LocalDate.now();
        LocalDate from = tuNgay == null ? today.withDayOfMonth(1) : tuNgay;
        LocalDate to = denNgay == null ? today : denNgay;
        if (from.isAfter(to)) {
            LocalDate swap = from;
            from = to;
            to = swap;
        }
        var summary = hoaDonService.summarize(from, to);
        String period = "Từ " + from.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                + " đến " + to.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));

        ExcelWriter excel = new ExcelWriter();
        ExcelWriter.Sheet overview = excel.sheet("Tổng hợp", "BÁO CÁO DOANH THU SIÊU THỊ",
                period + " · Xuất lúc " + LocalDateTime.now().format(STAMP), "Chỉ tiêu", "Giá trị")
                .widths(36, 22);
        overview.row("Số hóa đơn", summary.invoiceCount())
                .row("Doanh thu bán hàng", money(summary.revenue()))
                .row("Số phiếu trả hàng", summary.returnCount())
                .row("Tiền hoàn cho khách", money(summary.refundTotal()))
                .row(bold("Doanh thu thuần"), bold(money(summary.netRevenue())))
                .row("Giá vốn hàng bán", money(summary.cost()))
                .row(bold("Lợi nhuận gộp"), bold(money(summary.grossProfit())));
        var thuChi = thuChiService.summarize(from, to, null);
        thuChi.categories().forEach(row -> overview.row((row.category().isIncome() ? "+ " : "− ")
                + row.category().getDisplayName(), money(row.amount())));
        overview.row(bold("Lợi nhuận sau chi phí"), bold(money(summary.grossProfit().doubleValue() + thuChi.net())));

        overview.row();
        overview.row(bold("Doanh thu theo thu ngân"), bold("Doanh thu"), bold("Số hóa đơn"));
        for (var cashier : summary.cashierSales()) {
            overview.row(cashier.cashier(), money(cashier.revenue()), cashier.invoiceCount());
        }

        ExcelWriter.Sheet invoices = excel.sheet("Hóa đơn", "DANH SÁCH HÓA ĐƠN", period,
                "Mã HĐ", "Thời gian", "Khách hàng", "Thu ngân", "Thanh toán", "Khuyến mãi", "Điểm đã dùng",
                "Tổng tiền", "Trạng thái", "Tiền ghi nợ")
                .widths(10, 18, 26, 16, 28, 14, 13, 16, 14, 14);

        List<HoaDon> rows = hoaDonService.searchHistory(null, null, from.atStartOfDay(),
                to.plusDays(1).atStartOfDay(), null,
                PageRequest.of(0, MAX_INVOICES, Sort.by(Sort.Direction.ASC, "thoiGianThanhToan"))).getContent();
        double paidTotal = 0;
        for (HoaDon invoice : rows) {
            invoices.row(invoice.getMaHoaDon(), invoice.getThoiGianThanhToan(),
                    invoice.getKhachHang() == null ? "Khách lẻ" : invoice.getKhachHang().getHoTen(),
                    invoice.getThuNgan() == null ? "" : invoice.getThuNgan().getUsername(),
                    invoice.getTenThanhToan(),
                    money(invoice.getPromotionDiscount()),

                    invoice.getDiemThuongDung() == null ? 0 : invoice.getDiemThuongDung(),
                    money(invoice.getTongTien()),
                    invoice.isCancelled() ? "Đã hủy" : invoice.getTienNo() > 0 ? "Có ghi nợ" : "Đã thanh toán",
                    invoice.getTienNo() > 0 ? money(invoice.getTienNo()) : null);

            if (!invoice.isCancelled() && invoice.getTongTien() != null) {
                paidTotal += invoice.getTongTien();
            }
        }
        invoices.row(bold("Cộng"), null, null, null, null, null, null, bold(money(paidTotal)), "(không tính HĐ đã hủy)");

        ExcelWriter.Sheet products = excel.sheet("Mặt hàng bán", "DOANH THU THEO MẶT HÀNG", period,
                "Mặt hàng", "Số lượng bán", "Doanh thu").widths(34, 22, 18);
        List<ChiTietHoaDonRepository.ProductSales> sales = chiTietHoaDonRepository
                .findProductSales(from.atStartOfDay(), to.plusDays(1).atStartOfDay());
        Map<Long, MatHang> soldProducts = new HashMap<>();
        matHangService.findAllByIds(sales.stream().map(ChiTietHoaDonRepository.ProductSales::getProductId).toList())
                .forEach(product -> soldProducts.put(product.getMaMatHang(), product));
        sales.stream()
                .sorted(Comparator.comparing((ChiTietHoaDonRepository.ProductSales row) ->
                        row.getRevenue() == null ? 0 : row.getRevenue()).reversed())
                .forEach(row -> {
                    MatHang product = soldProducts.get(row.getProductId());
                    long quantity = row.getQuantity() == null ? 0 : row.getQuantity();
                    products.row(row.getProductName(),
                            product == null ? String.valueOf(quantity) : product.formatSoLuong((int) quantity),
                            money(row.getRevenue()));
                });
        return file(excel, "bao-cao-doanh-thu-" + from + "-den-" + to + ".xlsx");
    }

    /** Chi tiết từng dòng hàng kèm thông tin người mua để nhập vào phần mềm hóa đơn điện tử. */
    @GetMapping("/hoa-don/bao-cao/thue/excel")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> vat(@RequestParam LocalDate tuNgay, @RequestParam LocalDate denNgay) {
        LocalDate from = tuNgay.isAfter(denNgay) ? denNgay : tuNgay;
        LocalDate to = tuNgay.isAfter(denNgay) ? tuNgay : denNgay;
        DateTimeFormatter day = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        String period = "Từ " + from.format(day) + " đến " + to.format(day);
        ExcelWriter excel = new ExcelWriter();
        ExcelWriter.Sheet summary = excel.sheet("Thuế đầu ra", "THUẾ GTGT ĐẦU RA",
                period + " · Tách từ giá bán đã gồm thuế · Xuất lúc " + LocalDateTime.now().format(STAMP),
                "Thuế suất", "Bán ra", "Khách trả lại", "Tiền hàng chưa thuế", "Tiền thuế").widths(18, 18, 18, 22, 18);
        double totalVat = 0;
        for (var row : hoaDonService.vatReport(from, to)) {
            summary.row(row.label(), money(row.salesGross()), money(row.returnGross()), money(row.net()), money(row.vat()));
            totalVat += row.vat();
        }
        summary.row(bold("Cộng"), null, null, null, bold(money(totalVat)));

        ExcelWriter.Sheet lines = excel.sheet("Chi tiết hóa đơn", "CHI TIẾT ĐỂ PHÁT HÀNH HÓA ĐƠN ĐIỆN TỬ",
                period + " · Tiền đã trừ khuyến mãi và điểm thưởng · Không gồm hóa đơn đã hủy",
                "Mã HĐ", "Thời gian", "Người mua", "Tên đơn vị", "Mã số thuế", "Địa chỉ", "Email", "Thanh toán",
                "Tên hàng", "Đơn vị", "Số lượng", "Đơn giá chưa thuế", "Tiền hàng chưa thuế", "Thuế suất", "Tiền thuế",
                "Cộng", "Có hàng trả lại", "Số HĐĐT")
                .widths(10, 17, 22, 28, 15, 28, 22, 14, 32, 10, 11, 16, 18, 14, 14, 16, 14, 14);
        List<HoaDon> invoices = hoaDonService.searchHistory(null, null, from.atStartOfDay(),
                to.plusDays(1).atStartOfDay(), false,
                PageRequest.of(0, MAX_INVOICES, Sort.by(Sort.Direction.ASC, "thoiGianThanhToan"))).getContent();
        Map<Long, com.vuhuutuan.Project.model.ThongTinXuatHoaDon> buyers = new HashMap<>();
        thongTinXuatHoaDonRepository.findAllById(invoices.stream().map(HoaDon::getMaHoaDon).toList())
                .forEach(info -> buyers.put(info.getInvoiceId(), info));
        java.util.Set<Long> returned = new java.util.HashSet<>(traHangRepository.findInvoiceIdsWithReturns());
        for (HoaDon invoice : invoices) {
            var buyer = buyers.get(invoice.getMaHoaDon());
            double[] amounts = com.vuhuutuan.Project.service.ThueGtgt.allocate(invoice.getChiTiet(), invoice.getTongTien());
            // Một mặt hàng xuất từ nhiều lô được gộp lại thành một dòng.
            Map<String, double[]> merged = new java.util.LinkedHashMap<>();
            Map<String, com.vuhuutuan.Project.model.ChiTietHoaDon> sample = new HashMap<>();
            int index = 0;
            for (var line : invoice.getChiTiet()) {
                String key = line.getMatHang().getMaMatHang() + "|" + line.getThueSuat();
                double[] sums = merged.computeIfAbsent(key, ignored -> new double[2]);
                sums[0] += line.getSoLuong();
                sums[1] += amounts[index++];
                sample.putIfAbsent(key, line);
            }
            merged.forEach((key, sums) -> {
                var line = sample.get(key);
                MatHang product = line.getMatHang();
                double quantity = sums[0] / product.getHeSoGia();
                double vat = com.vuhuutuan.Project.service.ThueGtgt.vatOf(sums[1], line.getThueSuat());
                double net = sums[1] - vat;
                lines.row(invoice.getMaHoaDon(), invoice.getThoiGianThanhToan(),
                        invoice.getKhachHang() == null ? "Khách lẻ" : invoice.getKhachHang().getHoTen(),
                        buyer == null ? null : buyer.getCompanyName(), buyer == null ? null : buyer.getTaxCode(),
                        buyer == null ? null : buyer.getAddress(), buyer == null ? null : buyer.getEmail(),
                        invoice.getTenThanhToan(),
                        product.getTenMatHang(),
 product.getDonViGia(), quantity,
                        quantity <= 0 ? 0.0 : Math.round(net / quantity * 100) / 100.0, money(net),
                        line.getThueSuat() == null ? "Không tính thuế" : line.getThueSuat() + "%", money(vat), money(sums[1]),
                        returned.contains(invoice.getMaHoaDon()) ? "Có" : null, buyer == null ? null : buyer.getIssuedNumber());
            });
        }
        return file(excel, "thue-gtgt-" + from + "-den-" + to + ".xlsx");
    }

    @GetMapping("/hoa-don/bao-cao/hang-hoa/excel")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> productPerformance(
            @RequestParam LocalDate tuNgay, @RequestParam LocalDate denNgay,
            @RequestParam(required = false) Long danhMuc, @RequestParam(defaultValue = "so-luong") String xep) {
        LocalDate from = tuNgay.isAfter(denNgay) ? denNgay : tuNgay;
        LocalDate to = tuNgay.isAfter(denNgay) ? tuNgay : denNgay;
        DateTimeFormatter day = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        boolean slow = "ban-cham".equals(xep);
        ExcelWriter excel = new ExcelWriter();
        ExcelWriter.Sheet sheet = excel.sheet(slow ? "Hàng bán chậm" : "Hàng bán chạy",
                slow ? "HÀNG BÁN CHẬM" : "HÀNG BÁN CHẠY",
                "Từ " + from.format(day) + " đến " + to.format(day) + " · Đã trừ hàng khách trả lại · Xuất lúc "
                        + LocalDateTime.now().format(STAMP),
                "Mã", "Mặt hàng", "Danh mục", "Đơn vị", "Đã bán", "Doanh thu", "Lãi gộp", "Còn tồn", "Vốn tồn kho",
                "Còn bán được (ngày)", "Bán lần cuối")
                .widths(8, 34, 20, 10, 12, 16, 16, 12, 16, 19, 18);
        double revenue = 0;
        double profit = 0;
        double stockCost = 0;
        for (var row : baoCaoHangHoaService.report(from, to, danhMuc, BaoCaoHangHoaController.order(xep)).rows()) {
            MatHang product = row.product();
            sheet.row(product.getMaMatHang(), product.getTenMatHang(),
                    product.getDanhMuc() == null ? "" : product.getDanhMuc().getTenDanhMuc(), product.getDonViGia(),
                    (double) row.quantity() / product.getHeSoGia(), money(row.revenue()), money(row.profit()),
                    (double) row.stock() / product.getHeSoGia(), money(row.stockCost()), row.daysOfCover(), row.lastSold());
            revenue += row.revenue();
            profit += row.profit();
            stockCost += row.stockCost();
        }
        sheet.row(null, bold("Tổng cộng"), null, null, null, bold(money(revenue)), bold(money(profit)), null,
                bold(money(stockCost)));
        return file(excel, (slow ? "hang-ban-cham-" : "hang-ban-chay-") + from + "-den-" + to + ".xlsx");
    }

    @GetMapping("/khach-no/excel")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> customerDebt() {
        ExcelWriter excel = new ExcelWriter();
        ExcelWriter.Sheet sheet = excel.sheet("Khách nợ", "DANH SÁCH KHÁCH NỢ",
                "Xuất lúc " + LocalDateTime.now().format(STAMP),
                "Khách hàng", "Điện thoại", "Đã mua nợ", "Trừ hàng trả lại", "Đã trả", "Còn nợ", "Nợ từ ngày", "Trả gần nhất")
                .widths(30, 16, 16, 16, 16, 16, 14, 14);
        double total = 0;
        for (var row : khachNoService.rows()) {
            sheet.row(row.customer().getHoTen(), row.customer().getSoDienThoai(), money(row.debt()), money(row.offset()),
                    money(row.paid()), money(row.owing()),
                    row.oldestUnpaid() == null ? null : row.oldestUnpaid().toLocalDate(),
                    row.lastPaidAt() == null ? null : row.lastPaidAt().toLocalDate());
            total += Math.max(0, row.owing());
        }
        sheet.row(bold("Tổng còn nợ"), null, null, null, null, bold(money(total)));
        return file(excel, "khach-no-" + LocalDate.now() + ".xlsx");
    }

    @GetMapping("/thu-chi/excel")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> cashBook(@RequestParam LocalDate tuNgay, @RequestParam LocalDate denNgay,
                                           jakarta.servlet.http.HttpSession session) {
        LocalDate from = tuNgay.isAfter(denNgay) ? denNgay : tuNgay;
        LocalDate to = tuNgay.isAfter(denNgay) ? tuNgay : denNgay;
        DateTimeFormatter day = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        var user = (com.vuhuutuan.Project.model.SessionUser) session.getAttribute(
                com.vuhuutuan.Project.config.SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        ExcelWriter excel = new ExcelWriter();
        ExcelWriter.Sheet sheet = excel.sheet("Thu chi", "SỔ THU CHI",
                "Từ " + from.format(day) + " đến " + to.format(day) + " · Xuất lúc " + LocalDateTime.now().format(STAMP),
                "Ngày", "Khoản", "Thu", "Chi", "Tiền", "Ghi chú", "Người ghi", "Trạng thái")
                .widths(13, 26, 16, 16, 16, 40, 22, 26);
        double income = 0;
        double expense = 0;
        for (var entry : thuChiService.search(from, to, user, 0, MAX_INVOICES)) {
            boolean in = entry.getCategory().isIncome();
            sheet.row(entry.getDate(), entry.getCategory().getDisplayName(), in ? money(entry.getAmount()) : null,
                    in ? null : money(entry.getAmount()),
                    entry.isFromTill() ? "Tiền két" : entry.getMethod().getDisplayName(), entry.getNote(),
                    entry.getCreatedBy().getFullName() != null ? entry.getCreatedBy().getFullName()
                            : entry.getCreatedBy().getUsername(),
                    entry.isVoided() ? "Đã hủy: " + entry.getVoidReason() : null);
            if (!entry.isVoided()) {
                income += in ? entry.getAmount() : 0;
                expense += in ? 0 : entry.getAmount();
            }
        }
        sheet.row(null, bold("Cộng (không tính khoản đã hủy)"), bold(money(income)), bold(money(expense)));
        return file(excel, "thu-chi-" + from + "-den-" + to + ".xlsx");
    }

    @GetMapping("/mat-hang/excel")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> stock() {
        Map<Long, double[]> batchValue = new HashMap<>();
        for (ProductBatch batch : productBatchRepository.findAll()) {
            if (batch.getProduct() == null || batch.getRemainingQuantity() == null || batch.getRemainingQuantity() <= 0) {
                continue;
            }
            double cost = batch.getUnitCost() == null ? 0 : batch.getUnitCost();
            batchValue.computeIfAbsent(batch.getProduct().getMaMatHang(), ignored -> new double[1])[0]
                    += cost * batch.getRemainingQuantity();
        }
        LocalDateTime now = LocalDateTime.now();
        ExcelWriter excel = new ExcelWriter();
        ExcelWriter.Sheet sheet = excel.sheet("Tồn kho", "BÁO CÁO TỒN KHO",
                "Xuất lúc " + now.format(STAMP) + " · Giá trị tồn tính theo giá nhập từng lô còn lại",
                "Mã", "Mặt hàng", "Mã vạch", "Danh mục", "Đơn vị", "Tồn kho", "Tồn kho (đơn vị lưu)",
                "Giá bán hiện tại", "Giá trị tồn (giá vốn)", "Giá trị tồn (giá bán)", "Hạn sử dụng gần nhất")
                .widths(8, 32, 16, 18, 10, 24, 14, 16, 20, 20, 16);
        double totalCost = 0;
        double totalRetail = 0;
        Map<Long, LocalDate> nearestExpiry = new HashMap<>();
        for (ProductBatch batch : productBatchRepository.findAll()) {
            if (batch.getProduct() != null && batch.getRemainingQuantity() != null && batch.getRemainingQuantity() > 0
                    && batch.getExpiryDate() != null) {
                nearestExpiry.merge(batch.getProduct().getMaMatHang(), batch.getExpiryDate(),
                        (a, b) -> a.isBefore(b) ? a : b);
            }
        }
        for (MatHang product : matHangService.findAll()) {
            int stock = product.getQuantityInStock() == null ? 0 : product.getQuantityInStock();
            Double price = product.getGiaApDung(now);
            double retailValue = price == null ? 0 : price / product.getHeSoGia() * stock;
            double costValue = batchValue.getOrDefault(product.getMaMatHang(), new double[1])[0];
            totalCost += costValue;
            totalRetail += retailValue;
            sheet.row(product.getMaMatHang(), product.getTenMatHang(), product.getMaVach(),
                    product.getDanhMuc() == null ? "" : product.getDanhMuc().getTenDanhMuc(),
                    product.getDonViGia(), product.getTonKhoHienThi(), stock,
                    money(price), money(costValue), money(retailValue),
                    nearestExpiry.get(product.getMaMatHang()));
        }
        sheet.row(null, bold("Tổng cộng"), null, null, null, null, null, null,
                bold(money(totalCost)), bold(money(totalRetail)));
        return file(excel, "ton-kho-" + LocalDate.now() + ".xlsx");
    }

    @GetMapping("/nhan-vien/bang-luong/excel")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> payroll(@RequestParam(name = "thang", required = false) String monthText) {
        YearMonth month;
        try {
            month = monthText == null || monthText.isBlank() ? YearMonth.now() : YearMonth.parse(monthText);
        } catch (DateTimeParseException exception) {
            month = YearMonth.now();
        }
        List<NhanSuService.PayrollRow> rows = nhanSuService.payroll(month);
        ExcelWriter excel = new ExcelWriter();
        ExcelWriter.Sheet sheet = excel.sheet("Bảng lương",
                "BẢNG LƯƠNG THÁNG " + month.getMonthValue() + "/" + month.getYear(),
                "Ngày công chuẩn: " + NhanSuService.STANDARD_WORK_DAYS + " · Xuất lúc " + LocalDateTime.now().format(STAMP),
                "Nhân viên", "Tài khoản", "Vai trò", "Ngày công", "Số giờ", "Lương cơ bản",
                "Doanh thu bán", "Hoa hồng", "Tổng lương", "Ký nhận")
                .widths(26, 16, 16, 11, 10, 16, 16, 14, 16, 16);
        double base = 0;
        double commission = 0;
        double total = 0;
        for (NhanSuService.PayrollRow row : rows) {
            var employee = row.employee();
            sheet.row(employee.getFullName() != null ? employee.getFullName() : employee.getUsername(),
                    employee.getUsername(), employee.getRole() == null ? "" : employee.getRole().getDisplayName(),
                    row.days(), Math.round(row.hours() * 10) / 10.0, money(row.baseSalary()),
                    money(row.revenue()), money(row.commission()), money(row.total()), "");
            base += row.baseSalary();
            commission += row.commission();
            total += row.total();
        }
        sheet.row(bold("Tổng cộng"), null, null, null, null, bold(money(base)), null,
                bold(money(commission)), bold(money(total)));
        return file(excel, "bang-luong-" + month + ".xlsx");
    }

    @GetMapping("/nhap-hang/cong-no/excel")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> supplierDebt() {
        ExcelWriter excel = new ExcelWriter();
        ExcelWriter.Sheet sheet = excel.sheet("Công nợ NCC", "CÔNG NỢ NHÀ CUNG CẤP",
                "Phải trả = giá trị hàng đã thực nhận · Xuất lúc " + LocalDateTime.now().format(STAMP),
                "Nhà cung cấp", "Điện thoại", "Tiền hàng đã nhận", "Hàng trả lại NCC", "Đã trả", "Còn nợ", "Trả gần nhất")
                .widths(32, 16, 18, 18, 16, 16, 16);
        double owing = 0;
        double returned = 0;
        double purchased = 0;
        double paid = 0;
        for (CongNoService.DebtRow row : congNoService.rows()) {
            sheet.row(row.supplier().getName(), row.supplier().getPhone(), money(row.purchased()),
                    money(row.returned()), money(row.paid()), money(row.owing()),
                    row.lastPaidAt() == null ? null : row.lastPaidAt().toLocalDate());
            owing += row.owing();
            returned += row.returned();
            purchased += row.purchased();
            paid += row.paid();
        }
        sheet.row(bold("Tổng cộng"), null, bold(money(purchased)), bold(money(returned)), bold(money(paid)),
                bold(money(owing)));
        return file(excel, "cong-no-nha-cung-cap-" + LocalDate.now() + ".xlsx");
    }

    private static ResponseEntity<byte[]> file(ExcelWriter excel, String fileName) {
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(fileName, StandardCharsets.UTF_8).build().toString())
                .body(excel.toBytes());
    }
}
