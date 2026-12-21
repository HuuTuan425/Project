package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.DanhMuc;
import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.repository.DanhMucRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Nhập mặt hàng từ Excel. Đọc tệp rồi cho xem trước (thêm mới, cập nhật, bỏ qua, lỗi); chỉ lưu khi người dùng
 * xác nhận. Tồn kho không nhập ở đây vì hàng phải vào kho qua phiếu nhập để có lô và giá vốn.
 */
@Service
public class NhapExcelService {
    public enum Column {
        MA("Mã"), MA_VACH("Mã vạch"), TEN("Tên mặt hàng"), DANH_MUC("Danh mục"), DON_VI("Đơn vị tính"),
        THEO_CAN("Bán theo cân"), GIA("Giá bán"), THUE("Thuế GTGT (%)"), DON_VI_LON("Đơn vị lớn"),
        QUY_DOI("Số lượng quy đổi"), HANG_SX("Hãng sản xuất"), TON_TOI_THIEU("Tồn kho tối thiểu");

        private final String title;

        Column(String title) {
            this.title = title;
        }

        public String title() {
            return title;
        }
    }

    public enum Action { THEM, CAP_NHAT, BO_QUA, LOI }

    /** Một dòng đã đọc; giá trị null nghĩa là ô để trống. */
    public record Item(int row, Action action, String message, Long productId, String barcode, String name,
                       String category, String unit, Boolean weighted, Double price, Integer vat, String bulkUnit,
                       Integer bulkFactor, String manufacturer, Integer minStock) {
    }

    public record Plan(String fileName, List<Item> items, List<String> newCategories) {
        public long count(Action action) {
            return items.stream().filter(item -> item.action() == action).count();
        }

        public long toAdd() {
            return count(Action.THEM);
        }

        public long toUpdate() {
            return count(Action.CAP_NHAT);
        }

        public long skipped() {
            return count(Action.BO_QUA);
        }

        public long errors() {
            return count(Action.LOI);
        }
    }

    private final MatHangService matHangService;
    private final DanhMucRepository danhMucRepository;

    public NhapExcelService(MatHangService matHangService, DanhMucRepository danhMucRepository) {
        this.matHangService = matHangService;
        this.danhMucRepository = danhMucRepository;
    }

    /** Tệp mẫu; withProducts: điền sẵn các mặt hàng đang có để sửa hàng loạt rồi nhập lại. */
    @Transactional(readOnly = true)
    public byte[] template(boolean withProducts) {
        String[] titles = java.util.Arrays.stream(Column.values()).map(Column::title).toArray(String[]::new);
        ExcelWriter excel = new ExcelWriter();
        ExcelWriter.Sheet sheet = excel.sheet("Mặt hàng", "DANH SÁCH MẶT HÀNG",
                "Bắt buộc: Tên mặt hàng, Danh mục, Giá bán. Giữ nguyên hàng tiêu đề cột. "
                        + "Khi cập nhật hàng đã có, ô để trống là giữ nguyên.", titles)
                .widths(8, 18, 34, 20, 12, 13, 13, 14, 12, 16, 20, 17);
        if (withProducts) {
            for (MatHang p : matHangService.findAll()) {
                sheet.row(p.getMaMatHang(), p.getMaVach(), p.getTenMatHang(),
                        p.getDanhMuc() == null ? "" : p.getDanhMuc().getTenDanhMuc(), p.getDonViTinh(),
                        p.isBanTheoCan() ? "Có" : "", p.getGiaBanGoc(),
                        p.getThueSuat(), p.getDonViLon(), p.getHeSoQuyDoi(), p.getHangSanXuat(), p.getTonKhoToiThieu());
            }
        } else {
            sheet.row(null, "8934563138165", "Mì Hảo Hảo tôm chua cay 75g", "Đồ khô", "gói", "", 4500, 8, "thùng", 30,
                    "Acecook", 50);
            sheet.row(null, null, "Cam sành", "Trái cây", "kg", "Có", 45000, null, null, null, null, 5);
        }
        return excel.toBytes();
    }

