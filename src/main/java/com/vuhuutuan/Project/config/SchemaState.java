package com.vuhuutuan.Project.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.ApplicationDataSourceScriptDatabaseInitializer;
import org.springframework.boot.sql.autoconfigure.init.SqlInitializationProperties;
import org.springframework.boot.sql.init.DatabaseInitializationMode;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HexFormat;

/**
 * Nhớ trong cơ sở dữ liệu rằng cấu trúc bảng đã được tạo và nâng cấp bằng đúng bản này, để các lần mở sau
 * không phải chạy lại hàng chục câu lệnh qua Internet (mất 7–9 giây).
 * Dấu ghi nhớ tính từ nội dung schema.sql và các lớp nâng cấp nên tự đổi khi sửa một trong các tệp đó;
 * mỗi phiên bản giữ dấu riêng vì bản web và các máy có thể dùng phiên bản khác nhau với chung một cơ sở dữ liệu.
 */
@Component
public class SchemaState {
    private static final Logger logger = LoggerFactory.getLogger(SchemaState.class);

    private final DataSource dataSource;
    private final String key;
    private Boolean upToDate;

    public SchemaState(DataSource dataSource) {
        this.dataSource = dataSource;
        this.key = "cau_truc_" + fingerprint();
    }

    /** Cấu trúc bảng đã được bản này kiểm tra xong ở một lần chạy trước. */
    public synchronized boolean isUpToDate() throws SQLException {
        if (upToDate == null) {
            try (Connection connection = dataSource.getConnection()) {
                upToDate = marked(connection);
            }
            if (upToDate) {
                logger.info("Cấu trúc cơ sở dữ liệu đã đúng bản này, bỏ qua bước nâng cấp.");
            }
        }
        return upToDate;
    }

    /** Gọi khi mọi bước tạo và nâng cấp đã chạy xong không lỗi. */
    void markUpToDate(Connection connection) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO cai_dat (khoa, gia_tri, cap_nhat) VALUES (?, 'xong', NOW()) "
                        + "ON DUPLICATE KEY UPDATE cap_nhat = NOW()")) {
            insert.setString(1, key);
            insert.executeUpdate();
        }
    }

    private boolean marked(Connection connection) {
        try (PreparedStatement query = connection.prepareStatement("SELECT 1 FROM cai_dat WHERE khoa = ?")) {
            query.setString(1, key);
            try (ResultSet row = query.executeQuery()) {
                return row.next();
            }
        } catch (SQLException exception) {
            return false; // cơ sở dữ liệu mới, chưa có bảng cai_dat
        }
    }

    private static String fingerprint() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String resource : new String[]{"/schema.sql",
                    "/" + RetailSchemaMigration.class.getName().replace('.', '/') + ".class",
                    "/" + InvoicePriceSnapshotMigration.class.getName().replace('.', '/') + ".class"}) {
                try (InputStream input = SchemaState.class.getResourceAsStream(resource)) {
                    if (input == null) {
                        throw new IllegalStateException("Thiếu tệp " + resource);
                    }
                    digest.update(input.readAllBytes());
                }
            }
            return HexFormat.of().formatHex(digest.digest()).substring(0, 24);
        } catch (IOException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Không đọc được cấu trúc cơ sở dữ liệu của phần mềm.", exception);
        }
    }

    /** Thay bộ chạy schema.sql mặc định của Spring Boot: chỉ chạy khi cần. */
    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(SqlInitializationProperties.class)
    static class InitializerConfig {
        @Bean
        ApplicationDataSourceScriptDatabaseInitializer schemaInitializer(
                DataSource dataSource, SqlInitializationProperties properties, SchemaState state) {
            return new ApplicationDataSourceScriptDatabaseInitializer(dataSource, properties) {
                @Override
                public boolean initializeDatabase() {
                    try {
                        return properties.getMode() != DatabaseInitializationMode.NEVER
                                && !state.isUpToDate() && super.initializeDatabase();
                    } catch (SQLException exception) {
                        throw new IllegalStateException("Không kết nối được cơ sở dữ liệu.", exception);
                    }
                }
            };
        }
    }
}
