# Danh mục lớp

Chữ ký logic rút gọn, chưa phải code Kotlin có thể biên dịch. Xem [thiết kế](CLASS_DESIGN.md) để biết kiểu hỗ trợ, suspend/Flow, error contract và ánh xạ use case.

## BookingScreen

**Loại:** UI boundary. Màn hình Fragment hoặc Compose; không chứa transaction nghiệp vụ.


Phương thức:
- `+ render(state: BookingUiState): Unit`
- `+ dispatch(action: BookingAction): Unit`

## ViewModel

**Loại:** framework abstract. Kiểu AndroidX bên ngoài mô hình; không tự lưu nháp bền vững.


Phương thức:
- `# onCleared(): Unit`

## BookingViewModel

**Loại:** presentation. Giữ UI state, nhận sự kiện, gọi repository/use case; không biết SQL.


Thuộc tính:
- `- _state: MutableStateFlow<BookingUiState>`
- `+ state: StateFlow<BookingUiState>`

Phương thức:
- `+ onAction(action: BookingAction): Unit`
- `+ restoreDraft(): Unit`
- `+ submit(): Unit`

## StaffRequestViewModel

**Loại:** presentation. Giao diện nhà xe; chỉ gửi command theo quyền hiển thị, backend kiểm tra lại.


Thuộc tính:
- `- _state: MutableStateFlow<StaffRequestUiState>`
- `+ state: StateFlow<StaffRequestUiState>`

Phương thức:
- `+ review(cmd: ReviewCommand): Unit`
- `+ confirmSeats(): Unit`
- `+ requestRefund(cmd: RefundCommand): Unit`

## BookingUiState

**Loại:** immutable state. Trạng thái form/đơn; có loading, dữ liệu cũ, fetchedAt trong thành phần chi tiết.


Thuộc tính:
- `+ draft: BookingDraft?`
- `+ booking: Booking?`
- `+ syncState: SendState`
- `+ error: AppError?`

## StaffRequestUiState

**Loại:** immutable state. Tách chỗ, hành lý và tiền; quyền UI không thay quyền server.


Thuộc tính:
- `+ request: Booking?`
- `+ permissions: StaffPermission?`
- `+ money: MoneySummary?`
- `+ error: AppError?`

## BookingAction

**Loại:** sealed event. Họ sự kiện UI, không lưu mật khẩu hoặc token.


Phương thức:
- `+ EditDraft(command)`
- `+ Submit`
- `+ RetrySameOperation`
- `+ Refresh`

## SubmitBookingUseCase

**Loại:** domain use case. Kiểm tra sơ bộ, tạo/lấy key trước gửi; lưu nháp và theo dõi kết quả.


Thuộc tính:
- `- repository: BookingRepository`
- `- coordinator: OperationCoordinator`

Phương thức:
- `+ invoke(draft: BookingDraft): CommandOutcome<Booking>`

## ConfirmSeatsUseCase

**Loại:** domain use case. Gửi yêu cầu xác nhận tới server; không tự kiểm tra rồi trừ chỗ cục bộ.


Thuộc tính:
- `- repository: BookingRepository`

Phương thức:
- `+ invoke(cmd: ConfirmSeatsCommand): CommandOutcome<SeatConfirmation>`

## RequestChangeUseCase

**Loại:** domain use case. Gửi đề nghị, chỗ cũ còn hiệu lực đến kết quả chốt từ server.


Thuộc tính:
- `- repository: ChangeRepository`

Phương thức:
- `+ invoke(cmd: ChangeCommand): CommandOutcome<ChangeRequest>`

## ReconcileOperationUseCase

**Loại:** domain use case. Tra cùng key sau timeout; không tự chuyển tiền/hoàn tiền ngoài hệ thống.


Thuộc tính:
- `- coordinator: OperationCoordinator`

Phương thức:
- `+ invoke(owner: UserId, key: OperationKey): CommandOutcome<OperationResult>`

## BookingRepository

**Loại:** interface. Hợp đồng domain. Các hàm I/O là suspend trừ hàm trả Flow; đầy đủ thao tác trong catalog.


