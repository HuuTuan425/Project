package com.vuhuutuan.Project.service;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Đọc trang tính đầu tiên của tệp .xlsx thành chữ, không cần thư viện ngoài. */
public final class ExcelReader {
    /** Giới hạn dung lượng sau giải nén để tệp cố ý nén quá mức không làm hết bộ nhớ. */
    private static final int MAX_UNZIPPED = 60_000_000;
    private static final int MAX_ROWS = 20_000;
    private static final int MAX_COLUMNS = 100;

    /** number: số dòng trong Excel; cells: nội dung từng cột (ô trống là chuỗi rỗng). */
    public record Row(int number, List<String> cells) {
        public String cell(int index) {
            return index < 0 || index >= cells.size() ? "" : cells.get(index);
        }
    }

    private ExcelReader() {
    }

    public static List<Row> read(InputStream input) {
        try {
            Map<String, byte[]> files = unzip(input);
            byte[] workbook = files.get("xl/workbook.xml");
            if (workbook == null) {
                throw new IllegalArgumentException(
                        "Tệp không phải Excel .xlsx. Hãy mở bằng Excel, chọn Lưu thành (Save As) → Excel Workbook (.xlsx).");
            }
            byte[] sheet = files.get(firstSheetPath(workbook, files.get("xl/_rels/workbook.xml.rels")));
            if (sheet == null) {
                throw new IllegalArgumentException("Không tìm thấy trang tính trong tệp Excel.");
            }
            return readSheet(sheet, readSharedStrings(files.get("xl/sharedStrings.xml")));
        } catch (IOException | XMLStreamException | NumberFormatException exception) {
            throw new IllegalArgumentException("Không đọc được tệp Excel. Hãy lưu lại dạng .xlsx rồi thử lại.");
        }
    }

