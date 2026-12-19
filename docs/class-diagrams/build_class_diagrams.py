"""Class-design source model and local UML render/export; not Android implementation."""
from pathlib import Path
from html import escape
import importlib.util, json, math, heapq
ROOT=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location('sequence_canvas',ROOT.parent/'diagrams/sequence/build_sequences.py')
canvas=importlib.util.module_from_spec(spec);spec.loader.exec_module(canvas)
CLASSES={};EDGES=[];VIEWS=[]
def cls(name,kind,attrs,methods,role,tables=''):
    CLASSES[name]=dict(kind=kind,attrs=attrs,methods=methods,role=role,tables=tables)
def rel(a,b,kind='dependency',label='',left='',right=''):
    EDGES.append(dict(a=a,b=b,kind=kind,label=label,left=left,right=right))
def view(id,title,names):VIEWS.append((id,title,names.split()))

cls('BookingScreen','UI boundary',[],['+ render(state: BookingUiState): Unit','+ dispatch(action: BookingAction): Unit'],'Màn hình Fragment hoặc Compose; không chứa transaction nghiệp vụ.')
cls('ViewModel','framework abstract',[],['# onCleared(): Unit'],'Kiểu AndroidX bên ngoài mô hình; không tự lưu nháp bền vững.')
cls('BookingViewModel','presentation',['- _state: MutableStateFlow<BookingUiState>','+ state: StateFlow<BookingUiState>'],['+ onAction(action: BookingAction): Unit','+ restoreDraft(): Unit','+ submit(): Unit'],'Giữ UI state, nhận sự kiện, gọi repository/use case; không biết SQL.')
cls('StaffRequestViewModel','presentation',['- _state: MutableStateFlow<StaffRequestUiState>','+ state: StateFlow<StaffRequestUiState>'],['+ review(cmd: ReviewCommand): Unit','+ confirmSeats(): Unit','+ requestRefund(cmd: RefundCommand): Unit'],'Giao diện nhà xe; chỉ gửi command theo quyền hiển thị, backend kiểm tra lại.')
cls('BookingUiState','immutable state',['+ draft: BookingDraft?','+ booking: Booking?','+ syncState: SendState','+ error: AppError?'],[],'Trạng thái form/đơn; có loading, dữ liệu cũ, fetchedAt trong thành phần chi tiết.')
cls('StaffRequestUiState','immutable state',['+ request: Booking?','+ permissions: StaffPermission?','+ money: MoneySummary?','+ error: AppError?'],[],'Tách chỗ, hành lý và tiền; quyền UI không thay quyền server.')
cls('BookingAction','sealed event',[],['+ EditDraft(command)','+ Submit','+ RetrySameOperation','+ Refresh'],'Họ sự kiện UI, không lưu mật khẩu hoặc token.')
cls('SubmitBookingUseCase','domain use case',['- repository: BookingRepository','- coordinator: OperationCoordinator'],['+ invoke(draft: BookingDraft): CommandOutcome<Booking>'],'Kiểm tra sơ bộ, tạo/lấy key trước gửi; lưu nháp và theo dõi kết quả.')
cls('ConfirmSeatsUseCase','domain use case',['- repository: BookingRepository'],['+ invoke(cmd: ConfirmSeatsCommand): CommandOutcome<SeatConfirmation>'],'Gửi yêu cầu xác nhận tới server; không tự kiểm tra rồi trừ chỗ cục bộ.')
cls('RequestChangeUseCase','domain use case',['- repository: ChangeRepository'],['+ invoke(cmd: ChangeCommand): CommandOutcome<ChangeRequest>'],'Gửi đề nghị, chỗ cũ còn hiệu lực đến kết quả chốt từ server.')
cls('ReconcileOperationUseCase','domain use case',['- coordinator: OperationCoordinator'],['+ invoke(owner: UserId, key: OperationKey): CommandOutcome<OperationResult>'],'Tra cùng key sau timeout; không tự chuyển tiền/hoàn tiền ngoài hệ thống.')
cls('BookingRepository','interface',[],['+ observe(id: BookingId): Flow<Cached<Booking>>','+ submit(cmd: SubmitBookingCommand): CommandOutcome<Booking>','+ confirm(cmd: ConfirmSeatsCommand): CommandOutcome<SeatConfirmation>'],'Hợp đồng domain. Các hàm I/O là suspend trừ hàm trả Flow; đầy đủ thao tác trong catalog.')
cls('DefaultBookingRepository','data implementation',['- api: BookingApi','- local: BookingLocalStore','- coordinator: OperationCoordinator'],['+ observe(id): Flow<Cached<Booking>>','+ submit(cmd): CommandOutcome<Booking>','+ confirm(cmd): CommandOutcome<SeatConfirmation>'],'Phối hợp API/cache, ánh xạ DTO; không tự cấp vé từ cache.')
cls('BookingApi','remote interface',[],['+ submit(request: SubmitBookingDto): BookingDto','+ confirm(request: ConfirmSeatsDto): SeatConfirmationDto','+ operation(key: OperationKey): OperationResultDto'],'Hợp đồng HTTP logic đề xuất; URI/serialization chưa chốt, dùng Auth header.')
cls('BookingLocalStore','interface',[],['+ observe(owner, id): Flow<Cached<Booking>>','+ saveDraft(owner, draft): Unit','+ cache(owner, dto): Unit'],'Cổng local theo tài khoản; không phải PostgreSQL.')
cls('RoomBookingLocalStore','data implementation',['- drafts: DraftDao','- cache: CacheDao'],['+ saveDraft(owner, draft): Unit','+ observe(owner, id): Flow<Cached<Booking>>'],'Hiện thực local đề xuất bằng Room, mappers riêng từ DTO/cache/domain.')
cls('AppModule','composition root',[],['+ provideBookingRepository(): BookingRepository','+ provideSessionBoundary(): SessionBoundary'],'Điểm wiring constructor; DI thủ công hoặc thư viện sau khi chọn stack.')

