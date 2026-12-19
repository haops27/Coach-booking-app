# API Contract — Về Quê · Phase 0 & Phase 1

Cập nhật: 19/12/2026. Áp dụng cho Android (`Kotlin/Compose`) và Backend (`Kotlin/Ktor`) theo [IMPLEMENTATION_PLAN_2_MEMBERS.md](../plan/IMPLEMENTATION_PLAN_2_MEMBERS.md) và [PHASE_1_PLAN.md](../plan/PHASE_1_PLAN.md).

## 1. Trạng thái triển khai

| Phase | Endpoint | Trạng thái |
|---|---|---|
| Phase 0 | `GET /health` | **Đã triển khai & kiểm chứng** |
| Phase 1 | `POST /auth/register`, `POST /auth/login`, `POST /auth/logout`, `GET /me`, `PATCH /me`, `GET /locations`, `GET /trips`, `GET /trips/{tripId}`, `GET /staff/trips`, `GET /staff/trips/{tripId}` | **Đã chốt hợp đồng (sẵn sàng triển khai ở Phase 1)** |

Base URL phát triển mặc định `http://localhost:8080`; Android Emulator dùng `http://10.0.2.2:8080`. Điện thoại thật dùng IP LAN của máy chạy backend cùng Wi-Fi hoặc `adb reverse tcp:8080 tcp:8080` kèm `http://127.0.0.1:8080`. Android cấu hình qua Gradle property `API_BASE_URL`; không sửa source để đổi IP. HTTP chỉ dành cho debug nội bộ; release bắt buộc `RELEASE_API_BASE_URL` HTTPS (mặc định `.invalid`).

## 2. Quy ước dữ liệu chung

| Nội dung | Quy ước |
|---|---|
| Encoding | JSON UTF-8; request có body dùng `Content-Type: application/json` |
| ID | UUID dạng chuỗi (`java.util.UUID`); mã hiển thị chuyến/đơn (`code`) là trường riêng |
| Tiền | JSON integer, Kotlin `Long`, PostgreSQL `BIGINT`, đơn vị VND nguyên; **cấm** `Float`/`Double` |
| Phí chưa biết | `null`, không biến thành `0` hoặc cho đồng ý tổng chưa hoàn chỉnh |
| Thời điểm | ISO-8601 UTC (ví dụ `2027-02-02T01:00:00Z`); Android hiển thị múi giờ `Asia/Ho_Chi_Minh` (24h) |
| Ngày lọc / chưa có giờ | `YYYY-MM-DD`; kế hoạch chưa biết ngày dùng `null`, không tự lấy hôm nay |
| Phiên bản | `expectedRowVersion` (Int > 0) cho đối tượng cập nhật (`PATCH /me`, v.v.); `quoteId`/`revisionId` cho nghiệp vụ sau |
| Quyền | Principal lấy từ JWT đã xác minh và kiểm tra quyền hiện hành **từ PostgreSQL trên mỗi request**; không tin `ownerId`, `role`, `operatorId` do client gửi |
| Trạng thái | Tách booking/chỗ, duyệt hành lý, tiền và gửi/đồng bộ mạng; enum theo DDL [schema.postgresql.sql](../database/schema.postgresql.sql) |
| Phân tách định danh | Room cục bộ dùng `ownerAuthSubject` (= `users.auth_subject`); `operation_requests.actor_id` & `audit_events.actor_id` dùng `users.id` (UUID) |

Không trả entity DB trực tiếp, `password_hash`, `locked_until` chi tiết nội bộ hay stacktrace cho Android. Mọi dữ liệu tài khoản/giá/chính sách demo là giả lập đồ án.

## 3. Lỗi dùng chung (Error Envelope)

```json
{
  "code": "VALIDATION_ERROR",
  "message": "Vui lòng kiểm tra thông tin đã nhập.",
  "fieldErrors": {
    "phone": "Số điện thoại phải gồm 10–11 chữ số."
  }
}
```

