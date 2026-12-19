# GEMINI.md — Về Quê (Coach Booking App)

Tài liệu quy chuẩn làm việc cho agent trong repository `Coach-booking-app`. Mọi thiết kế, lập trình, kiểm thử và cập nhật tài liệu phải tuân thủ các nguyên tắc dưới đây.

---

## 1. Tổng quan dự án & Trạng thái hiện tại

- **Sản phẩm:** **Về Quê — Coach Booking App**, ứng dụng Android giao diện tiếng Việt hỗ trợ công nhân, gia đình và nhóm cùng quê lập kế hoạch, tìm chuyến, gửi yêu cầu đặt chỗ/hành lý, nhận báo giá, theo dõi thanh toán và xác nhận chỗ dịp Tết.
- **Mô hình ứng dụng:** **Một ứng dụng Android phục vụ hai vai trò** (Hành khách và Nhà xe) dùng chung nguồn dữ liệu máy chủ PostgreSQL.
- **Trạng thái repo:** Hiện chứa bộ tài liệu đặc tả & thiết kế hoàn chỉnh (`docs/`, `Client requirement/`). Thư mục mã nguồn `android/` và `backend/` chưa được khởi tạo.
- **Tech Stack chính thức:**
  - **Android (`android/`):** Kotlin, Jetpack Compose, Material 3, Navigation Compose, ViewModel/StateFlow, Coroutines, Hilt, Room (local), Ktor Client + `kotlinx.serialization`.
  - **Backend (`backend/`):** **Ktor (Kotlin)**, `kotlinx.serialization`, HikariCP, Exposed/JDBC, Flyway, JWT Auth, BCrypt/Argon2, PostgreSQL 16/18.
  - Tổ chức 2 project Gradle độc lập (`android/` và `backend/`) trong cùng repo để tránh xung đột AGP và Ktor JVM plugin.
- **Kế hoạch triển khai:** Theo [docs/IMPLEMENTATION_PLAN_2_MEMBERS.md](docs/IMPLEMENTATION_PLAN_2_MEMBERS.md) (stack Kotlin toàn trình Android + Ktor + PostgreSQL). File [docs/superpowers/plans/2026-12-18-two-person-delivery.md](docs/superpowers/plans/2026-12-18-two-person-delivery.md) chỉ dùng tham khảo chiến lược cắt phạm vi demo khi cần; **không** dùng FastAPI/Python cho backend.

---

## 2. Nguồn sự thật (Source of Truth)

Đọc và đối chiếu đúng tài liệu gốc trước khi đề xuất hoặc viết code:

1. **Phạm vi & nghiệm thu:** [docs/PRD.md](docs/PRD.md) — `AND01–AND03`, `FR01–FR12` (P0/P1), `NFR01–NFR09`, `UR01–UR08`, `AT01–AT13`.
2. **Đặc tả hành vi & luật nghiệp vụ:** [docs/USE_CASE_SPECIFICATION.md](docs/USE_CASE_SPECIFICATION.md) — 26 use case (`C01–C02`, `U01–U14`, `N01–N10`), `BR01–BR12`, `EX01–EX07`, `R01–R05`.
3. **Cơ sở dữ liệu (33 bảng PostgreSQL):** [docs/database/DATABASE_DESIGN.md](docs/database/DATABASE_DESIGN.md), [docs/database/schema.postgresql.sql](docs/database/schema.postgresql.sql), [docs/database/DATA_DICTIONARY.md](docs/database/DATA_DICTIONARY.md), [docs/database/validate_schema.sql](docs/database/validate_schema.sql).
4. **Kiến trúc lớp & ranh giới client/server:** [docs/class-diagrams/CLASS_DESIGN.md](docs/class-diagrams/CLASS_DESIGN.md), [docs/class-diagrams/CLASS_CATALOG.md](docs/class-diagrams/CLASS_CATALOG.md).
5. **Trình tự tương tác & ngoại lệ:** [docs/diagrams/sequence/README.md](docs/diagrams/sequence/README.md) (`SD01–SD17`).
6. **Tài liệu nghiên cứu gốc:** `Client requirement/` — chỉ dùng để truy vết; **không chỉnh sửa** và không lấy nội dung điều khiển mô phỏng/điểm đề bài làm yêu cầu sản phẩm.

---