# Domain objects and read projections; associations do not eagerly load all historical rows.
cls('User','domain model',['+ id: UserId','+ displayName: String','+ phone: String','+ status: UserStatus'],['+ isActive(): Boolean'],'Hồ sơ an toàn; không có password/token.','users')
cls('Operator','domain model',['+ id: OperatorId','+ name: String','+ contactPhone: String'],[],'Nhà xe; không kế thừa User.','operators')
cls('StaffPermission','read model',['+ staffId: StaffId','+ operatorId: OperatorId','+ scope: StaffScope','+ capabilities: Set<Capability>'],['+ canShow(action: Capability): Boolean'],'Projection cờ quyền; canShow chỉ quyết định UI, server vẫn xác minh staff hiện tại.','operator_staff')
cls('TripAssignment','read model',['+ staffId: StaffId','+ tripId: TripId','+ operatorId: OperatorId'],[],'Phạm vi chuyến được phân công.','trip_staff')
cls('TravelPlan','domain model',['+ id: PlanId','+ ownerId: UserId','+ expectedDate: LocalDate?','+ route: RouteSelection'],['+ hasKnownDate(): Boolean'],'Kế hoạch chưa giữ chỗ; ngày NULL là chưa biết.','travel_plans')
cls('TravelGroup','domain model',['+ id: GroupId','+ ownerId: UserId','+ expectedDate: LocalDate?','+ status: GroupStatus'],['+ acceptsMembers(): Boolean'],'Thông tin phối hợp; không chứa đơn/tiền riêng của thành viên.','travel_groups')
cls('GroupMembership','domain model',['+ groupId: GroupId','+ userId: UserId','+ status: MembershipStatus'],[],'Vai trò chủ nhóm lấy ownerId của nhóm, không tự cấp quyền nhà xe.','group_members')
cls('Trip','domain model',['+ id: TripId','+ departureAt: Instant','+ sellableCapacity: Int','+ status: TripStatus'],['+ isSelectable(): Boolean'],'isSelectable là gợi ý UI từ snapshot; quyết định nhận/xác nhận dựa trạng thái server.','trips')
cls('Location','domain model',['+ id: LocationId','+ name: String','+ parentId: LocationId?'],[],'Danh mục địa phương không hard-code hệ hành chính.','locations')
cls('Route','domain model',['+ id: RouteId','+ originId: LocationId','+ destinationId: LocationId'],[],'Nơi đi và nơi đến khác nhau.','routes')
cls('TripStop','domain model',['+ id: StopId','+ sequenceNo: Int','+ addressText: String','+ capabilities: Set<StopCapability>'],[],'Địa chỉ đọc được không cần bản đồ; chọn đón trước trả.','trip_stops')
cls('TripPolicy','immutable snapshot',['+ id: PolicyId','+ version: Int','+ childRules: String','+ paymentTerms: PaymentTerms'],['+ needsPrepayment(): Boolean'],'Đầy đủ child/luggage/cancellation/payee trong DTO; lịch sử không bị ghi đè.','trip_policies')
cls('TripUpdate','read model',['+ id: UpdateId','+ kind: UpdateKind','+ message: String','+ updatedAt: Instant'],[],'Thông tin thay đổi theo sự kiện; không phải GPS hoặc push.','trip_updates')
cls('MoneyVnd','value object',['+ value: Long'],['+ plus(other: MoneyVnd): MoneyVnd','+ format(): String'],'Giá trị không âm, đơn vị VND; kiểm tra overflow. Bút toán có dấu dùng SignedVnd riêng.')
cls('BookingDraft','local domain model',['+ draftId: DraftId','+ ownerId: UserId','+ tripId: TripId','+ form: BookingForm'],['+ validate(policy: TripPolicy): ValidationResult'],'Nháp bền vững; không phải đơn đã được máy chủ tiếp nhận.','local_drafts (Android only)')
cls('Booking','aggregate read model',['+ id: BookingId','+ status: BookingStatus','+ rowVersion: Int','+ currentRevision: BookingRevision?'],['+ hasConfirmedSeat(): Boolean'],'Có liên kết quote/money/confirmation theo DTO chi tiết; không tải toàn bộ lịch sử mặc định.','bookings')
cls('BookingRevision','immutable snapshot',['+ id: RevisionId','+ revisionNo: Int','+ seatCount: Int','+ contact: ContactSnapshot'],['+ totalPeople(): Int'],'Dữ liệu yêu cầu đã gửi; sửa tạo revision mới.','booking_revisions')
cls('Passenger','immutable snapshot',['+ name: String','+ ageBand: String?','+ isBooker: Boolean'],[],'Không yêu cầu tài khoản riêng hoặc giấy tờ khi chính sách không cần.','passengers')
cls('LuggageItem','immutable snapshot',['+ id: LuggageItemId','+ pieceCount: Int','+ description: String'],[],'Không có dòng nghĩa là không có hành lý.','luggage_items')
cls('BookingReview','read model',['+ id: ReviewId','+ revisionId: RevisionId','+ decision: ReviewDecision'],[],'Kết quả xét duyệt đúng revision; chưa cấp chỗ.','booking_reviews')
cls('LuggageDecision','read model',['+ luggageItemId: LuggageItemId','+ acceptedPieces: Int','+ decision: LuggageDecisionType'],[],'Chấp nhận một phần phải được xử lý theo revision/thỏa thuận mới.','luggage_decisions')
cls('Quote','immutable offered snapshot',['+ id: QuoteId','+ version: Int','+ total: MoneyVnd?','+ prepay: MoneyVnd?'],['+ isComplete(): Boolean'],'isComplete chỉ kiểm tra snapshot; OFFERED/phiên bản hiện hành/đồng ý do server quyết định.','quotes')
cls('QuoteLine','immutable snapshot',['+ kind: QuoteLineKind','+ description: String','+ amount: MoneyVnd?'],[],'NULL là khoản chưa xác định, không phải số 0.','quote_lines')
cls('QuoteAcceptance','read model',['+ quoteId: QuoteId','+ acceptedBy: UserId','+ acceptedAt: Instant'],[],'Bằng chứng đồng ý chính xác một phiên bản.','quote_acceptances')
cls('SeatConfirmation','read model',['+ confirmationCode: String','+ bookingId: BookingId','+ seatCount: Int','+ status: AllocationStatus'],[],'Projection allocation; chỉ có sau backend cam kết.','seat_allocations')
cls('ChangeRequest','read model',['+ id: ChangeId','+ bookingId: BookingId','+ kind: ChangeKind','+ status: ChangeStatus'],[],'Gửi đề nghị chưa hủy chỗ hiện tại.','change_requests')
cls('ChangeProposal','immutable offered snapshot',['+ id: ProposalId','+ version: Int','+ replacementBookingId: BookingId?','+ acceptedAt: Instant?'],[],'Chứa phí/điều kiện/báo giá thay thế; backend chốt theo phiên bản.','change_proposals')
cls('PaymentClaim','read model',['+ id: ClaimId','+ bookingId: BookingId','+ claimed: MoneyVnd','+ status: ClaimStatus'],[],'Khách tự khai, không được dùng tính tiền đã nhận.','payment_claims')
cls('PaymentReceipt','restricted read model',['+ id: ReceiptId','+ originalBookingId: BookingId','+ amount: MoneyVnd','+ confirmedAt: Instant'],[],'Thông tin khoản nhận được cấp theo quyền; confirmedAt là thời điểm xác nhận trên DTO, ánh xạ created_at của receipt.','payment_receipts')
cls('MoneySummary','read projection',['+ due: MoneyVnd','+ netFunds: MoneyVnd','+ remaining: MoneyVnd','+ excess: MoneyVnd'],[],'Do server tổng hợp; trên app luôn kèm fetchedAt để không coi số cũ là số dư ghi mới.','v_booking_money')
cls('ChargeEntry','server entity',['+ bookingId: BookingId','+ delta: SignedVnd','+ kind: ChargeKind'],[],'Sổ nghĩa vụ phải trả, chỉ backend ghi; không phải Room entity.','charge_entries')
cls('FundPosting','server entity',['+ receiptId: ReceiptId','+ bookingId: BookingId','+ delta: SignedVnd','+ movementKey: UUID?'],[],'Bút toán phân bổ/chuyển/hoàn; không cung cấp toàn bộ sổ cho khách.','fund_postings')
cls('RefundObligation','restricted read model',['+ id: ObligationId','+ bookingId: BookingId','+ authorized: MoneyVnd','+ status: RefundStatus'],[],'Khoản được duyệt phải hoàn, chưa phải thực hoàn.','refund_obligations')
cls('RefundPayment','restricted read model',['+ id: RefundId','+ obligationId: ObligationId','+ amount: MoneyVnd','+ paidAt: Instant'],[],'Khoản thực hoàn đã kiểm tra, không gọi ngân hàng từ client.','refund_payments')

