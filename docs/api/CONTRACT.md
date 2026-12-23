# API Contract — Về Quê · Phase 0, Phase 1, Phase 2 & Phase 3

Cập nhật: 22/12/2026. Áp dụng cho Android (`Kotlin/Compose`) và Backend (`Kotlin/Ktor`) theo [IMPLEMENTATION_PLAN_2_MEMBERS.md](../plan/IMPLEMENTATION_PLAN_2_MEMBERS.md), [PHASE_1_PLAN.md](../plan/PHASE_1_PLAN.md), [PHASE_2_PLAN.md](../plan/PHASE_2_PLAN.md) và [PHASE_3_PLAN.md](../plan/PHASE_3_PLAN.md).

## 1. Trạng thái triển khai

| Phase | Endpoint | Trạng thái |
|---|---|---|
| Phase 0 | `GET /health` | **Đã triển khai & kiểm chứng** |
| Phase 1 | `POST /auth/register`, `POST /auth/login`, `POST /auth/logout`, `GET /me`, `PATCH /me`, `GET /locations`, `GET /trips`, `GET /trips/{tripId}`, `GET /staff/trips`, `GET /staff/trips/{tripId}` | **Đã triển khai & kiểm chứng (Gate G1)** |
| Phase 2 | `GET /operations/{type}/{key}`, `POST /bookings`, `PUT /bookings/{bookingId}/revisions`, `GET /bookings`, `GET /bookings/{bookingId}`, `POST /bookings/{bookingId}/quote-response`, `GET /staff/bookings`, `GET /staff/bookings/{bookingId}`, `POST /staff/bookings/{bookingId}/reviews`, `POST /staff/bookings/{bookingId}/quotes` | **Đã triển khai & kiểm chứng (Gate G2)** |
| Phase 3 | `GET /staff/routes`, `POST /staff/trips`, `PATCH /staff/trips/{tripId}`, `POST /staff/trips/{tripId}/policies`, `POST /staff/trips/{tripId}/status`, `POST /bookings/{bookingId}/payment-claims`, `GET /bookings/{bookingId}/payments`, `GET /staff/payment-claims`, `POST /staff/bookings/{bookingId}/receipts`, `PATCH /staff/payment-claims/{claimId}`, `POST /staff/bookings/{bookingId}/confirm` | **Đã chốt Contract (Chặng 3.0)** |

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
| 409 | `INSUFFICIENT_CAPACITY`, `QUOTE_NOT_ACCEPTED`, `LUGGAGE_NOT_ACCEPTED`, `BOOKING_NOT_EDITABLE`, `REVIEW_REQUIRED`, `QUOTE_INCOMPLETE`, `QUOTE_NOT_OFFERED`, `TRIP_NOT_OPEN`, `PREPAY_NOT_MET`, `DUPLICATE_PAYMENT_REFERENCE`, `CLAIM_ALREADY_MATCHED`, `CLAIM_NOT_REVIEWABLE`, `BOOKING_NOT_CONFIRMABLE`, `CAPACITY_BELOW_CONFIRMED`, `INVALID_TRIP_TRANSITION`, `BANK_TRANSFER_NOT_ALLOWED` | `AppError.BusinessRule` — hiển thị rõ lý do và bước cần xử lý (Phase 2–3) |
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

---

## 14. Phase 3 — Quản Lý Chuyến Đầy Đủ Phía Nhà Xe (`N01`, `AND03`, `SD16`)

> **Bất biến bắt buộc (`N01`):**
> - Quyền kiểm tra từ PostgreSQL trên mỗi request: `operator_staff.status = 'ACTIVE'` và **`can_manage_trips = true`**.
>   - Tạo chuyến mới (`POST /staff/trips`): chỉ cho phép nhân viên có `can_manage_trips = true` và `scope = 'ALL_TRIPS'` trên đúng `operatorId` mà họ thuộc về.
>   - Sửa chuyến / xuất bản chính sách / công bố / đóng bán: yêu cầu `can_manage_trips = true` và có quyền trên đúng `tripId` (`ALL_TRIPS` hoặc `trip_staff`).
> - **Không giảm sức chứa dưới số chỗ đã xác nhận (`trg_trip_capacity`):** mọi `PATCH /staff/trips/{tripId}` cố giảm `sellableCapacity < confirmedSeats` phải trả `409 CAPACITY_BELOW_CONFIRMED`.
> - **Chính sách bất biến & giá cơ sở không ghi đè báo giá cũ:** mọi thay đổi chính sách tạo bản ghi `trip_policies(version_no + 1)` mới; sửa `baseFareVnd` chỉ ảnh hưởng gợi ý cho các đơn mới, tuyệt đối không làm thay đổi `quotes` / `charge_entries` đã phát hành hoặc đã đồng ý.
> - **Hủy chuyến (`CANCELLED`):** chưa mở trong Phase 3 (để sang Phase 6 cùng `OPERATOR_CANCEL` và `change_requests`).

### 14.1. `GET /staff/routes` (`N01` metadata dựng form)
- **Auth:** JWT + Staff `ACTIVE`.
- **Mục đích:** Cung cấp danh sách nhà xe mà nhân viên hiện tại có `can_manage_trips = true` (kèm `scope`), danh sách tuyến `routes` đang có và danh sách `locations` `ACTIVE` để màn `StaffTripFormScreen` chọn tuyến/nhà xe.
- **200 OK:**
  ```json
  {
    "fetchedAt": "2026-12-22T16:30:00Z",
    "operators": [
      { "operatorId": "20000000-0000-0000-0000-000000000001", "name": "Nhà xe A", "contactPhone": "0000000011", "scope": "ALL_TRIPS", "canManageTrips": true }
    ],
    "routes": [
      {
        "routeId": "40000000-0000-0000-0000-000000000001",
        "name": "TP Hồ Chí Minh – Nghệ An (demo)",
        "originId": "30000000-0000-0000-0000-000000000001",
        "originName": "TP Hồ Chí Minh",
        "destinationId": "30000000-0000-0000-0000-000000000002",
        "destinationName": "Nghệ An"
      }
    ],
    "locations": [
      { "id": "30000000-0000-0000-0000-000000000001", "code": "DEMO-ORIGIN", "name": "TP Hồ Chí Minh", "parentId": null }
    ]
  }
  ```

### 14.2. `POST /staff/trips` (`N01` tạo chuyến)
- **Auth:** JWT + Staff `ACTIVE` có `can_manage_trips = true` và `scope = 'ALL_TRIPS'` cho `operatorId`.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `CREATE_TRIP`.
- **Request:**
  ```json
  {
    "operatorId": "20000000-0000-0000-0000-000000000001",
    "routeId": "40000000-0000-0000-0000-000000000001",
    "code": "DEMO-TRIP-5",
    "departureAt": "2027-02-06T01:00:00Z",
    "arrivalEstimateAt": "2027-02-07T02:00:00Z",
    "sellableCapacity": 36,
    "baseFareVnd": 650000,
    "publishImmediately": true,
    "stops": [
      { "sequenceNo": 1, "name": "Bến xe Miền Đông mới", "addressText": "TP Thủ Đức, TP HCM", "canPickup": true, "canDropoff": false, "plannedAt": "2027-02-06T01:00:00Z" },
      { "sequenceNo": 2, "name": "Bến xe Bắc Vinh", "addressText": "TP Vinh, Nghệ An", "canPickup": false, "canDropoff": true, "plannedAt": "2027-02-07T02:00:00Z" }
    ],
    "policy": {
      "childRules": "DEMO: trẻ dưới 6 tuổi ngồi chung theo thỏa thuận; trẻ từ 6 tuổi tính 1 chỗ.",
      "luggageRules": "DEMO: tối đa 2 kiện tiêu chuẩn/khách, hàng cồng kềnh cần duyệt trước.",
      "changeCancelRules": "DEMO: liên hệ trước 24h để nhà xe xem xét đổi/hủy.",
      "allowCashOnBoard": true,
      "allowBankTransfer": true,
      "prepayRequired": false,
      "payeeSnapshot": {
        "payeeName": "Nhà xe A (Demo)",
        "payeeAccount": "DEMO-ACC-001",
        "bankName": "Ngân hàng Demo"
      }
    }
  }
  ```
