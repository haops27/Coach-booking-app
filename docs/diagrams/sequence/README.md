# Sequence diagrams — Các luồng ứng dụng Android đặt vé xe khách

Bộ 17 sơ đồ bao phủ 26 use case trong [đặc tả](../../USE_CASE_SPECIFICATION.md), dựa trên [PRD](../../PRD.md). Mỗi sơ đồ có ảnh PNG, bản vector SVG và mã PlantUML chỉnh sửa được. Đây là thiết kế logic đề xuất, chưa phải API hoặc kiến trúc đã triển khai.

## Cách đọc và phạm vi

- Đọc tương tác từ trên xuống; đường đứng là lifeline. Mũi tên nét đứt là phản hồi; mũi tên quay lại chính lifeline là xử lý nội bộ.
- `alt` thể hiện các nhánh loại trừ nhau; `opt` chỉ chạy khi điều kiện đúng; `critical` đánh dấu đoạn phải xử lý nhất quán. Tính nguyên tử, chống trùng và rollback phải được hiện thực ở dịch vụ/cơ sở dữ liệu, không tự có chỉ vì ký hiệu UML.
- Ứng dụng Android khách và Android nhà xe là hai giao diện theo vai trò của cùng sản phẩm; không bắt buộc hai APK. Dịch vụ nghiệp vụ và cơ sở dữ liệu là các thành phần logic, chưa chốt framework/backend.
- Mỗi thao tác ghi dùng mã thao tác duy nhất theo chủ sở hữu và payload. Mọi đường ghi phải kiểm tra quyền, dữ liệu, phiên bản, chống lặp và lưu lịch sử; sơ đồ giản lược một số phản hồi kỹ thuật lặp lại.
- Phiên hết hạn: đăng nhập lại, kiểm tra quyền/trạng thái rồi người dùng chủ động tiếp tục. Sai quyền: từ chối phía máy chủ; không có dữ liệu trả về ngoài phạm vi. Lỗi trước commit không để trạng thái một phần; mất phản hồi sau gửi phải đối soát theo SD08.
- SD08 mô tả phục hồi dùng chung cho thao tác ghi ở các sơ đồ khác. Không tự gửi lại tiền hoặc hoàn tiền bên ngoài chỉ vì timeout.
- Khách tải cập nhật khi mở/làm mới; không thêm push, cổng thanh toán thật, giữ chỗ tạm, chọn ghế hay GPS ngoài MVP. Người dùng có thể hủy thao tác trước gửi mà không phát sinh thay đổi máy chủ.
- Một số điều kiện/ngoại lệ được ghi bằng note để tránh sơ đồ quá lớn. Chi tiết chuẩn tắc vẫn nằm trong đặc tả use case; không tuyên bố đã vẽ riêng mọi tổ hợp lỗi.

## Danh mục

| Sơ đồ | Use case | Tệp |
|---|---|---|
| SD01 — Đăng ký tài khoản | U01 | [PNG](sd01.png) · [SVG](sd01.svg) · [PlantUML](sd01.puml) |
| SD02 — Đăng nhập và kiểm tra quyền | C01 | [PNG](sd02.png) · [SVG](sd02.svg) · [PlantUML](sd02.puml) |
| SD03 — Đăng xuất khi có dữ liệu đang xử lý | C02 | [PNG](sd03.png) · [SVG](sd03.svg) · [PlantUML](sd03.puml) |
| SD04 — Xem và sửa hồ sơ | U02 | [PNG](sd04.png) · [SVG](sd04.svg) · [PlantUML](sd04.puml) |
| SD05 — Lập, sửa và xóa kế hoạch dự kiến | U03 | [PNG](sd05.png) · [SVG](sd05.svg) · [PlantUML](sd05.puml) |
| SD06 — Tạo, tham gia và quản lý nhóm | U04, U05, U06 | [PNG](sd06.png) · [SVG](sd06.svg) · [PlantUML](sd06.puml) |
| SD07 — Tìm và xem chi tiết chuyến | U07 | [PNG](sd07.png) · [SVG](sd07.svg) · [PlantUML](sd07.puml) |
| SD08 — Gửi yêu cầu đặt chỗ và phục hồi mất mạng | U08, U09; EX02, EX03, EX07 | [PNG](sd08.png) · [SVG](sd08.svg) · [PlantUML](sd08.puml) |
| SD09 — Duyệt nhu cầu, báo giá và khách đồng ý | N02, N03, N04, U10 | [PNG](sd09.png) · [SVG](sd09.svg) · [PlantUML](sd09.puml) |
| SD10 — Khai báo chuyển tiền và xác nhận thực nhận | U11, N05 | [PNG](sd10.png) · [SVG](sd10.svg) · [PlantUML](sd10.puml) |
| SD11 — Xác nhận chỗ và chống vượt sức chứa | N06, N07 | [PNG](sd11.png) · [SVG](sd11.svg) · [PlantUML](sd11.puml) |
| SD12 — Cập nhật chuyến và khách tra cứu vé | N08, U12 | [PNG](sd12.png) · [SVG](sd12.svg) · [PlantUML](sd12.puml) |
| SD13 — Khách đề nghị hủy và nhà xe xử lý | U13, N09 | [PNG](sd13.png) · [SVG](sd13.svg) · [PlantUML](sd13.puml) |
| SD14 — Đổi chuyến và giữ chỗ cũ tới khi chốt | U13, N09; N03, N04, U10, N07 | [PNG](sd14.png) · [SVG](sd14.svg) · [PlantUML](sd14.puml) |
| SD15 — Ghi nhận hoàn tiền thủ công | N10 | [PNG](sd15.png) · [SVG](sd15.svg) · [PlantUML](sd15.puml) |
| SD16 — Quản lý chuyến và hủy chuyến từ nhà xe | N01 | [PNG](sd16.png) · [SVG](sd16.svg) · [PlantUML](sd16.puml) |
| SD17 — Liên hệ và chia sẻ chuyến qua Android | U14 | [PNG](sd17.png) · [SVG](sd17.svg) · [PlantUML](sd17.puml) |

