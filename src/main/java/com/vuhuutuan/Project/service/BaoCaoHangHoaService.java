package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.repository.BaoCaoHangHoaRepository;
import com.vuhuutuan.Project.repository.MatHangRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Hàng bán chạy và bán chậm trong một khoảng ngày. Doanh thu theo số tiền khách thực trả (đã trừ khuyến mãi và
 * điểm thưởng) và đã trừ hàng khách trả lại trong khoảng ngày đó, cùng cách tính với báo cáo doanh thu.
 */
@Service
public class BaoCaoHangHoaService {
    public enum Order { SO_LUONG, DOANH_THU, LOI_NHUAN, BAN_CHAM }

    private final BaoCaoHangHoaRepository repository;
    private final MatHangRepository matHangRepository;

    public BaoCaoHangHoaService(BaoCaoHangHoaRepository repository, MatHangRepository matHangRepository) {
        this.repository = repository;
        this.matHangRepository = matHangRepository;
    }

    /** quantity, stock theo đơn vị lưu kho (gam với hàng cân ký); stockCost: tiền vốn của số hàng còn tồn. */
    public record Row(MatHang product, int quantity, double revenue, double profit, boolean costMissing, int stock,
                      double stockCost, LocalDateTime lastSold, int days) {
        public String quantityText() {
            return product.formatSoLuong(quantity);
        }

        public String stockText() {
            return product.formatSoLuong(stock);
        }

        /** Còn bán được bao nhiêu ngày nếu vẫn bán đều như vừa qua; null nếu không bán được hoặc đã hết hàng. */
        public Long daysOfCover() {
            return quantity <= 0 || stock <= 0 ? null : Math.round((double) stock * days / quantity);
        }

        public boolean unsold() {
            return quantity <= 0 && stock > 0;
        }

        public long daysSinceSold() {
            return lastSold == null ? -1 : ChronoUnit.DAYS.between(lastSold.toLocalDate(), LocalDate.now());
        }
    }

    public record Report(List<Row> rows, int soldCount, int unsoldCount, double unsoldCost) {
    }

    @Transactional(readOnly = true)
    public Report report(LocalDate from, LocalDate to, Long categoryId, Order order) {
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        Map<Long, double[]> totals = new HashMap<>();
        Map<Long, Double> gross = new HashMap<>();
        List<Object[]> lines = repository.findSoldLines(start, end);
        for (Object[] line : lines) {
            gross.merge((Long) line[0], number(line[3]) * number(line[4]), Double::sum);
        }
        for (Object[] line : lines) {
            double lineGross = number(line[3]) * number(line[4]);
            double invoiceGross = gross.get((Long) line[0]);
            double paid = invoiceGross <= 0 ? 0 : lineGross * number(line[1]) / invoiceGross;
            add(totals, (Long) line[2], number(line[3]), paid, line[5], 1);
        }
        for (Object[] line : repository.findReturnedLines(start, end)) {
            add(totals, (Long) line[0], number(line[1]), number(line[2]), line[3], -1);
        }
        Map<Long, LocalDateTime> lastSold = new HashMap<>();
        repository.findLastSold().forEach(row -> lastSold.put((Long) row[0], (LocalDateTime) row[1]));
        Map<Long, Double> stockCost = new HashMap<>();
        repository.sumStockCost().forEach(row -> stockCost.put((Long) row[0], number(row[1])));

        // Chưa hết khoảng ngày (tháng này) thì chỉ tính tới hôm nay để số ngày bán không bị dài hơn thực tế.
        LocalDate lastDay = to.isAfter(LocalDate.now()) ? LocalDate.now() : to;
        int days = (int) Math.max(1, ChronoUnit.DAYS.between(from, lastDay) + 1);
        List<Row> rows = new ArrayList<>();
        for (MatHang product : matHangRepository.findAll()) {
            double[] sums = totals.get(product.getMaMatHang());
            int stock = product.isDeleted() || product.getQuantityInStock() == null ? 0 : product.getQuantityInStock();
            if (sums == null && stock <= 0 || categoryId != null && (product.getDanhMuc() == null
                    || !categoryId.equals(product.getDanhMuc().getMaDanhMuc()))) {
                continue;
            }
            rows.add(new Row(product, sums == null ? 0 : (int) Math.round(sums[0]), sums == null ? 0 : sums[1],
                    sums == null ? 0 : sums[2], sums != null && sums[3] > 0, stock,
                    stock <= 0 ? 0 : stockCost.getOrDefault(product.getMaMatHang(), 0.0),
                    lastSold.get(product.getMaMatHang()), days));
        }
        int sold = (int) rows.stream().filter(row -> row.quantity() > 0).count();
        List<Row> unsold = rows.stream().filter(Row::unsold).toList();
        Comparator<Row> byName = Comparator.comparing(row -> row.product().getTenMatHang(), String.CASE_INSENSITIVE_ORDER);
        List<Row> sorted = (order == Order.BAN_CHAM
                ? rows.stream().filter(row -> row.stock() > 0)
                        // Không bán được món nào xếp đầu, món đọng nhiều vốn trước; sau đó là món còn lâu mới bán hết.
                        .sorted(Comparator.comparing(Row::unsold).reversed()
                                .thenComparing(Comparator.comparingDouble((Row row) ->
                                        row.unsold() ? row.stockCost() : row.daysOfCover()).reversed())
                                .thenComparing(byName))
                : rows.stream().filter(row -> row.quantity() != 0 || row.revenue() != 0)
                        .sorted(Comparator.comparingDouble((Row row) -> switch (order) {
                            // Hàng cân ký lưu theo gam: so sánh theo kg.
                            case SO_LUONG -> (double) row.quantity() / row.product().getHeSoGia();
                            case LOI_NHUAN -> row.profit();
                            default -> row.revenue();
                        }).reversed().thenComparing(byName))).toList();
        return new Report(sorted, sold, unsold.size(), unsold.stream().mapToDouble(Row::stockCost).sum());
    }

    /** sums: {số lượng, tiền khách trả, lãi, số dòng thiếu giá vốn}. */
    private static void add(Map<Long, double[]> totals, Long productId, double quantity, double paid, Object unitCost,
                            int sign) {
        double[] sums = totals.computeIfAbsent(productId, ignored -> new double[4]);
        sums[0] += sign * quantity;
        sums[1] += sign * paid;
        if (unitCost == null) {
            sums[3]++;
        } else {
            sums[2] += sign * (paid - number(unitCost) * quantity);
        }
    }

    private static double number(Object value) {
        return value == null ? 0 : ((Number) value).doubleValue();
    }
}
