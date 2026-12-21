# API Contract — Về Quê · Phase 0, Phase 1 & Phase 2

Cập nhật: 21/12/2026. Áp dụng cho Android (`Kotlin/Compose`) và Backend (`Kotlin/Ktor`) theo [IMPLEMENTATION_PLAN_2_MEMBERS.md](../plan/IMPLEMENTATION_PLAN_2_MEMBERS.md), [PHASE_1_PLAN.md](../plan/PHASE_1_PLAN.md) và [PHASE_2_PLAN.md](../plan/PHASE_2_PLAN.md).

## 1. Trạng thái triển khai

| Phase | Endpoint | Trạng thái |
|---|---|---|
| Phase 0 | `GET /health` | **Đã triển khai & kiểm chứng** |
| Phase 1 | `POST /auth/register`, `POST /auth/login`, `POST /auth/logout`, `GET /me`, `PATCH /me`, `GET /locations`, `GET /trips`, `GET /trips/{tripId}`, `GET /staff/trips`, `GET /staff/trips/{tripId}` | **Đã triển khai & kiểm chứng** |
| Phase 2 | `GET /operations/{type}/{key}`, `POST /bookings`, `PUT /bookings/{bookingId}/revisions`, `GET /bookings`, `GET /bookings/{bookingId}`, `POST /bookings/{bookingId}/quote-response`, `GET /staff/bookings`, `GET /staff/bookings/{bookingId}`, `POST /staff/bookings/{bookingId}/reviews`, `POST /staff/bookings/{bookingId}/quotes` | **Đã triển khai & kiểm chứng Backend (Chặng 2.1 — 20/20 PASS)** |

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
| 409 | `INSUFFICIENT_CAPACITY`, `QUOTE_NOT_ACCEPTED`, `LUGGAGE_NOT_ACCEPTED`, `BOOKING_NOT_EDITABLE`, `REVIEW_REQUIRED`, `QUOTE_INCOMPLETE`, `QUOTE_NOT_OFFERED`, `TRIP_NOT_OPEN` | `AppError.BusinessRule` — hiển thị rõ lý do và bước cần xử lý (Phase 2+) |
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
- Phase 2: [phase2.http](postman_or_http/phase2.http)

---

## 10. Phase 2 — Tra cứu thao tác phục hồi mạng (`SD08`, `FR07`)

> **Bắt buộc đối chiếu DDL:** Mọi bảng/enum bên dưới khớp nguyên bản [schema.postgresql.sql](../database/schema.postgresql.sql):
> - `bookings.status` ∈ `DRAFT | PENDING_REVIEW | NEEDS_EDIT | WAITING_CUSTOMER | WAITING_CONFIRMATION | CONFIRMED | REJECTED | CANCELLED | COMPLETED` *(không dùng `SUBMITTED`)*
> - `booking_reviews.decision` ∈ `ACCEPTED | NEEDS_EDIT | REJECTED`
> - `luggage_decisions.decision` ∈ `ACCEPTED | PARTIAL | REJECTED`
> - `quotes.status` ∈ `DRAFT | OFFERED | SUPERSEDED | WITHDRAWN`
> - `quote_lines.kind` ∈ `FARE | SURCHARGE | LUGGAGE` *(không dùng `LUGGAGE_FEE`)*
> - Cờ quyền nhân viên dùng `can_review` (trong 7 cờ thật của `operator_staff`) cho cả `N03` lẫn `N04`.
> - Không có endpoint nào trong Phase 2 ghi `seat_allocations` hoặc đặt `bookings.status = 'CONFIRMED'`.

### 10.1. `GET /operations/{type}/{key}`
- **Auth:** Bắt buộc JWT. Chỉ tra cứu dòng `operation_requests` có `actor_id = currentUser.id` (tuyệt đối không lộ thao tác của actor khác).
- **Path params:**
  - `type`: khớp `^[A-Z][A-Z0-9_]{0,79}$` (ví dụ `CREATE_BOOKING`, `UPDATE_BOOKING_REVISION`, `RESPOND_QUOTE`, `REVIEW_BOOKING`, `CREATE_QUOTE`).
  - `key`: UUID hợp lệ (`client_key`).
- **200 OK (chưa thấy):**
  ```json
  {
    "found": false,
    "operationType": "CREATE_BOOKING",
    "clientKey": "a0f8c1d2-0000-4000-8000-000000000001",
    "status": "NOT_FOUND",
    "resultPayload": null,
    "completedAt": null
  }
  ```