cls('OperationCoordinator','interface',[],['+ prepare(owner, payload): PendingOperation','+ execute(operation): CommandOutcome<OperationResult>','+ reconcile(owner, key): CommandOutcome<OperationResult>'],'Cổng đối soát; use case không phụ thuộc DAO hoặc HTTP cụ thể.')
cls('DefaultOperationCoordinator','data orchestration',['- pending: PendingOperationDao','- gateway: OperationGateway','- session: SessionStore'],['+ prepare(owner, payload): PendingOperation','+ execute(operation): CommandOutcome<OperationResult>','+ reconcile(owner, key): CommandOutcome<OperationResult>'],'Giữ key/payload đúng tài khoản; chuẩn bị trước gửi; không retry khác key.')
cls('OperationGateway','interface',[],['+ dispatch(operation): CommandOutcome<OperationResult>','+ lookup(owner, type, key): OperationResult'],'Cổng gửi/tra thao tác; adapter định tuyến tới API của feature, không phải mọi command đều gọi BookingApi.')
cls('PendingOperation','operation model',['+ ownerId: UserId','+ key: OperationKey','+ payloadHash: String','+ state: SendState'],[],'Descriptor thuần, không có Room annotation; mapper chuyển sang PendingOperationEntity.','pending_operations (Android only)')
cls('DraftDao','Room DAO',[],['+ save(entity: DraftEntity): Unit','+ get(owner, id): DraftEntity?','+ purge(owner): Unit'],'Mọi truy vấn private có khóa owner.','local_drafts (Android only)')
cls('CacheDao','Room DAO',[],['+ observe(owner, type, id): Flow<CacheEntity?>','+ upsert(entity: CacheEntity): Unit','+ purge(owner): Unit'],'Cache có fetchedAt/serverVersion; public cache được phân vùng rõ.','local_cache (Android only)')
cls('PendingOperationDao','Room DAO',[],['+ upsert(entity: PendingOperationEntity): Unit','+ get(owner, key): PendingOperationEntity?','+ listUnresolved(owner): List<PendingOperationEntity>'],'Không trả/gửi hàng đợi của tài khoản khác.','pending_operations (Android only)')
cls('DraftEntity','Room entity',['+ ownerKey: String','+ draftId: UUID','+ payloadJson: String','+ updatedAt: Instant'],[],'Dữ liệu nháp trên máy; mapper sang BookingDraft.','local_drafts (Android only)')
cls('CacheEntity','Room entity',['+ ownerKey: String','+ entityKey: String','+ payloadJson: String','+ fetchedAt: Instant'],[],'Cache tách theo owner; có thêm serverVersion/type trong schema local.','local_cache (Android only)')
cls('PendingOperationEntity','Room entity',['+ ownerKey: String','+ clientKey: String','+ payloadHash: String','+ sendState: SendState'],[],'Lưu payload/type/version cùng key trước gửi; mapper sang PendingOperation.','pending_operations (Android only)')
cls('BookingMapper','data mapper',[],['+ fromDto(dto: BookingDto): Booking','+ fromDraft(entity: DraftEntity): BookingDraft','+ toDraftEntity(owner, draft): DraftEntity'],'Chuyển dữ liệu có kiểm tra null/version; không tự tạo xác nhận chỗ khi DTO thiếu.')
cls('RoomAppDatabase','local database',[],['+ drafts(): DraftDao','+ cache(): CacheDao','+ pendingOperations(): PendingOperationDao'],'Cấu trúc Room riêng, không sao chép 33 bảng server vào Android.')
cls('SessionStore','interface',[],['+ currentOwner(): UserId?','+ sessionGeneration(): Long','+ clear(): Unit'],'Lưu xác thực theo cơ chế bảo vệ phù hợp; token không nằm trong Room nghiệp vụ.')
cls('SessionBoundary','data guard',['- session: SessionStore'],['+ capture(): SessionStamp','+ assertCurrent(stamp): Boolean','+ invalidate(): Unit'],'Chặn response chậm của tài khoản A ghi cache/UI sau khi đổi sang B.')

