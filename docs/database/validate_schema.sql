-- Synthetic fixtures only. No business data persists: ROLLBACK at the end.
\set ON_ERROR_STOP on
BEGIN;
CREATE FUNCTION pg_temp.uid(t text) RETURNS uuid LANGUAGE sql IMMUTABLE AS 'SELECT md5(t)::uuid';
CREATE FUNCTION pg_temp.must_fail(stmt text, expected_code text, label text) RETURNS void LANGUAGE plpgsql AS $$
DECLARE got text;
BEGIN
  BEGIN EXECUTE stmt;
  EXCEPTION WHEN OTHERS THEN
    GET STACKED DIAGNOSTICS got=RETURNED_SQLSTATE;
    IF got=expected_code THEN RAISE NOTICE 'PASS: %',label; RETURN; END IF;
    RAISE EXCEPTION 'Unexpected SQLSTATE % for %',got,label;
  END;
  RAISE EXCEPTION 'Expected rejection did not occur: %',label;
END $$;
INSERT INTO users(id,auth_subject,email_normalized,display_name,phone)
VALUES(pg_temp.uid('u'),'demo-user','demo@example.invalid','Demo','0000000000');
INSERT INTO operators(id,name,contact_phone) VALUES(pg_temp.uid('op'),'Demo','0000000000');
INSERT INTO locations(id,code,name) VALUES(pg_temp.uid('l1'),'DEMO1','A'),(pg_temp.uid('l2'),'DEMO2','B');
INSERT INTO routes(id,origin_id,destination_id,name) VALUES(pg_temp.uid('r'),pg_temp.uid('l1'),pg_temp.uid('l2'),'Demo A B');
INSERT INTO trips(id,operator_id,route_id,code,departure_at,sellable_capacity,base_fare_vnd,status)
VALUES(pg_temp.uid('t'),pg_temp.uid('op'),pg_temp.uid('r'),'DEMO-T',CURRENT_TIMESTAMP+interval '1 day',1,100000,'OPEN');
INSERT INTO trip_policies(id,trip_id,version_no,child_rules,luggage_rules,change_cancel_rules,allow_cash_on_board,allow_bank_transfer,prepay_required,created_by)
VALUES(pg_temp.uid('p'),pg_temp.uid('t'),1,'Demo','Demo','Demo',true,true,false,pg_temp.uid('u'));
UPDATE trips SET current_policy_id=pg_temp.uid('p') WHERE id=pg_temp.uid('t');
INSERT INTO trip_stops(id,trip_id,sequence_no,name,address_text,can_pickup,can_dropoff)
VALUES(pg_temp.uid('s1'),pg_temp.uid('t'),1,'A','Demo A',true,false),(pg_temp.uid('s2'),pg_temp.uid('t'),2,'B','Demo B',false,true);
INSERT INTO bookings(id,owner_id,trip_id,code) SELECT pg_temp.uid('b'||n),pg_temp.uid('u'),pg_temp.uid('t'),'DEMO-B'||n FROM generate_series(1,2) n;
INSERT INTO booking_revisions(id,booking_id,trip_id,revision_no,policy_id,pickup_stop_id,dropoff_stop_id,contact_name,contact_phone,seat_count,stop_snapshot,submitted_by,submitted_at)
SELECT pg_temp.uid('v'||n),pg_temp.uid('b'||n),pg_temp.uid('t'),1,pg_temp.uid('p'),pg_temp.uid('s1'),pg_temp.uid('s2'),'Demo','0000000000',1,'{}',pg_temp.uid('u'),CURRENT_TIMESTAMP FROM generate_series(1,2) n;
INSERT INTO booking_reviews(id,revision_id,reviewed_by,review_no,decision)
SELECT pg_temp.uid('rv'||n),pg_temp.uid('v'||n),pg_temp.uid('u'),1,'ACCEPTED' FROM generate_series(1,2) n;
INSERT INTO quotes(id,booking_id,revision_id,review_id,version_no,total_vnd,prepay_vnd,terms_snapshot,created_by,status)
SELECT pg_temp.uid('q'||n),pg_temp.uid('b'||n),pg_temp.uid('v'||n),pg_temp.uid('rv'||n),1,100000,0,'{}',pg_temp.uid('u'),'OFFERED' FROM generate_series(1,2) n;
INSERT INTO quote_lines(id,quote_id,line_no,kind,description,amount_vnd)
SELECT pg_temp.uid('ql'||n),pg_temp.uid('q'||n),1,'FARE','Demo',100000 FROM generate_series(1,2) n;
INSERT INTO quote_acceptances(id,quote_id,accepted_by,accepted_at)
SELECT pg_temp.uid('qa'||n),pg_temp.uid('q'||n),pg_temp.uid('u'),CURRENT_TIMESTAMP FROM generate_series(1,2) n;
UPDATE bookings SET current_revision_id=pg_temp.uid('v1'),current_quote_id=pg_temp.uid('q1') WHERE id=pg_temp.uid('b1');
INSERT INTO seat_allocations(id,booking_id,trip_id,revision_id,quote_id,seat_count,confirmation_code,confirmed_by,confirmed_at)
VALUES(pg_temp.uid('a1'),pg_temp.uid('b1'),pg_temp.uid('t'),pg_temp.uid('v1'),pg_temp.uid('q1'),1,'DEMO-CONF1',pg_temp.uid('u'),CURRENT_TIMESTAMP);
SELECT pg_temp.must_fail($s$INSERT INTO seat_allocations(id,booking_id,trip_id,revision_id,quote_id,seat_count,confirmation_code,confirmed_by,confirmed_at) VALUES(pg_temp.uid('a2'),pg_temp.uid('b2'),pg_temp.uid('t'),pg_temp.uid('v2'),pg_temp.uid('q2'),1,'DEMO-CONF2',pg_temp.uid('u'),CURRENT_TIMESTAMP)$s$,'P0001','Reject allocation beyond capacity');
SELECT pg_temp.must_fail($s$UPDATE bookings SET current_quote_id=pg_temp.uid('q2') WHERE id=pg_temp.uid('b1')$s$,'23503','Reject current quote owned by another booking');
SELECT pg_temp.must_fail($s$UPDATE quotes SET total_vnd=-1 WHERE id=pg_temp.uid('q1')$s$,'23514','Reject negative price');
INSERT INTO change_requests(id,booking_id,requested_by,kind,reason) VALUES(pg_temp.uid('c1'),pg_temp.uid('b1'),pg_temp.uid('u'),'CANCEL','Demo');
SELECT pg_temp.must_fail($s$INSERT INTO change_requests(id,booking_id,requested_by,kind,reason) VALUES(pg_temp.uid('c2'),pg_temp.uid('b1'),pg_temp.uid('u'),'CHANGE','Demo')$s$,'23505','Reject second open change');
INSERT INTO payment_receipts(id,operator_id,original_booking_id,amount_vnd,method,dedupe_reference,received_at,confirmed_by)
VALUES(pg_temp.uid('receipt'),pg_temp.uid('op'),pg_temp.uid('b1'),80000,'BANK_TRANSFER','DEMO-REF',CURRENT_TIMESTAMP,pg_temp.uid('u'));
SELECT pg_temp.must_fail($s$INSERT INTO payment_receipts(id,operator_id,original_booking_id,amount_vnd,method,dedupe_reference,received_at,confirmed_by) VALUES(pg_temp.uid('receipt2'),pg_temp.uid('op'),pg_temp.uid('b2'),80000,'BANK_TRANSFER','DEMO-REF',CURRENT_TIMESTAMP,pg_temp.uid('u'))$s$,'23505','Reject duplicate confirmed receipt reference');
INSERT INTO charge_entries(id,booking_id,delta_vnd,kind,quote_id,reason,created_by) VALUES(pg_temp.uid('charge'),pg_temp.uid('b1'),100000,'INITIAL_QUOTE',pg_temp.uid('q1'),'Demo',pg_temp.uid('u'));
INSERT INTO fund_postings(id,receipt_id,booking_id,delta_vnd,kind,created_by) VALUES(pg_temp.uid('fund'),pg_temp.uid('receipt'),pg_temp.uid('b1'),80000,'ALLOCATE',pg_temp.uid('u'));
DO $$ BEGIN IF NOT EXISTS(SELECT 1 FROM v_booking_money WHERE booking_id=pg_temp.uid('b1') AND due_vnd=100000 AND net_funds_vnd=80000 AND remaining_vnd=20000 AND excess_vnd=0) THEN RAISE EXCEPTION 'Money view failed'; END IF; RAISE NOTICE 'PASS: money view separates due, funds and remaining'; END $$;
SELECT pg_temp.must_fail($s$INSERT INTO fund_postings(id,receipt_id,booking_id,delta_vnd,kind,created_by) VALUES(pg_temp.uid('fund2'),pg_temp.uid('receipt'),pg_temp.uid('b1'),80000,'ALLOCATE',pg_temp.uid('u'))$s$,'23505','Reject allocating same receipt twice');
UPDATE seat_allocations SET status='RELEASED',released_at=CURRENT_TIMESTAMP WHERE id=pg_temp.uid('a1');
SELECT pg_temp.must_fail($s$UPDATE seat_allocations SET status='ACTIVE' WHERE id=pg_temp.uid('a1')$s$,'P0001','Reject reactivating released allocation');
INSERT INTO seat_allocations(id,booking_id,trip_id,revision_id,quote_id,seat_count,confirmation_code,confirmed_by,confirmed_at)
VALUES(pg_temp.uid('a2'),pg_temp.uid('b2'),pg_temp.uid('t'),pg_temp.uid('v2'),pg_temp.uid('q2'),1,'DEMO-CONF2',pg_temp.uid('u'),CURRENT_TIMESTAMP);
DO $$ BEGIN RAISE NOTICE 'PASS: released capacity can be allocated to another booking'; END $$;
INSERT INTO operation_requests(id,actor_id,operation_type,client_key,payload_hash) VALUES(pg_temp.uid('o1'),pg_temp.uid('u'),'SUBMIT','DEMO-KEY','DEMO-HASH');
SELECT pg_temp.must_fail($s$INSERT INTO operation_requests(id,actor_id,operation_type,client_key,payload_hash) VALUES(pg_temp.uid('o2'),pg_temp.uid('u'),'SUBMIT','DEMO-KEY','DEMO-HASH')$s$,'23505','Reject duplicate operation key');
ROLLBACK;
SELECT 'VALIDATION COMPLETE: fixtures rolled back' AS result;