    @Transactional(readOnly = true)
    public Plan read(String fileName, InputStream input, boolean updateExisting) {
        List<ExcelReader.Row> rows = ExcelReader.read(input);
        Map<Column, Integer> columns = null;
        int start = 0;
        for (int i = 0; i < Math.min(rows.size(), 15) && columns == null; i++) {
            Map<Column, Integer> found = findColumns(rows.get(i));
            if (found.containsKey(Column.TEN) && found.containsKey(Column.GIA)) {
                columns = found;
                start = i + 1;
            }
        }
        if (columns == null) {
            throw new IllegalArgumentException(
                    "Không thấy hàng tiêu đề có cột “Tên mặt hàng” và “Giá bán”. Hãy tải tệp mẫu và nhập theo mẫu.");
        }

        Map<Long, MatHang> byId = new HashMap<>();
        Map<String, MatHang> byBarcode = new HashMap<>();
        Map<String, MatHang> byName = new HashMap<>();
        for (MatHang product : matHangService.findAll()) {
            byId.put(product.getMaMatHang(), product);
            if (product.getMaVach() != null) {
                byBarcode.put(product.getMaVach().toLowerCase(Locale.ROOT), product);
            }
            byName.put(key(product.getTenMatHang()), product);
        }
        Set<String> categories = new HashSet<>();
        danhMucRepository.findAll().forEach(category -> categories.add(key(category.getTenDanhMuc())));

        Set<String> seenBarcodes = new HashSet<>();
        Set<String> seenNames = new HashSet<>();
        Set<Long> seenProducts = new HashSet<>();
        Map<String, String> newCategories = new java.util.LinkedHashMap<>();
        List<Item> items = new ArrayList<>();
        for (ExcelReader.Row row : rows.subList(start, rows.size())) {
            Draft draft = parse(row, columns);
            MatHang existing = draft.id != null ? byId.get(draft.id) : null;
            if (draft.id != null && existing == null) {
                draft.error("Không có mặt hàng mã " + draft.id + ". Để trống cột Mã nếu là hàng mới");
            }
            if (existing == null && draft.id == null && draft.barcode != null) {
                existing = byBarcode.get(draft.barcode.toLowerCase(Locale.ROOT));
            }
            if (existing == null && draft.id == null && draft.name != null) {
                MatHang sameName = byName.get(key(draft.name));
                // Trùng tên nhưng khác mã vạch là hai mặt hàng khác nhau.
                if (sameName != null && (draft.barcode == null || sameName.getMaVach() == null)) {
                    existing = sameName;
                }
            }
            if (existing != null && !seenProducts.add(existing.getMaMatHang())) {
                draft.error("Trùng với một dòng phía trên");
            }
            if (draft.barcode != null) {
                if (!seenBarcodes.add(draft.barcode.toLowerCase(Locale.ROOT))) {
                    draft.error("Mã vạch bị lặp trong tệp");
                } else if (matHangService.barcodeTaken(draft.barcode, existing == null ? null : existing.getMaMatHang())) {
                    draft.error("Mã vạch đã thuộc về mặt hàng khác (có thể là hàng đã xóa)");
                }
            } else if (existing == null && draft.name != null && !seenNames.add(key(draft.name))) {
                draft.error("Tên bị lặp trong tệp");
            }
            if (existing == null) {
                draft.requireForNew();
            } else {
                draft.checkUpdate(existing, matHangService);
            }
            Action action = draft.message != null ? Action.LOI
                    : existing == null ? Action.THEM : updateExisting ? Action.CAP_NHAT : Action.BO_QUA;
            String message = draft.message != null ? draft.message
                    : action == Action.BO_QUA ? "Đã có trong phần mềm (MH " + existing.getMaMatHang() + ")" : "";
            if ((action == Action.THEM || action == Action.CAP_NHAT) && draft.category != null
                    && !categories.contains(key(draft.category))) {
                newCategories.putIfAbsent(key(draft.category), draft.category);
            }
            items.add(draft.toItem(row.number(), action, message, existing == null ? null : existing.getMaMatHang()));
        }
        if (items.isEmpty()) {
            throw new IllegalArgumentException("Tệp chưa có dòng mặt hàng nào bên dưới hàng tiêu đề.");
        }
        return new Plan(fileName, items, List.copyOf(newCategories.values()));
    }

