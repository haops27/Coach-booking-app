# PRD — Ứng dụng Android đặt vé xe khách và tổ chức chuyến về quê

| Thuộc tính | Nội dung |
|---|---|
| Tên làm việc | Về Quê — Coach Booking App |
| Phiên bản PRD | 1.0 — bản đề xuất cho đồ án |
| Ngày lập | 18/12/2026 |
| Mục đích | Làm cơ sở thống nhất phạm vi, thiết kế giao diện, lập trình và nghiệm thu đồ án môn lập trình Android |
| Nền tảng | Ứng dụng Android, giao diện tiếng Việt |
| Người dùng trọng tâm | Công nhân đi xe khách về quê dịp Tết, có thể đi cùng gia đình hoặc nhóm cùng quê |
| Trạng thái | Đã tổng hợp tài liệu đầu vào; chưa có xác nhận của client hoặc kết quả kiểm thử sản phẩm |

## 1. Tổng quan sản phẩm

Về Quê giúp người dùng chuẩn bị kế hoạch đi lại, tìm chuyến xe, gửi yêu cầu đặt chỗ cho bản thân và người đi cùng, khai báo hành lý, xem báo giá và nhận xác nhận từ nhà xe. Người dùng có thể tham gia nhóm cùng quê, theo dõi cập nhật ngày đi và chủ động chia sẻ thông tin cho gia đình. Chuyến quay lại được đặt độc lập khi người dùng sẵn sàng.

Sản phẩm tập trung giải quyết việc đặt xe bằng các cuộc gọi và tin nhắn rời rạc: khó biết tổng chi phí, chưa rõ hành lý có được nhận, dễ nhầm giữa gửi yêu cầu với có vé, và khó tìm lại thông tin khi mạng yếu. Nhà xe có một nơi để xử lý yêu cầu, báo giá, xác nhận chỗ và ghi nhận tiền.

Đồ án cần thể hiện được quy trình hai phía trên ứng dụng chạy được, có dữ liệu lưu bền vững và kiểm soát quyền. Phạm vi không dừng ở giao diện tìm chuyến hoặc màn hình thông báo đặt vé thành công.

## 2. Cơ sở yêu cầu và cách xử lý khác biệt

### 2.1. Nguồn chính

Các mã S dưới đây dùng để truy vết trong PRD. Mã FR, US, UR giữ nguyên ý nghĩa của tài liệu client; các yêu cầu bổ sung cho Android dùng mã AND.

| Mã | Tài liệu | Nội dung sử dụng |
|---|---|---|
| S1 | [User requirements hoàn chỉnh](../Client%20requirement/D4-Task4-User-requirements-hoan-chinh.txt) | Phạm vi, FR01–FR12, nhu cầu và vấn đề chưa chốt |
| S2 | [User requirements bản Word v3](../Client%20requirement/Task4_User_Requirements_D4_v3.docx) | Đối chiếu phạm vi và giới hạn bằng chứng |
| S3 | [User stories](../Client%20requirement/D4-Task4-User-stories.txt) | US01–US14 và tiêu chí chấp nhận |
| S4 | [Usability requirements](../Client%20requirement/D4-Usability-Requirements.txt) | UR01–UR08, mẫu thử và cách đo |
| S5 | [Existing systems and usability](../Client%20requirement/D4-Task1-Existing-systems-and-usability.txt) | Ràng buộc E01–E06, quy tắc B01–B10 |
| S6 | [Interaction paradigm](../Client%20requirement/D4-Task3-Interaction-Paradigm.md) | UC03, trình tự giữ chỗ và trạng thái ngoại lệ |
| S7 | [User personas](../Client%20requirement/D4-Task4-User-personas.txt) | Mục tiêu, rào cản của từng nhóm người dùng |
| S8 | [Task analysis và user flows](../Client%20requirement/D4_Assignment2_Task_Analysis.docx) | TA01–TA10, luồng người đặt và nhà xe |

Nguồn nghiên cứu là phiên phỏng vấn mô phỏng 29 lượt với client do AI đóng vai, không phải khảo sát người dùng thực tế. Các yêu cầu và ngưỡng đo trong tài liệu nguồn là đề xuất, chưa được stakeholder phê duyệt. Không dùng nội dung điều khiển mô phỏng, mã mở khóa hoặc điểm trong đề bài làm yêu cầu sản phẩm. Tệp đề bài `d4-client-interview.noi-dung-va-yeu-cau-an.md` được các nguồn dẫn chiếu nhưng không có trong thư mục đã cung cấp; PRD không coi đó là tài liệu đã đọc trực tiếp.

### 2.2. Quyết định phạm vi cho đồ án

| Nội dung | Tài liệu client | Quyết định trong PRD |
|---|---|---|
| Nền tảng | Đề xuất web ưu tiên điện thoại, không bắt cài ứng dụng | Chuyển sang Android theo yêu cầu trực tiếp của người đặt đồ án |
| Đối tượng | Công nhân về quê theo nhóm trước Tết | Giữ nguyên trọng tâm; không mở rộng thành sàn vé mọi loại hình vận tải |
| Nhà xe | Có giao diện xử lý yêu cầu | Đề xuất cùng một ứng dụng Android, giao diện theo vai trò để giảm phạm vi triển khai |
| Thanh toán | Tiền mặt/chuyển khoản trực tiếp tùy chuyến | MVP ghi nhận giao dịch và xác nhận thủ công; demo sử dụng tiền và thông tin nhận tiền giả lập |
| Công đoàn | FR11 là “nên có” | Chuyển sang P1; MVP vẫn phải bảo vệ dữ liệu cá nhân |
| Nhóm cùng quê | Tạo/tham gia, chia sẻ liên kết | MVP có mã mời và chia sẻ nội dung; liên kết mở thẳng trong app là P1 |
| Sơ đồ ghế | Yêu cầu số chỗ và chống vượt sức chứa | MVP đặt theo số lượng chỗ, chưa chọn ghế đánh số |

Các điều chỉnh ngoài lựa chọn Android là đề xuất tổ chức đồ án, không phải yêu cầu đã được client xác nhận. Nếu môn học có rubric bắt buộc khác, cần cập nhật phạm vi trước khi triển khai; hiện chưa có rubric, số thành viên hoặc hạn nộp.

## 3. Mục tiêu và thước đo thành công

