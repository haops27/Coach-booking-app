# Thiết kế cơ sở dữ liệu — Ứng dụng Android đặt vé xe khách

Phiên bản 1.0, ngày 18/12/2026. Cơ sở: [PRD](../PRD.md), [26 use case](../USE_CASE_SPECIFICATION.md) và [17 sequence diagram](../diagrams/sequence/README.md). Đây là thiết kế đề xuất cho MVP; các chính sách kinh doanh chưa chốt vẫn dùng dữ liệu giả lập, không tự đặt tỷ lệ cọc/phí/hoàn.

## 1. Kết quả thiết kế

- **33 bảng quan hệ**, tách dữ liệu người dùng, chuyến, yêu cầu, báo giá, tiền và lịch sử vận hành.
- **[Trang xem ERD](index.html)** và [danh mục sơ đồ](ERD.md): bản tổng quan cùng các góc nhìn chi tiết. Các bảng xuất hiện lại giữa sơ đồ là cùng một bảng, không phải bản sao.
- **[Từ điển dữ liệu](DATA_DICTIONARY.md)**: tên trường, kiểu, NULL, khóa và ý nghĩa.
- **[DDL PostgreSQL](schema.postgresql.sql)**: cấu trúc tham chiếu có PK/FK/CHECK/UNIQUE/index, hai trigger bảo vệ sức chứa và view tài chính.
- **[Nguồn DBML](schema.dbml)**, [Mermaid ERD đầy đủ](erd-full.mmd), [mô hình JSON](model.json): phục vụ chỉnh sửa và dựng sơ đồ.

PostgreSQL được chọn làm **phương án cơ sở dữ liệu máy chủ tham chiếu**, chưa phải công nghệ client bắt buộc. Android gọi dịch vụ nghiệp vụ có xác thực, không giữ thông tin đăng nhập cơ sở dữ liệu hoặc kết nối trực tiếp tới PostgreSQL. Cơ sở dữ liệu cục bộ trên Android chỉ lưu nháp/cache/hàng đợi đối soát; không quyết định ai đã có chỗ hoặc ai đã trả tiền.

DDL là cấu trúc khởi đầu, không phải backend đầy đủ. Mục 8 chỉ rõ ràng buộc nào được cơ sở dữ liệu thực thi và phần nào bắt buộc phải lập trình thêm ở dịch vụ. Không coi việc chạy được DDL là đã bảo đảm toàn bộ nghiệp vụ.

## 2. Các lựa chọn thiết kế

| Lựa chọn | Lý do và hệ quả |
|---|---|
| UUID cho khóa chính | Cấp ID/mã thao tác trước khi gửi, phù hợp phục hồi mạng. UUID do ứng dụng/dịch vụ cấp; mã hiển thị cho khách lưu riêng. |
| Thời gian `timestamptz`, ngày dự kiến `date` | Lưu thời điểm tuyệt đối, hiển thị giờ Việt Nam. Ngày chưa biết dùng NULL, không dùng ngày giả. |
| Tiền `bigint`, đơn vị VND | Tiền nguyên; tránh dùng float. Khoản phí chưa biết dùng NULL, không nhập 0 thay thế. |
| Xác thực tách khỏi hồ sơ | `users.auth_subject` liên kết tài khoản Auth. Không lưu mật khẩu/token trong bảng hồ sơ hoặc audit. Đăng ký/đăng nhập/thu hồi phiên là trách nhiệm Auth; nhà xe được cấp quyền sau xác thực. |
| Vai trò theo nhà xe và chuyến | Một người có thể là khách, đồng thời là nhân viên một nhà xe. Không dùng một cột `role` duy nhất cho mọi tình huống. |
| Không chọn ghế đánh số | `seat_allocations` lưu số chỗ đã xác nhận. Không thêm bảng Seat/VehicleLayout vào MVP. |
| Phiên bản yêu cầu và báo giá riêng | Đối chiếu chính xác khách đã gửi gì, nhà xe duyệt gì và khách đồng ý giá nào. |
| Khai báo và tiền thực nhận riêng | `payment_claims` không được cộng vào tiền đã nhận. Chỉ `payment_receipts` đã xác minh tạo tiền thật trong sổ. |
| Sổ nghĩa vụ và sổ tiền tách riêng | Giá phải trả khác tiền đã nhận. Đổi chuyến không được sao chép khoản thu thành một giao dịch ngân hàng mới. |
| Không xóa dây chuyền lịch sử | FK mặc định NO ACTION; không CASCADE xóa đơn, báo giá hay tiền khi xóa tài khoản/nhóm. Dùng khóa, trạng thái và quy trình ẩn danh sau khi chốt chính sách lưu trữ. |
| JSON có giới hạn | Dùng cho snapshot điều kiện/địa chỉ/người nhận và audit. Quan hệ cần FK như đơn, khách, báo giá, tiền vẫn là cột quan hệ; không nhét toàn bộ đơn vào JSON. |