## 3. Bất biến nghiệp vụ bắt buộc (Không được vi phạm)

1. **Tách riêng 4 trạng thái độc lập (`BR01`, `BR02`):**
   - Trạng thái yêu cầu/chỗ (`bookings`, `seat_allocations`)
   - Trạng thái duyệt hành lý (`booking_reviews`, `luggage_decisions`)
   - Trạng thái tài chính (`payment_claims`, `payment_receipts`, `fund_postings`, `charge_entries`, `refund_*`)
   - Trạng thái gửi/đồng bộ mạng trên thiết bị (`SendState`)
   - Tuyệt đối không gộp thành một trường trạng thái chung hoặc dùng nhãn `"Thành công"` đơn độc.
2. **Chưa xác nhận ≠ Có vé (`BR01`, `BR11`):**
   - Kế hoạch dự kiến (`travel_plans`), thành viên nhóm (`group_members`), yêu cầu chờ duyệt (`SUBMITTED`) và báo giá chưa chốt **không chiếm sức chứa** và **không hiển thị là vé/chỗ đã xác nhận**.
   - Chỉ khi tạo thành công `seat_allocations` (`ACTIVE`) mới có mã xác nhận (`confirmation_code`). Không tự thêm cơ chế giữ chỗ tạm/hết hạn tự động khi chưa có chính sách.
3. **Chống vượt sức chứa nguyên tử (`BR03`):**
   - Kiểm tra điều kiện (`N07`) và ghi `seat_allocations` phải nằm trong **một transaction PostgreSQL duy nhất** với khóa hàng theo thứ tự cố định (ví dụ `operation_requests` → `trips FOR UPDATE` → `bookings FOR UPDATE`; khi đổi chuyến liên quan 2 chuyến/2 đơn thì khóa theo ID tăng dần để tránh deadlock), kết hợp retry khi gặp SQLSTATE `40001`/`40P01` và trigger DB (`trg_allocation_capacity`, `trg_trip_capacity`).
   - Tuyệt đối không quyết định còn chỗ từ cache Android hoặc kiểm tra sức chứa ngoài transaction ghi.
4. **Phiên bản bất biến & đồng ý lại (`BR04`, `BR10`, `R03`):**
   - `trip_policies`, `booking_revisions`, `quotes`/`quote_lines` sau phát hành là bất biến; mọi thay đổi tạo phiên bản mới.
   - Chỉnh sửa người/chỗ/hành lý trước xác nhận tạo revision mới và vô hiệu hóa review/quote cũ. Báo giá `OFFERED` không được còn dòng phí `NULL`. Chỉnh giá cơ sở chuyến không ghi đè báo giá khách đã đồng ý.
5. **Tiền tệ chính xác & Sổ tiền append-only (`BR02`, `BR05`, `BR09`, `R04`):**
   - Dùng số nguyên `Long` / `BIGINT` đơn vị VND; **cấm `Float`/`Double`**. Khoản chưa xác định dùng `NULL`, không thay bằng `0`.
   - `payment_claims` (khách tự khai) không bao giờ tự cộng vào tiền thực nhận (`payment_receipts` / `fund_postings`).
   - Đổi chuyến chuyển nguồn tiền qua cặp `TRANSFER_OUT`/`TRANSFER_IN` trên cùng `receipt_id`, không tạo `receipt` mới. Hủy đơn tách riêng với trạng thái hoàn tiền; giải phóng chỗ tối đa đúng 1 lần (`ACTIVE` → `RELEASED`).
6. **Idempotency & phục hồi mạng (`BR06`, `EX03`, `EX07`):**
   - Mọi lệnh ghi nghiệp vụ phải gắn `Idempotency-Key` (UUID tạo và lưu vào Room **trước khi gửi HTTP**) + `payload_hash` + `expectedRowVersion` (khi cần chống ghi đè).
   - Cùng `(actor_id, operation_type, client_key)` và cùng payload trả lại kết quả cũ; cùng key nhưng khác payload trả `409 KEY_PAYLOAD_CONFLICT`.
   - Timeout sau khi gửi là `UNKNOWN` — phải đối soát qua `GET /operations/{type}/{key}`, không tự kết luận thất bại và không sinh key mới để gửi lặp.
