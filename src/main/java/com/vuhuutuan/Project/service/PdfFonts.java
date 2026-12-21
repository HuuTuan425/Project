package com.vuhuutuan.Project.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Phông chữ có dấu tiếng Việt dùng cho các tệp PDF (hóa đơn, tem). */
record PdfFonts(PDFont regular, PDFont bold) {
    private record FontPair(Path regular, Path bold) {
    }

    /** Bỏ ký tự phông chữ không có (biểu tượng cảm xúc, xuống dòng...) vì gặp là không tạo được tệp PDF. */
    static String printable(PDFont font, String text) {
        StringBuilder result = new StringBuilder();
        java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFC).codePoints().forEach(code -> {
            if (Character.isWhitespace(code) || Character.isISOControl(code)) {
                result.append(' ');
                return;
            }
            String character = Character.toString(code);
            try {
                font.encode(character);
                result.append(character);
            } catch (IOException | IllegalArgumentException missing) {
                // bỏ qua ký tự này
            }
        });
        return result.toString().replaceAll(" +", " ").trim();
    }

    static PdfFonts load(PDDocument document) throws IOException {
        List<FontPair> candidates = List.of(
                new FontPair(Path.of("C:\\Windows\\Fonts\\arial.ttf"),
                        Path.of("C:\\Windows\\Fonts\\arialbd.ttf")),
                new FontPair(Path.of("C:\\Windows\\Fonts\\segoeui.ttf"),
                        Path.of("C:\\Windows\\Fonts\\segoeuib.ttf")),
                new FontPair(Path.of("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"),
                        Path.of("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf")),
                new FontPair(Path.of("/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf"),
                        Path.of("/usr/share/fonts/truetype/noto/NotoSans-Bold.ttf")),
                new FontPair(Path.of("/Library/Fonts/Arial Unicode.ttf"),
                        Path.of("/Library/Fonts/Arial Unicode Bold.ttf"))
        );
        for (FontPair candidate : candidates) {
            if (Files.isRegularFile(candidate.regular()) && Files.isRegularFile(candidate.bold())) {
                return new PdfFonts(
                        PDType0Font.load(document, candidate.regular().toFile()),
                        PDType0Font.load(document, candidate.bold().toFile())
                );
            }
        }
        throw new IOException(
                "Không tìm thấy font Unicode để xuất PDF tiếng Việt. Cài Arial hoặc Noto Sans trên máy chạy ứng dụng."
        );
    }
}
