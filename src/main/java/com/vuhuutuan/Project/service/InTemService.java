package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.MatHang;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** In tem mã vạch và giá ra PDF: giấy cuộn cho máy in tem, hoặc giấy A4 đề can 24 tem. */
@Service
public class InTemService {
    private static final float MM = 72f / 25.4f;
    public static final int MAX_LABELS = 1000;
    /** Máy in tem phổ biến 203 điểm/inch: vạch rộng bội số của 0,125 mm thì nét in sắc. */
    private static final float DOT = 0.125f;

    public enum Layout {
        CUON_50X30("Cuộn 50 × 30 mm", 50, 30, 1, 1),
        CUON_40X30("Cuộn 40 × 30 mm", 40, 30, 1, 1),
        A4_24("Giấy A4 đề can 24 tem (70 × 37 mm)", 70, 37.125f, 3, 8);

        private final String title;
        private final float width;
        private final float height;
        private final int columns;
        private final int rows;

        Layout(String title, float width, float height, int columns, int rows) {
            this.title = title;
            this.width = width;
            this.height = height;
            this.columns = columns;
            this.rows = rows;
        }

        public String title() {
            return title;
        }
    }

    /** grams = 0: tem giá thường; lớn hơn 0: tem cho gói hàng đã cân. */
    public record Request(Long productId, int copies, int grams) {
    }

    private record Label(String name, String code, String price, String detail) {
    }

    private final MatHangService matHangService;

    public InTemService(MatHangService matHangService) {
        this.matHangService = matHangService;
    }

