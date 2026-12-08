package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.KhuyenMai;
import com.vuhuutuan.Project.model.LoaiKhuyenMai;
import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.repository.KhuyenMaiRepository;
import com.vuhuutuan.Project.repository.MatHangRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * Tính khuyến mãi cho hóa đơn.
 * <ul>
 *   <li>Khuyến mãi theo mặt hàng (mua X tặng Y, combo) tự áp dụng; mỗi mặt hàng chỉ hưởng một khuyến mãi tốt nhất.</li>
 *   <li>Khuyến mãi theo hóa đơn (giảm %, giảm tiền): chọn một mức có lợi nhất cho khách trong các khuyến mãi
 *       tự áp dụng và mã giảm giá khách đưa (nếu có).</li>
 * </ul>
 */
@Service
public class KhuyenMaiService {
    private final KhuyenMaiRepository khuyenMaiRepository;
    private final MatHangRepository matHangRepository;

    public KhuyenMaiService(KhuyenMaiRepository khuyenMaiRepository, MatHangRepository matHangRepository) {
        this.khuyenMaiRepository = khuyenMaiRepository;
        this.matHangRepository = matHangRepository;
    }

    public record Applied(KhuyenMai promotion, String description, BigDecimal amount) {
    }

    public record Result(BigDecimal discount, List<Applied> applied, String voucherCode) {
        public static Result none() {
            return new Result(BigDecimal.ZERO, List.of(), null);
        }

        public String describe() {
            return String.join("; ", applied.stream().map(Applied::description).toList());
        }
    }

    /**
     * @param quantities số lượng (đơn vị lưu kho) theo mã mặt hàng
     * @param unitPrices giá của 1 đơn vị lưu kho theo mã mặt hàng
     * @param subtotal   tổng tiền hàng trước khuyến mãi
     */
    @Transactional(readOnly = true)
    public Result evaluate(Map<Long, Integer> quantities, Map<Long, BigDecimal> unitPrices, BigDecimal subtotal,
                           String voucherCode, LocalDateTime now) {
        List<Applied> applied = new ArrayList<>();
        BigDecimal itemDiscount = BigDecimal.ZERO;

        // 1. Khuyến mãi theo mặt hàng: ưu tiên khuyến mãi giảm nhiều nhất, mỗi mặt hàng dùng một lần.
        List<Applied> itemCandidates = new ArrayList<>();
        for (KhuyenMai promo : khuyenMaiRepository.findByActiveTrue()) {
            if (promo.getCode() != null || promo.getType().isTheoHoaDon() || !promo.isRunning(now)) {
                continue;
            }
            BigDecimal amount = itemDiscount(promo, quantities, unitPrices);
            if (amount.signum() > 0) {
                itemCandidates.add(new Applied(promo, promo.getName() + ": " + promo.getSummary(), amount));
            }
        }
        itemCandidates.sort(Comparator.comparing(Applied::amount).reversed());
        Set<Long> usedProducts = new HashSet<>();
        for (Applied candidate : itemCandidates) {
            KhuyenMai promo = candidate.promotion();
            Long first = promo.getProduct().getMaMatHang();
            Long second = promo.getProduct2() == null ? null : promo.getProduct2().getMaMatHang();
            if (usedProducts.contains(first) || (second != null && usedProducts.contains(second))) {
                continue;
            }
            usedProducts.add(first);
            if (second != null) {
                usedProducts.add(second);
            }
            applied.add(candidate);
            itemDiscount = itemDiscount.add(candidate.amount());
        }
        BigDecimal afterItems = subtotal.subtract(itemDiscount).max(BigDecimal.ZERO);

        // 2. Khuyến mãi theo hóa đơn: chọn một mức tốt nhất.
        Applied best = null;
        String normalizedCode = voucherCode == null || voucherCode.isBlank() ? null : voucherCode.trim();
        if (normalizedCode != null) {
            KhuyenMai voucher = khuyenMaiRepository.findByCodeIgnoreCase(normalizedCode)
                    .orElseThrow(() -> new IllegalArgumentException("Mã giảm giá \"" + normalizedCode + "\" không tồn tại."));
            if (!voucher.isRunning(now)) {
                throw new IllegalArgumentException("Mã giảm giá \"" + voucher.getCode() + "\" đã hết hạn, hết lượt hoặc chưa đến ngày dùng.");
            }
            if (!voucher.getType().isTheoHoaDon()) {
                throw new IllegalArgumentException("Mã giảm giá không hợp lệ.");
            }
            BigDecimal amount = orderDiscount(voucher, afterItems);
            if (amount.signum() <= 0) {
                throw new IllegalArgumentException("Hóa đơn chưa đạt giá trị tối thiểu "
                        + money(voucher.getMinimumOrder()) + " để dùng mã " + voucher.getCode() + ".");
            }
            best = new Applied(voucher, "Mã " + voucher.getCode() + ": " + voucher.getSummary(), amount);
        }
        for (KhuyenMai promo : khuyenMaiRepository.findByActiveTrue()) {
            if (promo.getCode() != null || !promo.getType().isTheoHoaDon() || !promo.isRunning(now)) {
                continue;
            }
            BigDecimal amount = orderDiscount(promo, afterItems);
            if (amount.signum() > 0 && (best == null || amount.compareTo(best.amount()) > 0)) {
                best = new Applied(promo, promo.getName() + ": " + promo.getSummary(), amount);
            }
        }
        BigDecimal total = itemDiscount;
        if (best != null) {
            applied.add(best);
            total = total.add(best.amount());
        }
        total = total.min(subtotal).setScale(0, RoundingMode.HALF_UP);
        String usedCode = best != null && best.promotion().getCode() != null ? best.promotion().getCode() : null;
        return new Result(total, applied, usedCode);
    }

