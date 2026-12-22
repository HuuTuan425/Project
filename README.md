# Hệ thống quản lý bán hàng trong siêu thị

Ứng dụng web quản lý bán hàng cho một siêu thị: bán hàng tại quầy, quản lý mặt hàng và khách hàng
thân thiết, đặt hàng – nhập kho theo lô (xuất theo hạn sử dụng gần nhất trước), báo cáo doanh thu,
giá vốn, lợi nhuận và phân quyền theo 5 vai trò.

Công nghệ: Java 25, Spring Boot 4.1, Spring Data JPA, Thymeleaf, MySQL 8 (chạy được trên TiDB),
PDFBox. File Excel được tạo bằng bộ ghi XLSX tự viết, không cần thư viện ngoài.

## Chức năng chính

- **Bán hàng tại quầy:** quét mã vạch, lập hóa đơn, tích và dùng điểm thưởng, in biên nhận PDF,
  hủy hóa đơn có ghi lý do.
- **Hàng cân ký và quy đổi đơn vị:** bán theo kg (giá theo kg, lưu theo gram), mặt hàng có đơn vị
  lớn (thùng, lốc...) quy đổi ra đơn vị lẻ khi bán và khi nhập.
- **Khuyến mãi:** giảm theo phần trăm, giảm tiền, mua X tặng Y, combo, mã giảm giá (voucher) có giới
  hạn lượt dùng; xem trước số tiền được giảm ngay trên màn hình bán hàng.
- **Thanh toán:** tiền mặt (tính tiền thừa), chuyển khoản / VietQR (hiện mã QR theo số tiền),
  MoMo và ZaloPay (chuyển sang cổng thanh toán, môi trường thử nghiệm).
- **Trả nhiều cách, mua nợ:** một hóa đơn trả một phần tiền mặt, một phần chuyển khoản, một phần ghi nợ;
  trang Khách nợ cho biết ai nợ bao nhiêu và ghi lại từng lần khách trả. Mua nợ tắt sẵn, bật ở Cài đặt cửa hàng.
- **Trả hàng:** trả một phần hoặc toàn bộ hóa đơn, hoàn tiền theo giá đã giảm, nhập lại kho, thu hồi
  điểm thưởng.
- **Đổi hàng:** trả hàng cũ và lấy hàng mới trong một lần, chỉ thu hoặc trả phần chênh lệch.
- **Tạm giữ hóa đơn:** cất giỏ hàng để tính tiền cho khách sau, quầy nào cũng lấy lại được.
- **Tem mã vạch:** in tem giá ra máy in tem hoặc giấy A4, tạo mã riêng cho hàng chưa có mã vạch,
  tem cho gói hàng cân sẵn (quét là ra cân nặng).
- **Nhập từ Excel:** thêm hoặc sửa hàng loạt mặt hàng, xem trước và báo lỗi từng dòng trước khi lưu.
- **Ảnh mặt hàng:** hiện ở danh sách hàng và màn hình bán hàng.
- **Thuế GTGT:** thuế suất từng mặt hàng (giá đã gồm thuế), tách thuế trên hóa đơn, báo cáo thuế đầu ra,
  lưu thông tin công ty của khách và xuất Excel để phát hành hóa đơn điện tử (chưa nối trực tiếp với nhà cung cấp).
- **Sao lưu và khôi phục:** tải toàn bộ dữ liệu thành một tệp .zip; bản .exe tự lưu mỗi ngày, giữ 14 bản.
- **Duyệt trả hàng:** thu ngân trả hoặc đổi hàng phải có quản lý nhập tài khoản duyệt tại quầy (tắt được).
- **Trả hàng nhà cung cấp:** trừ kho đúng lô đã nhập, trừ vào công nợ nhà cung cấp.
- **In hóa đơn ngay:** bán xong tự mở hộp thoại in, bật riêng cho từng máy.
- **Lương vào sổ:** ghi tổng bảng lương của tháng vào Sổ thu chi, mỗi tháng một lần.
- **Bản .exe mở nhanh:** chạy sẵn ở khay hệ thống khi mở máy (tắt được), đóng cửa sổ vẫn chạy ngầm; chưa có
  Internet thì màn hình chờ báo rõ và tự vào khi có mạng.
- **Bán hàng khi mất mạng (bản .exe):** lúc có mạng, máy tự lưu sẵn danh sách hàng, giá, mã QR tài khoản và
  tài khoản thu ngân. Mất Internet (hoặc mở máy lúc chưa có mạng) vẫn quét mã, tính tiền, in hóa đơn; hóa đơn lưu
  trên máy và tự gửi lên khi có mạng lại, đúng giờ bán và đúng giá đã thu.
- **Màn hình khách:** cửa sổ riêng (kéo sang màn hình thứ hai) cho khách xem từng món, tổng tiền, tiền thừa
  và mã QR chuyển khoản; bán xong hiện lời cảm ơn.
- **Quét mã vạch bằng camera điện thoại:** nút "Quét" ở Kiểm kho, Nhận hàng, Lập đơn nhập, Thêm mặt hàng,
  Danh sách mặt hàng và In tem. Chạy trên Android và iPhone (cần trang https), có ô gõ tay khi mã bị mờ.