    /** Lưu các dòng hợp lệ; lỗi giữa chừng thì không lưu dòng nào. Trả về {số thêm, số cập nhật}. */
    @Transactional
    public int[] apply(Plan plan) {
        Map<String, DanhMuc> categories = new HashMap<>();
        danhMucRepository.findAll().forEach(category -> categories.put(key(category.getTenDanhMuc()), category));
        int added = 0;
        int updated = 0;
        for (Item item : plan.items()) {
            if (item.action() != Action.THEM && item.action() != Action.CAP_NHAT) {
                continue;
            }
            boolean isNew = item.action() == Action.THEM;
            MatHang product = isNew ? new MatHang() : matHangService.findById(item.productId());
            if (item.barcode() != null) {
                if (matHangService.barcodeTaken(item.barcode(), item.productId())) {
                    throw new IllegalArgumentException("Dòng " + item.row()
                            + ": mã vạch vừa được gán cho mặt hàng khác. Hãy tải tệp lên lại.");
                }
                product.setMaVach(item.barcode());
            }
            if (item.name() != null) {
                product.setTenMatHang(item.name());
            }
            if (item.category() != null) {
                product.setDanhMuc(categories.computeIfAbsent(key(item.category()), ignored -> {
                    DanhMuc category = new DanhMuc();
                    category.setTenDanhMuc(item.category());
                    return danhMucRepository.save(category);
                }));
            }
            if (item.weighted() != null) {
                product.setBanTheoCan(item.weighted());
            }
            if (product.isBanTheoCan()) {
                product.setDonViTinh("kg");
                product.setDonViLon(null);
                product.setHeSoQuyDoi(null);
            } else {
                if (item.unit() != null) {
                    product.setDonViTinh(item.unit());
                }
                if (item.bulkUnit() != null) {
                    product.setDonViLon(item.bulkUnit());
                    product.setHeSoQuyDoi(item.bulkFactor());
                }
            }
            if (item.price() != null) {
                product.setGiaBanGoc(item.price());
            }
            if (item.vat() != null) {
                product.setThueSuat(item.vat());
            }
            if (item.manufacturer() != null) {
                product.setHangSanXuat(item.manufacturer());
            }
            if (item.minStock() != null) {
                product.setTonKhoToiThieu(item.minStock());
            }
            if (isNew) {
                product.setQuantityInStock(0);
                added++;
            } else {
                updated++;
            }
            matHangService.save(product);
        }
        return new int[]{added, updated};
    }

    private static Map<Column, Integer> findColumns(ExcelReader.Row row) {
        Map<Column, Integer> found = new EnumMap<>(Column.class);
        for (int i = 0; i < row.cells().size(); i++) {
            String title = key(row.cell(i));
            Column column = switch (title) {
                case "ma", "ma mat hang", "ma hang" -> Column.MA;
                case "ma vach", "barcode" -> Column.MA_VACH;
                case "ten mat hang", "ten hang", "ten san pham", "mat hang" -> Column.TEN;
                case "danh muc", "nhom hang", "loai hang" -> Column.DANH_MUC;
                case "don vi tinh", "don vi", "dvt" -> Column.DON_VI;
                case "ban theo can" -> Column.THEO_CAN;
                case "gia ban", "gia ban goc", "gia" -> Column.GIA;
                case "thue gtgt (%)", "thue gtgt", "thue vat", "vat", "thue suat" -> Column.THUE;
                case "don vi lon" -> Column.DON_VI_LON;
                case "so luong quy doi", "quy doi" -> Column.QUY_DOI;
                case "hang san xuat", "nha san xuat" -> Column.HANG_SX;
                case "ton kho toi thieu", "ton toi thieu" -> Column.TON_TOI_THIEU;
                default -> null;
            };
            if (column != null) {
                found.putIfAbsent(column, i);
            }
        }
        return found;
    }

