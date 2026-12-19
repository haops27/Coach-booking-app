# API Contract — Về Quê · Phase 0

Ngày: 18/12/2026. Áp dụng cho Android Kotlin/Compose và backend Kotlin/Ktor theo [kế hoạch hai thành viên](../IMPLEMENTATION_PLAN_2_MEMBERS.md).

## 1. Trạng thái triển khai

**Endpoint chạy ở Phase 0: `GET /health`.** JWT, rate limit, error handler, transaction, idempotency và audit được cung cấp ở tầng nền tảng. Chưa có API đăng nhập/đăng ký, CRUD chuyến, đặt chỗ, thu tiền, đổi/hủy. Các ví dụ nghiệp vụ bên dưới là hợp đồng cho các phase tiếp theo, không phải endpoint đã mở.

Base URL phát triển mặc định `http://localhost:8080`; emulator dùng `http://10.0.2.2:8080`. Điện thoại thật dùng IP LAN của máy chạy backend cùng Wi-Fi. Android cấu hình qua Gradle property `API_BASE_URL`; không sửa source để đổi IP. HTTP chỉ dành cho debug nội bộ; release dùng `RELEASE_API_BASE_URL` HTTPS. Giá trị release mặc định trỏ domain `.invalid` để tránh gọi nhầm một dịch vụ thật khi chưa cấu hình.

## 2. Quy ước dữ liệu

| Nội dung | Quy ước |
|---|---|
| Encoding | JSON UTF-8; request có body dùng `Content-Type: application/json` |
| ID | UUID dạng chuỗi; mã hiển thị vé/đơn là trường riêng |
| Tiền | JSON integer, Kotlin `Long`, PostgreSQL `BIGINT`, đơn vị VND; không dùng float/double |
| Phí chưa biết | `null`, không biến thành 0 hoặc cho đồng ý tổng chưa hoàn chỉnh |
| Thời điểm | ISO-8601 UTC, ví dụ `2026-12-23T01:30:00Z`; client hiển thị `Asia/Ho_Chi_Minh` |
| Ngày chưa có giờ | `YYYY-MM-DD`; kế hoạch chưa biết ngày dùng `null`, không tự lấy hôm nay |
| Phiên bản | `expectedRowVersion` cho đối tượng đã có; quote/revision ID khi thao tác phụ thuộc phiên bản |
| Quyền | Principal lấy từ JWT được xác minh và quyền hiện hành trong DB; không tin `ownerId`/`role` do client chọn |
| Trạng thái | Tách booking/chỗ, duyệt hành lý, tiền và gửi/đồng bộ; enum nghiệp vụ theo DDL |

Không trả entity DB hoặc hash mật khẩu trực tiếp cho Android. Projection của khách và staff có thể khác nhau. Owner của Room dùng `authSubject`, không trộn với UUID `users.id` (actor ID của operation máy chủ).

## 3. Health check

```http
GET /health HTTP/1.1
Accept: application/json
```

Không cần Bearer token. Kết quả thành công khi kết nối database hoạt động:

```json
{"status":"ok","database":"up"}
```

HTTP **200**. Database không sẵn sàng trả HTTP **503**, theo error envelope ở mục 4. Không trả JDBC URL, username DB, exception, token hoặc thông tin credential. Health check không thay thế kiểm chứng schema/seed và không chứng minh các use case nghiệp vụ đã chạy.

## 4. Lỗi dùng chung

```json
{
  "code": "VALIDATION_ERROR",
  "message": "Vui lòng kiểm tra thông tin đã nhập.",
  "fieldErrors": {"requestedSeats": "Số chỗ phải lớn hơn 0."}
}
```

`fieldErrors` là object `Map<String,String>`; khi không có lỗi theo trường dùng `{}`. Android xử lý theo `code`/HTTP status, không so chuỗi `message` để quyết định nghiệp vụ.

| HTTP | Code tiêu chuẩn | Android AppError / hành vi |
|---|---|---|
| 400 / 422 | `VALIDATION_ERROR` | Validation, giữ nội dung nhập |
| 401 | `UNAUTHORIZED` | Unauthorized, đăng nhập lại khi có chức năng auth |
| 403 | `FORBIDDEN` | Forbidden, không tiếp tục thao tác ngoài quyền |
| 404 | `NOT_FOUND` | NotFound; không tiết lộ đối tượng ngoài quyền |
| 409 | `VERSION_CONFLICT` | VersionConflict, tải dữ liệu hiện hành |
| 409 | `KEY_PAYLOAD_CONFLICT` | VersionConflict, không gửi payload mới bằng key cũ |
| 409 | `INSUFFICIENT_CAPACITY`, `QUOTE_NOT_ACCEPTED`, `LUGGAGE_NOT_ACCEPTED` | BusinessRule, hiển thị bước cần xử lý |
| 429 | `RATE_LIMITED` | BusinessRule, tôn trọng `Retry-After` |
| 500 / 503 | `SERVER_FAILURE` / `SERVICE_UNAVAILABLE` | ServerFailure, thông điệp chung không có nội dung exception |
| Không có HTTP response | — | Connectivity; với lệnh ghi đã gửi phải xem là chưa xác định kết quả |

