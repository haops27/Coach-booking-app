"""Single model -> PostgreSQL DDL, DBML, dictionary, Mermaid and ERD SVG/PNG."""
from pathlib import Path
import json, re, importlib.util

ROOT=Path(__file__).resolve().parent
TABLES={}; RELS=[]
def col(name,typ='uuid',extra='',desc=''):
    return dict(name=name,type=typ,extra=extra,description=desc)
def table(name,group,purpose,fields,checks=(),indexes=()):
    TABLES[name]=dict(group=group,purpose=purpose,columns=[col('id',extra='PRIMARY KEY',desc='UUID cấp tại dịch vụ/thiết bị; không chứa ý nghĩa nghiệp vụ')]+fields+[col('created_at','timestamptz','NOT NULL DEFAULT CURRENT_TIMESTAMP','Thời điểm tạo, lưu có múi giờ')],checks=list(checks),indexes=list(indexes))
def ref(child,field,parent,nullable=False,label=''):
    RELS.append(dict(child=child,field=field,parent=parent,nullable=nullable,label=label or field))
def fk(name,parent,nullable=False,desc=''):
    # relation is registered separately after table definitions
    return col(name,extra='' if nullable else 'NOT NULL',desc=desc or 'Khóa ngoại tới '+parent)
def txt(name,desc='',nullable=False):return col(name,'text','' if nullable else 'NOT NULL',desc)
def num(name,desc='',nullable=False):return col(name,'bigint','' if nullable else 'NOT NULL',desc)
def state(values,default):return col('status','text',f"NOT NULL DEFAULT '{default}' CHECK (status IN ({','.join(repr(v) for v in values.split())}))",'Trạng thái: '+values)
VER=col('row_version','integer','NOT NULL DEFAULT 1 CHECK (row_version > 0)','Tăng mỗi lần sửa; kiểm tra optimistic concurrency tại dịch vụ')
UP=col('updated_at','timestamptz','NOT NULL DEFAULT CURRENT_TIMESTAMP','Dịch vụ phải cập nhật khi thay đổi')

table('users','identity','Hồ sơ tài khoản; xác thực do dịch vụ Auth quản lý',[
 txt('auth_subject','Định danh duy nhất của tài khoản trong Auth'),txt('email_normalized','Email đã chuẩn hóa lowercase/trim'),txt('display_name'),txt('phone'),state('ACTIVE LOCKED DISABLED','ACTIVE'),VER,UP],['UNIQUE (auth_subject)','UNIQUE (email_normalized)'])
table('operators','identity','Nhà xe tham gia',[
 txt('name'),txt('contact_phone'),state('ACTIVE SUSPENDED','ACTIVE'),VER,UP])
table('operator_staff','identity','Quyền nhân viên trong một nhà xe',[
 fk('operator_id','operators'),fk('user_id','users'),col('scope','text',"NOT NULL CHECK (scope IN ('ALL_TRIPS','ASSIGNED_TRIPS'))"),
 col('can_manage_trips','boolean','NOT NULL DEFAULT false'),col('can_review','boolean','NOT NULL DEFAULT false'),col('can_confirm_seats','boolean','NOT NULL DEFAULT false'),col('can_receive_money','boolean','NOT NULL DEFAULT false'),col('can_refund','boolean','NOT NULL DEFAULT false'),col('can_process_changes','boolean','NOT NULL DEFAULT false'),col('can_update_trip','boolean','NOT NULL DEFAULT false'),state('ACTIVE REVOKED','ACTIVE'),VER],['UNIQUE (operator_id, user_id)','UNIQUE (id, operator_id)'])
table('locations','travel','Danh mục địa phương/khu vực; không gắn cứng một hệ phân cấp hành chính',[
 txt('code'),txt('name'),fk('parent_id','locations',True),state('ACTIVE INACTIVE','ACTIVE')],['UNIQUE (code)','CHECK (parent_id IS NULL OR parent_id <> id)'])
table('routes','travel','Tuyến nơi đi–nơi đến; địa chỉ cụ thể thuộc điểm dừng chuyến',[
 fk('origin_id','locations'),fk('destination_id','locations'),txt('name')],['CHECK (origin_id <> destination_id)','UNIQUE (origin_id, destination_id)'])
