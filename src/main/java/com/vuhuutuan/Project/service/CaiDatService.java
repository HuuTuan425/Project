package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.model.CaiDat;
import com.vuhuutuan.Project.repository.CaiDatRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Thông tin cửa hàng do quản trị viên nhập trên màn hình, lưu trong cơ sở dữ liệu nên mọi máy dùng chung.
 * Tài khoản ngân hàng chưa nhập thì lấy từ tệp cấu hình; tài khoản mẫu (toàn số 0) coi như chưa có.
 */
@Service
public class CaiDatService {
    public static final String DEFAULT_THANKS = "Hẹn gặp lại quý khách!";

    /** Mã BIN theo danh sách của VietQR (api.vietqr.io/v2/banks). */
    public record Bank(String bin, String name) {
    }

    public static final List<Bank> BANKS = List.of(
            new Bank("970436", "Vietcombank"), new Bank("970415", "VietinBank"), new Bank("970418", "BIDV"),
            new Bank("970405", "Agribank"), new Bank("970422", "MB Bank"), new Bank("970407", "Techcombank"),
            new Bank("970416", "ACB"), new Bank("970432", "VPBank"), new Bank("970423", "TPBank"),
            new Bank("970403", "Sacombank"), new Bank("970437", "HDBank"), new Bank("970441", "VIB"),
            new Bank("970443", "SHB"), new Bank("970426", "MSB"), new Bank("970448", "OCB"),
            new Bank("970431", "Eximbank"), new Bank("970440", "SeABank"), new Bank("970449", "LPBank"),
            new Bank("970425", "ABBANK"), new Bank("970409", "Bac A Bank"), new Bank("970438", "BaoViet Bank"),
            new Bank("970454", "BVBank (Bản Việt)"), new Bank("546034", "CAKE by VPBank"),
            new Bank("970446", "Co-opBank"), new Bank("970434", "Indovina Bank"), new Bank("970452", "KienlongBank"),
            new Bank("970414", "MBV"), new Bank("970428", "Nam A Bank"), new Bank("970419", "NCB"),
            new Bank("970430", "PGBank"), new Bank("970412", "PVcomBank"), new Bank("970400", "Saigonbank"),
            new Bank("970429", "SCB"), new Bank("970424", "Shinhan Bank"), new Bank("963388", "Timo"),
            new Bank("546035", "Ubank by VPBank"), new Bank("970427", "VietABank"), new Bank("970433", "VietBank"),
            new Bank("970457", "Woori Bank"));

    public record Store(String name, String address, String phone, String taxCode, String thanks,
                        String bankBin, String bankAccount, String bankOwner, boolean allowDebt,
                        boolean approveReturns) {
        public boolean hasBank() {
            return !bankBin.isEmpty() && !bankAccount.isEmpty();
        }

        public String bankName() {
            return BANKS.stream().filter(bank -> bank.bin().equals(bankBin)).map(Bank::name).findFirst().orElse("");
        }
    }

    private final CaiDatRepository repository;
    private final String defaultBin;
    private final String defaultAccount;
    private final String defaultOwner;

    public CaiDatService(CaiDatRepository repository, @Value("${bank.bin:}") String defaultBin,
                         @Value("${bank.account-no:}") String defaultAccount,
                         @Value("${bank.account-name:}") String defaultOwner) {
        this.repository = repository;
        this.defaultBin = defaultBin;
        this.defaultAccount = defaultAccount;
        this.defaultOwner = defaultOwner;
    }

