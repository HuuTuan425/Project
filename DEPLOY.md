# Đưa ứng dụng lên mạng (deploy miễn phí)

Sau khi làm xong, ai có đường link cũng mở được hệ thống, không cần máy của bạn bật.

- **Web:** Render (gói Free), tự build từ GitHub bằng `Dockerfile`.
- **Cơ sở dữ liệu:** Aiven for MySQL (gói Free).

Ứng dụng tự tạo bảng khi chạy lần đầu trên cơ sở dữ liệu trống (`src/main/resources/schema.sql`).

## Bước 1. Tạo cơ sở dữ liệu MySQL trên Aiven

1. Vào <https://aiven.io>, đăng ký (có thể đăng nhập bằng Google hoặc GitHub).
2. **Create service → MySQL → Free plan**, chọn vùng gần Việt Nam (ví dụ Singapore).
3. Đợi trạng thái **Running**, mở tab **Overview**, ghi lại: **Host**, **Port**, **User**, **Password**.
   Tên cơ sở dữ liệu mặc định là `defaultdb`.

## Bước 2. Tạo web trên Render

1. Vào <https://render.com>, đăng nhập bằng GitHub.
2. **New → Web Service**, chọn repo `Project`.
3. Render nhận ra `Dockerfile`. Chọn **Instance type: Free**.
4. Mục **Environment Variables**, thêm:

| Tên biến | Giá trị |
|---|---|
| `DB_URL` | `jdbc:mysql://HOST:PORT/defaultdb?sslMode=REQUIRED&serverTimezone=Asia/Ho_Chi_Minh` |
| `DB_USERNAME` | User của Aiven |
| `DB_PASSWORD` | Password của Aiven |
| `BOOTSTRAP_ADMIN_USERNAME` | `admin` |
| `BOOTSTRAP_ADMIN_PASSWORD` | mật khẩu admin (ít nhất 8 ký tự) |
| `BOOTSTRAP_ADMIN_EMAIL` | email của bạn |
| `APP_BASE_URL` | link Render, ví dụ `https://ten-du-an.onrender.com` (điền sau khi có link) |

Không bắt buộc (bỏ trống thì phương thức đó báo "chưa cấu hình"):

| Tên biến | Dùng cho |
|---|---|
| `MOMO_PARTNER_CODE`, `MOMO_ACCESS_KEY`, `MOMO_SECRET_KEY` | MoMo sandbox |
| `ZALOPAY_APP_ID`, `ZALOPAY_KEY1`, `ZALOPAY_KEY2` | ZaloPay sandbox |
| `BANK_BIN`, `BANK_ACCOUNT_NO`, `BANK_ACCOUNT_NAME` | mã VietQR chuyển khoản |

5. Bấm **Create Web Service**. Lần build đầu mất khoảng 5–10 phút.
6. Khi trạng thái là **Live**, mở link Render, đăng nhập bằng tài khoản admin ở trên.
   Nếu chưa điền `APP_BASE_URL`, điền ngay bây giờ (Render tự khởi động lại).

## Lưu ý

- Gói Free của Render tự "ngủ" khi không có ai dùng khoảng 15 phút; lần mở sau chờ khoảng 1 phút.
- Cơ sở dữ liệu trên Aiven ban đầu trống: tạo tài khoản nhân viên, mặt hàng, khách hàng mới
  để trình diễn. Không đưa dữ liệu khách hàng thật lên.
- Mỗi lần đẩy code mới lên nhánh `main`, Render tự build và cập nhật.
- Không bao giờ ghi mật khẩu vào file trong repo; chỉ điền trong Environment Variables của Render.
