# Từ điển dữ liệu

Sinh từ `build_database.py`. SQL là nguồn chuẩn cho CHECK/UNIQUE/index/trigger; [thiết kế](DATABASE_DESIGN.md) quy định kiểm tra bổ sung ở dịch vụ.

Tổng cộng **33 bảng**; mọi bảng có `id UUID PK` và `created_at TIMESTAMPTZ`. Không có bảng token/mật khẩu vì chọn dịch vụ xác thực tách biệt.

## users

Hồ sơ tài khoản; xác thực do dịch vụ Auth quản lý

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `auth_subject` | text | Không |  NOT NULL | Định danh duy nhất của tài khoản trong Auth |
| `email_normalized` | text | Không |  NOT NULL | Email đã chuẩn hóa lowercase/trim |
| `display_name` | text | Không |  NOT NULL |  |
| `phone` | text | Không |  NOT NULL |  |
| `status` | text | Không |  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','LOCKED','DISABLED')) | Trạng thái: ACTIVE LOCKED DISABLED |
| `row_version` | integer | Không |  NOT NULL DEFAULT 1 CHECK (row_version > 0) | Tăng mỗi lần sửa; kiểm tra optimistic concurrency tại dịch vụ |
| `updated_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Dịch vụ phải cập nhật khi thay đổi |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (auth_subject)`; `UNIQUE (email_normalized)`.
## operators

Nhà xe tham gia

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `name` | text | Không |  NOT NULL |  |
| `contact_phone` | text | Không |  NOT NULL |  |
| `status` | text | Không |  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','SUSPENDED')) | Trạng thái: ACTIVE SUSPENDED |
| `row_version` | integer | Không |  NOT NULL DEFAULT 1 CHECK (row_version > 0) | Tăng mỗi lần sửa; kiểm tra optimistic concurrency tại dịch vụ |
| `updated_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Dịch vụ phải cập nhật khi thay đổi |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |
## operator_staff

Quyền nhân viên trong một nhà xe

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `operator_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới operators |
| `user_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `scope` | text | Không |  NOT NULL CHECK (scope IN ('ALL_TRIPS','ASSIGNED_TRIPS')) |  |
| `can_manage_trips` | boolean | Không |  NOT NULL DEFAULT false |  |
| `can_review` | boolean | Không |  NOT NULL DEFAULT false |  |
| `can_confirm_seats` | boolean | Không |  NOT NULL DEFAULT false |  |
| `can_receive_money` | boolean | Không |  NOT NULL DEFAULT false |  |
| `can_refund` | boolean | Không |  NOT NULL DEFAULT false |  |
| `can_process_changes` | boolean | Không |  NOT NULL DEFAULT false |  |
| `can_update_trip` | boolean | Không |  NOT NULL DEFAULT false |  |
| `status` | text | Không |  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','REVOKED')) | Trạng thái: ACTIVE REVOKED |
| `row_version` | integer | Không |  NOT NULL DEFAULT 1 CHECK (row_version > 0) | Tăng mỗi lần sửa; kiểm tra optimistic concurrency tại dịch vụ |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (operator_id, user_id)`; `UNIQUE (id, operator_id)`.

- FK `operator_id` → `operators.id`.

- FK `user_id` → `users.id`.
## locations

Danh mục địa phương/khu vực; không gắn cứng một hệ phân cấp hành chính

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `code` | text | Không |  NOT NULL |  |
| `name` | text | Không |  NOT NULL |  |
| `parent_id` | uuid | Có | FK  | Khóa ngoại tới locations |
| `status` | text | Không |  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')) | Trạng thái: ACTIVE INACTIVE |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (code)`; `CHECK (parent_id IS NULL OR parent_id <> id)`.

- FK `parent_id` → `locations.id`.
## routes

Tuyến nơi đi–nơi đến; địa chỉ cụ thể thuộc điểm dừng chuyến

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `origin_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới locations |
| `destination_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới locations |
| `name` | text | Không |  NOT NULL |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `CHECK (origin_id <> destination_id)`; `UNIQUE (origin_id, destination_id)`.

- FK `origin_id` → `locations.id`.

- FK `destination_id` → `locations.id`.
## trips

