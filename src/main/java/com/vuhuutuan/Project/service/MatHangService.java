package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.repository.MatHangRepository;
import com.vuhuutuan.Project.repository.ProductBatchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

@Service
public class MatHangService {

    private final MatHangRepository matHangRepository;
    private final ProductBatchRepository productBatchRepository;
    private final com.vuhuutuan.Project.repository.PurchaseOrderLineRepository purchaseOrderLineRepository;

    public MatHangService(
            MatHangRepository matHangRepository,
            ProductBatchRepository productBatchRepository,
            com.vuhuutuan.Project.repository.PurchaseOrderLineRepository purchaseOrderLineRepository
    ) {
        this.matHangRepository = matHangRepository;
        this.productBatchRepository = productBatchRepository;
        this.purchaseOrderLineRepository = purchaseOrderLineRepository;
    }

    public List<MatHang> findAll() {
        return matHangRepository.findByDeletedAtIsNullOrderByTenMatHangAsc();
    }

    public List<MatHang> findAllByIds(List<Long> ids) {
        return matHangRepository.findAllById(ids);
    }

    public List<MatHang> searchProducts(Long productId, String query) {
        return matHangRepository.searchProducts(productId, query);
    }

    public Map<Long, ExpiryInfo> nearestExpiryDates(List<MatHang> products, LocalDate today) {
        List<Long> productIds = products.stream().map(MatHang::getMaMatHang).toList();
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return productBatchRepository.findNearestExpiryDates(productIds).stream()
                .collect(Collectors.toMap(
                        ProductBatchRepository.NearestExpiry::getProductId,
                        result -> new ExpiryInfo(result.getExpiryDate(),
                                ChronoUnit.DAYS.between(today, result.getExpiryDate()))));
    }

    public record ExpiryInfo(LocalDate date, long daysRemaining) {
    }

    public MatHang findById(Long id) {
        return matHangRepository.findByMaMatHangAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy mặt hàng."));
    }

    public List<MatHang> findAvailable() {
        return findAll().stream()
                .filter(matHang -> matHang.getQuantityInStock() != null && matHang.getQuantityInStock() > 0)
                .filter(matHang -> productBatchRepository.hasSellableStock(
                        matHang.getMaMatHang(), java.time.LocalDate.now()))
                .toList();
    }

    public List<MatHang> searchAvailable(String query) {
        String normalizedQuery = query == null ? "" : query.trim();
        return matHangRepository.findByDeletedAtIsNullAndTenMatHangContainingIgnoreCaseOrderByTenMatHangAsc(
                        normalizedQuery)
                .stream()
                .filter(matHang -> matHang.getQuantityInStock() != null && matHang.getQuantityInStock() > 0)
                .filter(matHang -> productBatchRepository.hasSellableStock(
                        matHang.getMaMatHang(), java.time.LocalDate.now()))
                .toList();
    }

    /** Mã vạch đã thuộc về mặt hàng khác (kể cả mặt hàng đã ẩn) hay chưa. */
    public boolean barcodeTaken(String barcode, Long exceptProductId) {
        if (barcode == null || barcode.isBlank()) {
            return false;
        }
        return exceptProductId == null
                ? matHangRepository.existsByMaVach(barcode)
                : matHangRepository.existsByMaVachAndMaMatHangNot(barcode, exceptProductId);
    }

    /** Mặt hàng đã từng được đặt nhập hoặc đang có tồn kho. */
    public boolean hasStockHistory(MatHang product) {
        return (product.getQuantityInStock() != null && product.getQuantityInStock() != 0)
                || purchaseOrderLineRepository.existsByProduct(product);
    }

    public void save(MatHang matHang) {
        matHangRepository.save(matHang);
    }

    @Transactional
    public void deleteById(Long id) {
        MatHang matHang = matHangRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy mặt hàng."));
        if (matHang.isDeleted()) {
            throw new IllegalStateException("Mặt hàng đã được xóa.");
        }
        matHang.setDeletedAt(LocalDateTime.now());
        matHangRepository.save(matHang);
    }
}