table('trips','travel','Chuyến xe cụ thể; không có sơ đồ ghế đánh số trong MVP',[
 fk('operator_id','operators'),fk('route_id','routes'),txt('code'),col('departure_at','timestamptz','NOT NULL'),col('arrival_estimate_at','timestamptz',''),col('sellable_capacity','integer','NOT NULL CHECK (sellable_capacity > 0)'),num('base_fare_vnd'),fk('current_policy_id','trip_policies',True),state('DRAFT OPEN CLOSED DEPARTED COMPLETED CANCELLED','DRAFT'),VER,UP],['UNIQUE (code)','UNIQUE (id, operator_id)','CHECK (base_fare_vnd >= 0)','CHECK (arrival_estimate_at IS NULL OR arrival_estimate_at >= departure_at)'],['CREATE INDEX ix_trips_search ON trips(route_id, departure_at, status);'])
table('trip_staff','identity','Phân công nhân viên vào chuyến; cùng nhà xe qua FK ghép',[
 fk('operator_id','operators'),fk('staff_id','operator_staff'),fk('trip_id','trips')],['UNIQUE (staff_id, trip_id)'])
table('trip_stops','travel','Điểm đón/trả theo thứ tự trên chuyến',[
 fk('trip_id','trips'),col('sequence_no','integer','NOT NULL CHECK (sequence_no > 0)'),txt('name'),txt('address_text'),col('can_pickup','boolean','NOT NULL DEFAULT false'),col('can_dropoff','boolean','NOT NULL DEFAULT false'),col('planned_at','timestamptz','')],['UNIQUE (trip_id, sequence_no)','UNIQUE (id, trip_id)','CHECK (can_pickup OR can_dropoff)'])
table('trip_policies','travel','Phiên bản chính sách bất biến sau công bố',[
 fk('trip_id','trips'),col('version_no','integer','NOT NULL CHECK (version_no > 0)'),txt('child_rules'),txt('luggage_rules'),txt('change_cancel_rules'),col('allow_cash_on_board','boolean','NOT NULL'),col('allow_bank_transfer','boolean','NOT NULL'),col('prepay_required','boolean','NOT NULL'),col('payee_snapshot','jsonb',"NOT NULL DEFAULT '{}'::jsonb",'Chủ thể nhận tiền và thông tin công bố; dữ liệu mẫu trong demo'),fk('created_by','users'),col('published_at','timestamptz','')],['UNIQUE (trip_id, version_no)','UNIQUE (id, trip_id)','CHECK (allow_cash_on_board OR allow_bank_transfer)'])
table('travel_plans','planning','Nhu cầu dự kiến, không giữ chỗ',[
 fk('owner_id','users'),fk('origin_id','locations'),fk('destination_id','locations'),col('expected_date','date','','NULL = chưa biết ngày'),col('expected_people','integer','CHECK (expected_people > 0)'),state('ACTIVE DELETED','ACTIVE'),VER,UP],['CHECK (origin_id <> destination_id)'])
table('travel_groups','planning','Nhóm cùng quê; không cấp quyền xem đơn của thành viên',[
 fk('owner_id','users'),fk('destination_id','locations'),txt('name'),col('expected_date','date',''),txt('meeting_point',nullable=True),txt('invite_code_hash','Hash mã mời ngẫu nhiên đủ mạnh; không lưu mã dễ đoán'),state('OPEN CLOSED','OPEN'),VER,UP],['UNIQUE (invite_code_hash)'])
table('group_members','planning','Quan hệ thành viên nhiều–nhiều',[
 fk('group_id','travel_groups'),fk('user_id','users'),state('ACTIVE LEFT','ACTIVE'),col('left_at','timestamptz','')],['UNIQUE (group_id, user_id)'])
table('bookings','booking','Yêu cầu đặt chỗ: danh tính đơn và con trỏ phiên bản hiện hành',[
 fk('owner_id','users'),fk('trip_id','trips'),fk('group_id','travel_groups',True),fk('plan_id','travel_plans',True),txt('code'),fk('current_revision_id','booking_revisions',True),fk('current_quote_id','quotes',True),state('DRAFT PENDING_REVIEW NEEDS_EDIT WAITING_CUSTOMER WAITING_CONFIRMATION CONFIRMED REJECTED CANCELLED COMPLETED','DRAFT'),VER,UP],['UNIQUE (code)','UNIQUE (id, trip_id)'],['CREATE INDEX ix_bookings_owner ON bookings(owner_id, created_at DESC);','CREATE INDEX ix_bookings_trip_status ON bookings(trip_id, status);'])