Chuyến xe cụ thể; không có sơ đồ ghế đánh số trong MVP

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `operator_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới operators |
| `route_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới routes |
| `code` | text | Không |  NOT NULL |  |
| `departure_at` | timestamptz | Không |  NOT NULL |  |
| `arrival_estimate_at` | timestamptz | Có |   |  |
| `sellable_capacity` | integer | Không |  NOT NULL CHECK (sellable_capacity > 0) |  |
| `base_fare_vnd` | bigint | Không |  NOT NULL |  |
| `current_policy_id` | uuid | Có | FK  | Khóa ngoại tới trip_policies |
| `status` | text | Không |  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','OPEN','CLOSED','DEPARTED','COMPLETED','CANCELLED')) | Trạng thái: DRAFT OPEN CLOSED DEPARTED COMPLETED CANCELLED |
| `row_version` | integer | Không |  NOT NULL DEFAULT 1 CHECK (row_version > 0) | Tăng mỗi lần sửa; kiểm tra optimistic concurrency tại dịch vụ |
| `updated_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Dịch vụ phải cập nhật khi thay đổi |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (code)`; `UNIQUE (id, operator_id)`; `CHECK (base_fare_vnd >= 0)`; `CHECK (arrival_estimate_at IS NULL OR arrival_estimate_at >= departure_at)`.

- FK `operator_id` → `operators.id`.

- FK `route_id` → `routes.id`.

- FK `current_policy_id` → `trip_policies.id`.
## trip_staff

Phân công nhân viên vào chuyến; cùng nhà xe qua FK ghép

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `operator_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới operators |
| `staff_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới operator_staff |
| `trip_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới trips |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (staff_id, trip_id)`.

- FK `operator_id` → `operators.id`.

- FK `staff_id` → `operator_staff.id`.

- FK `trip_id` → `trips.id`.
## trip_stops

Điểm đón/trả theo thứ tự trên chuyến

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `trip_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới trips |
| `sequence_no` | integer | Không |  NOT NULL CHECK (sequence_no > 0) |  |
| `name` | text | Không |  NOT NULL |  |
| `address_text` | text | Không |  NOT NULL |  |
| `can_pickup` | boolean | Không |  NOT NULL DEFAULT false |  |
| `can_dropoff` | boolean | Không |  NOT NULL DEFAULT false |  |
| `planned_at` | timestamptz | Có |   |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (trip_id, sequence_no)`; `UNIQUE (id, trip_id)`; `CHECK (can_pickup OR can_dropoff)`.

- FK `trip_id` → `trips.id`.
## trip_policies

Phiên bản chính sách bất biến sau công bố

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `trip_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới trips |
| `version_no` | integer | Không |  NOT NULL CHECK (version_no > 0) |  |
| `child_rules` | text | Không |  NOT NULL |  |
| `luggage_rules` | text | Không |  NOT NULL |  |
| `change_cancel_rules` | text | Không |  NOT NULL |  |
| `allow_cash_on_board` | boolean | Không |  NOT NULL |  |
| `allow_bank_transfer` | boolean | Không |  NOT NULL |  |
| `prepay_required` | boolean | Không |  NOT NULL |  |
| `payee_snapshot` | jsonb | Không |  NOT NULL DEFAULT '{}'::jsonb | Chủ thể nhận tiền và thông tin công bố; dữ liệu mẫu trong demo |
| `created_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `published_at` | timestamptz | Có |   |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (trip_id, version_no)`; `UNIQUE (id, trip_id)`; `CHECK (allow_cash_on_board OR allow_bank_transfer)`.

- FK `trip_id` → `trips.id`.

- FK `created_by` → `users.id`.
## travel_plans

Nhu cầu dự kiến, không giữ chỗ

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `owner_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `origin_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới locations |
| `destination_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới locations |
| `expected_date` | date | Có |   | NULL = chưa biết ngày |
| `expected_people` | integer | Có |  CHECK (expected_people > 0) |  |
| `status` | text | Không |  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','DELETED')) | Trạng thái: ACTIVE DELETED |
| `row_version` | integer | Không |  NOT NULL DEFAULT 1 CHECK (row_version > 0) | Tăng mỗi lần sửa; kiểm tra optimistic concurrency tại dịch vụ |
| `updated_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Dịch vụ phải cập nhật khi thay đổi |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `CHECK (origin_id <> destination_id)`.

- FK `owner_id` → `users.id`.

- FK `origin_id` → `locations.id`.

- FK `destination_id` → `locations.id`.
## travel_groups

Nhóm cùng quê; không cấp quyền xem đơn của thành viên

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `owner_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `destination_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới locations |
| `name` | text | Không |  NOT NULL |  |
| `expected_date` | date | Có |   |  |
| `meeting_point` | text | Có |   |  |
| `invite_code_hash` | text | Không |  NOT NULL | Hash mã mời ngẫu nhiên đủ mạnh; không lưu mã dễ đoán |
| `status` | text | Không |  NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','CLOSED')) | Trạng thái: OPEN CLOSED |
| `row_version` | integer | Không |  NOT NULL DEFAULT 1 CHECK (row_version > 0) | Tăng mỗi lần sửa; kiểm tra optimistic concurrency tại dịch vụ |
| `updated_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Dịch vụ phải cập nhật khi thay đổi |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (invite_code_hash)`.

- FK `owner_id` → `users.id`.

- FK `destination_id` → `locations.id`.
## group_members

Quan hệ thành viên nhiều–nhiều

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `group_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới travel_groups |
| `user_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `status` | text | Không |  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','LEFT')) | Trạng thái: ACTIVE LEFT |
| `left_at` | timestamptz | Có |   |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (group_id, user_id)`.