- **200 OK (đã xử lý / đang xử lý):**
  ```json
  {
    "found": true,
    "operationType": "CREATE_BOOKING",
    "clientKey": "a0f8c1d2-0000-4000-8000-000000000001",
    "status": "SUCCEEDED",
    "resultPayload": { "bookingId": "...", "code": "VQ-20270202-XXXXXX", "status": "PENDING_REVIEW" },
    "completedAt": "2026-12-21T04:00:00Z"
  }
  ```
- **Giá trị `status`:** `NOT_FOUND | PROCESSING | SUCCEEDED | FAILED`.
- **Lỗi:** `422 VALIDATION_ERROR` (sai format `type` hoặc `key`), `401 UNAUTHORIZED`, `403 FORBIDDEN`.

### 10.2. Trạng thái gửi/đồng bộ mạng trên Android (`SendState`)
Tách riêng hoàn toàn khỏi `bookings.status`, `luggageStatus` và `moneySummary`:
- `NOT_SENT` — nháp cục bộ hoặc chưa gửi HTTP
- `SENDING` — đang gửi (đã lưu `pending_operations` vào Room trước HTTP)
- `UNKNOWN` — timeout / mất mạng sau khi gửi (phải giữ nguyên `clientKey` và gọi `GET /operations/{type}/{key}` để đối soát)
- `SYNCED` — máy chủ đã xác nhận (`2xx` hoặc đối soát `SUCCEEDED`)
- `FAILED` — máy chủ từ chối nghiệp vụ/validation (`4xx`), cho phép sửa và gửi key mới

---

## 11. Phase 2 — Đặt chỗ & Phản hồi báo giá phía Hành khách (`U08`, `U09`, `U10`, `R03`)

### 11.1. Bảng chuyển trạng thái `bookings.status` trong Phase 2

| Trạng thái hiện tại | Hành động | Điều kiện chính | Trạng thái mới |
|---|---|---|---|
| *(mới)* | Khách `POST /bookings` | Chuyến `OPEN`, `current_policy_id != null`, `pickup.seq < dropoff.seq`, ≥ 1 hành khách, `seatCount > 0` | `PENDING_REVIEW` |
| `PENDING_REVIEW`, `NEEDS_EDIT`, `WAITING_CUSTOMER`, `WAITING_CONFIRMATION` | Khách `PUT /bookings/{id}/revisions` | Chủ đơn + `expectedRowVersion` + chuyến còn `OPEN`; quote cũ → `SUPERSEDED` | `PENDING_REVIEW` |
| `PENDING_REVIEW`, `NEEDS_EDIT`, `WAITING_CUSTOMER` | Nhà xe `POST /staff/bookings/{id}/reviews` | `can_review` + đúng scope + `expectedRevisionId` + `expectedRowVersion` + đủ quyết định hành lý | `ACCEPTED` → `PENDING_REVIEW`; `NEEDS_EDIT` → `NEEDS_EDIT`; `REJECTED` → `REJECTED` |
| `PENDING_REVIEW`, `WAITING_CUSTOMER`, `WAITING_CONFIRMATION` | Nhà xe `POST /staff/bookings/{id}/quotes` | `can_review` + có review `ACCEPTED` cho `current_revision_id` + `expectedRevisionId` + `expectedRowVersion` | `DRAFT` → giữ nguyên; `OFFERED` → `WAITING_CUSTOMER` (quote cũ → `SUPERSEDED`) |
| `WAITING_CUSTOMER` | Khách `POST /bookings/{id}/quote-response` (`ACCEPT`) | Chủ đơn + `quoteId == current_quote_id` + `quote.status == OFFERED` + không còn dòng `null` + `expectedRowVersion` | `WAITING_CONFIRMATION` |
| `WAITING_CUSTOMER` | Khách `POST /bookings/{id}/quote-response` (`REQUEST_EDIT`) | Chủ đơn + `quoteId == current_quote_id` + `note` không rỗng + `expectedRowVersion` | `PENDING_REVIEW` |

