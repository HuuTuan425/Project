package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.controller.PurchaseOrderLineForm;
import com.vuhuutuan.Project.model.AppUser;
import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.model.ProductBatch;
import com.vuhuutuan.Project.model.PurchaseOrder;
import com.vuhuutuan.Project.model.PurchaseOrderLine;
import com.vuhuutuan.Project.model.PurchaseOrderStatus;
import com.vuhuutuan.Project.model.Supplier;
import com.vuhuutuan.Project.model.SupplierProposal;
import com.vuhuutuan.Project.model.SupplierProposalStatus;
import com.vuhuutuan.Project.repository.AppUserRepository;
import com.vuhuutuan.Project.repository.MatHangRepository;
import com.vuhuutuan.Project.repository.ProductBatchRepository;
import com.vuhuutuan.Project.repository.PurchaseOrderRepository;
import com.vuhuutuan.Project.repository.SupplierRepository;
import com.vuhuutuan.Project.repository.SupplierProposalRepository;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.IntStream;

@Service
public class PurchasingService {
    private final SupplierRepository supplierRepository;
    private final SupplierProposalRepository supplierProposalRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final MatHangRepository matHangRepository;
    private final ProductBatchRepository productBatchRepository;
    private final AppUserRepository appUserRepository;

    public PurchasingService(
            SupplierRepository supplierRepository,
            SupplierProposalRepository supplierProposalRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            MatHangRepository matHangRepository,
            ProductBatchRepository productBatchRepository,
            AppUserRepository appUserRepository
    ) {
        this.supplierRepository = supplierRepository;
        this.supplierProposalRepository = supplierProposalRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.matHangRepository = matHangRepository;
        this.productBatchRepository = productBatchRepository;
        this.appUserRepository = appUserRepository;
    }

    public List<Supplier> findSuppliers() {
        return supplierRepository.findAllByDeletedAtIsNullOrderByNameAsc();
    }

    public List<SupplierProposal> findSupplierProposals() {
        return supplierProposalRepository.findAllByOrderByRequestedAtDesc();
    }

    public List<SupplierProposal> findSupplierProposals(String username) {
        return supplierProposalRepository.findByRequestedByOrderByRequestedAtDesc(username);
    }

    public SupplierProposal createSupplierProposal(
            SupplierProposal proposal,
            String requestedBy
    ) {
        proposal.setName(proposal.getName().trim());
        proposal.setRequestedBy(requestedBy);
        proposal.setRequestedAt(LocalDateTime.now());
        proposal.setStatus(SupplierProposalStatus.PENDING);
        return supplierProposalRepository.save(proposal);
    }

    @Transactional
    public void approveSupplierProposal(Long proposalId, String reviewedBy) {
        SupplierProposal proposal = findPendingSupplierProposal(proposalId);
        Supplier supplier = new Supplier();
        supplier.setName(proposal.getName());
        supplier.setPhone(proposal.getPhone());
        supplier.setEmail(proposal.getEmail());
        supplier.setAddress(proposal.getAddress());
        supplierRepository.save(supplier);
        reviewSupplierProposal(proposal, SupplierProposalStatus.APPROVED, reviewedBy);
    }

    @Transactional
    public void rejectSupplierProposal(Long proposalId, String reviewedBy) {
        SupplierProposal proposal = findPendingSupplierProposal(proposalId);
        reviewSupplierProposal(proposal, SupplierProposalStatus.REJECTED, reviewedBy);
    }