- FK `group_id` → `travel_groups.id`.

- FK `user_id` → `users.id`.
## bookings

Yêu cầu đặt chỗ: danh tính đơn và con trỏ phiên bản hiện hành

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `owner_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `trip_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới trips |
| `group_id` | uuid | Có | FK  | Khóa ngoại tới travel_groups |
| `plan_id` | uuid | Có | FK  | Khóa ngoại tới travel_plans |
| `code` | text | Không |  NOT NULL |  |
| `current_revision_id` | uuid | Có | FK  | Khóa ngoại tới booking_revisions |
| `current_quote_id` | uuid | Có | FK  | Khóa ngoại tới quotes |
| `status` | text | Không |  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','PENDING_REVIEW','NEEDS_EDIT','WAITING_CUSTOMER','WAITING_CONFIRMATION','CONFIRMED','REJECTED','CANCELLED','COMPLETED')) | Trạng thái: DRAFT PENDING_REVIEW NEEDS_EDIT WAITING_CUSTOMER WAITING_CONFIRMATION CONFIRMED REJECTED CANCELLED COMPLETED |
| `row_version` | integer | Không |  NOT NULL DEFAULT 1 CHECK (row_version > 0) | Tăng mỗi lần sửa; kiểm tra optimistic concurrency tại dịch vụ |
| `updated_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Dịch vụ phải cập nhật khi thay đổi |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (code)`; `UNIQUE (id, trip_id)`.

- FK `owner_id` → `users.id`.

- FK `trip_id` → `trips.id`.

- FK `group_id` → `travel_groups.id`.

- FK `plan_id` → `travel_plans.id`.

- FK `current_revision_id` → `booking_revisions.id`.

- FK `current_quote_id` → `quotes.id`.
## booking_revisions