- **Validation:**
  - `code`: trim, uppercase, `3..40` ký tự (`[A-Z0-9_-]+`), duy nhất (`409` nếu trùng `trips.code`).
  - `departureAt`: ISO-8601 UTC ở tương lai (`> now`); `arrivalEstimateAt == null || arrivalEstimateAt >= departureAt`.
  - `sellableCapacity`: `1..100`; `baseFareVnd >= 0L`.
  - `stops`: tối thiểu `2` điểm, `sequenceNo` duy nhất tăng dần từ `1`, mỗi điểm có `canPickup || canDropoff`, và tồn tại ít nhất 1 cặp `(pickup, dropoff)` có `pickup.sequenceNo < dropoff.sequenceNo`.
  - `policy`: `allowCashOnBoard || allowBankTransfer`; nếu `prepayRequired == true` bắt buộc `allowBankTransfer == true`; các chuỗi quy tắc `2..1000` ký tự.
- **Xử lý nguyên tử:** Trong 1 transaction, chèn `trips` (`DRAFT` trước để thỏa FK kép `fkc_001`), chèn `trip_stops`, chèn `trip_policies(version_no = 1, published_at = if (publishImmediately) now else null)`, cập nhật `trips.current_policy_id` và `status = if (publishImmediately) 'OPEN' else 'DRAFT'`, ghi `audit_events`.
- **201 Created:** `StaffTripDetailDto`.

### 14.3. `PATCH /staff/trips/{tripId}` (`N01` sửa chuyến)
- **Auth:** JWT + Staff `ACTIVE` có `can_manage_trips = true` đúng phạm vi `tripId`.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `UPDATE_TRIP`.
- **Request:**
  ```json
  {
    "expectedRowVersion": 1,
    "departureAt": "2027-02-06T02:00:00Z",
    "arrivalEstimateAt": "2027-02-07T03:00:00Z",
    "sellableCapacity": 38,
    "baseFareVnd": 700000,
    "stops": [
      { "id": "<existing-uuid-or-null>", "sequenceNo": 1, "name": "Bến xe Miền Đông mới", "addressText": "Cổng số 2, TP Thủ Đức", "canPickup": true, "canDropoff": false, "plannedAt": "2027-02-06T02:00:00Z" },
      { "id": "<existing-uuid-or-null>", "sequenceNo": 2, "name": "Bến xe Bắc Vinh", "addressText": "TP Vinh, Nghệ An", "canPickup": false, "canDropoff": true, "plannedAt": "2027-02-07T03:00:00Z" }
    ]
  }
  ```
- **Validation & xử lý nguyên tử:**
  - Khóa `trips FOR UPDATE`; kiểm tra `row_version == expectedRowVersion` (`409 VERSION_CONFLICT`), `status` ∈ `DRAFT | OPEN | CLOSED` (nếu `DEPARTED`/`COMPLETED`/`CANCELLED` → `409 INVALID_TRIP_TRANSITION`).
  - Kiểm tra `sellableCapacity >= used_seats` (`ACTIVE`/`CONSUMED`), nếu nhỏ hơn → `409 CAPACITY_BELOW_CONFIRMED` (kết hợp `trg_trip_capacity`).
  - Nếu gửi `stops`: bảo đảm mọi điểm dừng đã bị `booking_revisions` tham chiếu không bị xóa (chỉ cập nhật tên/địa chỉ/giờ dự kiến hoặc thêm điểm mới; xóa điểm chưa có đơn tham chiếu được phép); kiểm tra ràng buộc `pickup.sequenceNo < dropoff.sequenceNo`.
  - Tăng `row_version + 1`, ghi `audit_events` (`before_data`, `after_data`).
- **200 OK:** `StaffTripDetailDto`.

### 14.4. `POST /staff/trips/{tripId}/policies` (`N01` ban hành chính sách mới)
- **Auth:** JWT + Staff `ACTIVE` có `can_manage_trips = true` đúng phạm vi `tripId`.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `PUBLISH_TRIP_POLICY`.
- **Request:**
  ```json
  {
    "expectedRowVersion": 2,
    "policy": {
      "childRules": "DEMO: cập nhật quy tắc trẻ em v2.",
      "luggageRules": "DEMO: cập nhật quy tắc hành lý v2.",
      "changeCancelRules": "DEMO: cập nhật quy tắc đổi/hủy v2.",
      "allowCashOnBoard": false,
      "allowBankTransfer": true,
      "prepayRequired": true,
      "payeeSnapshot": { "payeeName": "Nhà xe A (Demo)", "payeeAccount": "DEMO-ACC-002", "bankName": "Ngân hàng Demo" }
    }
  }
  ```
- **Xử lý nguyên tử:** Khóa `trips FOR UPDATE`, kiểm tra `expectedRowVersion`, `status` ∈ `DRAFT | OPEN | CLOSED`; chèn `trip_policies(version_no = MAX + 1, published_at = now)` mới, cập nhật `trips.current_policy_id`, `row_version + 1`, ghi `audit_events`. Không sửa bản policy cũ.
- **200 OK:** `StaffTripDetailDto`.

### 14.5. `POST /staff/trips/{tripId}/status` (`N01` công bố / đóng bán)
- **Auth:** JWT + Staff `ACTIVE` có `can_manage_trips = true` đúng phạm vi `tripId`.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `CHANGE_TRIP_STATUS`.
- **Request:**
  ```json
  {
    "expectedRowVersion": 3,
    "targetStatus": "CLOSED",
    "reason": "Tạm đóng bán để kiểm soát danh sách khách"
  }
  ```
- **Chuyển trạng thái hợp lệ trong Phase 3:**
  - `DRAFT → OPEN` (Công bố chuyến: yêu cầu có `current_policy_id != null`, ≥ 2 điểm đón/trả hợp lệ, `departure_at > now`).
  - `OPEN → CLOSED` (Đóng bán: chặn tạo đơn mới nhưng giữ nguyên mọi chỗ `CONFIRMED` và không hủy đơn).
  - `CLOSED → OPEN` (Mở bán lại nếu `departure_at > now`).
  - Mọi giá trị khác (gồm `CANCELLED`, `DEPARTED`, `COMPLETED`) trả `409 INVALID_TRIP_TRANSITION` (dành cho Phase 5/6).
- **200 OK:** `StaffTripDetailDto`.

---

## 15. Phase 3 — Sổ Tiền: Khai Báo Chuyển Tiền & Xác Nhận Thực Nhận (`U11`, `N05`, `SD10`, `AT04`)

> **Bất biến bắt buộc (`BR02`, `BR05`, `AT04`):**
> - Tiền tệ dùng số nguyên `Long` / `BIGINT` VND (`> 0`).
> - `payment_claims` (khách tự khai) chỉ có trạng thái DDL **`PENDING | NEEDS_REVIEW | MATCHED | REJECTED`** — **không bao giờ** cộng vào `netFundsVnd` (tính từ `fund_postings`).
> - `payment_receipts` là **append-only**; `dedupe_reference` được chuẩn hóa ở backend bằng `trim().uppercase().replace(Regex("\\s+"), " ")` và bảo vệ chống trùng bằng `UNIQUE(operator_id, method, dedupe_reference)` + `UNIQUE(claim_id)`.
> - Mỗi `payment_receipts` tạo ra đúng 1 dòng `fund_postings(kind = 'ALLOCATE', delta_vnd = +amountVnd)` trong **cùng transaction** (bảo vệ bởi `uq_receipt_allocation`).

### 15.1. `POST /bookings/{bookingId}/payment-claims` (`U11`)
- **Auth:** JWT + chủ đơn (`404 NOT_FOUND` nếu không phải chủ đơn).
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `CREATE_PAYMENT_CLAIM`.
- **Request:**
  ```json
  {
    "claimedVnd": 100000,
    "claimedPaidAt": "2026-12-22T15:30:00Z",
    "referenceText": "VCB 221226 100K VQ-A1B2C3"
  }
  ```
- **Validation & xử lý:**
  - Khóa `bookings FOR UPDATE`; kiểm tra chủ đơn (`owner_id`), trạng thái ∈ `WAITING_CONFIRMATION | CONFIRMED` (phải đã có `quote_acceptances` cho `current_quote_id`), chính sách chuyến bản đơn đã gửi có `allow_bank_transfer = true` (nếu `false` → `409 BANK_TRANSFER_NOT_ALLOWED`).
  - `claimedVnd > 0L`; `claimedPaidAt` ISO-8601 UTC hợp lệ (không vượt quá `now + 10 phút`); `referenceText` trim dài `2..120` ký tự.
  - Chèn `payment_claims(status = 'PENDING')` + `audit_events`. **Tuyệt đối không chèn `payment_receipts` hay `fund_postings`.**