- **Chốt ca:** thu ngân đối chiếu tiền mặt cuối ca, ghi chênh lệch.
- **Kho:** quản lý lô hàng (xuất theo hạn sử dụng gần nhất trước), kiểm kho, xuất hủy, tự động loại
  hàng hết hạn khỏi tồn kho.
- **Sổ thu chi:** ghi tiền điện nước, mặt bằng, sửa chữa, lương...; thu ngân ghi khoản lấy từ két, chốt ca tự
  trừ ra; báo cáo có lợi nhuận sau chi phí.
- **Nhập hàng:** đơn đặt hàng, nhận hàng nhiều đợt, công nợ nhà cung cấp, **gợi ý đặt hàng** dựa
  trên tốc độ bán và tồn kho.
- **Nhân viên:** ảnh nhân viên, chấm công, thiết lập lương, bảng lương.
- **Báo cáo:** doanh thu, giá vốn, lợi nhuận gộp, mặt hàng bán chạy, doanh số theo nhân viên;
  **xuất Excel** báo cáo, danh sách mặt hàng, bảng lương, công nợ.
- **Hàng bán chạy, bán chậm:** xếp theo số bán, doanh thu, lãi; món nào nằm kho không bán được và đọng bao nhiêu vốn.
- **Cài đặt cửa hàng:** tên, địa chỉ, số điện thoại in lên hóa đơn; tài khoản ngân hàng hiện mã VietQR.
- **Nhật ký thao tác:** ghi lại ai làm gì, lúc nào (hủy hóa đơn, sửa giá, kiểm kho, khóa tài khoản...).
- **Tài khoản:** 5 vai trò (quản trị viên, quản lý, thu ngân, thủ kho, nhân viên mua hàng), mỗi vai
  trò chỉ thấy các trang của mình; mật khẩu băm BCrypt, quên mật khẩu qua email (bản web gửi liên kết, bản .exe gửi mã 6 số), **ghi nhớ đăng nhập 30 ngày** (cookie có chữ ký,
  tự mất hiệu lực khi đổi mật khẩu hoặc khóa tài khoản), tạm chặn khi nhập sai mật khẩu 5 lần, chống CSRF.

### Phân quyền tóm tắt

| Vai trò | Được dùng |
|---|---|
| Quản trị viên | Toàn bộ, kể cả quản lý tài khoản và cài đặt cửa hàng |
| Quản lý | Báo cáo, sổ thu chi, khách nợ, khuyến mãi, nhật ký, nhân viên, giá bán, duyệt chốt ca |
| Thu ngân | Bán hàng, trả hàng, khách hàng, thu nợ, thu chi tại két, chốt ca |
| Thủ kho | Kho, nhận hàng, kiểm kho, xuất hủy |
| Nhân viên mua hàng | Đơn đặt hàng, nhà cung cấp, công nợ, gợi ý đặt hàng |

## Cách chạy

### 1. Cần cài

- JDK 25
- MySQL 8.0

### 2. Tạo cơ sở dữ liệu

```bash
mysql -u root -p < database/schema.sql
```

### 3. Cấu hình

Tạo file `application-local.properties` ở thư mục gốc dự án (file này nằm trong `.gitignore`,
không được đưa lên Git):

```properties
spring.datasource.password=mat-khau-mysql-cua-ban

# (Không bắt buộc) Cổng thanh toán thử nghiệm
momo.partner-code=
momo.access-key=
momo.secret-key=
zalopay.app-id=
zalopay.key1=
zalopay.key2=

# (Không bắt buộc) Tài khoản nhận chuyển khoản để tạo mã VietQR
bank.bin=
bank.account-no=
bank.account-name=

# (Không bắt buộc) Khóa ký cookie "ghi nhớ đăng nhập"; bỏ trống thì tự suy ra từ mật khẩu CSDL
app.remember-me.key=
```

Khóa thử nghiệm (sandbox) của MoMo và ZaloPay lấy trong tài liệu dành cho nhà phát triển của
từng cổng. Bỏ trống thì phương thức đó báo "chưa cấu hình".

### 4. Tạo tài khoản quản trị và chạy (Windows PowerShell)

```powershell
$env:BOOTSTRAP_ADMIN_USERNAME = "admin"
$env:BOOTSTRAP_ADMIN_PASSWORD = "mat-khau-it-nhat-8-ky-tu"
$env:BOOTSTRAP_ADMIN_EMAIL = "admin@example.com"
.\mvnw.cmd spring-boot:run
```

Mở <http://localhost:8081/dang-nhap> và đăng nhập bằng tài khoản vừa tạo. Quản trị viên tạo thêm
tài khoản cho các vai trò khác tại trang **Tài khoản**.

Hướng dẫn chi tiết (vai trò, email đặt lại mật khẩu, quy tắc điểm thưởng, hủy hóa đơn...) xem
[Huong Dan.txt](Huong%20Dan.txt).

Muốn đưa lên mạng để người khác mở bằng đường link (miễn phí, Render + MySQL/TiDB): xem
[DEPLOY.md](DEPLOY.md).

## Tác giả

Vũ Hữu Tuấn – Đồ án chuyên ngành Hệ thống thông tin, Trường Đại học Mỏ - Địa chất.
