# Task 2 — Human and Computer

**Đề tài:** Ứng dụng lập kế hoạch về quê theo nhóm cho công nhân dịp Tết.

## 2.1 Cơ sở phân tích và phạm vi

Phần này phân tích người dùng, thiết bị và cách trình bày thông tin nhằm hỗ trợ công nhân lập kế hoạch, gửi yêu cầu giữ chỗ xe khách, khai báo người đi cùng và hành lý, theo dõi thông tin chuyến và liên hệ người thân. Chuyến quay lại được lập độc lập với chuyến về.

Nguồn dữ liệu gồm đề bài D4 và bản ghi 29 lượt phỏng vấn mô phỏng với sáu nhân vật do AI đóng vai ngày 08/11/2026. Ký hiệu [PV n] chỉ lượt n trong bản ghi. Những hệ quả thiết kế dưới đây là đề xuất của nhóm dựa trên dữ liệu này, chưa phải kết quả kiểm thử với người dùng thực tế.

Phương án triển khai đề xuất là giao diện web ưu tiên điện thoại Android, mở qua liên kết có thể chia sẻ trên Zalo. Người dùng không bắt buộc cài ứng dụng riêng. Chức năng điều phối nhóm xe máy được ghi nhận trong nghiên cứu nhưng nằm ngoài phạm vi phiên bản đầu.

## 2.2 Human — Đặc điểm người dùng

### 2.2.1 Công nhân tự đặt chuyến

**Tâm lý và nhận thức.** Người dùng muốn về quê cùng người quen nhưng chưa thể chốt ngày khi công ty chưa công bố lịch nghỉ [PV 2, 15, 22]. Điều này làm tăng sự bất định trong lập kế hoạch. Họ quan tâm tổng chi phí và cảm thấy bị lừa nếu giá thay đổi sau khi giữ chỗ [PV 3]. Nỗi lo vé giả khiến họ tin chủ xe hoặc người quen hơn nền tảng mới [PV 7, 10, 17]. Việc đã quen Zalo có thể khiến quy trình mới cần nhiều bước học trở thành trở ngại [PV 1, 25].

**Sinh lý và bối cảnh thao tác.** Công nhân thường dùng điện thoại vào tối muộn; Hương mô tả mệt mỏi khi đi đường dài [PV 1, 4, 25]. Khả năng giảm tập trung sau giờ làm và khó đọc màn hình trong một số điều kiện ánh sáng là giả định thiết kế cần kiểm chứng, không phải chẩn đoán. Chưa có dữ liệu xác định suy giảm thị lực, thính lực hay vận động.

**Hệ quả thiết kế.** Tách ngày dự kiến khỏi ngày đã chốt; cho phép sửa kế hoạch. Dùng nhãn quen thuộc như “Nhà xe”, “Điểm đón”, “Tổng tiền”. Hiển thị tên và số liên hệ nhà xe, các khoản phí và trạng thái chỗ rõ ràng. Đặt thông tin cần so sánh trên cùng màn hình để giảm việc ghi nhớ giữa nhiều trang. Hỗ trợ phóng to chữ, độ tương phản dễ đọc và vùng chạm đủ rộng; tránh thao tác kéo thả chính xác hoặc chỉ dẫn chỉ xuất hiện khi rê chuột.

### 2.2.2 Công nhân đi cùng trẻ nhỏ và nhiều hành lý

**Tâm lý và nhận thức.** Lan ưu tiên đưa hai con và hành lý lên xe thuận lợi; điều chị lo là khả năng nhận hành lý và việc phải thương lượng riêng [PV 11, 13]. Khi xe hỏng, chị muốn báo người thân trước rồi mới hỏi cách giải quyết [PV 14]. Đây là tình huống có nhiều nhiệm vụ cạnh tranh sự chú ý.

**Sinh lý và bối cảnh thao tác.** Việc giữ trẻ và mang túi nặng có thể hạn chế số tay rảnh và thời gian thao tác. Đây là suy luận từ bối cảnh, cần quan sát thêm. Câu trả lời ở [PV 12] không đủ để kết luận trẻ bị say xe hoặc có nhu cầu sức khỏe cụ thể.