- **201 Created:** `BookingPaymentsDto`.

### 15.2. `GET /bookings/{bookingId}/payments` (`U11`, `U12`)
- **Auth:** JWT + chủ đơn (`404` nếu ngoài quyền).
- **200 OK (`BookingPaymentsDto`):**
  ```json
  {
    "bookingId": "...",
    "bookingCode": "VQ-20270203-A1B2C3",
    "bookingStatus": "WAITING_CONFIRMATION",
    "allowCashOnBoard": false,
    "allowBankTransfer": true,
    "prepayRequired": true,
    "prepayVnd": 100000,
    "payeeSnapshot": { "payeeName": "Nhà xe B (Demo)", "payeeAccount": "DEMO-ACC-002", "bankName": "Ngân hàng Demo" },
    "moneySummary": {
      "dueVnd": 200000,
      "netFundsVnd": 0,
      "pendingClaimVnd": 100000,
      "remainingVnd": 200000,
      "excessVnd": 0
    },
    "claims": [
      {
        "claimId": "...",
        "bookingId": "...",
        "claimedVnd": 100000,
        "claimedPaidAt": "2026-12-22T15:30:00Z",
        "referenceText": "VCB 221226 100K VQ-A1B2C3",
        "status": "PENDING",
        "reviewNote": null,
        "createdAt": "2026-12-22T15:31:00Z"
      }
    ],
    "receipts": [],
    "fetchedAt": "2026-12-22T15:32:00Z"
  }
  ```

### 15.3. `GET /staff/payment-claims?tripId=&status=&bookingId=` (`N05`)
- **Auth:** JWT + Staff `ACTIVE` (lọc theo `ALL_TRIPS` hoặc `trip_staff`; nếu truyền `tripId`/`bookingId` ngoài phạm vi → `403 FORBIDDEN`).
- **Query params tùy chọn:** `tripId` (UUID), `bookingId` (UUID), `status` (`PENDING | NEEDS_REVIEW | MATCHED | REJECTED`).
- **200 OK (`StaffPaymentClaimsResponse`):** trả danh sách `StaffPaymentClaimItemDto` (kèm `bookingCode`, `bookingStatus`, `tripId`, `tripCode`, `contactName`, `contactPhone`, `moneySummary`, `prepayVnd`, `myPermissions`) sắp theo `created_at DESC` + `fetchedAt`.

### 15.4. `POST /staff/bookings/{bookingId}/receipts` (`N05` xác nhận thực nhận)
- **Auth:** JWT + Staff `ACTIVE` có **`can_receive_money = true`** đúng phạm vi chuyến của đơn (`403 FORBIDDEN` nếu thiếu cờ hoặc `REVOKED` hoặc khác nhà xe).
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `RECORD_PAYMENT_RECEIPT`.
- **Request:**
  ```json
  {
    "claimId": "<optional-uuid-if-matching-customer-claim>",
    "amountVnd": 100000,
    "method": "BANK_TRANSFER",
    "referenceText": "VCB 221226 100K VQ-A1B2C3",
    "receivedAt": "2026-12-22T15:30:00Z"
  }
  ```
- **Validation & xử lý nguyên tử:**
  - `amountVnd > 0L`; `method` ∈ `BANK_TRANSFER | CASH`; `referenceText` trim `2..120` ký tự → chuẩn hóa `dedupeReference = referenceText.trim().uppercase().replace(Regex("\\s+"), " ")`; `receivedAt` ISO-8601 UTC hợp lệ.
  - Khóa `bookings FOR UPDATE` (và `payment_claims FOR UPDATE` nếu `claimId != null`).
  - Nếu `claimId != null`: kiểm tra claim thuộc đúng `bookingId`, chưa `MATCHED` (`409 CLAIM_ALREADY_MATCHED`) và chưa `REJECTED` (`409 CLAIM_NOT_REVIEWABLE`); nếu `method` từ claim chuyển khoản thì khuyến nghị `BANK_TRANSFER`.
  - **Không chặn thu tiền khi đơn `CANCELLED` hoặc chuyến hết chỗ (`SD10`):** nếu giao dịch ngân hàng/tiền mặt thực sự đã xảy ra, vẫn cho phép ghi nhận vào sổ (`netFundsVnd` / `excessVnd`) để theo dõi hoàn/đổi, **không tự đổi `bookings.status` sang `CONFIRMED`**. Riêng khi đơn đã `CANCELLED`, hệ thống tự động đối soát phần tiền dư chưa được phủ bởi các `refund_obligations(OPEN)`: nếu còn nghĩa vụ `OPEN` thì cộng tăng `authorized_vnd` (ghi `audit_events` `RECONCILE_REFUND_OBLIGATION`); nếu không còn nghĩa vụ `OPEN` (ví dụ nghĩa vụ cũ đã `CLOSED` sau khi đề nghị kết thúc) thì mở nghĩa vụ hoàn bổ sung `OPEN` (`change_request_id = NULL`). **Không bao giờ tự tạo `refund_payments` (`BR09`).**
  - Chèn `payment_receipts` (bắt SQLSTATE `23505`: trùng `(operator_id, method, dedupe_reference)` → `409 DUPLICATE_PAYMENT_REFERENCE`; trùng `claim_id` → `409 CLAIM_ALREADY_MATCHED`).
  - Chèn đúng 1 dòng `fund_postings(receipt_id, booking_id, delta_vnd = +amountVnd, kind = 'ALLOCATE', created_by = actorId)`.
  - Nếu `claimId != null`: cập nhật `payment_claims SET status = 'MATCHED'`.
  - Ghi `audit_events` trong cùng transaction.
- **201 Created:** `StaffBookingDetailDto` (đã cập nhật `moneySummary`, `paymentClaims`, `paymentReceipts`, `confirmationChecklist`).

### 15.5. `PATCH /staff/payment-claims/{claimId}` (`N05` đánh dấu chưa khớp / từ chối)
- **Auth:** JWT + Staff `ACTIVE` có **`can_receive_money = true`** đúng phạm vi chuyến của claim.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `REVIEW_PAYMENT_CLAIM`.
- **Request:**
  ```json
  {
    "decision": "NEEDS_REVIEW",
    "reviewNote": "Chưa thấy tiền vào sao kê, đề nghị khách kiểm tra lại mã giao dịch."
  }
  ```
- **Validation & xử lý:**
  - `decision` ∈ `NEEDS_REVIEW | REJECTED`; `reviewNote` bắt buộc (`2..300` ký tự).
  - Khóa `payment_claims FOR UPDATE`; chỉ cho phép khi trạng thái hiện tại ∈ `PENDING | NEEDS_REVIEW` (nếu đã `MATCHED` hoặc `REJECTED` → `409 CLAIM_NOT_REVIEWABLE`).
  - Cập nhật `status = decision`, `review_note = reviewNote`, ghi `audit_events`. **Không thay đổi `payment_receipts` hay `fund_postings`.**
- **200 OK:** `StaffPaymentClaimItemDto`.

---

## 16. Phase 3 — Xác Nhận Chỗ Nguyên Tử & Chống Vượt Sức Chứa (`N06`, `N07`, `SD11`, `AT03`, `AT05`)

### 16.1. `POST /staff/bookings/{bookingId}/confirm` (`N06`, `N07`)
- **Auth:** JWT + Staff `ACTIVE` có **`can_confirm_seats = true`** đúng phạm vi chuyến của đơn (`403 FORBIDDEN` nếu thiếu cờ hoặc `REVOKED` hoặc khác nhà xe).
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `CONFIRM_BOOKING_SEATS`.
- **Request:**
  ```json
  {
    "expectedRevisionId": "<uuid>",
    "expectedQuoteId": "<uuid>",
    "expectedRowVersion": 5
  }
  ```