cls('BackendBookingService','server service',[],['+ submit(cmd, principal): Booking','+ acceptQuote(cmd, principal): QuoteAcceptance','+ confirmSeats(cmd, principal): SeatConfirmation'],'Chỉ backend có quyền quyết định chỗ; kiểm tra đầy đủ trong transaction.')
cls('AuthorizationPolicy','server policy',[],['+ requireOwner(principal, booking): Unit','+ requireStaff(principal, trip, capability): Unit'],'Đọc quyền hiện hành; không tin ownerId/role từ payload client.')
cls('CapacityPolicy','server policy',[],['+ assertAvailable(trip, seats, tx): Unit'],'Kiểm tra trong khóa/giao dịch cùng bước phân bổ; không tách kiểm tra khỏi commit.')
cls('PaymentLedgerService','server service',[],['+ recordReceipt(cmd, tx): PaymentReceipt','+ transferFunds(cmd, tx): Unit','+ recordRefund(cmd, tx): RefundPayment'],'Khóa số dư và nguồn tiền; kiểm tra đối ứng, nghĩa vụ hoàn và chống trùng.')
cls('ChangeService','server service',[],['+ request(cmd, principal): ChangeRequest','+ commitCancel(cmd, principal): ChangeRequest','+ commitChange(cmd, principal): ChangeRequest'],'Chốt đổi cả đơn, chỗ và tiền trong một transaction, giữ đơn cũ nếu lỗi.')
cls('TransactionRunner','server interface',[],['+ run(block: TransactionBlock): T'],'Giao dịch DB; retry serialization/deadlock cùng operation key; không HTTP trong transaction.')
cls('PostgreSqlStore','server interface',[],['+ lockBooking(id, tx): Booking','+ lockTrips(ids, tx): List<Trip>','+ persist(events, tx): Unit'],'Cổng persistence backend tới schema 33 bảng; Android không import lớp này.')
cls('OperationService','server service',[],['+ begin(principal, type, key, hash, tx): OperationResult','+ complete(key, result, tx): Unit'],'Bản ghi nghiệp vụ và kết quả operation cùng transaction.','operation_requests')
cls('AuditWriter','server service',[],['+ append(actor, action, before, after, tx): Unit'],'Nhật ký có kiểm soát dữ liệu nhạy cảm; không log token.','audit_events')
cls('OperationRecord','server entity',['+ actorId: UserId','+ key: OperationKey','+ payloadHash: String','+ status: OperationStatus'],[],'Bản ghi server để đối soát; không đồng nhất với local PendingOperation.','operation_requests')
cls('AuditEvent','server entity',['+ actorId: UserId?','+ entityType: String','+ entityId: UUID','+ action: String'],[],'Bản ghi audit append-only; chứa before/after đã giới hạn dữ liệu.','audit_events')

cls('AuthRepository','interface',[],['+ signIn(credentials): AuthOutcome','+ register(command): AuthOutcome','+ signOut(): Unit'],'C01/C02/U01; không phụ thuộc một nhà cung cấp Auth cụ thể.')
cls('DefaultAuthRepository','data implementation',['- api: AuthApi','- session: SessionStore'],['+ signIn(credentials): AuthOutcome','+ register(command): AuthOutcome','+ signOut(): Unit'],'Xác thực, ánh xạ tài khoản và kết thúc phiên; không lưu mật khẩu trong nháp.')
cls('AuthApi','remote interface',[],['+ signIn(credentials): SessionDto','+ register(command): AccountDto','+ revokeCurrentSession(): Unit'],'Dịch vụ Auth được lựa chọn khi triển khai.')
cls('LogoutUseCase','domain use case',['- auth: AuthRepository','- boundary: SessionBoundary','- local: AccountLocalStore'],['+ invoke(owner: UserId): Unit'],'Vô hiệu generation, dừng tác vụ account, khóa/xóa dữ liệu; offline vẫn logout local.')
cls('AccountLocalStore','interface',[],['+ isolateAndClear(owner: UserId): Unit','+ retainProtectedUnresolved(owner): Unit'],'Điều phối các DAO; giữ đối soát đúng chủ nếu chưa rõ kết quả, không gửi dưới user mới.')
cls('TripShareUseCase','domain use case',[],['+ build(trip: Trip, detail): SharePreview'],'Tạo nội dung xem trước không có tiền/danh sách khách; chưa gửi Intent.')
cls('AndroidIntentLauncher','interface',[],['+ openDialer(number: String): LaunchResult','+ share(preview: SharePreview): LaunchResult'],'Cổng platform ở presentation; UI thực hiện sau hành động chủ động.')
cls('AndroidIntentAdapter','platform implementation',[],['+ openDialer(number): LaunchResult','+ share(preview): LaunchResult'],'Dùng trình quay số/bảng chia sẻ; không gọi/gửi tự động, không coi mở intent là đã gửi.')

