package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.controller.InvoiceLineForm;
import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.model.ChiTietHoaDon;
import com.vuhuutuan.Project.model.HoaDon;
import com.vuhuutuan.Project.model.KhachHang;
import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.model.PaymentMethod;
import com.vuhuutuan.Project.model.ProductBatch;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.repository.HoaDonRepository;
import com.vuhuutuan.Project.repository.KhachHangRepository;
import com.vuhuutuan.Project.repository.MatHangRepository;
import com.vuhuutuan.Project.repository.ProductBatchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.TreeMap;

@Service
public class HoaDonService {
    private static final BigDecimal POINT_REDEMPTION_VALUE = BigDecimal.valueOf(1_000);
    private static final BigDecimal POINT_EARNING_THRESHOLD = BigDecimal.valueOf(10_000);

    private final HoaDonRepository hoaDonRepository;
    private final KhachHangRepository khachHangRepository;
    private final MatHangRepository matHangRepository;
    private final ProductBatchRepository productBatchRepository;
    private final AppUserRepository appUserRepository;
    private final com.vuhuutuan.Project.repository.TraHangRepository traHangRepository;
    private final KhuyenMaiService khuyenMaiService;
    private final KhachNoService khachNoService;
    private final CaiDatService caiDatService;

    /** Phần trả bằng chuyển khoản và phần ghi nợ khi khách trả nhiều cách; phần còn lại là tiền mặt. */
    public record PaymentSplit(Double transfer, Double debt) {
        static final PaymentSplit NONE = new PaymentSplit(null, null);
    }

    public HoaDonService(

            HoaDonRepository hoaDonRepository,
            KhachHangRepository khachHangRepository,
            MatHangRepository matHangRepository,
            ProductBatchRepository productBatchRepository,
            AppUserRepository appUserRepository,
            com.vuhuutuan.Project.repository.TraHangRepository traHangRepository,
            KhuyenMaiService khuyenMaiService,
            KhachNoService khachNoService,
            CaiDatService caiDatService
    ) {
        this.caiDatService = caiDatService;
        this.khachNoService = khachNoService;
        this.traHangRepository = traHangRepository;

        this.khuyenMaiService = khuyenMaiService;
        this.hoaDonRepository = hoaDonRepository;
        this.khachHangRepository = khachHangRepository;
        this.matHangRepository = matHangRepository;
        this.productBatchRepository = productBatchRepository;
        this.appUserRepository = appUserRepository;
    }

    public List<HoaDon> findAll() {
        return hoaDonRepository.findAllByOrderByThoiGianThanhToanDesc();
    }

    @Transactional(readOnly = true)
    public Page<HoaDon> searchHistory(
            Long invoiceId,
            String customerName,
            LocalDateTime fromTime,
            LocalDateTime untilTime,
            Boolean cancelled,
            Pageable pageable
    ) {
        return hoaDonRepository.searchHistory(
                invoiceId, customerName, fromTime, untilTime, cancelled, pageable);
    }

    @Transactional(readOnly = true)
    public HoaDon findById(Long id) {
        return hoaDonRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy hóa đơn."));
    }

    @Transactional(readOnly = true)
    public HoaDon findByPaymentTransId(String paymentTransId) {
        return paymentTransId == null ? null : hoaDonRepository.findByPaymentTransId(paymentTransId).orElse(null);
    }

    @Transactional
    public HoaDon createInvoice(
            Long customerId,
            List<InvoiceLineForm> requestedLines,
            Integer requestedPoints,
            PaymentMethod paymentMethod,
            Double cashTendered,
            boolean nonCashPaymentConfirmed,
            String cashierUsername,
            String voucherCode
    ) {
        return createInvoice(customerId, requestedLines, requestedPoints, paymentMethod, cashTendered,
                nonCashPaymentConfirmed, cashierUsername, voucherCode, PaymentSplit.NONE);
    }

    @Transactional
    public HoaDon createInvoice(
            Long customerId,
            List<InvoiceLineForm> requestedLines,
            Integer requestedPoints,
            PaymentMethod paymentMethod,
            Double cashTendered,
            boolean nonCashPaymentConfirmed,
            String cashierUsername,
            String voucherCode,
            PaymentSplit split
    ) {
        if (paymentMethod == PaymentMethod.MOMO || paymentMethod == PaymentMethod.ZALOPAY) {

            throw new IllegalArgumentException(
                    "Hóa đơn " + paymentMethod.getDisplayName() + " phải được thanh toán qua cổng thanh toán.");
        }
        return saveInvoice(customerId, requestedLines, requestedPoints, paymentMethod,
                cashTendered, nonCashPaymentConfirmed, cashierUsername, null, null, voucherCode, split, null);

    }

    /**
     * Hóa đơn bán lúc mất mạng (bản .exe): khách đã trả tiền theo giá trên máy lúc đó, nên ghi đúng giờ bán
     * và đúng giá đã thu, không tính khuyến mãi. Mã "MATMANG-..." chống ghi trùng khi gửi lại.
     */
    public record OfflineSale(String id, LocalDateTime soldAt, Map<Long, Double> prices) {
    }

    public static final String OFFLINE_PREFIX = "MATMANG-";