- **Thứ tự khóa nguyên tử chống deadlock (`BR03`):**
  1. `OperationService` khóa/ghi `operation_requests(actor_id, 'CONFIRM_BOOKING_SEATS', client_key)`. Nếu replay cùng key + cùng payload → trả lại kết quả cũ ngay (không trừ chỗ lần 2); khác payload → `409 KEY_PAYLOAD_CONFLICT`.
  2. Lấy `trip_id` của đơn rồi khóa **`SELECT ... FROM trips WHERE id = ? FOR UPDATE`**.
  3. Khóa **`SELECT ... FROM bookings WHERE id = ? FOR UPDATE`**.
  4. Toàn bộ transaction bọc bởi `TransactionRunner` có retry khi gặp PostgreSQL SQLSTATE `40001` (serialization failure) hoặc `40P01` (deadlock detected).
- **7 điều kiện kiểm tra `N07` bên trong transaction:**
  1. Quyền `can_confirm_seats` + phạm vi chuyến (`403 FORBIDDEN`).
  2. `row_version == expectedRowVersion`, `current_revision_id == expectedRevisionId`, `current_quote_id == expectedQuoteId` (`409 VERSION_CONFLICT`).
  3. `trips.status == 'OPEN'` (`409 TRIP_NOT_OPEN`) và `bookings.status == 'WAITING_CONFIRMATION'` và chưa tồn tại `seat_allocations` (`409 BOOKING_NOT_CONFIRMABLE`).
  4. `booking_reviews` mới nhất của `expectedRevisionId` có `decision = 'ACCEPTED'` **và** 100% `luggage_items` của revision đó có `luggage_decisions.decision = 'ACCEPTED'` (đơn 0 hành lý đạt) (`409 LUGGAGE_NOT_ACCEPTED`).
  5. `quotes(expectedQuoteId)` có `status = 'OFFERED'`, cùng `revision_id`, và tồn tại `quote_acceptances(quote_id, accepted_by = booking.owner_id)` (`409 QUOTE_NOT_ACCEPTED`).
  6. **Điều kiện tiền:** tính trực tiếp `net_funds = COALESCE(SUM(delta_vnd), 0)` từ `fund_postings WHERE booking_id = ?`. Nếu `quote.prepay_vnd > 0` (hoặc `policy.prepay_required = true`) bắt buộc `net_funds >= quote.prepay_vnd` (`409 PREPAY_NOT_MET`). Nếu `policy.allow_cash_on_board = true` và `quote.prepay_vnd == 0` thì đạt dù `net_funds == 0` (`AT03`).
  7. **Sức chứa:** `used_seats = COALESCE(SUM(seat_count), 0)` từ `seat_allocations WHERE trip_id = ? AND status IN ('ACTIVE', 'CONSUMED')`. Bắt buộc `used_seats + revision.seat_count <= trip.sellable_capacity` (`409 INSUFFICIENT_CAPACITY`; trigger `trg_allocation_capacity` đóng vai trò lớp bảo vệ kép).
- **Khi đạt toàn bộ:**
  - Sinh `confirmation_code` duy nhất dạng `CF-YYYYMMDD-XXXXXX`.
  - Chèn `seat_allocations(id, booking_id, trip_id, revision_id, quote_id, seat_count, confirmation_code, status = 'ACTIVE', confirmed_by = actorId, confirmed_at = now)`.
  - Cập nhật `bookings SET status = 'CONFIRMED', row_version = row_version + 1, updated_at = now`.
  - Ghi `audit_events` và lưu `result_payload` vào `operation_requests(status = 'SUCCEEDED')`.
- **200 OK:** `StaffBookingDetailDto` (`status = "CONFIRMED"`, `confirmationCode != null`, `confirmedAt != null`, `tripConfirmedSeats` đã tăng đúng `seatCount`).

### 16.2. Mở rộng tương thích ngược trên `MoneySummaryDto`, `BookingDetailDto`, `StaffBookingDetailDto`
- `MoneySummaryDto` thêm `pendingClaimVnd: Long = 0L` (tổng `claimed_vnd` của các `payment_claims` đang `PENDING`/`NEEDS_REVIEW`, tuyệt đối tách riêng khỏi `netFundsVnd`).
- `BookingDetailDto` thêm `confirmedAt: String? = null`, `paymentClaims: List<PaymentClaimDto> = emptyList()`, `paymentReceipts: List<PaymentReceiptDto> = emptyList()`.
- `StaffBookingDetailDto` thêm `confirmedAt: String? = null`, `paymentClaims: List<PaymentClaimDto> = emptyList()`, `paymentReceipts: List<PaymentReceiptDto> = emptyList()`, `confirmationChecklist: ConfirmationChecklistDto? = null`:
  ```json
  "confirmationChecklist": {
    "tripOpen": true,
    "bookingWaitingConfirmation": true,
    "luggageFullyAccepted": true,
    "quoteAccepted": true,
    "paymentConditionMet": true,
    "capacityAvailable": true,
    "requiredPrepayVnd": 0,
    "netFundsVnd": 0,
    "availableSeats": 40,
    "requestedSeats": 2,
    "blockingReasons": []
  }
  ```

---

## 17. Hợp Đồng Route & Gateway Android Phase 3 (Dev A UI/UX ↔ Dev B Backend + Data)

### 17.1. Route Android mới & cập nhật trong Phase 3

Tài liệu wireframe tương tác & State Matrix tham chiếu: [phase3-payment-finance-confirm-wireframes.html](../design/phase3-payment-finance-confirm-wireframes.html) (`docs/design/phase3-payment-finance-confirm-wireframes.html`).

**Quy ước cờ làm mới `savedStateHandle` trong Phase 3:** `refresh_bookings`, `refresh_staff_trips`, `refresh_staff_trip_detail`, `refresh_staff_finance`, `refresh_staff_requests` (đọc, xóa cờ về `false` rồi gọi `reload()`, luôn kết hợp kiểm tra `SessionStamp` theo `AT13`).

| Luồng / File Nav | Route | Tham số | Điểm vào | Backstack & `savedStateHandle` refresh | Ràng buộc quyền / phiên |
|---|---|---|---|---|---|
| **Khách** (`AppNavHost.kt`) | `bookings/{bookingId}` *(mở modal `PaymentClaimDialog`, không tạo route rời)* | `bookingId: String` | Từ `MyBookingsScreen` hoặc sau khi gửi yêu cầu | Lưu trạng thái dialog & form ngay trong `BookingDetailViewModel`; khi đóng sau khi `CREATE_PAYMENT_CLAIM` thành công hoặc kiểm tra `SendState.UNKNOWN`, gọi `reload()` tại chỗ và đặt cờ `refresh_bookings = true` trên backstack `MyBookingsScreen` | Chỉ Customer sở hữu đơn; hủy state khi đổi phiên (`AT13`) |
| **Khách** (`AppNavHost.kt`) | `bookings/{bookingId}` *(cập nhật)* + `my-bookings` (`MyBookingsScreen`) | `bookingId: String` | Tab **Chuyến của tôi** (`my-bookings`) | Khi quay lại từ `bookings/{bookingId}`, `MyBookingsScreen` đọc và xóa cờ `refresh_bookings` | Chỉ hiện thẻ **Vé / Chỗ đã xác nhận** + `confirmationCode` khi `status == "CONFIRMED"` |
| **Nhà xe** (`StaffNavGraph.kt`) | `staff/trips/new` | Không có | Nút **Tạo chuyến** trên `StaffTripListScreen` | Tạo thành công → `popBackStack()`, đặt `refresh_staff_trips = true` ở entry trước (hoặc điều hướng sang `staff/trips/{newTripId}` với `popUpTo("staff/trips/new") { inclusive = true }`) | Bắt buộc `canManageTrips = true` (+ `ALL_TRIPS`); chặn vào hoặc khóa nút nếu thiếu quyền |
| **Nhà xe** (`StaffNavGraph.kt`) | `staff/trips/{tripId}/edit` | `tripId: String` | Nút **Sửa chuyến / Cập nhật chính sách** trên `StaffTripDetailScreen` | Lưu thành công → đặt `refresh_staff_trip_detail = true` và `refresh_staff_trips = true` rồi `popBackStack()` | Bắt buộc `canManageTrips = true`; ghi chú không giảm sức chứa dưới `confirmedSeats` |
| **Nhà xe** (`StaffNavGraph.kt`) | `staff/finance` *(thay placeholder tab Tài chính)* | Tùy chọn query `tripId: String?` *(hoặc default lọc Tất cả)* | Tab **Tài chính** trên bottom bar `StaffNavGraph` | Dùng `saveState`/`restoreState` chuẩn tab; khi quay lại từ `staff/requests/{bookingId}` có ghi thu trực tiếp, đọc cờ `refresh_staff_finance = true` | Bắt buộc tài khoản Staff; nút **Xác nhận thực nhận** / **Chưa khớp · Từ chối** chỉ bật khi `canReceiveMoney = true` |
| **Nhà xe** (`StaffNavGraph.kt`) | `staff/requests/{bookingId}` *(cập nhật)* | `bookingId: String` | Danh sách yêu cầu (`staff/requests`) hoặc bấm từ dòng khai báo ở `staff/finance` | Có modal `RecordReceiptDialog` (khi `canReceiveMoney`) & `ConfirmSeatsDialog` (khi `canConfirmSeats`); sau khi ghi thu hoặc xác nhận chỗ thành công → reload chi tiết + đặt `refresh_staff_requests = true` và `refresh_staff_finance = true` | Tách độc lập 3 cờ quyền; xóa sạch RAM state khi logout/đổi tài khoản (`AT13`) |