# Feature contracts: diagrams focus on structurally different paths; catalog covers all UC.
for name,methods,role in [
 ('ProfileRepository',['+ observeProfile(): Flow<Cached<User>>','+ updateProfile(cmd): CommandOutcome<User>'],'U02; không cập nhật ngầm liên hệ trong đơn cũ.'),
 ('PlanningRepository',['+ savePlan(cmd): CommandOutcome<TravelPlan>','+ deletePlan(cmd): CommandOutcome<Unit>'],'U03; kế hoạch không chiếm chỗ.'),
 ('GroupRepository',['+ create(cmd): CommandOutcome<TravelGroup>','+ joinOrLeave(cmd): CommandOutcome<GroupMembership>','+ updateGroup(cmd): CommandOutcome<TravelGroup>'],'U04–U06; mã mời và chủ nhóm kiểm tra tại server.'),
 ('TripRepository',['+ search(query): Flow<Cached<List<Trip>>>','+ saveTrip(cmd): CommandOutcome<Trip>','+ publishUpdate(cmd): CommandOutcome<TripUpdate>'],'U07/N01/N08; hủy chuyến là command transaction server riêng.'),
 ('QuoteRepository',['+ review(cmd): CommandOutcome<BookingReview>','+ offer(cmd): CommandOutcome<Quote>','+ respond(cmd): CommandOutcome<QuoteAcceptance?>'],'N03/N04/U10; phản hồi có thể là đề nghị sửa thay vì đồng ý.'),
 ('PaymentRepository',['+ claim(cmd): CommandOutcome<PaymentClaim>','+ confirmReceipt(cmd): CommandOutcome<PaymentReceipt>','+ confirmRefund(cmd): CommandOutcome<RefundPayment>'],'U11/N05/N10; các command xác nhận cần online và quyền server.'),
 ('ChangeRepository',['+ request(cmd): CommandOutcome<ChangeRequest>','+ propose(cmd): CommandOutcome<ChangeProposal>','+ resolve(cmd): CommandOutcome<ChangeRequest>'],'U13/N09; không ghép hai request HTTP hủy cũ/đặt mới để mô phỏng đổi nguyên tử.')]:cls(name,'interface',[],methods,role)

for name,repo,methods,role in [
 ('AuthViewModel','AuthRepository',['+ signIn(credentials): Unit','+ register(command): Unit'],'Điều khiển đăng nhập/đăng ký; đăng xuất gọi LogoutUseCase.'),
 ('ProfileViewModel','ProfileRepository',['+ load(): Unit','+ save(command): Unit'],'U02, phiên bản hồ sơ và lỗi trường nhập.'),
 ('PlanningViewModel','PlanningRepository',['+ savePlan(command): Unit','+ deletePlan(command): Unit'],'U03, bản nháp và ngày chưa xác định.'),
 ('GroupViewModel','GroupRepository',['+ create(command): Unit','+ joinOrLeave(command): Unit','+ update(command): Unit'],'U04–U06, quyền chủ nhóm.'),
 ('TripSearchViewModel','TripRepository',['+ search(query): Unit','+ selectTrip(id): Unit'],'U07, danh sách/chi tiết chuyến và dữ liệu cũ.'),
 ('MyTripsViewModel','BookingRepository',['+ observeMyBookings(): Unit','+ refresh(id): Unit'],'U12, trạng thái chỗ/hành lý/tiền riêng biệt.'),
 ('TripManagementViewModel','TripRepository',['+ saveTrip(command): Unit','+ cancelTrip(command): Unit','+ publishUpdate(command): Unit'],'N01/N08, quyền nhà xe và kết quả từ server.')]:
    cls(name,'presentation',['- repository: '+repo],methods,role)
    rel(name,'ViewModel','generalization','extends');rel(name,repo,label='feature contract')
rel('AuthViewModel','LogoutUseCase',label='logout workflow')

rel('BookingScreen','BookingViewModel','dependency','dispatch / observe')
rel('BookingViewModel','ViewModel','generalization','extends')
rel('StaffRequestViewModel','ViewModel','generalization','extends')
rel('BookingViewModel','BookingUiState','composition','owns','1','1')
rel('StaffRequestViewModel','StaffRequestUiState','composition','owns','1','1')
rel('BookingScreen','BookingAction','dependency','dispatch')
rel('BookingViewModel','SubmitBookingUseCase','dependency','invoke')
rel('BookingViewModel','RequestChangeUseCase','dependency','invoke')
rel('StaffRequestViewModel','ConfirmSeatsUseCase','dependency','invoke')
rel('BookingViewModel','QuoteRepository',label='quote response')
rel('BookingViewModel','PaymentRepository',label='self-report payment')
rel('StaffRequestViewModel','BookingRepository',label='list requests')
rel('StaffRequestViewModel','QuoteRepository',label='review / offer')
rel('StaffRequestViewModel','PaymentRepository',label='verify receipt / refund')
rel('StaffRequestViewModel','ChangeRepository',label='propose / resolve')
rel('SubmitBookingUseCase','BookingRepository','dependency','port')
rel('SubmitBookingUseCase','OperationCoordinator','dependency','prepare / reconcile')
rel('ConfirmSeatsUseCase','BookingRepository','dependency','server command')
rel('RequestChangeUseCase','ChangeRepository','dependency','port')
rel('DefaultBookingRepository','BookingRepository','realization','implements')
rel('DefaultBookingRepository','BookingApi','dependency','HTTP')
rel('DefaultBookingRepository','BookingLocalStore','dependency','cache / draft')
rel('DefaultBookingRepository','OperationCoordinator','dependency','execute prepared key')
rel('BookingApi','BackendBookingService','dependency','remote boundary')
rel('RoomBookingLocalStore','BookingLocalStore','realization','implements')
rel('RoomBookingLocalStore','DraftDao','dependency','persist draft')
rel('RoomBookingLocalStore','CacheDao','dependency','observe cache')
rel('RoomAppDatabase','DraftDao','association','provides','1','1')
rel('RoomAppDatabase','CacheDao','association','provides','1','1')
rel('RoomAppDatabase','PendingOperationDao','association','provides','1','1')
rel('DefaultOperationCoordinator','OperationCoordinator','realization','implements')
rel('DefaultOperationCoordinator','PendingOperationDao','dependency','store key before send')
rel('DefaultOperationCoordinator','SessionStore','dependency','check owner')
rel('DefaultOperationCoordinator','OperationGateway','dependency','dispatch / lookup')
rel('PendingOperationDao','PendingOperationEntity','dependency','persist')
rel('DraftDao','DraftEntity','dependency','persist')
rel('CacheDao','CacheEntity','dependency','persist')
rel('RoomBookingLocalStore','BookingMapper','dependency','map local models')
rel('DefaultBookingRepository','BookingMapper','dependency','map DTO')
rel('ReconcileOperationUseCase','OperationCoordinator','dependency','reconcile')
rel('AppModule','DefaultBookingRepository','dependency','construct / bind')
rel('AppModule','SessionBoundary','dependency','construct')
rel('OperationService','OperationRecord','dependency','persist in transaction')
rel('AuditWriter','AuditEvent','dependency','append')