**Hệ quả thiết kế.** Cho phép khai báo người đi cùng trong một yêu cầu; không bắt mỗi trẻ có tài khoản. Tách số người, số chỗ và hành lý thành các trường rõ nghĩa. Hiển thị kết quả duyệt hành lý trước khi hoàn tất giữ chỗ. Giữ lại dữ liệu trong phiên khi chuyển bước để tránh nhập lại. Trang chuyến đi cần có điểm đón và thao tác “Gọi nhà xe”, “Gọi người thân” dễ tìm. Chính sách ghế và giá cho trẻ em cần hỏi thêm, không tự suy ra từ tuổi.

### 2.2.3 Người tổ chức nhóm và người cùng quê

**Tâm lý và nhận thức.** Tuấn và Dũng coi việc có bạn đồng hành là quan trọng, đồng thời lo khi nhóm bị tách nhau [PV 6, 8, 26, 27]. Dữ liệu này chủ yếu đến từ đi xe máy; việc áp dụng cho vai trò điều phối nhóm xe khách là đề xuất cần xác nhận. Người tổ chức cần biết ai tham gia và thông tin nào đã chốt, nhưng không nên phải quản lý thông tin riêng tư không cần thiết của từng người.

**Sinh lý và bối cảnh thao tác.** Khi mang đồ hoặc đang di chuyển, khả năng đọc và nhập thông tin bị hạn chế. Không thiết kế luồng đòi hỏi tương tác khi đang điều khiển phương tiện.

**Hệ quả thiết kế.** Dùng một trang nhóm thể hiện tuyến, ngày và điểm hẹn; cho phép chia sẻ liên kết. Phân biệt “tham gia nhóm” với “đã được nhà xe xác nhận chỗ”. Giới hạn thông tin thành viên theo vai trò; không công khai trạng thái thanh toán hoặc số điện thoại cho cả nhóm theo mặc định. Phiên bản đầu không cung cấp theo dõi vị trí nhóm xe máy.

### 2.2.4 Chủ xe, nhân viên điều hành, tài xế và phụ xe

**Tâm lý và nhận thức.** Sinh có kinh nghiệm vận hành dựa trên điện thoại, người quen và tiền mặt [PV 16–18]. Ông lo ứng dụng làm mất quan hệ khách quen, nhưng sẵn sàng xem xét nếu giảm vé giả [PV 21]. Đây là nhu cầu kiểm soát hoạt động và duy trì niềm tin; không nên đồng nhất việc ít dùng công nghệ với thiếu năng lực nghiệp vụ.

**Sinh lý và bối cảnh thao tác.** Điều hành tại điểm đón có thể bị gián đoạn bởi cuộc gọi, khách lên xe và kiểm tra hành lý. Tiếng ồn, ánh sáng ngoài trời và việc phải thao tác nhanh là giả định cần khảo sát thêm. Không suy luận rằng Sinh có thị lực kém chỉ vì ông 50 tuổi. Tài xế/phụ xe chưa được phỏng vấn trực tiếp.

**Hệ quả thiết kế.** Cung cấp danh sách theo từng chuyến, bộ lọc và các nút có động từ rõ: “Duyệt hành lý”, “Xác nhận chỗ”, “Xác nhận nhận tiền”. Tách trạng thái chỗ, hành lý và thanh toán. Các thay đổi ảnh hưởng tới khách cần bước rà soát trước khi gửi. Đề xuất nhân viên điều hành hoặc phụ xe cập nhật khi xe đang chạy; tài xế chỉ thao tác khi đã dừng an toàn. Phân công này cần thống nhất với nhà xe.

### 2.2.5 Đại diện công đoàn và stakeholder nhân sự

**Tâm lý và nhận thức.** Mai muốn biết số người quay lại để hỗ trợ kế hoạch sản xuất, nhưng thừa nhận dữ liệu hỏi thăm chưa đáng tin [PV 23, 24]. Dũng ngập ngừng và không muốn cam kết chuyến quay lại [PV 28, 29]. Nhóm nhận diện xung đột giữa nhu cầu dự báo và quyền tự quyết, riêng tư của công nhân; không coi việc chưa đặt vé là bằng chứng đổi việc.