### 11.2. `POST /bookings` (`U08`, `U09`)
- **Auth:** Bắt buộc JWT.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `CREATE_BOOKING`.
- **Request:**
  ```json
  {
    "tripId": "50000000-0000-0000-0000-000000000001",
    "expectedPolicyId": "51000000-0000-0000-0000-000000000001",
    "pickupStopId": "52000000-0000-0000-0000-000000000001",
    "dropoffStopId": "53000000-0000-0000-0000-000000000001",
    "contactName": "Nguyễn Thị Hương",
    "contactPhone": "0912345678",
    "seatCount": 2,
    "passengers": [
      { "displayName": "Nguyễn Thị Hương", "ageBand": "ADULT", "isBooker": true },
      { "displayName": "Bé Minh", "ageBand": "CHILD_UNDER_6", "isBooker": false },
      { "displayName": "Bé An", "ageBand": "CHILD_6_11", "isBooker": false }
    ],
    "luggageItems": [
      { "pieceCount": 2, "description": "Vali quần áo ~20kg" },
      { "pieceCount": 1, "description": "Thùng quà Tết (bánh kẹo)" }
    ]
  }
  ```
- **Validation:**
  - Chuyến tồn tại, `operators.status = 'ACTIVE'`, `trips.status = 'OPEN'`, `current_policy_id != null` (nếu không → `409 TRIP_NOT_OPEN`).
  - `expectedPolicyId` (tùy chọn): nếu gửi và khác `trips.current_policy_id` → `409 VERSION_CONFLICT`.
  - `pickupStopId` (`can_pickup = true`) và `dropoffStopId` (`can_dropoff = true`) thuộc cùng `tripId`, `pickupStopId != dropoffStopId`, `pickup.sequence_no < dropoff.sequence_no`.
  - `contactName` (2–100 ký tự), `contactPhone` (`^0[0-9]{9,10}$`), `seatCount > 0`.
  - `passengers`: tối thiểu 1 người; `displayName` không rỗng (2–100 ký tự); `ageBand` tùy chọn (`ADULT | CHILD_UNDER_6 | CHILD_6_11 | SENIOR | null`).
  - `luggageItems`: cho phép `[]` (`U09-A2`); mỗi phần tử có `pieceCount > 0` và `description` (2–200 ký tự).
- **Xử lý nguyên tử:** Ghi `bookings` (`code = VQ-YYYYMMDD-XXXXXX`, `status = 'PENDING_REVIEW'`, `row_version = 1`), `booking_revisions` (`revision_no = 1`, `policy_id`, `stop_snapshot`), `passengers`, `luggage_items`, cập nhật `current_revision_id`, ghi `audit_events`. **Không giảm sức chứa.**
- **201 Created:** `BookingDetailDto` (cấu trúc mục 11.4).
- **Lỗi:** `422 VALIDATION_ERROR`, `404 NOT_FOUND`, `409 TRIP_NOT_OPEN`, `409 VERSION_CONFLICT`, `409 KEY_PAYLOAD_CONFLICT`.

### 11.3. `PUT /bookings/{bookingId}/revisions` (`R03` — sửa yêu cầu trước xác nhận)
- **Auth:** Bắt buộc JWT + chủ sở hữu (`owner_id == currentUser.id`, sai → `404 NOT_FOUND`).
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `UPDATE_BOOKING_REVISION`.
- **Request:**
  ```json
  {
    "expectedRowVersion": 1,
    "expectedPolicyId": "51000000-0000-0000-0000-000000000001",
    "pickupStopId": "52000000-0000-0000-0000-000000000001",
    "dropoffStopId": "53000000-0000-0000-0000-000000000001",
    "contactName": "Nguyễn Thị Hương",
    "contactPhone": "0912345678",
    "seatCount": 2,
    "passengers": [ ... ],
    "luggageItems": [ ... ]
  }
  ```
- **Xử lý nguyên tử:**
  - Khóa `bookings FOR UPDATE`; kiểm tra `row_version == expectedRowVersion` (lệch → `409 VERSION_CONFLICT`).
  - Chỉ cho phép khi `status` ∈ `PENDING_REVIEW | NEEDS_EDIT | WAITING_CUSTOMER | WAITING_CONFIRMATION`; nếu `CONFIRMED`/`CANCELLED`/`REJECTED`/`COMPLETED` → `409 BOOKING_NOT_EDITABLE`.
  - Kiểm tra chuyến vẫn `OPEN` (nếu không → `409 TRIP_NOT_OPEN`).
  - Chèn `booking_revisions` mới (`revision_no = MAX + 1`), `passengers`, `luggage_items`; đánh dấu các `quotes` đang `OFFERED` thành `SUPERSEDED` *(giữ nguyên `DRAFT` nội bộ có giá `NULL` để tuân thủ `CHECK` constraint DB và vẫn ẩn khỏi khách)*; cập nhật `current_revision_id`, `current_quote_id = NULL`, `status = 'PENDING_REVIEW'`, `row_version + 1`; ghi `audit_events`.