| Mục tiêu | Kết quả mong đợi | Cách xác minh |
|---|---|---|
| Hoàn thành đặt chỗ cho gia đình | Đúng chuyến, người đi cùng, số chỗ và hành lý | Kịch bản UR01 và luồng demo xuyên suốt |
| Minh bạch thỏa thuận | Người dùng hiểu tổng phí, khoản trả trước, tiền còn lại và tình trạng chỗ | UR02, UR03 |
| Tiếp tục khi mạng gián đoạn | Giữ bản nháp, tra lại kết quả, không tạo đơn trùng | UR04 và kiểm thử kỹ thuật |
| Nhà xe xử lý đúng | Không xác nhận vượt chỗ; duyệt hành lý và tiền đúng quyền | UR06, kiểm thử đồng thời và phân quyền |
| Bảo vệ quyền tự quyết | Đặt một chiều; không tự chia sẻ chuyến quay lại | UR07 |
| Hoàn thành sản phẩm môn học | APK cài/chạy được, dữ liệu lưu bền vững, hai vai trò hoạt động, có báo cáo kiểm thử | Bộ điều kiện hoàn thành tại mục 14 |

Không đặt mục tiêu doanh thu, số lượt tải hoặc tỷ lệ tăng trưởng vì chưa có cơ sở kinh doanh. Các chỉ tiêu trên là mục tiêu nghiệm thu, chưa phải kết quả đã đạt.

## 4. Người dùng và quyền truy cập

### 4.1. Nhóm người dùng

| Persona từ S7 | Nhu cầu chính | Hệ quả thiết kế |
|---|---|---|
| Hương — công nhân tự đặt chuyến | Chưa biết lịch nghỉ, cần giá rõ, điện thoại hạn chế | Lưu kế hoạch chưa có ngày; ít bước nhập; lưu nháp và trạng thái rõ |
| Lan — phụ huynh đi cùng con | Đủ chỗ cho gia đình và biết hành lý được nhận | Một yêu cầu chứa nhiều người; số người và số chỗ tách riêng |
| Sinh — chủ xe nhỏ | Xử lý khách quen, chỗ, hành lý và tiền | Danh sách theo chuyến; báo giá và xác nhận có lịch sử |
| Dũng — chưa quyết định chiều quay lại | Đặt một chiều, hiểu ai xem lịch trình | Không ép khứ hồi hoặc khai lý do chưa quay lại |
| Mai — công đoàn | Số liệu hỗ trợ điều phối | Chỉ số tổng hợp ở P1, không có danh sách lịch trình cá nhân |

Tuấn đại diện nhu cầu đi xe máy, thuộc nghiên cứu nhưng ngoài MVP xe khách. Người thân nhận thông tin qua nội dung chia sẻ hoặc cuộc gọi, không cần tài khoản.

### 4.2. Ma trận quyền tối thiểu

| Dữ liệu/thao tác | Khách | Người tổ chức nhóm | Nhân viên nhà xe | Công đoàn (P1) |
|---|---|---|---|---|
| Tìm và xem chuyến công bố | Có | Có | Có | Có |
| Tạo/sửa yêu cầu đặt chỗ | Của mình, theo trạng thái | Của mình | Xử lý yêu cầu thuộc nhà xe được phân công | Không |
| Xem người đi cùng, liên hệ, hành lý | Yêu cầu của mình | Không có quyền thêm do tổ chức nhóm | Chỉ yêu cầu thuộc chuyến được phân công | Không |
| Xem/ghi nhận tiền | Xem và tự khai giao dịch của mình | Không xem tiền của thành viên | Xác nhận nếu được cấp quyền thu tiền | Không |
| Sửa thông tin nhóm | Theo quyền thành viên | Nhóm mình tổ chức | Không mặc định | Không |
| Xem lịch trình cá nhân chiều quay lại | Của mình | Không mặc định | Chuyến mình phụ trách | Không |
| Xem số liệu điều phối | Không | Không | Phạm vi nhà xe | Tổng hợp theo quy tắc được chốt |

Người tổ chức nhóm là khách có thêm quyền quản lý nhóm, không tự có quyền đặt hộ hoặc thu tiền. Tài khoản nhà xe được cấp sẵn cho demo; người dùng không thể tự nâng vai trò. Kiểm tra quyền ở nơi quản lý dữ liệu, không chỉ ẩn nút trong giao diện.

## 5. Phạm vi phát hành

**P0 — bắt buộc cho MVP đồ án:** tài khoản và phân quyền; kế hoạch dự kiến; nhóm cùng quê cơ bản; tìm/xem chuyến; gửi yêu cầu có người đi cùng và hành lý; nhà xe duyệt và báo giá; khách đồng ý; ghi nhận tiền; xác nhận chỗ; danh sách yêu cầu/vé; cập nhật ngày đi; chia sẻ và mở trình gọi; đặt chiều quay lại độc lập; đổi/hủy có xử lý; lưu nháp, đọc dữ liệu đã tải và phục hồi gửi khi mất mạng.

**P1 — sau khi P0 ổn định:** liên kết mời mở đúng nhóm trong app; thông báo đẩy/nhắc giờ đi; báo cáo tổng hợp cho công đoàn; lọc chuyến nâng cao; sơ đồ ghế nếu bổ sung được mô hình phân bổ ghế nhất quán. Không bắt buộc P1 để nghiệm thu MVP theo PRD này.

**Ngoài phạm vi:** điều phối đoàn xe máy, gửi hành lý độc lập, định vị GPS liên tục, cứu hộ, gọi tự động, ví giữ tiền, hoàn tiền tự động, thanh toán ngân hàng thật, tích hợp sâu Zalo, vé tàu/đường sắt, quản lý nhân sự, đánh giá nhà xe và chương trình khuyến mãi. Chưa xây dựng ứng dụng iOS hoặc cổng web quản trị riêng.

## 6. Yêu cầu chức năng và tiêu chí chấp nhận

### AND01 — Tài khoản và phiên đăng nhập · P0 · Bổ sung cho Android

Là khách, tôi muốn đăng nhập để tìm lại các kế hoạch và yêu cầu của mình trên thiết bị.

- Cho xem danh sách/chuyến công bố trước đăng nhập; yêu cầu đăng nhập khi gửi yêu cầu, lưu kế hoạch lên máy chủ hoặc tham gia nhóm.
- Đề xuất MVP dùng email/mật khẩu, hồ sơ có tên hiển thị và số điện thoại liên hệ. Đây là lựa chọn triển khai đồ án, chưa phải phương thức client chốt; SMS OTP thật chưa bắt buộc.
- Báo lỗi đăng nhập bằng tiếng Việt; đăng xuất kết thúc phiên và ngăn tài khoản tiếp theo xem bản nháp/dữ liệu riêng của tài khoản trước.
- Vai trò nhà xe do hệ thống cấp. Không chấp nhận trường vai trò do khách tự gửi để nâng quyền.