Bản chụp bất biến của yêu cầu gửi; sửa tạo revision mới

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `booking_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới bookings |
| `trip_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới trips |
| `revision_no` | integer | Không |  NOT NULL CHECK (revision_no > 0) |  |
| `policy_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới trip_policies |
| `pickup_stop_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới trip_stops |
| `dropoff_stop_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới trip_stops |
| `contact_name` | text | Không |  NOT NULL |  |
| `contact_phone` | text | Không |  NOT NULL |  |
| `seat_count` | integer | Không |  NOT NULL CHECK (seat_count > 0) |  |
| `stop_snapshot` | jsonb | Không |  NOT NULL | Tên/địa chỉ/giờ đón trả tại lúc gửi |
| `submitted_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `submitted_at` | timestamptz | Không |  NOT NULL |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (booking_id, revision_no)`; `UNIQUE (id, booking_id)`; `UNIQUE (id, booking_id, seat_count)`; `CHECK (pickup_stop_id <> dropoff_stop_id)`.

- FK `booking_id` → `bookings.id`.

- FK `trip_id` → `trips.id`.

- FK `policy_id` → `trip_policies.id`.

- FK `pickup_stop_id` → `trip_stops.id`.

- FK `dropoff_stop_id` → `trip_stops.id`.

- FK `submitted_by` → `users.id`.
## passengers

Người đi cùng trong revision; gồm cả người đặt nếu họ đi

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `revision_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới booking_revisions |
| `sequence_no` | integer | Không |  NOT NULL CHECK (sequence_no > 0) |  |
| `display_name` | text | Không |  NOT NULL |  |
| `age_band` | text | Có |   | Chỉ thu khi chính sách cần; không bắt ngày sinh/giấy tờ |
| `is_booker` | boolean | Không |  NOT NULL DEFAULT false |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (revision_id, sequence_no)`.

- FK `revision_id` → `booking_revisions.id`.
## luggage_items

Nhóm kiện hành lý khách khai; không có dòng nghĩa là không có đồ

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `revision_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới booking_revisions |
| `item_no` | integer | Không |  NOT NULL CHECK (item_no > 0) |  |
| `piece_count` | integer | Không |  NOT NULL CHECK (piece_count > 0) |  |
| `description` | text | Không |  NOT NULL |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (revision_id, item_no)`; `UNIQUE (id, revision_id)`.

- FK `revision_id` → `booking_revisions.id`.
## booking_reviews

Lần xét duyệt bất biến cho đúng revision

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `revision_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới booking_revisions |
| `reviewed_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `review_no` | integer | Không |  NOT NULL CHECK (review_no > 0) |  |
| `decision` | text | Không |  NOT NULL CHECK (decision IN ('ACCEPTED','NEEDS_EDIT','REJECTED')) |  |
| `reason` | text | Có |   |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (revision_id, review_no)`; `UNIQUE (id, revision_id)`.

- FK `revision_id` → `booking_revisions.id`.

- FK `reviewed_by` → `users.id`.
## luggage_decisions

Kết quả từng loại hành lý tại một lần duyệt

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `review_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới booking_reviews |
| `revision_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới booking_revisions |
| `luggage_item_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới luggage_items |
| `accepted_pieces` | integer | Không |  NOT NULL CHECK (accepted_pieces >= 0) |  |
| `decision` | text | Không |  NOT NULL CHECK (decision IN ('ACCEPTED','PARTIAL','REJECTED')) |  |
| `note` | text | Có |   |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (review_id, luggage_item_id)`.

- FK `review_id` → `booking_reviews.id`.

- FK `revision_id` → `booking_revisions.id`.

- FK `luggage_item_id` → `luggage_items.id`.
## quotes

Báo giá có phiên bản; DRAFT có thể còn phí chưa rõ

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `booking_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới bookings |
| `revision_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới booking_revisions |
| `review_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới booking_reviews |
| `version_no` | integer | Không |  NOT NULL CHECK (version_no > 0) |  |
| `total_vnd` | bigint | Có |   |  |
| `prepay_vnd` | bigint | Có |   |  |
| `terms_snapshot` | jsonb | Không |  NOT NULL | Điều kiện tiền, người nhận, đổi/hủy đã công bố cho báo giá này |
| `created_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `status` | text | Không |  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','OFFERED','SUPERSEDED','WITHDRAWN')) | Trạng thái: DRAFT OFFERED SUPERSEDED WITHDRAWN |
| `offered_at` | timestamptz | Có |   |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (booking_id, version_no)`; `UNIQUE (id, booking_id)`; `CHECK (total_vnd IS NULL OR total_vnd >= 0)`; `CHECK (prepay_vnd IS NULL OR prepay_vnd >= 0)`; `CHECK (prepay_vnd IS NULL OR total_vnd IS NULL OR prepay_vnd <= total_vnd)`; `CHECK (status = 'DRAFT' OR (total_vnd IS NOT NULL AND prepay_vnd IS NOT NULL))`.

- FK `booking_id` → `bookings.id`.

- FK `revision_id` → `booking_revisions.id`.

- FK `review_id` → `booking_reviews.id`.

- FK `created_by` → `users.id`.
## quote_lines

Các khoản phí; amount NULL biểu thị chưa xác định, không phải 0

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `quote_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới quotes |
| `line_no` | integer | Không |  NOT NULL CHECK (line_no > 0) |  |
| `kind` | text | Không |  NOT NULL CHECK (kind IN ('FARE','SURCHARGE','LUGGAGE')) |  |
| `description` | text | Không |  NOT NULL |  |
| `amount_vnd` | bigint | Có |   |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (quote_id, line_no)`; `CHECK (amount_vnd IS NULL OR amount_vnd >= 0)`.

- FK `quote_id` → `quotes.id`.
## quote_acceptances

Bằng chứng đồng ý bất biến; báo giá cũ vẫn có thể đã từng được đồng ý

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `quote_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới quotes |
| `accepted_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `accepted_at` | timestamptz | Không |  NOT NULL |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (quote_id)`.

