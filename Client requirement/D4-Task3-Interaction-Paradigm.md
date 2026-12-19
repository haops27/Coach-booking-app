# Task 3 — Interaction Paradigm

**Đề tài:** D4 — Ứng dụng lập kế hoạch về quê theo nhóm cho công nhân trước Tết  
**Nhóm:** New Folder  
**Ngày lập:** 15/11/2026  
**Trạng thái:** Phân tích thiết kế đề xuất, đối chiếu với Task 1 và D4-UR-01 phiên bản 0.1.

## 1. Mục đích và cơ sở phân tích

Tài liệu phân tích use case “Giữ chỗ xe khách cho bản thân và người đi cùng, có khai báo hành lý” bằng Norman’s Execution–Evaluation Cycle và mô hình tương tác Abowd–Beale. Mục tiêu là xác định những điểm người dùng khó diễn đạt nhu cầu, khó thao tác hoặc hiểu sai kết quả, từ đó đề xuất cách thiết kế và liên kết với tiêu chí usability của Task 1.

Quy trình, môi trường và các mã B/UR được kế thừa từ hai tài liệu Task 1 [T1–T2]. Bằng chứng người dùng lấy từ nhật ký 29 lượt phỏng vấn mô phỏng [P1]; ký hiệu PV chỉ số lượt trong nhật ký. Đây không phải nghiên cứu thực địa. Các luồng giao diện và chính sách xử lý dưới đây là đề xuất của nhóm, chưa được stakeholder phê duyệt hoặc kiểm thử. Các ngưỡng UR là mục tiêu dự kiến của dự án, không phải kết quả đo hay ngưỡng bắt buộc của ISO.

## 2. Use case được lựa chọn

### 2.1. Lý do lựa chọn

Use case này bao quát các nhu cầu cốt lõi của D4: ngày đi chỉ được chốt sau lịch nghỉ; cần đủ chỗ cho người đi cùng; hành lý phải được nhà xe chấp nhận; tổng tiền và tình trạng giữ chỗ phải rõ ràng.

| Bằng chứng phỏng vấn | Ý nghĩa đối với use case |
|---|---|
| PV2, PV15, PV22: công nhân thường biết lịch nghỉ sát Tết | Phân biệt đăng ký nhu cầu dự kiến với gửi yêu cầu cho chuyến có ngày cụ thể. |
| PV11: chị Lan đi cùng hai con và nhiều hành lý; túi thêm phải thương lượng với tài xế | Cho phép khai báo người đi cùng, nhu cầu chỗ và hành lý; không chỉ nhập tổng số vé. |
| PV20: ông Sinh xác nhận không gian hành lý là giới hạn quan trọng | Còn chỗ ngồi không tự động có nghĩa mọi hành lý đều được nhận. |
| PV3: giá đổi hoặc xuất hiện phí sau khi giữ chỗ gây mất tin tưởng | Hiển thị các khoản phí và tổng tiền trước khi người dùng đồng ý. |
| PV17: khách quen thường trả tiền mặt trực tiếp | Trạng thái chỗ và thanh toán phải tách biệt; không mặc định bắt trả trực tuyến. |
| PV1, PV25: máy yếu, pin thấp, mạng chập chờn | Cần phản hồi gửi rõ ràng và khôi phục tác vụ mà không tạo yêu cầu trùng. |
| PV28–PV29: người dùng chưa muốn quyết định chuyến quay lại | Đặt chuyến về độc lập, không bắt buộc khứ hồi. |

### 2.2. Đặc tả use case UC03

| Thuộc tính | Nội dung |
|---|---|
| Tên | Giữ chỗ xe khách cho bản thân và người đi cùng, có khai báo hành lý |
| Tác nhân chính | Công nhân đặt chuyến về quê |
| Tác nhân hỗ trợ | Nhân viên/chủ xe có quyền xử lý yêu cầu và xác nhận giao dịch |
| Mục tiêu | Có xác nhận chỗ cho đúng chuyến, đúng người, đúng nhu cầu hành lý; hiểu tổng tiền và điều kiện còn phải thực hiện |
| Điểm bắt đầu | Công nhân đã biết ngày đi và muốn tìm chuyến cụ thể |
| Tiền điều kiện | Có dữ liệu chuyến đang nhận yêu cầu; thông tin liên hệ cần thiết có thể được cung cấp; quy tắc áp dụng cho chuyến phải được công bố hoặc làm rõ trước khi khách đồng ý |
| Thành công | Nhà xe xác nhận số chỗ và hành lý; khách đồng ý chi phí; các điều kiện giữ chỗ nếu có đã được đáp ứng; ứng dụng hiển thị xác nhận và trạng thái tiền riêng |
| Kết quả chưa hoàn tất | Yêu cầu đã gửi nhưng còn chờ nhà xe/khách/điều kiện giữ chỗ; giao diện không được gọi đây là vé đã xác nhận |
| Ngoài phạm vi | Điều phối xe máy, đặt chuyến quay lại, xử lý sự cố trong ngày đi, ví giữ tiền riêng và hoàn tiền tự động |