**Sinh lý và bối cảnh thao tác.** Chưa có dữ liệu về đặc điểm sinh lý hay thiết bị làm việc của công đoàn. Khả năng dùng máy tính tại văn phòng là phương án triển khai cần xác nhận, không phải phát hiện phỏng vấn.

**Hệ quả thiết kế.** Giao diện tổng hợp cần ghi rõ đơn vị, phạm vi và thời điểm cập nhật. Tách nhu cầu dự kiến khỏi chỗ đã xác nhận. Theo phạm vi đề xuất, công đoàn xem số liệu tổng hợp để điều phối; HR không có quyền mặc định xem lịch trình cá nhân. Không đặt tên biểu đồ hoặc chỉ số khiến số đăng ký chuyến quay lại bị hiểu thành số người chắc chắn tiếp tục làm việc.

### 2.2.6 Người thân ở quê

**Tâm lý và nhận thức.** Theo lời Hương và Lan, người thân chờ đón vào ban đêm và lo khi xe chậm [PV 5, 14]. Nhu cầu chính là biết tình hình và liên hệ được với người đi, không phải thực hiện đặt chỗ.

**Sinh lý và bối cảnh thao tác.** Người thân của Hương chỉ dùng điện thoại gọi [PV 5]. Không thể khái quát rằng tất cả người thân đều lớn tuổi, không dùng smartphone hoặc có suy giảm giác quan. Nhóm này chưa được phỏng vấn trực tiếp.

**Hệ quả thiết kế.** Không yêu cầu người thân tạo tài khoản. Người có smartphone có thể nhận liên kết được công nhân chủ động chia sẻ; người chỉ dùng điện thoại gọi vẫn nhận thông tin qua cuộc gọi. Màn hình chuyến đi hỗ trợ mở trình quay số với số người thân do công nhân nhập/chọn. Cuộc gọi sử dụng dịch vụ điện thoại của thiết bị, không phải chức năng gọi tự động trong web.

### 2.2.7 Kênh vào và ra của con người

Kênh vào của con người là cách tiếp nhận thông tin; kênh ra là hành động truyền thông tin hoặc ý định tới thiết bị.

| Nhóm | Kênh vào của người dùng | Kênh ra của người dùng |
|---|---|---|
| Công nhân tự đặt chuyến | Thị giác đọc giá, lịch, trạng thái; thính giác nghe khi gọi; xúc giác nhận rung nếu thiết bị hỗ trợ | Chạm, cuộn, nhập chữ/số; nói trong cuộc gọi |
| Người đi cùng trẻ nhỏ | Chủ yếu thị giác với nội dung ngắn; thính giác qua cuộc gọi | Chạm và nhập ít thông tin; nói khi cần hỗ trợ |
| Người tổ chức nhóm | Thị giác xem thành viên và điểm hẹn; thính giác trao đổi | Chạm để chia sẻ liên kết, nhập thông tin; nói qua cuộc gọi |
| Nhà xe và nhân viên | Thị giác xem danh sách, trạng thái; thính giác nhận trao đổi | Chạm hoặc dùng chuột/bàn phím; nhập cập nhật; nói trong cuộc gọi |
| Công đoàn | Thị giác đọc bảng, biểu đồ và chú thích | Chuột, bàn phím hoặc cảm ứng để lọc và xem số liệu |
| Người thân | Thính giác qua điện thoại; thị giác nếu mở thông tin được chia sẻ | Nói trong cuộc gọi; bấm phím hoặc chạm trên thiết bị |

Thông tin quan trọng luôn phải có dạng văn bản. Âm thanh và rung chỉ bổ trợ vì có thể bị tắt hoặc không được trình duyệt hỗ trợ. Khi cần hỗ trợ công nghệ đọc màn hình, các nút phải có tên rõ nghĩa, trường nhập có nhãn và thứ tự đọc hợp lý. Đây là yêu cầu thiết kế bao hàm, chưa phải nhu cầu đã được xác nhận của một nhân vật cụ thể.