- **200 OK:** `BookingDetailDto`.

### 11.4. `GET /bookings?bucket=&status=` và `GET /bookings/{bookingId}` (`U12` giai đoạn 1)
- **Auth:** Bắt buộc JWT. Chỉ trả đơn của `owner_id == currentUser.id` (chi tiết đơn người khác → `404 NOT_FOUND`).
- **Query params (`GET /bookings`):**
  - `bucket` (tùy chọn): `ACTIVE` (`PENDING_REVIEW`, `NEEDS_EDIT`, `WAITING_CUSTOMER`, `WAITING_CONFIRMATION`) | `CONFIRMED` (`CONFIRMED`) | `HISTORY` (`REJECTED`, `CANCELLED`, `COMPLETED`).
  - `status` (tùy chọn): một trong 9 giá trị `bookings.status`.
- **4 trạng thái tách biệt trong `BookingSummaryDto` / `BookingDetailDto`:**
  - `status`: trạng thái yêu cầu/chỗ (`bookings.status`)
  - `luggageStatus`: tổng hợp từ `booking_reviews`/`luggage_decisions` của `current_revision_id` (`PENDING | ACCEPTED | PARTIAL | NEEDS_EDIT | REJECTED | NO_LUGGAGE`)
  - `quoteStatus`: `NONE | DRAFT_INTERNAL | OFFERED | ACCEPTED | REQUESTED_EDIT | SUPERSEDED | WITHDRAWN` *(khách không thấy báo giá `DRAFT` nội bộ chưa phát hành)*
  - `moneySummary`: `{ dueVnd, netFundsVnd, remainingVnd, excessVnd }` đọc từ `v_booking_money` (`Long` VND nguyên).
- **200 OK (`GET /bookings/{bookingId}`):**
  ```json
  {
    "bookingId": "...",
    "code": "VQ-20270202-A1B2C3",
    "status": "WAITING_CUSTOMER",
    "luggageStatus": "PARTIAL",
    "quoteStatus": "OFFERED",
    "confirmationCode": null,
    "rowVersion": 4,
    "trip": {
      "tripId": "50000000-0000-0000-0000-000000000001",
      "code": "DEMO-TRIP-1",
      "operatorName": "Nhà xe A",
      "operatorPhone": "0000000011",
      "originName": "TP Hồ Chí Minh",
      "destinationName": "Nghệ An",
      "departureAt": "2027-02-02T01:00:00Z",
      "arrivalEstimateAt": null,
      "tripStatus": "OPEN",
      "policyId": "51000000-0000-0000-0000-000000000001",
      "childRules": "DEMO: mỗi hành khách dùng một chỗ",
      "luggageRules": "DEMO: dữ liệu mẫu không có hành lý",
      "changeCancelRules": "DEMO: cần nhân viên xem xét"
    },
    "currentRevision": {
      "revisionId": "...",
      "revisionNo": 1,
      "policyId": "51000000-0000-0000-0000-000000000001",
      "pickupStop": { "id": "...", "sequenceNo": 1, "name": "Điểm đón demo", "addressText": "Địa chỉ đón giả lập", "canPickup": true, "canDropoff": false, "plannedAt": null },
      "dropoffStop": { "id": "...", "sequenceNo": 2, "name": "Điểm trả demo", "addressText": "Địa chỉ trả giả lập", "canPickup": false, "canDropoff": true, "plannedAt": null },
      "contactName": "Nguyễn Thị Hương",
      "contactPhone": "0912345678",
      "seatCount": 2,
      "passengers": [ ... ],
      "luggageItems": [ ... ],
      "submittedAt": "2026-12-21T04:00:00Z"
    },
    "latestReview": {
      "reviewId": "...",
      "reviewNo": 1,
      "revisionId": "...",
      "decision": "ACCEPTED",
      "reason": "Nhận 2/3 kiện hành lý",
      "luggageDecisions": [
        { "luggageItemId": "...", "acceptedPieces": 2, "decision": "ACCEPTED", "note": null },
        { "luggageItemId": "...", "acceptedPieces": 0, "decision": "REJECTED", "note": "Thùng quá cồng kềnh" }
      ],
      "createdAt": "2026-12-21T04:10:00Z"
    },
    "currentQuote": {
      "quoteId": "...",
      "revisionId": "...",
      "reviewId": "...",
      "versionNo": 1,
      "status": "OFFERED",
      "totalVnd": 280000,
      "prepayVnd": 100000,
      "termsSnapshot": { "paymentMethods": ["BANK_TRANSFER", "CASH"] },
      "lines": [
        { "lineNo": 1, "kind": "FARE", "description": "Tiền vé 2 chỗ", "amountVnd": 200000 },
        { "lineNo": 2, "kind": "SURCHARGE", "description": "Phụ thu cao điểm Tết (demo)", "amountVnd": 50000 },
        { "lineNo": 3, "kind": "LUGGAGE", "description": "Phí hành lý (demo)", "amountVnd": 30000 }
      ],
      "acceptedAt": null,
      "offeredAt": "2026-12-21T04:12:00Z"
    },
    "quoteHistory": [ ... ],
    "moneySummary": { "dueVnd": 0, "netFundsVnd": 0, "remainingVnd": 0, "excessVnd": 0 },
    "nextStepText": "Xem kỹ báo giá và bấm Đồng ý hoặc Yêu cầu điều chỉnh.",
    "fetchedAt": "2026-12-21T04:15:00Z"
  }
  ```

