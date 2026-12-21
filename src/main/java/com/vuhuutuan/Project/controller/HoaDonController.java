package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.model.KhachHang;
import com.vuhuutuan.Project.model.HoaDon;
import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.service.HoaDonService;
import com.vuhuutuan.Project.service.KhachHangService;
import com.vuhuutuan.Project.service.MatHangService;
import com.vuhuutuan.Project.service.MomoPaymentService;
import com.vuhuutuan.Project.service.ZaloPayPaymentService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import jakarta.servlet.http.HttpSession;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.LocalDateTime;
import com.vuhuutuan.Project.repository.ChiTietHoaDonRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Arrays;
import java.util.Locale;

@Controller
@RequestMapping("/hoa-don")
public class HoaDonController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.AuditService auditService;

    private static final int INVOICE_PAGE_SIZE = 10;
    private static final String PENDING_PAYMENT_ATTRIBUTE = "pendingGatewayPayments";

    private final HoaDonService hoaDonService;
    private final KhachHangService khachHangService;
    private final MatHangService matHangService;
    private final MomoPaymentService momoPaymentService;
    private final ZaloPayPaymentService zaloPayPaymentService;
    private final ChiTietHoaDonRepository chiTietHoaDonRepository;
    private final com.vuhuutuan.Project.service.TraHangService traHangService;
    private final com.vuhuutuan.Project.service.CaThuNganService caThuNganService;

    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.CaiDatService caiDatService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.KhachNoService khachNoService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.ThuChiService thuChiService;


    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.repository.ThongTinXuatHoaDonRepository thongTinXuatHoaDonRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.AnhMatHangService anhMatHangService;

    public HoaDonController(
            HoaDonService hoaDonService,
            KhachHangService khachHangService,
            MatHangService matHangService,
            MomoPaymentService momoPaymentService,
            ZaloPayPaymentService zaloPayPaymentService,
            ChiTietHoaDonRepository chiTietHoaDonRepository,
            com.vuhuutuan.Project.service.TraHangService traHangService,
            com.vuhuutuan.Project.service.CaThuNganService caThuNganService
    ) {
        this.traHangService = traHangService;
        this.caThuNganService = caThuNganService;
        this.hoaDonService = hoaDonService;
        this.khachHangService = khachHangService;
        this.matHangService = matHangService;
        this.momoPaymentService = momoPaymentService;
        this.zaloPayPaymentService = zaloPayPaymentService;
        this.chiTietHoaDonRepository = chiTietHoaDonRepository;
    }

    @GetMapping
    public String danhSach(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) LocalDate tuNgay,
            @RequestParam(required = false) LocalDate denNgay,
            @RequestParam(required = false) String trangThai,
            @RequestParam(defaultValue = "0") int page,
            Model model
    ) {
        String search = q == null ? "" : q.trim();
        String status = trangThai == null ? "" : trangThai.trim();
        boolean invalidFilter = false;
        if (!status.isEmpty() && !status.equals("PAID") && !status.equals("CANCELLED")) {
            model.addAttribute("errorMessage", "Trạng thái lọc không hợp lệ.");
            invalidFilter = true;
        }
        if (tuNgay != null && denNgay != null && tuNgay.isAfter(denNgay)) {
            model.addAttribute("errorMessage", "Từ ngày phải trước hoặc bằng đến ngày.");
            invalidFilter = true;
        }

        Long invoiceId = null;
        if (!search.isEmpty()) {
            try {
                invoiceId = Long.valueOf(search);
            } catch (NumberFormatException ignored) {
                // Non-numeric searches are matched against customer names.
            }
        }
        String customerName = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT) + "%";
        Boolean cancelled = status.isEmpty() ? null : status.equals("CANCELLED");
        int requestedPage = Math.max(0, page);
        Page<HoaDon> invoicePage = null;
        int currentPage = 0;
        int totalPages = 1;
        long totalInvoices = 0;
        List<HoaDon> pageInvoices = List.of();
        if (!invalidFilter) {
            invoicePage = hoaDonService.searchHistory(
                    invoiceId,
                    customerName,
                    tuNgay == null ? null : tuNgay.atStartOfDay(),
                    denNgay == null ? null : denNgay.plusDays(1).atStartOfDay(),
                    cancelled,
                    PageRequest.of(requestedPage, INVOICE_PAGE_SIZE,
                            Sort.by(Sort.Direction.DESC, "thoiGianThanhToan"))
            );
            totalPages = Math.max(1, invoicePage.getTotalPages());
            currentPage = Math.min(requestedPage, totalPages - 1);
            if (currentPage != requestedPage) {
                invoicePage = hoaDonService.searchHistory(
                        invoiceId,
                        customerName,
                        tuNgay == null ? null : tuNgay.atStartOfDay(),
                        denNgay == null ? null : denNgay.plusDays(1).atStartOfDay(),
                        cancelled,
                        PageRequest.of(currentPage, INVOICE_PAGE_SIZE,
                                Sort.by(Sort.Direction.DESC, "thoiGianThanhToan"))
                );
            }
            totalInvoices = invoicePage.getTotalElements();
            pageInvoices = invoicePage.getContent();
        }
        int pageStart = totalInvoices == 0 ? 0 : currentPage * INVOICE_PAGE_SIZE + 1;
        int pageEnd = (int) Math.min((long) (currentPage + 1) * INVOICE_PAGE_SIZE, totalInvoices);
        model.addAttribute("dsHoaDon", pageInvoices);
        model.addAttribute("q", search);
        model.addAttribute("tuNgay", tuNgay);
        model.addAttribute("denNgay", denNgay);
        model.addAttribute("trangThai", status);
        model.addAttribute("currentPage", currentPage);
        model.addAttribute("totalPages", totalPages);
        model.addAttribute("totalInvoices", totalInvoices);
        model.addAttribute("pageStart", pageStart);
        model.addAttribute("pageEnd", pageEnd);
        return "hoadon/danhsach";
    }

    @GetMapping("/lap")
    public String formLap(
            @RequestParam(required = false) Long khachHangId,
            Model model
    ) {
        model.addAttribute("invoiceForm", new InvoiceForm());
        ((InvoiceForm) model.getAttribute("invoiceForm")).setCustomerId(khachHangId);
        addInvoiceOptions(model);
        return "hoadon/form";
    }

    @PostMapping("/lap")
    public String lap(
            @ModelAttribute("invoiceForm") InvoiceForm invoiceForm,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        if (invoiceForm.getPaymentMethod() == PaymentMethod.MOMO
                || invoiceForm.getPaymentMethod() == PaymentMethod.ZALOPAY) {
            return startGatewayPayment(invoiceForm, session, model);
        }
        try {
            var invoice = hoaDonService.createInvoice(
                    invoiceForm.getCustomerId(),
                    invoiceForm.getLines(),
                    invoiceForm.getPointsToRedeem(),
                    invoiceForm.getPaymentMethod(),
                    invoiceForm.getCashTendered(),
                    invoiceForm.isNonCashPaymentConfirmed(),
                    currentUsername(session),
                    invoiceForm.getVoucherCode(),
                    invoiceForm.isSplitPayment() && invoiceForm.getPaymentMethod() == PaymentMethod.TIEN_MAT
                            ? new HoaDonService.PaymentSplit(invoiceForm.getTransferAmount(), invoiceForm.getDebtAmount())
                            : new HoaDonService.PaymentSplit(null, null)
            );
            if (invoice.getTienNo() > 0) {
                auditService.log("Bán nợ", "HĐ " + invoice.getMaHoaDon(), invoice.getKhachHang().getHoTen() + " nợ "
                        + com.vuhuutuan.Project.service.AuditService.vnd(invoice.getTienNo()));
            }
            redirectAttributes.addFlashAttribute("successMessage", "Đã lập hóa đơn thành công."
                    + (invoice.getTienNo() > 0 ? " Đã ghi nợ "
                    + com.vuhuutuan.Project.service.AuditService.vnd(invoice.getTienNo()) + "." : ""));

            redirectAttributes.addFlashAttribute("justSold", true);
            return "redirect:/hoa-don/" + invoice.getMaHoaDon();
        } catch (IllegalArgumentException exception) {
            model.addAttribute("errorMessage", exception.getMessage());
            addInvoiceOptions(model);
            return "hoadon/form";
        }
    }

    /**
     * Bước 1 của thanh toán qua cổng (MoMo, ZaloPay): tính số tiền, tạo yêu cầu thanh toán và chuyển
     * sang trang của cổng (có mã QR để khách quét). Hóa đơn chưa được lưu và kho chưa bị trừ cho đến
     * khi cổng báo thanh toán thành công.
     */
    private String startGatewayPayment(InvoiceForm invoiceForm, HttpSession session, Model model) {
        try {
            long amount = hoaDonService.quoteAmountDue(
                    invoiceForm.getCustomerId(), invoiceForm.getLines(), invoiceForm.getPointsToRedeem(),
                    invoiceForm.getVoucherCode());
            PaymentMethod method = invoiceForm.getPaymentMethod();
            String orderId;
            String payUrl;
            if (method == PaymentMethod.MOMO) {
                orderId = "SIEUTHI" + System.currentTimeMillis()
                        + String.format("%03d", ThreadLocalRandom.current().nextInt(1000));
                payUrl = momoPaymentService.createPayment(orderId, amount, "Thanh toán hóa đơn siêu thị");
            } else {
                orderId = zaloPayPaymentService.newAppTransId();
                payUrl = zaloPayPaymentService.createOrder(orderId, amount, "Thanh toán hóa đơn siêu thị");
            }
            pendingPayments(session).put(orderId,
                    new PendingGatewayPayment(invoiceForm, method, amount, currentUsername(session)));
            return "redirect:" + payUrl;
        } catch (IllegalArgumentException | IllegalStateException exception) {
            model.addAttribute("errorMessage", exception.getMessage());
            addInvoiceOptions(model);
            return "hoadon/form";
        }
    }

    /** Bước 2 (MoMo): MoMo chuyển trình duyệt về đây kèm kết quả giao dịch đã ký. */
    @GetMapping("/momo/ket-qua")
    public String momoResult(
            @RequestParam Map<String, String> params,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        if (!momoPaymentService.isValidResult(params)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Kết quả thanh toán MoMo không hợp lệ (sai chữ ký).");
            return "redirect:/hoa-don/lap";
        }
        return finishGatewayPayment(PaymentMethod.MOMO, params.get("orderId"), params.get("transId"),
                "0".equals(params.get("resultCode")), params.get("amount"), params.get("message"),
                session, model, redirectAttributes);
    }

    /** Bước 2 (ZaloPay): ZaloPay chuyển trình duyệt về đây kèm checksum. */
    @GetMapping("/zalopay/ket-qua")
    public String zaloPayResult(
            @RequestParam Map<String, String> params,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        if (!zaloPayPaymentService.isValidRedirect(params)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Kết quả thanh toán ZaloPay không hợp lệ (sai checksum).");
            return "redirect:/hoa-don/lap";
        }
        String appTransId = params.get("apptransid");
        return finishGatewayPayment(PaymentMethod.ZALOPAY, appTransId, appTransId,
                "1".equals(params.get("status")), params.get("amount"), "giao dịch bị hủy hoặc thất bại",
                session, model, redirectAttributes);
    }

    private String finishGatewayPayment(
            PaymentMethod method,
            String orderId,
            String transId,
            boolean success,
            String paidAmount,
            String failureMessage,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        String gateway = method.getDisplayName();
        PendingGatewayPayment pending = pendingPayments(session).remove(orderId);
        if (pending == null || pending.method() != method) {
            var existing = success ? hoaDonService.findByPaymentTransId(transId) : null;
            if (existing != null) {
                return "redirect:/hoa-don/" + existing.getMaHoaDon();
            }
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Không tìm thấy giao dịch " + gateway + " đang chờ trong phiên làm việc này.");
            return "redirect:/hoa-don/lap";
        }
        model.addAttribute("invoiceForm", pending.form());
        if (!success) {
            model.addAttribute("errorMessage", "Thanh toán " + gateway + " chưa thành công: " + failureMessage);
            addInvoiceOptions(model);
            return "hoadon/form";
        }
        if (!String.valueOf(pending.amount()).equals(paidAmount)) {
            model.addAttribute("errorMessage", "Số tiền " + gateway + " báo về không khớp với hóa đơn (mã giao dịch "
                    + transId + "). Cần đối soát và hoàn tiền cho khách.");
            addInvoiceOptions(model);
            return "hoadon/form";
        }
        try {
            InvoiceForm form = pending.form();
            var invoice = hoaDonService.createGatewayInvoice(
                    form.getCustomerId(),
                    form.getLines(),
                    form.getPointsToRedeem(),
                    pending.cashierUsername(),
                    method,
                    pending.amount(),
                    transId,
                    form.getVoucherCode()
            );
            redirectAttributes.addFlashAttribute("successMessage",
                    "Khách đã thanh toán qua " + gateway + " (mã giao dịch " + transId + "). Đã lập hóa đơn thành công.");
            redirectAttributes.addFlashAttribute("justSold", true);
            return "redirect:/hoa-don/" + invoice.getMaHoaDon();
        } catch (IllegalArgumentException exception) {
            model.addAttribute("errorMessage", "Khách đã thanh toán " + gateway + " (mã giao dịch " + transId
                    + ") nhưng không lập được hóa đơn: " + exception.getMessage()
                    + " Cần hoàn tiền cho khách.");
            addInvoiceOptions(model);
            return "hoadon/form";
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, PendingGatewayPayment> pendingPayments(HttpSession session) {
        Object stored = session.getAttribute(PENDING_PAYMENT_ATTRIBUTE);
        if (stored instanceof Map<?, ?> map) {
            return (Map<String, PendingGatewayPayment>) map;
        }
        Map<String, PendingGatewayPayment> created = new ConcurrentHashMap<>();
        session.setAttribute(PENDING_PAYMENT_ATTRIBUTE, created);
        return created;
    }

    private record PendingGatewayPayment(
            InvoiceForm form, PaymentMethod method, long amount, String cashierUsername) {
    }

    /** Màn hình bán hàng gọi để xem trước khuyến mãi được áp dụng cho giỏ hàng hiện tại. */
    @GetMapping("/khuyen-mai/tinh-thu")
    @org.springframework.web.bind.annotation.ResponseBody
    public Map<String, Object> previewPromotions(
            @RequestParam(name = "productId", required = false) List<Long> productIds,
            @RequestParam(name = "quantity", required = false) List<String> quantities,
            @RequestParam(name = "unit", required = false) List<String> units,
            @RequestParam(name = "voucher", required = false) String voucher
    ) {
        List<InvoiceLineForm> lines = new ArrayList<>();
        int count = productIds == null ? 0 : productIds.size();
        for (int i = 0; i < count; i++) {
            Long productId = productIds.get(i);
            String quantityText = quantities != null && i < quantities.size() ? quantities.get(i) : null;
            if (productId == null || quantityText == null || quantityText.isBlank()) {
                continue;
            }
            InvoiceLineForm line = new InvoiceLineForm();
            line.setProductId(productId);
            try {
                line.setQuantity(new java.math.BigDecimal(quantityText.trim().replace(',', '.')));
            } catch (NumberFormatException exception) {
                continue;
            }
            line.setUnit(units != null && i < units.size() ? units.get(i) : null);
            lines.add(line);
        }
        Map<String, Object> result = new HashMap<>();
        try {
            var preview = hoaDonService.previewPromotions(lines, voucher);
            result.put("subtotal", preview.subtotal());
            result.put("discount", preview.discount());
            result.put("items", preview.items());
        } catch (IllegalArgumentException exception) {
            result.put("error", exception.getMessage());
            if (voucher != null && !voucher.isBlank()) {
                try {
                    var preview = hoaDonService.previewPromotions(lines, null);
                    result.put("subtotal", preview.subtotal());
                    result.put("discount", preview.discount());
                    result.put("items", preview.items());
                } catch (IllegalArgumentException ignored) {
                    // Giỏ hàng chưa hợp lệ (chưa chọn số lượng...), bỏ qua phần khuyến mãi.
                }
            }
        }
        return result;
    }

    @GetMapping("/bao-cao")
    public String baoCao(
            @RequestParam(required = false) LocalDate tuNgay,
            @RequestParam(required = false) LocalDate denNgay,
            @RequestParam(name = "banChay", defaultValue = "doanh-thu") String bestSellerSort,
            Model model
    ) {
        LocalDate today = LocalDate.now();
        LocalDate from = tuNgay == null ? today.withDayOfMonth(1) : tuNgay;
        LocalDate to = denNgay == null ? today : denNgay;
        model.addAttribute("tuNgay", from);
        model.addAttribute("denNgay", to);
        if (from.isAfter(to)) {
            model.addAttribute("errorMessage", "Từ ngày phải trước hoặc bằng đến ngày.");
            return "hoadon/baocao";
        }
        var summary = hoaDonService.summarize(from, to);
        var thuChi = thuChiService.summarize(from, to, null);
        model.addAttribute("summary", summary);
        model.addAttribute("thuChi", thuChi);
        model.addAttribute("netProfit", summary.grossProfit().doubleValue() + thuChi.net());

        model.addAttribute("revenueChart", hoaDonService.revenueChart(from, to));
        var vatRows = hoaDonService.vatReport(from, to);
        model.addAttribute("vatRows", vatRows.stream().anyMatch(row -> row.rate() != null) ? vatRows : List.of());
        model.addAttribute("vatTotal", vatRows.stream().mapToDouble(HoaDonService.VatReportRow::vat).sum());

        // Mặt hàng bán chạy: xếp theo doanh thu hoặc số lượng, lấy 10 mặt hàng đầu.
        boolean byQuantity = "so-luong".equals(bestSellerSort);
        List<ChiTietHoaDonRepository.ProductSales> sales = chiTietHoaDonRepository
                .findProductSales(from.atStartOfDay(), to.plusDays(1).atStartOfDay());
        // Hàng cân ký lưu theo gam: so sánh số lượng theo kg.
        Map<Long, MatHang> soldProducts = new HashMap<>();
        matHangService.findAllByIds(sales.stream().map(ChiTietHoaDonRepository.ProductSales::getProductId).toList())
                .forEach(product -> soldProducts.put(product.getMaMatHang(), product));
        java.util.function.ToDoubleFunction<ChiTietHoaDonRepository.ProductSales> quantityOf = row -> {
            double quantity = row.getQuantity() == null ? 0 : row.getQuantity();
            MatHang product = soldProducts.get(row.getProductId());
            return product == null ? quantity : quantity / product.getHeSoGia();
        };
        java.util.Comparator<ChiTietHoaDonRepository.ProductSales> order = byQuantity
                ? java.util.Comparator.comparingDouble(quantityOf)
                : java.util.Comparator.comparing(ChiTietHoaDonRepository.ProductSales::getRevenue);
        List<ChiTietHoaDonRepository.ProductSales> bestSellers = sales.stream()
                .sorted(order.reversed())
                .limit(10)
                .toList();
        Map<Long, String> bestSellerQuantity = new HashMap<>();
        for (ChiTietHoaDonRepository.ProductSales row : bestSellers) {
            MatHang product = soldProducts.get(row.getProductId());
            long quantity = row.getQuantity() == null ? 0 : row.getQuantity();
            bestSellerQuantity.put(row.getProductId(), product == null
                    ? quantity + " sản phẩm" : product.formatSoLuong((int) quantity));
        }
        model.addAttribute("bestSellerQuantity", bestSellerQuantity);
        double top = bestSellers.isEmpty() ? 0 : (byQuantity
                ? quantityOf.applyAsDouble(bestSellers.get(0)) : bestSellers.get(0).getRevenue());
        Map<Long, Integer> bestSellerPercent = new HashMap<>();
        for (ChiTietHoaDonRepository.ProductSales row : bestSellers) {
            double value = byQuantity ? quantityOf.applyAsDouble(row) : row.getRevenue();
            bestSellerPercent.put(row.getProductId(),
                    top <= 0 ? 0 : (int) Math.max(3, Math.round(value * 100 / top)));
        }
        model.addAttribute("bestSellers", bestSellers);
        model.addAttribute("bestSellerPercent", bestSellerPercent);
        model.addAttribute("banChay", byQuantity ? "so-luong" : "doanh-thu");
        return "hoadon/baocao";
    }

    @GetMapping("/{id}")
    public String chiTiet(
            @PathVariable Long id,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        try {
            var invoice = hoaDonService.findById(id);
            if (!isAdmin(session) && !isManager(session)
                    && (invoice.getThuNgan() == null
                    || !invoice.getThuNgan().getUsername().equalsIgnoreCase(currentUsername(session)))) {
                return "redirect:/khong-co-quyen";
            }
            model.addAttribute("hoaDon", invoice);
            var returnView = traHangService.view(id);
            model.addAttribute("returnView", returnView);
            model.addAttribute("canReturn", !invoice.isCancelled() && !returnView.fullyReturned()
                    && (isAdmin(session) || isManager(session) || isCashier(session)));
            model.addAttribute("exchange", traHangService.exchangeOf(invoice));
            model.addAttribute("vatInfo", thongTinXuatHoaDonRepository.findById(id).orElse(null));
            return "hoadon/chitiet";
        } catch (NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/hoa-don";
        }
    }

    /** Khách cần hóa đơn VAT: lưu tên công ty, mã số thuế để phát hành hóa đơn điện tử. */
    @PostMapping("/{id}/thong-tin-thue")
    public String luuThongTinThue(
            @PathVariable Long id,
            @RequestParam String tenDonVi,
            @RequestParam(defaultValue = "") String maSoThue,
            @RequestParam(defaultValue = "") String diaChi,
            @RequestParam(defaultValue = "") String email,
            @RequestParam(defaultValue = "") String soHoaDon,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        try {
            var invoice = hoaDonService.findById(id);
            if (!isAdmin(session) && !isManager(session)
                    && (invoice.getThuNgan() == null
                    || !invoice.getThuNgan().getUsername().equalsIgnoreCase(currentUsername(session)))) {
                return "redirect:/khong-co-quyen";
            }
            String taxCode = maSoThue.replaceAll("\\s", "");
            if (tenDonVi.isBlank()) {
                throw new IllegalArgumentException("Hãy nhập tên công ty hoặc người mua.");
            }
            if (!taxCode.isEmpty() && !taxCode.matches("\\d{10}(-\\d{3})?|\\d{12}")) {
                throw new IllegalArgumentException("Mã số thuế phải có 10 số, 10 số-3 số (chi nhánh) hoặc 12 số.");
            }
            if (!email.isBlank() && !email.trim().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
                throw new IllegalArgumentException("Email nhận hóa đơn không đúng.");
            }
            if (tenDonVi.length() > 255 || diaChi.length() > 255 || email.length() > 150 || soHoaDon.length() > 50) {
                throw new IllegalArgumentException("Thông tin nhập quá dài.");
            }
            var info = new com.vuhuutuan.Project.model.ThongTinXuatHoaDon();
            info.setInvoiceId(id);
            info.setCompanyName(tenDonVi.trim());
            info.setTaxCode(taxCode.isEmpty() ? null : taxCode);
            info.setAddress(diaChi.isBlank() ? null : diaChi.trim());
            info.setEmail(email.isBlank() ? null : email.trim());
            info.setIssuedNumber(soHoaDon.isBlank() ? null : soHoaDon.trim());
            info.setUpdatedAt(LocalDateTime.now());
            thongTinXuatHoaDonRepository.save(info);
            auditService.log("Thông tin hóa đơn VAT", "HĐ " + id, info.getCompanyName()
                    + (info.getTaxCode() == null ? "" : " · MST " + info.getTaxCode())
                    + (info.getIssuedNumber() == null ? "" : " · số HĐĐT " + info.getIssuedNumber()));
            redirectAttributes.addFlashAttribute("successMessage", "Đã lưu thông tin hóa đơn VAT của khách.");
        } catch (IllegalArgumentException | NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/hoa-don/" + id;
    }

    @PostMapping("/{id}/huy")
    public String huy(
            @PathVariable Long id,
            @RequestParam String reason,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        try {
            var cancelled = hoaDonService.cancelInvoice(id, reason, currentUsername(session));
            auditService.log("Hủy hóa đơn", "HĐ " + id, "Lý do: " + reason);
            StringBuilder message = new StringBuilder("Đã hủy hóa đơn, hoàn lại tồn kho và điều chỉnh điểm thưởng.");
            if (cancelled.isChiaThanhToan()) {
                message.append(" Trả lại khách: tiền mặt ")
                        .append(com.vuhuutuan.Project.service.AuditService.vnd(cancelled.getTienMat()))
                        .append(", chuyển khoản ")
                        .append(com.vuhuutuan.Project.service.AuditService.vnd(cancelled.getTienChuyenKhoan())).append(".");
                if (cancelled.getTienNo() > 0) {
                    message.append(" Đã xóa khoản nợ ")
                            .append(com.vuhuutuan.Project.service.AuditService.vnd(cancelled.getTienNo())).append(".");
                }
            }
            redirectAttributes.addFlashAttribute("successMessage", message.toString());

        } catch (IllegalArgumentException | IllegalStateException | NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/hoa-don/" + id;
    }

    private void addInvoiceOptions(Model model) {
        List<InvoiceLineForm> lines = new ArrayList<>();
        InvoiceLineForm initialLine = new InvoiceLineForm();
        initialLine.setQuantity(java.math.BigDecimal.ONE);
        lines.add(initialLine);
        InvoiceForm form = (InvoiceForm) model.getAttribute("invoiceForm");
        if (form == null) {
            form = new InvoiceForm();
        }
        if (form.getLines() == null || form.getLines().isEmpty()) {
            form.setLines(lines);
        }
        List<KhachHang> customers = khachHangService.findAll();
        List<MatHang> products = matHangService.findAvailable();
        LocalDateTime priceTime = LocalDateTime.now();
        Map<Long, Double> productPrices = new HashMap<>();
        for (MatHang product : products) {
            Double price = product.getGiaApDung(priceTime);
            productPrices.put(product.getMaMatHang(),
                    price != null && Double.isFinite(price) && price > 0 ? price : null);
        }
        model.addAttribute("khachHangs", customers);
        model.addAttribute("matHangs", products);
        model.addAttribute("anhMatHang", anhMatHangService.urls());
        model.addAttribute("giaMatHangs", productPrices);
        model.addAttribute("paymentMethods", Arrays.asList(PaymentMethod.values()));
        model.addAttribute("store", caiDatService.store());
        model.addAttribute("khachNo", khachNoService.balances());
        int redeemablePoints = 0;
        for (KhachHang customer : customers) {
            if (customer.getMaKhachHang().equals(form.getCustomerId())) {
                redeemablePoints = customer.getDiemThuong() == null ? 0 : customer.getDiemThuong();
                break;
            }
        }
        model.addAttribute("redeemablePoints", redeemablePoints);
        // Nhắc thu ngân mở ca trước khi bán để cuối ca đối chiếu được tiền trong két.
        SessionUser user = (SessionUser) org.springframework.web.context.request.RequestContextHolder
                .currentRequestAttributes().getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE,
                        org.springframework.web.context.request.RequestAttributes.SCOPE_SESSION);
        model.addAttribute("shiftOpen", user == null || !user.isCashier()
                || caThuNganService.openShift(user.id()).isPresent());
    }

    private boolean isAdmin(HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        return user != null && user.isAdmin();
    }

    private boolean isCashier(HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        return user != null && user.isCashier();
    }

    private boolean isManager(HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        return user != null && user.isManager();
    }

    private String currentUsername(HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
        return user == null ? "" : user.username();
    }
}