Phương thức:
- `+ observe(id: BookingId): Flow<Cached<Booking>>`
- `+ submit(cmd: SubmitBookingCommand): CommandOutcome<Booking>`
- `+ confirm(cmd: ConfirmSeatsCommand): CommandOutcome<SeatConfirmation>`

## DefaultBookingRepository

**Loại:** data implementation. Phối hợp API/cache, ánh xạ DTO; không tự cấp vé từ cache.


Thuộc tính:
- `- api: BookingApi`
- `- local: BookingLocalStore`
- `- coordinator: OperationCoordinator`

Phương thức:
- `+ observe(id): Flow<Cached<Booking>>`
- `+ submit(cmd): CommandOutcome<Booking>`
- `+ confirm(cmd): CommandOutcome<SeatConfirmation>`

## BookingApi

**Loại:** remote interface. Hợp đồng HTTP logic đề xuất; URI/serialization chưa chốt, dùng Auth header.


Phương thức:
- `+ submit(request: SubmitBookingDto): BookingDto`
- `+ confirm(request: ConfirmSeatsDto): SeatConfirmationDto`
- `+ operation(key: OperationKey): OperationResultDto`

## BookingLocalStore

**Loại:** interface. Cổng local theo tài khoản; không phải PostgreSQL.


Phương thức:
- `+ observe(owner, id): Flow<Cached<Booking>>`
- `+ saveDraft(owner, draft): Unit`
- `+ cache(owner, dto): Unit`

## RoomBookingLocalStore

**Loại:** data implementation. Hiện thực local đề xuất bằng Room, mappers riêng từ DTO/cache/domain.


Thuộc tính:
- `- drafts: DraftDao`
- `- cache: CacheDao`

Phương thức:
- `+ saveDraft(owner, draft): Unit`
- `+ observe(owner, id): Flow<Cached<Booking>>`

## AppModule

**Loại:** composition root. Điểm wiring constructor; DI thủ công hoặc thư viện sau khi chọn stack.


Phương thức:
- `+ provideBookingRepository(): BookingRepository`
- `+ provideSessionBoundary(): SessionBoundary`

## User

**Loại:** domain model. Hồ sơ an toàn; không có password/token.

**Dữ liệu:** users

Thuộc tính:
- `+ id: UserId`
- `+ displayName: String`
- `+ phone: String`
- `+ status: UserStatus`

Phương thức:
- `+ isActive(): Boolean`

## Operator

**Loại:** domain model. Nhà xe; không kế thừa User.

**Dữ liệu:** operators

Thuộc tính:
- `+ id: OperatorId`
- `+ name: String`
- `+ contactPhone: String`

## StaffPermission

**Loại:** read model. Projection cờ quyền; canShow chỉ quyết định UI, server vẫn xác minh staff hiện tại.

**Dữ liệu:** operator_staff

Thuộc tính:
- `+ staffId: StaffId`
- `+ operatorId: OperatorId`
- `+ scope: StaffScope`
- `+ capabilities: Set<Capability>`

Phương thức:
- `+ canShow(action: Capability): Boolean`

## TripAssignment

**Loại:** read model. Phạm vi chuyến được phân công.

**Dữ liệu:** trip_staff

Thuộc tính:
- `+ staffId: StaffId`
- `+ tripId: TripId`
- `+ operatorId: OperatorId`

## TravelPlan

**Loại:** domain model. Kế hoạch chưa giữ chỗ; ngày NULL là chưa biết.

**Dữ liệu:** travel_plans

Thuộc tính:
- `+ id: PlanId`
- `+ ownerId: UserId`
- `+ expectedDate: LocalDate?`
- `+ route: RouteSelection`

Phương thức:
- `+ hasKnownDate(): Boolean`

## TravelGroup

**Loại:** domain model. Thông tin phối hợp; không chứa đơn/tiền riêng của thành viên.

**Dữ liệu:** travel_groups

Thuộc tính:
- `+ id: GroupId`
- `+ ownerId: UserId`
- `+ expectedDate: LocalDate?`
- `+ status: GroupStatus`