### 11.5. `POST /bookings/{bookingId}/quote-response` (`U10`)
- **Auth:** Bắt buộc JWT + chủ sở hữu (`404` nếu không phải chủ đơn).
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `RESPOND_QUOTE`.
- **Request:**
  ```json
  {
    "quoteId": "...",
    "expectedRowVersion": 4,
    "action": "ACCEPT",
    "note": null
  }
  ```
- **Validation & xử lý nguyên tử:**
  - `action` ∈ `ACCEPT | REQUEST_EDIT`; nếu `REQUEST_EDIT` thì `note` bắt buộc (2–500 ký tự).
  - Khóa `bookings FOR UPDATE`; kiểm tra `row_version == expectedRowVersion`, `status == 'WAITING_CUSTOMER'`, `current_quote_id == req.quoteId` (lệch → `409 VERSION_CONFLICT`).
  - Kiểm tra `quotes.status == 'OFFERED'`, `total_vnd != null`, `prepay_vnd != null` và không tồn tại `quote_lines.amount_vnd IS NULL` (nếu còn `null` → `409 QUOTE_INCOMPLETE`, không `OFFERED` → `409 QUOTE_NOT_OFFERED`).
  - Nhánh `ACCEPT`: chèn `quote_acceptances`; nếu đơn chưa có `charge_entries(kind='INITIAL_QUOTE')` thì chèn `INITIAL_QUOTE` (`delta_vnd = total_vnd`), ngược lại tính `diff = total_vnd - currentDueVnd` và chèn `QUOTE_ADJUSTMENT` (khi `diff != 0`). Cập nhật `status = 'WAITING_CONFIRMATION'`, `row_version + 1`, ghi `audit_events`. **Không tạo `seat_allocations`.**
  - Nhánh `REQUEST_EDIT`: giữ nguyên `current_quote_id` để lưu vết lịch sử (hoặc chờ báo giá v+1 thay thế), cập nhật `status = 'PENDING_REVIEW'`, `row_version + 1`, ghi `audit_events` kèm `note`.
- **200 OK:** `BookingDetailDto`.

---

## 12. Phase 2 — Duyệt yêu cầu & Báo giá phía Nhà xe (`N02`, `N03`, `N04`)

> **RBAC bắt buộc:** Kiểm tra trực tiếp DB qua `AuthorizationPolicy.requireStaffScope(...)`. Không chấp nhận `operatorId` để mở rộng phạm vi. Khách hoặc nhân viên nhà xe khác hoặc `REVOKED` → `403 FORBIDDEN`.

### 12.1. `GET /staff/bookings?tripId=&status=&q=` (`N02`)
- **Auth:** JWT + Staff `ACTIVE`.
- **Query params tùy chọn:** `tripId` (UUID — nếu ngoài quyền trả `403 FORBIDDEN`), `status` (9 giá trị `bookings.status`), `q` (tìm theo mã đơn `code`, `contact_name`, `contact_phone`).
- **200 OK:** `{ "fetchedAt": "...", "items": [ StaffBookingSummaryDto ] }`.