    private SupplierProposal findPendingSupplierProposal(Long proposalId) {
        SupplierProposal proposal = supplierProposalRepository.findById(proposalId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy đề xuất nhà cung cấp."));
        if (proposal.getStatus() != SupplierProposalStatus.PENDING) {
            throw new IllegalStateException("Đề xuất này đã được xử lý.");
        }
        return proposal;
    }

    private void reviewSupplierProposal(
            SupplierProposal proposal,
            SupplierProposalStatus status,
            String reviewedBy
    ) {
        proposal.setStatus(status);
        proposal.setReviewedBy(reviewedBy);
        proposal.setReviewedAt(LocalDateTime.now());
        supplierProposalRepository.save(proposal);
    }

    public List<PurchaseOrder> findPurchaseOrders() {
        return purchaseOrderRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public Page<PurchaseOrder> searchPurchaseOrders(
            Long purchaseOrderId,
            String supplierName,
            LocalDateTime fromTime,
            LocalDateTime untilTime,
            PurchaseOrderStatus status,
            Pageable pageable
    ) {
        return purchaseOrderRepository.searchHistory(
                purchaseOrderId, supplierName, fromTime, untilTime, status, pageable);
    }

    public Long findAccountId(String username) {
        return appUserRepository.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy tài khoản đăng nhập."))
                .getId();
    }

    public PurchaseOrder findPurchaseOrder(Long id) {
        return purchaseOrderRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy phiếu nhập."));
    }

    public Supplier createSupplier(Supplier supplier) {
        return supplierRepository.save(supplier);
    }

    public Supplier findSupplier(Long supplierId) {
        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy nhà cung cấp."));
        if (supplier.isDeleted()) {
            throw new NoSuchElementException("Nhà cung cấp đã được xóa.");
        }
        return supplier;
    }

    @Transactional
    public Supplier updateSupplier(Long supplierId, Supplier updates) {
        Supplier supplier = findSupplier(supplierId);
        supplier.setName(updates.getName());
        supplier.setPhone(updates.getPhone());
        supplier.setEmail(updates.getEmail());
        supplier.setAddress(updates.getAddress());
        return supplierRepository.save(supplier);
    }

    @Transactional
    public void deleteSupplier(Long supplierId) {
        Supplier supplier = findSupplier(supplierId);
        supplier.setDeletedAt(LocalDateTime.now());
        supplierRepository.save(supplier);
    }

    @Transactional
    public PurchaseOrder createDraft(Long supplierId, Long creatorId, List<PurchaseOrderLineForm> requestedLines) {
        return createDraft(supplierId, creatorId, null, null, requestedLines);
    }

    @Transactional
    public PurchaseOrder createDraft(
            Long supplierId,
            Long creatorId,
            LocalDate expectedDeliveryDate,
            String paymentTerms,
            List<PurchaseOrderLineForm> requestedLines
    ) {
        if (supplierId == null) {
            throw new IllegalArgumentException("Vui lòng chọn nhà cung cấp.");
        }
        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> new IllegalArgumentException("Nhà cung cấp không tồn tại."));
        if (supplier.isDeleted()) {
            throw new IllegalArgumentException("Nhà cung cấp đã bị xóa, không thể lập phiếu nhập.");
        }
        AppUser creator = appUserRepository.findById(creatorId)
                .orElseThrow(() -> new IllegalArgumentException("Tài khoản tạo phiếu không tồn tại."));
        if (expectedDeliveryDate != null && expectedDeliveryDate.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Ngày giao dự kiến không được ở trong quá khứ.");
        }
        if (paymentTerms != null && paymentTerms.length() > 500) {
            throw new IllegalArgumentException("Điều khoản thanh toán không được quá 500 ký tự.");
        }
        if (requestedLines == null || requestedLines.isEmpty()) {
            throw new IllegalArgumentException("Phiếu nhập cần ít nhất một dòng hàng.");
        }

        PurchaseOrder purchaseOrder = new PurchaseOrder();
        purchaseOrder.setSupplier(supplier);
        purchaseOrder.setCreatedBy(creator);
        purchaseOrder.setCreatedAt(LocalDateTime.now());
        purchaseOrder.setStatus(PurchaseOrderStatus.DRAFT);
        purchaseOrder.setExpectedDeliveryDate(expectedDeliveryDate);
        purchaseOrder.setPaymentTerms(paymentTerms == null || paymentTerms.isBlank()
                ? null : paymentTerms.trim());
        BigDecimal totalCost = BigDecimal.ZERO;
        List<PurchaseOrderLine> lines = new ArrayList<>();

        for (PurchaseOrderLineForm requested : requestedLines) {
            if (requested == null || (requested.getProductId() == null && requested.getQuantity() == null
                    && requested.getUnitCost() == null)) {
                continue;
            }
            if (requested.getProductId() == null || requested.getQuantity() == null
                    || requested.getQuantity().signum() <= 0 || requested.getUnitCost() == null
                    || !Double.isFinite(requested.getUnitCost()) || requested.getUnitCost() <= 0) {
                throw new IllegalArgumentException("Mỗi dòng nhập phải có mặt hàng, số lượng và giá nhập hợp lệ.");
            }
            if (requested.getManufactureDate() != null && requested.getExpiryDate() != null
                    && requested.getExpiryDate().isBefore(requested.getManufactureDate())) {
                throw new IllegalArgumentException("Hạn sử dụng không được trước ngày sản xuất.");
            }
            if (requested.getExpiryDate() != null && requested.getExpiryDate().isBefore(LocalDate.now())) {
                throw new IllegalArgumentException("Không thể nhập lô hàng đã hết hạn sử dụng.");
            }

            MatHang product = matHangRepository.findByMaMatHangAndDeletedAtIsNull(requested.getProductId())
                    .orElseThrow(() -> new IllegalArgumentException("Mặt hàng đã bị xóa hoặc không còn tồn tại."));
            // Quy về đơn vị lưu kho: kg -> gam, thùng -> lon; giá nhập chia theo cùng hệ số.
            int baseQuantity;
            try {
                baseQuantity = product.parseSoLuong(requested.getQuantity().toPlainString(), requested.isBulkUnit());
            } catch (ArithmeticException exception) {
                throw new IllegalArgumentException("Số lượng của \"" + product.getTenMatHang() + "\" quá lớn.");
            }
            if (baseQuantity <= 0) {
                throw new IllegalArgumentException("Mỗi dòng nhập phải có số lượng lớn hơn 0.");
            }
            int costFactor = product.isBanTheoCan() ? product.getHeSoGia()
                    : (requested.isBulkUnit() && product.isCoDonViLon() ? product.getHeSoQuyDoi() : 1);
            PurchaseOrderLine line = new PurchaseOrderLine();
            line.setPurchaseOrder(purchaseOrder);
            line.setProduct(product);
            line.setQuantity(baseQuantity);
            line.setUnitCost(BigDecimal.valueOf(requested.getUnitCost())
                    .divide(BigDecimal.valueOf(costFactor), 2, RoundingMode.HALF_UP).doubleValue());
            if (line.getUnitCost() <= 0) {
                throw new IllegalArgumentException("Giá nhập của \"" + product.getTenMatHang() + "\" quá nhỏ.");
            }
            line.setManufactureDate(requested.getManufactureDate());
            line.setExpiryDate(requested.getExpiryDate());
            lines.add(line);
            totalCost = totalCost.add(BigDecimal.valueOf(line.getUnitCost())
                    .multiply(BigDecimal.valueOf(line.getQuantity())));
        }
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("Phiếu nhập cần ít nhất một dòng hàng.");
        }

        purchaseOrder.setLines(lines);
        purchaseOrder.setTotalCost(totalCost.setScale(2, RoundingMode.HALF_UP).doubleValue());
        return purchaseOrderRepository.save(purchaseOrder);
    }