### FR01 — Lập kế hoạch dự kiến · P0 · US01 · S1, S3

- Lưu nơi đi, quê đến, ngày dự kiến hoặc lựa chọn “Chưa biết ngày”; có thể ghi số người dự kiến.
- Cho sửa/xóa kế hoạch; hiển thị “Nhu cầu dự kiến — chưa giữ chỗ”.
- Khi đã biết ngày, mở tìm chuyến với thông tin có sẵn và yêu cầu khách xem lại trước gửi.
- Kế hoạch không chiếm chỗ, không sinh khoản phải trả và không tự chuyển thành vé.

### FR02 — Nhóm cùng quê · P0 · US02 · S1, S3, S8

- Tạo nhóm với tên, nơi đến, ngày hoặc nhãn dự kiến, điểm hẹn nếu đã có; tham gia bằng mã mời, xem thông tin nhóm và rời nhóm.
- Đề xuất demo: người có mã hợp lệ tự tham gia; chủ nhóm sửa điểm hẹn/ngày và đóng nhận thành viên. Quy tắc duyệt thành viên thực tế còn mở.
- Hiển thị “Tham gia nhóm chưa đồng nghĩa có vé”; từng thành viên gửi yêu cầu của mình.
- Thành viên thấy tên hiển thị và thông tin phối hợp; không thấy số điện thoại, tiền hoặc chuyến quay lại của người khác theo mặc định.
- Cho chia sẻ tên nhóm và mã mời qua bảng chia sẻ Android. Liên kết trực tiếp là phần P1 và không được quảng bá như chức năng đã có trong MVP.

### FR03 — Tìm và xem chuyến · P0 · US03, US05 · S1, S3

- Tìm theo nơi đi, nơi đến và ngày; ngăn chọn ngày khởi hành đã qua cho yêu cầu mới.
- Danh sách có nhà xe, giờ đi, giá cơ sở, số chỗ khả dụng và thời điểm cập nhật; giá chưa đủ phụ phí phải có nhãn rõ.
- Chi tiết có liên hệ nhà xe, điểm đón/trả bằng chữ, quy tắc trẻ em, hành lý, phương thức thanh toán và điều kiện đổi/hủy.
- Không có kết quả thì cho sửa điều kiện hoặc giữ kế hoạch dự kiến; không tự chọn ngày khác.
- Dữ liệu lưu ngoại tuyến được đánh dấu cũ; số chỗ hiển thị không bảo đảm chỗ cho đến lúc xác nhận hợp lệ.

### FR04 — Yêu cầu đặt chỗ và hành lý · P0 · US03, US04 · S1, S3, S6

- Một yêu cầu gồm khách đặt/liên hệ, chuyến, điểm đón/trả, danh sách người đi cùng, số chỗ, số kiện và mô tả hành lý.
- Trẻ em không cần tài khoản. Chỉ hỏi độ tuổi/nhóm tuổi khi chính sách giá hoặc số chỗ cần; không mặc định thu giấy tờ tùy thân.
- Không mặc định số người bằng số chỗ; giải thích theo chính sách trẻ em của chuyến.
- Cho xem lại và sửa trước gửi; lỗi nhập liệu chỉ rõ trường cần sửa, giữ các dữ liệu hợp lệ.
- Sau khi hệ thống tiếp nhận mới cấp mã yêu cầu và hiện “Đã gửi yêu cầu — chờ nhà xe xử lý”. Mã yêu cầu chưa phải vé được xác nhận.
- Gửi lại cùng thao tác chỉ trả về cùng một yêu cầu; không tạo thêm đơn hoặc giữ thêm chỗ.

### FR05 — Duyệt hành lý và báo giá · P0 · US04, US05, US07 · S1, S3

- Nhà xe xem đúng chuyến, khách, số chỗ, người đi cùng và hành lý trước khi xử lý.
- Duyệt hành lý riêng: đang xem xét, chấp nhận, cần điều chỉnh hoặc từ chối; nêu lý do và phần chưa nhận.
- Báo giá gồm tiền vé, phụ thu, phí hành lý, tổng phí, tiền cần trả trước, khoản còn lại dự kiến, người nhận và điều kiện áp dụng.
- Có khoản chưa xác định thì chưa cho khách đồng ý như một tổng cuối cùng.
- Khách có thể đồng ý hoặc yêu cầu sửa. Lưu phiên bản báo giá đã đồng ý; thay đổi giá/chỗ/hành lý phải cho xem và đồng ý lại.

### FR06 — Ghi nhận tiền và xác nhận chỗ · P0 · US06, US07 · S1, S3, S6

- Công bố phương thức cho phép và thông tin người nhận trước khi khách xác nhận thỏa thuận.
- Khách tự khai chuyển khoản chỉ tạo trạng thái “Chờ kiểm tra”; không tự tăng số tiền đã nhận.
- Nhân viên có quyền ghi nhận số tiền đã kiểm tra, thời điểm và tham chiếu giao dịch; thao tác lặp không được cộng tiền hai lần.
- Chỉ xác nhận chỗ khi khách đồng ý báo giá hiện hành, hành lý đã được chấp nhận, điều kiện thanh toán đã đáp ứng và đủ chỗ tại thời điểm xác nhận.
- Nếu chuyến cho phép trả tiền khi lên xe, chỗ có thể đã xác nhận trong khi tiền vẫn còn phải trả.
- Kiểm tra sức chứa và ghi nhận chỗ phải thực hiện trong cùng một thao tác dữ liệu bảo đảm tính nhất quán. Hai người cùng xác nhận chỗ cuối không được cùng thành công.
- Chưa triển khai giữ chỗ tạm khi gửi yêu cầu/báo giá. Trước chuyển khoản, khách được thông báo chỗ chưa chắc chắn cho tới xác nhận; tiền đã nhận nhưng không đủ chỗ phải chuyển sang xử lý hoàn/đổi có người phụ trách, không tự mất bản ghi tiền.

### AND02 — Danh sách yêu cầu và vé của tôi · P0 · Cụ thể hóa FR04, FR06