    private static Draft parse(ExcelReader.Row row, Map<Column, Integer> columns) {
        Draft draft = new Draft();
        java.util.function.Function<Column, String> read = column -> {
            String text = row.cell(columns.getOrDefault(column, -1)).trim();
            return text.isEmpty() ? null : text;
        };
        BigDecimal id = draft.number(read.apply(Column.MA), "Mã");
        draft.id = id == null ? null : id.longValue();
        draft.barcode = read.apply(Column.MA_VACH);
        if (draft.barcode != null && (draft.barcode.length() > 50 || !draft.barcode.matches("[0-9A-Za-z-]+"))) {
            draft.error("Mã vạch chỉ gồm chữ số, chữ cái không dấu hoặc gạch ngang (tối đa 50)");
        }
        draft.name = draft.text(read.apply(Column.TEN), 150, "Tên mặt hàng");
        draft.category = draft.text(read.apply(Column.DANH_MUC), 80, "Danh mục");
        draft.unit = draft.text(read.apply(Column.DON_VI), 20, "Đơn vị tính");
        draft.bulkUnit = draft.text(read.apply(Column.DON_VI_LON), 20, "Đơn vị lớn");
        draft.manufacturer = draft.text(read.apply(Column.HANG_SX), 255, "Hãng sản xuất");
        String weighted = read.apply(Column.THEO_CAN);
        if (weighted != null) {
            switch (key(weighted)) {
                case "co", "x", "1", "yes", "true", "dung" -> draft.weighted = true;
                case "khong", "0", "no", "false", "sai" -> draft.weighted = false;
                default -> draft.error("Cột Bán theo cân chỉ ghi Có hoặc Không");
            }
        }
        BigDecimal price = draft.number(read.apply(Column.GIA), "Giá bán");
        if (price != null) {
            if (price.signum() <= 0 || price.compareTo(BigDecimal.valueOf(1_000_000_000_000L)) > 0) {
                draft.error("Giá bán phải lớn hơn 0");
            }
            draft.price = price.doubleValue();
        }
        String vat = read.apply(Column.THUE);
        BigDecimal rate = draft.number(vat == null ? null : vat.replace("%", ""), "Thuế GTGT");
        if (rate != null) {
            // Ô định dạng phần trăm trong Excel lưu 8% là 0,08.
            if (rate.signum() > 0 && rate.compareTo(BigDecimal.ONE) < 0) {
                rate = rate.multiply(BigDecimal.valueOf(100));
            }
            draft.vat = rate.intValue();
            if (rate.stripTrailingZeros().scale() > 0 || !ThueGtgt.isValidRate(draft.vat)) {
                draft.error("Thuế GTGT chỉ nhận 0, 5, 8 hoặc 10");
            }
        }
        BigDecimal factor = draft.number(read.apply(Column.QUY_DOI), "Số lượng quy đổi");
        if (factor != null) {
            if (factor.compareTo(BigDecimal.TWO) < 0 || factor.compareTo(BigDecimal.valueOf(10_000)) > 0
                    || factor.stripTrailingZeros().scale() > 0) {
                draft.error("Số lượng quy đổi phải là số nguyên từ 2 đến 10.000");
            }
            draft.bulkFactor = factor.intValue();
        }
        if ((draft.bulkUnit == null) != (draft.bulkFactor == null)) {
            draft.error("Đơn vị lớn và Số lượng quy đổi phải ghi cùng nhau");
        }
        BigDecimal minStock = draft.number(read.apply(Column.TON_TOI_THIEU), "Tồn kho tối thiểu");
        if (minStock != null) {
            if (minStock.signum() < 0 || minStock.compareTo(BigDecimal.valueOf(1_000_000)) > 0
                    || minStock.stripTrailingZeros().scale() > 0) {
                draft.error("Tồn kho tối thiểu phải là số nguyên từ 0 đến 1.000.000");
            }
            draft.minStock = minStock.intValue();
        }
        return draft;
    }