### 12.2. `GET /staff/bookings/{bookingId}` (`N02`)
- **Auth:** JWT + Staff `ACTIVE` có quyền trên `tripId` của đơn (ngoài phạm vi → `403 FORBIDDEN`; không tồn tại sau khi đã qua kiểm tra staff active → `404 NOT_FOUND`).
- **200 OK:** `StaffBookingDetailDto` (đủ dữ liệu đơn + `tripConfirmedSeats`, `tripSellableCapacity`, `myPermissions`, `revisionHistory`, `reviewHistory`, `quoteHistory` — bao gồm cả quote `DRAFT` nội bộ).

### 12.3. `POST /staff/bookings/{bookingId}/reviews` (`N03`)
- **Auth:** JWT + Staff `ACTIVE` có quyền `can_review` trên `tripId` của đơn.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `REVIEW_BOOKING`.
- **Request:**
  ```json
  {
    "expectedRevisionId": "...",
    "expectedRowVersion": 1,
    "decision": "ACCEPTED",
    "reason": "Nhận 2/3 kiện hành lý",
    "luggageDecisions": [
      { "luggageItemId": "...", "acceptedPieces": 2, "decision": "ACCEPTED", "note": null },
      { "luggageItemId": "...", "acceptedPieces": 0, "decision": "REJECTED", "note": "Thùng quá cồng kềnh" }
    ]
  }
  ```
- **Validation:**
  - `decision` ∈ `ACCEPTED | NEEDS_EDIT | REJECTED`.
  - Nếu `decision` là `NEEDS_EDIT` hoặc `REJECTED` → `reason` bắt buộc (2–500 ký tự).
  - Khóa `bookings FOR UPDATE`; kiểm tra `row_version == expectedRowVersion`, `current_revision_id == expectedRevisionId` (lệch → `409 VERSION_CONFLICT`), `status` ∈ `PENDING_REVIEW | NEEDS_EDIT | WAITING_CUSTOMER`.
  - `luggageDecisions` phải bao phủ **đúng 100%** `luggage_items` của `expectedRevisionId` (không thiếu, không thừa, không trùng ID). Đơn không có hành lý gửi `luggageDecisions = []` (`N03-A3`).
  - Mỗi dòng: `acceptedPieces` ∈ `0..pieceCount`; `ACCEPTED` → `acceptedPieces == pieceCount`; `PARTIAL` → `0 < acceptedPieces < pieceCount` (bắt buộc `note`); `REJECTED` → `acceptedPieces == 0` (bắt buộc `note`).
  - Chèn `booking_reviews` (`review_no = MAX + 1`) + `luggage_decisions`. Nếu `NEEDS_EDIT`/`REJECTED` đánh dấu quote `OFFERED` cũ thành `WITHDRAWN`, cập nhật `current_quote_id = NULL`, `status = decision`, `row_version + 1`. Nếu `ACCEPTED` giữ `status = 'PENDING_REVIEW'`, `row_version + 1`. Ghi `audit_events`.
- **200 OK:** `StaffBookingDetailDto`.

### 12.4. `POST /staff/bookings/{bookingId}/quotes` (`N04`)
- **Auth:** JWT + Staff `ACTIVE` có quyền `can_review` trên `tripId` của đơn.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `CREATE_QUOTE`.
- **Request:**
  ```json
  {
    "expectedRevisionId": "...",
    "expectedRowVersion": 2,
    "mode": "OFFERED",
    "prepayVnd": 100000,
    "termsSnapshot": {
      "paymentMethods": ["BANK_TRANSFER", "CASH"],
      "payeeName": "Nhà xe A (Demo)",
      "payeeAccount": "DEMO-ACC-001",
      "changeCancelSummary": "DEMO: cần nhân viên xem xét"
    },
    "lines": [
      { "kind": "FARE", "description": "Tiền vé 2 chỗ", "amountVnd": 200000 },
      { "kind": "SURCHARGE", "description": "Phụ thu cao điểm Tết (demo)", "amountVnd": 50000 },
      { "kind": "LUGGAGE", "description": "Phí hành lý (demo)", "amountVnd": 30000 }
    ]
  }
  ```
