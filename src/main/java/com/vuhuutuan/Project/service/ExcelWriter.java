package com.vuhuutuan.Project.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Tạo tệp Excel (.xlsx) đơn giản không cần thư viện ngoài: mỗi trang tính có dòng tiêu đề, dòng ghi chú,
 * hàng tiêu đề cột in đậm và các dòng dữ liệu. Số tiền giữ kiểu số để Excel cộng, lọc được.
 */
public class ExcelWriter {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    // Chỉ số kiểu ô trong styles.xml
    private static final int STYLE_TEXT = 0;
    private static final int STYLE_TITLE = 1;
    private static final int STYLE_HEADER = 2;
    private static final int STYLE_MONEY = 3;
    private static final int STYLE_NUMBER = 4;
    private static final int STYLE_BOLD = 5;
    private static final int STYLE_BOLD_MONEY = 6;
    private static final int STYLE_DECIMAL = 7;

    private final List<Sheet> sheets = new ArrayList<>();

    /** Đánh dấu ô là tiền (định dạng 1.234.567) thay vì số thường. */
    public record Money(Number value) {
    }

    /** Ô in đậm (dùng cho dòng tổng cộng). */
    public record Bold(Object value) {
    }

    public static Money money(Number value) {
        return new Money(value == null ? 0 : value);
    }

    public static Bold bold(Object value) {
        return new Bold(value);
    }

    public Sheet sheet(String name, String title, String note, String... headers) {
        Sheet sheet = new Sheet(safeSheetName(name), title, note, List.of(headers));
        sheets.add(sheet);
        return sheet;
    }

    public static final class Sheet {
        private final String name;
        private final String title;
        private final String note;
        private final List<String> headers;
        private final List<Object[]> rows = new ArrayList<>();
        private int[] widths;

        private Sheet(String name, String title, String note, List<String> headers) {
            this.name = name;
            this.title = title;
            this.note = note;
            this.headers = headers;
        }

        public Sheet row(Object... values) {
            rows.add(values);
            return this;
        }

        /** Độ rộng cột (số ký tự), theo thứ tự các cột. */
        public Sheet widths(int... widths) {
            this.widths = widths;
            return this;
        }
    }

