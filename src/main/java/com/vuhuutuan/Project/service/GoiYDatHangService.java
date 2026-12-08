package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.model.Supplier;
import com.vuhuutuan.Project.repository.ChiTietHoaDonRepository;
import com.vuhuutuan.Project.repository.MatHangRepository;
import com.vuhuutuan.Project.repository.PurchaseOrderLineRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gợi ý đặt hàng: dựa trên lượng bán trung bình mỗi ngày trong N ngày gần nhất, tính số ngày tồn kho
 * còn đủ bán và số lượng nên đặt để đủ bán trong số ngày mong muốn (đã trừ hàng đang chờ về).
 */
@Service
public class GoiYDatHangService {
    private final ChiTietHoaDonRepository chiTietHoaDonRepository;
    private final MatHangRepository matHangRepository;
    private final PurchaseOrderLineRepository purchaseOrderLineRepository;

    public GoiYDatHangService(ChiTietHoaDonRepository chiTietHoaDonRepository,
                              MatHangRepository matHangRepository,
                              PurchaseOrderLineRepository purchaseOrderLineRepository) {
        this.chiTietHoaDonRepository = chiTietHoaDonRepository;
        this.matHangRepository = matHangRepository;
        this.purchaseOrderLineRepository = purchaseOrderLineRepository;
    }

    /**
     * Một dòng gợi ý. Số lượng tính theo đơn vị lưu kho; {@code orderQuantity}/{@code orderUnit} là số nên
     * đặt đã làm tròn theo đơn vị đặt (thùng, kg hoặc đơn vị lẻ).
     */
    public record Suggestion(MatHang product, long sold, double dailyAverage, int stock, int incoming,
                             Double daysLeft, int suggestedBase, String orderQuantity, boolean orderInBulk,
                             String orderUnitText, Double lastUnitCost, Supplier supplier) {
        public boolean isUrgent() {
            return daysLeft != null && daysLeft < 3;
        }

        /** Giá nhập theo đơn vị đặt làm tròn tới đồng, để điền sẵn vào đơn đặt hàng. */
        public Long getOrderUnitCostRounded() {
            Double cost = getOrderUnitCost();
            return cost == null ? null : Math.round(cost);
        }

        /** Giá nhập lần trước theo đơn vị đặt (thùng, kg hoặc đơn vị lẻ). */
        public Double getOrderUnitCost() {
            if (lastUnitCost == null) {
                return null;
            }
            int factor = product.isBanTheoCan() ? product.getHeSoGia()
                    : (orderInBulk ? product.getHeSoQuyDoi() : 1);
            return lastUnitCost * factor;
        }
    }

    public record SupplierGroup(Supplier supplier, List<Suggestion> items) {
        public double getEstimatedCost() {
            double total = 0;
            for (Suggestion item : items) {
                Double cost = item.getOrderUnitCost();
                if (cost != null) {
                    total += cost * Double.parseDouble(item.orderQuantity());
                }
            }
            return total;
        }
    }

    @Transactional(readOnly = true)
    public List<Suggestion> suggest(int salesDays, int coverDays) {
        LocalDate today = LocalDate.now();
        Map<Long, Long> soldByProduct = new HashMap<>();
        for (ChiTietHoaDonRepository.ProductSales row : chiTietHoaDonRepository.findProductSales(
                today.minusDays(salesDays - 1L).atStartOfDay(), today.plusDays(1).atStartOfDay())) {
            soldByProduct.put(row.getProductId(), row.getQuantity() == null ? 0 : row.getQuantity());
        }
        Map<Long, Integer> incomingByProduct = new HashMap<>();
        for (Object[] row : purchaseOrderLineRepository.pendingIncomingByProduct()) {
            incomingByProduct.put((Long) row[0], ((Number) row[1]).intValue());
        }
        Map<Long, Object[]> latest = new HashMap<>();
        for (Object[] row : purchaseOrderLineRepository.latestPurchases()) {
            latest.putIfAbsent((Long) row[0], row);
        }

        List<Suggestion> result = new ArrayList<>();
        for (MatHang product : matHangRepository.findByDeletedAtIsNullOrderByTenMatHangAsc()) {
            long sold = soldByProduct.getOrDefault(product.getMaMatHang(), 0L);
            if (sold <= 0) {
                continue;
            }
            int stock = product.getQuantityInStock() == null ? 0 : product.getQuantityInStock();
            int incoming = incomingByProduct.getOrDefault(product.getMaMatHang(), 0);
            double daily = (double) sold / salesDays;
            double target = Math.ceil(daily * coverDays);
            int suggested = (int) Math.max(0, target - stock - incoming);
            if (suggested <= 0) {
                continue;
            }
            String orderQuantity;
            boolean bulk = false;
            String unitText;
            if (product.isBanTheoCan()) {
                orderQuantity = String.valueOf((suggested + 999) / 1000);
                unitText = "kg";
            } else if (product.isCoDonViLon() && suggested >= product.getHeSoQuyDoi() / 2) {
                bulk = true;
                orderQuantity = String.valueOf((suggested + product.getHeSoQuyDoi() - 1) / product.getHeSoQuyDoi());
                unitText = product.getDonViLon();
            } else {
                orderQuantity = String.valueOf(suggested);
                unitText = product.getDonViTinh();
            }
            Object[] last = latest.get(product.getMaMatHang());
            Supplier supplier = last == null ? null : (Supplier) last[1];
            if (supplier != null && supplier.isDeleted()) {
                supplier = null;
            }
            Double lastCost = last == null || last[2] == null ? null : ((Number) last[2]).doubleValue();
            result.add(new Suggestion(product, sold, daily, stock, incoming,
                    daily > 0 ? stock / daily : null, suggested, orderQuantity, bulk, unitText, lastCost, supplier));
        }
        result.sort(Comparator.comparing((Suggestion s) -> s.daysLeft() == null ? Double.MAX_VALUE : s.daysLeft()));
        return result;
    }

    /** Nhóm theo nhà cung cấp lần nhập gần nhất để lập một đơn đặt hàng cho mỗi nhà cung cấp. */
    public List<SupplierGroup> groupBySupplier(List<Suggestion> suggestions) {
        Map<Long, List<Suggestion>> grouped = new LinkedHashMap<>();
        Map<Long, Supplier> suppliers = new HashMap<>();
        for (Suggestion item : suggestions) {
            Long key = item.supplier() == null ? -1L : item.supplier().getId();
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(item);
            suppliers.put(key, item.supplier());
        }
        List<SupplierGroup> groups = new ArrayList<>();
        grouped.forEach((key, items) -> groups.add(new SupplierGroup(suppliers.get(key), items)));
        groups.sort(Comparator.comparing((SupplierGroup g) -> g.supplier() == null ? 1 : 0));
        return groups;
    }
}