- **Validation:**
  - `mode` ∈ `DRAFT | OFFERED`.
  - Khóa `bookings FOR UPDATE`; kiểm tra `row_version == expectedRowVersion`, `current_revision_id == expectedRevisionId`, `status` ∈ `PENDING_REVIEW | WAITING_CUSTOMER | WAITING_CONFIRMATION`.
  - Phải tồn tại `booking_reviews` mới nhất của `expectedRevisionId` có `decision = 'ACCEPTED'` (chưa có → `409 REVIEW_REQUIRED`).
  - `lines`: tối thiểu 1 dòng; `kind` ∈ `FARE | SURCHARGE | LUGGAGE`; `description` (2–200 ký tự); `amountVnd == null || amountVnd >= 0`.
  - Nếu `mode == OFFERED`: **bắt buộc** mọi dòng có `amountVnd != null`, `prepayVnd != null`, `totalVnd = SUM(amountVnd)`, `0 <= prepayVnd <= totalVnd`, `termsSnapshot` không rỗng (vi phạm → `422 VALIDATION_ERROR` hoặc `409 QUOTE_INCOMPLETE`). Đánh dấu các quote `OFFERED` cũ thành `SUPERSEDED`, chèn `quotes` (`version_no = MAX + 1`, `status = 'OFFERED'`, `offered_at = now`), cập nhật `current_quote_id`, `status = 'WAITING_CUSTOMER'`, `row_version + 1`, ghi `audit_events`.
  - Nếu `mode == DRAFT`: cho phép dòng `amountVnd = null` (khi đó `total_vnd = null`); lưu `quotes` (`status = 'DRAFT'`), **không** đổi `bookings.status` và không thay thế `current_quote_id`.
- **200 OK:** `StaffBookingDetailDto`.

---

## 13. Hợp đồng Route & Gateway Android Phase 2 (Dev A UI/UX ↔ Dev B Backend + Data)

### 13.1. Hợp đồng Route Android — Phase 2

Tài liệu wireframe tương tác & State Matrix tham chiếu: [phase2-booking-quote-wireframes.html](../design/phase2-booking-quote-wireframes.html) (`docs/design/phase2-booking-quote-wireframes.html`).

**Quy ước chung tham số route:**
- `{tripId}`: `NavType.StringType` (UUID dạng `String`, encode qua `Uri.encode(tripId)` giống `tripDetailRoute` trong `AppNavHost.kt`), khớp 100% với `CreateBookingRequest.tripId`, `BookingTripSnapshotDto.tripId`, `StaffBookingSummaryDto.tripId`.
- `{bookingId}`: `NavType.StringType` (UUID dạng `String`, encode qua `Uri.encode(bookingId)`), khớp 100% với `BookingSummaryDto.bookingId`, `BookingDetailDto.bookingId`, `StaffBookingSummaryDto.bookingId`, `StaffBookingDetailDto.bookingId`.
- Làm mới dữ liệu khi quay lại màn chi tiết: các màn chỉnh sửa/tạo báo giá đặt cờ `savedStateHandle["refresh_detail"] = true` trên `previousBackStackEntry` trước khi `popBackStack()` (kết hợp kiểm tra `SessionStamp` theo `AT13`).

#### A. Luồng Hành khách (`AppNavHost.kt` — Dev A sở hữu)

| Route pattern | Màn hình Compose đích | Tham số & kiểu | Điểm vào (Entry point) | Hành vi Backstack |
|---|---|---|---|---|
| `bookings/new/{tripId}` | `BookingFormScreen` (chế độ tạo mới, 2 bước · `U08`, `U09`) | `tripId`: `NavType.StringType` (UUID `String`) | Nút **Đặt chỗ** trên `TripDetailScreen` (`trips/{tripId}`). Nếu chưa đăng nhập (`principal == null`) → chuyển `auth/login?redirect=...` rồi quay lại sau khi đăng nhập (`AND01`). | - Bấm Quay lại: `popBackStack()` về `trips/{tripId}` (lưu nháp cục bộ theo `ownerAuthSubject`).<br>- Sau khi gửi yêu cầu (`POST /bookings` được tiếp nhận): `navigate("bookings/${Uri.encode(bookingId)}") { popUpTo("bookings/new/{tripId}") { inclusive = true }; launchSingleTop = true }` để không quay lại form đã gửi. |
| `bookings/{bookingId}/edit` | `BookingFormScreen` (chế độ sửa yêu cầu `R03`, 2 bước) | `bookingId`: `NavType.StringType` (UUID `String`) | Nút **Sửa yêu cầu (R03)** trên `BookingDetailScreen` (`bookings/{bookingId}`) khi đơn còn trạng thái cho phép sửa. | - Bấm Quay lại: `popBackStack()` về `bookings/{bookingId}`.<br>- Sau khi gửi phiên bản mới (`PUT /bookings/{bookingId}/revisions`): gắn cờ `refresh_detail = true` trên `previousBackStackEntry` rồi `popBackStack()` về `bookings/{bookingId}` để tải lại dữ liệu mới nhất. |
| `my-bookings` | `MyBookingsScreen` (Tab **Chuyến của tôi** · `U12` giai đoạn 1) | Không có tham số | Bottom bar tab **Chuyến tôi** (`ROUTE_MY_BOOKINGS`) qua `navigateTab`. | - Chuẩn tab gốc `AppNavHost`: `popUpTo(findStartDestination().id) { saveState = true }`, `launchSingleTop = true`, `restoreState = true`.<br>- Khi đăng xuất (`C02`): xóa toàn bộ backstack về `trips/search` (`popUpTo(0) { inclusive = true }`). |
| `bookings/{bookingId}` | `BookingDetailScreen` (kèm Dialog xác nhận đồng ý báo giá · `U10`, `R03`) | `bookingId`: `NavType.StringType` (UUID `String`) | - Chọn card đơn trên `MyBookingsScreen` (`my-bookings`).<br>- Điều hướng sau khi tạo đơn mới từ `bookings/new/{tripId}` hoặc sau đối soát `UNKNOWN` (`SD08`). | - Bấm Quay lại: `popBackStack()` về màn trước (`my-bookings` hoặc `trips/{tripId}`).<br>- Khi quay lại từ `bookings/{bookingId}/edit` có cờ `refresh_detail = true`: tự động gọi lại `getBookingDetail(bookingId)` và xóa cờ. |