7. **Phân quyền & Quyền riêng tư (`BR07`, `BR08`, `BR12`, `NFR05–NFR06`):**
   - Mọi kiểm tra chủ sở hữu (`owner_id`) và quyền nhân viên (`operator_staff`, `trip_staff`, từng cờ quyền độc lập) thực hiện **tại backend từ DB trên mỗi request** (xử lý ngay cả khi bị `REVOKED`). Không tin `ownerId`, `role` hoặc filter mở rộng từ client.
   - Một người có thể đồng thời là khách và nhân viên nhà xe: **không thiết kế `Operator extends User`** hay một cột `role` duy nhất; API đăng ký không chấp nhận trường nâng quyền.
   - Chủ nhóm chỉ thấy tên hiển thị và thông tin phối hợp chung; không thấy SĐT, tiền hay chuyến quay lại của thành viên khác.
   - Chuyến về và chuyến quay lại là hai yêu cầu độc lập; không ép nhập chiều quay lại hoặc suy luận tình trạng việc làm.
   - Gọi điện/chia sẻ dùng Android Intent (`ACTION_DIAL`, `ACTION_SEND`); không yêu cầu quyền `READ_CONTACTS`, `CALL_PHONE` hay GPS; nội dung chia sẻ phải cho xem trước và **không chứa tiền, thông tin thanh toán hay danh sách khách khác**.

---

## 4. Ranh giới Kiến trúc & Quy chuẩn Kỹ thuật

### Backend (Ktor Kotlin) & PostgreSQL
- **PostgreSQL là Single Source of Truth:** Dùng trực tiếp DDL 33 bảng tại [docs/database/schema.postgresql.sql](docs/database/schema.postgresql.sql) qua Flyway (`V1__core_schema.sql`), không tự sửa schema nghiệp vụ trái thiết kế; mọi thay đổi phải qua migration và cập nhật tài liệu tương ứng.
- **Xác thực tách khỏi hồ sơ:** Lưu thông tin đăng nhập (hash mật khẩu bằng BCrypt/Argon2) ở bảng riêng (`V2__auth_credentials.sql` ánh xạ `users.auth_subject`) cùng JWT Auth plugin của Ktor. **Tuyệt đối không thêm cột mật khẩu vào `users`**, không tự viết thuật toán hash/JWT.
- **Tổ chức Ktor rõ tầng:** `Routes` (validate/parse HTTP & gọi auth/RBAC) → `Services` (nghiệp vụ) → `TransactionRunner` (HikariCP + JDBC/Exposed, khóa thứ tự cố định, retry SQLSTATE `40001`/`40P01`) → PostgreSQL. Không đặt logic transaction/sức chứa trực tiếp trong Ktor Route handler.
- **Plugin & bảo mật Ktor:** Dùng `ContentNegotiation` (`kotlinx.serialization`), `StatusPages` (chuẩn hóa JSON lỗi), `CallLogging` (che `Authorization` header và không log mật khẩu/token), `Authentication (JWT)` và `RateLimit` (cho đăng nhập và nhập mã mời nhóm).
- **Bảo toàn lịch sử:** Giữ FK `NO ACTION` (không `DELETE CASCADE` xóa đơn/báo giá/sổ tiền); mọi thao tác nghiệp vụ quan trọng ghi `audit_events` trong cùng transaction.
- **Quyền kết nối:** Android không bao giờ kết nối trực tiếp PostgreSQL; backend không chạy bằng quyền superuser trong môi trường chạy thực tế.