Phương thức:
- `+ acceptsMembers(): Boolean`

## GroupMembership

**Loại:** domain model. Vai trò chủ nhóm lấy ownerId của nhóm, không tự cấp quyền nhà xe.

**Dữ liệu:** group_members

Thuộc tính:
- `+ groupId: GroupId`
- `+ userId: UserId`
- `+ status: MembershipStatus`

## Trip

**Loại:** domain model. isSelectable là gợi ý UI từ snapshot; quyết định nhận/xác nhận dựa trạng thái server.

**Dữ liệu:** trips

Thuộc tính:
- `+ id: TripId`
- `+ departureAt: Instant`
- `+ sellableCapacity: Int`
- `+ status: TripStatus`

Phương thức:
- `+ isSelectable(): Boolean`

## Location

**Loại:** domain model. Danh mục địa phương không hard-code hệ hành chính.

**Dữ liệu:** locations

Thuộc tính:
- `+ id: LocationId`
- `+ name: String`
- `+ parentId: LocationId?`

## Route

**Loại:** domain model. Nơi đi và nơi đến khác nhau.

**Dữ liệu:** routes

Thuộc tính:
- `+ id: RouteId`
- `+ originId: LocationId`
- `+ destinationId: LocationId`

## TripStop

**Loại:** domain model. Địa chỉ đọc được không cần bản đồ; chọn đón trước trả.

**Dữ liệu:** trip_stops

Thuộc tính:
- `+ id: StopId`
- `+ sequenceNo: Int`
- `+ addressText: String`
- `+ capabilities: Set<StopCapability>`

## TripPolicy

**Loại:** immutable snapshot. Đầy đủ child/luggage/cancellation/payee trong DTO; lịch sử không bị ghi đè.

**Dữ liệu:** trip_policies

Thuộc tính:
- `+ id: PolicyId`
- `+ version: Int`
- `+ childRules: String`
- `+ paymentTerms: PaymentTerms`

Phương thức:
- `+ needsPrepayment(): Boolean`

## TripUpdate

**Loại:** read model. Thông tin thay đổi theo sự kiện; không phải GPS hoặc push.

**Dữ liệu:** trip_updates

Thuộc tính:
- `+ id: UpdateId`
- `+ kind: UpdateKind`
- `+ message: String`
- `+ updatedAt: Instant`

## MoneyVnd

**Loại:** value object. Giá trị không âm, đơn vị VND; kiểm tra overflow. Bút toán có dấu dùng SignedVnd riêng.


Thuộc tính:
- `+ value: Long`

Phương thức:
- `+ plus(other: MoneyVnd): MoneyVnd`
- `+ format(): String`

## BookingDraft

**Loại:** local domain model. Nháp bền vững; không phải đơn đã được máy chủ tiếp nhận.

**Dữ liệu:** local_drafts (Android only)

Thuộc tính:
- `+ draftId: DraftId`
- `+ ownerId: UserId`
- `+ tripId: TripId`
- `+ form: BookingForm`

Phương thức:
- `+ validate(policy: TripPolicy): ValidationResult`

## Booking

**Loại:** aggregate read model. Có liên kết quote/money/confirmation theo DTO chi tiết; không tải toàn bộ lịch sử mặc định.

**Dữ liệu:** bookings

Thuộc tính:
- `+ id: BookingId`
- `+ status: BookingStatus`
- `+ rowVersion: Int`
- `+ currentRevision: BookingRevision?`

Phương thức:
- `+ hasConfirmedSeat(): Boolean`

## BookingRevision

**Loại:** immutable snapshot. Dữ liệu yêu cầu đã gửi; sửa tạo revision mới.

**Dữ liệu:** booking_revisions

Thuộc tính:
- `+ id: RevisionId`
- `+ revisionNo: Int`
- `+ seatCount: Int`
- `+ contact: ContactSnapshot`

Phương thức:
- `+ totalPeople(): Int`

## Passenger

**Loại:** immutable snapshot. Không yêu cầu tài khoản riêng hoặc giấy tờ khi chính sách không cần.