33 bảng phản ánh đủ phạm vi MVP đã đặc tả, bao gồm hai phía và lịch sử tiền/đổi chuyến. Đây không phải 33 màn hình. Nếu muốn giảm phạm vi môn học, nên cắt một chức năng và cập nhật PRD trước, thay vì gộp tiền/chỗ/báo giá thành một trạng thái không kiểm soát được.

## 3. Các nhóm bảng và use case

| Nhóm | Bảng | Use case |
|---|---|---|
| Tài khoản và quyền | users, operators, operator_staff, trip_staff | C01–C02, U01–U02; quyền N01–N10 |
| Tuyến và chuyến | locations, routes, trips, trip_stops, trip_policies | U07, N01 |
| Kế hoạch và nhóm | travel_plans, travel_groups, group_members | U03–U06 |
| Yêu cầu và xét duyệt | bookings, booking_revisions, passengers, luggage_items, booking_reviews, luggage_decisions | U08–U09, N02–N03 |
| Báo giá | quotes, quote_lines, quote_acceptances | U10, N04 |
| Chỗ xác nhận | seat_allocations | U12, N06–N07 |
| Đổi/hủy | change_requests, change_proposals | U13, N09 |
| Tài chính | payment_claims, payment_receipts, charge_entries, refund_obligations, refund_payments, fund_postings | U11, N05, N09–N10 |
| Vận hành | trip_updates, operation_requests, audit_events | N08, U12; EX01–EX07 và toàn bộ thao tác ghi |

U14 lấy thông tin được phép xem từ đơn/chuyến/hồ sơ, mở trình gọi hoặc bảng chia sẻ Android. Không cần bảng tin nhắn/cuộc gọi hoặc lưu danh bạ. C02 khóa/xóa dữ liệu phiên thiết bị; không xóa đơn trên máy chủ. FR11 báo cáo công đoàn là P1, chưa thêm bảng thống kê hay mở quyền dữ liệu cá nhân.

## 4. Quan hệ và vòng đời nghiệp vụ

### 4.1. Tài khoản, nhóm và quyền nhà xe

- `users` 1–N `travel_plans`, 1–N `bookings`, 1–N nhóm do mình tổ chức.
- `users` N–N `travel_groups` qua `group_members`, duy nhất một cặp người–nhóm. Rời rồi tham gia lại cập nhật cùng bản ghi, audit lưu lịch sử.
- Chủ nhóm phải là thành viên ACTIVE. Tạo nhóm và thêm chủ nhóm là một transaction. MVP không cho chủ nhóm rời trực tiếp; đóng nhóm không xóa thành viên/vé.
- `users` N–N `operators` qua `operator_staff`. Các cờ quyền thu tiền, hoàn tiền, xét duyệt, xác nhận chỗ, cập nhật và xử lý đổi/hủy độc lập.
- `scope=ALL_TRIPS` xem/xử lý trong nhà xe theo quyền chức năng. `ASSIGNED_TRIPS` cần thêm dòng `trip_staff`. FK ghép buộc nhân viên và chuyến cùng nhà xe.
- Nhân viên bị REVOKED mất quyền hiện tại nhưng lịch sử `confirmed_by/reviewed_by` vẫn giữ. Không cho khách sửa quyền trong hồ sơ.
- Mã mời nhóm dùng giá trị ngẫu nhiên đủ mạnh; lưu hash và giới hạn dò mã tại API. Mã chia sẻ được trả lúc tạo; muốn cấp lại cần quy trình quay vòng mã, không đọc ngược hash.