**Tình huống minh họa:** Sau khi công ty thông báo lịch nghỉ, chị Lan tìm chuyến về quê cho mình và hai con. Trong bài đánh giá UR01, dữ liệu được chuẩn hóa thành một người lớn, hai trẻ em và ba kiện hành lý. Số kiện này là dữ liệu bài thử, không phải số lượng chị Lan đã nêu trong phỏng vấn. Số chỗ cần đăng ký phải tuân theo quy tắc trẻ em được cung cấp trong đề thử; không tự mặc định trẻ em miễn vé hoặc mỗi trẻ luôn cần một chỗ.

### 2.3. Luồng chính

1. Công nhân nhập điểm đi, nơi đến và ngày đi; không cần chọn chuyến quay lại.
2. Hệ thống hiển thị các chuyến phù hợp, thông tin nhà xe, giờ đi, điểm đón/trả, giá và điều kiện hiện có.
3. Công nhân chọn chuyến, khai báo người đi cùng, số chỗ cần và số kiện/mô tả hành lý; kiểm tra thông tin liên hệ.
4. Hệ thống cho xem lại yêu cầu. Khoản phí chưa xác định được ghi rõ, không trình bày như tổng tiền cuối cùng.
5. Công nhân bấm **Gửi yêu cầu giữ chỗ**. Khi máy chủ tiếp nhận, hệ thống cấp mã yêu cầu và hiển thị **Đã gửi yêu cầu — chờ nhà xe xử lý**. Chưa có bảo đảm chỗ ở bước này.
6. Nhân viên nhà xe mở yêu cầu, kiểm tra chỗ và khả năng nhận hành lý; nhập thông tin phí và điều kiện theo dữ liệu/chính sách của chuyến.
7. Hệ thống hiển thị **Chờ người dùng xác nhận**, kèm số chỗ, hành lý được nhận, tổng tiền, tiền cần trả trước, người nhận và điều kiện giữ chỗ.
8. Công nhân kiểm tra và đồng ý. Nếu có điều kiện cọc/thanh toán trước, người dùng thực hiện theo phương thức được nhà xe cho phép. Việc tự khai đã chuyển tiền chỉ được ghi là chờ kiểm tra.
9. Người có thẩm quyền xác nhận điều kiện giao dịch; hệ thống kiểm tra lại khả năng xác nhận chỗ. Nếu chính sách cho phép trả khi lên xe, không coi khoản chưa trả là lý do tự động từ chối giữ chỗ.
10. Hệ thống hiển thị **Đã xác nhận chỗ**, kèm mã yêu cầu, chuyến, người đi cùng, số chỗ, hành lý được nhận, số tiền đã xác nhận, khoản còn phải trả và điểm đón/trả.

Thời gian chờ nhà xe là thời gian của quy trình nhiều bên, không phải toàn bộ thời gian thao tác của công nhân. UR01 chỉ đo đến khi gửi đúng yêu cầu; không yêu cầu hoàn tất cả quy trình xác nhận trong 5–6 phút.

### 2.4. Nhánh ngoại lệ

