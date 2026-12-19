# Kết quả kiểm tra cấu trúc cơ sở dữ liệu

Ngày kiểm tra: 18/12/2026. DDL chạy trên **PostgreSQL 18.0** đã có sẵn trong môi trường. Tạo cluster tạm độc lập, chỉ nghe trên localhost ở cổng riêng; không sử dụng dữ liệu hoặc dịch vụ PostgreSQL có sẵn. Cluster tạm đã được dừng sau kiểm tra.

## Đã thực hiện

- Tạo thành công 33 bảng, 88 FK đơn, 18 FK ghép, các index/CHECK/UNIQUE, hai trigger sức chứa và view `v_booking_money` từ [schema.postgresql.sql](schema.postgresql.sql).
- Chạy [validate_schema.sql](validate_schema.sql) với dữ liệu giả lập. Toàn bộ fixture được ROLLBACK sau kiểm tra.

| Ca kiểm tra | Kết quả |
|---|---|
| Xác nhận thêm chỗ khi capacity đã đầy | Bị trigger từ chối |
| Con trỏ báo giá hiện hành thuộc đơn khác | Bị FK ghép từ chối |
| Giá báo giá âm | Bị CHECK từ chối |
| Tạo đề nghị đổi/hủy mở thứ hai cho cùng đơn | Bị partial UNIQUE từ chối |
| Ghi nhận tiền với cùng tham chiếu đã xác nhận | Bị UNIQUE từ chối |
| View tiền: phải trả 100.000, thực phân bổ 80.000 | Trả còn phải trả 20.000, tiền thừa 0 |
| Phân bổ ban đầu cùng receipt lần thứ hai | Bị partial UNIQUE từ chối |
| Kích hoạt lại allocation đã giải phóng | Bị trigger từ chối |
| Phân bổ chỗ được giải phóng cho đơn khác | Thành công |
| Ghi lại cùng actor/type/client_key | Bị UNIQUE từ chối |

## Giới hạn của kết quả

Các kiểm tra trên là kiểm tra schema với một phiên SQL và dữ liệu giả, không phải kiểm thử backend hoặc tải thật. Chưa chạy thử hai kết nối tranh chỗ đồng thời, chưa kiểm thử giảm capacity dưới số chỗ ở một chuyến nhiều chỗ, chưa triển khai/kiểm thử phân quyền API, giao dịch chuyển/hoàn tiền, tính bất biến snapshot và tất cả ràng buộc tổng hợp.

DDL không tự thực thi toàn bộ nghiệp vụ. Phần bắt buộc bổ sung được liệt kê trong mục 8 của [thiết kế](DATABASE_DESIGN.md). Không dùng kết quả này để tuyên bố hệ thống đã chống được mọi kiểu ghi sai khi có quyền ghi trực tiếp vào database.