### 17.2. Skeleton DTO & Gateway Interfaces (Dev B tạo sẵn ở Chặng 3.0)
Để không làm gãy bất kỳ test/fake nào của Phase 1–2, Phase 3 mở rộng DTO tương thích ngược (có giá trị mặc định) và tách 4 Gateway interface độc lập:
- `android/app/src/main/java/com/veque/android/feature/payments/PaymentDtos.kt` & `PaymentGateway.kt` (`U11`)
- `android/app/src/main/java/com/veque/android/feature/staff_finance/StaffFinanceModels.kt` & `StaffFinanceGateway.kt` (`N05`)
- `android/app/src/main/java/com/veque/android/feature/staff_trips/StaffTripManagementModels.kt` & `StaffTripManagementGateway.kt` (`N01`)
- `android/app/src/main/java/com/veque/android/feature/staff_requests/StaffSeatConfirmGateway.kt` + `ConfirmSeatsRequest` trong `StaffRequestModels.kt` (`N06`, `N07`)
- Mở rộng tương thích ngược `MoneySummaryDto` / `BookingDetailDto` (`BookingDtos.kt`) và `StaffBookingDetailDto` (`StaffRequestModels.kt`).

Dev A code song song toàn bộ UI + ViewModel bằng Fake Gateway trong `src/test/`; Dev B hiện thực Backend (Chặng 3.1) và Repository thật + `Phase3DataModule.kt` (Chặng 3.2) mà không chạm vào màn hình hoặc `AppNavHost.kt`/`StaffNavGraph.kt`.

---

## 18. Phase 4 — Đề Nghị Đổi/Hủy & Phương Án Phiên Bản (`U13`, `N09`, `R02`, `R05`)

> **Đối chiếu DDL & Quyền thực tế (`schema.postgresql.sql`):**
> - **3 cờ quyền `operator_staff` dùng ở Phase 4:** `can_process_changes` (`N09`), `can_refund` (`N10`), `can_manage_trips` (`N01` hủy chuyến). Không dùng tên cũ `can_handle_changes` hay `can_record_refund`.
> - **`change_requests.kind`:** `CHANGE | CANCEL | OPERATOR_CANCEL` (không dùng `RESCHEDULE`).
> - **`change_requests.status`:** `PENDING | WAITING_CUSTOMER | ACCEPTED | REJECTED | WITHDRAWN` (không dùng `APPROVED`). Partial unique index `uq_open_change` bảo đảm tối đa 1 đề nghị `PENDING | WAITING_CUSTOMER` trên mỗi `booking_id`.
> - **`change_proposals`:** `cancellation_fee_vnd >= 0`, `refund_estimate_vnd >= 0`, `CHECK ((accepted_by IS NULL) = (accepted_at IS NULL))`, `CHECK ((replacement_booking_id IS NULL) = (replacement_quote_id IS NULL))`, FK ghép `(replacement_quote_id, replacement_booking_id) -> quotes(id, booking_id)`.
> - **Mọi khoản tiền** dùng số nguyên **`Long` / `BIGINT`** đơn vị VND; cấm `Float`/`Double`.

### Mã lỗi mới bổ sung ở Phase 4
| HTTP | `code` | Ý nghĩa |
|---|---|---|
| 409 | `OPEN_CHANGE_REQUEST_EXISTS` | Đơn đã có một đề nghị `PENDING` hoặc `WAITING_CUSTOMER` đang mở (`uq_open_change`). |
| 409 | `CHANGE_REQUEST_NOT_ACTIONABLE` | Trạng thái hiện tại của đề nghị không cho phép thao tác này (đã chốt/từ chối/rút, hoặc không đúng `version_no`). |
| 409 | `PROPOSAL_NOT_ACCEPTED` | Phương án mới nhất chưa được chủ đơn `ACCEPT` (ngoại lệ: `OPERATOR_CANCEL` có thể chốt hủy trực tiếp theo chính sách hoàn 100%). |
| 409 | `REPLACEMENT_BOOKING_INVALID` | Đơn thay thế không hợp lệ (không thuộc cùng khách, chưa `WAITING_CONFIRMATION`, thiếu quote `OFFERED` đã đồng ý, hoặc hành lý chưa `ACCEPTED` 100%). |
| 409 | `CROSS_OPERATOR_RESCHEDULE_NOT_ALLOWED` | Đổi chuyến chéo nhà xe khác (không hỗ trợ trong phạm vi MVP theo `DATABASE_DESIGN.md §4.5`). |
| 409 | `REFUND_EXCEEDS_OBLIGATION` | Số tiền hoàn vượt quá phần còn phải hoàn (`refundRemainingVnd`) của nghĩa vụ hoàn tiền. |
| 409 | `INSUFFICIENT_RECEIPT_BALANCE` | Số dư dương còn lại của các `payment_receipts` trên đơn không đủ để trừ bút toán `REFUND` / `TRANSFER_OUT`. |
| 409 | `DUPLICATE_REFUND_REFERENCE` | Trùng `(operator_id, method, dedupe_reference)` đã chuẩn hóa trên `refund_payments`. |
| 409 | `TRIP_NOT_CANCELLABLE` | Chuyến xe đã ở trạng thái `DEPARTED`, `COMPLETED` hoặc `CANCELLED`. |

### 18.1. `POST /bookings/{bookingId}/change-requests` (`U13` tạo đề nghị đổi/hủy)
- **Auth:** JWT (chủ sở hữu đơn; sai chủ → `404 NOT_FOUND`).
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `CREATE_CHANGE_REQUEST`.
- **Request (`CreateChangeRequestBody`):**
  ```json
  {
    "kind": "CANCEL",
    "reason": "Thay đổi lịch làm việc dịp Tết, cần hủy đơn.",
    "requestedTripId": null
  }
  ```
- **Validation & bất biến:**
  - `kind` ∈ `CANCEL | CHANGE` (chặn `OPERATOR_CANCEL` từ client).
  - `reason` trim `5..500` ký tự.
  - `requestedTripId` tùy chọn (chỉ dùng gợi ý cho `CHANGE`; nếu truyền thì phải tồn tại, `status = OPEN` và cùng `operator_id` với đơn gốc, khác nhà xe → `409 CROSS_OPERATOR_RESCHEDULE_NOT_ALLOWED`).
  - Đơn gốc phải ở `WAITING_CONFIRMATION | CONFIRMED`.
  - Bắt PostgreSQL `23505` trên `uq_open_change` → `409 OPEN_CHANGE_REQUEST_EXISTS`.
  - **Không thay đổi `bookings.status`, `seat_allocations` hay sổ tiền.**
- **201 Created:** `ChangeRequestDetailDto`.