rel('User','StaffPermission','association','staff profile','1','0..*')
rel('Operator','StaffPermission','association','grants','1','0..*')
rel('StaffPermission','TripAssignment','association','assigned trips','1','0..*')
rel('User','TravelPlan','association','owner','1','0..*')
rel('User','TravelGroup','association','organizer','1','0..*')
rel('User','GroupMembership','association','member','1','0..*')
rel('TravelGroup','GroupMembership','association','membership','1','0..*')
rel('TripAssignment','Trip','association','trip','0..*','1')
rel('Operator','Trip','association','operates','1','0..*')
rel('Trip','Route','association','route','0..*','1')
rel('Route','Location','association','origin / destination','0..*','2')
rel('Trip','TripStop','composition','stops','1','0..*')
rel('Trip','TripPolicy','association','policy versions','1','0..*')
rel('Trip','TripUpdate','association','updates','1','0..*')
rel('TripRepository','Trip','dependency','returns')
rel('TripPolicy','MoneyVnd','dependency','payment terms')
rel('User','Booking','association','owns','1','0..*')
rel('Trip','Booking','association','requested trip','1','0..*')
rel('Booking','BookingRevision','association','revisions','1','0..*')
rel('BookingRevision','Passenger','composition','travellers','1','1..*')
rel('BookingRevision','LuggageItem','composition','items','1','0..*')
rel('BookingRevision','BookingReview','association','reviews','1','0..*')
rel('BookingReview','LuggageDecision','composition','decisions','1','0..*')
rel('LuggageDecision','LuggageItem','association','judges','0..*','1')
rel('Booking','Quote','association','quotes','1','0..*')
rel('Quote','BookingRevision','association','priced revision','0..*','1')
rel('Quote','QuoteLine','composition','lines','1','1..*')
rel('Quote','QuoteAcceptance','association','acceptance','1','0..1')
rel('Booking','SeatConfirmation','association','confirmation','1','0..1')
rel('SeatConfirmation','Quote','association','accepted price','0..1','1')
rel('Booking','ChangeRequest','association','requests','1','0..*')
rel('ChangeRequest','ChangeProposal','association','versions','1','0..*')
rel('ChangeProposal','Booking','association','replacement','0..*','0..1')
rel('Booking','PaymentClaim','association','self-report','1','0..*')
rel('Booking','PaymentReceipt','association','original receipt','1','0..*')
rel('Booking','MoneySummary','association','projection','1','0..1')
rel('Booking','ChargeEntry','association','due ledger','1','0..*')
rel('Booking','RefundObligation','association','authorized refund','1','0..*')
rel('RefundObligation','RefundPayment','association','actual refunds','1','0..*')
rel('PaymentReceipt','FundPosting','association','source funds','1','1..*')
rel('Booking','FundPosting','association','allocated funds','1','0..*')
rel('RefundPayment','FundPosting','association','refund debits','0..1','1..*')

for a,b,label in [('BackendBookingService','AuthorizationPolicy','authorize'),('BackendBookingService','CapacityPolicy','check inside tx'),('BackendBookingService','TransactionRunner','atomic commit'),('BackendBookingService','PostgreSqlStore','persist'),('BackendBookingService','OperationService','idempotency'),('ChangeService','TransactionRunner','both bookings in one tx'),('ChangeService','PaymentLedgerService','transfer / obligations'),('ChangeService','CapacityPolicy','new capacity inside tx'),('ChangeService','AuthorizationPolicy','authorize'),('ChangeService','PostgreSqlStore','persist'),('PaymentLedgerService','PostgreSqlStore','lock and post'),('PaymentLedgerService','AuthorizationPolicy','verify capability'),('OperationService','PostgreSqlStore','save result in tx'),('BackendBookingService','AuditWriter','append in tx')]:rel(a,b,label=label)
rel('DefaultAuthRepository','AuthRepository','realization','implements')
rel('DefaultAuthRepository','AuthApi','dependency','authenticate / revoke')
rel('DefaultAuthRepository','SessionStore','dependency','protected session')
rel('LogoutUseCase','AuthRepository','dependency','sign out')
rel('LogoutUseCase','SessionBoundary','dependency','invalidate first')
rel('LogoutUseCase','AccountLocalStore','dependency','isolate owner data')
rel('SessionBoundary','SessionStore','dependency','generation + owner')
rel('AndroidIntentAdapter','AndroidIntentLauncher','realization','implements')
rel('TripShareUseCase','Trip','dependency','safe summary')
rel('BookingScreen','TripShareUseCase','dependency','preview')
rel('BookingScreen','AndroidIntentLauncher','dependency','launch on user action')

view('CD01','Kiến trúc Android và ranh giới backend','BookingScreen BookingViewModel SubmitBookingUseCase BookingRepository DefaultBookingRepository BookingApi BookingLocalStore AppModule BackendBookingService')
view('CD02','Presentation: trạng thái và hành động','BookingScreen BookingViewModel BookingUiState BookingAction ViewModel SubmitBookingUseCase StaffRequestUiState StaffRequestViewModel ConfirmSeatsUseCase')
view('CD03','Tài khoản, quyền và nhóm cùng quê','Operator StaffPermission User Trip TripAssignment TravelPlan TravelGroup GroupMembership')
view('CD04','Mô hình chuyến và chính sách','Location Route Trip TripStop TripPolicy TripUpdate TripRepository MoneyVnd')
view('CD05','Yêu cầu, hành lý, báo giá và chỗ','Booking SeatConfirmation Quote BookingRevision BookingReview QuoteAcceptance Passenger LuggageDecision QuoteLine LuggageItem')
view('CD06','Đổi/hủy và dữ liệu tài chính','ChangeRequest Booking ChangeProposal ChargeEntry MoneySummary PaymentClaim RefundObligation PaymentReceipt FundPosting RefundPayment')
view('CD07','Repository, dữ liệu cục bộ và đối soát','BookingRepository DefaultBookingRepository BookingApi BookingLocalStore RoomBookingLocalStore OperationCoordinator DraftDao CacheDao DefaultOperationCoordinator OperationGateway PendingOperationDao')
view('CD08','Các lớp backend liên quan — không nằm trong APK','AuthorizationPolicy BackendBookingService OperationService CapacityPolicy ChangeService PostgreSqlStore TransactionRunner PaymentLedgerService AuditWriter')
view('CD09','Phiên đăng nhập và tích hợp Android','AuthRepository DefaultAuthRepository AuthApi LogoutUseCase SessionBoundary SessionStore AccountLocalStore AndroidIntentLauncher AndroidIntentAdapter BookingScreen TripShareUseCase')