**Dữ liệu:** passengers

Thuộc tính:
- `+ name: String`
- `+ ageBand: String?`
- `+ isBooker: Boolean`

## LuggageItem

**Loại:** immutable snapshot. Không có dòng nghĩa là không có hành lý.

**Dữ liệu:** luggage_items

Thuộc tính:
- `+ id: LuggageItemId`
- `+ pieceCount: Int`
- `+ description: String`

## BookingReview

**Loại:** read model. Kết quả xét duyệt đúng revision; chưa cấp chỗ.

**Dữ liệu:** booking_reviews

Thuộc tính:
- `+ id: ReviewId`
- `+ revisionId: RevisionId`
- `+ decision: ReviewDecision`

## LuggageDecision

**Loại:** read model. Chấp nhận một phần phải được xử lý theo revision/thỏa thuận mới.

**Dữ liệu:** luggage_decisions

Thuộc tính:
- `+ luggageItemId: LuggageItemId`
- `+ acceptedPieces: Int`
- `+ decision: LuggageDecisionType`

## Quote

**Loại:** immutable offered snapshot. isComplete chỉ kiểm tra snapshot; OFFERED/phiên bản hiện hành/đồng ý do server quyết định.

**Dữ liệu:** quotes

Thuộc tính:
- `+ id: QuoteId`
- `+ version: Int`
- `+ total: MoneyVnd?`
- `+ prepay: MoneyVnd?`

Phương thức:
- `+ isComplete(): Boolean`

## QuoteLine

**Loại:** immutable snapshot. NULL là khoản chưa xác định, không phải số 0.

**Dữ liệu:** quote_lines

Thuộc tính:
- `+ kind: QuoteLineKind`
- `+ description: String`
- `+ amount: MoneyVnd?`

## QuoteAcceptance

**Loại:** read model. Bằng chứng đồng ý chính xác một phiên bản.

**Dữ liệu:** quote_acceptances

Thuộc tính:
- `+ quoteId: QuoteId`
- `+ acceptedBy: UserId`
- `+ acceptedAt: Instant`

## SeatConfirmation

**Loại:** read model. Projection allocation; chỉ có sau backend cam kết.

**Dữ liệu:** seat_allocations

Thuộc tính:
- `+ confirmationCode: String`
- `+ bookingId: BookingId`
- `+ seatCount: Int`
- `+ status: AllocationStatus`

## ChangeRequest

**Loại:** read model. Gửi đề nghị chưa hủy chỗ hiện tại.

**Dữ liệu:** change_requests

Thuộc tính:
- `+ id: ChangeId`
- `+ bookingId: BookingId`
- `+ kind: ChangeKind`
- `+ status: ChangeStatus`

## ChangeProposal

**Loại:** immutable offered snapshot. Chứa phí/điều kiện/báo giá thay thế; backend chốt theo phiên bản.

**Dữ liệu:** change_proposals

Thuộc tính:
- `+ id: ProposalId`
- `+ version: Int`
- `+ replacementBookingId: BookingId?`
- `+ acceptedAt: Instant?`

## PaymentClaim

**Loại:** read model. Khách tự khai, không được dùng tính tiền đã nhận.

**Dữ liệu:** payment_claims

Thuộc tính:
- `+ id: ClaimId`
- `+ bookingId: BookingId`
- `+ claimed: MoneyVnd`
- `+ status: ClaimStatus`

## PaymentReceipt

**Loại:** restricted read model. Thông tin khoản nhận được cấp theo quyền; confirmedAt là thời điểm xác nhận trên DTO, ánh xạ created_at của receipt.

**Dữ liệu:** payment_receipts

Thuộc tính:
- `+ id: ReceiptId`
- `+ originalBookingId: BookingId`
- `+ amount: MoneyVnd`
- `+ confirmedAt: Instant`

## MoneySummary

**Loại:** read projection. Do server tổng hợp; trên app luôn kèm fetchedAt để không coi số cũ là số dư ghi mới.

**Dữ liệu:** v_booking_money

