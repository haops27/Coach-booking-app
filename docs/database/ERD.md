# ERD — Cơ sở dữ liệu ứng dụng đặt vé xe khách

[Thiết kế chi tiết](DATABASE_DESIGN.md) · [Từ điển dữ liệu](DATA_DICTIONARY.md) · [DDL PostgreSQL](schema.postgresql.sql) · [DBML](schema.dbml) · [Mermaid đầy đủ](erd-full.mmd) · [Trang xem](index.html)

Bản tổng quan lược bớt các bảng hỗ trợ. Các góc nhìn chi tiết cùng nhau bao phủ 33 bảng; mỗi hộp chỉ hiện thuộc tính tiêu biểu. FK audit/người thao tác, FK con trỏ phiên bản và quan hệ tự tham chiếu được liệt kê đầy đủ trong mô hình nguồn/từ điển, không vẽ lặp để giảm rối. Các số 1, 0..1, 0..N ghi số lượng ở đầu quan hệ tương ứng; không dùng đường nối để diễn tả thứ tự thao tác.

## ERD tổng quan nghiệp vụ

[PNG](erd-overview.png) · [SVG](erd-overview.svg)

![ERD tổng quan nghiệp vụ](erd-overview.png)

## Tài khoản, quyền, kế hoạch và nhóm

[PNG](erd-identity-planning.png) · [SVG](erd-identity-planning.svg)

![Tài khoản, quyền, kế hoạch và nhóm](erd-identity-planning.png)

## Tuyến, chuyến và chính sách

[PNG](erd-travel.png) · [SVG](erd-travel.svg)

![Tuyến, chuyến và chính sách](erd-travel.png)

## Yêu cầu, hành lý và xác nhận chỗ

[PNG](erd-booking.png) · [SVG](erd-booking.svg)

![Yêu cầu, hành lý và xác nhận chỗ](erd-booking.png)

## Phiên bản báo giá và đổi/hủy

[PNG](erd-quote-change.png) · [SVG](erd-quote-change.svg)

![Phiên bản báo giá và đổi/hủy](erd-quote-change.png)

## Ghi nhận tiền, chuyển đơn và hoàn tiền

[PNG](erd-money.png) · [SVG](erd-money.svg)

![Ghi nhận tiền, chuyển đơn và hoàn tiền](erd-money.png)

## Đối soát thao tác và lịch sử

[PNG](erd-operations.png) · [SVG](erd-operations.svg)

![Đối soát thao tác và lịch sử](erd-operations.png)