table('booking_revisions','booking','Bản chụp bất biến của yêu cầu gửi; sửa tạo revision mới',[
 fk('booking_id','bookings'),fk('trip_id','trips'),col('revision_no','integer','NOT NULL CHECK (revision_no > 0)'),fk('policy_id','trip_policies'),fk('pickup_stop_id','trip_stops'),fk('dropoff_stop_id','trip_stops'),txt('contact_name'),txt('contact_phone'),col('seat_count','integer','NOT NULL CHECK (seat_count > 0)'),col('stop_snapshot','jsonb','NOT NULL','Tên/địa chỉ/giờ đón trả tại lúc gửi'),fk('submitted_by','users'),col('submitted_at','timestamptz','NOT NULL')],['UNIQUE (booking_id, revision_no)','UNIQUE (id, booking_id)','UNIQUE (id, booking_id, seat_count)','CHECK (pickup_stop_id <> dropoff_stop_id)'])
table('passengers','booking','Người đi cùng trong revision; gồm cả người đặt nếu họ đi',[
 fk('revision_id','booking_revisions'),col('sequence_no','integer','NOT NULL CHECK (sequence_no > 0)'),txt('display_name'),txt('age_band','Chỉ thu khi chính sách cần; không bắt ngày sinh/giấy tờ',True),col('is_booker','boolean','NOT NULL DEFAULT false')],['UNIQUE (revision_id, sequence_no)'])
table('luggage_items','booking','Nhóm kiện hành lý khách khai; không có dòng nghĩa là không có đồ',[
 fk('revision_id','booking_revisions'),col('item_no','integer','NOT NULL CHECK (item_no > 0)'),col('piece_count','integer','NOT NULL CHECK (piece_count > 0)'),txt('description')],['UNIQUE (revision_id, item_no)','UNIQUE (id, revision_id)'])
table('booking_reviews','booking','Lần xét duyệt bất biến cho đúng revision',[
 fk('revision_id','booking_revisions'),fk('reviewed_by','users'),col('review_no','integer','NOT NULL CHECK (review_no > 0)'),col('decision','text',"NOT NULL CHECK (decision IN ('ACCEPTED','NEEDS_EDIT','REJECTED'))"),txt('reason',nullable=True)],['UNIQUE (revision_id, review_no)','UNIQUE (id, revision_id)'])
table('luggage_decisions','booking','Kết quả từng loại hành lý tại một lần duyệt',[
 fk('review_id','booking_reviews'),fk('revision_id','booking_revisions'),fk('luggage_item_id','luggage_items'),col('accepted_pieces','integer','NOT NULL CHECK (accepted_pieces >= 0)'),col('decision','text',"NOT NULL CHECK (decision IN ('ACCEPTED','PARTIAL','REJECTED'))"),txt('note',nullable=True)],['UNIQUE (review_id, luggage_item_id)'])
table('quotes','quote','Báo giá có phiên bản; DRAFT có thể còn phí chưa rõ',[
 fk('booking_id','bookings'),fk('revision_id','booking_revisions'),fk('review_id','booking_reviews'),col('version_no','integer','NOT NULL CHECK (version_no > 0)'),num('total_vnd',nullable=True),num('prepay_vnd',nullable=True),col('terms_snapshot','jsonb','NOT NULL','Điều kiện tiền, người nhận, đổi/hủy đã công bố cho báo giá này'),fk('created_by','users'),state('DRAFT OFFERED SUPERSEDED WITHDRAWN','DRAFT'),col('offered_at','timestamptz','')],['UNIQUE (booking_id, version_no)','UNIQUE (id, booking_id)','CHECK (total_vnd IS NULL OR total_vnd >= 0)','CHECK (prepay_vnd IS NULL OR prepay_vnd >= 0)','CHECK (prepay_vnd IS NULL OR total_vnd IS NULL OR prepay_vnd <= total_vnd)',"CHECK (status = 'DRAFT' OR (total_vnd IS NOT NULL AND prepay_vnd IS NOT NULL))"])
table('quote_lines','quote','Các khoản phí; amount NULL biểu thị chưa xác định, không phải 0',[
 fk('quote_id','quotes'),col('line_no','integer','NOT NULL CHECK (line_no > 0)'),col('kind','text',"NOT NULL CHECK (kind IN ('FARE','SURCHARGE','LUGGAGE'))"),txt('description'),num('amount_vnd',nullable=True)],['UNIQUE (quote_id, line_no)','CHECK (amount_vnd IS NULL OR amount_vnd >= 0)'])