    @Transactional
    public void receive(Long purchaseOrderId) {
        PurchaseOrder purchaseOrder = findPurchaseOrder(purchaseOrderId);
        receive(purchaseOrderId, purchaseOrder.getLines().stream()
                .map(line -> line.getQuantity() - line.getReceivedQuantity())
                .toList());
    }

    @Transactional
    public void receive(Long purchaseOrderId, List<Integer> receivedQuantities) {
        PurchaseOrder purchaseOrder = purchaseOrderRepository.findByIdForUpdate(purchaseOrderId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy phiếu nhập."));
        if (purchaseOrder.getStatus() == PurchaseOrderStatus.RECEIVED) {
            throw new IllegalStateException("Phiếu nhập này đã được nhận đủ hàng.");
        }
        List<PurchaseOrderLine> lines = purchaseOrder.getLines();
        if (receivedQuantities == null || receivedQuantities.size() != lines.size()) {
            throw new IllegalArgumentException("Số lượng nhận không khớp với các dòng hàng trong phiếu.");
        }
        boolean hasReceivedQuantity = false;
        for (int index = 0; index < lines.size(); index++) {
            int received = receivedQuantities.get(index) == null ? -1 : receivedQuantities.get(index);
            int remaining = lines.get(index).getQuantity() - lines.get(index).getReceivedQuantity();
            if (received < 0 || received > remaining) {
                throw new IllegalArgumentException("Số lượng không hợp lệ.");
            }
            hasReceivedQuantity |= received > 0;
        }
        if (!hasReceivedQuantity) {
            throw new IllegalArgumentException("Nhập số lượng thực nhận lớn hơn 0 để xác nhận.");
        }

        Map<Long, MatHang> lockedProducts = new LinkedHashMap<>();
        IntStream.range(0, lines.size())
                .filter(index -> receivedQuantities.get(index) > 0)
                .mapToObj(index -> lines.get(index))
                .map(line -> line.getProduct().getMaMatHang())
                .distinct()
                .sorted(Comparator.naturalOrder())
                .forEach(id -> lockedProducts.put(id, matHangRepository.findByIdForUpdate(id)
                        .orElseThrow(() -> new IllegalStateException("Mặt hàng trong phiếu nhập không còn tồn tại."))));

        for (int index = 0; index < lines.size(); index++) {
            PurchaseOrderLine line = lines.get(index);
            int receivedQuantity = receivedQuantities.get(index);
            if (receivedQuantity == 0) {
                continue;
            }
            MatHang product = lockedProducts.get(line.getProduct().getMaMatHang());
            product.setQuantityInStock(Math.addExact(product.getQuantityInStock(), receivedQuantity));
            ProductBatch batch = new ProductBatch();
            batch.setProduct(product);
            batch.setPurchaseOrder(purchaseOrder);
            batch.setManufactureDate(line.getManufactureDate());
            batch.setExpiryDate(line.getExpiryDate());
            batch.setUnitCost(line.getUnitCost());
            batch.setInitialQuantity(receivedQuantity);
            batch.setRemainingQuantity(receivedQuantity);
            productBatchRepository.save(batch);
            line.setReceivedQuantity(line.getReceivedQuantity() + receivedQuantity);
        }
        boolean fullyReceived = lines.stream()
                .allMatch(line -> line.getReceivedQuantity().equals(line.getQuantity()));
        purchaseOrder.setStatus(fullyReceived
                ? PurchaseOrderStatus.RECEIVED : PurchaseOrderStatus.PARTIALLY_RECEIVED);
        purchaseOrder.setReceivedAt(LocalDateTime.now());
        purchaseOrderRepository.save(purchaseOrder);
    }
}