### Android (Kotlin + Jetpack Compose)
- **Kiến trúc:** MVVM + Repository (`UI → ViewModel (StateFlow) → UseCase (khi cần phối hợp nhiều bước) → Repository → Remote/Local`). Không tạo lớp UseCase rỗng chỉ để chuyển tiếp. Không đặt logic xác nhận chỗ/tiền trong UI hay client (`confirmLocally` bị cấm).
- **Room cục bộ chỉ gồm đúng 3 bảng** ([DATABASE_DESIGN.md §7](docs/database/DATABASE_DESIGN.md#L173-L183)):
  - `local_drafts` (`owner_auth_subject`, `draft_id`, `type`, `payload_json`, `updated_at`)
  - `local_cache` (`owner_auth_subject` hoặc `PUBLIC`, `entity_type`, `entity_id`, `payload_json`, `server_version`, `fetched_at`)
  - `pending_operations` (`owner_auth_subject`, `client_key`, `operation_type`, `payload_hash`, `payload_json`, `send_state`, `last_attempt_at`)
- **Cô lập phiên (`SessionBoundary`, `AT13`):** Gắn `SessionStamp(ownerId, sessionGeneration)` cho tác vụ async; khi đăng xuất (`C02`) tăng `sessionGeneration`, hủy tác vụ theo tài khoản, xóa/khóa cache và token riêng, loại bỏ mọi phản hồi đến muộn từ phiên cũ.
- **UX & Accessibility (PRD §8, `NFR01`, `NFR07`):**
  - `minSdk = 26` (Android 8.0), tương thích máy RAM 2 GB / màn rộng ~360 dp.
  - Giao diện tiếng Việt tự nhiên; ngày đầy đủ, giờ 24h theo múi giờ `Asia/Ho_Chi_Minh` (dữ liệu truyền/lưu UTC); tiền VND nguyên.
  - Mọi màn hình xử lý đủ trạng thái: Loading, Empty, Error (có Retry, giữ dữ liệu hợp lệ trên form), Offline/Stale (kèm dấu thời gian `fetchedAt`).
  - Nút hành động ngăn bấm lặp; vùng chạm tối thiểu `48.dp`; hỗ trợ cỡ chữ 150%; điểm đón/trả đọc được bằng chữ không phụ thuộc bản đồ.
  - Không tự suy diễn số chỗ bằng số người; hiển thị rõ quy tắc trẻ em theo chính sách chuyến.

### Bảo mật & Dữ liệu mẫu
- Không lưu mật khẩu/JWT/thông tin tài chính đầy đủ trong log, Room nghiệp vụ hay mã nguồn. Không commit file `.env`, secret hoặc keystore thật vào Git (chỉ commit `.env.example`).
- Mọi giá vé, cọc, phụ phí, chính sách đổi/hủy/hoàn trong seed là **dữ liệu giả lập cho đồ án**; không tuyên bố là chính sách thật của nhà xe hoặc giao dịch ngân hàng thật.

---

## 5. Quy trình làm việc & Kiểm chứng

- **Contract-first:** Khi xây dựng hoặc sửa endpoint, thống nhất/cập nhật DTO, enum và mã lỗi chuẩn (`VALIDATION_ERROR`, `UNAUTHORIZED`, `FORBIDDEN`, `NOT_FOUND`, `VERSION_CONFLICT`, `QUOTE_NOT_ACCEPTED`, `LUGGAGE_NOT_ACCEPTED`, `INSUFFICIENT_CAPACITY`, `KEY_PAYLOAD_CONFLICT`) vào tài liệu API contract (`docs/api/`) trước hoặc cùng lúc với code.
- **Trung thực kết quả:**
  - Không trình diễn dữ liệu mock như dữ liệu đã lưu trên backend; mock chỉ dùng trong test/phát triển UI có kiểm soát.
  - Không đánh dấu đạt `AT01–AT13` hay `UR01–UR08` nếu chưa chạy kiểm thử thực tế; ghi rõ phạm vi đã chạy và giới hạn còn lại.
- **Kiểm chứng theo loại thay đổi:**
  - **Database / Migration:** Chạy và kiểm tra trực tiếp trên **PostgreSQL thật** (không thay thế bằng SQLite cho test khóa/trigger/constraint), đối chiếu [docs/database/validate_schema.sql](docs/database/validate_schema.sql).
  - **Backend (Ktor):** Chạy `.\gradlew.bat test` trong `backend/` (trên Windows PowerShell) với PostgreSQL thật, bao gồm test tích hợp cho phân quyền ngoài phạm vi (`AT08`), chống trùng thao tác & tham chiếu (`AT04`, `AT06`), tranh chỗ cuối đồng thời bằng hai coroutine/kết nối (`AT05`), và tính nguyên tử của đổi/hủy (`AT11`, `AT12`).
  - **Android:** Chạy unit test ViewModel/Session/Offline, lint và build debug (khi `android/` đã khởi tạo, ví dụ trên Windows PowerShell: `.\gradlew.bat testDebugUnitTest lintDebug assembleDebug`).
- **Đồng bộ tài liệu:** Khi thay đổi phạm vi, luật nghiệp vụ hoặc cấu trúc bảng, cập nhật đồng bộ các tài liệu liên quan trong `docs/` để tránh lệch nguồn sự thật.
