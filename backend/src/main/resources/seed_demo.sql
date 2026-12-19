-- Fake demo fixtures only. Execute atomically via seedDemo; fixed identifiers make reruns safe.
DO $$
DECLARE
 u1 uuid := '10000000-0000-0000-0000-000000000001';
 u2 uuid := '10000000-0000-0000-0000-000000000002';
 staff uuid := '10000000-0000-0000-0000-000000000003';
 assigned uuid := '10000000-0000-0000-0000-000000000004';
 op uuid := '20000000-0000-0000-0000-000000000001';
 op2 uuid := '20000000-0000-0000-0000-000000000002';
 loc1 uuid := '30000000-0000-0000-0000-000000000001';
 loc2 uuid := '30000000-0000-0000-0000-000000000002';
 route uuid := '40000000-0000-0000-0000-000000000001';
 t uuid; policy uuid; pick uuid; dropoff uuid; b uuid; rev uuid; review uuid; quote uuid;
 n integer; seats integer;
BEGIN
 PERFORM pg_advisory_xact_lock(92026018);
 INSERT INTO users(id,auth_subject,email_normalized,display_name,phone) VALUES
 (u1,'demo-customer-1','customer1@example.test','Khách A','0000000001'),
 (u2,'demo-customer-2','customer2@example.test','Khách B','0000000002'),
 (staff,'demo-staff-1','staff1@example.test','Nhân viên A','0000000003'),
 (assigned,'demo-staff-2','staff2@example.test','Nhân viên B','0000000004') ON CONFLICT DO NOTHING;
 INSERT INTO operators(id,name,contact_phone) VALUES(op,'Nhà xe A','0000000011'),(op2,'Nhà xe B','0000000012') ON CONFLICT DO NOTHING;
 INSERT INTO operator_staff(id,operator_id,user_id,scope,can_manage_trips,can_review,can_confirm_seats,can_receive_money,can_refund,can_process_changes,can_update_trip) VALUES
 ('21000000-0000-0000-0000-000000000001',op,staff,'ALL_TRIPS',true,true,true,true,true,true,true),
 ('21000000-0000-0000-0000-000000000002',op2,assigned,'ASSIGNED_TRIPS',false,true,true,false,false,false,true) ON CONFLICT DO NOTHING;
 INSERT INTO locations(id,code,name) VALUES(loc1,'DEMO-ORIGIN','TP Hồ Chí Minh'),(loc2,'DEMO-DESTINATION','Nghệ An') ON CONFLICT DO NOTHING;
 INSERT INTO routes(id,origin_id,destination_id,name) VALUES(route,loc1,loc2,'TP Hồ Chí Minh – Nghệ An (demo)') ON CONFLICT DO NOTHING;
 FOR n IN 1..4 LOOP
  t := ('50000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid;
  policy := ('51000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid;
  pick := ('52000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid;
  dropoff := ('53000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid;
  INSERT INTO trips(id,operator_id,route_id,code,departure_at,sellable_capacity,base_fare_vnd)
   VALUES(t,CASE WHEN n=2 THEN op2 ELSE op END,route,'DEMO-TRIP-'||n,'2027-02-01 08:00:00+07'::timestamptz + n*interval '1 day',CASE WHEN n<3 THEN 40 ELSE 2 END,100000) ON CONFLICT DO NOTHING;
  INSERT INTO trip_stops(id,trip_id,sequence_no,name,address_text,can_pickup,can_dropoff) VALUES
   (pick,t,1,'Điểm đón demo','Địa chỉ đón giả lập',true,false),(dropoff,t,2,'Điểm trả demo','Địa chỉ trả giả lập',false,true) ON CONFLICT DO NOTHING;
  INSERT INTO trip_policies(id,trip_id,version_no,child_rules,luggage_rules,change_cancel_rules,allow_cash_on_board,allow_bank_transfer,prepay_required,created_by,published_at,payee_snapshot)
   VALUES(policy,t,1,'DEMO: mỗi hành khách dùng một chỗ','DEMO: dữ liệu mẫu không có hành lý','DEMO: cần nhân viên xem xét',n<>2,true,n=2,CASE WHEN n=2 THEN assigned ELSE staff END,CURRENT_TIMESTAMP,'{"demo":true}') ON CONFLICT DO NOTHING;
  UPDATE trips SET current_policy_id=policy,status='OPEN' WHERE id=t AND current_policy_id IS NULL;
  IF n=2 THEN
   INSERT INTO trip_staff(id,operator_id,staff_id,trip_id) VALUES('22000000-0000-0000-0000-000000000001',op2,'21000000-0000-0000-0000-000000000002',t) ON CONFLICT DO NOTHING;
  END IF;
  IF n>=3 THEN
   b := ('60000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid;
   IF EXISTS(SELECT 1 FROM bookings WHERE id=b) THEN CONTINUE; END IF;
   rev := ('61000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid;
   review := ('62000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid;
   quote := ('63000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid;
   seats := n-2;
   INSERT INTO bookings(id,owner_id,trip_id,code) VALUES(b,CASE WHEN n=3 THEN u1 ELSE u2 END,t,'DEMO-BOOKING-'||n);
   INSERT INTO booking_revisions(id,booking_id,trip_id,revision_no,policy_id,pickup_stop_id,dropoff_stop_id,contact_name,contact_phone,seat_count,stop_snapshot,submitted_by,submitted_at)
    VALUES(rev,b,t,1,policy,pick,dropoff,'Khách demo','0000000001',seats,'{"pickup":"Địa chỉ đón giả lập","dropoff":"Địa chỉ trả giả lập"}',CASE WHEN n=3 THEN u1 ELSE u2 END,CURRENT_TIMESTAMP);
   INSERT INTO passengers(id,revision_id,sequence_no,display_name,is_booker)
    SELECT ('64000000-0000-0000-0000-'||lpad((n*10+s)::text,12,'0'))::uuid,rev,s,'Hành khách demo '||s,s=1 FROM generate_series(1,seats) s;
   INSERT INTO booking_reviews(id,revision_id,reviewed_by,review_no,decision) VALUES(review,rev,staff,1,'ACCEPTED');
   INSERT INTO quotes(id,booking_id,revision_id,review_id,version_no,total_vnd,prepay_vnd,terms_snapshot,created_by,status,offered_at)
    VALUES(quote,b,rev,review,1,seats*100000,0,'{"demo":true,"cashOnBoard":true}',staff,'OFFERED',CURRENT_TIMESTAMP);
   INSERT INTO quote_lines(id,quote_id,line_no,kind,description,amount_vnd) VALUES(('65000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid,quote,1,'FARE','Giá vé demo',seats*100000);
   INSERT INTO quote_acceptances(id,quote_id,accepted_by,accepted_at) VALUES(('66000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid,quote,CASE WHEN n=3 THEN u1 ELSE u2 END,CURRENT_TIMESTAMP);
   INSERT INTO charge_entries(id,booking_id,delta_vnd,kind,quote_id,reason,created_by) VALUES(('67000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid,b,seats*100000,'INITIAL_QUOTE',quote,'Giá demo đã đồng ý',CASE WHEN n=3 THEN u1 ELSE u2 END);
   INSERT INTO seat_allocations(id,booking_id,trip_id,revision_id,quote_id,seat_count,confirmation_code,confirmed_by,confirmed_at)
    VALUES(('68000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid,b,t,rev,quote,seats,'DEMO-CONFIRM-'||n,staff,CURRENT_TIMESTAMP);
   UPDATE bookings SET current_revision_id=rev,current_quote_id=quote,status='CONFIRMED' WHERE id=b;
  END IF;
 END LOOP;
END $$;