table('quote_acceptances','quote','Bằng chứng đồng ý bất biến; báo giá cũ vẫn có thể đã từng được đồng ý',[
 fk('quote_id','quotes'),fk('accepted_by','users'),col('accepted_at','timestamptz','NOT NULL')],['UNIQUE (quote_id)'])
table('seat_allocations','booking','Chỗ đã xác nhận; không có giữ tạm',[
 fk('booking_id','bookings'),fk('trip_id','trips'),fk('revision_id','booking_revisions'),fk('quote_id','quotes'),col('seat_count','integer','NOT NULL CHECK (seat_count > 0)'),txt('confirmation_code'),state('ACTIVE RELEASED CONSUMED','ACTIVE'),fk('confirmed_by','users'),col('confirmed_at','timestamptz','NOT NULL'),col('released_at','timestamptz','')],['UNIQUE (booking_id)','UNIQUE (confirmation_code)'],["CREATE INDEX ix_allocations_capacity ON seat_allocations(trip_id) WHERE status IN ('ACTIVE','CONSUMED');"])
table('change_requests','change','Đề nghị đổi/hủy; một đề nghị đang mở cho mỗi đơn',[
 fk('booking_id','bookings'),fk('requested_by','users'),col('kind','text',"NOT NULL CHECK (kind IN ('CHANGE','CANCEL','OPERATOR_CANCEL'))"),txt('reason'),fk('accepted_proposal_id','change_proposals',True),state('PENDING WAITING_CUSTOMER ACCEPTED REJECTED WITHDRAWN','PENDING'),fk('resolved_by','users',True),col('resolved_at','timestamptz',''),VER],['UNIQUE (id, booking_id)'],["CREATE UNIQUE INDEX uq_open_change ON change_requests(booking_id) WHERE status IN ('PENDING','WAITING_CUSTOMER');"])
table('change_proposals','change','Phiên bản phương án đổi/hủy; đồng ý chính xác phương án',[
 fk('change_request_id','change_requests'),col('version_no','integer','NOT NULL CHECK (version_no > 0)'),fk('replacement_booking_id','bookings',True),fk('replacement_quote_id','quotes',True),num('cancellation_fee_vnd'),num('refund_estimate_vnd'),txt('terms'),fk('created_by','users'),fk('accepted_by','users',True),col('accepted_at','timestamptz','')],['UNIQUE (change_request_id, version_no)','UNIQUE (id, change_request_id)','CHECK (cancellation_fee_vnd >= 0 AND refund_estimate_vnd >= 0)','CHECK ((accepted_by IS NULL) = (accepted_at IS NULL))','CHECK ((replacement_booking_id IS NULL) = (replacement_quote_id IS NULL))'])
table('payment_claims','money','Khai báo tiền chưa xác minh; không tăng tiền thực nhận',[
 fk('booking_id','bookings'),fk('claimed_by','users'),num('claimed_vnd'),col('claimed_paid_at','timestamptz','NOT NULL'),txt('reference_text'),state('PENDING NEEDS_REVIEW MATCHED REJECTED','PENDING'),txt('review_note',nullable=True)],['CHECK (claimed_vnd > 0)'])
table('payment_receipts','money','Khoản thực nhận đã được nhân viên xác minh; sổ bất biến',[
 fk('operator_id','operators'),fk('original_booking_id','bookings'),fk('claim_id','payment_claims',True),num('amount_vnd'),col('method','text',"NOT NULL CHECK (method IN ('BANK_TRANSFER','CASH'))"),txt('dedupe_reference','Khóa giao dịch chuẩn hóa trong phạm vi nhà xe/phương thức; tiền mặt dùng số biên nhận'),col('received_at','timestamptz','NOT NULL'),fk('confirmed_by','users')],['CHECK (amount_vnd > 0)','UNIQUE (operator_id, method, dedupe_reference)','UNIQUE (claim_id)'])
table('charge_entries','money','Sổ tăng/giảm nghĩa vụ phải trả của một đơn; không phải tiền đã thu',[
 fk('booking_id','bookings'),num('delta_vnd','Có dấu: khởi tạo giá, điều chỉnh hủy/đổi'),col('kind','text',"NOT NULL CHECK (kind IN ('INITIAL_QUOTE','QUOTE_ADJUSTMENT','CANCEL_ADJUSTMENT','CHANGE_ADJUSTMENT'))"),fk('quote_id','quotes',True),fk('change_request_id','change_requests',True),txt('reason'),fk('created_by','users')],[],["CREATE UNIQUE INDEX uq_initial_charge ON charge_entries(booking_id) WHERE kind = 'INITIAL_QUOTE';"])