    @Transactional(readOnly = true)
    public Store store() {
        Map<String, String> values = new HashMap<>();
        repository.findAll().forEach(item -> values.put(item.getKey(), item.getValue() == null ? "" : item.getValue()));
        boolean saved = values.containsKey("bank_account");
        String account = saved ? values.get("bank_account") : defaultAccount.trim();
        if (account.matches("0*")) {
            account = "";
        }
        return new Store(values.getOrDefault("name", ""), values.getOrDefault("address", ""),
                values.getOrDefault("phone", ""), values.getOrDefault("tax_code", ""),
                values.getOrDefault("thanks", DEFAULT_THANKS),
                account.isEmpty() ? "" : saved ? values.getOrDefault("bank_bin", "") : defaultBin.trim(),
                account,
                account.isEmpty() ? "" : saved ? values.getOrDefault("bank_owner", "") : defaultOwner.trim(),
                "1".equals(values.get("allow_debt")),
                !"0".equals(values.get("approve_returns")));
    }

    @Transactional
    public Store save(String name, String address, String phone, String taxCode, String thanks,
                      String bankBin, String bankAccount, String bankOwner, boolean allowDebt,
                      boolean approveReturns) {
        String tax = clean(taxCode, 20, "Mã số thuế").replaceAll("\\s", "");
        if (!tax.isEmpty() && !tax.matches("\\d{10}(-\\d{3})?|\\d{12}")) {
            throw new IllegalArgumentException("Mã số thuế phải có 10 số, 10 số-3 số (chi nhánh) hoặc 12 số.");
        }
        String phoneText = clean(phone, 60, "Số điện thoại");
        if (!phoneText.matches("[0-9+().,\\-/\\s]*")) {
            throw new IllegalArgumentException("Số điện thoại chỉ gồm chữ số.");
        }
        String account = clean(bankAccount, 30, "Số tài khoản").replaceAll("[\\s.\\-]", "");
        String bin = clean(bankBin, 10, "Ngân hàng");
        String owner = clean(bankOwner, 100, "Tên chủ tài khoản");
        if (account.isEmpty()) {
            if (!bin.isEmpty() || !owner.isEmpty()) {
                throw new IllegalArgumentException("Hãy nhập số tài khoản, hoặc bỏ trống cả ngân hàng và tên chủ tài khoản.");
            }
        } else {
            if (!account.matches("[0-9A-Za-z]{4,19}") || account.matches("0+")) {
                throw new IllegalArgumentException("Số tài khoản không đúng.");
            }
            if (BANKS.stream().noneMatch(bank -> bank.bin().equals(bin))) {
                throw new IllegalArgumentException("Hãy chọn ngân hàng của tài khoản này.");
            }
            if (owner.isEmpty()) {
                throw new IllegalArgumentException("Hãy nhập tên chủ tài khoản.");
            }
        }
        Map<String, String> values = new LinkedHashMap<>();
        values.put("name", clean(name, 100, "Tên cửa hàng"));
        values.put("address", clean(address, 200, "Địa chỉ"));
        values.put("phone", phoneText);
        values.put("tax_code", tax);
        values.put("thanks", clean(thanks, 200, "Lời cảm ơn"));
        values.put("bank_bin", bin);
        values.put("bank_account", account);
        values.put("bank_owner", owner);
        values.put("allow_debt", allowDebt ? "1" : "0");
        values.put("approve_returns", approveReturns ? "1" : "0");
        values.forEach((key, value) -> repository.save(new CaiDat(key, value)));
        repository.flush();
        return store();
    }

    private static String clean(String value, int max, String label) {
        String text = value == null ? "" : java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFC)
                .replaceAll("\\s+", " ").trim();

        if (text.length() > max) {
            throw new IllegalArgumentException(label + " tối đa " + max + " ký tự.");
        }
        // Phông chữ in hóa đơn không có biểu tượng cảm xúc và chữ tượng hình; lọt vào là không in được hóa đơn.
        if (!text.matches("[\\p{IsLatin}\\p{Nd}\\p{Punct}\\u0020–—…•·’‘“”₫]*")) {
            throw new IllegalArgumentException(label + " có ký tự đặc biệt không in được lên hóa đơn. Hãy bỏ ký tự đó.");
        }
        return text;
    }
}