- FK `quote_id` → `quotes.id`.

- FK `accepted_by` → `users.id`.
## seat_allocations

Chỗ đã xác nhận; không có giữ tạm

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `booking_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới bookings |
| `trip_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới trips |
| `revision_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới booking_revisions |
| `quote_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới quotes |
| `seat_count` | integer | Không |  NOT NULL CHECK (seat_count > 0) |  |
| `confirmation_code` | text | Không |  NOT NULL |  |
| `status` | text | Không |  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','RELEASED','CONSUMED')) | Trạng thái: ACTIVE RELEASED CONSUMED |
| `confirmed_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `confirmed_at` | timestamptz | Không |  NOT NULL |  |
| `released_at` | timestamptz | Có |   |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (booking_id)`; `UNIQUE (confirmation_code)`.

- FK `booking_id` → `bookings.id`.

- FK `trip_id` → `trips.id`.

- FK `revision_id` → `booking_revisions.id`.

- FK `quote_id` → `quotes.id`.

- FK `confirmed_by` → `users.id`.
## change_requests

Đề nghị đổi/hủy; một đề nghị đang mở cho mỗi đơn

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `booking_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới bookings |
| `requested_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `kind` | text | Không |  NOT NULL CHECK (kind IN ('CHANGE','CANCEL','OPERATOR_CANCEL')) |  |
| `reason` | text | Không |  NOT NULL |  |
| `accepted_proposal_id` | uuid | Có | FK  | Khóa ngoại tới change_proposals |
| `status` | text | Không |  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','WAITING_CUSTOMER','ACCEPTED','REJECTED','WITHDRAWN')) | Trạng thái: PENDING WAITING_CUSTOMER ACCEPTED REJECTED WITHDRAWN |
| `resolved_by` | uuid | Có | FK  | Khóa ngoại tới users |
| `resolved_at` | timestamptz | Có |   |  |
| `row_version` | integer | Không |  NOT NULL DEFAULT 1 CHECK (row_version > 0) | Tăng mỗi lần sửa; kiểm tra optimistic concurrency tại dịch vụ |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (id, booking_id)`.

- FK `booking_id` → `bookings.id`.

- FK `requested_by` → `users.id`.

- FK `accepted_proposal_id` → `change_proposals.id`.

- FK `resolved_by` → `users.id`.
## change_proposals

Phiên bản phương án đổi/hủy; đồng ý chính xác phương án

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `change_request_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới change_requests |
| `version_no` | integer | Không |  NOT NULL CHECK (version_no > 0) |  |
| `replacement_booking_id` | uuid | Có | FK  | Khóa ngoại tới bookings |
| `replacement_quote_id` | uuid | Có | FK  | Khóa ngoại tới quotes |
| `cancellation_fee_vnd` | bigint | Không |  NOT NULL |  |
| `refund_estimate_vnd` | bigint | Không |  NOT NULL |  |
| `terms` | text | Không |  NOT NULL |  |
| `created_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `accepted_by` | uuid | Có | FK  | Khóa ngoại tới users |
| `accepted_at` | timestamptz | Có |   |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (change_request_id, version_no)`; `UNIQUE (id, change_request_id)`; `CHECK (cancellation_fee_vnd >= 0 AND refund_estimate_vnd >= 0)`; `CHECK ((accepted_by IS NULL) = (accepted_at IS NULL))`; `CHECK ((replacement_booking_id IS NULL) = (replacement_quote_id IS NULL))`.

- FK `change_request_id` → `change_requests.id`.

- FK `replacement_booking_id` → `bookings.id`.

- FK `replacement_quote_id` → `quotes.id`.

- FK `created_by` → `users.id`.

- FK `accepted_by` → `users.id`.
## payment_claims