#### B. Luồng Nhà xe (`StaffNavGraph.kt` — Dev A sở hữu)

| Route pattern | Màn hình Compose đích | Tham số & kiểu | Điểm vào (Entry point) | Hành vi Backstack |
|---|---|---|---|---|
| `staff/requests` | `StaffRequestListScreen` (Tab **Yêu cầu** · `N02`) | Không có tham số | Bottom bar tab **Yêu cầu** trong `StaffNavGraph` (`STAFF_REQUESTS_ROUTE`, `launchSingleTop = true`). | - Chuyển tab trong khu vực Nhà xe giữ `launchSingleTop = true`; chọn tab **Chuyến xe** thực hiện `popBackStack(STAFF_TRIPS_ROUTE, false)`.<br>- Khi nhận `403 FORBIDDEN` (bị thu hồi quyền) và bấm chuyển về Hành khách → gọi `onSwitchToCustomerMode()`. |
| `staff/requests/{bookingId}` | `StaffRequestDetailScreen` + `LuggageReviewDialog` (`N02`, `N03`) | `bookingId`: `NavType.StringType` (UUID `String`) | Chọn card yêu cầu trên `StaffRequestListScreen` (`staff/requests`). | - Bấm Quay lại: `popBackStack()` về `staff/requests`.<br>- `LuggageReviewDialog` mở dạng modal trong cùng màn (không tạo route riêng); sau khi lưu review cập nhật trực tiếp state.<br>- Khi quay lại từ `staff/requests/{bookingId}/quote` có cờ `refresh_detail = true`: tự động gọi lại `getBookingDetail(bookingId)` và xóa cờ. |
| `staff/requests/{bookingId}/quote` | `QuoteBuilderScreen` (`N04`) | `bookingId`: `NavType.StringType` (UUID `String`) | Nút **Lập / Gửi báo giá** trên `StaffRequestDetailScreen` (chỉ mở khi `myPermissions.canReview == true` và đã có review `ACCEPTED`). | - Bấm Quay lại: `popBackStack()` về `staff/requests/{bookingId}`.<br>- Sau khi lưu nháp (`DRAFT`) hoặc gửi báo giá (`OFFERED`): gắn cờ `refresh_detail = true` trên `previousBackStackEntry` rồi `popBackStack()` về `staff/requests/{bookingId}` để cập nhật phiên bản báo giá và `rowVersion` mới nhất. |

### 13.2. Skeleton Gateway interfaces (Dev B tạo sẵn ở Chặng 2.0)
- `android/app/src/main/java/com/veque/android/core/operation/OperationLookupModels.kt`
- `android/app/src/main/java/com/veque/android/feature/booking/BookingDtos.kt` & `BookingGateway.kt`
- `android/app/src/main/java/com/veque/android/feature/staff_requests/StaffRequestModels.kt` & `StaffRequestGateway.kt`

Dev A code song song toàn bộ UI + ViewModel bằng `FakeBookingGateway` / `FakeStaffRequestGateway`; Dev B hiện thực Repository thật + `OperationCoordinator` + `Phase2DataModule.kt` mà không chạm vào màn hình hoặc `AppNavHost.kt`.