Thuộc tính:
- `+ due: MoneyVnd`
- `+ netFunds: MoneyVnd`
- `+ remaining: MoneyVnd`
- `+ excess: MoneyVnd`

## ChargeEntry

**Loại:** server entity. Sổ nghĩa vụ phải trả, chỉ backend ghi; không phải Room entity.

**Dữ liệu:** charge_entries

Thuộc tính:
- `+ bookingId: BookingId`
- `+ delta: SignedVnd`
- `+ kind: ChargeKind`

## FundPosting

**Loại:** server entity. Bút toán phân bổ/chuyển/hoàn; không cung cấp toàn bộ sổ cho khách.

**Dữ liệu:** fund_postings

Thuộc tính:
- `+ receiptId: ReceiptId`
- `+ bookingId: BookingId`
- `+ delta: SignedVnd`
- `+ movementKey: UUID?`

## RefundObligation

**Loại:** restricted read model. Khoản được duyệt phải hoàn, chưa phải thực hoàn.

**Dữ liệu:** refund_obligations

Thuộc tính:
- `+ id: ObligationId`
- `+ bookingId: BookingId`
- `+ authorized: MoneyVnd`
- `+ status: RefundStatus`

## RefundPayment

**Loại:** restricted read model. Khoản thực hoàn đã kiểm tra, không gọi ngân hàng từ client.

**Dữ liệu:** refund_payments

Thuộc tính:
- `+ id: RefundId`
- `+ obligationId: ObligationId`
- `+ amount: MoneyVnd`
- `+ paidAt: Instant`

## OperationCoordinator

**Loại:** interface. Cổng đối soát; use case không phụ thuộc DAO hoặc HTTP cụ thể.


Phương thức:
- `+ prepare(owner, payload): PendingOperation`
- `+ execute(operation): CommandOutcome<OperationResult>`
- `+ reconcile(owner, key): CommandOutcome<OperationResult>`

## DefaultOperationCoordinator

**Loại:** data orchestration. Giữ key/payload đúng tài khoản; chuẩn bị trước gửi; không retry khác key.


Thuộc tính:
- `- pending: PendingOperationDao`
- `- gateway: OperationGateway`
- `- session: SessionStore`

Phương thức:
- `+ prepare(owner, payload): PendingOperation`
- `+ execute(operation): CommandOutcome<OperationResult>`
- `+ reconcile(owner, key): CommandOutcome<OperationResult>`

## OperationGateway

**Loại:** interface. Cổng gửi/tra thao tác; adapter định tuyến tới API của feature, không phải mọi command đều gọi BookingApi.


Phương thức:
- `+ dispatch(operation): CommandOutcome<OperationResult>`
- `+ lookup(owner, type, key): OperationResult`

## PendingOperation

**Loại:** operation model. Descriptor thuần, không có Room annotation; mapper chuyển sang PendingOperationEntity.

**Dữ liệu:** pending_operations (Android only)

Thuộc tính:
- `+ ownerId: UserId`
- `+ key: OperationKey`
- `+ payloadHash: String`
- `+ state: SendState`

## DraftDao

**Loại:** Room DAO. Mọi truy vấn private có khóa owner.

**Dữ liệu:** local_drafts (Android only)

Phương thức:
- `+ save(entity: DraftEntity): Unit`
- `+ get(owner, id): DraftEntity?`
- `+ purge(owner): Unit`

## CacheDao

**Loại:** Room DAO. Cache có fetchedAt/serverVersion; public cache được phân vùng rõ.

**Dữ liệu:** local_cache (Android only)

Phương thức:
- `+ observe(owner, type, id): Flow<CacheEntity?>`
- `+ upsert(entity: CacheEntity): Unit`
- `+ purge(owner): Unit`

## PendingOperationDao

**Loại:** Room DAO. Không trả/gửi hàng đợi của tài khoản khác.

**Dữ liệu:** pending_operations (Android only)

Phương thức:
- `+ upsert(entity: PendingOperationEntity): Unit`
- `+ get(owner, key): PendingOperationEntity?`
- `+ listUnresolved(owner): List<PendingOperationEntity>`

## DraftEntity