### 4.2. Tuyến, chuyến, điểm dừng và chính sách

- `routes` liên kết nơi đi/nơi đến trong `locations`; bảng địa phương có thể có cha, không hard-code danh mục tỉnh/huyện của một thời kỳ.
- `trips` thuộc một nhà xe và một tuyến; mỗi chuyến có nhiều `trip_stops` với thứ tự, khả năng đón/trả và địa chỉ bằng chữ.
- Lần gửi yêu cầu chọn điểm đón/trả thuộc đúng chuyến; FK ghép kiểm tra cùng chuyến. Dịch vụ kiểm tra điểm đón cho phép pickup, điểm trả cho phép dropoff và thứ tự đón trước trả.
- `trip_policies` chứa các phiên bản chính sách của chuyến. `trips.current_policy_id` trỏ đúng chính sách thuộc chuyến; công bố lần đầu phải tạo chuyến nháp → chính sách → cập nhật con trỏ trong transaction.
- Khi chính sách đã công bố hoặc được đơn tham chiếu, không sửa nội dung cũ. Tạo phiên bản mới; cập nhật giá cơ sở không thay giá khách đã đồng ý.
- `stop_snapshot` trong revision giữ lại địa chỉ/giờ đã giao cho khách, còn `trip_updates` cho biết thay đổi hiện tại. Một địa chỉ bị sửa không được làm mất bằng chứng thông tin cũ.

### 4.3. Yêu cầu, người đi cùng và hành lý

- `bookings` giữ danh tính đơn, chủ sở hữu, chuyến, trạng thái và con trỏ hiện hành. `group_id/plan_id` là tùy chọn, không bắt đặt qua nhóm/kế hoạch.
- Mỗi đơn có N `booking_revisions`. Khi sửa trước xác nhận, tạo revision mới; revision cũ và các dòng con không bị ghi đè.
- `passengers` chứa cả khách đặt nếu họ thực sự đi; không bắt mỗi người có tài khoản, không tự tính số chỗ bằng số người. Số chỗ lấy từ quy tắc trẻ em được công bố.
- Trước gửi revision, dịch vụ kiểm tra có ít nhất một hành khách, đủ thông tin liên hệ và quy tắc trẻ em/số chỗ. FK không tự bảo đảm một bản ghi cha có dòng con.
- `luggage_items` mô tả từng nhóm kiện; số kiện là số nguyên dương. Không có hành lý nghĩa là không có dòng, không tạo dòng giả với số kiện âm/không rõ.
- `booking_reviews` ghi từng lần duyệt revision. `luggage_decisions` lưu kết quả từng nhóm đồ tại lần duyệt đó; FK ghép ngăn duyệt đồ thuộc revision khác.
- Dịch vụ kiểm tra accepted_pieces không vượt số khai, mọi dòng đồ có kết quả ở lần duyệt chốt; không có đồ vẫn cần một review hợp lệ. Còn ghế không đồng nghĩa đồ được nhận.
- Chấp nhận một phần hành lý chưa đủ xác nhận theo nội dung cũ: khách phải điều chỉnh/đồng ý nội dung mới, tạo revision và duyệt lại theo R03.
- Sau xác nhận, không sửa trực tiếp người/chỗ/đồ/chuyến; dùng đề nghị đổi. Mỗi chiều là một đơn độc lập, không có khóa khứ hồi bắt buộc.

### 4.4. Báo giá và xác nhận chỗ