def route_edges(c,pos,edges,w,bottom,cw,ch):
    blocked={(xx,yy) for bx,by in pos.values() for xx in range(bx,bx+cw+1,10) for yy in range(by,by+ch+1,10)}
    ports={n:sum(e['a']==n or e['b']==n for e in edges) for n in pos};used={n:0 for n in pos};busy={}
    def path(start,goal):
        q=[(0,0,start,-1)];scores={(start,-1):0};prev={}
        while q:
            _,cost,at,d=heapq.heappop(q)
            if cost>scores.get((at,d),1e12):continue
            if at==goal:
                key=(at,d);pts=[]
                while key in prev:pts.append(key[0]);key=prev[key]
                pts.append(start);pts.reverse()
                for p in pts:busy[p]=busy.get(p,0)+1
                return [p for i,p in enumerate(pts) if i in (0,len(pts)-1) or not ((pts[i-1][0]==p[0]==pts[i+1][0]) or (pts[i-1][1]==p[1]==pts[i+1][1]))]
            for nd,(dx,dy) in enumerate(((10,0),(-10,0),(0,10),(0,-10))):
                nx=(at[0]+dx,at[1]+dy)
                if nx in blocked or not (10<=nx[0]<=w-10 and 120<=nx[1]<=bottom+30):continue
                nc=cost+1+(0.4 if d not in (-1,nd) else 0)+busy.get(nx,0)*0.5
                if nc<scores.get((nx,nd),1e12):
                    scores[(nx,nd)]=nc;prev[(nx,nd)]=(at,d)
                    heapq.heappush(q,(nc+(abs(nx[0]-goal[0])+abs(nx[1]-goal[1]))/10,nc,nx,nd))
        raise AssertionError((start,goal))
    for i,e in enumerate(edges):
        a,b=e['a'],e['b'];ax,ay=pos[a];bx,by=pos[b];used[a]+=1;used[b]+=1
        ya=ay+80+round(used[a]*230/(ports[a]+1)/10)*10;yb=by+80+round(used[b]*230/(ports[b]+1)/10)*10
        if ax==bx:x1=x2=ax+cw if ax+cw+150<w else ax
        elif ax<bx:x1=ax+cw;x2=bx
        else:x1=ax;x2=bx+cw
        da=1 if x1==ax+cw else -1;db=1 if x2==bx+cw else -1
        pts=[(x1,ya)]+path((x1+da*20,ya),(x2+db*20,yb))+[(x2,yb)]
        color={'dependency':'#6F7F93','association':'#326B96','composition':'#277764','realization':'#895987','generalization':'#895987'}[e['kind']]
        c.line(pts,color,dash=e['kind'] in ('dependency','realization'),arrow=e['kind']=='dependency')
        if e['kind'] in ('realization','generalization'):
            # Hollow triangle pointing at the abstraction/superclass.
            c.line([(x2+db*15,yb-7),(x2,yb),(x2+db*15,yb+7),(x2+db*15,yb-7)],color,width=1.8)
        if e['kind']=='composition':
            points=[(x1,ya),(x1+da*9,ya-6),(x1+da*18,ya),(x1+da*9,ya+6)]
            c.d.polygon([(x*canvas.SCALE,y*canvas.SCALE) for x,y in points],fill=color)
            c.svg.append('<polygon points="'+' '.join(f'{x},{y}' for x,y in points)+f'" fill="{color}"/>')
        if e['left']:c.text(x1+da*35,ya-12,e['left'],12,color=color,bg=True)
        if e['right']:c.text(x2+db*35,yb+12,e['right'],12,color=color,bg=True)
        p1,p2=max(zip(pts,pts[1:]),key=lambda z:abs(z[0][0]-z[1][0])+abs(z[0][1]-z[1][1]))
        c.text((p1[0]+p2[0])/2,(p1[1]+p2[1])/2,f'R{i+1:02}',12,color=color,bg=True)

