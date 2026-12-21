package com.vuhuutuan.Project.service;

import java.util.ArrayList;
import java.util.List;

/**
 * Tạo mã vạch EAN-13 và Code 128. Mã bắt đầu bằng 2 được quốc tế dành riêng cho nội bộ cửa hàng:
 * 20 + mã mặt hàng (10 số) cho hàng không có mã vạch; 21 + mã mặt hàng (5 số) + số gam (5 số) cho gói hàng cân sẵn.
 */
public final class MaVach {
    private static final String[] LEFT_ODD = {"0001101", "0011001", "0010011", "0111101", "0100011",
            "0110001", "0101111", "0111011", "0110111", "0001011"};
    private static final String[] PARITY = {"OOOOOO", "OOEOEE", "OOEEOE", "OOEEEO", "OEOOEE",
            "OEEOOE", "OEEEOO", "OEOEOE", "OEOEEO", "OEEOEO"};
    /** Độ rộng vạch đen, trắng xen kẽ của 107 ký hiệu Code 128. */
    private static final String[] CODE128 = ("212222 222122 222221 121223 121322 131222 122213 122312 132212 221213 "
            + "221312 231212 112232 122132 122231 113222 123122 123221 223211 221132 221231 213212 223112 312131 "
            + "311222 321122 321221 312212 322112 322211 212123 212321 232121 111323 131123 131321 112313 132113 "
            + "132311 211313 231113 231311 112133 112331 132131 113123 113321 133121 313121 211331 231131 213113 "
            + "213311 213131 311123 311321 331121 312113 312311 332111 314111 221411 431111 111224 111422 121124 "
            + "121421 141122 141221 112214 112412 122114 122411 142112 142211 241211 221114 413111 241112 134111 "
            + "111242 121142 121241 114212 124112 124211 411212 421112 421211 212141 214121 412121 111143 111341 "
            + "131141 114113 114311 411113 411311 113141 114131 311141 411131 211412 211214 211232 2331112").split(" ");
    private static final int START_B = 104;
    private static final int START_C = 105;
    private static final int STOP = 106;
    public static final long MAX_WEIGHED_PRODUCT_ID = 99_999;
    public static final int MAX_GRAMS = 99_999;

    private MaVach() {
    }

    public static boolean isEan13(String code) {
        return code != null && code.matches("\\d{13}") && code.charAt(12) == checkDigit(code.substring(0, 12));
    }

    public static String forProduct(long productId) {
        return withCheckDigit("20" + String.format("%010d", productId));
    }

    public static String forWeighed(long productId, int grams) {
        if (productId > MAX_WEIGHED_PRODUCT_ID || grams <= 0 || grams > MAX_GRAMS) {
            throw new IllegalArgumentException("Cân nặng trên tem phải lớn hơn 0 và dưới 100 kg.");
        }
        return withCheckDigit("21" + String.format("%05d%05d", productId, grams));
    }

    private static String withCheckDigit(String first12) {
        return first12 + checkDigit(first12);
    }

    private static char checkDigit(String first12) {
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += (first12.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        }
        return (char) ('0' + (10 - sum % 10) % 10);
    }

    /** Chuỗi 1 (vạch đen) và 0 (khoảng trắng), chưa gồm khoảng trống hai bên. */
    public static String modules(String code) {
        return isEan13(code) ? ean13(code) : code128(code);
    }

    private static String ean13(String code) {
        String parity = PARITY[code.charAt(0) - '0'];
        StringBuilder bars = new StringBuilder("101");
        for (int i = 1; i <= 6; i++) {
            String odd = LEFT_ODD[code.charAt(i) - '0'];
            bars.append(parity.charAt(i - 1) == 'O' ? odd : new StringBuilder(invert(odd)).reverse());
        }
        bars.append("01010");
        for (int i = 7; i <= 12; i++) {
            bars.append(invert(LEFT_ODD[code.charAt(i) - '0']));
        }
        return bars.append("101").toString();
    }

    private static String invert(String bits) {
        StringBuilder result = new StringBuilder();
        for (char bit : bits.toCharArray()) {
            result.append(bit == '1' ? '0' : '1');
        }
        return result.toString();
    }

    private static String code128(String code) {
        if (code == null || code.isEmpty() || !code.matches("[\\x20-\\x7E]+")) {
            throw new IllegalArgumentException("Mã vạch chỉ gồm chữ số và chữ cái không dấu.");
        }
        List<Integer> symbols = new ArrayList<>();
        if (code.matches("(\\d\\d)+")) {
            symbols.add(START_C);
            for (int i = 0; i < code.length(); i += 2) {
                symbols.add(Integer.parseInt(code.substring(i, i + 2)));
            }
        } else {
            symbols.add(START_B);
            for (char character : code.toCharArray()) {
                symbols.add(character - 32);
            }
        }
        int sum = symbols.getFirst();
        for (int i = 1; i < symbols.size(); i++) {
            sum += i * symbols.get(i);
        }
        symbols.add(sum % 103);
        symbols.add(STOP);
        StringBuilder bars = new StringBuilder();
        for (int symbol : symbols) {
            String widths = CODE128[symbol];
            for (int i = 0; i < widths.length(); i++) {
                bars.append((i % 2 == 0 ? "1" : "0").repeat(widths.charAt(i) - '0'));
            }
        }
        return bars.toString();
    }
}