- `quotes` N–1 đơn, revision và review. `quote_lines` là chi tiết phí; tổng báo giá phải bằng tổng dòng khi chuyển OFFERED.
- DRAFT được có `amount_vnd=NULL`; OFFERED không được còn dòng chưa biết. CHECK hiện có kiểm tra header, còn tổng dòng/độ đầy đủ phải kiểm tra cùng transaction tại dịch vụ.
- Nội dung và dòng giá sau OFFERED bất biến; chỉ chuyển trạng thái SUPERSEDED/WITHDRAWN hợp lệ. Sửa giá tạo phiên bản mới.
- `quote_acceptances` tối đa một dòng/báo giá, ghi khách và thời điểm. Dòng đồng ý cũ vẫn còn, nhưng chỉ báo giá hiện hành, đúng revision/review mới được dùng xác nhận chỗ.
- `bookings.current_quote_id` và `current_revision_id` dùng FK ghép để không trỏ nhầm đơn khác. Điều kiện cùng revision hiện hành và người đồng ý đúng chủ đơn do dịch vụ thực thi.
- `seat_allocations` tối đa một dòng/đơn. Khi đổi, tạo đơn thay thế; không sửa trip/revision/seat_count của allocation cũ. Mã xác nhận duy nhất chỉ có ở đây; mã booking không chứng minh có vé.
- ACTIVE đang có hiệu lực; RELEASED đã hủy/đổi và giải phóng; CONSUMED đã phục vụ xong, vẫn ghi nhận chỗ đã bán trên chuyến lịch sử. Không đưa CONSUMED thành chỗ trống để bán tiếp.
- Không có allocation cho nhu cầu dự kiến/thành viên nhóm/báo giá/đơn chờ. Không có thời hạn giữ chỗ tự đặt.

### 4.5. Đổi/hủy có phiên bản

- `change_requests` gắn đơn gốc; partial UNIQUE bảo đảm tối đa một đề nghị PENDING/WAITING_CUSTOMER cho một đơn.
- `change_proposals` là các phương án phiên bản: phí hủy, hoàn dự kiến, điều kiện và đơn/báo giá thay thế nếu đổi. Trường accepted_by/accepted_at ghi đồng ý chính xác phương án, không dùng một cờ đồng ý chung cho mọi phiên bản.
- Phương án thay thế phải cùng khách, cùng nhà xe trong MVP này. Đổi sang nhà xe khác có thể cần quy trình thanh toán mới và chưa được thiết kế phân bổ nội bộ. Đây là giới hạn triển khai đề xuất cần xác nhận khi làm backend.
- Khi chốt đổi, `change_requests.accepted_proposal_id` trỏ phương án đúng đề nghị qua FK ghép. Kiểm tra phương án chưa bị thay thế và khách đồng ý đủ mọi điều kiện.
- Đơn thay thế có thể tồn tại trước ở trạng thái chưa xác nhận; không giữ chỗ. Đơn gốc giữ chỗ đến khi transaction chốt thành công.
- Hủy chuyến từ nhà xe tạo kết quả/đề nghị loại OPERATOR_CANCEL theo từng đơn. Đề nghị đang mở phải được giải quyết/chuyển hướng có lịch sử trước khi tạo đề nghị mới, tránh vi phạm một đề nghị mở.

## 5. Sổ tiền và cách chống tính trùng

### 5.1. Tách bốn khái niệm

1. **Khách khai đã trả:** `payment_claims`. Chỉ là dữ liệu chờ kiểm tra, không đưa vào tiền đã nhận.
2. **Nhà xe đã nhận:** `payment_receipts`. Một khoản thực nhận, duy nhất theo nhà xe + phương thức + tham chiếu chuẩn hóa. Một claim được đối chiếu với tối đa một receipt; các khai báo trùng khác cần ghi lý do đối soát, không tạo thêm thu.
3. **Tiền đang gắn vào đơn nào:** `fund_postings`. Các bút toán có dấu theo nguồn receipt và booking; chuyển giữa hai đơn không tạo receipt mới.
4. **Phải trả / phải hoàn:** `charge_entries` là nghĩa vụ phải trả; `refund_obligations` là khoản được duyệt hoàn; `refund_payments` chỉ ghi khoản thực hoàn.