- Tra cứu được yêu cầu đang xử lý, chỗ đã xác nhận và yêu cầu đã kết thúc; xem lại sau khi khởi động ứng dụng.
- Chỉ dùng nhãn “Vé/Chỗ đã xác nhận” khi FR06 hoàn tất; mã xác nhận liên kết với yêu cầu và chuyến.
- Chi tiết luôn tách tình trạng chỗ, hành lý và tiền; có nội dung đã thỏa thuận, cập nhật gần nhất và bước tiếp theo.
- MVP không yêu cầu mã QR hoặc hệ thống soát vé tự động.

### FR07 — Mạng yếu và khôi phục thao tác · P0 · US08 · S3, S6

- Lưu bản nháp khi rời màn hình, xoay màn hình hoặc ứng dụng bị đóng; khi mở lại cho tiếp tục với tài khoản đúng.
- Phân biệt “Chưa gửi”, “Đang gửi”, “Chưa xác định kết quả gửi” và “Đã tiếp nhận”.
- Nếu mất mạng sau khi gửi nhưng chưa nhận phản hồi, giữ mã thao tác để tra cứu lại; đối soát trước khi gửi lại.
- Khi offline, cho đọc chi tiết đã tải kèm dấu thời gian; không hiển thị như dữ liệu mới và không xác nhận chỗ/tiền ở thiết bị.
- Lỗi mạng có cách thử lại, không làm mất toàn bộ biểu mẫu; phiên đăng nhập hết hạn phải cho đăng nhập lại rồi tiếp tục an toàn.

### FR08 — Thông tin ngày đi · P0 · US09 · S1, S3

- Người phụ trách cập nhật điểm đón, giờ đi, chậm chuyến, sự cố, khởi hành và kết thúc chuyến; ghi người và thời điểm cập nhật.
- Thay đổi phải xuất hiện trong chi tiết chuyến của khách và lịch sử cập nhật; giờ đến chưa biết phải ghi “Chưa xác định”.
- MVP tải cập nhật khi mở màn hình/làm mới; không cam kết nhận tin tức thời khi app đóng. Thông báo đẩy thuộc P1.
- Không yêu cầu tài xế tương tác khi đang lái; demo dùng tài khoản nhân viên/phụ xe được phân công.

### FR09 — Liên hệ và chia sẻ · P0 · US10 · S1, S3

- Từ chi tiết chuyến, mở trình quay số với số nhà xe hoặc số người thân do khách nhập/chọn; người dùng tự bấm gọi.
- Xem trước nội dung chia sẻ gồm tuyến, ngày giờ, điểm đón/trả, liên hệ và cập nhật cần thiết; dùng bảng chia sẻ Android để chọn ứng dụng nhận.
- Không kèm danh sách khách khác, số tiền hoặc thông tin thanh toán; không tự gửi tin nhắn.
- Không bắt quyền danh bạ hoặc vị trí để thực hiện luồng đặt vé; có phương án nhập số liên hệ thủ công.

### FR10 — Chuyến quay lại độc lập · P0 · US11 · S1, S3

- Hoàn thành đặt chuyến về mà không nhập chiều quay lại hoặc lý do chưa quyết định.
- Khi sẵn sàng, tạo yêu cầu mới cho chiều ngược lại; giá, chỗ, hành lý và tiền độc lập.
- Hủy một chiều không tự hủy chiều còn lại. Không suy luận tình trạng việc làm từ lịch trình.
- Hiển thị ai có thể xem dữ liệu; không tự cung cấp lịch trình cá nhân cho công đoàn/HR.

### FR11 — Tổng hợp điều phối · P1 · US12 · S1, S3

- Tổng hợp theo tuyến/ngày, tách nhu cầu dự kiến, yêu cầu và chỗ xác nhận; ghi đơn vị và thời điểm cập nhật.
- Không gọi số đăng ký chuyến quay lại là số người chắc chắn đi làm.
- Chưa bật báo cáo cho công đoàn trước khi chốt ngưỡng nhóm nhỏ và các chiều lọc; mọi cách lọc đều phải áp dụng quy tắc chống suy ra cá nhân.

### FR12 — Đổi/hủy và theo dõi hoàn tiền · P0 · US13 · S1, S3

- Cho xem chính sách trước khi đồng ý báo giá; gửi đề nghị đổi/hủy có lý do và mã theo dõi.
- Gửi đề nghị chỉ tạo “Đang xử lý”, chưa giải phóng chỗ hoặc báo đã hoàn tiền.
- Người có quyền chấp nhận/từ chối và nêu tác động lên chỗ, phí, tiền; khách xem lại được kết quả.
- Đổi chuyến cần kiểm tra chỗ và thỏa thuận mới. Đề xuất MVP giữ đơn cũ cho đến khi chốt thay thế; cập nhật hai đơn nhất quán để tránh mất cả hai chỗ hoặc giữ trùng ngoài ý muốn.
- Hủy đã xác nhận giải phóng chỗ đúng một lần. Số tiền phải hoàn và số đã hoàn là hai thông tin riêng; chỉ ghi đã hoàn sau xác nhận thủ công hợp lệ.
- Nhà xe hủy chuyến phải thông báo tới các yêu cầu liên quan và tạo việc xử lý tiền/đổi chuyến; không tự đánh dấu tiền đã hoàn.

### AND03 — Quản lý chuyến tối thiểu · P0 · Cụ thể hóa vai trò nhà xe

- Nhân viên được cấp quyền tạo/sửa chuyến của nhà xe: tuyến, giờ, điểm đón/trả, sức chứa bán, giá cơ sở, chính sách và liên hệ.
- Có danh sách yêu cầu theo chuyến/trạng thái để thực hiện FR05, FR06, FR08 và FR12.
- Không giảm sức chứa xuống dưới số chỗ đã xác nhận. Chỉnh giá cơ sở không tự ghi đè báo giá đã được khách đồng ý.
- Ngừng nhận yêu cầu mới khi chuyến đã khởi hành, bị hủy hoặc đóng bán; lưu lịch sử thay đổi có ảnh hưởng tới khách.

## 7. Luồng nghiệp vụ chính

### 7.1. Từ kế hoạch đến xác nhận chỗ