Khai báo tiền chưa xác minh; không tăng tiền thực nhận

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `booking_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới bookings |
| `claimed_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `claimed_vnd` | bigint | Không |  NOT NULL |  |
| `claimed_paid_at` | timestamptz | Không |  NOT NULL |  |
| `reference_text` | text | Không |  NOT NULL |  |
| `status` | text | Không |  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','NEEDS_REVIEW','MATCHED','REJECTED')) | Trạng thái: PENDING NEEDS_REVIEW MATCHED REJECTED |
| `review_note` | text | Có |   |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `CHECK (claimed_vnd > 0)`.

- FK `booking_id` → `bookings.id`.

- FK `claimed_by` → `users.id`.
## payment_receipts

Khoản thực nhận đã được nhân viên xác minh; sổ bất biến

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `operator_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới operators |
| `original_booking_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới bookings |
| `claim_id` | uuid | Có | FK  | Khóa ngoại tới payment_claims |
| `amount_vnd` | bigint | Không |  NOT NULL |  |
| `method` | text | Không |  NOT NULL CHECK (method IN ('BANK_TRANSFER','CASH')) |  |
| `dedupe_reference` | text | Không |  NOT NULL | Khóa giao dịch chuẩn hóa trong phạm vi nhà xe/phương thức; tiền mặt dùng số biên nhận |
| `received_at` | timestamptz | Không |  NOT NULL |  |
| `confirmed_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `CHECK (amount_vnd > 0)`; `UNIQUE (operator_id, method, dedupe_reference)`; `UNIQUE (claim_id)`.

- FK `operator_id` → `operators.id`.

- FK `original_booking_id` → `bookings.id`.

- FK `claim_id` → `payment_claims.id`.

- FK `confirmed_by` → `users.id`.
## charge_entries

Sổ tăng/giảm nghĩa vụ phải trả của một đơn; không phải tiền đã thu

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `booking_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới bookings |
| `delta_vnd` | bigint | Không |  NOT NULL | Có dấu: khởi tạo giá, điều chỉnh hủy/đổi |
| `kind` | text | Không |  NOT NULL CHECK (kind IN ('INITIAL_QUOTE','QUOTE_ADJUSTMENT','CANCEL_ADJUSTMENT','CHANGE_ADJUSTMENT')) |  |
| `quote_id` | uuid | Có | FK  | Khóa ngoại tới quotes |
| `change_request_id` | uuid | Có | FK  | Khóa ngoại tới change_requests |
| `reason` | text | Không |  NOT NULL |  |
| `created_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

- FK `booking_id` → `bookings.id`.

- FK `quote_id` → `quotes.id`.

- FK `change_request_id` → `change_requests.id`.

- FK `created_by` → `users.id`.
## refund_obligations

Khoản phải hoàn đã được duyệt; khác hoàn tiền thực tế

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `booking_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới bookings |
| `change_request_id` | uuid | Có | FK  | Khóa ngoại tới change_requests |
| `authorized_vnd` | bigint | Không |  NOT NULL |  |
| `reason` | text | Không |  NOT NULL |  |
| `authorized_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `status` | text | Không |  NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','CLOSED','VOID')) | Trạng thái: OPEN CLOSED VOID |
| `row_version` | integer | Không |  NOT NULL DEFAULT 1 CHECK (row_version > 0) | Tăng mỗi lần sửa; kiểm tra optimistic concurrency tại dịch vụ |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `CHECK (authorized_vnd > 0)`; `UNIQUE (change_request_id)`.

- FK `booking_id` → `bookings.id`.

- FK `change_request_id` → `change_requests.id`.

- FK `authorized_by` → `users.id`.
## refund_payments

Khoản thực hoàn đã xác nhận, có thể hoàn nhiều đợt

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `obligation_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới refund_obligations |
| `operator_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới operators |
| `amount_vnd` | bigint | Không |  NOT NULL |  |
| `method` | text | Không |  NOT NULL CHECK (method IN ('BANK_TRANSFER','CASH')) |  |
| `dedupe_reference` | text | Không |  NOT NULL |  |
| `recipient_snapshot` | jsonb | Không |  NOT NULL |  |
| `paid_at` | timestamptz | Không |  NOT NULL |  |
| `confirmed_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `CHECK (amount_vnd > 0)`; `UNIQUE (operator_id, method, dedupe_reference)`.

- FK `obligation_id` → `refund_obligations.id`.

- FK `operator_id` → `operators.id`.

- FK `confirmed_by` → `users.id`.
## fund_postings