Không lưu một cột `payment_status` làm nguồn sự thật cho toàn bộ các khái niệm trên. Trạng thái giao diện được suy từ số tiền và khai báo đang chờ, luôn hiển thị riêng trạng thái chỗ.

### 5.2. Quy tắc bút toán

| Loại fund_postings | Dấu | Bất biến cần kiểm tra trong transaction |
|---|---|---|
| ALLOCATE | Dương | Một dòng cho mỗi receipt, đúng bằng amount_vnd của receipt và gắn original_booking_id. Receipt và dòng phân bổ được tạo cùng transaction. |
| TRANSFER_OUT / TRANSFER_IN | Âm / dương | Cùng movement_key + receipt_id có đúng một cặp, tổng bằng 0, hai booking khác nhau và đúng đơn gốc/thay thế của đề nghị đã chấp nhận. |
| REFUND | Âm | Có refund_payment_id; tổng trị tuyệt đối các dòng của lần hoàn bằng amount_vnd của refund_payments. Có thể tách một lần hoàn trên nhiều nguồn receipt. |

Mỗi (receipt_id, booking_id) phải có số dư ≥0. Tổng số dư mọi đơn của một receipt = số thực nhận − các khoản hoàn lấy từ receipt đó. Không tạo tiền bằng chuyển nội bộ; không dùng một receipt để hoàn vượt nguồn tiền thực.

Các bất biến tổng hợp này **chưa có trigger trong DDL tham chiếu**. Backend phải khóa các booking và receipt liên quan theo thứ tự ID cố định, kiểm tra số dư/reservation và ghi đủ các bút toán trong một transaction. Không cấp quyền ghi trực tiếp sổ tiền cho ứng dụng Android. Trước dùng thật nên đóng gói các thao tác tiền trong hàm dịch vụ/DB được kiểm thử, hạn chế UPDATE/DELETE trực tiếp.

Các bản ghi thu, hoàn và bút toán đã chốt phải append-only. Sửa sai cần nghiệp vụ điều chỉnh/bút toán bù có thẩm quyền và audit; DDL hiện tại chưa cung cấp luồng điều chỉnh tài chính tổng quát. Không giải quyết bằng sửa số tiền receipt cũ.

### 5.3. Công thức và ví dụ

- `due = SUM(charge_entries.delta_vnd)` của đơn; phải ≥0 sau mỗi transaction.
- `net_funds = SUM(fund_postings.delta_vnd)` của đơn: tiền được phân bổ còn lại sau chuyển/hoàn, không phải tổng giao dịch ngân hàng đã thu trong lịch sử.
- `remaining = MAX(due − net_funds, 0)`; `excess = MAX(net_funds − due, 0)`.
- `refund_remaining = authorized_vnd − SUM(refund_payments.amount_vnd)` theo nghĩa vụ hoàn; không âm.
- Khoản hoàn đã được duyệt nhưng chưa thực hiện là tiền đã dành cho hoàn. Chuyển tiền sang đơn khác không được dùng phần đó; nếu đổi phương án phải cập nhật nghĩa vụ hoàn hợp lệ trong cùng transaction, có lịch sử.
- Bắt đầu đồng ý báo giá: tạo INITIAL_QUOTE đúng một lần. Khi đồng ý giá mới trước xác nhận, thêm QUOTE_ADJUSTMENT bằng chênh lệch. Hủy/đổi: thêm điều chỉnh đưa due về nghĩa vụ cuối theo chính sách; không ghi lại toàn bộ giá thành một khoản phải trả mới chồng lên khoản cũ.

**Ví dụ dữ liệu giả:** đơn A giá 1.000.000, thực nhận 800.000. Một receipt và ALLOCATE +800.000; due=1.000.000, còn trả=200.000.

- Nếu hủy với phí giả lập 100.000: charge adjustment −900.000 đưa due=100.000; duyệt hoàn 700.000. Sau thực hoàn, ghi REFUND −700.000; net_funds=100.000 và remaining=0. Không giải phóng chỗ thêm lần nữa khi ghi hoàn.
- Nếu đổi thay vì hủy, phí xử lý giả lập giữ lại ở A là 100.000 và B có giá 1.200.000: điều chỉnh due A về 100.000; chuyển 700.000 bằng OUT ở A/IN ở B cùng receipt, không tạo receipt mới. A giữ 100.000, B còn phải trả 500.000. Không đồng thời hoàn 700.000 đã chuyển sang B.