table('refund_obligations','money','Khoản phải hoàn đã được duyệt; khác hoàn tiền thực tế',[
 fk('booking_id','bookings'),fk('change_request_id','change_requests',True),num('authorized_vnd'),txt('reason'),fk('authorized_by','users'),state('OPEN CLOSED VOID','OPEN'),VER],['CHECK (authorized_vnd > 0)','UNIQUE (change_request_id)'])
table('refund_payments','money','Khoản thực hoàn đã xác nhận, có thể hoàn nhiều đợt',[
 fk('obligation_id','refund_obligations'),fk('operator_id','operators'),num('amount_vnd'),col('method','text',"NOT NULL CHECK (method IN ('BANK_TRANSFER','CASH'))"),txt('dedupe_reference'),col('recipient_snapshot','jsonb','NOT NULL'),col('paid_at','timestamptz','NOT NULL'),fk('confirmed_by','users')],['CHECK (amount_vnd > 0)','UNIQUE (operator_id, method, dedupe_reference)'])
table('fund_postings','money','Sổ phân bổ có dấu theo nguồn tiền và đơn; ngăn thu/hoàn/chuyển trùng',[
 fk('receipt_id','payment_receipts'),fk('booking_id','bookings'),num('delta_vnd','ALLOCATE/TRANSFER_IN dương; TRANSFER_OUT/REFUND âm'),col('kind','text',"NOT NULL CHECK (kind IN ('ALLOCATE','TRANSFER_IN','TRANSFER_OUT','REFUND'))"),col('movement_key','uuid','','Ghép cặp chuyển OUT/IN theo từng receipt'),fk('change_request_id','change_requests',True),fk('refund_payment_id','refund_payments',True),fk('created_by','users')],[
 'CHECK (delta_vnd <> 0)',"CHECK ((kind IN ('ALLOCATE','TRANSFER_IN') AND delta_vnd > 0) OR (kind IN ('TRANSFER_OUT','REFUND') AND delta_vnd < 0))",
 "CHECK ((kind IN ('TRANSFER_IN','TRANSFER_OUT')) = (movement_key IS NOT NULL))","CHECK ((kind = 'REFUND') = (refund_payment_id IS NOT NULL))",
 "CHECK (kind NOT IN ('TRANSFER_IN','TRANSFER_OUT') OR change_request_id IS NOT NULL)"],
 ["CREATE UNIQUE INDEX uq_receipt_allocation ON fund_postings(receipt_id) WHERE kind = 'ALLOCATE';","CREATE UNIQUE INDEX uq_transfer_side ON fund_postings(movement_key, receipt_id, kind) WHERE kind IN ('TRANSFER_IN','TRANSFER_OUT');",'CREATE INDEX ix_funds_booking ON fund_postings(booking_id, receipt_id);'])
table('trip_updates','operations','Thông báo cập nhật theo sự kiện; khách tự tải lại',[
 fk('trip_id','trips'),fk('created_by','users'),col('kind','text',"NOT NULL CHECK (kind IN ('SCHEDULE','PICKUP','DELAY','INCIDENT','DEPARTED','COMPLETED','CANCELLED','CORRECTION'))"),txt('message'),col('arrival_estimate_at','timestamptz',''),fk('corrects_update_id','trip_updates',True)],['CHECK (corrects_update_id IS NULL OR corrects_update_id <> id)'])
table('operation_requests','operations','Đối soát và chống lặp thao tác; không trộn với trạng thái đặt chỗ',[
 fk('actor_id','users'),txt('operation_type'),txt('client_key'),txt('payload_hash'),state('PROCESSING SUCCEEDED FAILED','PROCESSING'),col('result_payload','jsonb','','Kết quả tối thiểu để trả lại đúng actor; không chứa token/mật khẩu'),col('completed_at','timestamptz','')],['UNIQUE (actor_id, operation_type, client_key)'])
table('audit_events','operations','Nhật ký append-only; không phải nguồn thay thế lịch sử nghiệp vụ',[
 fk('actor_id','users',True),fk('operation_id','operation_requests',True),txt('action'),txt('entity_type'),col('entity_id','uuid','NOT NULL','Tham chiếu đa hình có chủ ý, không FK; không dùng để cấp quyền'),col('before_data','jsonb',''),col('after_data','jsonb','')],[],['CREATE INDEX ix_audit_entity ON audit_events(entity_type, entity_id, created_at);'])