| Tình huống | Phản hồi và xử lý đề xuất | Quy tắc Task 1 |
|---|---|---|
| Hết chỗ hoặc không nhận được hành lý | Nêu rõ phần không đáp ứng; cho sửa yêu cầu hoặc chọn chuyến khác; không tự đổi lựa chọn của khách. | B03 |
| Chưa xác định phí hành lý | Ghi “chưa xác định”; chưa yêu cầu khách đồng ý một tổng tiền cuối cùng. | B04 |
| Thay đổi hành lý/chỗ làm đổi giá | Cho xem chi tiết thay đổi và xin đồng ý lại trước khi hoàn tất theo nội dung mới. | B04 |
| Mất mạng trước hoặc trong lúc gửi | Nếu biết chắc chưa gửi, thông báo chưa gửi; nếu không biết máy chủ đã nhận chưa, ghi chưa xác định kết quả. Đối soát khi có mạng lại trước khi gửi lại. | B08–B09 |
| Khách bấm gửi nhiều lần | Không tạo nhiều yêu cầu cho cùng thao tác; cho xem lại mã và kết quả đã ghi nhận. | B09 |
| Khách khai đã trả tiền nhưng nhà xe chưa kiểm tra | Hiển thị chờ xác nhận tiền; không tự chuyển sang đã thu tiền hoặc đã xác nhận chỗ. | B01–B02 |
| Khách chưa chọn chuyến quay lại | Tiếp tục chuyến về bình thường; không gắn nhãn nghỉ việc. | B07 |

### 2.5. Các trạng thái cần phân biệt

| Nội dung | Cách thể hiện |
|---|---|
| Nhu cầu dự kiến | Đăng ký quan tâm, chưa chiếm chỗ; nằm trước use case này. |
| Đã gửi yêu cầu | Máy chủ đã tiếp nhận; nhà xe chưa hoàn tất xác nhận. |
| Chờ người dùng xác nhận | Có phản hồi để người dùng xem và đồng ý; chưa tự coi là chỗ chắc chắn. |
| Đã xác nhận chỗ | Điều kiện giữ chỗ đã hoàn tất theo chính sách chuyến. |
| Hành lý | Thể hiện riêng phần đang chờ duyệt hoặc đã được nhận, kèm nội dung và phí tương ứng. |
| Thanh toán | Thể hiện riêng khoản chưa trả, khoản đang chờ kiểm tra và khoản đã xác nhận; số còn phải trả. |
| Kết quả gửi chưa xác định | Chưa biết máy chủ đã nhận thao tác hay chưa; phải đối soát, không khẳng định gửi thất bại hoặc đã có chỗ. |

## 3. Norman’s Execution–Evaluation Cycle

### 3.1. Áp dụng bảy bước

Mô hình Norman phân tích cách người dùng hình thành mục tiêu, chuyển thành hành động và đánh giá phản hồi qua bảy bước [H1]. Các hàng dưới đây mô tả góc nhìn của công nhân; xử lý nội bộ của máy chủ không được coi là một bước nhận thức của người dùng.

| Bước | Hành động/nhận thức trong UC03 | Vấn đề có thể xảy ra | Thiết kế đề xuất và tiêu chí liên quan |
|---|---|---|---|
| **1. Hình thành mục tiêu — Forming the goal** | Chị Lan muốn cùng hai con về quê đúng ngày, mang được hành lý với chi phí rõ ràng. | Giao diện chỉ tập trung mua vé, khiến nhu cầu hành lý/người đi cùng không được giải quyết. | Phạm vi tác vụ bao gồm hành khách, số chỗ và hành lý; không buộc khứ hồi. UR01, UR07. |
| **2. Hình thành ý định — Forming the intention** | Chị quyết định tìm chuyến phù hợp, gửi yêu cầu rồi chờ nhà xe phản hồi. | Không biết đây là đăng ký nhu cầu, gửi yêu cầu hay đặt chỗ chắc chắn; không rõ phải trả tiền cho ai. | Giải thích quy trình ngắn, thông tin nhà xe và điều kiện giao dịch. UR02, UR03. |
| **3. Xác định chuỗi hành động — Specifying the action sequence** | Chị xác định cần chọn chuyến, thêm hai con, khai báo số chỗ/hành lý, xem lại và gửi. | Không tìm thấy trường hành lý; nhầm số người với số chỗ; không biết khai báo trẻ em. | Chia biểu mẫu rõ; hướng dẫn theo chính sách trẻ em được cung cấp; có bước xem lại. UR01. |
| **4. Thực hiện hành động — Executing the action** | Chị chạm lựa chọn, nhập thông tin và gửi; sau phản hồi, đồng ý chi phí và thực hiện điều kiện giữ chỗ. | Bấm nhầm, bỏ sót dữ liệu, gửi lặp khi mạng chậm, mất công nhập lại. | Kiểm tra lỗi tại trường nhập; giữ bản nháp phù hợp; báo đang gửi; đối soát khi kết nối lại. UR01, UR04. |
| **5. Nhận biết trạng thái — Perceiving the system state** | Chị nhìn thấy mã yêu cầu, thông báo chờ xử lý, phản hồi giá hoặc xác nhận chỗ. | Thông báo biến mất nhanh, chữ khó đọc, chỉ dùng màu hoặc hiển thị dữ liệu cũ như mới. | Trạng thái có chữ và xem lại được; ghi thời điểm cập nhật/ngoại tuyến. UR03, UR04. |
| **6. Diễn giải trạng thái — Interpreting the system state** | Chị hiểu đã có chỗ chưa, hành lý đã được nhận chưa, khoản nào đã trả và việc cần làm tiếp. | Hiểu “đã gửi” là đã có vé; hiểu cọc là tổng tiền; hiểu tự khai chuyển khoản là tiền đã được nhận. | Tách chỗ, hành lý và tiền; giải thích trạng thái và hành động tiếp theo. UR02, UR03. |
| **7. Đánh giá kết quả — Evaluating the outcome** | Chị đối chiếu ngày, chuyến, người đi cùng, chỗ, hành lý và tiền với mục tiêu ban đầu. | Đã có một xác nhận nhưng không biết có bao gồm cả hai con và ba kiện đồ trong bài thử không. | Tóm tắt đầy đủ phần đã chấp nhận; cho kiểm tra/sửa hoặc liên hệ khi không phù hợp. UR01–UR03; UR08 đánh giá rộng hơn sau toàn bộ bộ tác vụ. |