### 18.2. `GET /bookings/{bookingId}/change-requests` (`U13` lịch sử & theo dõi hoàn tiền)
- **Auth:** JWT (chủ sở hữu đơn; sai chủ → `404 NOT_FOUND`).
- **200 OK (`CustomerChangeRequestsResponse`):** `{ fetchedAt, items: List<ChangeRequestDetailDto>, refundObligations: List<RefundSummaryDto>, refundPayments: List<RefundPaymentDto> }`.
  - `refundObligations` & `refundPayments` ở cấp response luôn bao gồm **toàn bộ** nghĩa vụ hoàn tiền của đơn (kể cả nghĩa vụ bổ sung `change_request_id = NULL` từ khoản thu đến muộn sau khi nghĩa vụ cũ đã `CLOSED`) và toàn bộ lịch sử chi hoàn tương ứng.
  - Trên đề nghị đã chốt hủy mới nhất (hoặc `OPERATOR_CANCEL` gần nhất), `item.refundObligation` ưu tiên nghĩa vụ đang `OPEN` (khớp với `BookingDetailDto.refundSummary`) và `item.refundPayments` gộp đầy đủ các lần chi hoàn của cả nghĩa vụ gốc lẫn nghĩa vụ bổ sung.

### 18.3. `POST /change-requests/{changeRequestId}/proposals/{proposalId}/respond` (`U13`, `R05`)
- **Auth:** JWT (chủ sở hữu đơn gốc; sai chủ → `404 NOT_FOUND`).
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `RESPOND_CHANGE_PROPOSAL`.
- **Request (`RespondChangeProposalRequest`):**
  ```json
  {
    "expectedRowVersion": 2,
    "action": "ACCEPT",
    "note": "Đồng ý mức phí hủy 100.000đ."
  }
  ```
- **Validation & xử lý:**
  - `action` ∈ `ACCEPT | REJECT | WITHDRAW`; `note` tùy chọn tối đa `300` ký tự.
  - `change_requests.row_version == expectedRowVersion` (`409 VERSION_CONFLICT`), `status == 'WAITING_CUSTOMER'` (`409 CHANGE_REQUEST_NOT_ACTIONABLE`), và `proposalId` phải là `version_no` mới nhất.
  - `ACCEPT`: ghi `accepted_by = actorId`, `accepted_at = NOW()` trên `change_proposals`, tăng `change_requests.row_version + 1` (giữ `status = 'WAITING_CUSTOMER'`, đánh dấu `isLatestProposalAccepted = true` chờ nhân viên chốt nguyên tử `resolve-cancel` / `resolve-reschedule`).
  - `REJECT`: xóa dấu đồng ý `accepted_by = NULL`, `accepted_at = NULL` trên phương án, chuyển `change_requests.status = 'PENDING'`, `row_version + 1` để nhà xe lập phương án phiên bản mới.
  - `WITHDRAW`: xóa dấu đồng ý `accepted_by = NULL`, `accepted_at = NULL` trên phương án, chuyển `change_requests.status = 'WITHDRAWN'`, `row_version + 1` (khách rút đề nghị, giữ nguyên đơn/chỗ/tiền).
- **200 OK:** `ChangeRequestDetailDto`.

### 18.4. `GET /staff/change-requests?tripId=&status=&kind=` (`N09`)
- **Auth:** JWT + Staff `ACTIVE` (lọc theo phạm vi chuyến; truyền `tripId` ngoài phạm vi → `403 FORBIDDEN`).
- **Query params tùy chọn:** `tripId` (UUID), `status` (`PENDING | WAITING_CUSTOMER | ACCEPTED | REJECTED | WITHDRAWN`), `kind` (`CHANGE | CANCEL | OPERATOR_CANCEL`).
- **200 OK (`StaffChangeRequestsResponse`):** `{ fetchedAt, items: List<StaffChangeRequestItemDto> }`.

### 18.5. `GET /staff/change-requests/{changeRequestId}` (`N09`)
- **Auth:** JWT + Staff `ACTIVE` đúng phạm vi chuyến của đơn gốc (`403 FORBIDDEN` nếu ngoài phạm vi).
- **200 OK:** `StaffChangeRequestDetailDto` (gồm chi tiết đơn gốc, chính sách đổi/hủy đã chốt, `moneySummary`, toàn bộ `proposals`, `replacementBooking` nếu có, `refundObligation`, `refundPayments`, `myPermissions`).

### 18.6. `POST /staff/change-requests/{changeRequestId}/proposals` (`N09` lập phương án phiên bản mới)
- **Auth:** JWT + Staff `ACTIVE` có **`can_process_changes = true`** đúng phạm vi chuyến.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `CREATE_CHANGE_PROPOSAL`.
- **Request (`CreateChangeProposalRequest`):**
  ```json
  {
    "expectedRowVersion": 1,
    "cancellationFeeVnd": 100000,
    "terms": "Giữ lại phí hủy 100.000đ theo chính sách v1, hoàn thủ công phần còn lại.",
    "replacementBookingId": null,
    "replacementQuoteId": null
  }
  ```
- **Validation & bất biến:**
  - `change_requests.row_version == expectedRowVersion` (`409 VERSION_CONFLICT`), `status` ∈ `PENDING | WAITING_CUSTOMER` (`409 CHANGE_REQUEST_NOT_ACTIONABLE`).
  - `cancellationFeeVnd >= 0L`; với `kind == 'OPERATOR_CANCEL'` bắt buộc `cancellationFeeVnd == 0L` (`422 VALIDATION_ERROR` nếu `> 0`, vì nhà xe hủy chuyến áp dụng hoàn 100%); `terms` trim `5..1000` ký tự.
  - Nếu `kind == 'CHANGE'`: bắt buộc cặp `(replacementBookingId, replacementQuoteId)` khác `null` (`409 REPLACEMENT_BOOKING_INVALID` nếu thiếu/sai); đơn thay thế phải cùng `owner_id`, cùng `operator_id` (`409 CROSS_OPERATOR_RESCHEDULE_NOT_ALLOWED` nếu khác nhà xe), đang `WAITING_CONFIRMATION`, có `replacementQuoteId` `OFFERED` đã được khách `ACCEPT` và 100% hành lý `ACCEPTED`.
  - Nếu `kind == 'CANCEL' | 'OPERATOR_CANCEL'`: `replacementBookingId` và `replacementQuoteId` phải là `null`.
  - Backend tự tính `refundEstimateVnd` nhất quán từ `netFundsVnd`, `cancellationFeeVnd`, và `replacementQuote.totalVnd` (nếu đổi chuyến).
  - Chèn `change_proposals(version_no + 1)`, cập nhật `change_requests.status = 'WAITING_CUSTOMER'`, `row_version + 1`, ghi `audit_events`.
- **201 Created:** `StaffChangeRequestDetailDto`.

### 18.7. `POST /staff/change-requests/{changeRequestId}/reject` (`N09` từ chối đề nghị)
- **Auth:** JWT + Staff `ACTIVE` có **`can_process_changes = true`** đúng phạm vi chuyến.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `REJECT_CHANGE_REQUEST`.
- **Request (`RejectChangeRequestBody`):** `{ expectedRowVersion: Int, reason: String }` (`reason` trim `5..300` ký tự).
- **Xử lý:** chỉ khi `status` ∈ `PENDING | WAITING_CUSTOMER`; chuyển `status = 'REJECTED'`, `resolved_by = actorId`, `resolved_at = NOW()`, `row_version + 1`, ghi `audit_events`. Giữ nguyên chỗ và tiền đơn gốc.
- **200 OK:** `StaffChangeRequestDetailDto`.

---

## 19. Phase 4 — Chốt Hủy Đơn & Chốt Đổi Chuyến Nguyên Tử (`SD13`, `SD14`, `AT11`, `AT12`, `R04`)

### 19.1. `POST /staff/change-requests/{changeRequestId}/resolve-cancel` (`SD13`, `AT11`)
- **Auth:** JWT + Staff `ACTIVE` có **`can_process_changes = true`** đúng phạm vi chuyến.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `RESOLVE_CANCEL_REQUEST`.
- **Request (`ResolveCancelRequest`):**
  ```json
  {
    "expectedRowVersion": 3,
    "proposalId": "<uuid-latest-accepted-proposal-or-null-for-OPERATOR_CANCEL>",
    "reason": "Chốt hủy theo phương án khách đã đồng ý."
  }
  ```
