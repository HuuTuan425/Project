package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.model.ChiTietPhieuKho;
import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.model.PhieuKho;
import com.vuhuutuan.Project.model.ProductBatch;
import com.vuhuutuan.Project.model.StockDocumentType;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.repository.MatHangRepository;
import com.vuhuutuan.Project.repository.PhieuKhoRepository;
import com.vuhuutuan.Project.repository.ProductBatchRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Nghiệp vụ kho: xuất hủy, xuất dùng nội bộ và kiểm kho.
 * Tồn kho của mặt hàng luôn bằng tổng số lượng còn lại của các lô, nên mọi thay đổi đều cập nhật cả hai.
 */
@Service
public class KhoService {
    private static final int MAX_NOTE_LENGTH = 500;

    private final MatHangRepository matHangRepository;
    private final ProductBatchRepository productBatchRepository;
    private final PhieuKhoRepository phieuKhoRepository;
    private final AppUserRepository appUserRepository;

    public KhoService(
            MatHangRepository matHangRepository,
            ProductBatchRepository productBatchRepository,
            PhieuKhoRepository phieuKhoRepository,
            AppUserRepository appUserRepository
    ) {
        this.matHangRepository = matHangRepository;
        this.productBatchRepository = productBatchRepository;
        this.phieuKhoRepository = phieuKhoRepository;
        this.appUserRepository = appUserRepository;
    }

    /** Xuất hủy hoặc xuất dùng nội bộ. quantities: mã mặt hàng -> số lượng xuất. */
    @Transactional
    public PhieuKho exportStock(StockDocumentType type, Map<Long, Integer> quantities, String note, Long userId) {
        if (type != StockDocumentType.XUAT_HUY && type != StockDocumentType.XUAT_NOI_BO) {
            throw new IllegalArgumentException("Loại phiếu xuất không hợp lệ.");
        }
        String cleanNote = cleanNote(note);
        if (cleanNote == null) {
            throw new IllegalArgumentException(type == StockDocumentType.XUAT_HUY
                    ? "Vui lòng nhập lý do xuất hủy (ví dụ: hết hạn, hư hỏng, vỡ)."
                    : "Vui lòng nhập mục đích xuất dùng nội bộ.");
        }
        if (quantities.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn ít nhất một mặt hàng cần xuất.");
        }
        PhieuKho document = newDocument(type, cleanNote, userId);
        BigDecimal total = BigDecimal.ZERO;
        // Khóa theo thứ tự mã mặt hàng để tránh deadlock khi nhiều người thao tác cùng lúc
        for (Map.Entry<Long, Integer> entry : new TreeMap<>(quantities).entrySet()) {
            int quantity = entry.getValue();
            if (quantity <= 0) {
                throw new IllegalArgumentException("Số lượng xuất phải lớn hơn 0.");
            }
            MatHang product = lockProduct(entry.getKey());
            int stock = product.getQuantityInStock() == null ? 0 : product.getQuantityInStock();
            if (quantity > stock) {
                throw new IllegalArgumentException("Mặt hàng \"" + product.getTenMatHang() + "\" chỉ còn "
                        + product.formatSoLuong(stock) + " trong kho, không đủ để xuất " + product.formatSoLuong(quantity) + ".");
            }
            BigDecimal value = deductFromBatches(product, quantity);
            product.setQuantityInStock(stock - quantity);
            document.getLines().add(newLine(document, product, null, null, -quantity, value.negate()));
            total = total.add(value);
        }
        document.setTotalValue(total.setScale(2, RoundingMode.HALF_UP).doubleValue());
        return phieuKhoRepository.save(document);
    }