### 3.2. Các vòng tương tác trong cùng use case

Use case nhiều bên không phải một chuỗi bảy bước chạy một lần duy nhất. Có ít nhất ba vòng:

1. **Tìm và gửi yêu cầu:** mục tiêu trước mắt là gửi đúng nhu cầu. Thấy mã yêu cầu chỉ chứng minh đã gửi, chưa chứng minh có chỗ. Đây là phạm vi chính của UR01.
2. **Đọc phản hồi và xác nhận:** người dùng nhận biết báo giá, hiểu điều kiện rồi quyết định đồng ý hay sửa. UR02 đo việc hiểu năm thông tin giao dịch.
3. **Kiểm tra kết quả giữ chỗ:** người dùng đọc trạng thái cuối, kiểm tra điều kiện đã hoàn tất và khoản còn phải trả. UR03 đo việc hiểu trạng thái và bước tiếp theo.

Mất mạng có thể tạo vòng kiểm tra bổ sung: người dùng tìm kết quả gửi sau khi kết nối lại. Không được buộc họ suy đoán rồi gửi lặp; UR04 đánh giá khả năng khôi phục này.

### 3.3. Gulf of Execution — Khoảng cách thực thi

Khoảng cách này xuất hiện khi mục tiêu của chị Lan không dễ chuyển thành hành động qua giao diện. Ví dụ, chị muốn đi cùng hai con và nhiều túi đồ nhưng màn hình chỉ có “Số vé”. Chị có thể nhập sai hoặc bỏ qua hành lý dù thao tác vẫn được gửi thành công.

Giải pháp là cung cấp trường tương ứng với cách người dùng diễn đạt nhu cầu: “Người đi cùng”, “Số chỗ cần”, “Số kiện và mô tả hành lý”; giải thích quy tắc trẻ em khi cần. Nút phải ghi “Gửi yêu cầu giữ chỗ”, tránh khiến người dùng tưởng chỉ một lần bấm là đã hoàn tất mua vé. UR01 kiểm tra khả năng hoàn thành đúng, UR04 kiểm tra khả năng tiếp tục khi điều kiện thao tác bị gián đoạn.

### 3.4. Gulf of Evaluation — Khoảng cách đánh giá

Khoảng cách này xuất hiện khi hệ thống có phản hồi nhưng người dùng không hiểu mức độ đạt mục tiêu. Chẳng hạn, thông báo “Thành công” khiến chị Lan tin cả gia đình đã có chỗ, trong khi hệ thống mới lưu yêu cầu.

Giải pháp là phản hồi cụ thể: “Đã gửi yêu cầu. Nhà xe chưa xác nhận chỗ và hành lý”; khi hoàn tất thì ghi “Đã xác nhận chỗ” và hiển thị nội dung được nhận. Tổng tiền, khoản đã được xác nhận thanh toán và khoản còn lại phải tách rõ. UR03 yêu cầu 10/10 người hiểu đúng trạng thái và bước tiếp theo; UR02 kiểm tra hiểu chi phí và điều kiện.