- **Thứ tự khóa & 5 bước nguyên tử trong 1 PostgreSQL transaction:**
  `operation_requests` → `change_requests FOR UPDATE` → `trips FOR UPDATE` → `bookings FOR UPDATE` → `seat_allocations FOR UPDATE`.
  1. Kiểm tra `row_version == expectedRowVersion` (`409 VERSION_CONFLICT`), `kind` ∈ `CANCEL | OPERATOR_CANCEL` (`409 CHANGE_REQUEST_NOT_ACTIONABLE`). Nếu `kind == 'CANCEL'`, bắt buộc `status == 'WAITING_CUSTOMER'` (`409 CHANGE_REQUEST_NOT_ACTIONABLE` nếu ở `PENDING`/đã kết thúc) và `proposalId` là phương án mới nhất có dấu đồng ý hợp lệ của chủ đơn (`409 PROPOSAL_NOT_ACCEPTED`). Nếu `kind == 'OPERATOR_CANCEL'`, cho phép `status` ∈ `PENDING | WAITING_CUSTOMER` và **cố định `retained_fee = 0`** (chặn mọi phương án có `cancellationFeeVnd > 0`).
  2. Nếu có `seat_allocations(status = 'ACTIVE')` → chuyển sang `RELEASED`, `released_at = NOW()` (giải phóng đúng 1 lần; nếu đơn đã `CANCELLED` từ `cancelTrip` thì không giải phóng lại).
  3. Cập nhật `bookings.status = 'CANCELLED'` (nếu chưa hủy), `change_requests.status = 'ACCEPTED'`, `accepted_proposal_id`, `resolved_by`, `resolved_at`, tăng `row_version` của các bản ghi được cập nhật.
  4. Tính `delta_vnd = retained_fee - current_due` (`retained_fee >= 0`; với `OPERATOR_CANCEL` luôn cố định `retained_fee = 0`). Nếu `delta_vnd != 0`, ghi `charge_entries(kind = 'CANCEL_ADJUSTMENT', delta_vnd)`.
  5. Khóa và đối soát toàn bộ `refund_obligations` của đơn theo `id ASC` (có tính số đã hoàn `refunded_vnd` và phần `OPEN` của các nghĩa vụ khác trên cùng đơn để không cộng trùng hay bỏ sót tiền thu muộn):
     - Nếu chưa tồn tại `refund_obligations` gắn `change_request_id` và `needed = MAX(net_funds - retained_fee - other_open_remaining, 0) > 0`: chèn mới (`status = 'OPEN'`).
     - Nếu đã tồn tại `refund_obligations` gắn `change_request_id` (ví dụ do `cancelTrip` tạo sẵn trước đó) → **tái sử dụng và đối soát lại `authorized_vnd = refunded_vnd + needed`** (không chèn trùng `UNIQUE(change_request_id)`): tăng/giảm khi còn `OPEN`, mở lại `OPEN` nếu đã `CLOSED` mà vẫn còn `needed > 0`, hoặc đóng `CLOSED`/`VOID` nếu `needed == 0`. Nếu bản ghi cũ là `VOID` mà vẫn còn `needed > 0`, tạo nghĩa vụ bổ sung (`change_request_id = NULL`, `status = 'OPEN'`). **Không tạo `refund_payments` (`BR09`).** Ghi `audit_events`.
- **200 OK:** `StaffChangeRequestDetailDto`.

### 19.2. `POST /staff/change-requests/{changeRequestId}/resolve-reschedule` (`SD14`, `AT12`, `R04`)
- **Auth:** JWT + Staff `ACTIVE` có **`can_process_changes = true`** đúng phạm vi **cả chuyến cũ và chuyến mới**.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `RESOLVE_RESCHEDULE_REQUEST`.
- **Request (`ResolveRescheduleRequest`):**
  ```json
  {
    "expectedRowVersion": 3,
    "proposalId": "<uuid-latest-accepted-proposal>",
    "reason": "Chốt đổi sang chuyến mới theo phương án khách đã đồng ý."
  }
  ```
- **Thứ tự khóa tăng dần chống deadlock:**
  `operation_requests` → `change_requests FOR UPDATE` → **2 `trips` theo `id ASC`** → **2 `bookings` theo `id ASC`** → các `payment_receipts` nguồn theo `id ASC` → `refund_obligations` liên quan.
- **Bất biến nguyên tử (bất kỳ bước nào lỗi → `ROLLBACK` toàn bộ, chỗ cũ & tiền cũ còn nguyên):**
  1. Kiểm tra trong transaction sau khi khóa `change_requests FOR UPDATE`: `row_version == expectedRowVersion` (`409 VERSION_CONFLICT`), **`kind == 'CHANGE'`** (`409 CHANGE_REQUEST_NOT_ACTIONABLE`), và **`status == 'WAITING_CUSTOMER'`** (`409 CHANGE_REQUEST_NOT_ACTIONABLE` — chặn `WITHDRAWN`, `REJECTED`, `ACCEPTED`, `PENDING` kể cả khi bản ghi `change_proposals` cũ vẫn còn dấu `accepted_at`). Tiếp theo kiểm tra `proposalId` là `version_no` mới nhất của đề nghị này đã được chủ đơn `ACCEPT` (`409 PROPOSAL_NOT_ACCEPTED`), có `replacementBookingId` & `replacementQuoteId` cùng `owner_id`, cùng `operator_id` (`409 CROSS_OPERATOR_RESCHEDULE_NOT_ALLOWED`).
  2. Kiểm tra điều kiện `N07` cho đơn thay thế (trừ phần tiền đang chuyển sang): chuyến mới `OPEN`, đơn mới `WAITING_CONFIRMATION`, hành lý `ACCEPTED` 100%, quote đã đồng ý, đủ sức chứa (`409 INSUFFICIENT_CAPACITY`).
  3. Ghi `charge_entries(kind = 'CHANGE_ADJUSTMENT')` đưa `due_old` về đúng `cancellation_fee_vnd`.
  4. Tính phần tiền có thể chuyển từ đơn cũ `transferable = MAX(net_funds_old - retained_fee - reserved_open_refunds, 0)` theo từng `receipt_id` còn số dư dương, và **chỉ chuyển tối đa phần còn thiếu trên đơn mới**: `new_remaining_vnd = MAX(new_due_vnd - new_net_funds_vnd, 0)`, **`transfer_amount = MIN(transferable, new_remaining_vnd)`** *(ví dụ: đơn mới giá `1.000.000đ` đã nhận `600.000đ` → `new_remaining_vnd = 400.000đ`; nếu `transferable = 900.000đ` thì chỉ chuyển `400.000đ`, còn lại `500.000đ` giữ ở đơn cũ để lập nghĩa vụ hoàn ở bước 8)*.
  5. Chuyển tiền bằng **cặp bút toán `fund_postings` cân bằng** trên cùng `movement_key`, cùng `receipt_id`, cùng `change_request_id`: `TRANSFER_OUT (-x)` ở đơn cũ và `TRANSFER_IN (+x)` ở đơn mới (**không tạo `payment_receipts` mới**).
  6. Kiểm tra điều kiện trả trước của đơn mới sau chuyển tiền (`409 PREPAY_NOT_MET` nếu thiếu).
  7. Giải phóng `seat_allocations` đơn cũ (`ACTIVE → RELEASED`) và chèn `seat_allocations(ACTIVE, confirmation_code mới)` cho đơn mới; đơn cũ → `CANCELLED`, đơn mới → `CONFIRMED`, `change_requests` → `ACCEPTED`.
  8. Nếu `remaining_excess = transferable - transfer_amount > 0`: tạo `refund_obligations(OPEN)` gắn đơn cũ cho phần dư (**không vừa chuyển vừa hoàn cùng một khoản tiền**). Ghi `audit_events`.
- **200 OK:** `StaffChangeRequestDetailDto`.

---

## 20. Phase 4 — Hoàn Tiền Thủ Công (`N10`, `SD15`, `AT11`) & Nhà Xe Hủy Chuyến (`N01`, `SD16`, `AT12`)

### 20.1. `GET /staff/refund-obligations?tripId=&status=` (`N10`)
- **Auth:** JWT + Staff `ACTIVE` (lọc theo phạm vi chuyến; `tripId` ngoài phạm vi → `403 FORBIDDEN`).
- **Query params tùy chọn:** `tripId` (UUID), `status` (`OPEN | CLOSED | VOID`).
- **200 OK (`StaffRefundObligationsResponse`):** `{ fetchedAt, items: List<StaffRefundObligationItemDto> }` (gồm `authorizedVnd`, `refundedVnd`, `refundRemainingVnd`, `status`, thông tin khách/đơn/chuyến, `payments`, `myPermissions`).