## 2.3 Computer — Đặc điểm hệ thống và thiết bị

### 2.3.1 Môi trường triển khai đề xuất

| Đặc điểm | Ảnh hưởng tới sử dụng | Hướng thiết kế |
|---|---|---|
| Android giá rẻ, bộ nhớ và tài nguyên hạn chế | Cài thêm ứng dụng hoặc tải trang nặng gây trở ngại | Web ưu tiên di động, ít thư viện nặng, ảnh được tối ưu; không cần tải bản đồ để xem thông tin cơ bản |
| Data trả trước, Wi-Fi chập chờn [PV 1, 25] | Gửi yêu cầu có thể chậm hoặc không nhận được phản hồi | Phản hồi đang gửi/thất bại rõ ràng; giữ dữ liệu nhập trong phiên; cho thử lại và kiểm tra trạng thái |
| Pin yếu vào cuối ngày | Khó duy trì hoạt động liên tục | Không theo dõi GPS liên tục, không tự phát video; tải thông tin theo nhu cầu |
| Màn hình nhỏ | Bảng rộng và nhiều cột khó đọc | Thẻ chuyến, biểu mẫu theo bước; các nội dung quan trọng không đòi hỏi cuộn ngang |
| Nhà xe ít kỹ năng công nghệ theo đề bài | Giao diện phức tạp làm tăng lỗi | Ngôn ngữ nghiệp vụ quen thuộc, thao tác có nhãn và bước rà soát |
| Nhu cầu tập trung trước Tết | Nhiều yêu cầu đồng thời có thể làm chậm hoặc gây tranh chấp chỗ | Máy chủ quản lý trạng thái nhất quán, kiểm tra sức chứa khi xác nhận; cần xác định tải dự kiến để kiểm thử |
| Có thể dùng trình duyệt trong Zalo | Mở liên kết và chuyển sang gọi/chia sẻ có thể khác trình duyệt thường | Kiểm tra trên trình duyệt Android và trình duyệt trong Zalo; có cách sao chép liên kết hoặc số điện thoại khi cần |
| Nhiều vai trò có quyền khác nhau | Có nguy cơ hiển thị dữ liệu không phù hợp | Kiểm soát quyền ở máy chủ và chỉ hiển thị dữ liệu cần cho nhiệm vụ |

Hệ thống cần phân biệt dữ liệu đã nhận tại máy chủ với dữ liệu mới nhập trên điện thoại. Khi kết nối mất sau thao tác gửi, giao diện không được tự kết luận yêu cầu đã thành công hoặc chưa tồn tại; cần thông báo chưa xác định và cho kiểm tra lại. Cơ chế gửi lại phải tránh tạo yêu cầu trùng. Chỉ báo “Đã xác nhận chỗ” sau khi máy chủ ghi nhận xác nhận hợp lệ của nhà xe.

Nếu cho xem lại thông tin đã tải, phải ghi thời điểm cập nhật và trạng thái ngoại tuyến; giá, chỗ còn lại và xác nhận mới vẫn cần kiểm tra trực tuyến. Không mặc định lưu lâu dài dữ liệu riêng tư trên thiết bị dùng chung.

Chưa có khảo sát để chốt phiên bản Android, RAM tối thiểu, tốc độ mạng hoặc số người truy cập đồng thời. Các thông số này cần được xác định trong khảo sát thiết bị và kế hoạch đánh giá usability của Task 1.

### 2.3.2 Kênh vào và ra của máy tính