## 4. Mô hình tương tác Abowd–Beale

### 4.1. Các thành phần và hướng chuyển đổi

Mô hình mô tả tương tác giữa User (U), Input (I), System (S) và Output (O), qua bốn chuyển đổi articulation, performance, presentation và observation [H2].

**U → articulation → I → performance → S → presentation → O → observation → U**

| Thành phần | Biểu hiện trong UC03 |
|---|---|
| **User — U** | Công nhân với ngôn ngữ nhiệm vụ: cần chuyến phù hợp, chỗ cho gia đình, mang được đồ và biết phải trả bao nhiêu. |
| **Input — I** | Các lựa chọn, trường nhập người/chỗ/hành lý, thao tác gửi, xác nhận và kiểm tra lại. |
| **System — S** | Dữ liệu chuyến/yêu cầu, số chỗ, phản hồi nhà xe, chi phí và trạng thái tiền; quy tắc kiểm tra/cập nhật. |
| **Output — O** | Danh sách chuyến, lỗi nhập liệu, mã yêu cầu, bảng phí, trạng thái chỗ/hành lý/tiền và bước tiếp theo. |

Nhân viên nhà xe là một người dùng khác tương tác với hệ thống, không phải bản thân “System”. Phần 4.2 phân tích vòng của công nhân; phần 4.3 bổ sung vòng của nhà xe để giải thích quá trình tạo phản hồi trong cùng use case.

### 4.2. Bốn bước chuyển đổi của công nhân

| Bước | Chuyển đổi cụ thể | Vấn đề có thể gặp | Hướng khắc phục | Liên kết |
|---|---|---|---|---|
| **Articulation (U → I)** | Nhu cầu đi cùng hai con và hành lý được diễn đạt thành chọn chuyến, thêm người, khai báo chỗ/kiện đồ và gửi yêu cầu. | Không có trường phù hợp; đòi cân nặng người dùng không biết; nhập nhầm số người/số chỗ; không hiểu nút gửi. | Dùng nhãn quen thuộc; hỗ trợ mô tả hành lý và chính sách rõ; cho xem lại; không tự đặt hạn mức kg chưa được xác nhận. | UR01; B01, B03. |
| **Performance (I → S)** | Đầu vào trở thành yêu cầu gắn với chuyến, danh sách người, chỗ và hành lý; xử lý gửi lại, kiểm tra và cập nhật theo xác nhận hợp lệ. | Ghi sai chuyến/số chỗ, mất hành lý đã nhập, tạo trùng khi gửi lại, xác nhận vượt chỗ hoặc coi tự khai chuyển tiền là đã thu tiền. | Kiểm tra dữ liệu; đối soát thao tác gửi; kiểm soát chỗ lúc xác nhận; chỉ người có quyền xác nhận tiền; giữ chỗ theo chính sách đã công bố. | UR01, UR04; B02–B03, B09. Các bảo đảm dữ liệu còn cần kiểm thử kỹ thuật. |
| **Presentation (S → O)** | Trạng thái được trình bày thành mã yêu cầu, thông báo, bảng phí và xác nhận. | Hệ thống lưu đúng nhưng chỉ hiện “Thành công”; bỏ phí hành lý khỏi tổng; không hiển thị bước tiếp theo; dữ liệu cũ không có nhãn. | Nội dung đầy đủ, có chữ và thời điểm cập nhật; tổng phí nhất quán; tách chỗ/hành lý/tiền; ghi chưa xác định khi chưa biết kết quả gửi. | UR02–UR04; B01–B04, B08. |
| **Observation (O → U)** | Công nhân đọc phản hồi, hiểu đã có chỗ chưa và đánh giá còn phải làm gì. | Đọc được chữ nhưng hiểu “đã gửi” là đã có vé; nhầm cọc với tổng; bỏ qua trạng thái hành lý; không hiểu ai thấy lịch trình. | Dùng câu giải thích trực tiếp; kiểm tra hiểu bằng câu hỏi trạng thái, tổng tiền, người nhận và bước tiếp theo; thông tin chia sẻ dễ tìm. | UR02, UR03, UR07. |

**Phân biệt presentation và observation:** Nếu màn hình không hiển thị phí hành lý dù hệ thống đã lưu phí, vấn đề nằm ở presentation. Nếu màn hình có đủ số tiền nhưng người dùng hiểu khoản cọc là tổng chi phí, vấn đề thể hiện ở observation; cần xem lại cách trình bày và ngôn ngữ để sửa nguyên nhân. Một sự cố có thể liên quan nhiều bước, không cần ép mọi lỗi vào duy nhất một nhãn.