1. Khách lưu quê đến và ngày dự kiến; có thể tạo/tham gia nhóm, hoặc tìm chuyến trực tiếp.
2. Khi biết ngày, khách chọn chuyến và đọc điểm đón, chính sách trẻ em/hành lý/tiền.
3. Khách nhập người đi cùng, số chỗ, hành lý; xem lại và gửi.
4. Nhà xe kiểm tra khả năng đáp ứng, phản hồi hành lý và gửi báo giá.
5. Khách xem tổng phí và đồng ý phiên bản báo giá; thực hiện điều kiện trả trước nếu có.
6. Nhân viên xác nhận tiền theo quyền, kiểm tra lại sức chứa và xác nhận chỗ.
7. Khách xem xác nhận trong “Chuyến của tôi”, theo dõi cập nhật và chia sẻ cho gia đình.

Hết chỗ hoặc hành lý bị từ chối → nêu rõ lý do → khách sửa nhu cầu/chọn chuyến khác. Báo giá thay đổi → khách đồng ý lại. Chưa biết kết quả gửi → tra cứu lại cùng mã thao tác. Không có nhánh nào tự coi yêu cầu đã gửi hoặc tiền tự khai là vé đã xác nhận.

### 7.2. Mô hình trạng thái

| Đối tượng | Trạng thái sản phẩm | Quy tắc |
|---|---|---|
| Kế hoạch | Dự kiến, đã cập nhật ngày, đã xóa | Không chiếm chỗ; yêu cầu đặt chỗ là đối tượng riêng |
| Yêu cầu/chỗ | Nháp → chờ nhà xe → chờ khách đồng ý → chờ điều kiện xác nhận → đã xác nhận; nhánh cần sửa/từ chối/đã hủy/đã hoàn thành | Chỉ đã xác nhận chiếm sức chứa; hoàn thành kết thúc phục vụ, vẫn giữ lịch sử |
| Báo giá | Chưa đầy đủ, chờ đồng ý, đã đồng ý, bị thay thế | Chỉ phiên bản hiện hành đầy đủ được đồng ý; phiên bản cũ vẫn tra cứu được |
| Hành lý | Chờ duyệt, cần điều chỉnh, đã chấp nhận, bị từ chối | Lưu nội dung được nhận; còn ghế không đồng nghĩa được nhận đồ |
| Thanh toán | Chưa nhận, chờ kiểm tra tự khai, nhận một phần, nhận đủ | Tổng tiền đã nhận chỉ lấy giao dịch được xác nhận; không suy ra trạng thái chỗ |
| Đổi/hủy | Chờ xử lý, được chấp nhận, bị từ chối | Là yêu cầu riêng; khi đang chờ, chỗ cũ còn hiệu lực |
| Hoàn tiền | Không phát sinh, chờ xử lý, hoàn một phần, đã hoàn đủ | Theo số phải hoàn và số thực tế được xác nhận; không tự gộp với hủy vé |
| Đồng bộ trên thiết bị | Chưa gửi, đang gửi, chưa biết kết quả, đã đồng bộ | Không dùng trạng thái mạng thay cho trạng thái nghiệp vụ |

Chính sách hết hạn báo giá/giữ chỗ tạm chưa được xác nhận. MVP không tự áp thời hạn hoặc tự hủy có tiền; nếu bổ sung phải cập nhật quy tắc, giao diện và trường hợp tiền tới sau hạn.

### 7.3. Quy tắc bất biến

- Số chỗ xác nhận còn hiệu lực không vượt sức chứa bán của chuyến.
- Thành viên nhóm, kế hoạch và yêu cầu chưa xác nhận không chiếm chỗ.
- Tổng phí = tiền vé + phụ thu + phí hành lý đã thống nhất; tiền dùng đơn vị VND nguyên, không làm tròn mất khoản tiền.
- Trước đổi/hủy, tiền còn trả = tổng phí đã đồng ý − số đã nhận hợp lệ. Nếu số nhận vượt tổng phí, hiển thị khoản thừa để xử lý, không che bằng số còn trả âm.
- Sau đổi/hủy, nghĩa vụ thanh toán/hoàn tiền tính theo chính sách đã áp dụng và lưu thành kết quả xử lý riêng.
- Thay đổi tiền/chỗ phải lưu người thao tác, thời điểm, giá trị trước/sau và mã tham chiếu; không xóa lịch sử để sửa sai.
- Xác nhận chỗ, xác nhận tiền và đổi/hủy phải kiểm tra quyền, phiên bản dữ liệu và chống thực hiện lặp ở phía quản lý dữ liệu.

## 8. Màn hình và trải nghiệm Android

| Khu vực | Màn hình tối thiểu | Nội dung chính |
|---|---|---|
| Tài khoản | Đăng nhập/đăng ký, hồ sơ | Phiên đăng nhập, thông tin liên hệ, đăng xuất |
| Tìm chuyến | Form tìm, kết quả, chi tiết | Tuyến/ngày, giá, điểm đón/trả, chính sách |
| Kế hoạch và nhóm | Kế hoạch, danh sách/chi tiết nhóm, tạo/nhập mã | Ngày chưa biết, điểm hẹn, thành viên trong phạm vi quyền |
| Đặt chỗ | Người đi cùng/hành lý, xem lại | Kiểm tra dữ liệu trước gửi |
| Chuyến của tôi | Danh sách và chi tiết yêu cầu | Báo giá, đồng ý, tiền, xác nhận, bước tiếp theo |
| Ngày đi | Cập nhật chuyến và liên hệ | Thông tin mới nhất, giờ cập nhật, gọi/chia sẻ |
| Đổi/hủy | Tạo đề nghị và kết quả | Chính sách, tình trạng xử lý, khoản phải hoàn/đã hoàn |
| Nhà xe | Chuyến, danh sách/chi tiết yêu cầu | Duyệt hành lý, báo giá, tiền, chỗ, cập nhật và đổi/hủy |

Đề xuất điều hướng khách gồm **Tìm chuyến**, **Kế hoạch & nhóm**, **Chuyến của tôi**, **Tài khoản**. Nhà xe có điều hướng riêng theo công việc được cấp quyền.

- Dùng tiếng Việt dễ hiểu; ngày đầy đủ, giờ 24 giờ, tiền VND; ngày giờ chuyến theo múi giờ Việt Nam.
- Nút chính gọi đúng hành động: “Gửi yêu cầu”, “Đồng ý báo giá”, “Khai báo đã chuyển tiền”. Không dùng thông báo “Thành công” đơn độc.
- Mỗi trạng thái có chữ và bước tiếp theo; không chỉ dùng màu hoặc thông báo thoáng qua.
- Điểm đón/trả đọc được mà không cần bản đồ. Giữ ít ảnh, không video tự phát.
- Màn hình có trạng thái đang tải, trống, lỗi, ngoại tuyến và dữ liệu cũ; thao tác có tác động phải phản hồi ngay và ngăn bấm lặp.
- Mục tiêu đề xuất: vùng chạm tối thiểu 48 dp; chữ phóng to 150% vẫn dùng được; nhãn cho trình đọc màn hình; bàn phím không che trường/nút đang thao tác.