# Explicit foreign keys: metadata supports FK dictionary and full ERD.
MAP={
 'operator_staff':{'operator_id':'operators','user_id':'users'},'locations':{'parent_id':'locations'},
 'routes':{'origin_id':'locations','destination_id':'locations'},'trips':{'operator_id':'operators','route_id':'routes','current_policy_id':'trip_policies'},
 'trip_staff':{'operator_id':'operators','staff_id':'operator_staff','trip_id':'trips'},'trip_stops':{'trip_id':'trips'},'trip_policies':{'trip_id':'trips','created_by':'users'},
 'travel_plans':{'owner_id':'users','origin_id':'locations','destination_id':'locations'},'travel_groups':{'owner_id':'users','destination_id':'locations'},'group_members':{'group_id':'travel_groups','user_id':'users'},
 'bookings':{'owner_id':'users','trip_id':'trips','group_id':'travel_groups','plan_id':'travel_plans','current_revision_id':'booking_revisions','current_quote_id':'quotes'},
 'booking_revisions':{'booking_id':'bookings','trip_id':'trips','policy_id':'trip_policies','pickup_stop_id':'trip_stops','dropoff_stop_id':'trip_stops','submitted_by':'users'},
 'passengers':{'revision_id':'booking_revisions'},'luggage_items':{'revision_id':'booking_revisions'},'booking_reviews':{'revision_id':'booking_revisions','reviewed_by':'users'},
 'luggage_decisions':{'review_id':'booking_reviews','revision_id':'booking_revisions','luggage_item_id':'luggage_items'},
 'quotes':{'booking_id':'bookings','revision_id':'booking_revisions','review_id':'booking_reviews','created_by':'users'},'quote_lines':{'quote_id':'quotes'},'quote_acceptances':{'quote_id':'quotes','accepted_by':'users'},
 'seat_allocations':{'booking_id':'bookings','trip_id':'trips','revision_id':'booking_revisions','quote_id':'quotes','confirmed_by':'users'},
 'change_requests':{'booking_id':'bookings','requested_by':'users','accepted_proposal_id':'change_proposals','resolved_by':'users'},
 'change_proposals':{'change_request_id':'change_requests','replacement_booking_id':'bookings','replacement_quote_id':'quotes','created_by':'users','accepted_by':'users'},
 'payment_claims':{'booking_id':'bookings','claimed_by':'users'},'payment_receipts':{'operator_id':'operators','original_booking_id':'bookings','claim_id':'payment_claims','confirmed_by':'users'},
 'charge_entries':{'booking_id':'bookings','quote_id':'quotes','change_request_id':'change_requests','created_by':'users'},
 'refund_obligations':{'booking_id':'bookings','change_request_id':'change_requests','authorized_by':'users'},'refund_payments':{'obligation_id':'refund_obligations','operator_id':'operators','confirmed_by':'users'},
 'fund_postings':{'receipt_id':'payment_receipts','booking_id':'bookings','change_request_id':'change_requests','refund_payment_id':'refund_payments','created_by':'users'},
 'trip_updates':{'trip_id':'trips','created_by':'users','corrects_update_id':'trip_updates'},'operation_requests':{'actor_id':'users'},'audit_events':{'actor_id':'users','operation_id':'operation_requests'}}
for child,fields in MAP.items():
    for field,parent in fields.items():
        c=next(c for c in TABLES[child]['columns'] if c['name']==field)
        ref(child,field,parent,'NOT NULL' not in c['extra'])