    /** Mặt hàng chưa có mã vạch được gán mã nội bộ để quầy thu ngân quét được. */
    @Transactional
    public byte[] create(List<Request> requests, Layout layout, int skip) throws IOException {
        int total = requests.stream().mapToInt(Request::copies).sum();
        if (total <= 0) {
            throw new IllegalArgumentException("Hãy nhập số tem cần in cho ít nhất một mặt hàng.");
        }
        if (total > MAX_LABELS) {
            throw new IllegalArgumentException("Mỗi lần in tối đa " + MAX_LABELS + " tem.");
        }
        LocalDateTime now = LocalDateTime.now();
        List<Label> labels = new ArrayList<>();
        for (Request request : requests) {
            MatHang product = matHangService.findById(request.productId());
            Label label = createLabel(product, request.grams(), now);
            for (int i = 0; i < request.copies(); i++) {
                labels.add(label);
            }
        }
        int perPage = layout.columns * layout.rows;
        int position = perPage == 1 ? 0 : Math.max(0, Math.min(perPage - 1, skip));
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PdfFonts fonts = PdfFonts.load(document);
            float pageWidth = perPage == 1 ? layout.width : 210;
            float pageHeight = perPage == 1 ? layout.height : 297;
            int index = 0;
            while (index < labels.size()) {
                PDPage page = new PDPage(new PDRectangle(pageWidth * MM, pageHeight * MM));
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    for (; position < perPage && index < labels.size(); position++, index++) {
                        float left = position % layout.columns * layout.width;
                        float top = pageHeight - (float) (position / layout.columns) * layout.height;
                        draw(content, fonts, labels.get(index), layout, left, top);
                    }
                }
                position = 0;
            }
            document.save(output);
            return output.toByteArray();
        }
    }

    private Label createLabel(MatHang product, int grams, LocalDateTime now) {
        Double price = product.getGiaApDung(now);
        if (price == null || price <= 0) {
            throw new IllegalArgumentException("\"" + product.getTenMatHang() + "\" chưa có giá bán.");
        }
        String unitPrice = AuditService.vnd(price) + "/" + product.getDonViGia();
        if (grams > 0) {
            if (!product.isBanTheoCan()) {
                throw new IllegalArgumentException("\"" + product.getTenMatHang() + "\" không phải hàng bán theo cân.");
            }
            return new Label(product.getTenMatHang(), MaVach.forWeighed(product.getMaMatHang(), grams),
                    AuditService.vnd(Math.round(price * grams / 1000)),
                    product.formatSoLuong(grams) + " × " + unitPrice + " · "
                            + LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM")));
        }
        if (product.getMaVach() == null) {
            String code = MaVach.forProduct(product.getMaMatHang());
            if (matHangService.barcodeTaken(code, product.getMaMatHang())) {
                throw new IllegalArgumentException("Không tạo được mã vạch cho \"" + product.getTenMatHang()
                        + "\". Hãy nhập mã vạch ở trang sửa mặt hàng.");
            }
            product.setMaVach(code);
            matHangService.save(product);
        }
        return new Label(product.getTenMatHang(), product.getMaVach(), unitPrice, null);
    }

    private static void draw(PDPageContentStream content, PdfFonts fonts, Label label, Layout layout,
                             float left, float top) throws IOException {
        float padding = 2f;
        float inner = layout.width - padding * 2;
        float center = left + layout.width / 2;
        float nameSize = layout.width < 45 ? 7.5f : 8.5f;
        float y = top - padding - nameSize / MM * 0.8f;
        for (String line : wrap(label.name(), fonts.bold(), nameSize, inner, 2)) {
            text(content, fonts.bold(), nameSize, line, center, y);
            y -= nameSize / MM * 1.1f;
        }

        float bottom = top - layout.height + padding;
        float priceSize = fit(label.price(), fonts.bold(), layout.width < 45 ? 12 : 14, inner);
        text(content, fonts.bold(), priceSize, label.price(), center, bottom + 0.6f);
        float codeBottom = bottom + priceSize / MM * 0.8f + 1.6f;
        if (label.detail() != null) {
            float detailSize = fit(label.detail(), fonts.regular(), 7, inner);
            text(content, fonts.regular(), detailSize, label.detail(), center, codeBottom);
            codeBottom += detailSize / MM * 0.8f + 0.8f;
        }
        text(content, fonts.regular(), 6.5f, label.code(), center, codeBottom);
        codeBottom += 6.5f / MM * 0.8f + 0.5f;

        String bars = MaVach.modules(label.code());
        // Chừa khoảng trống 9 vạch mỗi bên để máy quét nhận ra điểm đầu và cuối.
        float module = (float) Math.floor(layout.width / (bars.length() + 18) / DOT) * DOT;
        if (module < DOT * 1.5f) {
            throw new IllegalArgumentException("Mã vạch " + label.code() + " quá dài so với khổ tem. Hãy chọn khổ lớn hơn.");
        }
        float barTop = y + nameSize / MM * 0.7f;
        float height = Math.min(barTop - codeBottom, 16);
        float x = center - bars.length() * module / 2;
        for (int i = 0; i < bars.length(); ) {
            int end = i;
            while (end < bars.length() && bars.charAt(end) == bars.charAt(i)) {
                end++;
            }
            if (bars.charAt(i) == '1') {
                content.addRect((x + i * module) * MM, codeBottom * MM, (end - i) * module * MM, height * MM);
            }
            i = end;
        }
        content.fill();
    }

    private static float width(String text, PDFont font, float size) throws IOException {
        return font.getStringWidth(text) / 1000 * size / MM;
    }

    private static float fit(String text, PDFont font, float size, float max) throws IOException {
        float width = width(text, font, size);
        return width <= max ? size : size * max / width;
    }

    private static List<String> wrap(String text, PDFont font, float size, float max, int maxLines) throws IOException {
        List<String> lines = new ArrayList<>();
        String line = "";
        String[] words = PdfFonts.printable(font, text).split(" ");
        for (int i = 0; i < words.length; i++) {
            String candidate = line.isEmpty() ? words[i] : line + " " + words[i];
            if (line.isEmpty() || width(candidate, font, size) <= max) {
                line = candidate;
                continue;
            }
            if (lines.size() == maxLines - 1) {
                line = candidate; // dòng cuối: gom phần còn lại rồi cắt bớt bên dưới
                continue;
            }
            lines.add(line);
            line = words[i];
        }
        lines.add(line);
        for (int i = 0; i < lines.size(); i++) {
            String value = lines.get(i);
            if (width(value, font, size) > max) {
                while (value.length() > 1 && width(value + "…", font, size) > max) {
                    value = value.substring(0, value.length() - 1);
                }
                lines.set(i, value.trim() + "…");
            }
        }
        return lines;
    }

    private static void text(PDPageContentStream content, PDFont font, float size, String text,
                             float centerMm, float baselineMm) throws IOException {
        content.beginText();
        content.setFont(font, size);
        content.newLineAtOffset((centerMm - width(text, font, size) / 2) * MM, baselineMm * MM);
        content.showText(text);
        content.endText();
    }
}