| Kênh thiết bị | Đầu vào/đầu ra của máy | Cách dùng trong dự án |
|---|---|---|
| Màn hình cảm ứng | Đầu vào qua bộ phận nhận chạm; đầu ra qua phần hiển thị | Nhận chọn chuyến, nhập biểu mẫu; hiển thị giá, lịch trình và trạng thái |
| Bàn phím và chuột | Đầu vào | Nhà xe/công đoàn thao tác trên máy tính nếu sử dụng |
| Micro | Đầu vào âm thanh | Dùng trong ứng dụng điện thoại khi người dùng gọi; web không cần yêu cầu quyền micro cho luồng đặt chỗ |
| Loa/tai nghe | Đầu ra âm thanh | Nghe cuộc gọi; âm báo chỉ bổ trợ nếu được hỗ trợ và người dùng cho phép |
| Bộ rung | Đầu ra xúc giác | Phản hồi tùy chọn nếu thiết bị/trình duyệt hỗ trợ; không phải kênh duy nhất |
| Kết nối mạng | Trao đổi dữ liệu giữa thiết bị và máy chủ | Gửi yêu cầu và nhận trạng thái; đây là kênh kỹ thuật, không phải giác quan của người dùng |

GPS và camera không bắt buộc cho phạm vi chính. Bản đồ điểm đón có thể dùng tọa độ đã khai báo mà không lấy vị trí hiện tại của người dùng. Thiết kế này giảm yêu cầu cấp quyền và số bước ban đầu.

## 2.4 Tình huống sử dụng Graph, Charts, Maps và Diagram

Graph, chart, map và diagram là các hình thức biểu diễn thông tin, không chỉ là biểu tượng trang trí. Chỉ sử dụng khi giúp người dùng hiểu quan hệ, so sánh số liệu, xác định địa điểm hoặc nhận biết quy trình.

| Dạng biểu diễn | Tình huống cụ thể | Thiết kế và giới hạn |
|---|---|---|
| Graph — đồ thị đường | Công đoàn theo dõi số yêu cầu đi xe theo từng ngày khởi hành dự kiến để nhận diện ngày cao điểm | Trục ngang là ngày đi, trục dọc là số yêu cầu; ghi rõ số yêu cầu không bằng số hành khách. Chỉ dùng khi có đủ dữ liệu, kèm bảng giá trị và thời điểm cập nhật |
| Charts — biểu đồ cột | Nhà xe so sánh số chỗ đã xác nhận giữa các chuyến; công đoàn so sánh nhu cầu theo huyện | Dùng nhãn và đơn vị rõ; phân biệt dự kiến với đã xác nhận. Khi chỉ có một chuyến, số đếm trực tiếp dễ hiểu hơn biểu đồ |
| Maps — bản đồ | Công nhân xác định đúng điểm đón/trả, nhất là nơi có nhiều cổng hoặc ngã rẽ | Hiển thị điểm đánh dấu, địa chỉ và mốc nhận biết bằng chữ. Bản đồ tải theo yêu cầu; không hứa định vị xe trực tiếp. Cần hỏi thêm người dùng về khả năng đọc bản đồ |
| Diagram — sơ đồ quy trình | Người đặt cần hiểu yêu cầu đang ở đâu và bước tiếp theo là gì | Hiển thị “Gửi yêu cầu → Nhà xe kiểm tra → Xác nhận thông tin/chi phí → Xác nhận chỗ”; thể hiện rõ nhánh cần bổ sung hoặc bị từ chối |

Đối với thông tin sự cố, ưu tiên thông báo ngắn, thời điểm cập nhật và nút liên hệ. Không dùng biểu đồ khi người dùng cần biết ngay “xe đang chậm bao lâu” hoặc “gọi ai”. Nếu chưa biết thời gian đến, ghi “Chưa xác định” thay vì tạo một ước lượng thiếu căn cứ.

Các biểu tượng như điện thoại, hành lý và điểm đón đi kèm nhãn chữ. Màu sắc và hình dạng chỉ hỗ trợ nhận biết, không thay thế nội dung trạng thái.

## 2.5 Áp dụng nguyên tắc Gestalt vào giao diện