Các con số chỉ minh họa kiểm tra dữ liệu, không phải mức phí/hoàn client đã phê duyệt.

## 6. Giao dịch quan trọng

### 6.1. Gửi và đối soát thao tác

1. Android tạo client_key và lưu payload trước gửi; service tính/kiểm tra payload_hash.
2. Trong transaction, kiểm tra phiên/quyền; dùng khóa duy nhất `(actor_id, operation_type, client_key)`.
3. Nếu đã SUCCEEDED, trả kết quả cũ sau kiểm tra quyền; key cùng payload mới phải bị từ chối, không diễn giải như yêu cầu mới.
4. Nếu mới, kiểm tra dữ liệu/phiên bản, ghi nghiệp vụ + audit + kết quả operation trong cùng transaction, rồi commit.
5. Timeout sau gửi: Android tra cùng key. PROCESSING thì chờ/đối soát; không tìm thấy thì thử lại cùng key. Không tự tạo key mới để “sửa” lỗi mạng.

MVP có thể ghi toàn bộ operation trong cùng transaction ngắn. Nếu commit PROCESSING trước để chạy tác vụ dài, cần lease/timeout và quy trình khôi phục sau crash; chưa có worker phục hồi trong DDL này. Tính duy nhất của key vẫn cần ở cả hai cách.

### 6.2. Xác nhận chỗ

1. Khóa operation, booking và trip theo thứ tự quy ước; kiểm tra phạm vi/quyền nhân viên.
2. Kiểm tra trạng thái chuyến/đơn, revision hiện hành, review đầy đủ, quote đã đồng ý bởi đúng chủ đơn, điều kiện tiền dựa trên số thực nhận/phân bổ.
3. Tính lượng chỗ của allocation ACTIVE/CONSUMED trong khi giữ khóa trip; bảo đảm cộng đơn mới không vượt capacity.
4. Ghi allocation, chuyển booking CONFIRMED, ghi mã xác nhận/audit/operation và commit.

Trigger sức chứa là lớp bảo vệ bổ sung. Dịch vụ vẫn phải khóa trước kiểm tra và giữ khóa đến commit. Với isolation khác READ COMMITTED hoặc lỗi serialization/deadlock, phải retry toàn transaction bằng cùng mã thao tác; không bỏ qua lỗi để ghi tiếp. Không cập nhật đơn CONFIRMED khi chưa có allocation hợp lệ.

### 6.3. Hủy, đổi và hoàn

- **Hủy:** khóa đề nghị/đơn/trip/tài khoản tiền; kiểm tra chính sách và sự đồng ý hiện hành; chuyển allocation sang RELEASED nếu còn hiệu lực; cập nhật booking, charge adjustment, nghĩa vụ hoàn và audit cùng transaction. Đơn chưa có allocation không giải phóng gì.
- **Đổi:** khóa cả hai đơn và cả hai trip theo ID tăng dần; khóa nguồn receipt và nghĩa vụ hoàn liên quan. Kiểm tra chỗ mới/quote/tiền. Trong cùng transaction giải phóng allocation cũ, tạo allocation mới, liên kết phương án, chuyển funds có cặp và điều chỉnh nghĩa vụ. Bất kỳ bước nào thất bại thì rollback cả lần đổi, chỗ cũ còn nguyên.
- **Hoàn:** xác minh giao dịch mẫu bên ngoài trước ghi. Khóa obligation, booking và receipts; kiểm tra số còn phải hoàn, khoản dành cho hoàn, nguồn funds và tham chiếu chống trùng. Tạo refund_payment và đủ dòng REFUND cùng transaction; cập nhật trạng thái obligation theo tổng thực hoàn. Không tự chuyển tiền ngoài ứng dụng khi retry.
- **Hủy chuyến:** ngừng nhận/xác nhận mới và xử lý chỗ/đơn/tiền nhất quán. Quy mô demo có thể làm một transaction; tác vụ lớn cần thiết kế job có tiến trình, chống lặp và khả năng phục hồi, ngoài DDL hiện tại.

