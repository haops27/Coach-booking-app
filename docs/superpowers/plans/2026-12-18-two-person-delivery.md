# Kế hoạch triển khai ứng dụng Về Quê cho 2 người

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. Đây là kế hoạch phân công cho hai thành viên; không tự triển khai ứng dụng chỉ từ việc lập kế hoạch này.

**Goal:** Có một bản Android chạy được luồng đặt chỗ hai phía để nộp ngày 23/12/2026, đồng thời có lộ trình hoàn thiện phần MVP còn lại.

**Architecture:** Một ứng dụng với hai khu vực Người dùng/Nhà xe; Compose → ViewModel → Repository → API. PostgreSQL dùng chung giữ quyền quyết định về quyền truy cập, báo giá và sức chứa; Room chỉ giữ nháp và thông tin thao tác cần phục hồi.

**Tech Stack:** Kotlin + Jetpack Compose theo yêu cầu người dùng; ViewModel/StateFlow, Navigation Compose, Room, HTTP client. Đề xuất backend FastAPI + PostgreSQL + psycopg nếu người 2 đã quen Python; chưa có yêu cầu bắt buộc backend và chưa có mã nguồn ứng dụng.

---

## 1. Ràng buộc và cách đọc kế hoạch

- Hôm lập kế hoạch: thứ Sáu **18/12/2026**, múi giờ Việt Nam. Hạn người dùng cung cấp: **thứ Tư tuần sau, 23/12/2026**; chưa có giờ nộp chính xác.
- Hai người, mỗi người **3–4 giờ/ngày**. Lịch mẫu tính 1 giờ tối 18/12, 3,5 giờ/ngày từ 19–22/12 và 3 giờ ngày 23/12: **18 giờ/người, tổng 36 giờ công**.
- Kế hoạch phải bắt đầu tối 18/12. Nếu không còn buổi này, chuyển 1 giờ đó vào khoảng dự phòng 4 giờ/ngày, không lấy thời gian kiểm thử để bù.
- Nếu phải nộp sáng 23/12, APK và tài liệu phải sẵn sàng tối 22/12; chuyển phần chuẩn bị báo cáo vào từng ngày, tăng lịch 19–22 lên tối đa 4 giờ/ngày. Phần 23/12 chỉ dùng để gửi bài và xử lý sự cố nhỏ.
- Ước lượng giả định cả hai đã biết công nghệ mình phụ trách và có máy chạy Android Studio/database. Nếu phải học từ đầu, 36 giờ công không đủ để cam kết luồng này.
- Các thời lượng bao gồm tự kiểm tra, đọc PR của nhau và tích hợp ngắn; không cộng thêm một buổi họp ngoài bảng.
- Tất cả công việc bên dưới **chưa thực hiện**. File mã nguồn được nêu là đường dẫn dự kiến tạo khi bắt đầu lập trình.

**Đánh giá phạm vi:** PRD có 26 use case, database có 33 bảng; không khả thi để hứa hoàn thành toàn bộ chất lượng MVP gốc trong ngân sách này. Kế hoạch trước hạn là **bản demo có phạm vi thu gọn**, chưa phải toàn bộ MVP. Việc thu gọn chưa được đối chiếu rubric môn học; nếu giảng viên bắt buộc đầy đủ PRD, cần thêm thời gian hoặc thống nhất lại phạm vi, không đánh dấu tính năng chưa làm là đã đạt.

Nguồn đối chiếu:

- [PRD và AT01–AT13](../../PRD.md).
- [Đặc tả 26 use case](../../USE_CASE_SPECIFICATION.md).
- [Thiết kế lớp](../../class-diagrams/CLASS_DESIGN.md).
- [Thiết kế cơ sở dữ liệu](../../database/DATABASE_DESIGN.md) và [DDL tham chiếu](../../database/schema.postgresql.sql).
- [Sequence diagram](../../diagrams/sequence/README.md).

## 2. Phạm vi trước ngày nộp

### 2.1. Luồng phải có để bản demo có ý nghĩa

1. Khách và nhân viên đăng nhập bằng tài khoản demo cấp sẵn; đăng xuất không để tài khoản khác xem dữ liệu riêng.
2. Khách tìm chuyến đã công bố theo nơi đi, nơi đến và ngày; xem điểm đón/trả, chính sách và giá cơ sở.
3. Khách nhập liên hệ, người đi cùng, số chỗ, hành lý; xem lại và gửi yêu cầu.
4. Nhà xe thấy đúng yêu cầu thuộc quyền, duyệt nội dung và phát hành báo giá đủ các khoản.
5. Khách xem tổng tiền, tiền trả trước bằng 0 và khoản còn trả; đồng ý phiên bản báo giá hiện hành.
6. Nhà xe xác nhận chỗ khi đã đủ điều kiện và còn sức chứa. Khách xem lại mã xác nhận trong danh sách của mình.
7. Dữ liệu vẫn còn sau mở lại app; gửi lại cùng thao tác không tạo trùng. Hai phiên tranh chỗ cuối chỉ có một phiên được xác nhận.

**Chính sách demo:** chỉ dùng chuyến `allow_cash_on_board=true`, `prepay_required=false`, `allow_bank_transfer=false`. Không ghi một giao dịch thu tiền giả để mở khóa xác nhận. Sau xác nhận, màn hình vẫn ghi số tiền còn phải trả khi lên xe. Giá/chính sách là dữ liệu giả lập đã công bố, không phải quy tắc thật của nhà xe.

### 2.2. Cắt bớt độ rộng, giữ đúng nghiệp vụ đã trình diễn

| Nội dung | Trước 23/12 | Giới hạn phải công bố |
|---|---|---|
| Tài khoản | Đăng nhập/đăng xuất, phân quyền thật ở API | Cấp sẵn; chưa đăng ký, quên mật khẩu, sửa hồ sơ |
| Tìm chuyến | Danh sách/tìm kiếm cơ bản, chi tiết từ database | Chuyến/tuyến/chính sách seed trước; chưa có màn quản lý chuyến |
| Đặt chỗ | Form nhiều người, số chỗ riêng, hành lý, nháp cục bộ | Chưa sửa revision sau gửi; không hiển thị nút sửa nếu chưa làm |
| Duyệt và báo giá | Chấp nhận toàn bộ rồi báo giá hoặc từ chối có lý do | Chưa nhận một phần hành lý, yêu cầu sửa hoặc thương lượng nhiều vòng |
| Khách phản hồi | Đồng ý báo giá hiện hành | Chưa có luồng yêu cầu sửa giá; không giả lập nút thành công |
| Tiền | Hiển thị khoản phải trả theo báo giá và trả khi lên xe | Chưa khai chuyển khoản, ghi nhận thu tiền, hoàn tiền |
| Xác nhận chỗ | Kiểm tra quyền/giá/hành lý/sức chứa trong transaction | Theo số lượng chỗ; chưa chọn ghế đánh số |
| Khi mất phản hồi | Giữ key, tra lại cùng thao tác và chỉ retry cùng payload | Chưa đồng bộ nền, chưa cache đầy đủ mọi màn hình |
| Kế hoạch và nhóm | Đưa vào phase sau | U03–U06 chưa hoàn thành |
| Đổi/hủy/cập nhật ngày đi | Đưa vào phase sau | U13, N08–N10 chưa hoàn thành |
| Chia sẻ/mở trình gọi | Chỉ thêm nếu phần bắt buộc đã đạt và còn thời gian | Không lấy thời gian kiểm thử sức chứa/phân quyền để làm |

