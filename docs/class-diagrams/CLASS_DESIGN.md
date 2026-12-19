# Thiết kế lớp — Ứng dụng Android đặt vé xe khách

Phiên bản 1.0, ngày 18/12/2026. Phạm vi: MVP của [PRD](../PRD.md), [26 use case](../USE_CASE_SPECIFICATION.md), [sequence diagram](../diagrams/sequence/README.md) và [cơ sở dữ liệu 33 bảng](../database/DATABASE_DESIGN.md).

Đây là **thiết kế logic đề xuất**, chưa phải mã nguồn Android đã triển khai hoặc biên dịch. Ký pháp kiểu/phương thức dùng phong cách Kotlin để dễ chuyển sang code. Có thể chuyển sang Java nếu môn học yêu cầu; chưa chốt Compose hay XML/Fragment, thư viện HTTP, DI hoặc nhà cung cấp Auth.

## 1. Các tài liệu và sơ đồ

- [Trang xem 9 class diagram](index.html), [danh mục kèm ảnh](README.md).
- [Danh mục lớp, thuộc tính, phương thức và trách nhiệm](CLASS_CATALOG.md).
- [PlantUML toàn bộ mô hình](class-diagram-full.puml), [mô hình JSON](class-model.json).
- Mỗi sơ đồ có PNG, SVG và PlantUML riêng; cùng lớp xuất hiện nhiều lần là các góc nhìn, không tạo nhiều lớp trùng tên.

| Sơ đồ | Nội dung |
|---|---|
| CD01 | Luồng phụ thuộc UI → ViewModel → UseCase/Repository → nguồn dữ liệu; ranh giới server |
| CD02 | Trạng thái và hành động của màn hình đặt chỗ, xử lý yêu cầu nhà xe |
| CD03 | Người dùng, nhà xe, quyền nhân viên, phân công chuyến, kế hoạch và nhóm |
| CD04 | Tuyến, chuyến, điểm dừng, chính sách và cập nhật |
| CD05 | Revision yêu cầu, người đi cùng, hành lý, duyệt, báo giá và xác nhận chỗ |
| CD06 | Đổi/hủy, khai báo tiền, tiền thực nhận, nghĩa vụ và giao dịch hoàn |
| CD07 | Repository implementation, local store/DAO, gửi và đối soát thao tác |
| CD08 | Các lớp backend hỗ trợ nghiệp vụ nguyên tử — **không thuộc APK Android** |
| CD09 | Auth, đăng xuất/đổi tài khoản và gọi/chia sẻ qua hệ điều hành |

Các lớp feature ViewModel và repository đơn giản cũng có trong catalog/PlantUML đầy đủ. Các hình tập trung vào những cấu trúc cần phân biệt, không cố đưa mọi lớp vào một hình quá lớn.

## 2. Kiến trúc và phạm vi từng lớp

