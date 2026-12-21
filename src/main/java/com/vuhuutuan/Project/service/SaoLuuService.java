package com.vuhuutuan.Project.service;

import com.vuhuutuan.Project.config.DesktopLauncher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Sao lưu và khôi phục toàn bộ dữ liệu. Tệp sao lưu là .zip gồm thongtin.json và mỗi bảng một tệp
 * (mỗi dòng dữ liệu là một dòng JSON). Khôi phục chạy trong một giao dịch: lỗi giữa chừng thì dữ liệu
 * giữ nguyên như trước; trước khi khôi phục luôn tự lưu một bản của dữ liệu hiện tại.
 */
@Service
public class SaoLuuService {
    private static final Logger LOG = LoggerFactory.getLogger(SaoLuuService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int FORMAT = 1;
    private static final String INFO = "thongtin.json";
    private static final int KEEP_AUTO = 14;
    private static final int KEEP_BEFORE_RESTORE = 5;
    private static final String AUTO = "tu-dong-";
    private static final String BEFORE_RESTORE = "truoc-khoi-phuc-";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss");
    /** Mã đặt lại mật khẩu chỉ sống vài phút, không đưa vào bản sao lưu. */
    private static final Set<String> TEMPORARY_TABLES = Set.of("password_reset");
    private static final int ROWS_PER_INSERT = 200;
    private static final int BYTES_PER_INSERT = 2_000_000;

    public record ColumnInfo(String name, boolean binary) {
    }

    public record TableInfo(String name, List<ColumnInfo> columns, long rows) {
    }

    public record BackupInfo(int format, String createdAt, List<TableInfo> tables) {
        public long totalRows() {
            return tables.stream().mapToLong(TableInfo::rows).sum();
        }

        public long rowsOf(String table) {
            return tables.stream().filter(info -> info.name().equals(table)).mapToLong(TableInfo::rows).sum();
        }
    }

    public record StoredFile(String name, long size, LocalDateTime createdAt) {
        public String sizeText() {
            return size >= 1_000_000 ? String.format("%.1f MB", size / 1_000_000.0) : Math.max(1, size / 1000) + " KB";
        }

        public String kind() {
            return name.startsWith(AUTO) ? "Tự động hằng ngày" : "Trước khi khôi phục";
        }
    }

    private final DataSource dataSource;
    private final ReentrantLock lock = new ReentrantLock();

    public SaoLuuService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public static String newFileName() {
        return "sao-luu-sieu-thi-" + LocalDateTime.now().format(STAMP) + ".zip";
    }

    /** Bản .exe lưu trong %APPDATA%\SieuThi\sao-luu; trên web là thư mục tạm, mất khi máy chủ khởi động lại. */
    public Path directory() {
        return DesktopLauncher.isDesktop() ? DesktopLauncher.dataDir().resolve("sao-luu")
                : Path.of(System.getProperty("java.io.tmpdir"), "sieuthi-sao-luu");
    }

    public List<StoredFile> storedFiles() {
        Path directory = directory();
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            List<StoredFile> result = new ArrayList<>();
            for (Path file : files.filter(path -> isStoredName(path.getFileName().toString())).toList()) {
                result.add(new StoredFile(file.getFileName().toString(), Files.size(file),
                        LocalDateTime.ofInstant(Files.getLastModifiedTime(file).toInstant(), ZoneId.systemDefault())));
            }
            result.sort(Comparator.comparing(StoredFile::createdAt).reversed());
            return result;
        } catch (IOException exception) {
            LOG.warn("Không đọc được thư mục sao lưu: {}", exception.getMessage());
            return List.of();
        }
    }

    private static boolean isStoredName(String name) {
        return name.matches("(" + AUTO + "|" + BEFORE_RESTORE + ")[0-9-]+\\.zip");
    }

    public Path storedFile(String name) {
        if (name == null || !isStoredName(name) || !Files.isRegularFile(directory().resolve(name))) {
            throw new IllegalArgumentException("Không tìm thấy bản sao lưu này.");
        }
        return directory().resolve(name);
    }