### 2.3. Không được cắt để bù tiến độ

- Kiểm tra chủ đơn và quyền nhân viên tại API; không tin `ownerId`, `role` hoặc số chỗ còn lại do Android gửi.
- Tách “Đã gửi yêu cầu”, “Đã đồng ý báo giá” và “Chỗ đã xác nhận”.
- Tách khoản phải trả khỏi tiền thực nhận; tự khai không phải đã thanh toán.
- Transaction chống vượt sức chứa và chống lặp thao tác; không xác nhận chỗ từ cache.
- Không lưu mật khẩu/token trong log, Room hoặc source. Tiền dùng số nguyên VND.
- Không trình diễn dữ liệu mock như kết quả đã được backend lưu. Mock chỉ dùng khi xây UI và phải gỡ khỏi bản nộp.

## 3. Phân vai và quyền sở hữu mã nguồn

| Thành viên | Trách nhiệm chính | Sản phẩm chịu trách nhiệm | Người kiểm tra chéo |
|---|---|---|---|
| **Người 1 — Android** | Compose, điều hướng hai vai trò, ViewModel, repository Android, tích hợp API, nháp, build APK | Toàn bộ `android/`; các màn Người dùng và màn Nhà xe tối giản | Người 2 kiểm tra hợp đồng API, trạng thái và chạy APK |
| **Người 2 — API/Database** | Auth demo, phân quyền, truy vấn chuyến, đơn/review/quote, transaction xác nhận, idempotency, seed và test backend | Toàn bộ `backend/`; dữ liệu và hướng dẫn chạy API | Người 1 kiểm tra đáp ứng màn hình và chạy các ca ngoài quyền |
| **Cả hai** | Chốt contract, tích hợp, chạy hai vai trò, báo cáo đóng góp, demo | `docs/api/`, `docs/testing/`, `docs/demo/` | Mỗi đầu việc có một người chốt, tránh cùng sửa một file |

**Lý do phân như vậy:** cả hai actor dùng chung app, model và API. Với hạn ngắn, chia cứng một người làm toàn bộ khách và một người làm toàn bộ nhà xe sẽ dễ trùng phần nền tảng và bỏ sót transaction chung. Người 2 vẫn chịu trách nhiệm luồng Nhà xe, còn người 1 dựng màn Compose của luồng đó dựa trên contract đã chốt. Nếu rubric yêu cầu cả hai trực tiếp viết Android, người 2 nhận `StaffRequestsScreen.kt` và `StaffRequestDetailScreen.kt`, người 1 nhận tương đương thời gian viết hướng dẫn/demo của người 2; phải cân lại lịch trước khi chuyển việc.

### Quy ước làm việc

- Nhánh tích hợp `main` luôn build được. Nhánh công việc dùng `codex/android-<task>` và `codex/api-<task>`; merge sau khi bên kia kiểm tra phần ảnh hưởng.
- Không sửa đồng thời file Gradle/navigation chung: người 1 sở hữu. Không tự sửa schema nghiệp vụ khác tài liệu: người 2 lập migration và ghi lý do.
- Mỗi ngày bàn giao một kết quả chạy được; không đợi đến 22/12 mới ghép hai phần.
- Mỗi PR ghi: việc đã làm, cách kiểm tra, ảnh/kết quả, giới hạn còn lại. Commit theo một việc hoàn chỉnh.
- Nếu API chưa xong, Android dùng fixture **đúng contract** trong test/debug. Không tạo thêm định dạng DTO riêng để làm UI nhanh.

## 4. Lựa chọn kỹ thuật và cấu trúc dự kiến

### 4.1. Các quyết định ở Phase 0