    /** Ghi nhận lượt dùng khi lưu hóa đơn; khóa từng khuyến mãi để không vượt giới hạn lượt. */
    @Transactional
    public void consume(Result result, LocalDateTime now) {
        for (Applied item : result.applied()) {
            KhuyenMai promo = khuyenMaiRepository.findByIdForUpdate(item.promotion().getId())
                    .orElseThrow(() -> new IllegalArgumentException("Khuyến mãi không còn tồn tại."));
            if (!promo.isRunning(now)) {
                throw new IllegalArgumentException("Khuyến mãi \"" + promo.getName() + "\" vừa hết lượt hoặc đã kết thúc.");
            }
            promo.setUsageCount((promo.getUsageCount() == null ? 0 : promo.getUsageCount()) + 1);
        }
    }

    /** Hủy hóa đơn: trả lại lượt dùng của mã giảm giá. */
    @Transactional
    public void releaseVoucher(String code) {
        if (code == null || code.isBlank()) {
            return;
        }
        khuyenMaiRepository.findByCodeIgnoreCase(code).flatMap(p -> khuyenMaiRepository.findByIdForUpdate(p.getId()))
                .ifPresent(promo -> promo.setUsageCount(Math.max(0, promo.getUsageCount() - 1)));
    }

    private static BigDecimal itemDiscount(KhuyenMai promo, Map<Long, Integer> quantities, Map<Long, BigDecimal> prices) {
        if (promo.getProduct() == null) {
            return BigDecimal.ZERO;
        }
        Long first = promo.getProduct().getMaMatHang();
        int quantity = quantities.getOrDefault(first, 0);
        BigDecimal price = prices.getOrDefault(first, BigDecimal.ZERO);
        if (promo.getType() == LoaiKhuyenMai.MUA_TANG) {
            int buy = promo.getBuyQuantity() == null ? 0 : promo.getBuyQuantity();
            int free = promo.getFreeQuantity() == null ? 0 : promo.getFreeQuantity();
            if (buy <= 0 || free <= 0) {
                return BigDecimal.ZERO;
            }
            int freeUnits = quantity / (buy + free) * free;
            return price.multiply(BigDecimal.valueOf(freeUnits)).setScale(0, RoundingMode.HALF_UP);
        }
        if (promo.getType() == LoaiKhuyenMai.COMBO && promo.getProduct2() != null) {
            int pairs = Math.min(quantity, quantities.getOrDefault(promo.getProduct2().getMaMatHang(), 0));
            BigDecimal perPair = BigDecimal.valueOf(promo.getValue() == null ? 0 : promo.getValue());
            BigDecimal pairValue = price.add(prices.getOrDefault(promo.getProduct2().getMaMatHang(), BigDecimal.ZERO));
            return perPair.min(pairValue).multiply(BigDecimal.valueOf(pairs)).setScale(0, RoundingMode.HALF_UP);
        }
        return BigDecimal.ZERO;
    }

    private static BigDecimal orderDiscount(KhuyenMai promo, BigDecimal orderTotal) {
        BigDecimal minimum = BigDecimal.valueOf(promo.getMinimumOrder() == null ? 0 : promo.getMinimumOrder());
        if (orderTotal.signum() <= 0 || orderTotal.compareTo(minimum) < 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal value = BigDecimal.valueOf(promo.getValue() == null ? 0 : promo.getValue());
        BigDecimal amount;
        if (promo.getType() == LoaiKhuyenMai.GIAM_PHAN_TRAM) {
            amount = orderTotal.multiply(value).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN);
            if (promo.getMaximumDiscount() != null && promo.getMaximumDiscount() > 0) {
                amount = amount.min(BigDecimal.valueOf(promo.getMaximumDiscount()));
            }
        } else {
            amount = value;
        }
        return amount.min(orderTotal).setScale(0, RoundingMode.HALF_UP);
    }

    private static String money(Double value) {
        return String.format("%,.0f", value == null ? 0 : value).replace(',', '.') + " đ";
    }

    // ===== Quản lý khuyến mãi =====