    /** Kiểm kho. actualQuantities: mã mặt hàng -> số lượng đếm thực tế. Chỉ ghi các mặt hàng có chênh lệch. */
    @Transactional
    public PhieuKho stockTake(Map<Long, Integer> actualQuantities, String note, Long userId) {
        PhieuKho document = newDocument(StockDocumentType.KIEM_KHO, cleanNote(note), userId);
        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> entry : new TreeMap<>(actualQuantities).entrySet()) {
            int actual = entry.getValue();
            if (actual < 0) {
                throw new IllegalArgumentException("Số lượng thực tế không được âm.");
            }
            MatHang product = lockProduct(entry.getKey());
            int stock = product.getQuantityInStock() == null ? 0 : product.getQuantityInStock();
            int difference = actual - stock;
            if (difference == 0) {
                continue;
            }
            BigDecimal value;
            if (difference < 0) {
                value = deductFromBatches(product, -difference).negate();
            } else {
                value = addToLatestBatch(product, difference);
            }
            product.setQuantityInStock(actual);
            document.getLines().add(newLine(document, product, stock, actual, difference, value));
            total = total.add(value);
        }
        if (document.getLines().isEmpty()) {
            throw new IllegalArgumentException("Số lượng thực tế khớp với hệ thống, không có chênh lệch để cân bằng kho.");
        }
        document.setTotalValue(total.setScale(2, RoundingMode.HALF_UP).doubleValue());
        return phieuKhoRepository.save(document);
    }

    private MatHang lockProduct(Long productId) {
        MatHang product = matHangRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy mặt hàng."));
        if (product.getDeletedAt() != null) {
            throw new IllegalArgumentException("Mặt hàng \"" + product.getTenMatHang() + "\" đã ngừng kinh doanh.");
        }
        return product;
    }

    /** Trừ hàng khỏi các lô, hạn gần nhất trước. Trả về giá trị theo giá vốn. */
    private BigDecimal deductFromBatches(MatHang product, int quantity) {
        List<ProductBatch> batches = productBatchRepository.findBatchesWithStockForUpdate(product.getMaMatHang());
        int remaining = quantity;
        BigDecimal value = BigDecimal.ZERO;
        for (ProductBatch batch : batches) {
            if (remaining == 0) {
                break;
            }
            int taken = Math.min(remaining, batch.getRemainingQuantity());
            batch.setRemainingQuantity(batch.getRemainingQuantity() - taken);
            value = value.add(BigDecimal.valueOf(batch.getUnitCost()).multiply(BigDecimal.valueOf(taken)));
            remaining -= taken;
        }
        if (remaining > 0) {
            throw new IllegalStateException("Số lượng trong các lô của mặt hàng \"" + product.getTenMatHang()
                    + "\" không khớp với tồn kho. Vui lòng kiểm tra lại dữ liệu lô hàng.");
        }
        return value;
    }

    /** Cộng hàng thừa khi kiểm kho vào lô nhập gần nhất. Trả về giá trị theo giá vốn của lô đó. */
    private BigDecimal addToLatestBatch(MatHang product, int quantity) {
        List<ProductBatch> latest = productBatchRepository.findLatestBatchesForUpdate(
                product.getMaMatHang(), PageRequest.of(0, 1));
        if (latest.isEmpty()) {
            throw new IllegalArgumentException("Mặt hàng \"" + product.getTenMatHang()
                    + "\" chưa từng được nhập kho nên không thể tăng tồn khi kiểm kho. Hãy lập phiếu nhập hàng.");
        }
        ProductBatch batch = latest.get(0);
        batch.setRemainingQuantity(batch.getRemainingQuantity() + quantity);
        return BigDecimal.valueOf(batch.getUnitCost()).multiply(BigDecimal.valueOf(quantity));
    }

    private PhieuKho newDocument(StockDocumentType type, String note, Long userId) {
        PhieuKho document = new PhieuKho();
        document.setType(type);
        document.setCreatedAt(LocalDateTime.now());
        document.setNote(note);
        if (userId != null) {
            AppUser user = appUserRepository.findById(userId).orElse(null);
            document.setCreatedBy(user);
        }
        return document;
    }

    private static ChiTietPhieuKho newLine(PhieuKho document, MatHang product, Integer system, Integer actual,
                                           int change, BigDecimal value) {
        ChiTietPhieuKho line = new ChiTietPhieuKho();
        line.setDocument(document);
        line.setProduct(product);
        line.setSystemQuantity(system);
        line.setActualQuantity(actual);
        line.setQuantityChange(change);
        line.setValue(value.setScale(2, RoundingMode.HALF_UP).doubleValue());
        return line;
    }

    private static String cleanNote(String note) {
        if (note == null || note.isBlank()) {
            return null;
        }
        String trimmed = note.trim();
        if (trimmed.length() > MAX_NOTE_LENGTH) {
            throw new IllegalArgumentException("Ghi chú tối đa " + MAX_NOTE_LENGTH + " ký tự.");
        }
        return trimmed;
    }
}