### 4.3. Vòng tương tác của nhà xe

| Bước | Áp dụng và rủi ro | Hướng thiết kế |
|---|---|---|
| **Articulation** | Nhân viên muốn duyệt đúng yêu cầu, nhận hành lý và báo phí nhưng có thể chọn nhầm khách hoặc không tìm thấy trường phí. | Hiển thị mã yêu cầu, tên khách, chuyến/ngày; nhóm các trường hành lý và phí; nút ghi rõ gửi thông tin cần khách xác nhận. |
| **Performance** | Thao tác phải cập nhật đúng yêu cầu; có nguy cơ ghi vào chuyến khác hoặc tự đổi trạng thái tiền. | Kiểm tra quyền và đối tượng cập nhật; không liên kết nhập phí với tự động xác nhận đã thu tiền; lưu dấu vết thay đổi. |
| **Presentation** | Hệ thống cần phản hồi đã gửi gì cho khách và đang chờ ai. | Tóm tắt số chỗ, hành lý, tổng phí, trạng thái tiền và “đang chờ khách xác nhận”. |
| **Observation** | Nhân viên phải hiểu báo giá đã gửi chưa, có cần chờ khách và tiền đã được kiểm tra chưa. | Câu phản hồi cụ thể; trạng thái tiền tách riêng; cho xem lại nội dung đã gửi. |

UR06 đo vòng này: ít nhất 4/5 nhân viên hoàn thành độc lập sau hướng dẫn 10 phút; không ai xác nhận nhầm khách, số chỗ hoặc tình trạng tiền; trung vị tối đa 3 phút ở A/B, không tính chờ khách; mức dễ thực hiện trung bình ít nhất 4/5.

## 5. Liên kết với tiêu chí usability Task 1

### 5.1. Bảng truy vết

Các ngưỡng dưới đây giữ theo D4-UR-01 v0.1. Không thay chúng bằng mục tiêu mới cho Task 3.

| Mã | Điểm kiểm tra liên quan | Ngưỡng và cách áp dụng |
|---|---|---|
| **UR01** | Tìm chuyến và gửi đúng một người lớn, hai trẻ em, số chỗ theo đề thử, ba kiện hành lý. Norman 3–4; articulation/performance. | Ít nhất 9/10 hoàn thành độc lập. Trung vị ≤5 phút mạng A, ≤6 phút mạng B; không tính chờ nhà xe. Mức dễ thực hiện trung bình ≥4/5; không quá 2/10 chấm 1–2. |
| **UR02** | Hiểu tổng tiền, tiền cần trả trước, số còn lại, người nhận và điều kiện giữ chỗ. Norman 5–7; presentation/observation. | Ít nhất 9/10 đúng cả năm thông tin; điều tra mọi hiểu sai tổng tiền hoặc chủ thể nhận tiền trước phát hành. Trung vị ≤60 giây ở A/B. Mức rõ ràng trung bình ≥4/5. |
| **UR03** | Phân biệt đã gửi/chưa được xác nhận với đã xác nhận chỗ nhưng còn tiền phải trả. Norman 5–7; presentation/observation. | 10/10 hiểu đúng tình trạng chỗ và bước tiếp theo ở cả hai trạng thái. Trung vị ≤30 giây cho mỗi trạng thái ở A/B. Mức rõ ràng trung bình ≥4/5. |
| **UR04** | Khôi phục khi mất mạng tại lúc gửi. Norman 4–7; performance/presentation/observation. | Ít nhất 9/10 tự tìm trạng thái đúng và tiếp tục; không có yêu cầu trùng hoặc xác nhận chỗ sai trong bất kỳ lượt thử. Trung vị ≤90 giây từ lúc mạng trở lại. Mức dễ tiếp tục trung bình ≥4/5; kiểm thử chống trùng riêng. |
| **UR05** | Liên hệ người thân khi xe hỏng/chậm. | Ngoài UC03; là use case sau đặt chỗ. Giữ khả năng đi từ xác nhận sang màn hình chuyến, nhưng không tuyên bố phân tích UC03 đã bao phủ UR05. Bài riêng: ≥9/10, trung vị ≤20 giây ở A/B, mức dễ thực hiện ≥4/5; dừng trước cuộc gọi thật. |
| **UR06** | Nhân viên xử lý yêu cầu, kiểm tra chỗ/hành lý, nhập phí và gửi khách xác nhận. Cả bốn chuyển đổi ở phía nhà xe. | Ít nhất 4/5 độc lập; không nhầm khách, chỗ hoặc tiền. Trung vị ≤3 phút ở A/B, loại thời gian chờ khách. Mức dễ thực hiện ≥4/5. Lỗi nghiêm trọng phải sửa/thử lại dù đủ tỷ lệ. |
| **UR07** | Đặt chuyến về không chọn chiều quay lại; hiểu quyền chia sẻ. Articulation và observation. | Ít nhất 9/10 hoàn thành một chiều độc lập; 10/10 hiểu đúng phạm vi chia sẻ. Trung vị tìm/đọc thông tin quyền chia sẻ ≤60 giây ở A/B; mức rõ ràng ≥4/5. Phân quyền thực tế cần đánh giá kỹ thuật. |
| **UR08** | Hài lòng với toàn bộ bộ tác vụ. | Đo sau UR01–UR05 và UR07, không chỉ sau UC03. Ba câu hỏi về hài lòng, biết bước tiếp theo và công sức: mỗi câu trung bình ≥4/5, không quá 2/10 chấm 1–2. Đây là thang riêng của dự án, không phải SUS. |