    @Transactional(readOnly = true)
    public List<KhuyenMai> findAll() {
        return khuyenMaiRepository.findAllByOrderByActiveDescCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public KhuyenMai findById(Long id) {
        return khuyenMaiRepository.findById(id).orElseThrow(() -> new NoSuchElementException("Không tìm thấy khuyến mãi."));
    }

    /** Kiểm tra và lưu; trả về danh sách lỗi (rỗng nếu đã lưu). */
    @Transactional
    public List<String> save(KhuyenMai promo, Long productId, Long product2Id) {
        List<String> errors = new ArrayList<>();
        if (promo.getName() == null || promo.getName().isBlank() || promo.getName().length() > 150) {
            errors.add("Nhập tên chương trình (tối đa 150 ký tự).");
        }
        if (promo.getType() == null) {
            errors.add("Chọn loại khuyến mãi.");
            return errors;
        }
        MatHang product = productId == null ? null : matHangRepository.findById(productId).orElse(null);
        MatHang product2 = product2Id == null ? null : matHangRepository.findById(product2Id).orElse(null);
        promo.setProduct(null);
        promo.setProduct2(null);
        switch (promo.getType()) {
            case MUA_TANG -> {
                if (product == null) errors.add("Chọn mặt hàng được mua tặng.");
                else if (product.isBanTheoCan()) errors.add("Mua X tặng Y không áp dụng cho hàng bán theo cân.");
                if (promo.getBuyQuantity() == null || promo.getBuyQuantity() < 1 || promo.getBuyQuantity() > 1000)
                    errors.add("Số lượng mua phải từ 1 đến 1.000.");
                if (promo.getFreeQuantity() == null || promo.getFreeQuantity() < 1 || promo.getFreeQuantity() > 1000)
                    errors.add("Số lượng tặng phải từ 1 đến 1.000.");
                promo.setProduct(product);
                promo.setCode(null);
                promo.setValue(null);
            }
            case COMBO -> {
                if (product == null || product2 == null) errors.add("Chọn đủ 2 mặt hàng của combo.");
                else if (product.getMaMatHang().equals(product2.getMaMatHang())) errors.add("Hai mặt hàng của combo phải khác nhau.");
                else if (product.isBanTheoCan() || product2.isBanTheoCan()) errors.add("Combo không áp dụng cho hàng bán theo cân.");
                if (promo.getValue() == null || promo.getValue() < 1) errors.add("Nhập số tiền giảm cho mỗi combo.");
                promo.setProduct(product);
                promo.setProduct2(product2);
                promo.setCode(null);
            }
            case GIAM_PHAN_TRAM -> {
                if (promo.getValue() == null || promo.getValue() < 1 || promo.getValue() > 90)
                    errors.add("Phần trăm giảm phải từ 1 đến 90.");
            }
            case GIAM_TIEN -> {
                if (promo.getValue() == null || promo.getValue() < 1) errors.add("Nhập số tiền giảm.");
            }
        }
        if (promo.getType().isTheoHoaDon()) {
            promo.setBuyQuantity(null);
            promo.setFreeQuantity(null);
            if (promo.getMinimumOrder() != null && promo.getMinimumOrder() < 0) errors.add("Giá trị đơn tối thiểu không hợp lệ.");
            if (promo.getType() == LoaiKhuyenMai.GIAM_TIEN && promo.getValue() != null && promo.getMinimumOrder() != null
                    && promo.getMinimumOrder() > 0 && promo.getValue() > promo.getMinimumOrder()) {
                errors.add("Số tiền giảm không được lớn hơn giá trị đơn tối thiểu.");
            }
            if (promo.getCode() != null) {
                if (!promo.getCode().matches("^[A-Z0-9_-]{3,30}$")) {
                    errors.add("Mã giảm giá gồm 3–30 chữ cái không dấu, số, gạch ngang.");
                } else if (promo.getId() == null ? khuyenMaiRepository.existsByCodeIgnoreCase(promo.getCode())
                        : khuyenMaiRepository.existsByCodeIgnoreCaseAndIdNot(promo.getCode(), promo.getId())) {
                    errors.add("Mã giảm giá này đã được dùng cho chương trình khác.");
                }
            }
        } else {
            promo.setMinimumOrder(null);
            promo.setMaximumDiscount(null);
        }
        if (promo.getStartsAt() != null && promo.getEndsAt() != null && !promo.getEndsAt().isAfter(promo.getStartsAt())) {
            errors.add("Thời gian kết thúc phải sau thời gian bắt đầu.");
        }
        if (promo.getUsageLimit() != null && promo.getUsageLimit() < 1) {
            errors.add("Giới hạn lượt dùng phải lớn hơn 0 (để trống nếu không giới hạn).");
        }
        if (!errors.isEmpty()) {
            return errors;
        }
        if (promo.getId() != null) {
            KhuyenMai existing = findById(promo.getId());
            promo.setUsageCount(existing.getUsageCount());
            promo.setCreatedAt(existing.getCreatedAt());
            promo.setActive(existing.isActive());
        }
        khuyenMaiRepository.save(promo);
        return errors;
    }

    @Transactional
    public KhuyenMai toggle(Long id) {
        KhuyenMai promo = findById(id);
        promo.setActive(!promo.isActive());
        return promo;
    }
}