Đề xuất dùng **MVVM + Repository**, bổ sung UseCase khi thao tác có nhiều bước hoặc được dùng lại. Android hướng dẫn tách UI và dữ liệu, tránh đặt trạng thái bền vững trong Activity. Thiết kế ở đây dùng ViewModel điều khiển trạng thái, còn repository truy cập dữ liệu. [Nguồn: Android app architecture](https://developer.android.com/topic/architecture).

Domain layer không bắt buộc cho mọi thao tác. Vì vậy việc tải hồ sơ/tìm chuyến có thể gọi repository trực tiếp từ ViewModel; các lớp như `SubmitBookingUseCase`, `LogoutUseCase`, `ReconcileOperationUseCase` tách công việc phối hợp có nhiều bước. Không tạo một lớp UseCase cho mỗi nút chỉ để đi qua thêm một tầng. [Nguồn: Android domain layer](https://developer.android.com/topic/architecture/domain-layer).

Repository phối hợp dữ liệu remote và local. Với dữ liệu có cache, luồng đọc UI lấy từ local qua repository; làm mới cập nhật cache bằng phản hồi server. Khả năng offline giới hạn ở đọc dữ liệu đã tải, lưu nháp và tra cứu lại thao tác sau khi có mạng. [Nguồn: Android offline-first data layer](https://developer.android.com/topic/architecture/data-layer/offline-first).

| Tầng | Trách nhiệm | Không được làm |
|---|---|---|
| UI boundary | Hiển thị UiState, phát sự kiện, mở Intent sau hành động của người dùng | Ghi SQL, tính xác nhận tiền/chỗ, gọi API trực tiếp |
| ViewModel | Giữ trạng thái màn hình, xử lý sự kiện, gọi repository/use case, quản lý tác vụ theo vòng đời | Giữ Activity/Context lâu dài, coi dữ liệu trong RAM là đã lưu bền vững |
| Domain model / UseCase | Kiểu nghiệp vụ, kiểm tra sơ bộ, định dạng/tổng hợp an toàn, phối hợp tác vụ qua interface | Trừ chỗ/hoàn tiền tại máy khách, gọi DAO/HTTP cụ thể trong use case |
| Data implementation | Thực thi repository, API/DTO, mappers, Room/DAO, xử lý key/phiên/cache | Tin dữ liệu client như quyền cuối cùng hoặc kết quả thanh toán |
| Backend | Xác thực/phân quyền, transaction, sức chứa, báo giá hiện hành, sổ tiền và đổi/hủy | Dùng dữ liệu cache Android để quyết định số dư/chỗ |

Interface repository đặt trong package contract/domain để giữ dependency của UseCase vào abstraction. Implementation thuộc data. `OperationCoordinator`, `OperationGateway`, `BookingLocalStore`, `SessionStore` là các cổng có thể thay implementation; không ghim ViewModel vào Room/Retrofit/Firebase.

Một ứng dụng có điều hướng Người dùng và Nhà xe theo quyền. Người dùng có thể đồng thời là nhân viên một nhà xe, nên **không thiết kế `Operator extends User`** hoặc một cột/lớp role duy nhất. `StaffPermission` và `TripAssignment` biểu diễn quan hệ cấp quyền.

## 3. Ký pháp UML và kiểu dữ liệu

- `+`: public, `-`: private, `#`: protected; `?`: có thể NULL.
- `--|>`: kế thừa, ví dụ `BookingViewModel` → AndroidX `ViewModel`.
- `..|>`: hiện thực interface, ví dụ `DefaultBookingRepository` → `BookingRepository`.
- `..>`: phụ thuộc/sử dụng; mũi tên đi từ lớp dùng sang lớp được dùng.
- `--`: association; các số 1, 0..1, 0..*, 1..* là multiplicity ở mỗi đầu.
- `*--`: composition, thoi đặc nằm ở lớp sở hữu phần con; ví dụ Quote sở hữu QuoteLine.

Composition ở đây nói về quyền sở hữu trong mô hình đối tượng/snapshot, **không yêu cầu DELETE CASCADE trong database**. Dữ liệu lịch sử vẫn được giữ theo schema. Quan hệ 1..* của Passenger hoặc QuoteLine mô tả snapshot đã hợp lệ/gửi/công bố; nháp chưa đầy đủ có thể có danh sách rỗng và chưa được coi là snapshot chốt.

| Kiểu hỗ trợ | Quy ước |
|---|---|
| UserId, BookingId, TripId, QuoteId… | Value type/typealias UUID theo ngữ nghĩa, tránh truyền nhầm ID; không thay bằng mã hiển thị |
| OperationKey | Khóa duy nhất của một thao tác trong phạm vi owner/type; gắn payload hash |
| MoneyVnd | Long không âm, đơn vị VND; không dùng Double; cộng/trừ có kiểm tra overflow |
| SignedVnd | Long có dấu cho sổ điều chỉnh/chuyển tiền, chỉ dùng theo đúng loại bút toán |
| Instant / LocalDate | Thời điểm tuyệt đối / ngày dự kiến; hiển thị múi giờ Việt Nam |
| Cached<T> | data, fetchedAt, serverVersion, freshness (FRESH/STALE/OFFLINE); đọc cache không chứng minh server hiện tại |
| CommandOutcome<T> | Success(data), Rejected(error), Unknown(operationKey), NotSent(draftRef); tách timeout chưa rõ khỏi lỗi chắc chắn |
| AppError | Validation(fieldErrors), Unauthorized, Forbidden, NotFound, VersionConflict, BusinessRule, Connectivity, ServerFailure |
| ValidationResult | Kết quả kiểm tra form tại client; thành công chưa đồng nghĩa server sẽ chấp nhận |
| SessionStamp | ownerId + generation của phiên; kiểm tra lại khi nhận phản hồi async |
| SendState | DRAFT/NOT_SENT/SENDING/UNKNOWN/ACKNOWLEDGED; khác BookingStatus và PaymentStatus |
| OperationResult | Kết quả nghiệp vụ có kiểu từ lookup; không tự dùng JSON không kiểm tra để cập nhật UI |
| DTO / command | Chỉ chứa trường theo tác vụ/quyền, không phải bản sao mọi cột của bảng |

Các hàm I/O/ghi command trong Kotlin là `suspend`; phương thức trả `Flow<T>` không thêm `suspend` chỉ để lấy Flow. Hình lược từ khóa này cho gọn. Các hàm kiểm tra/format/value object là hàm đồng bộ thuần. StateFlow chỉ đọc công khai; MutableStateFlow giữ private trong ViewModel. Screen thu thập state theo vòng đời phù hợp.

Các enum như BookingStatus, AllocationStatus, QuoteStatus, ChangeStatus, ClaimStatus, ReviewDecision kế thừa giá trị của [schema](../database/schema.postgresql.sql), không tạo trạng thái “SUCCESS” dùng chung cho mọi đối tượng. UiState phải tách trạng thái đơn, hành lý, tiền và đồng bộ.

## 4. Hợp đồng quan trọng

### 4.1. Gửi yêu cầu đặt chỗ

`SubmitBookingCommand` gồm tripId, thông tin đón/trả, người đi cùng, số chỗ, hành lý, liên hệ, policyVersion/revisionVersion khi có, operationKey và payloadHash. Principal/owner được server xác định từ phiên, không tin trường owner do khách tùy ý gửi.

1. BookingViewModel cập nhật BookingDraft và lưu nháp theo owner thông qua repository/local store.
2. SubmitBookingUseCase kiểm tra sơ bộ theo TripPolicy; `OperationCoordinator.prepare` lưu một PendingOperation trước khi gửi.
3. BookingRepository.submit nhận command với key đã chuẩn bị. Implementation gọi coordinator để execute đúng operation đó, **không prepare thêm key mới**; adapter OperationGateway định tuyến tới BookingApi hoặc API feature tương ứng.
4. Server trả Success, lỗi nghiệp vụ hoặc chưa có phản hồi. Repository lưu kết quả cache theo owner; UI chỉ hiển thị mã yêu cầu sau khi ACK.
5. Unknown → ReconcileOperationUseCase tra cùng key. Server đang xử lý thì chờ; chưa thấy thì chỉ thử lại đúng key/payload. Sau sửa payload phải xử lý kết quả thao tác cũ trước khi gửi thao tác mới.

BookingApi là cổng HTTP logic cho booking, không phải API bắt buộc của mọi nhóm chức năng. `OperationGateway` được adapter ánh xạ tới các endpoint tương ứng; tên URI và lớp transport cụ thể sẽ chốt lúc lập trình. Không gọi HTTP lần thứ hai song song ở cả repository và coordinator cho cùng command.

### 4.2. Báo giá, tiền và xác nhận chỗ

- `RespondQuoteCommand`: bookingId, quoteId, expectedVersion, phản hồi và key. Server kiểm tra đúng chủ, đúng revision/quote hiện hành. `Quote.isComplete()` chỉ hỗ trợ hiển thị, không cấp quyền đồng ý giá cũ.
- `ConfirmSeatsCommand`: bookingId, expectedRevisionId/quoteId, expectedRowVersion, operationKey. Android không truyền số còn chỗ của cache như căn cứ phân bổ.
- `ConfirmReceiptCommand`: bookingId/claimId khi có, số tiền thực kiểm tra, phương thức, tham chiếu, thời điểm và key. Backend kiểm tra quyền thu và chống trùng; không dùng PaymentClaim như đã nhận tiền.
- `RefundCommand`: obligationId, khoản thực hoàn, người nhận, tham chiếu, thời điểm và key. Chỉ ghi nhận sau kiểm tra bên ngoài; app không gọi API ngân hàng trong MVP.
- `ChangeCommand/ResolveChangeCommand`: đề nghị/phương án đúng phiên bản, quyết định và key. Client gửi một lệnh chốt đổi; không gọi “hủy A” rồi “đặt B” thành hai transaction độc lập.

BackendBookingService phối hợp AuthorizationPolicy, CapacityPolicy, OperationService, PostgreSqlStore, AuditWriter trong TransactionRunner. ChangeService dùng cùng transaction để thay đơn/chỗ và chuyển nghĩa vụ/nguồn tiền. PaymentLedgerService kiểm tra tổng số dư, cặp OUT/IN và phần dành cho hoàn; schema chỉ thực thi một phần ràng buộc như đã nêu trong tài liệu database.

### 4.3. Phân biệt model, DTO, Room entity và server entity

Ví dụ `BookingDto` là phản hồi có quyền truy cập từ backend. Mapper tạo `Booking` và dữ liệu cache. `BookingDraft` thuộc local, không có ý nghĩa vé chắc chắn. `SeatConfirmation` là read model từ `seat_allocations`, không có phương thức `confirmLocally()`.

Các entity sổ tiền như FundPosting/ChargeEntry và các service trong CD08 là mô hình **phía server**; Android khách nhận MoneySummary và các giao dịch của mình được phép xem. Android nhà xe nhận thông tin nghiệp vụ theo phạm vi nhân viên, không tải toàn bộ 33 bảng hoặc toàn bộ ledger.

Nhiều quan hệ trong hình là liên kết ID hoặc tải chi tiết khi cần; không yêu cầu mỗi Booking luôn mang mọi revision/quote/passenger/receipt trong RAM. Không serialize đồ thị hai chiều có vòng lặp; DTO tổng hợp phải quy định projection rõ ràng.

## 5. Truy vết đủ 26 use case

Các lớp ViewModel feature đơn giản được liệt kê trong catalog và nguồn toàn bộ; không phải mọi lớp đều có trong hình tổng quan.

| Use case | Lớp Android chính | Contract / xử lý quyết định |
|---|---|---|
| C01 Đăng nhập | AuthViewModel | AuthRepository → AuthApi; SessionStore |
| C02 Đăng xuất | AuthViewModel, LogoutUseCase | SessionBoundary, AccountLocalStore, AuthRepository |
| U01 Đăng ký | AuthViewModel | AuthRepository.register; server cấp vai trò khách |
| U02 Hồ sơ | ProfileViewModel | ProfileRepository; không sửa đơn cũ ngầm |
| U03 Kế hoạch | PlanningViewModel | PlanningRepository, TravelPlan |
| U04 Tạo nhóm | GroupViewModel | GroupRepository.create, TravelGroup |
| U05 Tham gia/rời | GroupViewModel | GroupRepository.joinOrLeave, GroupMembership |
| U06 Quản lý nhóm | GroupViewModel | GroupRepository.updateGroup; quyền chủ nhóm tại server |
| U07 Tìm/xem chuyến | TripSearchViewModel | TripRepository, Trip, TripPolicy, Cached<T> |
| U08 Gửi đặt chỗ | BookingViewModel, SubmitBookingUseCase | BookingRepository, OperationCoordinator; backend tạo yêu cầu |
| U09 Khai người/đồ | BookingViewModel, BookingDraft | ValidationResult theo TripPolicy; kiểm tra lại phía server |
| U10 Phản hồi giá | BookingViewModel | QuoteRepository.respond; quote/version đúng chủ và hiện hành |
| U11 Khai chuyển tiền | BookingViewModel | PaymentRepository.claim; chỉ tạo PaymentClaim |
| U12 Vé/cập nhật | MyTripsViewModel, BookingViewModel | BookingRepository observe/list/refresh; TripUpdate, MoneySummary |
| U13 Đổi/hủy | BookingViewModel, RequestChangeUseCase | ChangeRepository; backend ChangeService |
| U14 Gọi/chia sẻ | BookingScreen, TripShareUseCase | AndroidIntentLauncher → AndroidIntentAdapter |
| N01 Quản lý chuyến | TripManagementViewModel | TripRepository save/close/cancel; transaction server khi hủy chuyến |
| N02 Danh sách yêu cầu | StaffRequestViewModel | BookingRepository listStaffRequests/detail theo quyền |
| N03 Duyệt chỗ/đồ | StaffRequestViewModel | QuoteRepository.review, BookingReview/LuggageDecision |
| N04 Báo giá | StaffRequestViewModel | QuoteRepository.offer; Quote/QuoteLine bất biến sau gửi |
| N05 Xác nhận thu | StaffRequestViewModel | PaymentRepository.confirmReceipt → PaymentLedgerService |
| N06 Xác nhận chỗ | StaffRequestViewModel, ConfirmSeatsUseCase | BookingRepository.confirm → BackendBookingService |
| N07 Kiểm tra điều kiện | Không có lớp xác nhận offline trên Android | BackendBookingService + AuthorizationPolicy + CapacityPolicy trong transaction |
| N08 Cập nhật chuyến | TripManagementViewModel | TripRepository.publishUpdate; server lưu TripUpdate |
| N09 Xử lý đổi/hủy | StaffRequestViewModel | ChangeRepository.propose/resolve → ChangeService |
| N10 Xác nhận hoàn | StaffRequestViewModel | PaymentRepository.confirmRefund → PaymentLedgerService |

Các chữ ký list/refresh/close/cancel không hiện đủ trên hình nhỏ; chúng thuộc các contract đã chỉ rõ ở bảng. Implementation repository cho các feature khác tuân theo mẫu `DefaultBookingRepository`, không bắt buộc sao chép mọi DAO nếu feature không có nhu cầu cache riêng. Nhà xe và khách có API projection khác nhau; filter truyền từ UI không thể tự nới quyền server.

## 6. Ánh xạ 33 bảng và view sang lớp

| Bảng cơ sở dữ liệu | Lớp / projection | Phía giữ quyền ghi |
|---|---|---|
| users | User; AuthRepository quản lý xác thực tách biệt | Profile/Auth service |
| operators | Operator | Backend |
| operator_staff | StaffPermission | Backend cấp quyền |
| trip_staff | TripAssignment | Backend cấp quyền |
| locations | Location | Backend danh mục |
| routes | Route | Backend danh mục |
| trips | Trip | Backend nghiệp vụ chuyến |
| trip_stops | TripStop | Backend nghiệp vụ chuyến |
| trip_policies | TripPolicy | Backend, phiên bản bất biến |
| travel_plans | TravelPlan | Backend sau kiểm tra owner |
| travel_groups | TravelGroup | Backend sau kiểm tra owner |
| group_members | GroupMembership | Backend kiểm tra quy tắc nhóm |
| bookings | Booking | BackendBookingService |
| booking_revisions | BookingRevision | Backend tạo revision mới |
| passengers | Passenger | Backend, thuộc revision |
| luggage_items | LuggageItem | Backend, thuộc revision |
| booking_reviews | BookingReview | Backend, quyền xét duyệt |
| luggage_decisions | LuggageDecision | Backend, đúng revision |
| quotes | Quote | Backend, quyền báo giá |
| quote_lines | QuoteLine | Backend, thuộc phiên bản quote |
| quote_acceptances | QuoteAcceptance | Backend xác minh chủ/phiên bản |
| seat_allocations | SeatConfirmation | BackendBookingService, transaction |
| change_requests | ChangeRequest | ChangeService |
| change_proposals | ChangeProposal | ChangeService |
| payment_claims | PaymentClaim | Backend tiếp nhận tự khai |
| payment_receipts | PaymentReceipt | PaymentLedgerService |
| charge_entries | ChargeEntry (server) | PaymentLedgerService/ChangeService |
| refund_obligations | RefundObligation | Backend chốt nghĩa vụ |
| refund_payments | RefundPayment | PaymentLedgerService |
| fund_postings | FundPosting (server) | PaymentLedgerService |
| trip_updates | TripUpdate | Backend quyền cập nhật |
| operation_requests | OperationRecord, OperationService | Backend trong transaction |
| audit_events | AuditEvent, AuditWriter | Backend append-only |
| v_booking_money (view) | MoneySummary | Projection server chỉ đọc |

RoomAppDatabase chỉ chứa local_drafts, local_cache, pending_operations theo thiết kế dữ liệu cục bộ. PendingOperation khác OperationRecord: bản local lưu trạng thái gửi/nháp, bản server lưu kết quả đã được xử lý. Hai bên liên kết bằng owner/type/key, không bằng FK trực tiếp xuyên mạng.

## 7. Vòng đời, offline và đổi tài khoản

ViewModel giữ trạng thái màn hình qua thay đổi cấu hình nhưng không thay lưu bền vững. Chỉ giữ ID/filter nhẹ trong SavedStateHandle nếu dùng; bản nháp và key đã gửi nằm trong local store. Khi tiến trình bị đóng, ViewModel tải lại nháp và đối soát thao tác UNKNOWN, không tự coi nháp là đơn máy chủ.

Mọi cache/DAO riêng tư đều có owner. SessionBoundary chụp SessionStamp trước request; khi response tới phải kiểm tra generation và owner. LogoutUseCase tăng generation trước, dừng tác vụ theo tài khoản, xóa/khóa cache riêng và kết thúc phiên Auth khi có mạng. Response trễ của A không được cập nhật UI/cache B. Các thao tác đã gửi vẫn phải đối soát khi chính A quay lại; không xóa chứng cứ đối soát rồi tự gửi lại dưới B.

Hàng đợi offline không tự xác nhận chỗ, tiền hoặc hoàn tiền. Nhân viên phải chủ động tiếp tục thao tác cần xác nhận sau khi có mạng và đăng nhập lại; việc tra trạng thái cùng key có thể thực hiện khi app mở. Chưa yêu cầu WorkManager/push trong MVP, chưa thiết kế tự động gửi lại một command nhạy cảm sau thời gian dài.

## 8. Cấu trúc package đề xuất

```text
app/
  presentation/
    auth/ profile/ planning/ groups/ search/ booking/ mytrips/ operator/
    navigation/ platform/
  domain/
    model/ value/ error/ contract/ usecase/
  data/
    repository/ remote/ dto/ mapper/ local/ session/ operation/
  di/
backend/                 # dự án hoặc module máy chủ riêng, không đưa vào APK
  service/ policy/ persistence/ transaction/ audit/
```

Chưa bắt buộc tách mỗi package thành Gradle module. Khởi đầu một module Android, chia package theo trách nhiệm để phù hợp đồ án; tách module khi có nhu cầu thực tế. Dependency injection có thể dùng constructor và AppModule thủ công, không bắt buộc một thư viện mới.

## 9. Kiểm chứng thiết kế và giới hạn

- Kiểm tra mọi đầu quan hệ UML là lớp đã khai báo; mọi kiểu quan hệ được xuất cùng mô hình sang PNG/SVG/PlantUML.
- Truy vết 26 use case và 33 bảng ở các mục trên; giữ các quyết định quan trọng của PRD về một chiều, nhóm không giữ chỗ, tiền tự khai khác thực nhận, hủy khác hoàn tiền.
- Các hình được rà soát bố cục, thuộc tính/phương thức và ranh giới server. PlantUML là nguồn chỉnh sửa; bố cục khi render bằng công cụ khác có thể khác ảnh dựng sẵn.
- Chưa có build Android, test Kotlin, kiểm thử lifecycle hoặc API tích hợp vì chưa tạo mã ứng dụng. Những phương thức trong hình là hợp đồng thiết kế, không tuyên bố đã chạy.
- Các lớp backend là mô hình bổ sung để làm rõ quyền quyết định dữ liệu; chúng không thay thế các transaction/guards còn phải triển khai được nêu trong tài liệu database.

Khi bắt đầu lập trình, ưu tiên luồng U07 → U08/U09 → N03/N04 → U10 → N05/N06, rồi bổ sung đối soát mạng và đổi/hủy. Các test có giá trị cao là mapping DTO thiếu trường/NULL, version conflict, cùng key không gửi hai lần, response trễ sau logout, payload chia sẻ không lộ tiền và UI không báo có vé trước xác nhận server.