`fieldErrors` là `Map<String, String>`; khi không có lỗi theo trường trả `{}`. Android xử lý theo HTTP status + `code`, không so chuỗi `message` để điều khiển logic.

| HTTP | `code` | Android `AppError` / hành vi |
|---|---|---|
| 400 / 422 | `VALIDATION_ERROR` | `AppError.Validation` — hiển thị lỗi theo trường, giữ nguyên dữ liệu hợp lệ trên form (không giữ mật khẩu) |
| 401 | `UNAUTHORIZED` | `AppError.Unauthorized` — đăng nhập lại hoặc báo sai thông tin chung chung |
| 403 | `FORBIDDEN` | `AppError.Forbidden` — từ chối truy cập ngoài phạm vi quyền / tài khoản bị khóa / `REVOKED` |
| 404 | `NOT_FOUND` | `AppError.NotFound` — không tiết lộ đối tượng ngoài quyền hoặc chuyến `DRAFT` |
| 409 | `VERSION_CONFLICT` | `AppError.VersionConflict` — tải phiên bản mới trước khi cho sửa lại |
| 409 | `KEY_PAYLOAD_CONFLICT` | `AppError.VersionConflict` — không dùng lại `Idempotency-Key` cũ với payload khác |
| 409 | `EMAIL_ALREADY_EXISTS` | `AppError.BusinessRule` — báo email đã đăng ký, gợi ý đăng nhập |
| 409 | `INSUFFICIENT_CAPACITY`, `QUOTE_NOT_ACCEPTED`, `LUGGAGE_NOT_ACCEPTED` | `AppError.BusinessRule` — (Phase 2+) hiển thị bước cần xử lý |
| 429 | `RATE_LIMITED` | `AppError.BusinessRule` — tôn trọng `Retry-After` / thông báo thử lại sau |
| 500 / 503 | `SERVER_FAILURE` / `SERVICE_UNAVAILABLE` | `AppError.ServerFailure` — thông điệp chung không có exception |
| Không có HTTP response | — | `AppError.Connectivity` — với lệnh ghi đã gửi phải coi là `UNKNOWN` |

> **Tương thích `AppError.kt`:** Hiện `mapError(...)` đã ánh xạ chính xác các status/code trên (`409` ngoài `VERSION_CONFLICT`/`KEY_PAYLOAD_CONFLICT` và `429` đi vào `AppError.BusinessRule(message, code)`).

## 4. Phase 0 — Health Check

### `GET /health`
- **Auth:** Không cần Bearer token.
- **200 OK:** `{"status":"ok","database":"up"}`
- **503 Service Unavailable:** `ErrorResponse` với `code = "SERVICE_UNAVAILABLE"`. Không lộ JDBC URL, user DB, exception hay credential.

---

## 5. Phase 1 — Xác thực & Hồ sơ (`C01`, `C02`, `U01`, `U02`)

### 5.1. Quy ước JWT Access Token
- Thuật toán: **HMAC-SHA256 (`HS256`)** ký bằng `JWT_SECRET` (tối thiểu 32 byte).
- Claims chuẩn:
  - `iss`: `JWT_ISSUER` (mặc định `"veque"`).
  - `aud`: `JWT_AUDIENCE` (mặc định `"veque-android"`).
  - `sub`: `users.auth_subject` (bắt buộc non-blank).
  - `userId`: `users.id` (UUID dạng chuỗi, chỉ dùng tra cứu phụ).
  - `iat`: thời điểm phát hành.
  - `exp`: thời điểm hết hạn (đề xuất **12 giờ** ở môi trường dev/demo).
- **Cấm** đưa `password_hash`, `role` hoặc danh sách cờ quyền nhà xe tĩnh vào JWT để làm căn cứ phân quyền; Backend luôn đọc quyền hiện hành từ PostgreSQL trên mỗi request.
- Android chỉ giữ access token trong **RAM** (`SessionStore`). Request cần xác thực gửi header `Authorization: Bearer <accessToken>`; tuyệt đối không gửi token trong query string hoặc ghi vào log/Room.