- Android: Kotlin + Compose, một module app; ViewModel phát `StateFlow`, Composable nhận state và phát event. Cách chia này theo [Compose UI architecture](https://developer.android.com/develop/ui/compose/architecture).
- Dùng Material có sẵn, DI bằng constructor/container nhỏ; chưa dựng design system, nhiều module, animation hay generator.
- Chọn một HTTP client quen thuộc; đề xuất Retrofit. Chốt phiên bản tương thích với template Android Studio, ghi vào version catalog ngay khi khởi tạo, không nâng giữa sprint.
- Đề xuất API FastAPI + psycopg và PostgreSQL. Chỉ chọn nếu người 2 đã quen; nếu có framework quen hơn, thay adapter/framework trong Phase 0 và giữ nguyên contract/nghiệp vụ. Không dành sprint này để học một backend mới.
- Auth demo: endpoint đăng nhập xác minh hash mật khẩu bằng thư viện, phát access token có hạn; API kiểm tra chữ ký/hạn token và quyền từ database. Có thể dùng PyJWT + pwdlib theo [hướng dẫn FastAPI](https://fastapi.tiangolo.com/tutorial/security/oauth2-jwt/). Không tự viết thuật toán hash hay token.
- Với tài khoản cấp sẵn, hash được cấu hình phía server ngoài Git và ánh xạ vào `users.auth_subject`; không thêm mật khẩu vào bảng `users`. Tạo file mẫu chỉ chứa tên biến, seed account dùng môi trường demo. Cơ chế này không được mô tả là một hệ thống đăng ký đầy đủ.
- Token Android giữ trong bộ nhớ; sau khi đóng tiến trình yêu cầu đăng nhập lại. Nháp và operation được lưu theo user ID và chỉ truy cập lại sau xác thực cùng chủ. Đây là giới hạn phiên demo, không cần lưu token không an toàn để giữ đăng nhập.
- Import DDL 33 bảng đã thiết kế vào **database demo mới**; chỉ xây API cho các bảng cần trong luồng. Các bảng còn trống không có nghĩa tính năng đã triển khai. Transaction phải commit/rollback rõ, theo [tài liệu psycopg](https://www.psycopg.org/psycopg3/docs/basic/transactions.html); dùng bản ổn định tương thích, không lấy bản dev chỉ vì trang tài liệu có nhãn dev.
- Kiểm thử trên emulator và máy API cùng môi trường đã cấu hình. Bản dùng mạng phải có HTTPS; nếu chỉ kịp HTTP trên loopback môi trường debug, ghi rõ NFR06 chưa đạt, chỉ cho phép trong cấu hình debug và không phát hành như bản vận hành thật.

### 4.2. Bản đồ file

Các đường dẫn là đề xuất cho project mới, không phải file hiện có. Package tạm dùng `com.example.veque`; chốt ở Phase 0.

| File/thư mục dự kiến | Chủ trì | Trách nhiệm |
|---|---|---|
| `android/settings.gradle.kts`, `android/gradle/libs.versions.toml`, `android/app/build.gradle.kts` | 1 | Khởi tạo project và khóa dependency |
| `android/app/src/main/java/com/example/veque/MainActivity.kt` | 1 | Điểm vào Compose |
| `android/app/src/main/java/com/example/veque/app/AppNavHost.kt`, `AppContainer.kt` cùng thư mục | 1 | Điều hướng theo session, lắp dependency |
| `android/app/src/main/java/com/example/veque/core/network/ApiClient.kt`, `ApiError.kt` | 1 | Transport và lỗi có kiểu |
| `android/app/src/main/java/com/example/veque/core/session/SessionStore.kt` | 1 | Principal, logout, generation chặn phản hồi phiên cũ |
| `android/app/src/main/java/com/example/veque/core/local/AppDatabase.kt`, `DraftEntity.kt`, `PendingOperationEntity.kt`, `LocalDao.kt` | 1 | Nháp và key theo chủ tài khoản |
| `android/app/src/main/java/com/example/veque/core/operation/OperationCoordinator.kt` | 1 | Prepare một key, execute/lookup/retry cùng key |
| `android/app/src/main/java/com/example/veque/feature/auth/LoginScreen.kt`, `AuthViewModel.kt`, `AuthRepository.kt` | 1 | Login/logout và điều hướng |
| `android/app/src/main/java/com/example/veque/feature/trips/TripListScreen.kt`, `TripDetailScreen.kt`, `TripViewModel.kt`, `TripRepository.kt` | 1 | Tìm/xem chuyến |
| `android/app/src/main/java/com/example/veque/feature/booking/BookingFormScreen.kt`, `BookingDetailScreen.kt`, `MyBookingsScreen.kt`, `BookingViewModel.kt`, `BookingRepository.kt`, `BookingModels.kt` | 1 | Form, gửi đơn, xem giá, phản hồi và xem xác nhận |
| `android/app/src/main/java/com/example/veque/feature/staff/StaffRequestsScreen.kt`, `StaffRequestDetailScreen.kt`, `StaffViewModel.kt`, `StaffRepository.kt` | 1 | Danh sách và xử lý yêu cầu Nhà xe |
| `backend/app/main.py`, `config.py`, `db.py`, `auth.py`, `errors.py` | 2 | App, cấu hình, kết nối, xác thực và lỗi |
| `backend/app/routes/trips.py`, `bookings.py`, `staff.py`, `operations.py` | 2 | HTTP contract; không đặt toàn bộ nghiệp vụ trong router |
| `backend/app/services/booking_service.py`, `quote_service.py`, `seat_service.py`, `operation_service.py`, `authorization.py` | 2 | Giao dịch nghiệp vụ và phân quyền |
| `backend/app/schemas.py` | 2 | Request/response DTO; tách theo feature nếu quá lớn |
| `backend/scripts/seed_demo.py`, `backend/.env.example`, `backend/requirements.txt` | 2 | Dữ liệu mẫu, cấu hình không chứa bí mật và dependency đã pin |
| `backend/tests/test_booking_flow.py`, `test_authorization.py`, `test_idempotency.py`, `test_capacity.py` | 2 | Kiểm chứng tích hợp trên PostgreSQL riêng cho test |
| `android/app/src/test/java/com/example/veque/BookingViewModelTest.kt`, `SessionBoundaryTest.kt` | 1 | Trạng thái gửi và đổi tài khoản |
| `docs/api/contract.md`, `docs/api/examples.json` | 2, người 1 review | Payload, enum, lỗi, mẫu phản hồi |
| `docs/testing/DELIVERY_RESULTS.md`, `docs/demo/RUNBOOK.md`, `README.md` | 1 + 2 | Kết quả thật, cách chạy và trình diễn |

Không cần sinh đủ 98 lớp trong catalog trước khi có màn chạy. Triển khai các lớp cần cho phạm vi demo; ghi rõ model/flow nào vẫn là thiết kế.

## 5. Hợp đồng tích hợp phải chốt sớm

### 5.1. Endpoint tối thiểu

Tất cả đường dẫn dưới đây là đề xuất, cần ghi thống nhất trong `docs/api/contract.md` ở Phase 0.

| Endpoint | Quyền | Kết quả/nguyên tắc |
|---|---|---|
| `POST /auth/login` | Công khai, có giới hạn thử sai | Access token và user; sai thông tin trả lỗi chung |
| `GET /me` | Đăng nhập | Hồ sơ tối thiểu và quyền thực tế; khách không tự chọn role |
| `GET /trips?originId=&destinationId=&date=` | Công khai | Chuyến OPEN, summary và fetchedAt; ngày theo Asia/Ho_Chi_Minh |
| `GET /trips/{id}` | Công khai cho chuyến công bố | Stops, chính sách, giá cơ sở; không có dữ liệu khách |
| `POST /bookings` | Khách | Tạo booking + revision + người + hành lý + operation + audit trong transaction |
| `GET /bookings` | Khách | Chỉ đơn của principal hiện tại |
| `GET /bookings/{id}` | Chủ đơn hoặc staff có quyền/phân công | Projection đúng quyền, giá/trạng thái và phiên bản |
| `GET /staff/requests?tripId=` | Staff | Server tự lọc phạm vi, không tin filter để nới quyền |
| `POST /staff/bookings/{id}/review-offer` | Staff được duyệt | Một lệnh ghi review và báo giá khi nhận toàn bộ; hoặc từ chối có lý do. Hai khái niệm vẫn lưu riêng |
| `POST /bookings/{id}/quote-response` | Chủ đơn | Chấp nhận quote hiện hành; ghi acceptance và INITIAL_QUOTE đúng một lần |
| `POST /staff/bookings/{id}/confirm` | Staff được xác nhận | Kiểm tra và phân bổ chỗ nguyên tử; lỗi nếu giá cũ, thiếu điều kiện hoặc hết chỗ |
| `GET /operations/{type}/{key}` | Đúng actor tạo thao tác | Trạng thái/kết quả của chính thao tác đó; không để tra key của người khác |

`POST` nghiệp vụ dùng `Idempotency-Key`; body chứa expected version/quote/revision khi tác vụ cần. Server tính hash từ payload nghiệp vụ đã chuẩn hóa. Key cùng payload trả cùng kết quả, key cùng actor/type nhưng khác payload trả `409 KEY_PAYLOAD_CONFLICT`. Login không dùng kho operation nghiệp vụ.

### 5.2. Ví dụ nội dung phải thống nhất

```json
{
  "bookingId": "UUID",
  "code": "YEUCAU-001",
  "status": "WAITING_CONFIRMATION",
  "rowVersion": 3,
  "currentRevisionId": "UUID",
  "quote": {
    "id": "UUID",
    "versionNo": 1,
    "totalVnd": 300000,
    "prepayVnd": 0,
    "accepted": true
  },
  "luggageDecision": "ACCEPTED",
  "seatConfirmation": null,
  "money": {"dueVnd": 300000, "netFundsVnd": 0, "remainingVnd": 300000},
  "fetchedAt": "2026-12-21T10:00:00Z"
}
```

Đây là ví dụ cấu trúc DTO; giá trị `UUID` phải thay bằng UUID hợp lệ trong fixture chạy được. `quote`, `money` hoặc trường chưa có phải cho phép null theo contract; chưa biết phí không đổi thành 0. `remainingVnd` do server cung cấp từ nghiệp vụ tiền. Response confirm dùng cùng projection với `status=CONFIRMED`, thêm xác nhận chỗ; tiền còn trả vẫn 300.000 trong ví dụ trả khi lên xe.

Các mã lỗi cần cho UI: `VALIDATION_ERROR` (kèm field), `UNAUTHORIZED`, `FORBIDDEN`, `NOT_FOUND`, `VERSION_CONFLICT`, `QUOTE_NOT_ACCEPTED`, `LUGGAGE_NOT_ACCEPTED`, `INSUFFICIENT_CAPACITY`, `KEY_PAYLOAD_CONFLICT`. HTTP 401 yêu cầu đăng nhập lại, 403/404 không tiết lộ dữ liệu ngoài quyền, 409 yêu cầu tải trạng thái mới. Timeout sau gửi có thể là **chưa rõ kết quả**, không tự đánh dấu thất bại chắc chắn.

### 5.3. Bộ dữ liệu demo

- 2 khách, 1 nhân viên nhà xe A, 1 nhân viên nhà xe B để kiểm tra ngoài quyền; thông tin liên hệ giả.
- 2 nhà xe; các chuyến công bố có ngày sau ngày trình diễn, gồm chuyến còn nhiều chỗ, chuyến chỉ còn một chỗ và chuyến hết chỗ.
- Điểm đón/trả có thứ tự hợp lệ; chính sách mẫu rõ số chỗ trẻ em. Dùng một chính sách đơn giản cho buổi nộp, chẳng hạn mỗi hành khách demo dùng một chỗ, ghi rõ là quy tắc của chuyến mẫu.
- Kịch bản chính: một người lớn, hai trẻ em, ba kiện. Số chỗ không được suy ngầm từ số người trên mọi chuyến; form hiển thị theo chính sách.
- Mỗi lần reset phải chỉ thao tác database demo được đặt tên rõ, không xóa database người khác. Seed có thể chạy lại và không nhân đôi user/trip.

## 6. Lịch 6 phase trước hạn nộp

| Phase | Thời điểm | Người 1 | Người 2 | Mốc kết thúc |
|---|---|---:|---:|---|
| **0. Chốt phạm vi và contract** | Tối 18/12 | 1h | 1h | Contract và dữ liệu mẫu thống nhất |
| **1. Nền tảng và dữ liệu thật** | 19/12 | 3,5h | 3,5h | App đăng nhập và xem chuyến qua API |
| **2. Gửi và xử lý yêu cầu** | 20/12 | 3,5h | 3,5h | Khách gửi đơn; staff thấy và gửi báo giá |
| **3. Đồng ý và xác nhận chỗ** | 21/12 | 3,5h | 3,5h | Một luồng hai vai trò chạy đến xác nhận |
| **4. Tích hợp và kiểm thử trọng yếu** | 22/12 | 3,5h | 3,5h | Bản đóng băng tính năng, không còn lỗi chặn |
| **5. Đóng gói và trình diễn** | 23/12 | 3h | 3h | APK, hướng dẫn, báo cáo và demo |
| **Tổng** | | **18h** | **18h** | **36 giờ công**, chưa có quỹ làm P1 |

### Phase 0 — Chốt phạm vi và contract · 18/12

**Đầu vào:** đọc mục phạm vi PRD, trạng thái use case và transaction trong DATABASE_DESIGN; không thiết kế lại từ đầu.

**Người 1 — 1h**

- [ ] **A0.1 · 0,5h:** Ghi danh sách 8 màn trong `docs/api/contract.md`: Login, TripList, TripDetail, BookingForm, MyBookings, BookingDetail, StaffRequests, StaffRequestDetail. Hai màn chi tiết dùng nội dung theo state, không tách hàng chục màn.
- [ ] **A0.2 · 0,5h:** Chốt với người 2 request/response, enum, chính sách mẫu và đường kết nối; lập checklist demo trong `docs/demo/RUNBOOK.md`.

**Người 2 — 1h**

- [ ] **B0.1 · 0,5h:** Chọn framework đã quen, xác nhận PostgreSQL có thể chạy, chọn cách seed auth và kết nối emulator/API. Ghi lệnh chạy dự kiến trong `README.md`.
- [ ] **B0.2 · 0,5h:** Viết `docs/api/contract.md` và fixture `examples.json` cho bốn trạng thái: chờ duyệt, chờ khách, chờ xác nhận, đã xác nhận; người 1 đối chiếu ngay.

**Gate G0:** hai bên giải thích được cùng một payload; không còn hiểu khác “xác nhận” là gửi đơn hay có chỗ. Chốt giờ nộp chính xác trong runbook nếu đã được cung cấp. Nếu môi trường chưa chạy được, xử lý trước việc vẽ đẹp UI.

### Phase 1 — Nền tảng, đăng nhập, tìm chuyến · 19/12

**Phụ thuộc:** G0; Android không cần đợi toàn bộ backend để khởi tạo project, nhưng cuối ngày phải dùng API thật.

**Người 1 — 3,5h**

- [ ] **A1.1 · 1h:** Tạo project Compose, `AppNavHost`, `AppContainer`, UI theme tối thiểu; chạy màn trống trên emulator. Thiết lập INTERNET và cấu hình base URL qua build config.
- [ ] **A1.2 · 1h:** Làm `LoginScreen`, `AuthViewModel`, `SessionStore`, `ApiClient`; chuyển màn theo thông tin `/me`; logout xóa back stack và tăng generation của session.
- [ ] **A1.3 · 1h:** Làm `TripListScreen`, `TripDetailScreen`, `TripRepository`; loading/empty/error/retry; ngày hiển thị theo Việt Nam. Danh mục nơi đi/đến dùng seed đã thống nhất.
- [ ] **A1.4 · 0,5h:** Kết nối API thật cùng người 2; kiểm tra login sai, khách/nhân viên đúng role, xem chuyến; commit bản build được.

**Người 2 — 3,5h**

- [ ] **B1.1 · 1h:** Tạo `main.py`, `config.py`, `db.py`, requirements; import DDL vào database mới; viết `seed_demo.py`, cấu hình mẫu và tạo hash tài khoản demo.
- [ ] **B1.2 · 1h:** Làm `/auth/login`, `/me`, auth dependency và `authorization.py`; không lấy role từ request. Query user/staff active khi xử lý request.
- [ ] **B1.3 · 1h:** Làm truy vấn `/trips` và `/trips/{id}`; chỉ trả chuyến công bố, điểm đón/trả/chính sách đúng chuyến, không trả thông tin người đặt.
- [ ] **B1.4 · 0,5h:** Kết nối với APK; chạy API bằng tài khoản sai/đúng và token thiếu/hết hạn; sửa contract nếu cần và cập nhật fixture cùng lúc.

**Gate G1:** từ emulator, đăng nhập bằng tài khoản cấp sẵn, đọc chuyến thật; restart API không mất seed. Nếu chưa đạt, ngày 20 phải giải quyết trước và cắt phần trang trí, không làm thêm tính năng ngoài luồng.

### Phase 2 — Form và xử lý yêu cầu · 20/12

**Phụ thuộc:** G1; contract review/quote được giữ ổn định trước khi dựng màn staff.

**Người 1 — 3,5h**

- [ ] **A2.1 · 1,5h:** Làm `BookingFormScreen`, model form và ViewModel: liên hệ, stop, thêm/xóa người, số chỗ, kiện/mô tả hành lý, xem lại. Lỗi gắn trường; giữ nội dung khi lỗi, không đổi “chưa biết giá” thành 0.
- [ ] **A2.2 · 1h:** Thêm Room cho draft và pending operation; lưu theo owner. Khi gửi, tạo key một lần, lưu trước request; UI có trạng thái đang gửi/chưa rõ/đã tiếp nhận. Thử xoay màn và đóng mở tiến trình trong lúc nhập.
- [ ] **A2.3 · 0,5h:** Làm `StaffRequestsScreen` và phần đầu `StaffRequestDetailScreen`: xem khách/người/chỗ/đồ, nhận toàn bộ hoặc từ chối, nhập dòng báo giá hoàn chỉnh.
- [ ] **A2.4 · 0,5h:** Ghép `POST /bookings` và endpoint staff với người 2; xác minh mã yêu cầu chỉ xuất hiện sau phản hồi tiếp nhận và không bị hiển thị thành vé.

**Người 2 — 3,5h**

- [ ] **B2.1 · 0,75h:** Làm `operation_service.py` và lookup: key theo actor/type, hash payload, kết quả cùng transaction nghiệp vụ; kiểm tra quyền khi tra lại. Chọn transaction ngắn, không commit PROCESSING thành job nền chưa có cơ chế phục hồi.
- [ ] **B2.2 · 1h:** Làm tạo booking/revision/passengers/luggage, xác minh stop/policy đúng chuyến, ngày/số chỗ/người hợp lệ. Thêm list/detail khách và list staff trong phạm vi.
- [ ] **B2.3 · 1,25h:** Làm `review-offer`: khóa/check version, quyền review, ghi đủ luggage decisions; ACCEPTED mới cho báo giá có tổng bằng tổng dòng, prepay=0. REJECTED phải có lý do, không sinh quote. Ghi audit cùng transaction.
- [ ] **B2.4 · 0,5h:** Cùng người 1 chạy gửi đơn → staff đọc → báo giá. Thử gửi lại cùng key, cùng key khác payload, khách khác đọc đơn; ghi bằng chứng vào `DELIVERY_RESULTS.md`.

**Gate G2:** yêu cầu thật và báo giá thật tồn tại sau restart; không có allocation ở bước này. Nếu vượt 3,5h, đánh dấu phần chưa đạt và dừng bổ sung nhánh UI; không giả lập thành công để qua gate.

### Phase 3 — Đồng ý giá và xác nhận chỗ · 21/12

**Phụ thuộc:** G2. Đây là đường găng, ưu tiên trước các tính năng đẹp/dễ nhưng không hoàn tất được đơn.

**Người 1 — 3,5h**

- [ ] **A3.1 · 1h:** Hoàn thành `BookingDetailScreen`: các dòng phí, tổng, trả trước 0, còn trả, điều kiện; nút đồng ý gửi quote/version, lỗi phiên bản yêu cầu tải mới.
- [ ] **A3.2 · 1h:** Hoàn thiện màn staff và `StaffViewModel`: gửi review/quote, xác nhận chỗ, trạng thái loading, lỗi hết chỗ, quyền không đủ. Không dùng nút UI bị khóa để thay việc kiểm tra server.
- [ ] **A3.3 · 1h:** Làm `MyBookingsScreen`, hiển thị mã xác nhận sau confirm; thêm lookup/retry trong `OperationCoordinator`, khôi phục pending đúng chủ sau đăng nhập lại, loại bỏ phản hồi đến từ session generation cũ.
- [ ] **A3.4 · 0,5h:** Cùng người 2 chạy toàn bộ flow qua hai tài khoản; đóng app, mở và đăng nhập lại để kiểm tra danh sách/chi tiết vẫn đúng.

**Người 2 — 3,5h**

- [ ] **B3.1 · 0,75h:** Làm quote response: đúng chủ, đúng quote/revision hiện hành, chưa bị thay/thụt trạng thái; ghi acceptance và charge INITIAL_QUOTE đúng một lần, tăng version và audit.
- [ ] **B3.2 · 1,25h:** Làm `seat_service.py`: khóa trip và booking theo thứ tự cố định đã chọn, check staff/quote/review/cash policy/sức chứa; insert allocation + CONFIRMED + operation + audit cùng transaction. Conflict/deadlock rollback và retry có giới hạn với cùng key.
- [ ] **B3.3 · 1h:** Viết test integration tranh chỗ cuối bằng hai kết nối độc lập có barrier; test key lặp, quote chưa đồng ý và ngoài quyền. Chạy trên PostgreSQL thật, không dùng SQLite thay thế khóa/trigger.
- [ ] **B3.4 · 0,5h:** Tích hợp hai vai trò với người 1; kiểm tra `money.remainingVnd` vẫn là tiền còn phải trả sau confirm và không phát sinh receipt.

**Gate G3:** kịch bản chính hoàn thành trên Android và test tranh chỗ cuối đạt; ít nhất một đơn confirmed lưu bền vững. Nếu chưa đạt, ngày 22 chỉ sửa G3 và chuẩn bị bản nộp trung thực; không thêm U14 hoặc chức năng mới.

### Phase 4 — Tích hợp và kiểm thử trọng yếu · 22/12

**Mục tiêu:** đóng băng chức năng, tập trung các lỗi có thể làm sai dữ liệu hoặc demo không chạy.

**Người 1 — 3,5h**

- [ ] **A4.1 · 1h:** Test/sửa vòng đời, nháp, pending key, login lại, đổi tài khoản, phản hồi đến muộn; viết test ViewModel/session cho tình huống quan trọng, không snapshot-test mọi TextField.
- [ ] **A4.2 · 1h:** Chạy ma trận lỗi UI: rỗng/lỗi mạng/sai dữ liệu/hết chỗ/giá cũ; sửa nút gửi lặp, nhãn trạng thái và form bị mất dữ liệu.
- [ ] **A4.3 · 1h:** Chạy nghiệm thu cùng người 2 trên APK, quay một lượt dự phòng; cập nhật kết quả đạt/chưa đạt với ảnh hoặc log đã bỏ thông tin nhạy cảm.
- [ ] **A4.4 · 0,5h:** Build APK ứng viên, cài mới, ghi commit/build và đường dẫn artifact vào runbook; chuẩn bị phần báo cáo Android và ảnh màn hình.

**Người 2 — 3,5h**

- [ ] **B4.1 · 1h:** Chạy/sửa test ngoài quyền, gửi lặp, chỗ cuối; kiểm tra quote/review không hiện hành không được chốt và request lặp không tăng nghĩa vụ tiền.
- [ ] **B4.2 · 1h:** Giả lập mất phản hồi sau commit bằng test/fault injection chỉ ở môi trường test; tra operation rồi retry cùng key phải có đúng một booking/allocation. Không bật fault injection trong demo chính.
- [ ] **B4.3 · 1h:** Cùng người 1 chạy nghiệm thu, kiểm tra số bản ghi/audit database sau từng tác vụ và restart API.
- [ ] **B4.4 · 0,5h:** Hoàn thiện seed và lệnh setup từ đầu, báo cáo database/API; chuẩn bị cách chạy máy API khi trình diễn, kiểm tra đường mạng thực tế.

**Gate G4:** không còn crash chặn luồng, sai quyền, trùng đơn, sai tiền hoặc vượt chỗ. Ghi rõ trường hợp chưa kiểm thử; không dùng một video để thay kết quả chạy thử. Sau gate, chỉ nhận sửa lỗi.

### Phase 5 — Đóng gói, báo cáo và nộp · 23/12

**Người 1 — 3h**

- [ ] **A5.1 · 0,75h:** Cài APK trên môi trường trình diễn, chạy login → confirmed với người 2; kiểm tra số chỗ và nhãn tiền.
- [ ] **A5.2 · 0,75h:** Tổng hợp màn hình, kiến trúc, phần đóng góp; ghi giới hạn so với PRD và trạng thái các use case.
- [ ] **A5.3 · 0,5h:** Đóng gói APK và source theo rubric, ghi tên bản/commit, kiểm tra mở được file nộp. Nếu rubric yêu cầu APK ký riêng, thực hiện bằng khóa ngoài Git; không mặc định debug APK là đủ.
- [ ] **A5.4 · 1h:** Dự phòng lỗi đóng gói/cài đặt và nộp bài; không bắt đầu chức năng mới.

**Người 2 — 3h**

- [ ] **B5.1 · 0,75h:** Chạy demo hai vai trò cùng người 1, xác minh seed/endpoint/phiên bản đúng bản APK.
- [ ] **B5.2 · 0,75h:** Tổng hợp kết quả test, phần database/transaction/quyền và đóng góp cá nhân; chuẩn bị trả lời khi bị hỏi chống trùng/chống vượt chỗ.
- [ ] **B5.3 · 0,5h:** Kiểm tra người khác làm theo README khởi động được API/database; file cấu hình mẫu không chứa secret và tài khoản demo được hướng dẫn riêng.
- [ ] **B5.4 · 1h:** Dự phòng kết nối/môi trường, bàn giao gói backend và hỗ trợ nộp; không migrate dữ liệu hoặc đổi dependency sát giờ.

**Gate G5:** gói nộp mở được, APK cài được, backend có hướng dẫn tái chạy, có báo cáo đúng phạm vi thực tế. Giờ nộp sớm hơn lịch mẫu thì áp dụng điều chỉnh ở mục 1.

## 7. Phụ thuộc và nhịp bàn giao

```mermaid
flowchart LR
    G0[Contract và dữ liệu mẫu] --> A1[Android nền tảng]
    G0 --> B1[Auth và API chuyến]
    A1 --> G1[Login và xem chuyến thật]
    B1 --> G1
    G1 --> G2[Gửi đơn và báo giá]
    G2 --> G3[Đồng ý và xác nhận nguyên tử]
    G3 --> G4[Test và đóng băng]
    G4 --> G5[APK và bộ nộp]
```

- Sau B0.2, người 1 có thể dùng fixture để làm UI độc lập; cuối mỗi phase thay bằng API thật.
- B2.1 là tiền đề cho mọi command có tác động nghiệp vụ; không thêm chống trùng sau cùng khi đã viết bốn kiểu gửi khác nhau.
- B3.1 phải xong trước B3.2; chưa đồng ý giá thì không thể xác nhận. G3 phải xong trước cân nhắc tính năng thêm.
- Mỗi buổi dành phần cuối trong thời lượng đã ghi để gửi: commit, endpoint/màn hình mới, cách chạy và lỗi còn mở. Không bàn giao bằng câu “phần của mình xong rồi” khi người kia chưa chạy được.
- Blocker quá 30 phút: báo bên kia và thử một phương án nhỏ hơn trong cùng contract. Không âm thầm đổi backend/database giữa sprint.

## 8. Kiểm thử và tiêu chí nghiệm thu bản thu gọn

### 8.1. Ca kiểm thử bắt buộc

| ID | Thao tác | Kết quả phải chứng minh | Chủ trì / phase |
|---|---|---|---|
| T01 | Login đúng/sai; request thiếu/hết hạn token | Thành công đúng principal; lỗi không làm lộ mật khẩu/token | 2 / P1 |
| T02 | Khách tìm chuyến; filter không có kết quả | Đúng tuyến/ngày, có empty state, không tự đổi ngày | 1 / P1 |
| T03 | Nhập 1 người lớn, 2 trẻ em, 3 kiện; gửi rồi mở lại | Người/chỗ/đồ đúng policy, một yêu cầu chờ, chưa có allocation | 1+2 / P2 |
| T04 | Gửi cùng command hai lần; cùng key nhưng sửa payload | Một kết quả; payload khác bị từ chối, không thêm đơn | 2 / P2–4 |
| T05 | Staff khác nhà xe hoặc khách B đọc/ghi đơn A | API từ chối, không chỉ ẩn nút | 2 / P2–4 |
| T06 | Staff báo giá; khách đồng ý; nhân viên confirm | Đúng quote/review; CONFIRMED có allocation; còn tiền trả lên xe | 1+2 / P3 |
| T07 | Confirm khi chưa đồng ý quote hoặc quote/revision sai | Từ chối, không thay đổi chỗ/trạng thái/tiền | 2 / P3 |
| T08 | Hai phiên xác nhận hai đơn tranh một chỗ cuối | Một thành công, một lỗi rõ; tổng allocation không vượt capacity | 2 / P3–4 |
| T09 | Response bị mất sau khi server commit; tra rồi retry | Cùng mã đơn/kết quả, chỉ một allocation/acceptance/charge | 1+2 / P4 |
| T10 | Xoay màn, đóng tiến trình khi nhập; đăng nhập lại đúng chủ | Khôi phục nháp, không coi SavedState trong RAM là lưu bền vững | 1 / P2–4 |
| T11 | Logout A, login B khi A có operation hoặc request đang chạy | B không đọc/gửi tiếp dữ liệu A; response cũ không ghi vào UI B | 1+2 / P4 |
| T12 | Restart app/API, đọc lại đơn đã confirmed | Dữ liệu bền vững; vẫn hiển thị chỗ và tiền riêng | 1+2 / P4–5 |
| T13 | Nhập sai stop, số âm, ngày đã qua hoặc tổng quote sai | Server từ chối; form giữ dữ liệu và chỉ rõ lỗi | 2 / P2–4 |

Với kiểm thử có tiền, kiểm tra số bản ghi `charge_entries` sau lặp. Trong bản trả khi lên xe, `payment_receipts` không được tự sinh và `netFundsVnd` phải bằng 0.

### 8.2. Lệnh kiểm tra dự kiến khi đã có project

Chạy từ thư mục tương ứng, sau khi script/test ở các task đã được tạo:

```powershell
# Working directory: android/
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug

# Working directory: backend/, môi trường test riêng đã được cấu hình
python -m pytest tests/test_booking_flow.py tests/test_authorization.py tests/test_idempotency.py tests/test_capacity.py -q
```

Kỳ vọng: Gradle `BUILD SUCCESSFUL`; pytest không có failed/error. Test capacity cần hai transaction chạy đồng thời và dữ liệu test cô lập. Build thành công không thay cho T08/T09/T11 hoặc thử APK trên thiết bị.

### 8.3. Ánh xạ với nghiệm thu PRD

| AT trong PRD | Mục tiêu của bản nộp thu gọn |
|---|---|
| AT01 | Chưa làm kế hoạch/nhóm |
| AT02 | Kiểm tra đầy đủ theo chính sách demo |
| AT03 | Kiểm tra nhánh trả khi lên xe; chưa chứng minh nhánh trả trước |
| AT04 | Chưa làm khai và xác nhận chuyển khoản |
| AT05 | Bắt buộc kiểm tra tranh chỗ cuối |
| AT06 | Kiểm tra gửi/tra lại đúng key; chưa chứng minh offline đầy đủ mọi màn |
| AT07 | Kiểm tra từ chối version cũ; chưa làm vòng sửa phí/nhận một phần đồ trên UI |
| AT08 | Kiểm tra ngoài quyền ở API cho phạm vi đã có |
| AT09 | Chưa có cập nhật sự cố; gọi/chia sẻ chỉ là phần tùy thời gian |
| AT10 | Cho đặt một chiều độc lập; chưa có tính năng chiều quay lại riêng |
| AT11 | Chưa làm hủy/hoàn tiền |
| AT12 | Chưa làm đổi/hủy chuyến |
| AT13 | Kiểm tra nháp, process death, logout và đổi tài khoản |

Đây là **mục tiêu kiểm thử**, không phải kết quả đã đạt. Báo cáo usability ghi đúng số người/điều kiện đã thử; thử nội bộ 2 người không đủ để kết luận đạt UR01–UR08 theo mẫu PRD.

## 9. Phương án khi chậm tiến độ

| Dấu hiệu | Cách xử lý trong ngày | Điều không được làm |
|---|---|---|
| 19/12 chưa nối được Android/API | Dừng polish UI; hai người xử lý kết nối/login; kiểm tra base URL, token, cấu hình mạng và log không có secret | Tiếp tục toàn bộ bằng mock rồi gọi đó là đã tích hợp |
| 20/12 form quá nhiều màn | Gộp form + bước xem lại trong cùng màn; giới hạn policy demo rõ ràng | Bỏ người đi cùng/hành lý nhưng vẫn tuyên bố đáp ứng U09 |
| 21/12 chưa confirm được | Dành 22/12 sửa đường găng; bỏ mọi phần tùy chọn | Confirm cục bộ hoặc bỏ check đủ chỗ |
| Test dữ liệu trọng yếu vẫn lỗi | Ghi lỗi và trạng thái chưa đạt; trình diễn phần thực chạy được, đề nghị thêm thời gian nếu cần | Đánh dấu toàn bộ MVP hoàn thành hoặc che lỗi bằng seed confirmed |
| Không kịp HTTPS/môi trường ngoài máy dev | Trình diễn trên môi trường debug đã kiểm tra, công bố giới hạn; chuẩn bị video dự phòng và hướng dẫn tái chạy | Nói đã đạt bảo mật vận hành thật |
| Hạn nộp sáng 23/12 | Chốt bản nộp tối 22/12; đưa tài liệu vào từng buổi và tận dụng tối đa 4h/ngày | Dồn build và viết toàn bộ báo cáo sang sáng nộp |

Ưu tiên khi dư thời gian: sửa lỗi → làm rõ thông báo/trạng thái → thử thiết bị thứ hai → gọi/chia sẻ chủ động. Không thêm nhóm/đổi/hủy nửa vời vào ngày cuối.

## 10. Các phase hoàn thiện MVP sau bản nộp

Đây là backlog để hoàn thành phạm vi gốc; **không nằm trong 36 giờ trước 23/12**. Ước lượng là giờ công tổng hai người, chỉ lập lịch sau khi đo tốc độ thực tế của bản demo. Tổng dự kiến **64–100 giờ công bổ sung**; ở 6–8 giờ công/ngày của cả nhóm, khoảng 8–17 ngày làm việc, chưa kể nghỉ và sửa lỗi phát sinh.

| Phase | Người 1 — Android | Người 2 — API/Database | UC chính | Giờ công | Gate |
|---|---|---|---|---:|---|
| **6. Tài khoản, kế hoạch và nhóm** | Đăng ký, hồ sơ, kế hoạch chưa biết ngày, tạo/tham gia/rời/quản lý nhóm | Auth đầy đủ phù hợp môi trường, owner/group permission, mã mời, CRUD và member projection | U01–U06; hoàn thiện C01/C02 | 12–18 | AT01 đạt, chủ nhóm không xem tiền/lịch riêng thành viên |
| **7. Quản lý chuyến và thương lượng** | Màn tạo/sửa/công bố/đóng chuyến; sửa đơn trước confirm, nhận một phần đồ, phản hồi sửa giá | Policy/revision bất biến, review/luggage đầy đủ, quote version và vô hiệu thỏa thuận cũ; quản lý chuyến chưa gồm xử lý hủy tài chính | N01, N03/N04, U08–U10 | 10–16 | AT07 đầy đủ; thay số chỗ/đồ bắt duyệt và đồng ý lại |
| **8. Tiền trả trước và đối soát thu** | Khai chuyển khoản, màn thu tiền có quyền, lịch sử và số dư | Claims khác receipts; ALLOCATE/charge, chống trùng tham chiếu, điều kiện trả trước trong confirm | U11, N05; mở rộng N06/N07 | 10–16 | AT04 đạt; khai tiền không tự xác nhận tiền/chỗ |
| **9. Đổi/hủy và hoàn thủ công** | Yêu cầu, xem phương án, đồng ý/từ chối; staff đề xuất/chốt/ghi hoàn | ChangeService nguyên tử, khóa hai chuyến/đơn, charge adjustment, chuyển nguồn tiền, refund reservation/obligation/payment, hủy chuyến | U13, N09/N10, phần hủy N01 | 16–24 | AT11/AT12; đổi lỗi rollback chỗ cũ, không vừa chuyển vừa hoàn cùng nguồn |
| **10. Ngày đi, chia sẻ và offline đầy đủ** | Cập nhật chuyến, Intent chia sẻ/gọi, đặt chiều quay lại độc lập, cache có dấu thời gian, phục hồi cho mọi command | Trip updates theo quyền, projection cache, mở rộng lookup, đồng bộ owner/version | U12/U14, N08, FR07/FR10 | 8–14 | AT06/AT09/AT10/AT13 đầy đủ trong phạm vi MVP |
| **11. Nghiệm thu MVP gốc** | Regression UI, thiết bị/mạng, accessibility/usability, đóng gói | Regression đồng thời/quyền/tiền, deploy/config/backup, tài liệu | Toàn bộ | 8–12 | AT01–AT13 đạt; UR báo đúng kết quả; không còn lỗi trọng yếu |

Phụ thuộc: Phase 6 và 7 có thể đổi thứ tự theo ưu tiên; Phase 8 cần hợp đồng quote ổn định của Phase 7; Phase 9 cần sổ tiền Phase 8; Phase 10 có thể làm các phần độc lập sớm; Phase 11 chạy sau các phần P0. P1 như push, deep link, chọn ghế, báo cáo công đoàn chỉ xét sau Phase 11.

### Checklist backlog theo use case

| UC | Trước hạn | Phase hoàn thiện |
|---|---|---|
| C01 | Login tài khoản cấp sẵn | 6: auth đầy đủ theo lựa chọn nhà cung cấp |
| C02 | Logout, tách owner và response cũ | 6/10: mở rộng cho dữ liệu và command mới |
| U01 | Chưa làm | 6 |
| U02 | Chưa làm sửa hồ sơ | 6 |
| U03 | Chưa làm | 6 |
| U04 | Chưa làm | 6 |
| U05 | Chưa làm | 6 |
| U06 | Chưa làm | 6 |
| U07 | Tìm/chi tiết cơ bản | 10: cache đọc đầy đủ; lọc nâng cao là P1 |
| U08 | Gửi mới, key chống trùng | 7/10: sửa revision và offline đầy đủ |
| U09 | Nhập người/chỗ/đồ lần đầu | 7: sửa theo state, nhánh hành lý đầy đủ |
| U10 | Xem và đồng ý quote hiện hành | 7: yêu cầu sửa và nhiều phiên bản |
| U11 | Chưa làm | 8 |
| U12 | Danh sách/chi tiết đơn, xác nhận | 10: cập nhật ngày đi và cache |
| U13 | Chưa làm | 9 |
| U14 | Tùy thời gian, không hứa trước hạn | 10 |
| N01 | Chỉ seed, chưa có quản lý UI | 7 và 9 cho hủy chuyến |
| N02 | List/detail đúng quyền | 7/10: bổ sung trạng thái mới |
| N03 | Nhận toàn bộ hoặc từ chối | 7 |
| N04 | Báo giá hoàn chỉnh nhánh cơ bản | 7 |
| N05 | Chưa làm | 8 |
| N06 | Xác nhận nhánh trả khi lên xe | 8: nhánh trả trước |
| N07 | Quyền/giá/hành lý/sức chứa trong transaction | 8/9: tiền, đổi chuyến |
| N08 | Chưa làm | 10 |
| N09 | Chưa làm | 9 |
| N10 | Chưa làm | 9 |

## 11. Bộ sản phẩm nộp và checklist cuối

- [ ] APK đúng rubric, đã cài thử; ghi phiên bản và commit nguồn.
- [ ] Mã nguồn Android/API, dependency pin, cấu hình mẫu, lệnh build/chạy.
- [ ] DDL và seed demo; hướng dẫn cấp tài khoản demo và khởi động môi trường.
- [ ] README hướng dẫn tái lập; không có mật khẩu/token/khóa thật trong source.
- [ ] PRD, use case, sequence, ERD, class diagram đã có; phụ lục phân biệt thiết kế đầy đủ với phần đã triển khai.
- [ ] `DELIVERY_RESULTS.md`: từng T01–T13/AT liên quan có kết quả, bằng chứng, người chạy, phiên bản và lỗi chưa xử lý.
- [ ] `RUNBOOK.md`: trình tự khách gửi → staff báo giá → khách đồng ý → staff confirm → khách xem lại; kiểm tra chỗ cuối riêng; cách reset dữ liệu giả an toàn.
- [ ] Bảng đóng góp từng người dựa trên task/commit/test thực tế, không chỉ chia tên trên báo cáo.
- [ ] Video demo dự phòng; vẫn giữ hướng dẫn để chạy trực tiếp.
- [ ] Phần giới hạn nêu rõ tính năng chưa làm, trạng thái offline/auth/HTTPS và các UR chưa đo.

Kế hoạch này chưa thay đổi phạm vi trong PRD gốc và chưa tạo ứng dụng. Sau mỗi ngày, cập nhật checkbox và số giờ thực tế; chỉ đánh dấu gate đã qua khi có kết quả chạy tương ứng.