**Loại:** Room entity. Dữ liệu nháp trên máy; mapper sang BookingDraft.

**Dữ liệu:** local_drafts (Android only)

Thuộc tính:
- `+ ownerKey: String`
- `+ draftId: UUID`
- `+ payloadJson: String`
- `+ updatedAt: Instant`

## CacheEntity

**Loại:** Room entity. Cache tách theo owner; có thêm serverVersion/type trong schema local.

**Dữ liệu:** local_cache (Android only)

Thuộc tính:
- `+ ownerKey: String`
- `+ entityKey: String`
- `+ payloadJson: String`
- `+ fetchedAt: Instant`

## PendingOperationEntity

**Loại:** Room entity. Lưu payload/type/version cùng key trước gửi; mapper sang PendingOperation.

**Dữ liệu:** pending_operations (Android only)

Thuộc tính:
- `+ ownerKey: String`
- `+ clientKey: String`
- `+ payloadHash: String`
- `+ sendState: SendState`

## BookingMapper

**Loại:** data mapper. Chuyển dữ liệu có kiểm tra null/version; không tự tạo xác nhận chỗ khi DTO thiếu.


Phương thức:
- `+ fromDto(dto: BookingDto): Booking`
- `+ fromDraft(entity: DraftEntity): BookingDraft`
- `+ toDraftEntity(owner, draft): DraftEntity`

## RoomAppDatabase

**Loại:** local database. Cấu trúc Room riêng, không sao chép 33 bảng server vào Android.


Phương thức:
- `+ drafts(): DraftDao`
- `+ cache(): CacheDao`
- `+ pendingOperations(): PendingOperationDao`

## SessionStore

**Loại:** interface. Lưu xác thực theo cơ chế bảo vệ phù hợp; token không nằm trong Room nghiệp vụ.


Phương thức:
- `+ currentOwner(): UserId?`
- `+ sessionGeneration(): Long`
- `+ clear(): Unit`

## SessionBoundary

**Loại:** data guard. Chặn response chậm của tài khoản A ghi cache/UI sau khi đổi sang B.


Thuộc tính:
- `- session: SessionStore`

Phương thức:
- `+ capture(): SessionStamp`
- `+ assertCurrent(stamp): Boolean`
- `+ invalidate(): Unit`

## BackendBookingService

**Loại:** server service. Chỉ backend có quyền quyết định chỗ; kiểm tra đầy đủ trong transaction.


Phương thức:
- `+ submit(cmd, principal): Booking`
- `+ acceptQuote(cmd, principal): QuoteAcceptance`
- `+ confirmSeats(cmd, principal): SeatConfirmation`

## AuthorizationPolicy

**Loại:** server policy. Đọc quyền hiện hành; không tin ownerId/role từ payload client.


Phương thức:
- `+ requireOwner(principal, booking): Unit`
- `+ requireStaff(principal, trip, capability): Unit`

## CapacityPolicy

**Loại:** server policy. Kiểm tra trong khóa/giao dịch cùng bước phân bổ; không tách kiểm tra khỏi commit.


Phương thức:
- `+ assertAvailable(trip, seats, tx): Unit`

## PaymentLedgerService

**Loại:** server service. Khóa số dư và nguồn tiền; kiểm tra đối ứng, nghĩa vụ hoàn và chống trùng.


Phương thức:
- `+ recordReceipt(cmd, tx): PaymentReceipt`
- `+ transferFunds(cmd, tx): Unit`
- `+ recordRefund(cmd, tx): RefundPayment`

## ChangeService

**Loại:** server service. Chốt đổi cả đơn, chỗ và tiền trong một transaction, giữ đơn cũ nếu lỗi.


Phương thức:
- `+ request(cmd, principal): ChangeRequest`
- `+ commitCancel(cmd, principal): ChangeRequest`
- `+ commitChange(cmd, principal): ChangeRequest`

## TransactionRunner

**Loại:** server interface. Giao dịch DB; retry serialization/deadlock cùng operation key; không HTTP trong transaction.


Phương thức:
- `+ run(block: TransactionBlock): T`

## PostgreSqlStore