## 9. Dữ liệu sản phẩm

Đây là mô hình khái niệm phục vụ thiết kế; không bắt buộc một cơ sở dữ liệu hoặc framework cụ thể.

| Thực thể | Dữ liệu cốt lõi và quan hệ |
|---|---|
| User / RoleAssignment | Định danh, tên, liên hệ, vai trò và phạm vi nhà xe; thông tin xác thực được quản lý an toàn |
| TravelPlan | Chủ sở hữu, nơi đi/đến, ngày dự kiến hoặc chưa biết, nhu cầu sơ bộ |
| TravelGroup / Membership | Người tổ chức, quê đến, ngày, điểm hẹn, mã mời, thành viên; không chứa dữ liệu tiền |
| Operator / Trip | Nhà xe, tuyến, giờ, điểm đón/trả, sức chứa bán, trạng thái, chính sách áp dụng |
| BookingRequest | Chủ yêu cầu, chuyến, nhóm tùy chọn, liên hệ, số chỗ, trạng thái, mã thao tác duy nhất, phiên bản |
| Companion / LuggageItem | Thuộc yêu cầu; người đi cùng và thông tin tuổi cần thiết; số kiện/mô tả, kết quả duyệt |
| Quote / QuoteLine | Yêu cầu, phiên bản, khoản phí, tổng, điều kiện trả trước, người nhận, thời điểm khách đồng ý |
| PaymentRecord / RefundRecord | Số tiền, phương thức, tham chiếu, tự khai hay xác nhận, người và thời điểm xử lý |
| ChangeRequest | Yêu cầu gốc, nội dung đổi/hủy, kết quả, đơn thay thế nếu có, tác động lên chỗ/tiền |
| TripUpdate / AuditEvent | Nội dung cập nhật chuyến; lịch sử thay đổi nghiệp vụ và người thực hiện |

Một tài khoản có nhiều yêu cầu; một yêu cầu thuộc đúng một chuyến tại một thời điểm; người đi cùng không bắt buộc có tài khoản. Hai chiều là hai yêu cầu độc lập. Giá và chính sách đã đồng ý phải được lưu theo phiên bản, không phụ thuộc hoàn toàn vào thông tin chuyến có thể sửa sau đó.

## 10. Yêu cầu phi chức năng

Các giá trị có nhãn “đề xuất” dưới đây bổ sung cho đồ án, không phải số liệu phỏng vấn hoặc ngưỡng đã đo.

| Mã | Yêu cầu | Điều kiện kiểm tra |
|---|---|---|
| NFR01 | Tương thích Android | Đề xuất min Android 8.0/API 26; chốt lại theo rubric và thiết bị. Kiểm tra ít nhất một thiết bị/emulator RAM 2 GB, chiều rộng khoảng 360 dp và một máy kích thước khác |
| NFR02 | Hiệu năng cơ bản | Đề xuất 20 lần đo mở danh sách/chi tiết: ít nhất 19/20 hoàn tất trong 3 giây ở mạng A, 5 giây ở mạng B; không tính chờ người nhà xe; báo lỗi mạng có khả năng thử lại |
| NFR03 | Tính toàn vẹn | Không trùng đơn/thu tiền/giải phóng chỗ khi gửi lặp; kiểm tra với hai phiên cùng xác nhận chỗ cuối |
| NFR04 | Bền vững và vòng đời | Không mất nháp khi xoay màn hình/đóng tiến trình; dữ liệu đã tiếp nhận còn sau mở lại ứng dụng |
| NFR05 | Phân quyền | Khách A không đọc/sửa đơn khách B; nhà xe A không xử lý chuyến nhà xe B, kể cả truy cập trực tiếp qua API/lớp dữ liệu |
| NFR06 | Dữ liệu riêng | Không lưu mật khẩu dạng văn bản, không ghi mật khẩu/token hoặc dữ liệu tài chính đầy đủ vào log; dữ liệu qua mạng có mã hóa; dữ liệu riêng trên máy tách theo tài khoản |
| NFR07 | Khả năng sử dụng | Đạt bộ UR tại mục 11; địa chỉ và chính sách không phụ thuộc ảnh hoặc bản đồ |
| NFR08 | Khả năng truy vết | Các thao tác thay đổi báo giá, xác nhận tiền/chỗ, đổi/hủy có người thực hiện, thời điểm và mã đối tượng |
| NFR09 | Quyền thiết bị tối thiểu | Gọi qua trình quay số, chia sẻ qua bảng chia sẻ; từ chối quyền tùy chọn không chặn việc đặt chỗ |

Quy mô tải thực tế chưa có căn cứ; kiểm thử hai phiên đồng thời chứng minh trường hợp tranh chấp chỗ, không chứng minh khả năng chịu tải mùa Tết. Thời hạn lưu/xóa dữ liệu thực tế phải được chốt trước vận hành; bản đồ án chỉ dùng thông tin giả lập.

Ứng dụng cần nguồn dữ liệu dùng chung cho hai vai trò và lưu trữ cục bộ cho nháp/cache. Chọn Kotlin hoặc Java, cách dựng UI, backend và cơ sở dữ liệu thuộc thiết kế kỹ thuật sau PRD; không coi framework cụ thể là yêu cầu client. Chỉ dùng dữ liệu cục bộ một máy thì chưa đủ nghiệm thu phân quyền và chống bán vượt chỗ giữa nhiều phiên.

## 11. Tiêu chí usability kế thừa client

Giữ nguyên ngưỡng UR01–UR08 của S4. Điều chỉnh nền tảng thử từ web sang Android: ghi phiên bản hệ điều hành/app thay trình duyệt; dùng màn hình khoảng 360 dp thay thước đo CSS px. Thử liên kết Zalo chỉ áp dụng khi triển khai phần P1 liên quan. Đây là điều chỉnh môi trường, không phải thay đổi mục tiêu hiệu quả/thời gian/hài lòng.