## Các sơ đồ

### SD01 — Đăng ký tài khoản

![Đăng ký tài khoản](sd01.png)

### SD02 — Đăng nhập và kiểm tra quyền

![Đăng nhập và kiểm tra quyền](sd02.png)

### SD03 — Đăng xuất khi có dữ liệu đang xử lý

![Đăng xuất khi có dữ liệu đang xử lý](sd03.png)

### SD04 — Xem và sửa hồ sơ

![Xem và sửa hồ sơ](sd04.png)

### SD05 — Lập, sửa và xóa kế hoạch dự kiến

![Lập, sửa và xóa kế hoạch dự kiến](sd05.png)

### SD06 — Tạo, tham gia và quản lý nhóm

![Tạo, tham gia và quản lý nhóm](sd06.png)

### SD07 — Tìm và xem chi tiết chuyến

![Tìm và xem chi tiết chuyến](sd07.png)

### SD08 — Gửi yêu cầu đặt chỗ và phục hồi mất mạng

![Gửi yêu cầu đặt chỗ và phục hồi mất mạng](sd08.png)

### SD09 — Duyệt nhu cầu, báo giá và khách đồng ý

![Duyệt nhu cầu, báo giá và khách đồng ý](sd09.png)

### SD10 — Khai báo chuyển tiền và xác nhận thực nhận

![Khai báo chuyển tiền và xác nhận thực nhận](sd10.png)

### SD11 — Xác nhận chỗ và chống vượt sức chứa

![Xác nhận chỗ và chống vượt sức chứa](sd11.png)

### SD12 — Cập nhật chuyến và khách tra cứu vé

![Cập nhật chuyến và khách tra cứu vé](sd12.png)

### SD13 — Khách đề nghị hủy và nhà xe xử lý

![Khách đề nghị hủy và nhà xe xử lý](sd13.png)

### SD14 — Đổi chuyến và giữ chỗ cũ tới khi chốt

![Đổi chuyến và giữ chỗ cũ tới khi chốt](sd14.png)

### SD15 — Ghi nhận hoàn tiền thủ công

![Ghi nhận hoàn tiền thủ công](sd15.png)

### SD16 — Quản lý chuyến và hủy chuyến từ nhà xe

![Quản lý chuyến và hủy chuyến từ nhà xe](sd16.png)

### SD17 — Liên hệ và chia sẻ chuyến qua Android

![Liên hệ và chia sẻ chuyến qua Android](sd17.png)

## Chỉnh sửa và dựng lại

`build_sequences.py` dùng một mô hình sự kiện để xuất đồng thời PNG, SVG và PlantUML. Chạy bằng Python có Pillow và font Arial trên Windows. PlantUML có thể dựng bố cục khác nhưng cùng thông điệp và nhánh. Không cần tải dữ liệu dự án lên dịch vụ dựng ảnh bên ngoài.