    @Transactional
    public HoaDon createOfflineInvoice(
            List<InvoiceLineForm> requestedLines,
            PaymentMethod paymentMethod,
            Double cashTendered,
            String cashierUsername,
            OfflineSale sale
    ) {
        if (paymentMethod != PaymentMethod.TIEN_MAT && paymentMethod != PaymentMethod.CHUYEN_KHOAN) {
            throw new IllegalArgumentException("Lúc mất mạng chỉ nhận tiền mặt hoặc chuyển khoản.");
        }
        if (sale == null || sale.id() == null || !sale.id().matches("[0-9a-f]{32}") || sale.soldAt() == null) {
            throw new IllegalArgumentException("Hóa đơn lúc mất mạng thiếu mã hoặc giờ bán.");
        }
        String transId = OFFLINE_PREFIX + sale.id();
        var existing = hoaDonRepository.findByPaymentTransId(transId);
        if (existing.isPresent()) {
            return existing.get();
        }
        return saveInvoice(null, requestedLines, 0, paymentMethod, cashTendered,
                paymentMethod == PaymentMethod.CHUYEN_KHOAN, cashierUsername, null, transId, null,
                PaymentSplit.NONE, sale);
    }

    /**
     * Lập hóa đơn sau khi cổng thanh toán (MoMo, ZaloPay) báo giao dịch thành công. Số tiền tính lại
     * lúc lưu phải bằng số tiền khách đã trả; nếu khác (giá hoặc tồn kho đã đổi), toàn bộ giao dịch
     * được hủy bỏ. Gọi lại với cùng mã giao dịch trả về hóa đơn đã lập, không lập hóa đơn thứ hai.
     */
    @Transactional
    public HoaDon createGatewayInvoice(
            Long customerId,
            List<InvoiceLineForm> requestedLines,
            Integer requestedPoints,
            String cashierUsername,
            PaymentMethod paymentMethod,
            long paidAmount,
            String transId,
            String voucherCode
    ) {
        if (paymentMethod != PaymentMethod.MOMO && paymentMethod != PaymentMethod.ZALOPAY) {
            throw new IllegalArgumentException("Phương thức không phải cổng thanh toán.");
        }
        if (transId == null || transId.isBlank()) {
            throw new IllegalArgumentException("Thiếu mã giao dịch của cổng thanh toán.");
        }
        var existing = hoaDonRepository.findByPaymentTransId(transId);
        if (existing.isPresent()) {
            return existing.get();
        }
        return saveInvoice(customerId, requestedLines, requestedPoints, paymentMethod,
                null, true, cashierUsername, BigDecimal.valueOf(paidAmount), transId, voucherCode, PaymentSplit.NONE, null);

    }

    /** Tính số tiền khách cần trả (chưa lưu, chưa trừ kho) để tạo yêu cầu thanh toán qua cổng. */
    @Transactional(readOnly = true)
    public long quoteAmountDue(Long customerId, List<InvoiceLineForm> requestedLines, Integer requestedPoints,
                               String voucherCode) {
        requestedPoints = normalizePoints(customerId, requestedPoints);
        // customerId == null: khách lẻ, không tích và không dùng điểm.
        KhachHang customer = customerId == null ? null : khachHangRepository.findById(customerId)
                .orElseThrow(() -> new IllegalArgumentException("Khách hàng không tồn tại."));
        if (requestedLines == null || requestedLines.isEmpty()) {
            throw new IllegalArgumentException("Hóa đơn cần ít nhất một mặt hàng.");
        }
        LocalDateTime now = LocalDateTime.now();
        Map<Long, Integer> quantities = collectQuantities(requestedLines);
        Map<Long, MatHang> products = new LinkedHashMap<>();
        for (Long id : quantities.keySet()) {
            MatHang product = matHangRepository.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Có mặt hàng không còn tồn tại."));
            if (product.isDeleted()) {
                throw new IllegalArgumentException("Không thể bán mặt hàng đã bị xóa.");
            }
            if (product.getQuantityInStock() == null || product.getQuantityInStock() < quantities.get(id)) {
                throw new IllegalArgumentException(
                        "Không đủ tồn kho cho mặt hàng \"" + product.getTenMatHang() + "\".");
            }
            products.put(id, product);
        }
        Pricing pricing = price(quantities, products, now);
        KhuyenMaiService.Result promotions = khuyenMaiService.evaluate(
                quantities, pricing.unitPrices(), pricing.subtotal(), voucherCode, now);
        BigDecimal afterPromotions = pricing.subtotal().subtract(promotions.discount());
        int availablePoints = availablePoints(customer);
        if (requestedPoints > availablePoints) {
            throw new IllegalArgumentException("Khách hàng không đủ điểm thưởng.");
        }
        BigDecimal discount = POINT_REDEMPTION_VALUE.multiply(BigDecimal.valueOf(requestedPoints));
        if (discount.compareTo(afterPromotions) > 0) {
            throw new IllegalArgumentException("Số điểm dùng vượt quá số tiền còn phải trả.");
        }
        BigDecimal amountDue = afterPromotions.subtract(discount).setScale(2, RoundingMode.HALF_UP);
        if (amountDue.stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException("Cổng thanh toán chỉ nhận số tiền nguyên đồng.");
        }
        return amountDue.longValueExact();
    }