**Loại:** server interface. Cổng persistence backend tới schema 33 bảng; Android không import lớp này.


Phương thức:
- `+ lockBooking(id, tx): Booking`
- `+ lockTrips(ids, tx): List<Trip>`
- `+ persist(events, tx): Unit`

## OperationService

**Loại:** server service. Bản ghi nghiệp vụ và kết quả operation cùng transaction.

**Dữ liệu:** operation_requests

Phương thức:
- `+ begin(principal, type, key, hash, tx): OperationResult`
- `+ complete(key, result, tx): Unit`

## AuditWriter

**Loại:** server service. Nhật ký có kiểm soát dữ liệu nhạy cảm; không log token.

**Dữ liệu:** audit_events

Phương thức:
- `+ append(actor, action, before, after, tx): Unit`

## OperationRecord

**Loại:** server entity. Bản ghi server để đối soát; không đồng nhất với local PendingOperation.

**Dữ liệu:** operation_requests

Thuộc tính:
- `+ actorId: UserId`
- `+ key: OperationKey`
- `+ payloadHash: String`
- `+ status: OperationStatus`

## AuditEvent

**Loại:** server entity. Bản ghi audit append-only; chứa before/after đã giới hạn dữ liệu.

**Dữ liệu:** audit_events

Thuộc tính:
- `+ actorId: UserId?`
- `+ entityType: String`
- `+ entityId: UUID`
- `+ action: String`

## AuthRepository

**Loại:** interface. C01/C02/U01; không phụ thuộc một nhà cung cấp Auth cụ thể.


Phương thức:
- `+ signIn(credentials): AuthOutcome`
- `+ register(command): AuthOutcome`
- `+ signOut(): Unit`

## DefaultAuthRepository

**Loại:** data implementation. Xác thực, ánh xạ tài khoản và kết thúc phiên; không lưu mật khẩu trong nháp.


Thuộc tính:
- `- api: AuthApi`
- `- session: SessionStore`

Phương thức:
- `+ signIn(credentials): AuthOutcome`
- `+ register(command): AuthOutcome`
- `+ signOut(): Unit`

## AuthApi

**Loại:** remote interface. Dịch vụ Auth được lựa chọn khi triển khai.


Phương thức:
- `+ signIn(credentials): SessionDto`
- `+ register(command): AccountDto`
- `+ revokeCurrentSession(): Unit`

## LogoutUseCase

**Loại:** domain use case. Vô hiệu generation, dừng tác vụ account, khóa/xóa dữ liệu; offline vẫn logout local.


Thuộc tính:
- `- auth: AuthRepository`
- `- boundary: SessionBoundary`
- `- local: AccountLocalStore`

Phương thức:
- `+ invoke(owner: UserId): Unit`

## AccountLocalStore

**Loại:** interface. Điều phối các DAO; giữ đối soát đúng chủ nếu chưa rõ kết quả, không gửi dưới user mới.


Phương thức:
- `+ isolateAndClear(owner: UserId): Unit`
- `+ retainProtectedUnresolved(owner): Unit`

## TripShareUseCase

**Loại:** domain use case. Tạo nội dung xem trước không có tiền/danh sách khách; chưa gửi Intent.


Phương thức:
- `+ build(trip: Trip, detail): SharePreview`

## AndroidIntentLauncher

**Loại:** interface. Cổng platform ở presentation; UI thực hiện sau hành động chủ động.


Phương thức:
- `+ openDialer(number: String): LaunchResult`
- `+ share(preview: SharePreview): LaunchResult`

## AndroidIntentAdapter

**Loại:** platform implementation. Dùng trình quay số/bảng chia sẻ; không gọi/gửi tự động, không coi mở intent là đã gửi.


Phương thức:
- `+ openDialer(number): LaunchResult`
- `+ share(preview): LaunchResult`

## ProfileRepository

**Loại:** interface. U02; không cập nhật ngầm liên hệ trong đơn cũ.


Phương thức:
- `+ observeProfile(): Flow<Cached<User>>`
- `+ updateProfile(cmd): CommandOutcome<User>`

