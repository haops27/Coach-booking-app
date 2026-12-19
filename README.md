# Về Quê — Coach Booking App

Ứng dụng Android giao diện tiếng Việt hỗ trợ công nhân, gia đình và nhóm cùng quê lập kế hoạch, tìm chuyến xe, gửi yêu cầu đặt chỗ/hành lý, nhận báo giá, theo dõi thanh toán và xác nhận chỗ dịp Tết. Một ứng dụng Android phục vụ hai vai trò (**Hành khách** và **Nhà xe**) dùng chung backend Ktor (Kotlin) và cơ sở dữ liệu PostgreSQL.

---

## Cấu trúc thư mục

- `android/` — Ứng dụng Android (Kotlin, Jetpack Compose, Material 3, Navigation Compose, Hilt, Room local 3 bảng, Ktor Client).
- `backend/` — Máy chủ API Ktor (Kotlin, HikariCP, Flyway, PostgreSQL 16/18, JWT Auth, BCrypt, RateLimit, `TransactionRunner`, `OperationService`, `AuditWriter`).
- `scripts/` — Script PowerShell kiểm chứng schema PostgreSQL (`validate-schema.ps1`).
- `docs/` — Đặc tả & thiết kế chuẩn:
  - [PRD](docs/PRD.md) · [Đặc tả 26 Use Case](docs/USE_CASE_SPECIFICATION.md)
  - [Thiết kế CSDL 33 bảng](docs/database/DATABASE_DESIGN.md) · [DDL PostgreSQL](docs/database/schema.postgresql.sql)
  - [Thiết kế lớp](docs/class-diagrams/CLASS_DESIGN.md) · [Sequence Diagrams](docs/diagrams/sequence/README.md)
  - [API Contract](docs/api/CONTRACT.md) · [Kế hoạch triển khai 2 thành viên](docs/IMPLEMENTATION_PLAN_2_MEMBERS.md)
- `.env.example` — Mẫu biến môi trường (không chứa mật khẩu hoặc JWT secret thật).

---

## Yêu cầu môi trường

- **JDK 17** (khớp `jvmToolchain(17)` trong `backend/build.gradle.kts` và `JavaVersion.VERSION_17` trong `android/`).
- **Android SDK** (`compileSdk = 35`, `minSdk = 26`).
- **PostgreSQL 16 hoặc 18** (chạy bằng database riêng không dùng superuser cho runtime).

---

## 1. Khởi tạo cơ sở dữ liệu & Backend (`backend/`)

1. Tạo một database PostgreSQL trống (ví dụ `veque`) và một database riêng cho integration test (ví dụ `veque_test`).
2. Cấu hình biến môi trường (tham khảo `.env.example`):
   - `DB_URL` (ví dụ `jdbc:postgresql://127.0.0.1:5432/veque`)
   - `DB_USER`, `DB_PASSWORD`
   - `JWT_SECRET` (tối thiểu 32 byte)
   - Tùy chọn: `PORT` (mặc định `8080`), `JWT_ISSUER` (`veque`), `JWT_AUDIENCE` (`veque-android`), `CORS_ORIGINS`
3. Chạy Flyway migration + seed dữ liệu demo (`DEMO_PASSWORD` dài 8–72 byte UTF-8, chỉ dùng cho môi trường dev/demo):

```powershell
cd backend
$env:DB_URL = "jdbc:postgresql://127.0.0.1:5432/veque"
$env:DB_USER = "veque"
$env:DB_PASSWORD = "<db-password>"
$env:DEMO_PASSWORD = "<demo-password>"
.\gradlew.bat seedDemo
Remove-Item Env:DEMO_PASSWORD
```

4. Kiểm chứng schema PostgreSQL (33 bảng nghiệp vụ, 2 trigger sức chứa, `v_booking_money`):

```powershell
.\scripts\validate-schema.ps1 -DbHost 127.0.0.1 -Port 5432 -Database veque -UserName veque
```

5. Khởi động máy chủ API Ktor:

```powershell
cd backend
$env:JWT_SECRET = "<at-least-32-bytes-secret>"
.\gradlew.bat run
```

Kiểm tra sẵn sàng: `GET http://127.0.0.1:8080/health` trả HTTP `200` với `{"status":"ok","database":"up"}`.

6. Chạy unit test & integration test backend (cần `TEST_DB_URL` trỏ tới database test riêng):

```powershell
cd backend
$env:TEST_DB_URL = "jdbc:postgresql://127.0.0.1:5432/veque_test"
$env:TEST_DB_USER = "veque"
$env:TEST_DB_PASSWORD = "<db-password>"
.\gradlew.bat test
```

---

## 2. Build & Chạy ứng dụng Android (`android/`)

1. Tạo file `android/local.properties` trỏ tới Android SDK (trên Windows nhớ escape dấu `\` và `:`):

```properties
sdk.dir=C\:\\Users\\<User>\\AppData\\Local\\Android\\Sdk
```

2. Chạy unit test, lint và build debug APK (mặc định trỏ `http://10.0.2.2:8080` cho Android Emulator; với điện thoại thật cùng Wi-Fi truyền `-PAPI_BASE_URL=http://<LAN-IP>:8080`):

```powershell
cd android
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
```

3. Chạy instrumented test (`FoundationScreenTest`, `LocalDatabaseTest`) trên thiết bị hoặc emulator đang kết nối:

```powershell
cd android
.\gradlew.bat connectedDebugAndroidTest
```

---

## Lưu ý bảo mật & dữ liệu mẫu

- Không commit `.env`, keystore, token hoặc mật khẩu thật vào Git.
- Toàn bộ tài khoản demo (`customer1@example.test`, `customer2@example.test`, `staff1@example.test`, `staff2@example.test`), giá vé và chính sách chuyến trong `seed_demo.sql` là **dữ liệu giả lập phục vụ phát triển và kiểm thử đồ án**.