Danh sách code cho nghiệp vụ là phần chốt trước để hai bên dùng thống nhất; Phase 0 chỉ cung cấp handler chung và lỗi từ core, chưa có tất cả route sinh các lỗi này.

## 5. Phiên đăng nhập và thiết bị

- Request cần xác thực dùng `Authorization: Bearer <access-token>`; không đưa token vào query string. `/health` không gửi token.
- Client không tự retry lệnh POST khi gặp timeout. Không tự theo redirect mang token sang host khác.
- Phase 0 giữ token trong RAM. Sau process death, cần đăng nhập lại ở Phase 1; nháp và pending operation giữ trong Room theo `ownerAuthSubject` và chỉ cùng chủ mới được mở tiếp.
- `SessionStore` tăng generation khi login/logout; request giữ `SessionStamp` lúc bắt đầu. Loại bỏ phản hồi của generation cũ trước khi phát UI/cache. Logout không xóa bằng chứng operation chưa rõ kết quả; dữ liệu đó được cô lập theo owner.
- Repository ở phase sau phải lấy owner từ session hiện hành, không lấy tùy ý từ UI. DAO có owner trong tất cả khóa/truy vấn dữ liệu riêng; DAO không phải cổng được UI gọi trực tiếp.

## 6. Idempotency và transaction

Các lệnh ghi nghiệp vụ trong phase sau dùng:

```http
Idempotency-Key: 3c507355-53dd-44f1-b065-caf024d931d4
```

1. Client tạo UUID và lưu payload/key vào `pending_operations` **trước** gửi. Cùng command chỉ prepare một lần.
2. Server lấy actor từ principal; route chọn operation type và canonical payload nghiệp vụ có phiên bản/ID đích. Tính SHA-256 phía server, không tin hash từ client.
3. Uniqueness: `(actor_id, operation_type, client_key)`. Cùng key + cùng payload trả lại kết quả đã commit; payload khác trả 409.
4. Kiểm tra quyền cả khi replay; người vừa bị thu hồi quyền không được đọc lại dữ liệu nhờ key cũ.
5. Ghi nghiệp vụ, audit và kết quả operation cùng một transaction. Callback có thể bị retry: không gọi ngân hàng, gửi tin nhắn hoặc tạo tác dụng ngoài DB trong callback.
6. `40001`/`40P01` rollback và thử lại toàn transaction tối đa 3 lần mặc định. Giữ nguyên key. Thứ tự khóa chung: operation → trip IDs tăng dần → booking IDs tăng dần → receipt IDs tăng dần; mọi code nghiệp vụ liên quan phải dùng cùng thứ tự.
7. JSON canonical sắp key object, giữ thứ tự array và chuẩn hóa số; route phải serialize các default DTO nhất quán trước khi gọi core. Không hash access token/password như payload nghiệp vụ.
8. Timeout sau gửi là `UNKNOWN`. API `GET /operations/{type}/{key}` sẽ được thêm ở phase nghiệp vụ; Phase 0 mới có dịch vụ nền và test, chưa công bố route lookup.

`expectedRowVersion` không bắt buộc với tạo đối tượng mới chưa có version; không dùng giá trị giả 0 để thỏa một trường hình thức. Giá/tiền/chỗ do PostgreSQL và service quyết định, không từ Room.

## 7. Auth, CORS và log ở Phase 0

- Cài JWT verifier, issuer/audience/secret từ cấu hình. Chưa có token issuance/login route; bảng credential seed phục vụ Phase 1.
- Đăng ký rate limiter riêng `login` và `group-invite`. Route tương ứng ở Phase 1/4 phải được bọc limiter; chỉ đăng ký plugin không đồng nghĩa các endpoint chưa tồn tại đã được kiểm thử chống abuse.
- CORS chỉ allow các origin đã cấu hình; không dùng wildcard với credential. Android native không cần CORS, CORS không thay xác thực.
- Log request chỉ gồm trạng thái phản hồi; không log header, query, body, mật khẩu hay JWT. Audit chỉ dùng trường nghiệp vụ được cho phép, không tự log toàn bộ request.

## 8. Điểm tham chiếu kỹ thuật

- Phụ thuộc Compose: [Android Compose architecture](https://developer.android.com/develop/ui/compose/architecture).
- AGP 8.13 hỗ trợ Gradle 8.13, JDK 17: [Android Gradle plugin compatibility](https://developer.android.com/build/releases/agp-8-13-0-release-notes).
- Cấu hình limiter cần gắn vào route: [Ktor rate limiting](https://ktor.io/docs/server-rate-limit.html).

File request kiểm tra hiện tại: [phase0.http](postman_or_http/phase0.http).