### 5.2. `POST /auth/register` (`U01`)
- **Auth:** Public.
- **Request:**
  ```json
  {
    "email": "khachmoi@example.test",
    "password": "********",
    "displayName": "Nguyễn Thị Hương",
    "phone": "0912345678"
  }
  ```
- **Validation:**
  - `email`: trim + lowercase (`email_normalized`), đúng định dạng email, ≤ 254 ký tự.
  - `password`: 8–72 byte UTF-8 (khớp giới hạn BCrypt).
  - `displayName`: trim, 2–100 ký tự.
  - `phone`: trim, bỏ khoảng trắng/gạch, khớp `^0[0-9]{9,10}$` (10–11 chữ số bắt đầu bằng `0`).
  - **Chống nâng quyền (`BR07`):** nếu request JSON có chứa field lạ như `role`, `operatorId`, `isStaff`, `permissions`, server **bỏ qua hoàn toàn** (không báo đã nâng quyền) hoặc từ chối `400 VALIDATION_ERROR`; tài khoản tạo mới chỉ có bản ghi `users` + `auth_credentials`, **không** có dòng `operator_staff`.
- **Xử lý nguyên tử:** Trong 1 transaction PostgreSQL, chèn `users` (`id = UUID.randomUUID()`, `auth_subject = id.toString()`, `status = 'ACTIVE'`, `row_version = 1`) và `auth_credentials` (`password_hash = BCrypt(cost = 12)`).
- **201 Created:**
  ```json
  {
    "userId": "c1f8a2b0-0000-4000-8000-000000000001",
    "authSubject": "c1f8a2b0-0000-4000-8000-000000000001",
    "email": "khachmoi@example.test",
    "displayName": "Nguyễn Thị Hương",
    "phone": "0912345678"
  }
  ```
- **Lỗi:** `422 VALIDATION_ERROR` (kèm `fieldErrors`), `409 EMAIL_ALREADY_EXISTS` (khi bắt PostgreSQL SQLSTATE `23505`).

### 5.3. `POST /auth/login` (`C01`)
- **Auth:** Public. **Bắt buộc** bọc `rateLimit(RateLimitName("login"))` (5 req/phút/IP).
- **Request:**
  ```json
  {
    "email": "staff1@example.test",
    "password": "********"
  }
  ```
- **Xử lý chống dò tài khoản & brute-force:**
  - Chuẩn hóa email `trim().lowercase()`.
  - Nếu `auth_credentials.locked_until > NOW()` → trả `429 RATE_LIMITED` (không lộ mật khẩu đúng hay sai).
  - Nếu `auth_credentials.status != 'ACTIVE'` hoặc `users.status != 'ACTIVE'` → trả `403 FORBIDDEN` (*"Tài khoản hiện không thể truy cập."*).
  - Nếu email không tồn tại hoặc sai mật khẩu → tăng `failed_attempts` (nếu email tồn tại; đạt **5 lần** liên tiếp đặt `locked_until = NOW() + interval '5 minutes'`), trả lỗi chung **`401 UNAUTHORIZED`** (*"Email hoặc mật khẩu không đúng."*).
  - Nếu hợp lệ → reset `failed_attempts = 0, locked_until = NULL`, phát JWT access token và trả kèm snapshot `user` giống `GET /me`.