Mẫu đề xuất mỗi vòng: 10 người đại diện công nhân và 5 người đại diện nhà xe, chưa tuyển hoặc đo. Công nhân nhận giới thiệu trung lập tối đa 2 phút, nhà xe được hướng dẫn 10 phút. Dùng dữ liệu giả, không chuyển tiền hoặc gọi số thật.

Mạng A: 10 Mbps, độ trễ 50 ms. Mạng B: 1 Mbps, độ trễ 300 ms. Bài mất mạng ngắt 30 giây. Đổi thứ tự/dữ liệu để hạn chế học thuộc; mỗi người một lượt chính thức/tác vụ/điều kiện. Tính trung vị thời gian chỉ trên lượt thành công và báo kèm tỷ lệ thất bại; tách thời gian chờ nhà xe.

| Mã | Tác vụ và điều kiện đạt |
|---|---|
| UR01 | Đặt cho 1 người lớn, 2 trẻ em, 3 kiện theo chính sách bài thử: ≥9/10 hoàn thành độc lập; trung vị ≤5 phút ở A, ≤6 phút ở B; dễ thực hiện trung bình ≥4/5, không quá 2/10 chấm 1–2 |
| UR02 | Hiểu đúng tổng tiền, trả trước, còn lại, người nhận, điều kiện giữ chỗ: ≥9/10 đúng cả năm; trung vị ≤60 giây ở A/B; rõ ràng trung bình ≥4/5; điều tra mọi hiểu sai tổng tiền/người nhận |
| UR03 | Với cả yêu cầu chờ duyệt và chỗ đã xác nhận còn tiền phải trả: 10/10 hiểu đúng chỗ và bước tiếp theo; trung vị ≤30 giây mỗi trạng thái ở A/B; rõ ràng trung bình ≥4/5 |
| UR04 | Mất mạng khi gửi ở B: ≥9/10 tự tìm đúng trạng thái và tiếp tục; không có đơn trùng/xác nhận chỗ sai; trung vị ≤90 giây kể từ có mạng lại; dễ tiếp tục trung bình ≥4/5 |
| UR05 | Đọc sự cố và mở trình gọi đúng số người thân mẫu: ≥9/10 độc lập; trung vị ≤20 giây ở A/B; dễ thực hiện trung bình ≥4/5; dừng trước khi gọi thật |
| UR06 | Nhà xe xử lý yêu cầu/hành lý và gửi phí mẫu: ≥4/5 độc lập; không ai xác nhận nhầm khách, số chỗ hoặc tiền; trung vị ≤3 phút ở A/B; dễ thực hiện trung bình ≥4/5 |
| UR07 | ≥9/10 đặt một chiều độc lập; 10/10 hiểu đúng phạm vi chia sẻ; trung vị tìm/đọc quyền chia sẻ ≤60 giây ở A/B; rõ ràng trung bình ≥4/5 |
| UR08 | Sau UR01–UR05 và UR07, từng câu về hài lòng, biết bước tiếp theo, công sức đạt trung bình ≥4/5; mỗi câu không quá 2/10 chấm 1–2; thu thêm ý kiến mở |

UR08 là thang riêng của dự án, không gọi là SUS. Nếu đồ án chỉ tổ chức được thử nội bộ hoặc mẫu nhỏ hơn, báo đúng số người và giới hạn; không kết luận đạt bộ UR gốc. FR01, FR02, FR08, FR11 và FR12 cần đánh giá bổ sung khi triển khai; các UR hiện có không thay thế kiểm thử kỹ thuật.

## 12. Giả định và quyết định còn mở

| Mã | Nội dung | Cách xử lý trong đồ án / bên cần xác nhận |
|---|---|---|
| O01 | Rubric, thời hạn, số người, Java/Kotlin, backend được phép | Chưa có; người làm đồ án/giảng viên chốt trước thiết kế kỹ thuật |
| O02 | Giá vé trẻ em và số chỗ | Đặt trong chính sách chuyến giả lập; không suy luận thành chính sách thật; nhà xe xác nhận |
| O03 | Giới hạn hành lý, phụ phí, đồ đặc biệt | Demo dùng số kiện và mô tả để nhà xe duyệt; chưa mặc định kg/kích thước |
| O04 | Tiền cọc, người thu, thời hạn báo giá/giữ chỗ | Demo có chuyến trả khi lên xe và chuyến yêu cầu trả trước; giá trị là dữ liệu mẫu, không chính sách client |
| O05 | Đổi/hủy, tỷ lệ hoàn, tiền đến sau hết chỗ | Demo dùng bộ chính sách ghi rõ giả lập; mọi khoản hoàn được xử lý thủ công, có lịch sử |
| O06 | Ai cập nhật sự cố và giờ phản hồi | Demo cấp quyền nhân viên nhà xe; SLA thực tế cần nhà xe xác nhận |
| O07 | Mời/duyệt thành viên, quyền chủ nhóm | Đề xuất mã mời và tự tham gia; người tổ chức nhóm xác nhận trước triển khai thực |
| O08 | Số liệu công đoàn và ngưỡng nhóm nhỏ | Hoãn P1 tới khi thống nhất với công nhân/công đoàn; không mở quyền cá nhân thay thế |
| O09 | Xác minh nhà xe, thời hạn lưu/xóa dữ liệu | Dùng tài khoản/dữ liệu mẫu được cấp sẵn; đối tác vận hành xác nhận trước dùng thật |
| O10 | Cài app thay web và chia sẻ liên kết | Android là yêu cầu đồ án; nghiên cứu lại rào cản ngại cài ứng dụng khi thử với người dùng |

Các điểm mở không ngăn lập trình với dữ liệu giả lập rõ ràng. Chúng phải được giải quyết trước khi tuyên bố hỗ trợ giao dịch hoặc vận hành thật.

## 13. Thứ tự triển khai đề xuất

Chia theo kết quả kiểm tra được, chưa gán số tuần vì chưa có thời hạn và nguồn lực.

| Mốc | Nội dung | Điều kiện kết thúc |
|---|---|---|
| M1 — Chốt thiết kế | Chính sách demo, luồng, màn hình, trạng thái, dữ liệu và quyền | Có bộ dữ liệu mẫu nhất quán và luồng khách/nhà xe được rà soát |
| M2 — Luồng đặt chỗ xuyên suốt | AND01, AND03, FR03–FR06, AND02 | Hai tài khoản thực hiện từ tìm chuyến đến xác nhận và xem lại sau mở app |
| M3 — Hoàn thiện P0 | FR01, FR02, FR07–FR10, FR12 | Kế hoạch/nhóm, mất mạng, ngày đi, một chiều, đổi/hủy chạy được |
| M4 — Kiểm thử và nộp | Kiểm thử chức năng, quyền, đồng thời, usability; sửa lỗi; đóng gói | Đạt mục 14 hoặc ghi rõ tiêu chí chưa đạt và giới hạn |
| M5 — Mở rộng | Các chức năng P1 | Chỉ thực hiện khi P0 ổn định và còn nguồn lực |

