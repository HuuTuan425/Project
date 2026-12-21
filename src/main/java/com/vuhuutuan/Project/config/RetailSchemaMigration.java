package com.vuhuutuan.Project.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class RetailSchemaMigration implements ApplicationRunner {
    private static final Logger logger = LoggerFactory.getLogger(RetailSchemaMigration.class);
    private final DataSource dataSource;
    private final SchemaState schemaState;

    public RetailSchemaMigration(DataSource dataSource, SchemaState schemaState) {
        this.dataSource = dataSource;
        this.schemaState = schemaState;
    }

    @Override
    public void run(ApplicationArguments args) throws SQLException {
        if (schemaState.isUpToDate()) {
            return;
        }
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            DatabaseMetaData metadata = connection.getMetaData();
            String catalog = connection.getCatalog();
            requireTable(metadata, catalog, "mat_hang");
            requireTable(metadata, catalog, "hoa_don");
            requireTable(metadata, catalog, "chi_tiet_hoa_don");
            requireTable(metadata, catalog, "tai_khoan");

            migrateProductCategories(statement, metadata, catalog);
            seedWorkShifts(statement, metadata, catalog);

            ensureColumn(statement, metadata, catalog, "khach_hang", "da_xoa_luc",
                    "ALTER TABLE khach_hang ADD COLUMN da_xoa_luc DATETIME NULL");
            ensureColumn(statement, metadata, catalog, "mat_hang", "da_xoa_luc",
                    "ALTER TABLE mat_hang ADD COLUMN da_xoa_luc DATETIME NULL");
            // Mã vạch (quét ở quầy) và đơn vị tính của mặt hàng
            ensureColumn(statement, metadata, catalog, "mat_hang", "ma_vach",
                    "ALTER TABLE mat_hang ADD COLUMN ma_vach VARCHAR(50) NULL");
            ensureColumn(statement, metadata, catalog, "mat_hang", "don_vi_tinh",
                    "ALTER TABLE mat_hang ADD COLUMN don_vi_tinh VARCHAR(20) NOT NULL DEFAULT 'cái'");
            ensureIndex(statement, metadata, catalog, "mat_hang", "uk_mat_hang_ma_vach",
                    "CREATE UNIQUE INDEX uk_mat_hang_ma_vach ON mat_hang (ma_vach)");
            // Hàng cân ký (lưu theo gam) và đơn vị lớn quy đổi (1 thùng = 24 lon)
            ensureColumn(statement, metadata, catalog, "mat_hang", "ban_theo_can",
                    "ALTER TABLE mat_hang ADD COLUMN ban_theo_can TINYINT(1) NOT NULL DEFAULT 0");
            ensureColumn(statement, metadata, catalog, "mat_hang", "don_vi_lon",
                    "ALTER TABLE mat_hang ADD COLUMN don_vi_lon VARCHAR(20) NULL");
            ensureColumn(statement, metadata, catalog, "mat_hang", "he_so_quy_doi",
                    "ALTER TABLE mat_hang ADD COLUMN he_so_quy_doi INT NULL");
            // Mức tồn kho tối thiểu riêng của từng mặt hàng (theo đơn vị tính giá: kg với hàng cân ký)
            ensureColumn(statement, metadata, catalog, "mat_hang", "ton_kho_toi_thieu",
                    "ALTER TABLE mat_hang ADD COLUMN ton_kho_toi_thieu INT NOT NULL DEFAULT 10");
            // Tên hàng thực tế thường dài hơn 40 ký tự
            widenColumn(statement, metadata, catalog, "mat_hang", "ten_mat_hang", 150);
            // Thuế GTGT: giá bán đã gồm thuế, lưu thuế suất lúc bán để đổi thuế suất sau này không làm sai hóa đơn cũ
            ensureColumn(statement, metadata, catalog, "mat_hang", "thue_suat",
                    "ALTER TABLE mat_hang ADD COLUMN thue_suat INT NULL");
            ensureColumn(statement, metadata, catalog, "chi_tiet_hoa_don", "thue_suat",
                    "ALTER TABLE chi_tiet_hoa_don ADD COLUMN thue_suat INT NULL");
            ensureColumn(statement, metadata, catalog, "hoa_don", "tien_thue",
                    "ALTER TABLE hoa_don ADD COLUMN tien_thue DOUBLE NULL");
            // Đổi hàng: phiếu trả hàng nối với hóa đơn hàng mới
            ensureColumn(statement, metadata, catalog, "tra_hang", "ma_hoa_don_doi",
                    "ALTER TABLE tra_hang ADD COLUMN ma_hoa_don_doi BIGINT NULL");
            ensureForeignKey(statement, metadata, catalog, "tra_hang", "fk_tra_hang_hoa_don_doi",
                    "ALTER TABLE tra_hang ADD CONSTRAINT fk_tra_hang_hoa_don_doi "
                            + "FOREIGN KEY (ma_hoa_don_doi) REFERENCES hoa_don(ma_hoa_don)");
            // Thanh toán nhiều cách và mua nợ: phần chuyển khoản, phần ghi nợ; khách trả hàng thì trừ vào nợ trước
            ensureColumn(statement, metadata, catalog, "hoa_don", "tien_chuyen_khoan",
                    "ALTER TABLE hoa_don ADD COLUMN tien_chuyen_khoan DOUBLE NULL");
            ensureColumn(statement, metadata, catalog, "hoa_don", "tien_no",
                    "ALTER TABLE hoa_don ADD COLUMN tien_no DOUBLE NULL");
            ensureColumn(statement, metadata, catalog, "tra_hang", "tru_no",
                    "ALTER TABLE tra_hang ADD COLUMN tru_no DOUBLE NULL");
            // Quản lý duyệt phiếu trả do thu ngân lập
            ensureColumn(statement, metadata, catalog, "tra_hang", "nguoi_duyet",
                    "ALTER TABLE tra_hang ADD COLUMN nguoi_duyet BIGINT NULL");
            ensureForeignKey(statement, metadata, catalog, "tra_hang", "fk_tra_hang_nguoi_duyet",
                    "ALTER TABLE tra_hang ADD CONSTRAINT fk_tra_hang_nguoi_duyet "
                            + "FOREIGN KEY (nguoi_duyet) REFERENCES tai_khoan(id)");
            // Tháng lương của khoản chi lương; duy nhất để một tháng không bị ghi vào sổ hai lần
            ensureColumn(statement, metadata, catalog, "thu_chi", "thang_luong",
                    "ALTER TABLE thu_chi ADD COLUMN thang_luong CHAR(7) NULL");
            ensureIndex(statement, metadata, catalog, "thu_chi", "uk_thu_chi_thang_luong",
                    "CREATE UNIQUE INDEX uk_thu_chi_thang_luong ON thu_chi (thang_luong)");
            // Khuyến mãi áp dụng trên hóa đơn
            ensureColumn(statement, metadata, catalog, "hoa_don", "giam_gia_khuyen_mai",
                    "ALTER TABLE hoa_don ADD COLUMN giam_gia_khuyen_mai DOUBLE NULL");
            ensureColumn(statement, metadata, catalog, "hoa_don", "khuyen_mai_ap_dung",
                    "ALTER TABLE hoa_don ADD COLUMN khuyen_mai_ap_dung VARCHAR(500) NULL");
            ensureColumn(statement, metadata, catalog, "hoa_don", "ma_giam_gia",
                    "ALTER TABLE hoa_don ADD COLUMN ma_giam_gia VARCHAR(30) NULL");

            ensureColumn(statement, metadata, catalog, "tai_khoan", "ho_ten",
                    "ALTER TABLE tai_khoan ADD COLUMN ho_ten VARCHAR(120) NULL");
            ensureColumn(statement, metadata, catalog, "tai_khoan", "so_dien_thoai",
                    "ALTER TABLE tai_khoan ADD COLUMN so_dien_thoai VARCHAR(30) NULL");
            ensureColumn(statement, metadata, catalog, "tai_khoan", "email",
                    "ALTER TABLE tai_khoan ADD COLUMN email VARCHAR(150) NULL");
            ensureColumn(statement, metadata, catalog, "tai_khoan", "ngay_tao",
                    "ALTER TABLE tai_khoan ADD COLUMN ngay_tao DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP");
            ensureColumn(statement, metadata, catalog, "tai_khoan", "dang_nhap_lan_cuoi",
                    "ALTER TABLE tai_khoan ADD COLUMN dang_nhap_lan_cuoi DATETIME NULL");
            ensureColumn(statement, metadata, catalog, "tai_khoan", "phai_doi_mat_khau",
                    "ALTER TABLE tai_khoan ADD COLUMN phai_doi_mat_khau TINYINT(1) NOT NULL DEFAULT 0");
            ensureColumn(statement, metadata, catalog, "tai_khoan", "da_xoa_luc",
                    "ALTER TABLE tai_khoan ADD COLUMN da_xoa_luc DATETIME NULL");
            // Bảng mã đặt lại mật khẩu trước đây tên là password_reset_token; đổi tên, giữ nguyên dữ liệu.
            if (tableExists(metadata, catalog, "password_reset_token")
                    && !tableExists(metadata, catalog, "password_reset")) {
                statement.executeUpdate("RENAME TABLE password_reset_token TO password_reset");
            }
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS password_reset (
                        account_id BIGINT NOT NULL,
                        token_hash CHAR(64) NOT NULL,
                        expires_at DATETIME(6) NOT NULL,
                        PRIMARY KEY (account_id),
                        UNIQUE KEY uk_password_reset_hash (token_hash),
                        CONSTRAINT fk_password_reset_account
                            FOREIGN KEY (account_id) REFERENCES tai_khoan(id) ON DELETE CASCADE
                    )
                    """);
            ensureResetTokenExpiryPrecision(statement, metadata, catalog);
            ensureColumn(statement, metadata, catalog, "hoa_don", "da_huy",
                    "ALTER TABLE hoa_don ADD COLUMN da_huy BOOLEAN NOT NULL DEFAULT FALSE");
            ensureColumn(statement, metadata, catalog, "hoa_don", "ngay_huy",
                    "ALTER TABLE hoa_don ADD COLUMN ngay_huy DATETIME NULL");
            ensureColumn(statement, metadata, catalog, "hoa_don", "nguoi_huy",
                    "ALTER TABLE hoa_don ADD COLUMN nguoi_huy BIGINT NULL");
            ensureColumn(statement, metadata, catalog, "hoa_don", "ly_do_huy",
                    "ALTER TABLE hoa_don ADD COLUMN ly_do_huy VARCHAR(500) NULL");
            ensureForeignKey(statement, metadata, catalog, "hoa_don", "fk_hoa_don_nguoi_huy",
                    "ALTER TABLE hoa_don ADD CONSTRAINT fk_hoa_don_nguoi_huy "
                            + "FOREIGN KEY (nguoi_huy) REFERENCES tai_khoan(id)");

            if (!columnExists(metadata, catalog, "mat_hang", "quantity_in_stock")) {
                statement.executeUpdate(
                        "ALTER TABLE mat_hang ADD COLUMN quantity_in_stock INT NOT NULL DEFAULT 0"
                );
                logger.info("Added inventory quantity; existing products start at zero and require stocktaking.");
            }
            if (columnExists(metadata, catalog, "mat_hang", "trang_thai")) {
                statement.executeUpdate("ALTER TABLE mat_hang DROP COLUMN trang_thai");
            }

            ensureColumn(statement, metadata, catalog, "chi_tiet_hoa_don", "gia_tai_thoi_diem",
                    "ALTER TABLE chi_tiet_hoa_don ADD COLUMN gia_tai_thoi_diem DOUBLE NULL");
            ensureColumn(statement, metadata, catalog, "chi_tiet_hoa_don", "gia_von_tai_thoi_diem",
                    "ALTER TABLE chi_tiet_hoa_don ADD COLUMN gia_von_tai_thoi_diem DOUBLE NULL");
            ensureColumn(statement, metadata, catalog, "chi_tiet_hoa_don", "ma_lo_hang",
                    "ALTER TABLE chi_tiet_hoa_don ADD COLUMN ma_lo_hang BIGINT NULL");
            ensureColumn(statement, metadata, catalog, "hoa_don", "diem_thuong_dung",
                    "ALTER TABLE hoa_don ADD COLUMN diem_thuong_dung INT NOT NULL DEFAULT 0");
            ensureColumn(statement, metadata, catalog, "hoa_don", "phuong_thuc_thanh_toan",
                    "ALTER TABLE hoa_don ADD COLUMN phuong_thuc_thanh_toan VARCHAR(20) NOT NULL DEFAULT 'TIEN_MAT'");
            ensureColumn(statement, metadata, catalog, "hoa_don", "tien_khach_tra",
                    "ALTER TABLE hoa_don ADD COLUMN tien_khach_tra DOUBLE NULL");
            ensureColumn(statement, metadata, catalog, "hoa_don", "tien_thua",
                    "ALTER TABLE hoa_don ADD COLUMN tien_thua DOUBLE NULL");
            ensureColumn(statement, metadata, catalog, "hoa_don", "ma_thu_ngan",
                    "ALTER TABLE hoa_don ADD COLUMN ma_thu_ngan BIGINT NULL");
            ensureIndex(statement, metadata, catalog, "chi_tiet_hoa_don", "idx_cthd_invoice",
                    "CREATE INDEX idx_cthd_invoice ON chi_tiet_hoa_don (ma_hoa_don)");
            dropUniqueIndex(statement, metadata, catalog, "chi_tiet_hoa_don", "uk_hoa_don_mat_hang");

            createPurchasingTables(statement);
            ensureColumn(statement, metadata, catalog, "nha_cung_cap", "da_xoa_luc",
                    "ALTER TABLE nha_cung_cap ADD COLUMN da_xoa_luc DATETIME NULL");
            ensureColumn(statement, metadata, catalog, "phieu_nhap", "ngay_giao_du_kien",
                    "ALTER TABLE phieu_nhap ADD COLUMN ngay_giao_du_kien DATE NULL");
            ensureColumn(statement, metadata, catalog, "phieu_nhap", "dieu_khoan_thanh_toan",
                    "ALTER TABLE phieu_nhap ADD COLUMN dieu_khoan_thanh_toan VARCHAR(500) NULL");
            ensureColumn(statement, metadata, catalog, "chi_tiet_phieu_nhap", "so_luong_da_nhan",
                    "ALTER TABLE chi_tiet_phieu_nhap ADD COLUMN so_luong_da_nhan INT NOT NULL DEFAULT 0");
            ensureIndex(statement, metadata, catalog, "lo_hang", "idx_lo_hang_fefo",
                    "CREATE INDEX idx_lo_hang_fefo ON lo_hang (ma_mat_hang, han_su_dung, ma_lo_hang)");
            ensureIndex(statement, metadata, catalog, "hoa_don", "idx_hoa_don_ngay",
                    "CREATE INDEX idx_hoa_don_ngay ON hoa_don (thoi_gian_thanh_toan)");
            // Mã giao dịch của cổng thanh toán (MoMo, ZaloPay); duy nhất để một giao dịch chỉ lập một hóa đơn.
            // Bản trước đặt tên cột là ma_giao_dich_momo; đổi tên, giữ dữ liệu.
            if (columnExists(metadata, catalog, "hoa_don", "ma_giao_dich_momo")
                    && !columnExists(metadata, catalog, "hoa_don", "ma_giao_dich")) {
                statement.executeUpdate(
                        "ALTER TABLE hoa_don RENAME COLUMN ma_giao_dich_momo TO ma_giao_dich");
            }
            ensureColumn(statement, metadata, catalog, "hoa_don", "ma_giao_dich",
                    "ALTER TABLE hoa_don ADD COLUMN ma_giao_dich VARCHAR(50) NULL");
            if (indexExists(metadata, catalog, "hoa_don", "uk_hoa_don_momo")) {
                statement.executeUpdate(
                        "ALTER TABLE hoa_don RENAME INDEX uk_hoa_don_momo TO uk_hoa_don_ma_giao_dich");
            }
            ensureIndex(statement, metadata, catalog, "hoa_don", "uk_hoa_don_ma_giao_dich",
                    "CREATE UNIQUE INDEX uk_hoa_don_ma_giao_dich ON hoa_don (ma_giao_dich)");
            // Khách lẻ: hóa đơn không bắt buộc gắn với khách hàng thành viên.
            if (!columnNullable(metadata, catalog, "hoa_don", "ma_khach_hang")) {
                try {
                    statement.executeUpdate("ALTER TABLE hoa_don MODIFY COLUMN ma_khach_hang BIGINT NULL");
                } catch (SQLException exception) {
                    logger.warn("Không đổi được cột hoa_don.ma_khach_hang sang cho phép NULL: {}",
                            exception.getMessage());
                }
            }
            // Nhân viên bán hàng của hóa đơn và lô đã xuất của chi tiết hóa đơn: khai báo khóa ngoại thật.
            // Cột vẫn cho phép NULL để giữ hóa đơn cũ; giá trị trỏ tới bản ghi không tồn tại được đưa về NULL trước.
            statement.executeUpdate(
                    "UPDATE hoa_don h LEFT JOIN tai_khoan t ON t.id = h.ma_thu_ngan "
                            + "SET h.ma_thu_ngan = NULL WHERE h.ma_thu_ngan IS NOT NULL AND t.id IS NULL"
            );
            ensureForeignKey(statement, metadata, catalog, "hoa_don", "fk_hoa_don_thu_ngan",
                    "ALTER TABLE hoa_don ADD CONSTRAINT fk_hoa_don_thu_ngan "
                            + "FOREIGN KEY (ma_thu_ngan) REFERENCES tai_khoan(id)");
            statement.executeUpdate(
                    "UPDATE chi_tiet_hoa_don c LEFT JOIN lo_hang l ON l.ma_lo_hang = c.ma_lo_hang "
                            + "SET c.ma_lo_hang = NULL WHERE c.ma_lo_hang IS NOT NULL AND l.ma_lo_hang IS NULL"
            );
            ensureForeignKey(statement, metadata, catalog, "chi_tiet_hoa_don", "fk_cthd_lo_hang",
                    "ALTER TABLE chi_tiet_hoa_don ADD CONSTRAINT fk_cthd_lo_hang "
                            + "FOREIGN KEY (ma_lo_hang) REFERENCES lo_hang(ma_lo_hang)");

            statement.executeUpdate(
                    "UPDATE hoa_don SET diem_thuong_dung = 0 WHERE diem_thuong_dung IS NULL"
            );
            statement.executeUpdate(
                    "UPDATE hoa_don SET phuong_thuc_thanh_toan = 'TIEN_MAT' "
                            + "WHERE phuong_thuc_thanh_toan IS NULL OR phuong_thuc_thanh_toan = ''"
            );
            statement.executeUpdate(
                    "UPDATE tai_khoan SET vai_tro = 'CASHIER' WHERE vai_tro = 'NHAN_VIEN'"
            );
            statement.executeUpdate(
                    "UPDATE tai_khoan SET ho_ten = ten_dang_nhap WHERE ho_ten IS NULL OR ho_ten = ''"
            );
            statement.executeUpdate(
                    "UPDATE khach_hang SET loai_khach_hang = 'KHACH_HANG_THONG_THUONG' "
                            + "WHERE loai_khach_hang = 'MUA_LE'"
            );
            statement.executeUpdate(
                    "UPDATE khach_hang SET loai_khach_hang = 'KHACH_HANG_THANH_VIEN' "
                            + "WHERE loai_khach_hang = 'MUA_BUON'"
            );
            schemaState.markUpToDate(connection);
        }
    }

    private void createPurchasingTables(Statement statement) throws SQLException {
        List<String> ddl = List.of(
                """
                CREATE TABLE IF NOT EXISTS nha_cung_cap (
                    ma_nha_cung_cap BIGINT NOT NULL AUTO_INCREMENT,
                    ten_nha_cung_cap VARCHAR(150) NOT NULL,
                    so_dien_thoai VARCHAR(30),
                    email VARCHAR(150),
                    dia_chi VARCHAR(255),
                    PRIMARY KEY (ma_nha_cung_cap)
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS de_xuat_nha_cung_cap (
                    id BIGINT NOT NULL AUTO_INCREMENT,
                    ten_nha_cung_cap VARCHAR(150) NOT NULL,
                    so_dien_thoai VARCHAR(30),
                    email VARCHAR(150),
                    dia_chi VARCHAR(255),
                    nguoi_de_xuat VARCHAR(50) NOT NULL,
                    thoi_gian_de_xuat DATETIME NOT NULL,
                    trang_thai VARCHAR(20) NOT NULL,
                    nguoi_xu_ly VARCHAR(50),
                    thoi_gian_xu_ly DATETIME,
                    PRIMARY KEY (id)
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS phieu_nhap (
                    ma_phieu_nhap BIGINT NOT NULL AUTO_INCREMENT,
                    ma_nha_cung_cap BIGINT NOT NULL,
                    ma_nguoi_tao BIGINT NOT NULL,
                    ngay_tao DATETIME NOT NULL,
                    ngay_nhan DATETIME NULL,
                    trang_thai VARCHAR(30) NOT NULL,
                    tong_tien_nhap DECIMAL(18,2) NOT NULL,
                    ngay_giao_du_kien DATE NULL,
                    dieu_khoan_thanh_toan VARCHAR(500) NULL,
                    PRIMARY KEY (ma_phieu_nhap),
                    CONSTRAINT fk_phieu_nhap_ncc FOREIGN KEY (ma_nha_cung_cap)
                        REFERENCES nha_cung_cap(ma_nha_cung_cap),
                    CONSTRAINT fk_phieu_nhap_user FOREIGN KEY (ma_nguoi_tao)
                        REFERENCES tai_khoan(id)
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS chi_tiet_phieu_nhap (
                    id BIGINT NOT NULL AUTO_INCREMENT,
                    ma_phieu_nhap BIGINT NOT NULL,
                    ma_mat_hang BIGINT NOT NULL,
                    so_luong INT NOT NULL,
                    so_luong_da_nhan INT NOT NULL DEFAULT 0,
                    gia_nhap DECIMAL(18,2) NOT NULL,
                    ngay_san_xuat DATE NULL,
                    han_su_dung DATE NULL,
                    PRIMARY KEY (id),
                    CONSTRAINT fk_ctpn_phieu FOREIGN KEY (ma_phieu_nhap)
                        REFERENCES phieu_nhap(ma_phieu_nhap),
                    CONSTRAINT fk_ctpn_product FOREIGN KEY (ma_mat_hang)
                        REFERENCES mat_hang(ma_mat_hang)
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS lo_hang (
                    ma_lo_hang BIGINT NOT NULL AUTO_INCREMENT,
                    ma_mat_hang BIGINT NOT NULL,
                    ma_phieu_nhap BIGINT NOT NULL,
                    ngay_san_xuat DATE NULL,
                    han_su_dung DATE NULL,
                    gia_nhap DECIMAL(18,2) NOT NULL,
                    so_luong_ban_dau INT NOT NULL,
                    so_luong_con_lai INT NOT NULL,
                    PRIMARY KEY (ma_lo_hang),
                    CONSTRAINT fk_lo_hang_product FOREIGN KEY (ma_mat_hang)
                        REFERENCES mat_hang(ma_mat_hang),
                    CONSTRAINT fk_lo_hang_receipt FOREIGN KEY (ma_phieu_nhap)
                        REFERENCES phieu_nhap(ma_phieu_nhap),
                    CONSTRAINT ck_lo_hang_quantity CHECK (
                        so_luong_ban_dau >= 0 AND so_luong_con_lai >= 0
                    )
                )
                """
        );
        for (String createTable : ddl) {
            statement.executeUpdate(createTable);
        }
    }

    private void ensureResetTokenExpiryPrecision(
            Statement statement, DatabaseMetaData metadata, String catalog
    ) throws SQLException {
        try (ResultSet columns = metadata.getColumns(catalog, null, "password_reset", "expires_at")) {
            if (!columns.next()) {
                throw new IllegalStateException("Password reset expiry column does not exist.");
            }
            if (columns.getInt("DECIMAL_DIGITS") < 6) {
                statement.executeUpdate(
                        "ALTER TABLE password_reset MODIFY COLUMN expires_at DATETIME(6) NOT NULL"
                );
            }
        }
    }

    private boolean tableExists(DatabaseMetaData metadata, String catalog, String table) throws SQLException {
        try (ResultSet tables = metadata.getTables(catalog, null, "%", new String[]{"TABLE"})) {
            while (tables.next()) {
                if (table.equalsIgnoreCase(tables.getString("TABLE_NAME"))) {
                    return true;
                }
            }
        }
        return false;
    }

    private void ensureColumn(
            Statement statement,
            DatabaseMetaData metadata,
            String catalog,
            String table,
            String column,
            String ddl
    ) throws SQLException {
        if (!columnExists(metadata, catalog, table, column)) {
            statement.executeUpdate(ddl);
        }
    }

    private void widenColumn(Statement statement, DatabaseMetaData metadata, String catalog,
                             String table, String column, int length) throws SQLException {
        try (ResultSet columns = metadata.getColumns(catalog, null, table, column)) {
            if (!columns.next() || columns.getInt("COLUMN_SIZE") >= length) {
                return;
            }
        }
        statement.executeUpdate("ALTER TABLE " + table + " MODIFY COLUMN " + column
                + " VARCHAR(" + length + ") NOT NULL");
    }

    private void ensureIndex(
            Statement statement,
            DatabaseMetaData metadata,
            String catalog,
            String table,
            String index,
            String ddl
    ) throws SQLException {
        if (!indexExists(metadata, catalog, table, index)) {
            statement.executeUpdate(ddl);
        }
    }

    private boolean indexExists(
            DatabaseMetaData metadata,
            String catalog,
            String table,
            String index
    ) throws SQLException {
        try (ResultSet indexes = metadata.getIndexInfo(catalog, null, table, false, false)) {
            while (indexes.next()) {
                if (index.equalsIgnoreCase(indexes.getString("INDEX_NAME"))) {
                    return true;
                }
            }
        }
        return false;
    }

    private void ensureForeignKey(
            Statement statement,
            DatabaseMetaData metadata,
            String catalog,
            String table,
            String foreignKey,
            String ddl
    ) throws SQLException {
        try (ResultSet keys = metadata.getImportedKeys(catalog, null, table)) {
            while (keys.next()) {
                if (foreignKey.equalsIgnoreCase(keys.getString("FK_NAME"))) {
                    return;
                }
            }
        }
        statement.executeUpdate(ddl);
    }

    private void dropUniqueIndex(
            Statement statement,
            DatabaseMetaData metadata,
            String catalog,
            String table,
            String index
    ) throws SQLException {
        try (ResultSet indexes = metadata.getIndexInfo(catalog, null, table, false, false)) {
            while (indexes.next()) {
                if (index.equalsIgnoreCase(indexes.getString("INDEX_NAME"))
                        && !indexes.getBoolean("NON_UNIQUE")) {
                    statement.executeUpdate("ALTER TABLE " + table + " DROP INDEX " + index);
                    return;
                }
            }
        }
    }

    private void requireTable(DatabaseMetaData metadata, String catalog, String table) throws SQLException {
        try (ResultSet tables = metadata.getTables(catalog, null, "%", new String[]{"TABLE"})) {
            while (tables.next()) {
                if (table.equalsIgnoreCase(tables.getString("TABLE_NAME"))) {
                    return;
                }
            }
        }
        throw new IllegalStateException(
                "Required table '" + table + "' does not exist in the configured database."
        );
    }

    private boolean columnNullable(
            DatabaseMetaData metadata,
            String catalog,
            String table,
            String column
    ) throws SQLException {
        try (ResultSet columns = metadata.getColumns(catalog, null, "%", "%")) {
            while (columns.next()) {
                if (table.equalsIgnoreCase(columns.getString("TABLE_NAME"))
                        && column.equalsIgnoreCase(columns.getString("COLUMN_NAME"))) {
                    return "YES".equalsIgnoreCase(columns.getString("IS_NULLABLE"));
                }
            }
        }
        return true;
    }

    private boolean columnExists(
            DatabaseMetaData metadata,
            String catalog,
            String table,
            String column
    ) throws SQLException {
        try (ResultSet columns = metadata.getColumns(catalog, null, "%", "%")) {
            while (columns.next()) {
                if (table.equalsIgnoreCase(columns.getString("TABLE_NAME"))
                        && column.equalsIgnoreCase(columns.getString("COLUMN_NAME"))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Danh mục mặt hàng mặc định của siêu thị, chỉ thêm khi bảng danh mục còn trống. */
    static final List<String[]> DEFAULT_CATEGORIES = List.of(
            new String[]{"Đồ khô", "Mì, gạo, miến, đồ hộp, ngũ cốc"},
            new String[]{"Nước uống", "Nước suối, nước ngọt, trà, cà phê"},
            new String[]{"Sữa và chế phẩm từ sữa", "Sữa tươi, sữa chua, phô mai"},
            new String[]{"Bánh kẹo", "Bánh quy, kẹo, snack"},
            new String[]{"Gia vị", "Nước mắm, dầu ăn, nước tương, tương ớt"},
            new String[]{"Thực phẩm tươi sống", "Rau củ, thịt, cá, trứng"},
            new String[]{"Hóa mỹ phẩm", "Dầu gội, sữa tắm, kem đánh răng, bột giặt"},
            new String[]{"Đồ gia dụng", "Đồ dùng nhà bếp, đồ điện gia dụng nhỏ"},
            new String[]{"Thời trang", "Quần áo, phụ kiện"}
    );

    // Trước đây loại mặt hàng là danh sách cố định (cột loai_mat_hang). Chuyển sang bảng danh_muc để
    // người dùng tự thêm/sửa danh mục; mặt hàng cũ được gán sang danh mục tương ứng.
    private void migrateProductCategories(Statement statement, DatabaseMetaData metadata, String catalog)
            throws SQLException {
        statement.executeUpdate("""
                CREATE TABLE IF NOT EXISTS danh_muc (
                    ma_danh_muc BIGINT NOT NULL AUTO_INCREMENT,
                    ten_danh_muc VARCHAR(80) NOT NULL,
                    mo_ta VARCHAR(255) NULL,
                    PRIMARY KEY (ma_danh_muc),
                    UNIQUE KEY uk_danh_muc_ten (ten_danh_muc)
                )
                """);
        ensureColumn(statement, metadata, catalog, "mat_hang", "ma_danh_muc",
                "ALTER TABLE mat_hang ADD COLUMN ma_danh_muc BIGINT NULL");
        boolean empty;
        try (ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM danh_muc")) {
            empty = resultSet.next() && resultSet.getLong(1) == 0;
        }
        if (empty) {
            try (var insert = statement.getConnection().prepareStatement(
                    "INSERT INTO danh_muc (ten_danh_muc, mo_ta) VALUES (?, ?)")) {
                for (String[] category : DEFAULT_CATEGORIES) {
                    insert.setString(1, category[0]);
                    insert.setString(2, category[1]);
                    insert.addBatch();
                }
                insert.executeBatch();
            }
        }
        if (columnExists(metadata, catalog, "mat_hang", "loai_mat_hang")) {
            int moved = statement.executeUpdate("""
                    UPDATE mat_hang m JOIN danh_muc d ON d.ten_danh_muc = CASE
                        WHEN m.loai_mat_hang = 'MY_PHAM' THEN 'Hóa mỹ phẩm'
                        WHEN m.loai_mat_hang = 'DIEN_MAY' THEN 'Đồ gia dụng'
                        WHEN m.loai_mat_hang = 'HANG_THOI_TRANG' THEN 'Thời trang'
                        WHEN m.loai_mat_hang <> 'THUC_PHAM' THEN NULL
                        WHEN LOWER(m.ten_mat_hang) LIKE '%nước mắm%' OR LOWER(m.ten_mat_hang) LIKE '%tương%'
                            OR LOWER(m.ten_mat_hang) LIKE '%dầu ăn%' OR LOWER(m.ten_mat_hang) LIKE '%hạt nêm%'
                            OR LOWER(m.ten_mat_hang) LIKE '%muối%' OR LOWER(m.ten_mat_hang) LIKE '%bột ngọt%'
                            THEN 'Gia vị'
                        WHEN LOWER(m.ten_mat_hang) LIKE '%sữa%' THEN 'Sữa và chế phẩm từ sữa'
                        WHEN LOWER(m.ten_mat_hang) LIKE '%bánh%' OR LOWER(m.ten_mat_hang) LIKE '%kẹo%'
                            OR LOWER(m.ten_mat_hang) LIKE '%snack%' THEN 'Bánh kẹo'
                        WHEN LOWER(m.ten_mat_hang) LIKE 'nước%' OR LOWER(m.ten_mat_hang) LIKE '%trà%'
                            OR LOWER(m.ten_mat_hang) LIKE '%cà phê%' OR LOWER(m.ten_mat_hang) LIKE '%bia%'
                            THEN 'Nước uống'
                        ELSE 'Đồ khô'
                    END
                    SET m.ma_danh_muc = d.ma_danh_muc
                    WHERE m.ma_danh_muc IS NULL AND m.loai_mat_hang IS NOT NULL
                    """);
            if (moved > 0) {
                logger.info("Đã gán danh mục cho {} mặt hàng từ loại mặt hàng cũ.", moved);
            }
        }
    }

    /** Ca làm việc mặc định, chỉ thêm khi chưa có ca nào. */
    private void seedWorkShifts(Statement statement, DatabaseMetaData metadata, String catalog) throws SQLException {
        if (!tableExists(metadata, catalog, "ca_lam_viec")) {
            return;
        }
        try (ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM ca_lam_viec")) {
            if (resultSet.next() && resultSet.getLong(1) > 0) {
                return;
            }
        }
        try (var insert = statement.getConnection().prepareStatement(
                "INSERT INTO ca_lam_viec (ten_ca, gio_bat_dau, gio_ket_thuc) VALUES (?, ?, ?)")) {
            String[][] shifts = {
                    {"Ca sáng", "06:00:00", "14:00:00"},
                    {"Ca chiều", "14:00:00", "22:00:00"},
                    {"Ca hành chính", "08:00:00", "17:00:00"}
            };
            for (String[] shift : shifts) {
                insert.setString(1, shift[0]);
                insert.setString(2, shift[1]);
                insert.setString(3, shift[2]);
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }
}