COMPOSITES=[
 ('trips','(current_policy_id, id)','trip_policies','(id, trip_id)'),
 ('trip_staff','(staff_id, operator_id)','operator_staff','(id, operator_id)'),('trip_staff','(trip_id, operator_id)','trips','(id, operator_id)'),
 ('bookings','(current_revision_id, id)','booking_revisions','(id, booking_id)'),('bookings','(current_quote_id, id)','quotes','(id, booking_id)'),
 ('booking_revisions','(booking_id, trip_id)','bookings','(id, trip_id)'),('booking_revisions','(policy_id, trip_id)','trip_policies','(id, trip_id)'),
 ('booking_revisions','(pickup_stop_id, trip_id)','trip_stops','(id, trip_id)'),('booking_revisions','(dropoff_stop_id, trip_id)','trip_stops','(id, trip_id)'),
 ('luggage_decisions','(review_id, revision_id)','booking_reviews','(id, revision_id)'),('luggage_decisions','(luggage_item_id, revision_id)','luggage_items','(id, revision_id)'),
 ('quotes','(revision_id, booking_id)','booking_revisions','(id, booking_id)'),('quotes','(review_id, revision_id)','booking_reviews','(id, revision_id)'),
 ('seat_allocations','(booking_id, trip_id)','bookings','(id, trip_id)'),('seat_allocations','(revision_id, booking_id, seat_count)','booking_revisions','(id, booking_id, seat_count)'),('seat_allocations','(quote_id, booking_id)','quotes','(id, booking_id)'),
 ('change_requests','(accepted_proposal_id, id)','change_proposals','(id, change_request_id)'),('change_proposals','(replacement_quote_id, replacement_booking_id)','quotes','(id, booking_id)')]

GUARDS=r'''
-- Database guard for capacity only. Approval/payment/authorization guards are
-- still mandatory in the service transaction; this is not a complete backend.
CREATE FUNCTION guard_seat_capacity() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE cap integer; used_seats bigint;
BEGIN
  IF TG_OP = 'UPDATE' AND (NEW.trip_id <> OLD.trip_id OR NEW.booking_id <> OLD.booking_id
      OR NEW.revision_id <> OLD.revision_id OR NEW.seat_count <> OLD.seat_count OR NEW.quote_id <> OLD.quote_id) THEN
    RAISE EXCEPTION 'Confirmed allocation identity is immutable; use replacement booking';
  END IF;
  SELECT sellable_capacity INTO cap FROM trips WHERE id = NEW.trip_id FOR UPDATE;
  SELECT COALESCE(SUM(seat_count),0) INTO used_seats FROM seat_allocations
    WHERE trip_id = NEW.trip_id AND status IN ('ACTIVE','CONSUMED') AND id <> NEW.id;
  IF NEW.status IN ('ACTIVE','CONSUMED') AND used_seats + NEW.seat_count > cap THEN
    RAISE EXCEPTION 'Trip capacity exceeded';
  END IF;
  IF TG_OP = 'UPDATE' AND OLD.status = 'RELEASED' AND NEW.status <> 'RELEASED' THEN
    RAISE EXCEPTION 'Released allocation cannot be reactivated';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER trg_allocation_capacity BEFORE INSERT OR UPDATE ON seat_allocations
  FOR EACH ROW EXECUTE FUNCTION guard_seat_capacity();

CREATE FUNCTION guard_capacity_reduction() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE used_seats bigint;
BEGIN
  SELECT COALESCE(SUM(seat_count),0) INTO used_seats FROM seat_allocations
    WHERE trip_id=NEW.id AND status IN ('ACTIVE','CONSUMED');
  IF NEW.sellable_capacity < used_seats THEN RAISE EXCEPTION 'Capacity below confirmed seats'; END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER trg_trip_capacity BEFORE UPDATE OF sellable_capacity ON trips
  FOR EACH ROW EXECUTE FUNCTION guard_capacity_reduction();

CREATE VIEW v_booking_money AS
WITH charges AS (SELECT booking_id, SUM(delta_vnd) AS due_vnd FROM charge_entries GROUP BY booking_id),
funds AS (SELECT booking_id, SUM(delta_vnd) AS net_funds_vnd FROM fund_postings GROUP BY booking_id)
SELECT b.id AS booking_id, COALESCE(c.due_vnd,0) AS due_vnd,
       COALESCE(f.net_funds_vnd,0) AS net_funds_vnd,
       GREATEST(COALESCE(c.due_vnd,0)-COALESCE(f.net_funds_vnd,0),0) AS remaining_vnd,
       GREATEST(COALESCE(f.net_funds_vnd,0)-COALESCE(c.due_vnd,0),0) AS excess_vnd
FROM bookings b LEFT JOIN charges c ON c.booking_id=b.id LEFT JOIN funds f ON f.booking_id=b.id;
'''

