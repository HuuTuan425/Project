package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.ChiTietHoaDon;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Tính thuế GTGT. Giá bán trong phần mềm là giá đã gồm thuế, nên thuế được tách ra từ số tiền khách trả:
 * thuế = tiền × thuế suất / (100 + thuế suất). Phần giảm giá được chia đều theo tỷ lệ cho các mặt hàng.
 */
public final class ThueGtgt {
    /** Các mức thuế suất chọn được; để trống là chưa khai thuế hoặc không chịu thuế. */
    public static final List<Integer> RATES = List.of(0, 5, 8, 10);

    /** rate = null: hàng chưa khai thuế suất hoặc không chịu thuế. */
    public record Row(Integer rate, double gross, double net, double vat) {
        public String label() {
            return rate == null ? "Không tính thuế" : rate + "%";
        }
    }

    private ThueGtgt() {
    }

    public static boolean isValidRate(Integer rate) {
        return rate == null || RATES.contains(rate);
    }

    public static double vatOf(double gross, Integer rate) {
        if (rate == null || rate <= 0) {
            return 0;
        }
        return BigDecimal.valueOf(gross).multiply(BigDecimal.valueOf(rate))
                .divide(BigDecimal.valueOf(100L + rate), 0, RoundingMode.HALF_UP).doubleValue();
    }

    /** Tách tiền hóa đơn theo từng mức thuế; tổng cột gross luôn bằng số tiền khách trả. */
    public static List<Row> breakdown(Collection<ChiTietHoaDon> lines, Double paidTotal) {
        Map<Integer, Double> byRate = new TreeMap<>(Comparator.nullsFirst(Comparator.naturalOrder()));
        double[] amounts = allocate(lines, paidTotal);
        int index = 0;
        for (ChiTietHoaDon line : lines) {
            byRate.merge(line.getThueSuat(), amounts[index++], Double::sum);
        }
        List<Row> rows = new ArrayList<>();
        byRate.forEach((rate, gross) -> {
            double vat = vatOf(gross, rate);
            rows.add(new Row(rate, gross, gross - vat, vat));
        });
        return rows;
    }

    /** Số tiền khách thực trả cho từng dòng hàng (sau giảm giá), làm tròn tới đồng, cộng lại đúng bằng tổng. */
    public static double[] allocate(Collection<ChiTietHoaDon> lines, Double paidTotal) {
        double[] gross = lines.stream()
                .mapToDouble(line -> (line.getGiaTaiThoiDiem() == null ? 0 : line.getGiaTaiThoiDiem())
                        * (line.getSoLuong() == null ? 0 : line.getSoLuong()))
                .toArray();
        double sum = 0;
        for (double value : gross) {
            sum += value;
        }
        double paid = paidTotal == null ? sum : paidTotal;
        double[] result = new double[gross.length];
        double cumulative = 0;
        double allocated = 0;
        for (int i = 0; i < gross.length; i++) {
            cumulative += gross[i];
            double target = i == gross.length - 1 ? paid : (sum <= 0 ? 0 : Math.round(paid * cumulative / sum));
            result[i] = target - allocated;
            allocated = target;
        }
        return result;
    }
}
