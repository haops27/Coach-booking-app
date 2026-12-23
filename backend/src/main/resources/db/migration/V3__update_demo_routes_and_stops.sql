-- Conditional data migration: updates existing demo fixtures to distinct real Vietnamese routes
-- and real bus station pickup/dropoff points without affecting clean or non-demo databases.
DO $$
DECLARE
  loc_hcm uuid := '30000000-0000-0000-0000-000000000001';
  loc_na  uuid := '30000000-0000-0000-0000-000000000002';
  loc_hn  uuid := '30000000-0000-0000-0000-000000000003';
  loc_dn  uuid := '30000000-0000-0000-0000-000000000004';
  loc_ct  uuid := '30000000-0000-0000-0000-000000000005';
  loc_nt  uuid := '30000000-0000-0000-0000-000000000006';
  loc_dl  uuid := '30000000-0000-0000-0000-000000000007';
  loc_hue uuid := '30000000-0000-0000-0000-000000000008';

  route_hcm_na uuid := '40000000-0000-0000-0000-000000000001';
  route_hn_dn  uuid := '40000000-0000-0000-0000-000000000002';
  route_ct_nt  uuid := '40000000-0000-0000-0000-000000000003';
  route_dl_hue uuid := '40000000-0000-0000-0000-000000000004';
BEGIN
  IF NOT EXISTS (SELECT 1 FROM trips WHERE id = '50000000-0000-0000-0000-000000000001') THEN
    RETURN;
  END IF;

  INSERT INTO locations (id, code, name) VALUES
    (loc_hcm, 'DEMO-ORIGIN',      'TP Hồ Chí Minh'),
    (loc_na,  'DEMO-DESTINATION', 'Nghệ An'),
    (loc_hn,  'DEMO-HN',          'Hà Nội'),
    (loc_dn,  'DEMO-DN',          'Đà Nẵng'),
    (loc_ct,  'DEMO-CT',          'Cần Thơ'),
    (loc_nt,  'DEMO-NT',          'Nha Trang'),
    (loc_dl,  'DEMO-DL',          'Đà Lạt'),
    (loc_hue, 'DEMO-HUE',         'Huế')
  ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name;

  INSERT INTO routes (id, origin_id, destination_id, name) VALUES
    (route_hcm_na, loc_hcm, loc_na,  'TP Hồ Chí Minh – Nghệ An'),
    (route_hn_dn,  loc_hn,  loc_dn,  'Hà Nội – Đà Nẵng'),
    (route_ct_nt,  loc_ct,  loc_nt,  'Cần Thơ – Nha Trang'),
    (route_dl_hue, loc_dl,  loc_hue, 'Đà Lạt – Huế')
  ON CONFLICT (id) DO UPDATE SET
    origin_id      = EXCLUDED.origin_id,
    destination_id = EXCLUDED.destination_id,
    name           = EXCLUDED.name;

  -- DEMO-TRIP-1 keeps TP Hồ Chí Minh -> Nghệ An; DEMO-TRIP-2..4 move to other cities.
  UPDATE trips SET route_id = route_hcm_na WHERE id = '50000000-0000-0000-0000-000000000001';
  UPDATE trips SET route_id = route_hn_dn  WHERE id = '50000000-0000-0000-0000-000000000002';
  UPDATE trips SET route_id = route_ct_nt  WHERE id = '50000000-0000-0000-0000-000000000003';
  UPDATE trips SET route_id = route_dl_hue WHERE id = '50000000-0000-0000-0000-000000000004';

  -- Update demo pickup/dropoff stops to real bus stations and addresses.
  UPDATE trip_stops SET
    name = 'Bến xe Miền Đông mới',
    address_text = '501 Hoàng Hữu Nam, P. Long Bình, TP. Thủ Đức, TP. Hồ Chí Minh'
  WHERE id = '52000000-0000-0000-0000-000000000001';
  UPDATE trip_stops SET
    name = 'Bến xe Bắc Vinh',
    address_text = 'Xã Nghi Kim, TP. Vinh, Nghệ An'
  WHERE id = '53000000-0000-0000-0000-000000000001';

  UPDATE trip_stops SET
    name = 'Bến xe Giáp Bát',
    address_text = 'Km6 Giải Phóng, P. Giáp Bát, Q. Hoàng Mai, Hà Nội'
  WHERE id = '52000000-0000-0000-0000-000000000002';
  UPDATE trip_stops SET
    name = 'Bến xe Trung tâm Đà Nẵng',
    address_text = '185 Tôn Đức Thắng, P. Hòa Minh, Q. Liên Chiểu, Đà Nẵng'
  WHERE id = '53000000-0000-0000-0000-000000000002';

  UPDATE trip_stops SET
    name = 'Bến xe Trung tâm Cần Thơ',
    address_text = 'Quốc lộ 1A, P. Hưng Thạnh, Q. Cái Răng, Cần Thơ'
  WHERE id = '52000000-0000-0000-0000-000000000003';
  UPDATE trip_stops SET
    name = 'Bến xe Phía Nam Nha Trang',
    address_text = 'Đường 23/10, Xã Diên An, H. Diên Khánh, Khánh Hòa'
  WHERE id = '53000000-0000-0000-0000-000000000003';

  UPDATE trip_stops SET
    name = 'Bến xe Liên tỉnh Đà Lạt',
    address_text = '01 Tô Hiến Thành, P. 3, TP. Đà Lạt, Lâm Đồng'
  WHERE id = '52000000-0000-0000-0000-000000000004';
  UPDATE trip_stops SET
    name = 'Bến xe Phía Nam Huế',
    address_text = '97 An Dương Vương, P. An Đông, TP. Huế, Thừa Thiên Huế'
  WHERE id = '53000000-0000-0000-0000-000000000004';
END $$;