    /** Xem trước khuyến mãi cho giỏ hàng đang lập (màn hình bán hàng gọi khi thay đổi hàng hoặc mã giảm giá). */
    @Transactional(readOnly = true)
    public PromotionPreview previewPromotions(List<InvoiceLineForm> requestedLines, String voucherCode) {
        Map<Long, Integer> quantities = collectQuantities(requestedLines);
        Map<Long, MatHang> products = new LinkedHashMap<>();
        for (Long id : quantities.keySet()) {
            matHangRepository.findById(id).ifPresent(product -> products.put(id, product));
        }
        quantities.keySet().retainAll(products.keySet());
        LocalDateTime now = LocalDateTime.now();
        Pricing pricing = price(quantities, products, now);
        KhuyenMaiService.Result result = khuyenMaiService.evaluate(
                quantities, pricing.unitPrices(), pricing.subtotal(), voucherCode, now);
        return new PromotionPreview(pricing.subtotal().doubleValue(), result.discount().doubleValue(),
                result.applied().stream().map(item -> new PromotionLine(item.description(), item.amount().doubleValue())).toList());
    }

    public record PromotionLine(String description, double amount) {
    }

    public record PromotionPreview(double subtotal, double discount, List<PromotionLine> items) {
    }

    private record Pricing(Map<Long, BigDecimal> unitPrices, Map<Long, BigDecimal> lineTotals, BigDecimal subtotal) {
    }

    /** Giá 1 đơn vị lưu kho và thành tiền từng mặt hàng; hàng cân ký làm tròn thành tiền tới đồng. */
    private static Pricing price(Map<Long, Integer> quantities, Map<Long, MatHang> products, LocalDateTime time) {
        return price(quantities, products, time, null);
    }