    /** Bản .exe: mỗi ngày tự lưu một bản khi phần mềm đang mở, giữ 14 bản gần nhất. */
    @Scheduled(initialDelay = 120_000, fixedDelay = 3_600_000)
    void backupDaily() {
        if (!DesktopLauncher.isDesktop()) {
            return;
        }
        Instant yesterday = Instant.now().minus(Duration.ofHours(20));
        boolean recent = storedFiles().stream().anyMatch(file -> file.name().startsWith(AUTO)
                && file.createdAt().atZone(ZoneId.systemDefault()).toInstant().isAfter(yesterday));
        if (recent) {
            return;
        }
        try {
            LOG.info("Đã tự sao lưu dữ liệu: {}", store(AUTO, KEEP_AUTO));
        } catch (IOException | SQLException | RuntimeException exception) {
            LOG.warn("Không tự sao lưu được dữ liệu: {}", exception.getMessage());
        }
    }

    private Path store(String prefix, int keep) throws IOException, SQLException {
        Path directory = Files.createDirectories(directory());
        Path target = directory.resolve(prefix + LocalDateTime.now().format(STAMP) + ".zip");
        Path temporary = directory.resolve(target.getFileName() + ".dang-ghi");
        try {
            try (OutputStream output = Files.newOutputStream(temporary)) {
                write(output);
            }
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
        List<StoredFile> old = storedFiles().stream().filter(file -> file.name().startsWith(prefix)).skip(keep).toList();
        for (StoredFile file : old) {
            Files.deleteIfExists(directory.resolve(file.name()));
        }
        return target;
    }

    /** Các bảng của phần mềm, lấy từ schema.sql để không đụng tới bảng lạ trong cùng cơ sở dữ liệu. */
    private static List<String> appTables() throws IOException {
        String schema;
        try (InputStream input = new ClassPathResource("schema.sql").getInputStream()) {
            schema = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        List<String> tables = new ArrayList<>();
        Matcher matcher = Pattern.compile("CREATE TABLE IF NOT EXISTS `(\\w+)`").matcher(schema);
        while (matcher.find()) {
            tables.add(matcher.group(1));
        }
        return tables;
    }

    /** Ghi bản sao lưu. Đọc trong một giao dịch nên số liệu các bảng khớp nhau dù đang bán hàng. */
    public void write(OutputStream output) throws IOException, SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            try {
                ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8);
                List<TableInfo> tables = new ArrayList<>();
                for (String table : appTables()) {
                    if (!TEMPORARY_TABLES.contains(table)) {
                        zip.putNextEntry(new ZipEntry(table + ".jsonl"));
                        tables.add(writeTable(connection, table, zip));
                        zip.closeEntry();
                    }
                }
                zip.putNextEntry(new ZipEntry(INFO));
                zip.write(JSON.writeValueAsBytes(new BackupInfo(FORMAT, LocalDateTime.now().withNano(0).toString(), tables)));
                zip.closeEntry();
                zip.finish();
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        }
    }

    private static TableInfo writeTable(Connection connection, String table, OutputStream output)
            throws SQLException, IOException {
        try (Statement statement = connection.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
            statement.setFetchSize(Integer.MIN_VALUE); // đọc từng dòng, không nạp cả bảng vào bộ nhớ
            try (ResultSet rows = statement.executeQuery("SELECT * FROM `" + table + "`")) {
                ResultSetMetaData metadata = rows.getMetaData();
                List<ColumnInfo> columns = new ArrayList<>();
                for (int i = 1; i <= metadata.getColumnCount(); i++) {
                    columns.add(new ColumnInfo(metadata.getColumnName(i), isBinary(metadata.getColumnType(i))));
                }
                long count = 0;
                while (rows.next()) {
                    String[] values = new String[columns.size()];
                    for (int i = 0; i < values.length; i++) {
                        if (columns.get(i).binary()) {
                            byte[] bytes = rows.getBytes(i + 1);
                            values[i] = bytes == null ? null : Base64.getEncoder().encodeToString(bytes);
                        } else {
                            values[i] = rows.getString(i + 1);
                        }
                    }
                    output.write(JSON.writeValueAsBytes(values));
                    output.write('\n');
                    count++;
                }
                return new TableInfo(table, columns, count);
            }
        }
    }