## 7. Dữ liệu cục bộ Android

Các bảng cục bộ sau là đề xuất riêng, không thuộc 33 bảng máy chủ và không đặt FK trực tiếp tới cơ sở dữ liệu từ xa:

| Bảng local | Trường chính | Quy tắc |
|---|---|---|
| local_drafts | owner_auth_subject, draft_id, type, payload_json, updated_at | Nháp kế hoạch/đơn; payload không chứa mật khẩu/token. |
| local_cache | owner_auth_subject hoặc PUBLIC, entity_type, entity_id, payload_json, server_version, fetched_at | Chỉ đọc khi offline và ghi thời điểm; không xác nhận chỗ/tiền bằng cache. |
| pending_operations | owner_auth_subject, client_key, operation_type, payload_hash, payload_json, send_state, last_attempt_at | Giữ key gốc sau mất phản hồi; cùng tài khoản mới được tiếp tục. |

Đăng xuất xóa hoặc khóa dữ liệu riêng theo tài khoản; tài khoản tiếp theo không được đọc/gửi hàng đợi trước đó. Token lưu qua cơ chế bảo vệ phù hợp của Android/Auth, không nằm trong các bảng nghiệp vụ hoặc log. Chính sách xóa nháp/cache cụ thể cần được chốt khi triển khai.

## 8. Ràng buộc: đã có trong DDL và cần bổ sung

| Ràng buộc | Cơ chế trong DDL | Trách nhiệm dịch vụ/triển khai tiếp |
|---|---|---|
| Định danh và tham chiếu tồn tại | PK, 88 FK đơn, 18 FK ghép | Không cho người dùng chọn tùy ý ID ngoài quyền |
| Đơn/revision/quote/điểm dừng đúng cha | FK ghép | Current quote đúng revision/review mới nhất; thứ tự điểm dừng, chính sách phù hợp |
| Nhân viên và chuyến cùng nhà xe | FK ghép trip_staff | Kiểm tra cờ quyền, scope, trạng thái staff ở mỗi yêu cầu |
| Một đề nghị đổi/hủy mở | Partial UNIQUE | Chuyển trạng thái và xử lý đồng thời/hủy chuyến đúng quy trình |
| Một lần đồng ý một báo giá | UNIQUE quote_id | Đúng chủ đơn, đúng phiên bản hiện hành, quote chưa bị thu hồi |
| Không vượt sức chứa / không giảm capacity quá thấp | Hai trigger khóa/kiểm tra trip và allocation | Transaction khóa đúng thứ tự; retry conflict; không cập nhật CONFIRMED sai |
| Allocation đã giải phóng không tái kích hoạt | Trigger | Không xóa allocation hoặc sửa trực tiếp trạng thái trái quyền |
| Không dùng đồ/review của revision khác | FK ghép | accepted_pieces ≤ số khai, đủ kết quả mọi loại đồ, trạng thái đồng nhất |
| Phí không âm, tiền dương, trả trước ≤ tổng | CHECK | Tổng dòng đúng header, không còn NULL trước OFFERED |
| Khai báo không thành tiền thực | Hai bảng riêng | Chỉ N05 tạo receipt sau xác minh; không cộng claim vào số đã nhận |
| Chống thu/hoàn cùng tham chiếu | UNIQUE theo nhà xe/phương thức/tham chiếu | Chuẩn hóa khóa giao dịch, xác minh từ đúng nhà xe; nhận diện trường hợp khách nhập trùng/sai |
| Chuyển tiền không nhân đôi | Partial UNIQUE và CHECK dấu/liên kết | Cặp OUT/IN cân bằng, cùng nguồn và đúng hai đơn; khóa số dư chung |
| Không hoàn vượt, không phân bổ âm | CHECK từng dòng chỉ kiểm tra dấu | Kiểm tra aggregate/nguồn/reservation; receipt ↔ postings và refund ↔ postings khớp trong transaction |
| Bảo toàn lịch sử | FK NO ACTION, bảng revision và audit | Hạn chế UPDATE/DELETE với sổ đã chốt; snapshot bất biến; không log token/thông tin thừa |
| Chống gửi lặp | UNIQUE operation key | Hash payload, transaction gắn kết quả với nghiệp vụ; auth khi tra lại |