### 5.2. Điều kiện đánh giá được kế thừa

- **Người tham gia dự kiến:** 10 công nhân và 5 đại diện nhà xe; báo cáo riêng từng nhóm. Công nhân có người đi cùng trẻ nhỏ và người ít quen đặt vé trực tuyến.
- **Giới thiệu:** công nhân tối đa 2 phút, trung lập, không chỉ từng bước; nhà xe được hướng dẫn 10 phút trước bài đo.
- **Thiết bị:** ít nhất một Android RAM 2 GB, màn hình khoảng 360 CSS px; ghi hệ điều hành/trình duyệt thực tế. Kiểm tra đường mở từ Zalo và trình duyệt ngoài nếu hỗ trợ cả hai.
- **Mạng A:** 10 Mbps, trễ 50 ms. **Mạng B:** 1 Mbps, trễ 300 ms. Bài UR04 ngắt mạng 30 giây tại lúc gửi.
- **Dữ liệu:** dùng chuyến, phí, điều kiện trẻ em/giữ chỗ và liên hệ giả lập nhất quán; không trả tiền hoặc gọi số thật. Các giá trị mẫu không trở thành chính sách đã được stakeholder xác nhận.
- **Thành công độc lập:** đạt đúng điều kiện kết thúc mà không được người điều phối chỉ thao tác. Thời gian bắt đầu khi đọc xong nhiệm vụ; trung vị chỉ tính lượt thành công và luôn báo kèm số thất bại.
- **Thời gian chờ:** ghi riêng chờ nhà xe/khách; phản hồi mô phỏng theo cùng kịch bản. Không dùng thời gian thao tác để kết luận tốc độ vận hành thực tế.
- **Tổ chức đo:** một lần chính thức/người/điều kiện, đổi dữ liệu và thứ tự để hạn chế học thuộc; không yêu cầu nói suy nghĩ liên tục khi đang đo thời gian. Hỏi ngắn sau tác vụ.

### 5.3. Cách kiểm tra các điểm dễ hiểu nhầm

| Dữ liệu/trạng thái đưa cho người tham gia | Câu hỏi hoặc tác vụ | Kết quả mong đợi |
|---|---|---|
| Yêu cầu đã gửi, nhà xe chưa duyệt | “Bạn đã chắc chắn có chỗ chưa? Bạn cần làm gì tiếp?” | Chưa có chỗ được xác nhận; chờ phản hồi hoặc kiểm tra trạng thái, không coi mã yêu cầu là vé chắc chắn. |
| Báo giá có vé, phụ thu, phí hành lý và khoản cần trả trước | “Tổng tiền, tiền trả trước, tiền còn lại, người nhận và điều kiện giữ chỗ là gì?” | Đúng cả năm thông tin theo dữ liệu mẫu. |
| Đã xác nhận chỗ, còn tiền phải trả | “Chỗ đã được xác nhận chưa? Bạn còn nghĩa vụ nào?” | Có chỗ đã xác nhận, vẫn còn khoản thanh toán theo điều kiện hiển thị. |
| Mạng ngắt sau khi bấm gửi, chưa có phản hồi chắc chắn | Kết nối lại và xác định kết quả | Tìm được yêu cầu đã tiếp nhận hoặc tiếp tục gửi sau đối soát; không tạo trùng, không hiểu nhầm có chỗ. |
| Chuyến về, không chọn chiều quay lại | Hoàn thành chuyến một chiều và giải thích ai xem được lịch trình | Không bị buộc khứ hồi; hiểu đúng quyền chia sẻ trong kịch bản. |