    private static boolean isBinary(int type) {
        return type == Types.BINARY || type == Types.VARBINARY || type == Types.LONGVARBINARY || type == Types.BLOB;
    }

    /** Đọc và kiểm tra toàn bộ tệp mà chưa thay đổi gì trong cơ sở dữ liệu. */
    public BackupInfo inspect(Path file) {
        try (ZipFile zip = new ZipFile(file.toFile(), StandardCharsets.UTF_8)) {
            BackupInfo info = readInfo(zip);
            Set<String> known = new HashSet<>(appTables());
            Set<String> present = new HashSet<>();
            for (TableInfo table : info.tables()) {
                if (!known.contains(table.name())) {
                    throw new IllegalArgumentException(
                            "Bản sao lưu được tạo từ phiên bản mới hơn. Hãy cập nhật phần mềm rồi khôi phục.");
                }
                present.add(table.name());
                long count = 0;
                try (BufferedReader reader = open(zip, table)) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (JSON.readValue(line, String[].class).length != table.columns().size()) {
                            throw damaged();
                        }
                        count++;
                    }
                }
                if (count != table.rows()) {
                    throw damaged();
                }
            }
            if (!present.containsAll(Set.of("tai_khoan", "mat_hang", "hoa_don", "chi_tiet_hoa_don", "lo_hang"))) {
                throw damaged();
            }
            if (!hasActiveAdmin(zip, info)) {
                throw new IllegalArgumentException(
                        "Bản sao lưu không có tài khoản quản trị viên nào đang hoạt động nên không khôi phục được.");
            }
            return info;
        } catch (IOException | JacksonException exception) {
            throw damaged();
        }
    }

    private static IllegalArgumentException damaged() {
        return new IllegalArgumentException("Tệp không phải bản sao lưu của phần mềm hoặc đã bị hỏng.");
    }

    private static BackupInfo readInfo(ZipFile zip) throws IOException {
        ZipEntry entry = zip.getEntry(INFO);
        if (entry == null) {
            throw damaged();
        }
        BackupInfo info;
        try (InputStream input = zip.getInputStream(entry)) {
            info = JSON.readValue(input.readAllBytes(), BackupInfo.class);
        }
        if (info.tables() == null || info.tables().stream().anyMatch(table -> table.name() == null
                || table.columns() == null || table.columns().isEmpty()
                || table.columns().stream().anyMatch(column -> !column.name().matches("\\w+")))) {
            throw damaged();
        }
        if (info.format() > FORMAT) {
            throw new IllegalArgumentException("Bản sao lưu được tạo từ phiên bản mới hơn. Hãy cập nhật phần mềm rồi khôi phục.");
        }
        return info;
    }

    private static BufferedReader open(ZipFile zip, TableInfo table) throws IOException {
        ZipEntry entry = zip.getEntry(table.name() + ".jsonl");
        if (entry == null) {
            throw damaged();
        }
        return new BufferedReader(new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8));
    }

    private static boolean hasActiveAdmin(ZipFile zip, BackupInfo info) throws IOException {
        TableInfo accounts = info.tables().stream().filter(table -> table.name().equals("tai_khoan")).findFirst().orElseThrow();
        List<String> names = accounts.columns().stream().map(ColumnInfo::name).toList();
        int role = names.indexOf("vai_tro");
        int enabled = names.indexOf("dang_hoat_dong");
        int deleted = names.indexOf("da_xoa_luc");
        if (role < 0 || enabled < 0) {
            return false;
        }
        try (BufferedReader reader = open(zip, accounts)) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] values = JSON.readValue(line, String[].class);
                if ("ADMIN".equals(values[role]) && !"0".equals(values[enabled]) && !"false".equals(values[enabled])
                        && (deleted < 0 || values[deleted] == null)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Thay toàn bộ dữ liệu hiện tại bằng dữ liệu trong tệp. Trả về tên bản lưu dữ liệu ngay trước khi thay. */
    public String restore(Path file) throws IOException, SQLException {
        if (!lock.tryLock()) {
            throw new IllegalStateException("Đang có một lần khôi phục khác chạy. Hãy chờ xong rồi thử lại.");
        }
        try {
            BackupInfo info = inspect(file);
            Map<String, Map<String, Integer>> current = currentColumns();
            for (TableInfo table : info.tables()) {
                Map<String, Integer> columns = current.get(table.name());
                if (columns == null || !columns.keySet().containsAll(
                        table.columns().stream().map(ColumnInfo::name).toList())) {
                    throw new IllegalArgumentException(
                            "Bản sao lưu có dữ liệu mà phiên bản này chưa hỗ trợ (" + table.name() + "). Hãy cập nhật phần mềm.");
                }
            }
            String safetyCopy = store(BEFORE_RESTORE, KEEP_BEFORE_RESTORE).getFileName().toString();
            try (Connection connection = dataSource.getConnection(); ZipFile zip = new ZipFile(file.toFile(), StandardCharsets.UTF_8)) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("SET FOREIGN_KEY_CHECKS = 0");
                    connection.setAutoCommit(false);
                    for (String table : appTables()) {
                        statement.executeUpdate("DELETE FROM `" + table + "`");
                    }
                    for (TableInfo table : info.tables()) {
                        insert(connection, zip, table);
                    }
                    // Dấu "cấu trúc đã đúng" là của cơ sở dữ liệu nơi sao lưu: bỏ đi để lần mở sau kiểm tra lại.
                    statement.executeUpdate("DELETE FROM cai_dat WHERE khoa LIKE 'cau_truc_%'");
                    connection.commit();
                } catch (SQLException | IOException | RuntimeException exception) {
                    connection.rollback();
                    throw exception;
                } finally {
                    connection.setAutoCommit(true);
                    try (Statement statement = connection.createStatement()) {
                        statement.execute("SET FOREIGN_KEY_CHECKS = 1");
                    }
                }
            }
            return safetyCopy;
        } finally {
            lock.unlock();
        }
    }

    private Map<String, Map<String, Integer>> currentColumns() throws SQLException, IOException {
        Map<String, Map<String, Integer>> result = new HashMap<>();
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            for (String table : appTables()) {
                try (ResultSet rows = statement.executeQuery("SELECT * FROM `" + table + "` WHERE 1 = 0")) {
                    Map<String, Integer> columns = new HashMap<>();
                    for (int i = 1; i <= rows.getMetaData().getColumnCount(); i++) {
                        columns.put(rows.getMetaData().getColumnName(i), rows.getMetaData().getColumnType(i));
                    }
                    result.put(table, columns);
                }
            }
        }
        return result;
    }

    private static void insert(Connection connection, ZipFile zip, TableInfo table) throws IOException, SQLException {
        String names = String.join(", ", table.columns().stream().map(column -> "`" + column.name() + "`").toList());
        String marks = "(" + String.join(", ", java.util.Collections.nCopies(table.columns().size(), "?")) + ")";
        List<String[]> pending = new ArrayList<>();
        int bytes = 0;
        try (BufferedReader reader = open(zip, table)) {
            String line;
            while ((line = reader.readLine()) != null) {
                pending.add(JSON.readValue(line, String[].class));
                bytes += line.length();
                if (pending.size() >= ROWS_PER_INSERT || bytes >= BYTES_PER_INSERT) {
                    insertRows(connection, table, names, marks, pending);
                    pending.clear();
                    bytes = 0;
                }
            }
        }
        if (!pending.isEmpty()) {
            insertRows(connection, table, names, marks, pending);
        }
    }

    private static void insertRows(Connection connection, TableInfo table, String names, String marks,
                                   List<String[]> rows) throws SQLException {
        String[] groups = new String[rows.size()];
        Arrays.fill(groups, marks);
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO `" + table.name() + "` (" + names + ") VALUES " + String.join(", ", groups))) {
            int index = 1;
            for (String[] row : rows) {
                for (int i = 0; i < row.length; i++) {
                    if (row[i] == null) {
                        statement.setNull(index++, Types.VARCHAR);
                    } else if (table.columns().get(i).binary()) {
                        statement.setBytes(index++, Base64.getDecoder().decode(row[i]));
                    } else {
                        statement.setString(index++, row[i]);
                    }
                }
            }
            statement.executeUpdate();
        }
    }
}