def render(id,title,names):
    cols=3;cw=410;ch=350;gx=170;gy=140;w=100+cols*cw+(cols-1)*gx
    pos={n:(50+i%cols*(cw+gx),150+i//cols*(ch+gy)) for i,n in enumerate(names)}
    edges=[e for e in EDGES if e['a'] in names and e['b'] in names]
    bottom=150+math.ceil(len(names)/cols)*(ch+gy)-gy
    h=bottom+190+math.ceil(len(edges)/2)*40
    c=canvas.Canvas(w,h);c.text(w/2,36,id+' — '+title,25,bold=True)
    c.text(w/2,76,'+ public · - private · # protected · ?: nullable · Thuộc tính/phương thức tiêu biểu',16)
    c.text(w/2,106,'Mũi tên UML: dependency nét đứt; realization tam giác rỗng nét đứt; generalization tam giác rỗng; composition thoi đặc.',14)
    route_edges(c,pos,edges,w,bottom,cw,ch)
    for n in names:
        t=CLASSES[n];x,y=pos[n];color='#FBEBDD' if t['kind'].startswith('server') else '#E9F0FA' if t['kind']=='interface' else '#ECF5F1' if 'model' in t['kind'] or 'snapshot' in t['kind'] else '#F1ECF8'
        c.rect(x,y,cw,ch,fill='white',stroke='#57718A');c.rect(x,y,cw,62,fill=color,stroke='#57718A')
        c.text(x+cw/2,y+18,'«'+t['kind']+'»',13,color=canvas.MUTED)
        c.text(x+cw/2,y+42,n,20,bold=True)
        yy=y+83
        for a in t['attrs']:
            lines=canvas.wrap(a,cw-28,15);c.text(x+14,yy,lines,15,anchor='start');yy+=len(lines)*21+3
        split=max(y+145,yy+3);c.line([(x,split),(x+cw,split)],'#A7B6C6')
        yy=split+20
        for method in t['methods']:
            lines=canvas.wrap(method,cw-28,14);c.text(x+14,yy,lines,14,anchor='start');yy+=len(lines)*20+7
        assert yy<y+ch-5,(n,yy,y+ch)
        if not t['methods']:c.text(x+cw/2,split+25,'Dữ liệu bất biến / projection',13,color=canvas.MUTED)
    c.text(55,bottom+45,'Quan hệ UML trong góc nhìn này:',18,bold=True,anchor='start')
    for i,e in enumerate(edges):
        label=f'R{i+1:02}  {e["a"]} → {e["b"]}  [{e["kind"]}]'
        c.text(55+i%2*w/2,bottom+85+i//2*40,label,12,anchor='start')
    c.text(w/2,h-25,'Thiết kế logic đề xuất · Chữ ký rút gọn, tác vụ I/O dùng suspend · Không phải mã Android đã triển khai',14,color=canvas.MUTED)
    canvas.OUT=ROOT;c.save(id.lower())
    return edges

def puml(names,edges,title):
    out=['@startuml','skinparam classAttributeIconSize 0','skinparam defaultFontName Arial','skinparam shadowing false','hide empty members','title '+title]
    for n in names:
        t=CLASSES[n];decl='interface' if t['kind'] in ('interface','remote interface','server interface','Room DAO') else 'abstract class' if t['kind']=='framework abstract' else 'class'
        out += [f'{decl} {n} <<{t["kind"]}>> {{']+t['attrs']+['--']+t['methods']+['}']
    arrows={'dependency':'..>','association':'--','composition':'*--','realization':'..|>','generalization':'--|>'}
    for e in edges:
        left=(' "'+e['left']+'"') if e['left'] else '';right=('"'+e['right']+'" ') if e['right'] else ''
        out.append(f'{e["a"]}{left} {arrows[e["kind"]]} {right}{e["b"]} : {e["label"]}')
    return '\n'.join(out+['@enduml',''])

if __name__=='__main__':
    ROOT.mkdir(exist_ok=True)
    for id,title,names in VIEWS:
        edges=render(id,title,names);(ROOT/(id.lower()+'.puml')).write_text(puml(names,edges,title),encoding='utf-8');print(id,len(names),'classes')
    (ROOT/'class-diagram-full.puml').write_text(puml(list(CLASSES),EDGES,'Mô hình lớp đầy đủ — dùng các góc nhìn chi tiết để đọc'),encoding='utf-8')
    (ROOT/'class-model.json').write_text(json.dumps(dict(classes=CLASSES,relations=EDGES,views=VIEWS),ensure_ascii=False,indent=2),encoding='utf-8')
    catalog=['# Danh mục lớp','','Chữ ký logic rút gọn, chưa phải code Kotlin có thể biên dịch. Xem [thiết kế](CLASS_DESIGN.md) để biết kiểu hỗ trợ, suspend/Flow, error contract và ánh xạ use case.','']
    for n,t in CLASSES.items():
        catalog+=['## '+n,'','**Loại:** '+t['kind']+'. '+t['role'],'']
        if t['tables']:catalog+=['**Dữ liệu:** '+t['tables']]
        if t['attrs']:catalog+=['','Thuộc tính:']+['- `'+x+'`' for x in t['attrs']]
        if t['methods']:catalog+=['','Phương thức:']+['- `'+x+'`' for x in t['methods']]
        catalog+=['']
    (ROOT/'CLASS_CATALOG.md').write_text('\n'.join(catalog),encoding='utf-8')
    md=['# Class diagram — Ứng dụng Android','','[Thiết kế lớp](CLASS_DESIGN.md) · [Danh mục lớp](CLASS_CATALOG.md) · [PlantUML đầy đủ](class-diagram-full.puml) · [Trang xem](index.html)','','Các sơ đồ là các góc nhìn của cùng một mô hình. Lớp xuất hiện lại không phải một bản sao. Những repository đơn giản chỉ được liệt kê trong catalog và bảng truy vết để tránh sơ đồ tổng quan quá lớn.','']
    for id,title,_ in VIEWS:md+=['## '+id+' — '+title,'',f'[PNG]({id.lower()}.png) · [SVG]({id.lower()}.svg) · [PlantUML]({id.lower()}.puml)','',f'![{title}]({id.lower()}.png)','']
    (ROOT/'README.md').write_text('\n'.join(md),encoding='utf-8')
    nav=''.join(f'<a href="#{id}">{id} · {escape(title)}</a>' for id,title,_ in VIEWS)
    sections=''.join(f'<section id="{id}"><h2>{id} · {escape(title)}</h2><p><a href="{id.lower()}.svg">SVG phóng to</a> · <a href="{id.lower()}.png">PNG</a> · <a href="{id.lower()}.puml">PlantUML</a></p><img src="{id.lower()}.svg" alt="{escape(title)}"></section>' for id,title,_ in VIEWS)
    html='<!doctype html><html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Class diagram — Về Quê</title><style>body{margin:0;font:16px Arial;background:#f3f6fa;color:#17324d}aside{position:fixed;inset:0 auto 0 0;width:280px;padding:24px;box-sizing:border-box;background:white;border-right:1px solid #ced8e5;overflow:auto}a{color:#246593}aside a{display:block;padding:9px 0}main{margin-left:280px;padding:28px}section{background:white;border:1px solid #d8e1ed;padding:22px;margin:24px 0}img{width:100%;height:auto}p{line-height:1.6}@media(max-width:800px){aside{position:static;width:auto}main{margin:0;padding:16px}}</style><aside><h2>Class diagram</h2>'+nav+'<hr><a href="CLASS_DESIGN.md">Thiết kế và truy vết</a><a href="CLASS_CATALOG.md">Danh mục lớp</a><a href="class-diagram-full.puml">PlantUML đầy đủ</a></aside><main><h1>Thiết kế lớp ứng dụng Android</h1><p>MVVM + Repository · UseCase cho tác vụ cần phối hợp · Model bất biến · Backend giữ quyền quyết định chỗ/tiền. Đây là thiết kế đề xuất, chưa phải ứng dụng đã triển khai. CD08 chỉ mô tả phía máy chủ, không nằm trong APK.</p>'+sections+'</main></html>'
    (ROOT/'index.html').write_text(html,encoding='utf-8')