    public byte[] toBytes() {
        if (sheets.isEmpty()) {
            sheet("Trang1", null, null);
        }
        try (ByteArrayOutputStream output = new ByteArrayOutputStream();
             ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            put(zip, "[Content_Types].xml", contentTypes());
            put(zip, "_rels/.rels", """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                    <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                    </Relationships>""");
            put(zip, "xl/workbook.xml", workbook());
            put(zip, "xl/_rels/workbook.xml.rels", workbookRels());
            put(zip, "xl/styles.xml", styles());
            for (int i = 0; i < sheets.size(); i++) {
                put(zip, "xl/worksheets/sheet" + (i + 1) + ".xml", sheetXml(sheets.get(i)));
            }
            zip.finish();
            return output.toByteArray();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static void put(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.strip().getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private String contentTypes() {
        StringBuilder xml = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
                """);
        for (int i = 0; i < sheets.size(); i++) {
            xml.append("<Override PartName=\"/xl/worksheets/sheet").append(i + 1)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
        }
        return xml.append("</Types>").toString();
    }

    private String workbook() {
        StringBuilder xml = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""");
        for (int i = 0; i < sheets.size(); i++) {
            xml.append("<sheet name=\"").append(escape(sheets.get(i).name)).append("\" sheetId=\"").append(i + 1)
                    .append("\" r:id=\"rId").append(i + 1).append("\"/>");
        }
        return xml.append("</sheets></workbook>").toString();
    }

    private String workbookRels() {
        StringBuilder xml = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""");
        for (int i = 0; i < sheets.size(); i++) {
            xml.append("<Relationship Id=\"rId").append(i + 1)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                    .append(i + 1).append(".xml\"/>");
        }
        xml.append("<Relationship Id=\"rId").append(sheets.size() + 1)
                .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>");
        return xml.append("</Relationships>").toString();
    }

    private static String styles() {
        return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                <numFmts count="2"><numFmt numFmtId="164" formatCode="#,##0"/><numFmt numFmtId="165" formatCode="#,##0.###"/></numFmts>
                <fonts count="3">
                <font><sz val="11"/><name val="Arial"/></font>
                <font><b/><sz val="11"/><name val="Arial"/></font>
                <font><b/><sz val="14"/><name val="Arial"/></font>
                </fonts>
                <fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>
                <fill><patternFill patternType="solid"><fgColor rgb="FFE8EEF7"/><bgColor indexed="64"/></patternFill></fill></fills>
                <borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border>
                <border><left style="thin"><color rgb="FFB0B7C3"/></left><right style="thin"><color rgb="FFB0B7C3"/></right><top style="thin"><color rgb="FFB0B7C3"/></top><bottom style="thin"><color rgb="FFB0B7C3"/></bottom><diagonal/></border></borders>
                <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
                <cellXfs count="8">
                <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>
                <xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"/>
                <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>
                <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>
                <xf numFmtId="1" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>
                <xf numFmtId="0" fontId="1" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1"/>
                <xf numFmtId="164" fontId="1" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1"/>
                <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>
                </cellXfs>
                </styleSheet>""";
    }

    private static String sheetXml(Sheet sheet) {
        StringBuilder xml = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""");
        int columns = sheet.headers.size();
        for (Object[] row : sheet.rows) {
            columns = Math.max(columns, row.length);
        }
        int headerRow = 1 + (sheet.title != null ? 1 : 0) + (sheet.note != null ? 1 : 0)
                + (sheet.title != null || sheet.note != null ? 1 : 0);
        if (!sheet.headers.isEmpty()) {
            xml.append("<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"").append(headerRow)
                    .append("\" topLeftCell=\"A").append(headerRow + 1)
                    .append("\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>");
        }
        xml.append("<cols>");
        for (int c = 0; c < columns; c++) {
            int width = sheet.widths != null && c < sheet.widths.length ? sheet.widths[c] : 16;
            xml.append("<col min=\"").append(c + 1).append("\" max=\"").append(c + 1)
                    .append("\" width=\"").append(width).append("\" customWidth=\"1\"/>");
        }
        xml.append("</cols><sheetData>");
        int rowIndex = 1;
        if (sheet.title != null) {
            xml.append("<row r=\"").append(rowIndex).append("\">");
            textCell(xml, rowIndex, 0, sheet.title, STYLE_TITLE);
            xml.append("</row>");
            rowIndex++;
        }
        if (sheet.note != null) {
            xml.append("<row r=\"").append(rowIndex).append("\">");
            textCell(xml, rowIndex, 0, sheet.note, -1);
            xml.append("</row>");
            rowIndex++;
        }
        if (sheet.title != null || sheet.note != null) {
            rowIndex++;
        }
        if (!sheet.headers.isEmpty()) {
            xml.append("<row r=\"").append(rowIndex).append("\">");
            for (int c = 0; c < sheet.headers.size(); c++) {
                textCell(xml, rowIndex, c, sheet.headers.get(c), STYLE_HEADER);
            }
            xml.append("</row>");
            rowIndex++;
        }
        for (Object[] row : sheet.rows) {
            xml.append("<row r=\"").append(rowIndex).append("\">");
            for (int c = 0; c < row.length; c++) {
                valueCell(xml, rowIndex, c, row[c], false);
            }
            xml.append("</row>");
            rowIndex++;
        }
        return xml.append("</sheetData></worksheet>").toString();
    }

    private static void valueCell(StringBuilder xml, int row, int column, Object value, boolean bold) {
        if (value == null) {
            return;
        }
        if (value instanceof Bold b) {
            valueCell(xml, row, column, b.value(), true);
        } else if (value instanceof Money m) {
            numberCell(xml, row, column, m.value(), bold ? STYLE_BOLD_MONEY : STYLE_MONEY);
        } else if (value instanceof Integer || value instanceof Long) {
            numberCell(xml, row, column, (Number) value, bold ? STYLE_BOLD : STYLE_NUMBER);
        } else if (value instanceof Number number) {
            numberCell(xml, row, column, number, bold ? STYLE_BOLD : STYLE_DECIMAL);
        } else if (value instanceof LocalDateTime time) {
            textCell(xml, row, column, time.format(DATE_TIME), bold ? STYLE_BOLD : STYLE_TEXT);
        } else if (value instanceof LocalDate date) {
            textCell(xml, row, column, date.format(DATE), bold ? STYLE_BOLD : STYLE_TEXT);
        } else {
            textCell(xml, row, column, String.valueOf(value), bold ? STYLE_BOLD : STYLE_TEXT);
        }
    }

    private static void numberCell(StringBuilder xml, int row, int column, Number value, int style) {
        double number = value.doubleValue();
        if (!Double.isFinite(number)) {
            textCell(xml, row, column, "", style);
            return;
        }
        String text = value instanceof Integer || value instanceof Long
                ? String.valueOf(value.longValue())
                : java.math.BigDecimal.valueOf(number).stripTrailingZeros().toPlainString();
        xml.append("<c r=\"").append(ref(row, column)).append("\" s=\"").append(style).append("\"><v>")
                .append(text).append("</v></c>");
    }

    private static void textCell(StringBuilder xml, int row, int column, String text, int style) {
        xml.append("<c r=\"").append(ref(row, column)).append("\" t=\"inlineStr\"");
        if (style >= 0) {
            xml.append(" s=\"").append(style).append("\"");
        }
        xml.append("><is><t xml:space=\"preserve\">").append(escape(text)).append("</t></is></c>");
    }

    private static String ref(int row, int column) {
        StringBuilder letters = new StringBuilder();
        int c = column + 1;
        while (c > 0) {
            int remainder = (c - 1) % 26;
            letters.insert(0, (char) ('A' + remainder));
            c = (c - 1) / 26;
        }
        return letters.append(row).toString();
    }

    private static String escape(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            switch (ch) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                default -> {
                    // Bỏ ký tự điều khiển không hợp lệ trong XML.
                    if (ch >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') {
                        out.append(ch);
                    }
                }
            }
        }
        return out.toString();
    }

    private static String safeSheetName(String name) {
        String cleaned = name == null ? "Trang" : name.replaceAll("[\\[\\]:*?/\\\\]", " ").trim();
        if (cleaned.isEmpty()) {
            cleaned = "Trang";
        }
        return cleaned.length() > 31 ? cleaned.substring(0, 31) : cleaned;
    }
}