- **200 OK:**
  ```json
  {
    "accessToken": "<jwt>",
    "tokenType": "Bearer",
    "expiresAt": "2026-12-20T03:00:00Z",
    "user": {
      "userId": "10000000-0000-0000-0000-000000000003",
      "authSubject": "demo-staff-1",
      "email": "staff1@example.test",
      "displayName": "Nhân viên A",
      "phone": "0000000003",
      "rowVersion": 1,
      "staffAssignments": [
        {
          "staffId": "21000000-0000-0000-0000-000000000001",
          "operatorId": "20000000-0000-0000-0000-000000000001",
          "operatorName": "Nhà xe A",
          "scope": "ALL_TRIPS",
          "assignedTripIds": [],
          "permissions": {
            "canManageTrips": true,
            "canReview": true,
            "canConfirmSeats": true,
            "canReceiveMoney": true,
            "canRefund": true,
            "canProcessChanges": true,
            "canUpdateTrip": true
          }
        }
      ]
    }
  }
  ```

### 5.4. `POST /auth/logout` (`C02`)
- **Auth:** Optional JWT (không chặn nếu client gửi token hết hạn khi đăng xuất).
- **204 No Content** (không body).
- **Quy ước Phase 1 (`SD03`):** Phase 1 dùng stateless JWT ngắn hạn; backend chưa lưu token blacklist (sẽ bổ sung nếu cần thu hồi tức thời trước hạn `exp`). Trên Android, `LogoutUseCase` **luôn** xóa token RAM, tăng `sessionGeneration`, gọi `clearPrivateCache(owner)` và giữ nguyên `local_drafts` + `pending_operations` cô lập theo `ownerAuthSubject` kể cả khi offline.

### 5.5. `GET /me` (`C01`, `U02`)
- **Auth:** Bắt buộc JWT (`Authorization: Bearer <token>`).
- **Hành vi:** Tra cứu `users` theo `sub = auth_subject` (`status = 'ACTIVE'`; nếu không `ACTIVE` trả `403 FORBIDDEN`). Đồng thời đọc `operator_staff` join `operators` với cả hai `status = 'ACTIVE'` và danh sách `trip_staff.trip_id` khi `scope = 'ASSIGNED_TRIPS'`.
- **200 OK:** Đối tượng `UserProfileDto` (đúng cấu trúc field `user` ở mục 5.3). Tài khoản khách thuần trả `"staffAssignments": []`.
- **Lưu ý 7 cờ quyền khớp nguyên bản DDL `operator_staff`:**
  - `canManageTrips` ↔ `can_manage_trips`
  - `canReview` ↔ `can_review`
  - `canConfirmSeats` ↔ `can_confirm_seats`
  - `canReceiveMoney` ↔ `can_receive_money`
  - `canRefund` ↔ `can_refund`
  - `canProcessChanges` ↔ `can_process_changes`
  - `canUpdateTrip` ↔ `can_update_trip`

### 5.6. `PATCH /me` (`U02`)
- **Auth:** Bắt buộc JWT.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Request:**
  ```json
  {
    "displayName": "Nguyễn Thị Hương",
    "phone": "0987654321",
    "expectedRowVersion": 1
  }
  ```
- **Validation:** `displayName` (2–100 ký tự), `phone` (`^0[0-9]{9,10}$`), `expectedRowVersion > 0`.
- **Xử lý nguyên tử (`OperationService`):**
  - `actor_id = users.id`, `operation_type = "UPDATE_PROFILE"`, `client_key = Idempotency-Key`.
  - Cập nhật `users` với điều kiện `id = ? AND row_version = ?`; nếu 0 dòng bị ảnh hưởng → ném `ApiException("VERSION_CONFLICT", ..., 409)` (rollback toàn transaction, không lưu operation).
  - Tăng `row_version = row_version + 1`, cập nhật `updated_at = CURRENT_TIMESTAMP`.
  - Ghi `audit_events` (`action = "UPDATE_PROFILE"`, `entity_type = "users"`, `before_data`/`after_data` chỉ gồm `displayName`, `phone`, `rowVersion`).
  - **Không** sửa ngầm `contact_name`/`contact_phone` trong `booking_revisions` cũ.