Mã SQL chưa triển khai RLS, role/GRANT production, stored procedure nghiệp vụ tiền, kiểm tra tất cả chuyển trạng thái hoặc trigger append-only. Không dùng quyền superuser cho backend/Android. Các thiếu sót được ghi rõ để không nhầm cấu trúc tham chiếu với một hệ thống an toàn đã hoàn tất.

## 9. Chỉ mục và truy vấn thường dùng

- `trips(route_id, departure_at, status)`: tìm tuyến/ngày; truy vấn dùng khoảng thời gian đầu/ngày kế tiếp, tránh ép kiểu cột ngày giờ trong bộ lọc.
- `bookings(owner_id, created_at DESC)`: Chuyến của tôi; `bookings(trip_id, status)`: danh sách xử lý nhà xe.
- Unique theo cha/version của revision, review, quote và proposal hỗ trợ lấy lịch sử đúng thứ tự.
- Partial index `seat_allocations(trip_id)` với ACTIVE/CONSUMED phục vụ kiểm tra sức chứa.
- `fund_postings(booking_id, receipt_id)`: số tiền phân bổ của đơn; thêm chỉ mục theo receipt_id khi triển khai khối lượng lớn và đo truy vấn.
- `audit_events(entity_type, entity_id, created_at)`: tra cứu lịch sử; `operation_requests` dùng unique key để đối soát.
- `v_booking_money` cho số tiền phải trả, tiền phân bổ ròng, còn trả và tiền thừa; không dùng view để thay khóa/kiểm tra khi ghi.

PostgreSQL không tự tạo chỉ mục cho mọi phía con của FK. Bộ tham chiếu chỉ tạo các chỉ mục phục vụ luồng chính; mở rộng theo truy vấn thực tế. Không đặt tải mùa Tết hoặc tốc độ truy vấn giả định từ việc có index.

## 10. Kiểm tra và khả năng triển khai

Xem [kết quả kiểm tra](VALIDATION.md) để biết DDL và những ràng buộc đã được chạy thử. Các ca tiếp theo trước khi lập trình hoàn chỉnh:

1. Khách A truy cập booking của B; staff khác nhà xe/trip hoặc bị thu hồi quyền: từ chối ở dịch vụ.
2. Hai phiên N06 tranh chỗ cuối; hai phiên N09 chốt cùng đề nghị: chỉ một kết quả hợp lệ, không tăng/giảm chỗ hai lần.
3. Đồng ý báo giá cũ sau khi có bản mới; sửa người/đồ sau duyệt: bắt đồng ý/duyệt lại.
4. Receipt trùng tham chiếu; hai nhân viên cùng hoàn/chuyển một nguồn tiền; số dư không âm, không vượt nghĩa vụ hoàn.
5. Đổi chuyến lỗi giữa chừng: chỗ cũ và tiền cũ không mất; không để chỗ mới được giữ riêng ngoài transaction.
6. Mất phản hồi sau commit: cùng client_key trả cùng kết quả; payload thay đổi dưới cùng key phải bị từ chối.
7. Đăng xuất/đổi tài khoản có nháp hoặc operation chưa rõ kết quả: không lộ dữ liệu hoặc gửi thay chủ.

Các quyết định còn phải chốt: nhà cung cấp Auth, backend/framework, chính sách business thật, giới hạn đổi nhà xe, dữ liệu địa phương ban đầu, retention, quyền vận hành và cách xử lý điều chỉnh tiền sai. Không cần chốt chúng để đọc ERD, nhưng cần trước khi triển khai các chức năng liên quan.