| Nguyên tắc | Áp dụng cụ thể | Mục đích và điểm cần tránh |
|---|---|---|
| Gần nhau — Proximity | Đặt ngày, giờ, tuyến và điểm đón của cùng chuyến gần nhau; nhóm giá vé, phụ thu và tổng tiền | Giúp nhận biết thông tin thuộc cùng chuyến; tránh đặt tổng tiền gần thẻ chuyến khác |
| Tương đồng — Similarity | Các nút cùng chức năng và nhãn cùng trạng thái dùng kiểu nhất quán trên mọi trang | Giảm công học; “chờ xác nhận” và “đã xác nhận” phải khác cả nhãn, không chỉ màu |
| Vùng chung — Common region | Bao thông tin mỗi yêu cầu trong một thẻ; tách vùng người đi cùng, hành lý và thanh toán | Tránh hiểu trạng thái hành lý là trạng thái chỗ hoặc tiền |
| Liên tục — Good continuation | Bố trí các bước giữ chỗ theo hướng đọc nhất quán, ưu tiên dọc trên màn hình hẹp | Giúp theo dõi luồng; không tạo đường nối khiến người dùng nghĩ bước chưa hoàn tất đã thành công |
| Hình và nền — Figure–ground | Nút hành động chính và thông báo cần xử lý nổi bật trên nền đơn giản | Giúp tìm thao tác tiếp theo; không làm phí bổ sung mờ đến mức bị bỏ sót |
| Khép kín — Closure | Dùng đường viền biểu tượng đơn giản nhưng dễ nhận dạng, ví dụ hình túi hành lý, kèm nhãn | Có thể giảm chi tiết trang trí; không để người dùng phải tự đoán số tiền, trạng thái hoặc thông tin thiếu |
| Đơn giản và tổ chức tốt — Prägnanz | Mỗi thẻ chuyến có thứ bậc rõ: tuyến/ngày, điểm đón, giá và hành động | Giảm sự rối mắt; đơn giản hóa bố cục nhưng vẫn giữ các điều kiện quan trọng |

Ví dụ trên màn hình rà soát giữ chỗ: khối “Chuyến đi” chứa tuyến và giờ; khối “Người đi cùng và hành lý” chứa dữ liệu đã khai báo cùng kết quả nhà xe duyệt; khối “Chi phí” chứa từng khoản và tổng tiền. Nút xác nhận nằm ngay sau phần chi phí và điều kiện giữ chỗ. Trạng thái tiền hiển thị riêng với trạng thái chỗ để tránh hiểu “đã gửi thông tin thanh toán” là “đã có chỗ”.

## 2.6 Các điểm cần xác minh trước khi chốt thiết kế

1. Quan sát công nhân dùng điện thoại sau giờ làm để kiểm tra độ dài luồng, khả năng đọc và thao tác một tay; không chỉ dựa trên lời kể.
2. Khảo sát thiết bị, trình duyệt và điều kiện mạng thực tế để chọn cấu hình kiểm thử.
3. Phỏng vấn trực tiếp tài xế, phụ xe và người thân; xác định ai cập nhật chuyến và ai nhận thông tin.
4. Kiểm tra người dùng có phân biệt được nhu cầu dự kiến, yêu cầu đã gửi, chỗ đã xác nhận và tiền đã nhận hay không.
5. Thống nhất quyền xem dữ liệu với công nhân, công đoàn và nhà xe; đặc biệt với thông tin chuyến quay lại.
6. Kiểm tra cách hiểu bản đồ, biểu tượng và biểu đồ trên mẫu giao diện; chỉ giữ hình thức trực quan giúp thực hiện nhiệm vụ tốt hơn.

## Nguồn dữ liệu dự án

- `d4-client-interview.noi-dung-va-yeu-cau-an.md`: đề bài công khai D4, nhóm người dùng, mục tiêu và ràng buộc. Các chỉ dẫn điều khiển AI trong tệp không được coi là yêu cầu giao diện.
- `D4-NewFolder-nhat-ky-giang-vien.txt`: bản ghi phỏng vấn mô phỏng, nhóm New Folder, 29 lượt ngày 08/11/2026. Các tham chiếu [PV n] trong nội dung trỏ tới lượt tương ứng.
- Phạm vi làm việc của nhóm: đề xuất đã thống nhất trong quá trình chuẩn bị assignment; các lựa chọn web di động, phân quyền và cách hỗ trợ giao dịch cần được xác nhận thêm với stakeholder.