- **200 OK:** `UserProfileDto` mới nhất (với `rowVersion` đã tăng).
- **Lỗi:** `400/422 VALIDATION_ERROR`, `401 UNAUTHORIZED`, `403 FORBIDDEN`, `409 VERSION_CONFLICT`, `409 KEY_PAYLOAD_CONFLICT`.

---

## 6. Phase 1 — Địa phương & Tìm/Xem chuyến công bố (`U07`)

### 6.1. `GET /locations`
- **Auth:** Public.
- **Hành vi:** Chỉ trả các dòng `locations` có `status = 'ACTIVE'`, sắp theo `name ASC`.
- **200 OK:**
  ```json
  {
    "fetchedAt": "2026-12-20T03:00:00Z",
    "items": [
      {
        "id": "30000000-0000-0000-0000-000000000002",
        "code": "DEMO-DESTINATION",
        "name": "Nghệ An",
        "parentId": null
      },
      {
        "id": "30000000-0000-0000-0000-000000000001",
        "code": "DEMO-ORIGIN",
        "name": "TP Hồ Chí Minh",
        "parentId": null
      }
    ]
  }
  ```

### 6.2. `GET /trips?originId={uuid}&destinationId={uuid}&date={YYYY-MM-DD}`
- **Auth:** Public (không cần đăng nhập theo `AND01`).
- **Validation:**
  - `originId`, `destinationId`: bắt buộc, UUID hợp lệ, `originId != destinationId`.
  - `date`: bắt buộc, `YYYY-MM-DD`, phải `>= LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))` (sai hoặc ngày đã qua trả `422 VALIDATION_ERROR` kèm `fieldErrors`).
- **Quy tắc truy vấn:**
  - Đổi `date` theo múi giờ `+07:00` sang khoảng `[startUtc, endUtc)` để lọc `trips.departure_at >= startUtc AND trips.departure_at < endUtc`.
  - Chỉ trả chuyến thỏa: `trips.status = 'OPEN'`, `trips.current_policy_id IS NOT NULL`, `operators.status = 'ACTIVE'`.
  - `availableSeats = GREATEST(trips.sellable_capacity - COALESCE(SUM(seat_allocations.seat_count WHERE status IN ('ACTIVE', 'CONSUMED')), 0), 0)`.
  - Không có chuyến khớp trả `200` với `"items": []` (không tự ý đổi ngày).
- **200 OK:**
  ```json
  {
    "fetchedAt": "2026-12-20T03:00:00Z",
    "items": [
      {
        "tripId": "50000000-0000-0000-0000-000000000003",
        "code": "DEMO-TRIP-3",
        "operatorId": "20000000-0000-0000-0000-000000000001",
        "operatorName": "Nhà xe A",
        "originId": "30000000-0000-0000-0000-000000000001",
        "originName": "TP Hồ Chí Minh",
        "destinationId": "30000000-0000-0000-0000-000000000002",
        "destinationName": "Nghệ An",
        "departureAt": "2027-02-04T01:00:00Z",
        "arrivalEstimateAt": null,
        "baseFareVnd": 100000,
        "fareNote": "Giá cơ sở, chưa gồm phụ phí và hành lý",
        "sellableCapacity": 2,
        "availableSeats": 1,
        "allowCashOnBoard": true,
        "allowBankTransfer": true,
        "prepayRequired": false,
        "status": "OPEN",
        "rowVersion": 1
      }
    ]
  }
  ```