## 14. Nghiệm thu và bộ sản phẩm nộp

### 14.1. Kịch bản demo bắt buộc

| Mã | Kịch bản | Kết quả phải quan sát được |
|---|---|---|
| AT01 | Lưu kế hoạch chưa biết ngày, tạo/tham gia nhóm | Có kế hoạch và nhóm; chưa có vé/chỗ bị trừ |
| AT02 | Một người lớn, hai trẻ em, ba kiện gửi yêu cầu | Số chỗ đúng chính sách demo; đúng người/đồ; chỉ có một yêu cầu chờ |
| AT03 | Nhà xe duyệt, báo giá, khách đồng ý và hoàn tất điều kiện | Chỗ, hành lý, tiền hiển thị riêng; có xác nhận hợp lệ |
| AT04 | Tự khai chuyển khoản, sau đó nhân viên xác nhận | Bước tự khai không tăng tiền đã nhận; xác nhận lặp không cộng hai lần |
| AT05 | Hai phiên xác nhận vào chuyến chỉ còn một chỗ | Chỉ một yêu cầu thành công; yêu cầu còn lại nhận phản hồi rõ |
| AT06 | Mất mạng sau gửi, mở lại app rồi có mạng | Nháp/kết quả được phục hồi; tra lại cùng yêu cầu, không tạo trùng |
| AT07 | Đổi phí hoặc không nhận toàn bộ hành lý | Khách xem và đồng ý nội dung mới; không dùng thỏa thuận cũ để chốt |
| AT08 | Khách A/nhà xe A truy cập dữ liệu ngoài quyền | Bị từ chối ở lớp dữ liệu/API, kể cả không qua giao diện |
| AT09 | Xe chậm/hỏng, khách chia sẻ và mở trình gọi | Có thời điểm cập nhật; nội dung chia sẻ không lộ tiền/khách khác; chưa gọi thật |
| AT10 | Đặt chiều về, bỏ qua chiều quay lại | Hoàn thành bình thường; không có yêu cầu cam kết việc làm |
| AT11 | Gửi hủy, nhà xe duyệt, ghi nhận hoàn tiền | Chỗ chỉ giải phóng sau duyệt và đúng một lần; hủy chưa đồng nghĩa đã hoàn tiền |
| AT12 | Đổi chuyến hoặc nhà xe hủy chuyến | Không mất chỗ cũ trước khi chốt đổi; tiền được theo dõi; khách có kết quả và bước tiếp theo |
| AT13 | Xoay màn hình/đóng tiến trình/đăng xuất đổi tài khoản | Không mất nháp đúng chủ; không lộ dữ liệu tài khoản trước |

### 14.2. Điều kiện hoàn thành

- Mọi yêu cầu P0 có thể chạy và có bằng chứng kiểm thử; các kịch bản AT01–AT13 đạt.
- Không còn lỗi nghiêm trọng: vượt sức chứa, trùng yêu cầu/giao dịch, tính sai tiền, xác nhận sai trạng thái, lộ dữ liệu hoặc crash chặn luồng chính.
- Có báo cáo usability theo mục 11, nêu rõ đạt/chưa đạt/chưa đo; không lấy việc demo thành công thay cho kết quả nghiên cứu người dùng.
- APK cài được trên cấu hình đã công bố; dữ liệu đã ghi còn sau khởi động lại, hai vai trò dùng chung dữ liệu.
- Có mã nguồn, hướng dẫn build/chạy, cách cấu hình môi trường, tài khoản demo theo vai trò và cách khởi tạo dữ liệu giả lập; không đưa bí mật truy cập thật vào mã nguồn.
- Bộ nộp gồm PRD, thiết kế màn hình/luồng, mô hình dữ liệu, APK, mã nguồn, báo cáo kiểm thử và kịch bản trình diễn. Điều chỉnh theo rubric khi được cung cấp.

## 15. Ma trận truy vết

| Yêu cầu | Nguồn/story | Kiểm chứng chính |
|---|---|---|
| AND01 | Bổ sung Android; quyền theo S5 | AT08, AT13 |
| FR01 | S1/S3, US01 | AT01; đánh giá bổ sung kế hoạch |
| FR02 | S1/S3/S8, US02 | AT01, AT08; đánh giá bổ sung nhóm |
| FR03 | S1/S3, US03/US05 | AT02, UR01/UR02 |
| FR04 | S3/S6, US03/US04 | AT02/AT06, UR01/UR03 |
| FR05 | S3/S6, US04/US05/US07 | AT03/AT07, UR02/UR06 |
| FR06 | S3/S6, US06/US07 | AT03/AT04/AT05, UR02/UR03/UR06 |
| AND02 | Cụ thể hóa FR04/FR06 | AT03/AT06, UR03 |
| FR07 | S3/S6, US08 | AT06/AT13, UR04 |
| FR08 | S1/S3, US09 | AT09; đánh giá bổ sung cập nhật |
| FR09 | S1/S3, US10 | AT09, UR05 |
| FR10 | S1/S3, US11 | AT08/AT10, UR07 |
| FR11 | S1/S3, US12 | P1: kiểm tra tổng hợp, ngưỡng nhóm nhỏ và quyền |
| FR12 | S1/S3, US13 | AT11/AT12; đánh giá bổ sung đổi/hủy |
| AND03 | S1/S8, vai trò nhà xe/TA05/TA07 | AT03/AT05/AT08/AT12, UR06 |
| Toàn luồng | S4 | UR08 sau bộ tác vụ quy định |

## 16. Lịch sử phiên bản

| Phiên bản | Thay đổi |
|---|---|
| 1.0 | Tổng hợp nghiệp vụ D4; chuyển nền tảng sang Android theo yêu cầu đồ án; xác định MVP/P1, tiêu chí chấp nhận, trạng thái, quyền, dữ liệu và kế hoạch nghiệm thu; ghi rõ phần đề xuất và các chính sách còn mở |
