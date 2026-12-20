package com.vuhuutuan.Project.service;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Xuất báo cáo doanh thu ra file Excel (.xlsx) gồm 4 trang tính. */
@Service
public class ReportExcelService {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public byte[] export(HoaDonService.SalesSummary summary) {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Styles styles = new Styles(workbook);
            writeOverview(workbook.createSheet("Tổng quan"), summary, styles);
            writePeriods(workbook.createSheet(summary.monthly() ? "Theo tháng" : "Theo ngày"), summary, styles);
            writeTopProducts(workbook.createSheet("Mặt hàng bán chạy"), summary, styles);
            writeCashiers(workbook.createSheet("Theo thu ngân"), summary, styles);
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new UncheckedIOException("Không tạo được file Excel.", exception);
        }
    }

    private void writeOverview(Sheet sheet, HoaDonService.SalesSummary summary, Styles styles) {
        Row title = sheet.createRow(0);
        text(title, 0, "BÁO CÁO DOANH THU", styles.title);
        Row range = sheet.createRow(1);
        text(range, 0, "Từ " + summary.from().format(DATE) + " đến " + summary.to().format(DATE), null);
        Row created = sheet.createRow(2);
        text(created, 0, "Ngày xuất: " + LocalDateTime.now().format(DATE_TIME), null);

        Row header = sheet.createRow(4);
        text(header, 0, "Chỉ số", styles.header);
        text(header, 1, "Giá trị", styles.header);
        int row = 5;
        row = overviewRow(sheet, row, "Tổng doanh thu (đ)", summary.revenue(), styles);
        Row invoices = sheet.createRow(row++);
        text(invoices, 0, "Số hóa đơn", styles.cell);
        number(invoices, 1, summary.invoiceCount(), styles.integer);
        row = overviewRow(sheet, row, "Tổng giá vốn (đ)", summary.cost(), styles);
        row = overviewRow(sheet, row, "Doanh thu dòng hàng có giá vốn (đ)", summary.costedRevenue(), styles);
        overviewRow(sheet, row, "Lợi nhuận gộp (đ)", summary.grossProfit(), styles);

        Row note = sheet.createRow(row + 2);
        text(note, 0, "Hóa đơn đã hủy không được tính. Lợi nhuận chưa trừ chi phí vận hành.", null);
        sheet.setColumnWidth(0, 38 * 256);
        sheet.setColumnWidth(1, 20 * 256);
    }

    private int overviewRow(Sheet sheet, int rowIndex, String label, BigDecimal value, Styles styles) {
        Row row = sheet.createRow(rowIndex);
        text(row, 0, label, styles.cell);
        number(row, 1, value.doubleValue(), styles.money);
        return rowIndex + 1;
    }

    private void writePeriods(Sheet sheet, HoaDonService.SalesSummary summary, Styles styles) {
        Row header = sheet.createRow(0);
        text(header, 0, summary.monthly() ? "Tháng" : "Ngày", styles.header);
        text(header, 1, "Số hóa đơn", styles.header);
        text(header, 2, "Doanh thu (đ)", styles.header);
        int rowIndex = 1;
        for (HoaDonService.PeriodRevenue period : summary.revenueByPeriod()) {
            Row row = sheet.createRow(rowIndex++);
            text(row, 0, period.label(), styles.cell);
            number(row, 1, period.invoiceCount(), styles.integer);
            number(row, 2, period.revenue().doubleValue(), styles.money);
        }
        totalRow(sheet, rowIndex, 1, 2, styles);
        sheet.setColumnWidth(0, 14 * 256);
        sheet.setColumnWidth(1, 14 * 256);
        sheet.setColumnWidth(2, 20 * 256);
    }

    private void writeTopProducts(Sheet sheet, HoaDonService.SalesSummary summary, Styles styles) {
        Row header = sheet.createRow(0);
        text(header, 0, "Hạng", styles.header);
        text(header, 1, "Mặt hàng", styles.header);
        text(header, 2, "Số lượng bán", styles.header);
        text(header, 3, "Doanh số (đ)", styles.header);
        int rowIndex = 1;
        for (HoaDonService.ProductSales product : summary.topProducts()) {
            Row row = sheet.createRow(rowIndex);
            number(row, 0, rowIndex, styles.integer);
            text(row, 1, product.productName(), styles.cell);
            number(row, 2, product.quantity(), styles.integer);
            number(row, 3, product.sales().doubleValue(), styles.money);
            rowIndex++;
        }
        Row note = sheet.createRow(rowIndex + 1);
        text(note, 0, "Doanh số tính theo giá bán tại thời điểm bán, trước khi trừ điểm thưởng.", null);
        sheet.setColumnWidth(0, 8 * 256);
        sheet.setColumnWidth(1, 36 * 256);
        sheet.setColumnWidth(2, 14 * 256);
        sheet.setColumnWidth(3, 20 * 256);
    }

    private void writeCashiers(Sheet sheet, HoaDonService.SalesSummary summary, Styles styles) {
        Row header = sheet.createRow(0);
        text(header, 0, "Thu ngân", styles.header);
        text(header, 1, "Số hóa đơn", styles.header);
        text(header, 2, "Doanh thu (đ)", styles.header);
        int rowIndex = 1;
        for (HoaDonService.CashierSales cashier : summary.cashierSales()) {
            Row row = sheet.createRow(rowIndex++);
            text(row, 0, cashier.cashier(), styles.cell);
            number(row, 1, cashier.invoiceCount(), styles.integer);
            number(row, 2, cashier.revenue().doubleValue(), styles.money);
        }
        totalRow(sheet, rowIndex, 1, 2, styles);
        sheet.setColumnWidth(0, 30 * 256);
        sheet.setColumnWidth(1, 14 * 256);
        sheet.setColumnWidth(2, 20 * 256);
    }

    /** Dòng "Tổng cộng" dùng công thức SUM để người xem sửa số liệu thì tổng tự cập nhật. */
    private void totalRow(Sheet sheet, int rowIndex, int countColumn, int moneyColumn, Styles styles) {
        Row row = sheet.createRow(rowIndex);
        text(row, 0, "Tổng cộng", styles.header);
        if (rowIndex > 1) {
            formula(row, countColumn, "SUM(" + column(countColumn) + "2:" + column(countColumn) + rowIndex + ")",
                    styles.totalInteger);
            formula(row, moneyColumn, "SUM(" + column(moneyColumn) + "2:" + column(moneyColumn) + rowIndex + ")",
                    styles.totalMoney);
        }
    }

    private static String column(int index) {
        return String.valueOf((char) ('A' + index));
    }

    private static void text(Row row, int column, String value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value == null ? "" : value);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private static void number(Row row, int column, double value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private static void formula(Row row, int column, String formula, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellFormula(formula);
        cell.setCellStyle(style);
    }

    private static final class Styles {
        final CellStyle title;
        final CellStyle header;
        final CellStyle cell;
        final CellStyle money;
        final CellStyle integer;
        final CellStyle totalMoney;
        final CellStyle totalInteger;

        Styles(Workbook workbook) {
            DataFormat format = workbook.createDataFormat();

            Font titleFont = workbook.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);
            title = workbook.createCellStyle();
            title.setFont(titleFont);

            Font boldFont = workbook.createFont();
            boldFont.setBold(true);
            header = bordered(workbook);
            header.setFont(boldFont);
            header.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            cell = bordered(workbook);
            money = bordered(workbook);
            money.setDataFormat(format.getFormat("#,##0"));
            integer = bordered(workbook);
            integer.setDataFormat(format.getFormat("0"));

            totalMoney = bordered(workbook);
            totalMoney.setFont(boldFont);
            totalMoney.setDataFormat(format.getFormat("#,##0"));
            totalInteger = bordered(workbook);
            totalInteger.setFont(boldFont);
            totalInteger.setDataFormat(format.getFormat("0"));
        }

        private static CellStyle bordered(Workbook workbook) {
            CellStyle style = workbook.createCellStyle();
            style.setBorderTop(BorderStyle.THIN);
            style.setBorderBottom(BorderStyle.THIN);
            style.setBorderLeft(BorderStyle.THIN);
            style.setBorderRight(BorderStyle.THIN);
            return style;
        }
    }
}