### 6.3. `GET /trips/{tripId}`
- **Auth:** Public.
- **Quy tắc:** Chỉ trả chuyến `status = 'OPEN'`, `current_policy_id IS NOT NULL`, `operators.status = 'ACTIVE'`. Nếu không tồn tại hoặc đang `DRAFT`/`CLOSED`/`CANCELLED` → `404 NOT_FOUND`.
- **Tuyệt đối không lộ:** danh sách khách đặt, số đơn chờ duyệt hay bất kỳ dữ liệu `bookings`/`users` nào khác.
- **200 OK:**
  ```json
  {
    "tripId": "50000000-0000-0000-0000-000000000003",
    "code": "DEMO-TRIP-3",
    "operator": {
      "id": "20000000-0000-0000-0000-000000000001",
      "name": "Nhà xe A",
      "contactPhone": "0000000011"
    },
    "originName": "TP Hồ Chí Minh",
    "destinationName": "Nghệ An",
    "departureAt": "2027-02-04T01:00:00Z",
    "arrivalEstimateAt": null,
    "baseFareVnd": 100000,
    "fareNote": "Giá cơ sở, chưa gồm phụ phí và hành lý",
    "sellableCapacity": 2,
    "availableSeats": 1,
    "status": "OPEN",
    "rowVersion": 1,
    "stops": [
      {
        "id": "52000000-0000-0000-0000-000000000003",
        "sequenceNo": 1,
        "name": "Điểm đón demo",
        "addressText": "Địa chỉ đón giả lập",
        "canPickup": true,
        "canDropoff": false,
        "plannedAt": null
      },
      {
        "id": "53000000-0000-0000-0000-000000000003",
        "sequenceNo": 2,
        "name": "Điểm trả demo",
        "addressText": "Địa chỉ trả giả lập",
        "canPickup": false,
        "canDropoff": true,
        "plannedAt": null
      }
    ],
    "policy": {
      "id": "51000000-0000-0000-0000-000000000003",
      "versionNo": 1,
      "childRules": "DEMO: mỗi hành khách dùng một chỗ",
      "luggageRules": "DEMO: dữ liệu mẫu không có hành lý",
      "changeCancelRules": "DEMO: cần nhân viên xem xét",
      "allowCashOnBoard": true,
      "allowBankTransfer": true,
      "prepayRequired": false,
      "payeeSnapshot": { "demo": true },
      "publishedAt": "2026-12-18T16:17:23Z"
    },
    "fetchedAt": "2026-12-20T03:00:00Z"
  }
  ```

---

## 7. Phase 1 — Chuyến phía Nhà xe (phần đọc của `N01`)

> **Quy tắc RBAC bắt buộc (`BR07`, `AT08`):** Không nhận `operatorId` để mở rộng phạm vi quyền. Luôn kiểm tra `users.status = 'ACTIVE'`, `operator_staff.status = 'ACTIVE'`, `operators.status = 'ACTIVE'` trực tiếp trong DB trên từng request.

### 7.1. `GET /staff/trips?status={optional}`
- **Auth:** Bắt buộc JWT + ít nhất một dòng `operator_staff` đang `ACTIVE` (nếu là khách thuần hoặc đã bị `REVOKED` → `403 FORBIDDEN`).
- **Query param tùy chọn:** `status` ∈ `DRAFT | OPEN | CLOSED | DEPARTED | COMPLETED | CANCELLED` (giá trị khác → `422 VALIDATION_ERROR`).
- **Phạm vi dữ liệu:**
  - Nếu `scope = 'ALL_TRIPS'`: mọi chuyến có `trips.operator_id = operator_staff.operator_id`.
  - Nếu `scope = 'ASSIGNED_TRIPS'`: chỉ các chuyến có dòng khớp trong `trip_staff(operator_id, staff_id, trip_id)`.
- **200 OK:**
  ```json
  {
    "fetchedAt": "2026-12-20T03:00:00Z",
    "items": [
      {
        "tripId": "50000000-0000-0000-0000-000000000003",
        "code": "DEMO-TRIP-3",
        "operatorId": "20000000-0000-0000-0000-000000000001",
        "operatorName": "Nhà xe A",
        "originName": "TP Hồ Chí Minh",
        "destinationName": "Nghệ An",
        "departureAt": "2027-02-04T01:00:00Z",
        "arrivalEstimateAt": null,
        "baseFareVnd": 100000,
        "sellableCapacity": 2,
        "confirmedSeats": 1,
        "availableSeats": 1,
        "status": "OPEN",
        "rowVersion": 1,
        "accessScope": "ALL_TRIPS"
      }
    ]
  }
  ```