Sổ phân bổ có dấu theo nguồn tiền và đơn; ngăn thu/hoàn/chuyển trùng

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `receipt_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới payment_receipts |
| `booking_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới bookings |
| `delta_vnd` | bigint | Không |  NOT NULL | ALLOCATE/TRANSFER_IN dương; TRANSFER_OUT/REFUND âm |
| `kind` | text | Không |  NOT NULL CHECK (kind IN ('ALLOCATE','TRANSFER_IN','TRANSFER_OUT','REFUND')) |  |
| `movement_key` | uuid | Có |   | Ghép cặp chuyển OUT/IN theo từng receipt |
| `change_request_id` | uuid | Có | FK  | Khóa ngoại tới change_requests |
| `refund_payment_id` | uuid | Có | FK  | Khóa ngoại tới refund_payments |
| `created_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `CHECK (delta_vnd <> 0)`; `CHECK ((kind IN ('ALLOCATE','TRANSFER_IN') AND delta_vnd > 0) OR (kind IN ('TRANSFER_OUT','REFUND') AND delta_vnd < 0))`; `CHECK ((kind IN ('TRANSFER_IN','TRANSFER_OUT')) = (movement_key IS NOT NULL))`; `CHECK ((kind = 'REFUND') = (refund_payment_id IS NOT NULL))`; `CHECK (kind NOT IN ('TRANSFER_IN','TRANSFER_OUT') OR change_request_id IS NOT NULL)`.

- FK `receipt_id` → `payment_receipts.id`.

- FK `booking_id` → `bookings.id`.

- FK `change_request_id` → `change_requests.id`.

- FK `refund_payment_id` → `refund_payments.id`.

- FK `created_by` → `users.id`.
## trip_updates

Thông báo cập nhật theo sự kiện; khách tự tải lại

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `trip_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới trips |
| `created_by` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `kind` | text | Không |  NOT NULL CHECK (kind IN ('SCHEDULE','PICKUP','DELAY','INCIDENT','DEPARTED','COMPLETED','CANCELLED','CORRECTION')) |  |
| `message` | text | Không |  NOT NULL |  |
| `arrival_estimate_at` | timestamptz | Có |   |  |
| `corrects_update_id` | uuid | Có | FK  | Khóa ngoại tới trip_updates |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `CHECK (corrects_update_id IS NULL OR corrects_update_id <> id)`.

- FK `trip_id` → `trips.id`.

- FK `created_by` → `users.id`.

- FK `corrects_update_id` → `trip_updates.id`.
## operation_requests

Đối soát và chống lặp thao tác; không trộn với trạng thái đặt chỗ

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `actor_id` | uuid | Không | FK NOT NULL | Khóa ngoại tới users |
| `operation_type` | text | Không |  NOT NULL |  |
| `client_key` | text | Không |  NOT NULL |  |
| `payload_hash` | text | Không |  NOT NULL |  |
| `status` | text | Không |  NOT NULL DEFAULT 'PROCESSING' CHECK (status IN ('PROCESSING','SUCCEEDED','FAILED')) | Trạng thái: PROCESSING SUCCEEDED FAILED |
| `result_payload` | jsonb | Có |   | Kết quả tối thiểu để trả lại đúng actor; không chứa token/mật khẩu |
| `completed_at` | timestamptz | Có |   |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

Ràng buộc bảng: `UNIQUE (actor_id, operation_type, client_key)`.

- FK `actor_id` → `users.id`.
## audit_events

Nhật ký append-only; không phải nguồn thay thế lịch sử nghiệp vụ

| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |
|---|---|---|---|---|
| `id` | uuid | Không | PK PRIMARY KEY | UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ |
| `actor_id` | uuid | Có | FK  | Khóa ngoại tới users |
| `operation_id` | uuid | Có | FK  | Khóa ngoại tới operation_requests |
| `action` | text | Không |  NOT NULL |  |
| `entity_type` | text | Không |  NOT NULL |  |
| `entity_id` | uuid | Không |  NOT NULL | Tham chiếu đa hình có chủ ý, không FK; không dùng để cấp quyền |
| `before_data` | jsonb | Có |   |  |
| `after_data` | jsonb | Có |   |  |
| `created_at` | timestamptz | Không |  NOT NULL DEFAULT CURRENT_TIMESTAMP | Thời điểm tạo, lưu có múi giờ |

- FK `actor_id` → `users.id`.

- FK `operation_id` → `operation_requests.id`.
