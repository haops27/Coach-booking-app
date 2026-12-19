# Use case diagram — MVP

![Use case diagram](use-case-mvp.png)

- [Ảnh vector SVG](use-case-mvp.svg): phóng to hoặc chèn vào báo cáo.
- [Nguồn PlantUML](use-case-mvp.puml): chỉnh sửa hoặc dựng lại bằng công cụ hỗ trợ PlantUML.
- [PRD](../PRD.md): cơ sở phạm vi và tiêu chí chấp nhận.
- [Đặc tả chi tiết 26 use case](../USE_CASE_SPECIFICATION.md): tiền/hậu điều kiện, luồng chính, luồng thay thế và ngoại lệ của Người dùng và Nhà xe.
- [Bộ 17 sequence diagram](sequence/README.md): tương tác cho các luồng của ứng dụng, kèm PNG, SVG và PlantUML.
- [Trang xem sequence diagram](sequence/index.html): mở từng sơ đồ bằng mục lục bên trái.
- [Thiết kế cơ sở dữ liệu](../database/DATABASE_DESIGN.md) và [trang xem ERD](../database/index.html): mô hình 33 bảng, khóa, quan hệ và ràng buộc nghiệp vụ.
- [Thiết kế lớp Android](../class-diagrams/CLASS_DESIGN.md) và [trang xem class diagram](../class-diagrams/index.html): kiến trúc, model, repository, offline và ranh giới backend.

Sơ đồ tổng quan có đúng hai actor: **Người dùng** (khách đặt vé) và **Nhà xe** (chủ xe/nhân viên được phân quyền). Các ellipse nhóm thao tác gần nhau để giữ sơ đồ dễ đọc; khi đặc tả chi tiết có thể tách đăng ký, sửa hồ sơ, tạo nhóm, tham gia nhóm, đổi và hủy thành các use case riêng.

Đường liền biểu thị actor tham gia use case, không phải thứ tự xử lý. Mũi tên nét đứt `«include»` đi từ use case chính tới hành vi bắt buộc được bao gồm:

1. **Gửi yêu cầu đặt chỗ** bao gồm khai báo người đi cùng (nếu không có thì để trống), số chỗ và hành lý (có thể bằng 0).
2. **Xác nhận chỗ** bao gồm kiểm tra sức chứa và điều kiện xác nhận: khách đồng ý báo giá hiện hành, hành lý được chấp nhận và điều kiện thanh toán của chuyến đã đạt.

Đăng nhập là điều kiện trước của nghiệp vụ riêng tư, không phải bước `include` lặp lại ở mọi thao tác. Tìm và xem chuyến công bố không bắt buộc đăng nhập. Nhà xe được cấp tài khoản, không tự đăng ký nâng quyền.

“Xem và phản hồi báo giá” bao gồm xem, đồng ý hoặc yêu cầu điều chỉnh. “Quản lý chuyến” bao gồm tạo/sửa, đóng bán và hủy chuyến theo quyền; hủy chuyến không tự đánh dấu hoàn tiền. Khách có thể theo dõi kết quả hoàn tiền trong chi tiết yêu cầu.

Hai chiều được đặt bằng cùng use case **Gửi yêu cầu đặt chỗ**, với hai yêu cầu độc lập; không cần một use case khứ hồi bắt buộc. Thanh toán thực tế diễn ra ngoài phạm vi demo; ứng dụng hỗ trợ tự khai và xác nhận thủ công. Liên hệ mở trình quay số, chia sẻ mở bảng chia sẻ Android, không gọi/gửi tự động.

Không nối **Gửi yêu cầu** với **Xác nhận chỗ** bằng `include`: đó là các mục tiêu riêng của hai actor, diễn ra ở các thời điểm khác nhau. Tương tự, ghi nhận hoàn tiền là tác vụ riêng khi phát sinh, không phải bước luôn xảy ra khi xử lý đổi/hủy.

Chống trùng đơn, phân quyền, lưu nháp và khôi phục mạng là các yêu cầu xuyên suốt trong PRD; không biểu diễn thành actor hoặc mục tiêu sử dụng độc lập. Các chức năng P1 như báo cáo công đoàn, thông báo đẩy và sơ đồ chọn ghế không nằm trong sơ đồ.

PNG và SVG được dựng bằng `render_use_case.py` (Python + Pillow, font Arial trên Windows). Nguồn PlantUML thể hiện cùng các actor, use case và quan hệ; bố cục tự động của PlantUML có thể khác ảnh đã dựng.