### 7.2. `GET /staff/trips/{tripId}`
- **Auth:** Bắt buộc JWT + nhân viên `ACTIVE` có quyền xem đúng `tripId` (`ALL_TRIPS` cùng `operator_id` hoặc tồn tại dòng `trip_staff`).
- **Lỗi:**
  - Không phải nhân viên `ACTIVE` nào → `403 FORBIDDEN`.
  - Là nhân viên nhưng `tripId` thuộc nhà xe khác hoặc chưa được phân công (`ASSIGNED_TRIPS`) → `403 FORBIDDEN`.
  - `tripId` sai định dạng UUID → `422 VALIDATION_ERROR`.
  - `tripId` không tồn tại (chỉ trả sau khi đã qua kiểm tra staff active) → `404 NOT_FOUND`.
- **200 OK:** Cùng cấu trúc `stops` và `policy` như `GET /trips/{tripId}` (cho phép `policy = null` nếu chuyến `DRAFT` chưa công bố), bổ sung `confirmedSeats` và `myPermissions` (7 cờ quyền của chính nhân viên tại nhà xe sở hữu chuyến này).

---

## 8. Hợp đồng điều hướng Android giữa Dev A và Dev B (tránh merge conflict)

- **Dev B** tạo `android/app/src/main/java/com/veque/android/feature/staff_trips/StaffNavGraph.kt` và chỉ export:
  ```kotlin
  const val STAFF_GRAPH_ROUTE = "staff"
  const val STAFF_TRIPS_ROUTE = "staff/trips"

  fun NavGraphBuilder.staffNavGraph(
      navController: NavHostController,
      onSwitchToCustomerMode: () -> Unit,
      onOpenAccount: () -> Unit,
  )
  ```
- **Dev A** giữ quyền sửa `AppNavHost.kt`, gắn `staffNavGraph(...)` đúng 1 chỗ, và cung cấp các route phía khách:
  - `trips/search` (mặc định, mở công khai)
  - `trips/list?originId=...&destinationId=...&date=...`
  - `trips/{tripId}`
  - `auth/login?redirect={encodedRoute}`
  - `auth/register`
  - `account/profile`
  - `planning` (placeholder Phase 4)
  - `my-bookings` (placeholder Phase 2–3)

---

## 9. Phiên đăng nhập, Idempotency & Quy tắc bảo mật kế thừa từ Phase 0

1. Request cần xác thực dùng `Authorization: Bearer <accessToken>`; client không tự retry lệnh ghi (`POST`/`PATCH`) khi timeout.
2. `SessionStore` tăng `generation` khi login/logout; mọi request async giữ `SessionStamp` lúc bắt đầu và loại bỏ phản hồi của generation cũ.
3. Offline cache công bố (`GET /locations`, `GET /trips*`) lưu vào Room `local_cache` với `ownerAuthSubject = "PUBLIC"`, kèm `fetchedAt` để hiển thị banner dữ liệu cũ (`SD07 E3`).
4. Lệnh ghi `PATCH /me` dùng `Idempotency-Key` (UUID tạo và lưu trước gửi): cùng `(actor_id, operation_type, client_key)` + cùng payload trả lại kết quả cũ; payload khác trả `409 KEY_PAYLOAD_CONFLICT`.
5. `CallLogging` chỉ ghi HTTP status; không log URI/query/header/body/mật khẩu/JWT. `RateLimit` đăng ký tên `"login"` và `"group-invite"` phải được bọc trực tiếp vào route tương ứng.
6. CORS chỉ cho phép origin cấu hình tường minh; không dùng wildcard kèm credential.

File request kiểm thử:
- Phase 0: [phase0.http](postman_or_http/phase0.http)
- Phase 1: [phase1.http](postman_or_http/phase1.http)