    private static Map<String, byte[]> unzip(InputStream input) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        int total = 0;
        try (ZipInputStream zip = new ZipInputStream(input)) {
            ZipEntry entry;
            byte[] buffer = new byte[8192];
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName().replace('\\', '/');
                boolean wanted = name.equals("xl/workbook.xml") || name.equals("xl/_rels/workbook.xml.rels")
                        || name.equals("xl/sharedStrings.xml") || name.startsWith("xl/worksheets/");
                ByteArrayOutputStream content = new ByteArrayOutputStream();
                int read;
                while ((read = zip.read(buffer)) > 0) {
                    total += read;
                    if (total > MAX_UNZIPPED) {
                        throw new IllegalArgumentException("Tệp Excel quá lớn. Hãy chia nhỏ rồi nhập từng phần.");
                    }
                    if (wanted) {
                        content.write(buffer, 0, read);
                    }
                }
                if (wanted) {
                    files.put(name, content.toByteArray());
                }
            }
        }
        return files;
    }

    private static XMLStreamReader open(byte[] xml) throws XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);
        return factory.createXMLStreamReader(new ByteArrayInputStream(xml));
    }

    private static String firstSheetPath(byte[] workbook, byte[] relations) throws XMLStreamException {
        String relationId = null;
        XMLStreamReader xml = open(workbook);
        while (xml.hasNext() && relationId == null) {
            if (xml.next() == XMLStreamConstants.START_ELEMENT && xml.getLocalName().equals("sheet")) {
                for (int i = 0; i < xml.getAttributeCount(); i++) {
                    if (xml.getAttributeLocalName(i).equals("id")) {
                        relationId = xml.getAttributeValue(i);
                    }
                }
            }
        }
        if (relationId != null && relations != null) {
            xml = open(relations);
            while (xml.hasNext()) {
                if (xml.next() == XMLStreamConstants.START_ELEMENT && xml.getLocalName().equals("Relationship")
                        && relationId.equals(xml.getAttributeValue(null, "Id"))) {
                    String target = xml.getAttributeValue(null, "Target");
                    return target.startsWith("/") ? target.substring(1) : "xl/" + target;
                }
            }
        }
        return "xl/worksheets/sheet1.xml";
    }

    private static List<String> readSharedStrings(byte[] content) throws XMLStreamException {
        List<String> strings = new ArrayList<>();
        if (content == null) {
            return strings;
        }
        XMLStreamReader xml = open(content);
        while (xml.hasNext()) {
            if (xml.next() == XMLStreamConstants.START_ELEMENT && xml.getLocalName().equals("si")) {
                strings.add(readText(xml, "si"));
            }
        }
        return strings;
    }

    /** Gộp mọi đoạn chữ &lt;t&gt; bên trong một phần tử (chữ định dạng nhiều kiểu bị tách thành nhiều đoạn). */
    private static String readText(XMLStreamReader xml, String endElement) throws XMLStreamException {
        StringBuilder text = new StringBuilder();
        while (xml.hasNext()) {
            int event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                if (xml.getLocalName().equals("t")) {
                    text.append(xml.getElementText());
                } else if (xml.getLocalName().equals("rPh")) {
                    readText(xml, "rPh"); // chú âm tiếng Nhật, bỏ qua
                }
            } else if (event == XMLStreamConstants.END_ELEMENT && xml.getLocalName().equals(endElement)) {
                break;
            }
        }
        return text.toString();
    }

    private static List<Row> readSheet(byte[] content, List<String> strings) throws XMLStreamException {
        List<Row> rows = new ArrayList<>();
        XMLStreamReader xml = open(content);
        int rowNumber = 0;
        Map<Integer, String> cells = new TreeMap<>();
        int column = -1;
        while (xml.hasNext()) {
            int event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                if (xml.getLocalName().equals("row")) {
                    String number = xml.getAttributeValue(null, "r");
                    rowNumber = number == null ? rowNumber + 1 : Integer.parseInt(number);
                    cells.clear();
                    column = -1;
                } else if (xml.getLocalName().equals("c")) {
                    String reference = xml.getAttributeValue(null, "r");
                    column = reference == null ? column + 1 : columnIndex(reference);
                    String value = readCell(xml, xml.getAttributeValue(null, "t"), strings);
                    if (column < MAX_COLUMNS && !value.isBlank()) {
                        cells.put(column, value.strip());
                    }
                }
            } else if (event == XMLStreamConstants.END_ELEMENT && xml.getLocalName().equals("row") && !cells.isEmpty()) {
                if (rows.size() >= MAX_ROWS) {
                    throw new IllegalArgumentException("Tệp có hơn " + MAX_ROWS + " dòng. Hãy chia nhỏ rồi nhập từng phần.");
                }
                List<String> values = new ArrayList<>();
                cells.forEach((index, value) -> {
                    while (values.size() < index) {
                        values.add("");
                    }
                    values.add(value);
                });
                rows.add(new Row(rowNumber, values));
            }
        }
        return rows;
    }

    private static String readCell(XMLStreamReader xml, String type, List<String> strings) throws XMLStreamException {
        String value = "";
        while (xml.hasNext()) {
            int event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                if (xml.getLocalName().equals("v")) {
                    value = xml.getElementText();
                } else if (xml.getLocalName().equals("is")) {
                    value = readText(xml, "is");
                }
            } else if (event == XMLStreamConstants.END_ELEMENT && xml.getLocalName().equals("c")) {
                break;
            }
        }
        if ("s".equals(type) && !value.isEmpty()) {
            int index = Integer.parseInt(value.trim());
            return index < strings.size() ? strings.get(index) : "";
        }
        if ((type == null || type.equals("n")) && !value.isEmpty()) {
            // Mã vạch dài được Excel lưu dạng 8.934E12: viết lại đủ chữ số.
            BigDecimal number = new BigDecimal(value.trim());
            if (Math.abs((long) number.scale()) > 400) {
                return value; // số mũ vô lý, tránh viết ra hàng triệu chữ số
            }
            return number.signum() == 0 ? "0" : number.stripTrailingZeros().toPlainString();
        }
        return "e".equals(type) ? "" : value;
    }

    private static int columnIndex(String reference) {
        int index = 0;
        for (int i = 0; i < reference.length() && Character.isLetter(reference.charAt(i)); i++) {
            index = index * 26 + (Character.toUpperCase(reference.charAt(i)) - 'A' + 1);
        }
        return index - 1;
    }
}