def write_models():
    ROOT.mkdir(exist_ok=True)
    (ROOT/'model.json').write_text(json.dumps(dict(tables=TABLES,relations=RELS,composite_fks=COMPOSITES),ensure_ascii=False,indent=2),encoding='utf-8')
    sql=['-- Reference schema for PostgreSQL. Empty dedicated database only.',
         '-- All tables use RESTRICT/default NO ACTION, never cascade financial history.',
         '-- UUID supplied by application; no extension required. See DATABASE_DESIGN.md for service guards.', 'BEGIN;']
    for name,t in TABLES.items():
        fields=[f'  {c["name"]} {c["type"]} {c["extra"]}'.rstrip() for c in t['columns']]+['  '+x for x in t['checks']]
        sql.append(f'CREATE TABLE {name} (\n'+',\n'.join(fields)+'\n);')
    for i,e in enumerate(RELS):sql.append(f'ALTER TABLE {e["child"]} ADD CONSTRAINT fk_{i+1:03} FOREIGN KEY ({e["field"]}) REFERENCES {e["parent"]}(id);')
    for i,(a,af,b,bf) in enumerate(COMPOSITES):sql.append(f'ALTER TABLE {a} ADD CONSTRAINT fkc_{i+1:03} FOREIGN KEY {af} REFERENCES {b}{bf};')
    for t in TABLES.values():sql+=t['indexes']
    sql += [GUARDS,'COMMIT;']
    (ROOT/'schema.postgresql.sql').write_text('\n\n'.join(sql)+'\n',encoding='utf-8')
    dbml=['// Logical ERD. PostgreSQL SQL is authoritative for CHECK, partial indexes, composite FK and triggers.']
    mermaid=['erDiagram']
    dictionary=['# Từ điển dữ liệu','','Sinh từ `build_database.py`. SQL là nguồn chuẩn cho CHECK/UNIQUE/index/trigger; [thiết kế](DATABASE_DESIGN.md) quy định kiểm tra bổ sung ở dịch vụ.','',f'Tổng cộng **{len(TABLES)} bảng**; mọi bảng có `id UUID PK` và `created_at TIMESTAMPTZ`. Không có bảng token/mật khẩu vì chọn dịch vụ xác thực tách biệt.','']
    for name,t in TABLES.items():
        dbml.append(f'Table {name} {{');mermaid.append('  '+name+' {')
        dictionary += ['## '+name,'',t['purpose'],'','| Trường | Kiểu | NULL | Khóa / điều kiện SQL | Ý nghĩa |','|---|---|---|---|---|']
        for c in t['columns']:
            key='PK' if 'PRIMARY KEY' in c['extra'] else 'FK' if c['name'] in MAP.get(name,{}) else ''
            settings=[]
            if key=='PK':settings.append('pk')
            if 'NOT NULL' in c['extra']:settings.append('not null')
            if c['description']:settings.append("note: '"+c['description'].replace("'",'’')+"'")
            dbml.append(f'  {c["name"]} {c["type"]}'+(' ['+', '.join(settings)+']' if settings else ''))
            mermaid.append(f'    {c["type"]} {c["name"]}'+(' '+key if key else ''))
            extra=c['extra'].replace('|','\\|')
            dictionary.append(f'| `{c["name"]}` | {c["type"]} | '+('Không' if key=='PK' or 'NOT NULL' in extra else 'Có')+f' | {key} {extra} | {c["description"]} |')
        dbml.append('}');mermaid.append('  }')
        if t['checks']:dictionary+=['','Ràng buộc bảng: '+'; '.join('`'+s+'`' for s in t['checks'])+'.']
        for e in (e for e in RELS if e['child']==name):dictionary+=['',f'- FK `{e["field"]}` → `{e["parent"]}.id`.']
    for e in RELS:
        # child at most one for single-column unique FKs, otherwise many
        unique=f'UNIQUE ({e["field"]})' in TABLES[e['child']]['checks']
        dbml.append(f'Ref: {e["parent"]}.id {"-" if unique else "<"} {e["child"]}.{e["field"]}')
        mermaid.append(f'  {e["parent"]} '+('|o' if e['nullable'] else '||')+'--'+('o|' if unique else 'o{')+f' {e["child"]} : "{e["field"]}"')
    (ROOT/'schema.dbml').write_text('\n'.join(dbml)+'\n',encoding='utf-8')
    (ROOT/'erd-full.mmd').write_text('\n'.join(mermaid)+'\n',encoding='utf-8')
    (ROOT/'DATA_DICTIONARY.md').write_text('\n'.join(dictionary)+'\n',encoding='utf-8')

if __name__=='__main__':
    write_models()
    print(f'Generated {len(TABLES)} tables, {len(RELS)} simple FKs and {len(COMPOSITES)} composite FKs.')