    /** fixedPrices: giá đã thu theo đơn vị tính giá (đ/kg với hàng cân ký), dùng cho hóa đơn lúc mất mạng. */
    private static Pricing price(Map<Long, Integer> quantities, Map<Long, MatHang> products, LocalDateTime time,
                                 Map<Long, Double> fixedPrices) {
        Map<Long, BigDecimal> unitPrices = new LinkedHashMap<>();
        Map<Long, BigDecimal> lineTotals = new LinkedHashMap<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
            MatHang product = products.get(entry.getKey());
            Double priceValue = fixedPrices != null ? fixedPrices.get(entry.getKey()) : product.getGiaApDung(time);
            if (priceValue == null || !Double.isFinite(priceValue) || priceValue <= 0) {
                throw new IllegalArgumentException(
                        "Mặt hàng \"" + product.getTenMatHang() + "\" chưa có giá bán hợp lệ.");
            }
            BigDecimal unitPrice = BigDecimal.valueOf(priceValue).setScale(2, RoundingMode.HALF_UP)
                    .divide(BigDecimal.valueOf(product.getHeSoGia()), 6, RoundingMode.HALF_UP);
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(entry.getValue()));
            lineTotal = product.isBanTheoCan() ? lineTotal.setScale(0, RoundingMode.HALF_UP)
                    : lineTotal.setScale(2, RoundingMode.HALF_UP);
            unitPrices.put(entry.getKey(), unitPrice);
            lineTotals.put(entry.getKey(), lineTotal);
            subtotal = subtotal.add(lineTotal);
        }
        return new Pricing(unitPrices, lineTotals, subtotal);
    }

    private HoaDon saveInvoice(
            Long customerId,
            List<InvoiceLineForm> requestedLines,
            Integer requestedPoints,
            PaymentMethod paymentMethod,
            Double cashTendered,
            boolean nonCashPaymentConfirmed,
            String cashierUsername,
            BigDecimal expectedAmount,
            String paymentTransId,
            String voucherCode,
            PaymentSplit split,
            OfflineSale offline
    ) {
        if (paymentMethod == null) {
            throw new IllegalArgumentException("Vui lòng chọn phương thức thanh toán.");
        }
        BigDecimal transferPart = splitAmount(split.transfer(), "Số tiền chuyển khoản không hợp lệ.");
        BigDecimal debtPart = splitAmount(split.debt(), "Số tiền ghi nợ không hợp lệ.");
        if (paymentMethod != PaymentMethod.TIEN_MAT && transferPart.add(debtPart).signum() > 0) {
            throw new IllegalArgumentException("Muốn trả nhiều cách hoặc mua nợ, hãy chọn phương thức Tiền mặt.");
        }
        if (transferPart.signum() > 0 && !nonCashPaymentConfirmed) {
            throw new IllegalArgumentException("Hãy xác nhận đã nhận được tiền chuyển khoản.");
        }
        if (debtPart.signum() > 0 && !caiDatService.store().allowDebt()) {
            throw new IllegalArgumentException("Cửa hàng không cho khách mua nợ. Quản trị viên bật ở Hệ thống → Cài đặt cửa hàng nếu cần.");
        }
        if (debtPart.signum() > 0 && customerId == null) {
            throw new IllegalArgumentException("Khách lẻ không mua nợ được. Hãy chọn khách thành viên để ghi nợ.");
        }

        if (paymentMethod != PaymentMethod.TIEN_MAT && !nonCashPaymentConfirmed) {
            throw new IllegalArgumentException("Hãy xác nhận giao dịch ngoài hệ thống đã nhận thành công.");
        }
        requestedPoints = normalizePoints(customerId, requestedPoints);

        // customerId == null: khách lẻ, không tích và không dùng điểm.
        KhachHang customer = customerId == null ? null : khachHangRepository.findByIdForUpdate(customerId)
                .orElseThrow(() -> new IllegalArgumentException("Khách hàng không tồn tại."));
        AppUser cashier = appUserRepository.findByUsernameIgnoreCase(cashierUsername)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thu ngân đăng nhập."));
        if (requestedLines == null || requestedLines.isEmpty()) {
            throw new IllegalArgumentException("Hóa đơn cần ít nhất một mặt hàng.");
        }

        // Khóa mặt hàng trước khi đọc tồn kho để hai quầy bán cùng lúc không trừ quá số hàng có.
        Map<Long, MatHang> lockedProducts = new LinkedHashMap<>();
        requestedLines.stream()
                .filter(line -> line != null && line.getProductId() != null)
                .map(InvoiceLineForm::getProductId)
                .distinct()
                .sorted(Comparator.naturalOrder())
                .forEach(id -> lockedProducts.put(id, matHangRepository.findByIdForUpdate(id)
                        .orElseThrow(() -> new IllegalArgumentException("Có mặt hàng không còn tồn tại."))));
        Map<Long, Integer> quantitiesByProduct = collectQuantities(requestedLines);
        if (lockedProducts.values().stream().anyMatch(MatHang::isDeleted)) {
            throw new IllegalArgumentException("Không thể bán mặt hàng đã bị xóa.");
        }

        // Cột DATETIME làm tròn lên có thể thành giờ tương lai và lọt khỏi số liệu ca đang xem.
        LocalDateTime paidAt = (offline != null ? offline.soldAt() : LocalDateTime.now())
                .truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        HoaDon invoice = new HoaDon();
        invoice.setKhachHang(customer);
        invoice.setThuNgan(cashier);
        invoice.setThoiGianThanhToan(paidAt);
        invoice.setPhuongThucThanhToan(paymentMethod);
        invoice.setDiemThuongDung(requestedPoints);

        List<ChiTietHoaDon> details = new ArrayList<>();
        Pricing pricing = price(quantitiesByProduct, lockedProducts, paidAt, offline == null ? null : offline.prices());
        BigDecimal subtotal = pricing.subtotal();
        for (Map.Entry<Long, Integer> entry : quantitiesByProduct.entrySet()) {
            MatHang product = lockedProducts.get(entry.getKey());
            int requestedQuantity = entry.getValue();
            if (product.getQuantityInStock() == null || product.getQuantityInStock() < requestedQuantity) {
                throw new IllegalArgumentException(
                        "Không đủ tồn kho cho mặt hàng \"" + product.getTenMatHang() + "\"."
                );
            }

            BigDecimal unitPrice = pricing.unitPrices().get(entry.getKey());

            List<ProductBatch> batches = productBatchRepository.findSellableBatchesForUpdate(
                    product.getMaMatHang(), paidAt.toLocalDate());
            int sellableQuantity = batches.stream().mapToInt(ProductBatch::getRemainingQuantity).sum();
            if (sellableQuantity < requestedQuantity) {
                throw new IllegalArgumentException(
                        "Không đủ hàng chưa hết hạn cho mặt hàng \"" + product.getTenMatHang() + "\"."
                );
            }

            int remainingToAllocate = requestedQuantity;
            for (ProductBatch batch : batches) {
                if (remainingToAllocate == 0) {
                    break;
                }
                int allocated = Math.min(remainingToAllocate, batch.getRemainingQuantity());
                batch.setRemainingQuantity(batch.getRemainingQuantity() - allocated);
                productBatchRepository.save(batch);

                ChiTietHoaDon detail = new ChiTietHoaDon();
                detail.setHoaDon(invoice);
                detail.setMatHang(product);
                detail.setLoHang(batch);
                detail.setSoLuong(allocated);
                detail.setGiaTaiThoiDiem(unitPrice.doubleValue());
                detail.setGiaVonTaiThoiDiem(batch.getUnitCost());
                detail.setThueSuat(product.getThueSuat());
                details.add(detail);
                remainingToAllocate -= allocated;
            }

            product.setQuantityInStock(product.getQuantityInStock() - requestedQuantity);
        }

        KhuyenMaiService.Result promotions = offline != null ? KhuyenMaiService.Result.none()
                : khuyenMaiService.evaluate(quantitiesByProduct, pricing.unitPrices(), subtotal, voucherCode, paidAt);
        khuyenMaiService.consume(promotions, paidAt);
        BigDecimal afterPromotions = subtotal.subtract(promotions.discount());

        int availablePoints = availablePoints(customer);
        if (requestedPoints > availablePoints) {
            throw new IllegalArgumentException("Khách hàng không đủ điểm thưởng.");
        }
        BigDecimal discount = POINT_REDEMPTION_VALUE.multiply(BigDecimal.valueOf(requestedPoints));
        if (discount.compareTo(afterPromotions) > 0) {
            throw new IllegalArgumentException("Số điểm dùng vượt quá số tiền còn phải trả.");
        }

        BigDecimal amountDue = afterPromotions.subtract(discount).setScale(2, RoundingMode.HALF_UP);
        BigDecimal tendered;
        BigDecimal change;
        if (paymentMethod == PaymentMethod.TIEN_MAT) {
            BigDecimal cashDue = amountDue.subtract(transferPart).subtract(debtPart);
            if (cashDue.signum() < 0) {
                throw new IllegalArgumentException(
                        "Tiền chuyển khoản và ghi nợ cộng lại nhiều hơn số khách cần trả. Hãy nhập lại.");
            }
            boolean split100 = cashDue.signum() == 0 && transferPart.add(debtPart).signum() > 0;
            if (split100 && cashTendered == null) {
                cashTendered = 0.0;
            }
            if (cashTendered == null || !Double.isFinite(cashTendered) || cashTendered < 0) {
                throw new IllegalArgumentException("Vui lòng nhập số tiền khách đưa.");
            }
            tendered = BigDecimal.valueOf(cashTendered).setScale(2, RoundingMode.HALF_UP);
            if (tendered.compareTo(cashDue) < 0) {
                throw new IllegalArgumentException("Tiền khách đưa chưa đủ thanh toán.");
            }
            change = tendered.subtract(cashDue);
            invoice.setTienChuyenKhoan(transferPart.doubleValue());
            invoice.setTienNo(debtPart.doubleValue());

        } else {
            tendered = amountDue;
            change = BigDecimal.ZERO;
        }

        if (expectedAmount != null && amountDue.compareTo(expectedAmount) != 0) {
            throw new IllegalArgumentException("Số tiền hóa đơn đã thay đổi so với số tiền khách đã trả qua cổng thanh toán.");
        }

        int earnedPoints = 0;
        if (customer != null) {
            earnedPoints = amountDue.divide(POINT_EARNING_THRESHOLD, 0, RoundingMode.DOWN).intValueExact();
            customer.setDiemThuong(Math.addExact(availablePoints - requestedPoints, earnedPoints));
        }
        invoice.setDiemThuongCong(earnedPoints);
        invoice.setTongTien(amountDue.doubleValue());
        invoice.setVatAmount(ThueGtgt.breakdown(details, amountDue.doubleValue()).stream()
                .mapToDouble(ThueGtgt.Row::vat).sum());
        invoice.setTienKhachTra(tendered.doubleValue());
        invoice.setTienThua(change.doubleValue());
        invoice.setChiTiet(details);
        invoice.setPaymentTransId(paymentTransId);
        invoice.setPromotionDiscount(promotions.discount().doubleValue());
        String promoText = promotions.describe();
        invoice.setPromotionDetails(promoText.isEmpty() ? null
                : promoText.length() > 500 ? promoText.substring(0, 497) + "..." : promoText);
        invoice.setVoucherCode(promotions.voucherCode());
        return hoaDonRepository.save(invoice);
    }

    /** Tiền chuyển khoản hoặc ghi nợ, làm tròn tới đồng; bỏ trống coi như 0. */
    private static BigDecimal splitAmount(Double value, String message) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (!Double.isFinite(value) || value < 0 || value > 1e12) {
            throw new IllegalArgumentException(message);
        }
        return BigDecimal.valueOf(Math.round(value));
    }

    /** Khách lẻ không có điểm: bỏ trống coi như 0, nhập số điểm lớn hơn 0 thì báo lỗi. */

    private static int normalizePoints(Long customerId, Integer requestedPoints) {
        int points = requestedPoints == null ? 0 : requestedPoints;
        if (points < 0) {
            throw new IllegalArgumentException("Số điểm dùng không hợp lệ.");
        }
        if (customerId == null && points > 0) {
            throw new IllegalArgumentException("Khách lẻ không có điểm thưởng để sử dụng.");
        }
        return points;
    }

    private static int availablePoints(KhachHang customer) {
        return customer == null || customer.getDiemThuong() == null ? 0 : customer.getDiemThuong();
    }

    /** READ_COMMITTED: đọc đúng số nợ mới nhất sau khi khóa dòng khách hàng. */
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public HoaDon cancelInvoice(Long invoiceId, String reason, String managerUsername) {

        String normalizedReason = reason == null ? "" : reason.trim();
        if (normalizedReason.isEmpty() || normalizedReason.length() > 500) {
            throw new IllegalArgumentException("Vui lòng nhập lý do hủy (tối đa 500 ký tự).");
        }

        HoaDon invoice = hoaDonRepository.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy hóa đơn."));
        if (invoice.isCancelled()) {
            throw new IllegalStateException("Hóa đơn này đã được hủy trước đó.");
        }
        if (traHangRepository.existsByInvoice(invoice)) {
            throw new IllegalStateException(
                    "Hóa đơn đã có phiếu trả hàng nên không thể hủy. Hãy dùng chức năng Trả hàng cho phần hàng còn lại.");
        }
        if (invoice.getChiTiet() == null || invoice.getChiTiet().isEmpty()) {
            throw new IllegalStateException("Không thể hủy hóa đơn không có chi tiết hàng hóa.");
        }
        if (invoice.getChiTiet().stream().anyMatch(detail -> detail.getLoHang() == null)) {
            throw new IllegalStateException(
                    "Không thể hoàn kho an toàn cho hóa đơn cũ không lưu thông tin lô hàng."
            );
        }

        KhachHang customer = invoice.getKhachHang() == null ? null
                : khachHangRepository.findByIdForUpdate(invoice.getKhachHang().getMaKhachHang())
                        .orElseThrow(() -> new IllegalStateException("Không tìm thấy khách hàng của hóa đơn."));
        if (customer != null && invoice.getTienNo() > 0
                && khachNoService.balance(customer.getMaKhachHang()) < invoice.getTienNo()) {
            throw new IllegalStateException("Không thể hủy: khách đã trả nợ cho hóa đơn này. "
                    + "Hãy hủy phiếu thu nợ ở trang Khách nợ trước, hoặc dùng chức năng Trả hàng.");
        }
        AppUser manager = appUserRepository.findByUsernameIgnoreCase(managerUsername)

                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản quản lý."));

        Map<Long, MatHang> lockedProducts = new LinkedHashMap<>();
        invoice.getChiTiet().stream()
                .map(detail -> detail.getMatHang().getMaMatHang())
                .distinct()
                .sorted()
                .forEach(id -> lockedProducts.put(id, matHangRepository.findByIdForUpdate(id)
                        .orElseThrow(() -> new IllegalStateException("Không tìm thấy mặt hàng trong hóa đơn."))));

        Map<Long, Integer> returnedByBatch = new LinkedHashMap<>();
        Map<Long, Integer> returnedByProduct = new LinkedHashMap<>();
        for (ChiTietHoaDon detail : invoice.getChiTiet()) {
            int quantity = detail.getSoLuong() == null ? 0 : detail.getSoLuong();
            if (quantity <= 0) {
                throw new IllegalStateException("Chi tiết hóa đơn có số lượng không hợp lệ.");
            }
            Long batchId = detail.getLoHang().getId();
            Long productId = detail.getMatHang().getMaMatHang();
            if (!productId.equals(detail.getLoHang().getProduct().getMaMatHang())) {
                throw new IllegalStateException("Lô hàng không khớp mặt hàng trong hóa đơn.");
            }
            returnedByBatch.merge(batchId, quantity, Math::addExact);
            returnedByProduct.merge(productId, quantity, Math::addExact);
        }

        for (Map.Entry<Long, Integer> returned : returnedByBatch.entrySet()) {
            ProductBatch batch = productBatchRepository.findByIdForUpdate(returned.getKey())
                    .orElseThrow(() -> new IllegalStateException("Không tìm thấy lô hàng cần hoàn kho."));
            if (!returnedByProduct.containsKey(batch.getProduct().getMaMatHang())) {
                throw new IllegalStateException("Lô hàng không khớp mặt hàng trong hóa đơn.");
            }
            batch.setRemainingQuantity(Math.addExact(batch.getRemainingQuantity(), returned.getValue()));
        }
        for (Map.Entry<Long, Integer> returned : returnedByProduct.entrySet()) {
            MatHang product = lockedProducts.get(returned.getKey());
            int stock = product.getQuantityInStock() == null ? 0 : product.getQuantityInStock();
            product.setQuantityInStock(Math.addExact(stock, returned.getValue()));
        }

        if (customer != null) {
            int balance = customer.getDiemThuong() == null ? 0 : customer.getDiemThuong();
            int pointsEarned = invoice.getDiemThuongCong() == null ? 0 : invoice.getDiemThuongCong();
            int pointsRedeemed = invoice.getDiemThuongDung() == null ? 0 : invoice.getDiemThuongDung();
            long adjustedBalance = (long) balance - pointsEarned + pointsRedeemed;
            if (adjustedBalance < 0) {
                throw new IllegalStateException(
                        "Không thể hủy: khách hàng đã dùng số điểm được cộng từ hóa đơn này."
                );
            }
            customer.setDiemThuong(Math.toIntExact(adjustedBalance));
        }

        khuyenMaiService.releaseVoucher(invoice.getVoucherCode());
        invoice.setCancelled(true);
        invoice.setCancelledAt(LocalDateTime.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        invoice.setCancelledBy(manager);
        invoice.setCancellationReason(normalizedReason);
        return hoaDonRepository.save(invoice);
    }

    /** Gộp các dòng hàng theo mặt hàng, đổi số lượng nhập (kg, thùng...) sang đơn vị lưu kho. */
    private Map<Long, Integer> collectQuantities(List<InvoiceLineForm> requestedLines) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        Set<Long> uniqueProducts = new HashSet<>();
        if (requestedLines == null) {
            requestedLines = List.of();
        }
        for (InvoiceLineForm line : requestedLines) {
            if (line == null || (line.getProductId() == null && line.getQuantity() == null)) {
                continue;
            }
            if (line.getProductId() == null || line.getQuantity() == null || line.getQuantity().signum() <= 0) {
                throw new IllegalArgumentException("Mỗi mặt hàng được chọn phải có số lượng lớn hơn 0.");
            }
            if (!uniqueProducts.add(line.getProductId())) {
                throw new IllegalArgumentException("Không chọn trùng mặt hàng trong cùng hóa đơn.");
            }
            MatHang product = matHangRepository.findById(line.getProductId())
                    .orElseThrow(() -> new IllegalArgumentException("Có mặt hàng không còn tồn tại."));
            int baseQuantity;
            try {
                baseQuantity = product.parseSoLuong(line.getQuantity().toPlainString(), line.isBulkUnit());
            } catch (ArithmeticException exception) {
                throw new IllegalArgumentException("Số lượng của \"" + product.getTenMatHang() + "\" quá lớn.");
            }
            if (baseQuantity <= 0) {
                throw new IllegalArgumentException("Mỗi mặt hàng được chọn phải có số lượng lớn hơn 0.");
            }
            quantities.put(line.getProductId(), baseQuantity);
        }
        if (quantities.isEmpty()) {
            throw new IllegalArgumentException("Hóa đơn cần ít nhất một mặt hàng.");
        }
        return quantities;
    }

    /** Thuế đầu ra theo từng mức thuế suất, đã trừ hàng khách trả lại trong kỳ. */
    public record VatReportRow(Integer rate, double salesGross, double returnGross, double gross, double net, double vat) {
        public String label() {
            return rate == null ? "Không tính thuế" : rate + "%";
        }
    }

    @Transactional(readOnly = true)
    public List<VatReportRow> vatReport(LocalDate from, LocalDate to) {
        Map<Integer, double[]> byRate = new TreeMap<>(Comparator.nullsFirst(Comparator.naturalOrder()));
        for (HoaDon invoice : paidInvoices(from, to)) {
            if (invoice.getChiTiet() == null || invoice.getChiTiet().isEmpty()) {
                continue;
            }
            for (ThueGtgt.Row row : ThueGtgt.breakdown(invoice.getChiTiet(), invoice.getTongTien())) {
                double[] sums = byRate.computeIfAbsent(row.rate(), ignored -> new double[3]);
                sums[0] += row.gross();
                sums[2] += row.vat();
            }
        }
        for (Object[] row : traHangRepository.sumRefundsByVatRate(from.atStartOfDay(), to.plusDays(1).atStartOfDay())) {
            Integer rate = (Integer) row[0];
            double refund = ((Number) row[1]).doubleValue();
            double[] sums = byRate.computeIfAbsent(rate, ignored -> new double[3]);
            sums[1] += refund;
            sums[2] -= ThueGtgt.vatOf(refund, rate);
        }
        List<VatReportRow> rows = new ArrayList<>();
        byRate.forEach((rate, sums) -> {
            double gross = sums[0] - sums[1];
            rows.add(new VatReportRow(rate, sums[0], sums[1], gross, gross - sums[2], sums[2]));
        });
        return rows;
    }

    @Transactional(readOnly = true)
    public SalesSummary summarize(LocalDate from, LocalDate to) {
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime endExclusive = to.plusDays(1).atStartOfDay();
        List<HoaDon> invoices = paidInvoices(from, to);

        BigDecimal revenue = invoices.stream()
                .map(HoaDon::getTongTien)
                .filter(total -> total != null)
                .map(BigDecimal::valueOf)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal cost = invoices.stream()
                .filter(invoice -> invoice.getChiTiet() != null)
                .flatMap(invoice -> invoice.getChiTiet().stream())
                .filter(detail -> detail.getGiaVonTaiThoiDiem() != null)
                .map(detail -> BigDecimal.valueOf(detail.getGiaVonTaiThoiDiem())
                        .multiply(BigDecimal.valueOf(detail.getSoLuong())))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal costedRevenue = BigDecimal.ZERO;
        for (HoaDon invoice : invoices) {
            if (invoice.getChiTiet() == null || invoice.getTongTien() == null) {
                continue;
            }
            BigDecimal invoiceGross = invoice.getChiTiet().stream()
                    .filter(detail -> detail.getGiaTaiThoiDiem() != null)
                    .map(detail -> BigDecimal.valueOf(detail.getGiaTaiThoiDiem())
                            .multiply(BigDecimal.valueOf(detail.getSoLuong())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal costedGross = invoice.getChiTiet().stream()
                    .filter(detail -> detail.getGiaVonTaiThoiDiem() != null
                            && detail.getGiaTaiThoiDiem() != null)
                    .map(detail -> BigDecimal.valueOf(detail.getGiaTaiThoiDiem())
                            .multiply(BigDecimal.valueOf(detail.getSoLuong())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (invoiceGross.signum() > 0) {
                costedRevenue = costedRevenue.add(costedGross
                        .multiply(BigDecimal.valueOf(invoice.getTongTien()))
                        .divide(invoiceGross, 2, RoundingMode.HALF_UP));
            }
        }
        costedRevenue = costedRevenue.setScale(2, RoundingMode.HALF_UP);
        long detailsWithoutCost = invoices.stream()
                .filter(invoice -> invoice.getChiTiet() != null)
                .flatMap(invoice -> invoice.getChiTiet().stream())
                .filter(detail -> detail.getGiaVonTaiThoiDiem() == null)
                .count();
        Map<String, List<HoaDon>> invoicesByCashier = new TreeMap<>();
        for (HoaDon invoice : invoices) {
            String cashierName = invoice.getThuNgan() == null
                    ? "Không lưu (hóa đơn cũ)" : invoice.getThuNgan().getUsername();
            invoicesByCashier.computeIfAbsent(cashierName, ignored -> new ArrayList<>()).add(invoice);
        }
        List<CashierSales> cashierSales = invoicesByCashier.entrySet().stream()
                .map(entry -> {
                    AppUser cashier = entry.getValue().getFirst().getThuNgan();
                    String displayName = cashier == null ? entry.getKey() : cashier.getFullName();
                    if (displayName == null || displayName.isBlank()) {
                        displayName = entry.getKey();
                    }
                    return new CashierSales(
                            displayName,
                            entry.getValue().size(),
                            entry.getValue().stream()
                                    .map(HoaDon::getTongTien)
                                    .filter(total -> total != null)
                                    .map(BigDecimal::valueOf)
                                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    );
                })
                .toList();
        // Hàng khách trả lại trong kỳ: trừ khỏi doanh thu, giá vốn của hàng trả được cộng lại vào kho.
        BigDecimal refunds = BigDecimal.valueOf(traHangRepository.sumRefunds(start, endExclusive))
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal returnedCost = BigDecimal.valueOf(traHangRepository.sumReturnedCost(start, endExclusive))
                .setScale(2, RoundingMode.HALF_UP);
        long returnCount = traHangRepository.countReturns(start, endExclusive);
        BigDecimal grossProfit = costedRevenue.subtract(cost).subtract(refunds.subtract(returnedCost));
        return new SalesSummary(
                from, to, invoices.size(), revenue, cost.subtract(returnedCost), costedRevenue,
                grossProfit, detailsWithoutCost, cashierSales,
                returnCount, refunds, revenue.subtract(refunds)
        );
    }

    /** Hóa đơn chưa hủy, thanh toán trong khoảng [from, to] (tính cả ngày to). */
    private List<HoaDon> paidInvoices(LocalDate from, LocalDate to) {
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime endExclusive = to.plusDays(1).atStartOfDay();
        return findAll().stream()
                .filter(invoice -> !invoice.isCancelled())
                .filter(invoice -> invoice.getThoiGianThanhToan() != null
                        && !invoice.getThoiGianThanhToan().isBefore(start)
                        && invoice.getThoiGianThanhToan().isBefore(endExclusive))
                .toList();
    }

    /** Khoảng dài hơn số ngày này thì biểu đồ gộp theo tháng để cột không quá dày. */
    private static final int DAILY_CHART_MAX_DAYS = 62;

    /**
     * Doanh thu theo từng ngày (hoặc từng tháng khi khoảng thời gian dài) cho biểu đồ cột
     * trong trang báo cáo. Có cả ngày/tháng không bán được để trục thời gian liền mạch.
     */
    @Transactional(readOnly = true)
    public RevenueChart revenueChart(LocalDate from, LocalDate to) {
        boolean monthly = java.time.temporal.ChronoUnit.DAYS.between(from, to) >= DAILY_CHART_MAX_DAYS;
        Map<LocalDate, Double> totals = new TreeMap<>();
        Map<LocalDate, Integer> counts = new TreeMap<>();
        LocalDate cursor = monthly ? from.withDayOfMonth(1) : from;
        while (!cursor.isAfter(to)) {
            totals.put(cursor, 0.0);
            counts.put(cursor, 0);
            cursor = monthly ? cursor.plusMonths(1) : cursor.plusDays(1);
        }
        for (HoaDon invoice : paidInvoices(from, to)) {
            LocalDate day = invoice.getThoiGianThanhToan().toLocalDate();
            LocalDate key = monthly ? day.withDayOfMonth(1) : day;
            totals.merge(key, invoice.getTongTien() == null ? 0.0 : invoice.getTongTien(), Double::sum);
            counts.merge(key, 1, Integer::sum);
        }
        double max = totals.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        java.time.format.DateTimeFormatter labelFormat =
                java.time.format.DateTimeFormatter.ofPattern(monthly ? "MM/yyyy" : "dd/MM");
        List<RevenueChartPoint> points = new ArrayList<>();
        totals.forEach((period, amount) -> points.add(new RevenueChartPoint(
                period.format(labelFormat),
                amount,
                counts.get(period),
                max <= 0 || amount <= 0 ? 0 : (int) Math.max(2, Math.round(amount * 100 / max)))));
        return new RevenueChart(monthly, points, max > 0);
    }

    /** Một cột của biểu đồ; percent là chiều cao so với cột cao nhất. */
    public record RevenueChartPoint(String label, double amount, int invoiceCount, int percent) {
    }

    public record RevenueChart(boolean monthly, List<RevenueChartPoint> points, boolean hasData) {
        /** Khi có nhiều cột, chỉ ghi nhãn cách quãng để chữ không chồng lên nhau (tối đa ~12 nhãn). */
        public int getLabelStep() {
            return Math.max(1, (points.size() + 11) / 12);
        }

        /** Biểu đồ dày (nhiều cột) thì ẩn số tiền trên đầu cột, chỉ hiện khi rê chuột. */
        public boolean isDense() {
            return points.size() > 14;
        }
    }

    public record CashierSales(String cashier, long invoiceCount, BigDecimal revenue) {
    }

    public record SalesSummary(
            LocalDate from,
            LocalDate to,
            long invoiceCount,
            BigDecimal revenue,
            BigDecimal cost,
            BigDecimal costedRevenue,
            BigDecimal grossProfit,
            long detailsWithoutCost,
            List<CashierSales> cashierSales,
            long returnCount,
            BigDecimal refundTotal,
            BigDecimal netRevenue
    ) {
    }
}