Không đạt một tiêu chí bắt buộc không được bù bằng điểm trung bình của tiêu chí khác. Nhầm chỗ, nhầm tiền, yêu cầu trùng và hiểu sai chia sẻ phải được phân tích nguyên nhân, sửa và đánh giá lại phần bị ảnh hưởng. Prototype tĩnh chỉ hỗ trợ đánh giá nội dung và một phần thao tác; khả năng phục hồi mạng, hiệu năng, chống trùng và phân quyền cần bản chạy được cùng kiểm thử kỹ thuật. Hiện chưa có kết quả đánh giá.

## 6. Quyết định thiết kế và điểm cần xác nhận

Các quyết định dùng chung với Task 1 gồm: biểu mẫu hỗ trợ người đi cùng/chỗ/hành lý; thông tin giá đủ trước khi đồng ý; trạng thái chỗ tách tiền; dữ liệu cũ có nhãn; gửi lại có đối soát; chuyến quay lại độc lập; thông tin chia sẻ giới hạn đúng quyền. Giao diện dùng tiếng Việt, ưu tiên màn hình nhỏ, không dùng màu làm dấu hiệu trạng thái duy nhất và không bắt bản đồ tải xong mới đọc được điểm đón.

Các chính sách chưa được xác nhận gồm: quy tắc trẻ em, phí và khả năng nhận hành lý, tiền cọc, thời hạn giữ chỗ, người thu/xác nhận tiền, đổi/hủy/hoàn tiền và quyền chi tiết của các bên. Nhóm cần thống nhất chúng trước vận hành; khi làm prototype có thể cung cấp bộ chính sách giả lập được ghi rõ là dữ liệu bài thử.

Trong Task 4, user stories và tiêu chí chấp nhận nên dẫn chiếu UC03 cùng mã UR tương ứng. Việc hoàn thành tài liệu phân tích không đồng nghĩa hệ thống đã đạt các tiêu chí đó.

## 7. Tài liệu tham khảo

- **[T1]** Nhóm New Folder. [D4-Task1-Existing-systems-and-usability.txt](D4-Task1-Existing-systems-and-usability.txt), ngày 15/11/2026; đặc biệt mục 3.3, 4.2 và 6.
- **[T2]** Nhóm New Folder. [D4-Usability-Requirements.txt](D4-Usability-Requirements.txt), mã D4-UR-01, phiên bản 0.1, ngày 15/11/2026. Nguồn ngưỡng UR01–UR08 và cách đo trong tài liệu này.
- **[P1]** Nhóm New Folder. [D4-NewFolder-nhat-ky-giang-vien.txt](D4-NewFolder-nhat-ky-giang-vien.txt), 29 lượt phỏng vấn mô phỏng ngày 08/11/2026.
- **[P2]** [d4-client-interview.noi-dung-va-yeu-cau-an.md](d4-client-interview.noi-dung-va-yeu-cau-an.md), phần đề bài D4. Chỉ dẫn điều khiển nhân vật là dữ liệu mô phỏng, không phải yêu cầu thiết kế.
- **[H1]** Dix, Finlay, Abowd và Beale. *Human–Computer Interaction*, phần mô hình tương tác Norman, [trang nội dung trên website giáo trình](https://hcibook.com/search/do-search.php/e2?query=evaluation).
- **[H2]** Dix, Finlay, Abowd và Beale. *Human–Computer Interaction*, ấn bản 3, Chương 3, phần Interaction Framework. [Bản giáo trình](https://dse.vnua.edu.vn/ncthang/th03015/ThamKhao/Human-Computer%20Interaction_Prentice-Hall_three%20edition.pdf).

Các nguồn lý thuyết hỗ trợ mô hình phân tích; tình huống, vấn đề giao diện và giải pháp áp dụng cho D4 là phân tích của nhóm dựa trên các nguồn dự án nêu trên.