### 20.2. `POST /staff/refund-obligations/{obligationId}/payments` (`N10`, `SD15`, `AT11`)
- **Auth:** JWT + Staff `ACTIVE` có **`can_refund = true`** đúng phạm vi chuyến.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `RECORD_REFUND_PAYMENT`.
- **Request (`RecordRefundPaymentRequest`):**
  ```json
  {
    "amountVnd": 300000,
    "method": "BANK_TRANSFER",
    "referenceText": "VCB REFUND 231226 001",
    "recipientName": "Nguyễn Thị Hương",
    "recipientAccount": "1234567890",
    "paidAt": "2026-12-23T12:00:00Z"
  }
  ```
- **Validation & xử lý nguyên tử:**
  - `amountVnd > 0L`; `method` ∈ `BANK_TRANSFER | CASH`; `referenceText` trim `2..120` → chuẩn hóa `dedupeReference = trim().uppercase().replace(Regex("\\s+"), " ")`; `recipientName` trim `2..120`; `paidAt` ISO-8601 UTC.
  - Khóa `operation_requests` → `refund_obligations FOR UPDATE` → `bookings FOR UPDATE` → các `payment_receipts` nguồn theo `id ASC`.
  - Kiểm tra `obligation.status == 'OPEN'` và `amountVnd <= refundRemainingVnd` (`409 REFUND_EXCEEDS_OBLIGATION`).
  - Phân bổ bút toán âm `fund_postings(kind = 'REFUND', delta_vnd = -part, refund_payment_id = ...)` trên các `receipt_id` còn số dư dương ở booking đó (`409 INSUFFICIENT_RECEIPT_BALANCE` nếu tổng số dư không đủ).
  - Bắt SQLSTATE `23505` trên `UNIQUE(operator_id, method, dedupe_reference)` → `409 DUPLICATE_REFUND_REFERENCE`.
  - Nếu `refundRemainingVnd - amountVnd == 0`: cập nhật `refund_obligations.status = 'CLOSED'`, `row_version + 1`. **Không bao giờ giải phóng chỗ lần 2.** Ghi `audit_events`.
- **201 Created:** `StaffRefundObligationItemDto`.

### 20.3. `POST /staff/trips/{tripId}/cancel` (`N01`, `SD16`, `AT12`)
- **Auth:** JWT + Staff `ACTIVE` có **`can_manage_trips = true`** đúng phạm vi chuyến.
- **Headers:** `Idempotency-Key: <UUID>` (bắt buộc).
- **Operation type:** `CANCEL_TRIP`.
- **Request (`CancelTripRequest`):**
  ```json
  {
    "expectedRowVersion": 2,
    "reason": "Xe gặp sự cố kỹ thuật đột xuất, nhà xe chủ động hủy chuyến."
  }
  ```
- **Validation & xử lý nguyên tử:**
  - `reason` trim `5..300` ký tự; `row_version == expectedRowVersion` (`409 VERSION_CONFLICT`).
  - Chặn khi chuyến ở `DEPARTED | COMPLETED | CANCELLED` (`409 TRIP_NOT_CANCELLABLE`).
  - Khóa `operation_requests` → `trips FOR UPDATE` → toàn bộ `bookings` chưa kết thúc của chuyến theo `id ASC`.
  - Chuyển `trips.status = 'CANCELLED'`, `row_version + 1`.
  - Mọi `change_requests` đang `PENDING | WAITING_CUSTOMER` trên các đơn bị ảnh hưởng chuyển `WITHDRAWN` (tránh vi phạm `uq_open_change`).
  - Với mọi đơn `PENDING_REVIEW | NEEDS_EDIT | WAITING_CUSTOMER | WAITING_CONFIRMATION | CONFIRMED`:
    - Nếu có `seat_allocations(ACTIVE)` → chuyển `RELEASED`, `released_at = NOW()`.
    - Cập nhật `bookings.status = 'CANCELLED'`, `row_version + 1`.
    - Ghi `charge_entries(kind = 'CANCEL_ADJUSTMENT')` đưa `due_vnd = 0`.
    - Tạo `change_requests(kind = 'OPERATOR_CANCEL', status = 'PENDING', reason = request.reason)`.
    - Nếu `net_funds_vnd > 0`: tạo sẵn `refund_obligations(authorized_vnd = net_funds_vnd, status = 'OPEN', reason = 'Nhà xe hủy chuyến: ' + reason)` gắn `change_request_id` vừa tạo (khi nhân viên gọi `resolve-cancel` sau đó để đóng đề nghị `OPERATOR_CANCEL`, hệ thống **tái sử dụng** nghĩa vụ hoàn đã tạo này theo §19.1 bước 5, không tạo bản ghi thứ hai). **Không tạo `refund_payments`.**
  - Ghi `audit_events`.
- **200 OK (`CancelTripResponse`):**
  ```json
  {
    "tripId": "...",
    "tripCode": "DEMO-TRIP-1",
    "status": "CANCELLED",
    "rowVersion": 3,
    "affectedBookingCount": 2,
    "releasedSeatCount": 2,
    "createdOperatorCancelCount": 2,
    "createdRefundObligationCount": 1,
    "totalAuthorizedRefundVnd": 100000,
    "cancelledAt": "2026-12-23T12:05:00Z"
  }
  ```

### 20.4. Mở rộng tương thích ngược trên `BookingDetailDto` & `StaffBookingDetailDto`
Bổ sung 3 trường tùy chọn (`= null`) không làm gãy bất kỳ test Phase 1–3 nào:
- `activeChangeRequest: ChangeRequestSummaryDto? = null`
- `refundSummary: RefundSummaryDto? = null` (`obligationId`, `authorizedVnd`, `refundedVnd`, `refundRemainingVnd`, `status`, `reason`, `createdAt`)
- `tripCancellationReason: String? = null`

---

## 21. Hợp Đồng Route, Dọn Tab `Kế Hoạch` & Gateway Android Phase 4

### 21.1. Route Android Phase 4 (Dev A chốt chi tiết wireframe ở `AB4.3`)
- **Dọn phạm vi:** gỡ `CustomerTab.PLANNING` khỏi `VeQueScaffold.kt` và `ROUTE_PLANNING` khỏi `AppNavHost.kt` (giữ đúng 3 tab khách: **Tìm chuyến**, **Chuyến của tôi**, **Tài khoản**).
- **Khách:** `bookings/{bookingId}/change/new`, `bookings/{bookingId}/change`.
- **Nhà xe:** `staff/changes`, `staff/changes/{changeRequestId}`, nâng cấp `staff/finance` gồm 3 phân mục (**Thu tiền `N05`** · **Đổi/Hủy `N09`** · **Hoàn tiền `N10`**), và nút **Hủy chuyến** trên `staff/trips/{tripId}`.
- **Cờ `savedStateHandle` refresh:** `refresh_change_requests`, `refresh_staff_changes`, `refresh_staff_refunds`, `refresh_staff_trips`, `refresh_staff_trip_detail`, `refresh_bookings`.

### 21.2. Skeleton DTO & Gateway Interfaces (Dev B tạo sẵn ở Chặng 4.0)
- `android/app/src/main/java/com/veque/android/feature/change/ChangeDtos.kt` & `ChangeGateway.kt` (`U13`)
- `android/app/src/main/java/com/veque/android/feature/staff_changes/StaffChangeModels.kt` & `StaffChangeGateway.kt` (`N09`)
- `android/app/src/main/java/com/veque/android/feature/staff_finance/StaffRefundModels.kt` & `StaffRefundGateway.kt` (`N10`)
- Mở rộng `StaffTripManagementModels.kt` (`CancelTripRequest`, `CancelTripResponse`) & `StaffTripManagementGateway.kt` (`cancelTrip` có default stub để tương thích ngược Phase 3 tests).
- Mở rộng tương thích ngược `BookingDtos.kt` (`BookingDetailDto`) & `StaffRequestModels.kt` (`StaffBookingDetailDto`).

Dev A code song song toàn bộ UI + ViewModel bằng Fake Gateway trong `src/test/`; Dev B hiện thực Backend (Chặng 4.1) và Repository thật + `Phase4DataModule.kt` (Chặng 4.2) mà không chạm màn hình/navigation.