## PlanningRepository

**Loại:** interface. U03; kế hoạch không chiếm chỗ.


Phương thức:
- `+ savePlan(cmd): CommandOutcome<TravelPlan>`
- `+ deletePlan(cmd): CommandOutcome<Unit>`

## GroupRepository

**Loại:** interface. U04–U06; mã mời và chủ nhóm kiểm tra tại server.


Phương thức:
- `+ create(cmd): CommandOutcome<TravelGroup>`
- `+ joinOrLeave(cmd): CommandOutcome<GroupMembership>`
- `+ updateGroup(cmd): CommandOutcome<TravelGroup>`

## TripRepository

**Loại:** interface. U07/N01/N08; hủy chuyến là command transaction server riêng.


Phương thức:
- `+ search(query): Flow<Cached<List<Trip>>>`
- `+ saveTrip(cmd): CommandOutcome<Trip>`
- `+ publishUpdate(cmd): CommandOutcome<TripUpdate>`

## QuoteRepository

**Loại:** interface. N03/N04/U10; phản hồi có thể là đề nghị sửa thay vì đồng ý.


Phương thức:
- `+ review(cmd): CommandOutcome<BookingReview>`
- `+ offer(cmd): CommandOutcome<Quote>`
- `+ respond(cmd): CommandOutcome<QuoteAcceptance?>`

## PaymentRepository

**Loại:** interface. U11/N05/N10; các command xác nhận cần online và quyền server.


Phương thức:
- `+ claim(cmd): CommandOutcome<PaymentClaim>`
- `+ confirmReceipt(cmd): CommandOutcome<PaymentReceipt>`
- `+ confirmRefund(cmd): CommandOutcome<RefundPayment>`

## ChangeRepository

**Loại:** interface. U13/N09; không ghép hai request HTTP hủy cũ/đặt mới để mô phỏng đổi nguyên tử.


Phương thức:
- `+ request(cmd): CommandOutcome<ChangeRequest>`
- `+ propose(cmd): CommandOutcome<ChangeProposal>`
- `+ resolve(cmd): CommandOutcome<ChangeRequest>`

## AuthViewModel

**Loại:** presentation. Điều khiển đăng nhập/đăng ký; đăng xuất gọi LogoutUseCase.


Thuộc tính:
- `- repository: AuthRepository`

Phương thức:
- `+ signIn(credentials): Unit`
- `+ register(command): Unit`

## ProfileViewModel

**Loại:** presentation. U02, phiên bản hồ sơ và lỗi trường nhập.


Thuộc tính:
- `- repository: ProfileRepository`

Phương thức:
- `+ load(): Unit`
- `+ save(command): Unit`

## PlanningViewModel

**Loại:** presentation. U03, bản nháp và ngày chưa xác định.


Thuộc tính:
- `- repository: PlanningRepository`

Phương thức:
- `+ savePlan(command): Unit`
- `+ deletePlan(command): Unit`

## GroupViewModel

**Loại:** presentation. U04–U06, quyền chủ nhóm.


Thuộc tính:
- `- repository: GroupRepository`

Phương thức:
- `+ create(command): Unit`
- `+ joinOrLeave(command): Unit`
- `+ update(command): Unit`

## TripSearchViewModel

**Loại:** presentation. U07, danh sách/chi tiết chuyến và dữ liệu cũ.


Thuộc tính:
- `- repository: TripRepository`

Phương thức:
- `+ search(query): Unit`
- `+ selectTrip(id): Unit`

## MyTripsViewModel

**Loại:** presentation. U12, trạng thái chỗ/hành lý/tiền riêng biệt.


Thuộc tính:
- `- repository: BookingRepository`

Phương thức:
- `+ observeMyBookings(): Unit`
- `+ refresh(id): Unit`

## TripManagementViewModel

**Loại:** presentation. N01/N08, quyền nhà xe và kết quả từ server.


Thuộc tính:
- `- repository: TripRepository`

Phương thức:
- `+ saveTrip(command): Unit`
- `+ cancelTrip(command): Unit`
- `+ publishUpdate(command): Unit`