    /** So sánh không phân biệt hoa thường, dấu và khoảng trắng thừa. */
    static String key(String text) {
        return Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('đ', 'd').replace('Đ', 'D')
                .trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static final class Draft {
        private Long id;
        private String barcode;
        private String name;
        private String category;
        private String unit;
        private Boolean weighted;
        private Double price;
        private Integer vat;
        private String bulkUnit;
        private Integer bulkFactor;
        private String manufacturer;
        private Integer minStock;
        private String message;

        private void error(String text) {
            message = message == null ? text : message + ". " + text;
        }

        private String text(String value, int max, String label) {
            if (value != null && value.length() > max) {
                error(label + " dài quá " + max + " ký tự");
            }
            return value;
        }

        /** Nhận 25000, 25.000, 25,000, "25.000 đ". */
        private BigDecimal number(String value, String label) {
            if (value == null) {
                return null;
            }
            String digits = value.replaceAll("(?i)(vnđ|vnd|đ|₫)", "").replaceAll("[\\s\\u00A0]", "");
            if (digits.matches("\\d{1,3}([.,]\\d{3})+")) {
                digits = digits.replaceAll("[.,]", "");
            }
            try {
                return new BigDecimal(digits.replace(',', '.'));
            } catch (NumberFormatException exception) {
                error(label + " không phải là số");
                return null;
            }
        }

        private void requireForNew() {
            if (name == null) {
                error("Thiếu tên mặt hàng");
            }
            if (category == null) {
                error("Thiếu danh mục");
            }
            if (price == null && (message == null || !message.contains("Giá bán"))) {
                error("Thiếu giá bán");
            }
            if (!Boolean.TRUE.equals(weighted) && bulkUnit != null
                    && bulkUnit.equalsIgnoreCase(unit != null ? unit : new MatHang().getDonViTinh())) {
                error("Đơn vị lớn phải khác đơn vị tính");
            }
        }

        private void checkUpdate(MatHang existing, MatHangService service) {
            if (weighted != null && weighted != existing.isBanTheoCan() && service.hasStockHistory(existing)) {
                error("Hàng đã có tồn kho nên không đổi được giữa bán theo cân và bán theo cái");
            }
            if (price != null && existing.getGiaKhuyenMai() != null && existing.getGiaKhuyenMai() > price
                    && !Objects.equals(price, existing.getGiaBanGoc())) {
                error("Giá bán mới thấp hơn giá khuyến mãi đang đặt");
            }
            if (!existing.isBanTheoCan() && !Boolean.TRUE.equals(weighted)) {
                String base = unit != null ? unit : existing.getDonViTinh();
                String bulk = bulkUnit != null ? bulkUnit : existing.getDonViLon();
                if (base.equalsIgnoreCase(bulk)) {
                    error("Đơn vị lớn phải khác đơn vị tính");
                }
            }
        }

        private Item toItem(int row, Action action, String text, Long productId) {
            return new Item(row, action, text, productId, barcode, name, category, unit, weighted, price, vat,
                    bulkUnit, bulkFactor, manufacturer, minStock);
        }
    }

    /** Tên cột để hiện trong hướng dẫn. */
    public static Set<String> titles() {
        Set<String> titles = new LinkedHashSet<>();
        for (Column column : Column.values()) {
            titles.add(column.title());
        }
        return titles;
    }
}
