package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.ChiTietTraHangNcc;
import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.model.ProductBatch;
import com.vuhuutuan.Project.model.TraHangNcc;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.repository.MatHangRepository;
import com.vuhuutuan.Project.repository.ProductBatchRepository;
import com.vuhuutuan.Project.repository.SupplierRepository;
import com.vuhuutuan.Project.repository.TraHangNccRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.TreeMap;

/** Trả hàng cho nhà cung cấp: hàng lỗi, sai quy cách, sắp hết hạn... Trừ kho đúng lô và trừ vào tiền còn nợ. */
@Service
public class TraHangNccService {
    private final TraHangNccRepository repository;
    private final SupplierRepository supplierRepository;
    private final MatHangRepository matHangRepository;
    private final ProductBatchRepository productBatchRepository;
    private final AppUserRepository appUserRepository;

    public TraHangNccService(TraHangNccRepository repository, SupplierRepository supplierRepository,
                             MatHangRepository matHangRepository, ProductBatchRepository productBatchRepository,
                             AppUserRepository appUserRepository) {
        this.repository = repository;
        this.supplierRepository = supplierRepository;
        this.matHangRepository = matHangRepository;
        this.productBatchRepository = productBatchRepository;
        this.appUserRepository = appUserRepository;
    }

    @Transactional(readOnly = true)
    public Page<TraHangNcc> history(int page, int size) {
        return repository.history(PageRequest.of(Math.max(0, page), size));
    }

    @Transactional(readOnly = true)
    public TraHangNcc detail(Long id) {
        return repository.findDetail(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy phiếu trả nhà cung cấp."));
    }

    @Transactional(readOnly = true)
    public List<ProductBatch> returnableBatches(Long supplierId) {
        return repository.findReturnableBatches(supplierId);
    }

    /** entered: mã lô -> số lượng người dùng nhập (theo kg với hàng cân ký). */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TraHangNcc create(Long supplierId, Map<Long, String> entered, String reason, Long userId) {
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty() || text.length() > 500) {
            throw new IllegalArgumentException("Nhập lý do trả hàng (tối đa 500 ký tự).");
        }
        if (entered.isEmpty()) {
            throw new IllegalArgumentException("Nhập số lượng trả cho ít nhất một lô hàng.");
        }
        TraHangNcc document = new TraHangNcc();
        document.setSupplier(supplierRepository.findById(supplierId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy nhà cung cấp.")));
        document.setCreatedBy(appUserRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản đăng nhập.")));
        document.setCreatedAt(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        document.setReason(text);

        // Khóa mặt hàng rồi tới lô, theo thứ tự mã, giống lúc bán hàng để không khóa chéo nhau.
        Map<Long, Map<Long, String>> byProduct = new TreeMap<>();
        for (Object[] owner : repository.findBatchOwners(entered.keySet())) {
            if (!supplierId.equals(owner[2])) {
                throw new IllegalArgumentException("Có lô hàng không phải nhập từ nhà cung cấp này.");
            }
            byProduct.computeIfAbsent((Long) owner[1], ignored -> new TreeMap<>())
                    .put((Long) owner[0], entered.get((Long) owner[0]));
        }
        if (byProduct.values().stream().mapToInt(Map::size).sum() != entered.size()) {
            throw new IllegalArgumentException("Có lô hàng không còn tồn tại. Hãy tải lại trang.");
        }
        BigDecimal total = BigDecimal.ZERO;
        for (var productEntry : byProduct.entrySet()) {
            MatHang product = matHangRepository.findByIdForUpdate(productEntry.getKey())
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy mặt hàng."));
            for (var batchEntry : productEntry.getValue().entrySet()) {
                int quantity = parse(product, batchEntry.getValue());
                ProductBatch batch = productBatchRepository.findByIdForUpdate(batchEntry.getKey())
                        .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy lô hàng."));
                int stock = product.getQuantityInStock() == null ? 0 : product.getQuantityInStock();
                int available = Math.min(batch.getRemainingQuantity(), stock);
                if (quantity > available) {
                    throw new IllegalArgumentException("Lô " + batch.getId() + " của \"" + product.getTenMatHang()
                            + "\" chỉ còn " + product.formatSoLuong(available) + ".");
                }
                batch.setRemainingQuantity(batch.getRemainingQuantity() - quantity);
                product.setQuantityInStock(stock - quantity);
                BigDecimal amount = BigDecimal.valueOf(batch.getUnitCost()).multiply(BigDecimal.valueOf(quantity))
                        .setScale(0, RoundingMode.HALF_UP);
                document.getLines().add(new ChiTietTraHangNcc(document, batch, product, quantity, amount.doubleValue()));
                total = total.add(amount);
            }
        }
        document.setTotal(total.doubleValue());
        return repository.save(document);
    }

    private static int parse(MatHang product, String text) {
        int quantity;
        try {
            quantity = product.parseSoLuong(text, false);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Số lượng của \"" + product.getTenMatHang() + "\" quá lớn.");
        }
        if (quantity <= 0) {
            throw new IllegalArgumentException("Số lượng trả của \"" + product.getTenMatHang() + "\" phải lớn hơn 0.");
        }
        return quantity;
    }
}
