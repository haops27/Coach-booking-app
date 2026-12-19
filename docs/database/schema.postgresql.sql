-- Reference schema for PostgreSQL. Empty dedicated database only.

-- All tables use RESTRICT/default NO ACTION, never cascade financial history.

-- UUID supplied by application; no extension required. See DATABASE_DESIGN.md for service guards.

BEGIN;

CREATE TABLE users (
  id uuid PRIMARY KEY,
  auth_subject text NOT NULL,
  email_normalized text NOT NULL,
  display_name text NOT NULL,
  phone text NOT NULL,
  status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','LOCKED','DISABLED')),
  row_version integer NOT NULL DEFAULT 1 CHECK (row_version > 0),
  updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (auth_subject),
  UNIQUE (email_normalized)
);

CREATE TABLE operators (
  id uuid PRIMARY KEY,
  name text NOT NULL,
  contact_phone text NOT NULL,
  status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','SUSPENDED')),
  row_version integer NOT NULL DEFAULT 1 CHECK (row_version > 0),
  updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE operator_staff (
  id uuid PRIMARY KEY,
  operator_id uuid NOT NULL,
  user_id uuid NOT NULL,
  scope text NOT NULL CHECK (scope IN ('ALL_TRIPS','ASSIGNED_TRIPS')),
  can_manage_trips boolean NOT NULL DEFAULT false,
  can_review boolean NOT NULL DEFAULT false,
  can_confirm_seats boolean NOT NULL DEFAULT false,
  can_receive_money boolean NOT NULL DEFAULT false,
  can_refund boolean NOT NULL DEFAULT false,
  can_process_changes boolean NOT NULL DEFAULT false,
  can_update_trip boolean NOT NULL DEFAULT false,
  status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','REVOKED')),
  row_version integer NOT NULL DEFAULT 1 CHECK (row_version > 0),
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (operator_id, user_id),
  UNIQUE (id, operator_id)
);

CREATE TABLE locations (
  id uuid PRIMARY KEY,
  code text NOT NULL,
  name text NOT NULL,
  parent_id uuid,
  status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (code),
  CHECK (parent_id IS NULL OR parent_id <> id)
);

CREATE TABLE routes (
  id uuid PRIMARY KEY,
  origin_id uuid NOT NULL,
  destination_id uuid NOT NULL,
  name text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CHECK (origin_id <> destination_id),
  UNIQUE (origin_id, destination_id)
);

CREATE TABLE trips (
  id uuid PRIMARY KEY,
  operator_id uuid NOT NULL,
  route_id uuid NOT NULL,
  code text NOT NULL,
  departure_at timestamptz NOT NULL,
  arrival_estimate_at timestamptz,
  sellable_capacity integer NOT NULL CHECK (sellable_capacity > 0),
  base_fare_vnd bigint NOT NULL,
  current_policy_id uuid,
  status text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','OPEN','CLOSED','DEPARTED','COMPLETED','CANCELLED')),
  row_version integer NOT NULL DEFAULT 1 CHECK (row_version > 0),
  updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (code),
  UNIQUE (id, operator_id),
  CHECK (base_fare_vnd >= 0),
  CHECK (arrival_estimate_at IS NULL OR arrival_estimate_at >= departure_at)
);

CREATE TABLE trip_staff (
  id uuid PRIMARY KEY,
  operator_id uuid NOT NULL,
  staff_id uuid NOT NULL,
  trip_id uuid NOT NULL,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (staff_id, trip_id)
);

CREATE TABLE trip_stops (
  id uuid PRIMARY KEY,
  trip_id uuid NOT NULL,
  sequence_no integer NOT NULL CHECK (sequence_no > 0),
  name text NOT NULL,
  address_text text NOT NULL,
  can_pickup boolean NOT NULL DEFAULT false,
  can_dropoff boolean NOT NULL DEFAULT false,
  planned_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (trip_id, sequence_no),
  UNIQUE (id, trip_id),
  CHECK (can_pickup OR can_dropoff)
);

CREATE TABLE trip_policies (
  id uuid PRIMARY KEY,
  trip_id uuid NOT NULL,
  version_no integer NOT NULL CHECK (version_no > 0),
  child_rules text NOT NULL,
  luggage_rules text NOT NULL,
  change_cancel_rules text NOT NULL,
  allow_cash_on_board boolean NOT NULL,
  allow_bank_transfer boolean NOT NULL,
  prepay_required boolean NOT NULL,
  payee_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_by uuid NOT NULL,
  published_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (trip_id, version_no),
  UNIQUE (id, trip_id),
  CHECK (allow_cash_on_board OR allow_bank_transfer)
);

CREATE TABLE travel_plans (
  id uuid PRIMARY KEY,
  owner_id uuid NOT NULL,
  origin_id uuid NOT NULL,
  destination_id uuid NOT NULL,
  expected_date date,
  expected_people integer CHECK (expected_people > 0),
  status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','DELETED')),
  row_version integer NOT NULL DEFAULT 1 CHECK (row_version > 0),
  updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CHECK (origin_id <> destination_id)
);

CREATE TABLE travel_groups (
  id uuid PRIMARY KEY,
  owner_id uuid NOT NULL,
  destination_id uuid NOT NULL,
  name text NOT NULL,
  expected_date date,
  meeting_point text,
  invite_code_hash text NOT NULL,
  status text NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','CLOSED')),
  row_version integer NOT NULL DEFAULT 1 CHECK (row_version > 0),
  updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (invite_code_hash)
);

CREATE TABLE group_members (
  id uuid PRIMARY KEY,
  group_id uuid NOT NULL,
  user_id uuid NOT NULL,
  status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','LEFT')),
  left_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (group_id, user_id)
);

CREATE TABLE bookings (
  id uuid PRIMARY KEY,
  owner_id uuid NOT NULL,
  trip_id uuid NOT NULL,
  group_id uuid,
  plan_id uuid,
  code text NOT NULL,
  current_revision_id uuid,
  current_quote_id uuid,
  status text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','PENDING_REVIEW','NEEDS_EDIT','WAITING_CUSTOMER','WAITING_CONFIRMATION','CONFIRMED','REJECTED','CANCELLED','COMPLETED')),
  row_version integer NOT NULL DEFAULT 1 CHECK (row_version > 0),
  updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (code),
  UNIQUE (id, trip_id)
);

CREATE TABLE booking_revisions (
  id uuid PRIMARY KEY,
  booking_id uuid NOT NULL,
  trip_id uuid NOT NULL,
  revision_no integer NOT NULL CHECK (revision_no > 0),
  policy_id uuid NOT NULL,
  pickup_stop_id uuid NOT NULL,
  dropoff_stop_id uuid NOT NULL,
  contact_name text NOT NULL,
  contact_phone text NOT NULL,
  seat_count integer NOT NULL CHECK (seat_count > 0),
  stop_snapshot jsonb NOT NULL,
  submitted_by uuid NOT NULL,
  submitted_at timestamptz NOT NULL,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (booking_id, revision_no),
  UNIQUE (id, booking_id),
  UNIQUE (id, booking_id, seat_count),
  CHECK (pickup_stop_id <> dropoff_stop_id)
);

CREATE TABLE passengers (
  id uuid PRIMARY KEY,
  revision_id uuid NOT NULL,
  sequence_no integer NOT NULL CHECK (sequence_no > 0),
  display_name text NOT NULL,
  age_band text,
  is_booker boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (revision_id, sequence_no)
);

CREATE TABLE luggage_items (
  id uuid PRIMARY KEY,
  revision_id uuid NOT NULL,
  item_no integer NOT NULL CHECK (item_no > 0),
  piece_count integer NOT NULL CHECK (piece_count > 0),
  description text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (revision_id, item_no),
  UNIQUE (id, revision_id)
);

CREATE TABLE booking_reviews (
  id uuid PRIMARY KEY,
  revision_id uuid NOT NULL,
  reviewed_by uuid NOT NULL,
  review_no integer NOT NULL CHECK (review_no > 0),
  decision text NOT NULL CHECK (decision IN ('ACCEPTED','NEEDS_EDIT','REJECTED')),
  reason text,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (revision_id, review_no),
  UNIQUE (id, revision_id)
);

CREATE TABLE luggage_decisions (
  id uuid PRIMARY KEY,
  review_id uuid NOT NULL,
  revision_id uuid NOT NULL,
  luggage_item_id uuid NOT NULL,
  accepted_pieces integer NOT NULL CHECK (accepted_pieces >= 0),
  decision text NOT NULL CHECK (decision IN ('ACCEPTED','PARTIAL','REJECTED')),
  note text,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (review_id, luggage_item_id)
);

CREATE TABLE quotes (
  id uuid PRIMARY KEY,
  booking_id uuid NOT NULL,
  revision_id uuid NOT NULL,
  review_id uuid NOT NULL,
  version_no integer NOT NULL CHECK (version_no > 0),
  total_vnd bigint,
  prepay_vnd bigint,
  terms_snapshot jsonb NOT NULL,
  created_by uuid NOT NULL,
  status text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','OFFERED','SUPERSEDED','WITHDRAWN')),
  offered_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (booking_id, version_no),
  UNIQUE (id, booking_id),
  CHECK (total_vnd IS NULL OR total_vnd >= 0),
  CHECK (prepay_vnd IS NULL OR prepay_vnd >= 0),
  CHECK (prepay_vnd IS NULL OR total_vnd IS NULL OR prepay_vnd <= total_vnd),
  CHECK (status = 'DRAFT' OR (total_vnd IS NOT NULL AND prepay_vnd IS NOT NULL))
);

CREATE TABLE quote_lines (
  id uuid PRIMARY KEY,
  quote_id uuid NOT NULL,
  line_no integer NOT NULL CHECK (line_no > 0),
  kind text NOT NULL CHECK (kind IN ('FARE','SURCHARGE','LUGGAGE')),
  description text NOT NULL,
  amount_vnd bigint,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (quote_id, line_no),
  CHECK (amount_vnd IS NULL OR amount_vnd >= 0)
);

CREATE TABLE quote_acceptances (
  id uuid PRIMARY KEY,
  quote_id uuid NOT NULL,
  accepted_by uuid NOT NULL,
  accepted_at timestamptz NOT NULL,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (quote_id)
);

CREATE TABLE seat_allocations (
  id uuid PRIMARY KEY,
  booking_id uuid NOT NULL,
  trip_id uuid NOT NULL,
  revision_id uuid NOT NULL,
  quote_id uuid NOT NULL,
  seat_count integer NOT NULL CHECK (seat_count > 0),
  confirmation_code text NOT NULL,
  status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','RELEASED','CONSUMED')),
  confirmed_by uuid NOT NULL,
  confirmed_at timestamptz NOT NULL,
  released_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (booking_id),
  UNIQUE (confirmation_code)
);

CREATE TABLE change_requests (
  id uuid PRIMARY KEY,
  booking_id uuid NOT NULL,
  requested_by uuid NOT NULL,
  kind text NOT NULL CHECK (kind IN ('CHANGE','CANCEL','OPERATOR_CANCEL')),
  reason text NOT NULL,
  accepted_proposal_id uuid,
  status text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','WAITING_CUSTOMER','ACCEPTED','REJECTED','WITHDRAWN')),
  resolved_by uuid,
  resolved_at timestamptz,
  row_version integer NOT NULL DEFAULT 1 CHECK (row_version > 0),
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (id, booking_id)
);

CREATE TABLE change_proposals (
  id uuid PRIMARY KEY,
  change_request_id uuid NOT NULL,
  version_no integer NOT NULL CHECK (version_no > 0),
  replacement_booking_id uuid,
  replacement_quote_id uuid,
  cancellation_fee_vnd bigint NOT NULL,
  refund_estimate_vnd bigint NOT NULL,
  terms text NOT NULL,
  created_by uuid NOT NULL,
  accepted_by uuid,
  accepted_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (change_request_id, version_no),
  UNIQUE (id, change_request_id),
  CHECK (cancellation_fee_vnd >= 0 AND refund_estimate_vnd >= 0),
  CHECK ((accepted_by IS NULL) = (accepted_at IS NULL)),
  CHECK ((replacement_booking_id IS NULL) = (replacement_quote_id IS NULL))
);

CREATE TABLE payment_claims (
  id uuid PRIMARY KEY,
  booking_id uuid NOT NULL,
  claimed_by uuid NOT NULL,
  claimed_vnd bigint NOT NULL,
  claimed_paid_at timestamptz NOT NULL,
  reference_text text NOT NULL,
  status text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','NEEDS_REVIEW','MATCHED','REJECTED')),
  review_note text,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CHECK (claimed_vnd > 0)
);

CREATE TABLE payment_receipts (
  id uuid PRIMARY KEY,
  operator_id uuid NOT NULL,
  original_booking_id uuid NOT NULL,
  claim_id uuid,
  amount_vnd bigint NOT NULL,
  method text NOT NULL CHECK (method IN ('BANK_TRANSFER','CASH')),
  dedupe_reference text NOT NULL,
  received_at timestamptz NOT NULL,
  confirmed_by uuid NOT NULL,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CHECK (amount_vnd > 0),
  UNIQUE (operator_id, method, dedupe_reference),
  UNIQUE (claim_id)
);

CREATE TABLE charge_entries (
  id uuid PRIMARY KEY,
  booking_id uuid NOT NULL,
  delta_vnd bigint NOT NULL,
  kind text NOT NULL CHECK (kind IN ('INITIAL_QUOTE','QUOTE_ADJUSTMENT','CANCEL_ADJUSTMENT','CHANGE_ADJUSTMENT')),
  quote_id uuid,
  change_request_id uuid,
  reason text NOT NULL,
  created_by uuid NOT NULL,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE refund_obligations (
  id uuid PRIMARY KEY,
  booking_id uuid NOT NULL,
  change_request_id uuid,
  authorized_vnd bigint NOT NULL,
  reason text NOT NULL,
  authorized_by uuid NOT NULL,
  status text NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','CLOSED','VOID')),
  row_version integer NOT NULL DEFAULT 1 CHECK (row_version > 0),
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CHECK (authorized_vnd > 0),
  UNIQUE (change_request_id)
);

CREATE TABLE refund_payments (
  id uuid PRIMARY KEY,
  obligation_id uuid NOT NULL,
  operator_id uuid NOT NULL,
  amount_vnd bigint NOT NULL,
  method text NOT NULL CHECK (method IN ('BANK_TRANSFER','CASH')),
  dedupe_reference text NOT NULL,
  recipient_snapshot jsonb NOT NULL,
  paid_at timestamptz NOT NULL,
  confirmed_by uuid NOT NULL,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CHECK (amount_vnd > 0),
  UNIQUE (operator_id, method, dedupe_reference)
);

CREATE TABLE fund_postings (
  id uuid PRIMARY KEY,
  receipt_id uuid NOT NULL,
  booking_id uuid NOT NULL,
  delta_vnd bigint NOT NULL,
  kind text NOT NULL CHECK (kind IN ('ALLOCATE','TRANSFER_IN','TRANSFER_OUT','REFUND')),
  movement_key uuid,
  change_request_id uuid,
  refund_payment_id uuid,
  created_by uuid NOT NULL,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CHECK (delta_vnd <> 0),
  CHECK ((kind IN ('ALLOCATE','TRANSFER_IN') AND delta_vnd > 0) OR (kind IN ('TRANSFER_OUT','REFUND') AND delta_vnd < 0)),
  CHECK ((kind IN ('TRANSFER_IN','TRANSFER_OUT')) = (movement_key IS NOT NULL)),
  CHECK ((kind = 'REFUND') = (refund_payment_id IS NOT NULL)),
  CHECK (kind NOT IN ('TRANSFER_IN','TRANSFER_OUT') OR change_request_id IS NOT NULL)
);

CREATE TABLE trip_updates (
  id uuid PRIMARY KEY,
  trip_id uuid NOT NULL,
  created_by uuid NOT NULL,
  kind text NOT NULL CHECK (kind IN ('SCHEDULE','PICKUP','DELAY','INCIDENT','DEPARTED','COMPLETED','CANCELLED','CORRECTION')),
  message text NOT NULL,
  arrival_estimate_at timestamptz,
  corrects_update_id uuid,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CHECK (corrects_update_id IS NULL OR corrects_update_id <> id)
);

CREATE TABLE operation_requests (
  id uuid PRIMARY KEY,
  actor_id uuid NOT NULL,
  operation_type text NOT NULL,
  client_key text NOT NULL,
  payload_hash text NOT NULL,
  status text NOT NULL DEFAULT 'PROCESSING' CHECK (status IN ('PROCESSING','SUCCEEDED','FAILED')),
  result_payload jsonb,
  completed_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (actor_id, operation_type, client_key)
);

CREATE TABLE audit_events (
  id uuid PRIMARY KEY,
  actor_id uuid,
  operation_id uuid,
  action text NOT NULL,
  entity_type text NOT NULL,
  entity_id uuid NOT NULL,
  before_data jsonb,
  after_data jsonb,
  created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE operator_staff ADD CONSTRAINT fk_001 FOREIGN KEY (operator_id) REFERENCES operators(id);

ALTER TABLE operator_staff ADD CONSTRAINT fk_002 FOREIGN KEY (user_id) REFERENCES users(id);

ALTER TABLE locations ADD CONSTRAINT fk_003 FOREIGN KEY (parent_id) REFERENCES locations(id);

ALTER TABLE routes ADD CONSTRAINT fk_004 FOREIGN KEY (origin_id) REFERENCES locations(id);

ALTER TABLE routes ADD CONSTRAINT fk_005 FOREIGN KEY (destination_id) REFERENCES locations(id);

ALTER TABLE trips ADD CONSTRAINT fk_006 FOREIGN KEY (operator_id) REFERENCES operators(id);

ALTER TABLE trips ADD CONSTRAINT fk_007 FOREIGN KEY (route_id) REFERENCES routes(id);

ALTER TABLE trips ADD CONSTRAINT fk_008 FOREIGN KEY (current_policy_id) REFERENCES trip_policies(id);

ALTER TABLE trip_staff ADD CONSTRAINT fk_009 FOREIGN KEY (operator_id) REFERENCES operators(id);

ALTER TABLE trip_staff ADD CONSTRAINT fk_010 FOREIGN KEY (staff_id) REFERENCES operator_staff(id);

ALTER TABLE trip_staff ADD CONSTRAINT fk_011 FOREIGN KEY (trip_id) REFERENCES trips(id);

ALTER TABLE trip_stops ADD CONSTRAINT fk_012 FOREIGN KEY (trip_id) REFERENCES trips(id);

ALTER TABLE trip_policies ADD CONSTRAINT fk_013 FOREIGN KEY (trip_id) REFERENCES trips(id);

ALTER TABLE trip_policies ADD CONSTRAINT fk_014 FOREIGN KEY (created_by) REFERENCES users(id);

ALTER TABLE travel_plans ADD CONSTRAINT fk_015 FOREIGN KEY (owner_id) REFERENCES users(id);

ALTER TABLE travel_plans ADD CONSTRAINT fk_016 FOREIGN KEY (origin_id) REFERENCES locations(id);

ALTER TABLE travel_plans ADD CONSTRAINT fk_017 FOREIGN KEY (destination_id) REFERENCES locations(id);

ALTER TABLE travel_groups ADD CONSTRAINT fk_018 FOREIGN KEY (owner_id) REFERENCES users(id);

ALTER TABLE travel_groups ADD CONSTRAINT fk_019 FOREIGN KEY (destination_id) REFERENCES locations(id);

ALTER TABLE group_members ADD CONSTRAINT fk_020 FOREIGN KEY (group_id) REFERENCES travel_groups(id);

ALTER TABLE group_members ADD CONSTRAINT fk_021 FOREIGN KEY (user_id) REFERENCES users(id);

ALTER TABLE bookings ADD CONSTRAINT fk_022 FOREIGN KEY (owner_id) REFERENCES users(id);

ALTER TABLE bookings ADD CONSTRAINT fk_023 FOREIGN KEY (trip_id) REFERENCES trips(id);

ALTER TABLE bookings ADD CONSTRAINT fk_024 FOREIGN KEY (group_id) REFERENCES travel_groups(id);

ALTER TABLE bookings ADD CONSTRAINT fk_025 FOREIGN KEY (plan_id) REFERENCES travel_plans(id);

ALTER TABLE bookings ADD CONSTRAINT fk_026 FOREIGN KEY (current_revision_id) REFERENCES booking_revisions(id);

ALTER TABLE bookings ADD CONSTRAINT fk_027 FOREIGN KEY (current_quote_id) REFERENCES quotes(id);

ALTER TABLE booking_revisions ADD CONSTRAINT fk_028 FOREIGN KEY (booking_id) REFERENCES bookings(id);

ALTER TABLE booking_revisions ADD CONSTRAINT fk_029 FOREIGN KEY (trip_id) REFERENCES trips(id);

ALTER TABLE booking_revisions ADD CONSTRAINT fk_030 FOREIGN KEY (policy_id) REFERENCES trip_policies(id);

ALTER TABLE booking_revisions ADD CONSTRAINT fk_031 FOREIGN KEY (pickup_stop_id) REFERENCES trip_stops(id);

ALTER TABLE booking_revisions ADD CONSTRAINT fk_032 FOREIGN KEY (dropoff_stop_id) REFERENCES trip_stops(id);

ALTER TABLE booking_revisions ADD CONSTRAINT fk_033 FOREIGN KEY (submitted_by) REFERENCES users(id);

ALTER TABLE passengers ADD CONSTRAINT fk_034 FOREIGN KEY (revision_id) REFERENCES booking_revisions(id);

ALTER TABLE luggage_items ADD CONSTRAINT fk_035 FOREIGN KEY (revision_id) REFERENCES booking_revisions(id);

ALTER TABLE booking_reviews ADD CONSTRAINT fk_036 FOREIGN KEY (revision_id) REFERENCES booking_revisions(id);

ALTER TABLE booking_reviews ADD CONSTRAINT fk_037 FOREIGN KEY (reviewed_by) REFERENCES users(id);

ALTER TABLE luggage_decisions ADD CONSTRAINT fk_038 FOREIGN KEY (review_id) REFERENCES booking_reviews(id);

ALTER TABLE luggage_decisions ADD CONSTRAINT fk_039 FOREIGN KEY (revision_id) REFERENCES booking_revisions(id);

ALTER TABLE luggage_decisions ADD CONSTRAINT fk_040 FOREIGN KEY (luggage_item_id) REFERENCES luggage_items(id);

ALTER TABLE quotes ADD CONSTRAINT fk_041 FOREIGN KEY (booking_id) REFERENCES bookings(id);

ALTER TABLE quotes ADD CONSTRAINT fk_042 FOREIGN KEY (revision_id) REFERENCES booking_revisions(id);

ALTER TABLE quotes ADD CONSTRAINT fk_043 FOREIGN KEY (review_id) REFERENCES booking_reviews(id);

ALTER TABLE quotes ADD CONSTRAINT fk_044 FOREIGN KEY (created_by) REFERENCES users(id);

ALTER TABLE quote_lines ADD CONSTRAINT fk_045 FOREIGN KEY (quote_id) REFERENCES quotes(id);

ALTER TABLE quote_acceptances ADD CONSTRAINT fk_046 FOREIGN KEY (quote_id) REFERENCES quotes(id);

ALTER TABLE quote_acceptances ADD CONSTRAINT fk_047 FOREIGN KEY (accepted_by) REFERENCES users(id);

ALTER TABLE seat_allocations ADD CONSTRAINT fk_048 FOREIGN KEY (booking_id) REFERENCES bookings(id);

ALTER TABLE seat_allocations ADD CONSTRAINT fk_049 FOREIGN KEY (trip_id) REFERENCES trips(id);

ALTER TABLE seat_allocations ADD CONSTRAINT fk_050 FOREIGN KEY (revision_id) REFERENCES booking_revisions(id);

ALTER TABLE seat_allocations ADD CONSTRAINT fk_051 FOREIGN KEY (quote_id) REFERENCES quotes(id);

ALTER TABLE seat_allocations ADD CONSTRAINT fk_052 FOREIGN KEY (confirmed_by) REFERENCES users(id);

ALTER TABLE change_requests ADD CONSTRAINT fk_053 FOREIGN KEY (booking_id) REFERENCES bookings(id);

ALTER TABLE change_requests ADD CONSTRAINT fk_054 FOREIGN KEY (requested_by) REFERENCES users(id);

ALTER TABLE change_requests ADD CONSTRAINT fk_055 FOREIGN KEY (accepted_proposal_id) REFERENCES change_proposals(id);

ALTER TABLE change_requests ADD CONSTRAINT fk_056 FOREIGN KEY (resolved_by) REFERENCES users(id);

ALTER TABLE change_proposals ADD CONSTRAINT fk_057 FOREIGN KEY (change_request_id) REFERENCES change_requests(id);

ALTER TABLE change_proposals ADD CONSTRAINT fk_058 FOREIGN KEY (replacement_booking_id) REFERENCES bookings(id);

ALTER TABLE change_proposals ADD CONSTRAINT fk_059 FOREIGN KEY (replacement_quote_id) REFERENCES quotes(id);

ALTER TABLE change_proposals ADD CONSTRAINT fk_060 FOREIGN KEY (created_by) REFERENCES users(id);

ALTER TABLE change_proposals ADD CONSTRAINT fk_061 FOREIGN KEY (accepted_by) REFERENCES users(id);

ALTER TABLE payment_claims ADD CONSTRAINT fk_062 FOREIGN KEY (booking_id) REFERENCES bookings(id);

ALTER TABLE payment_claims ADD CONSTRAINT fk_063 FOREIGN KEY (claimed_by) REFERENCES users(id);

ALTER TABLE payment_receipts ADD CONSTRAINT fk_064 FOREIGN KEY (operator_id) REFERENCES operators(id);

ALTER TABLE payment_receipts ADD CONSTRAINT fk_065 FOREIGN KEY (original_booking_id) REFERENCES bookings(id);

ALTER TABLE payment_receipts ADD CONSTRAINT fk_066 FOREIGN KEY (claim_id) REFERENCES payment_claims(id);

ALTER TABLE payment_receipts ADD CONSTRAINT fk_067 FOREIGN KEY (confirmed_by) REFERENCES users(id);

ALTER TABLE charge_entries ADD CONSTRAINT fk_068 FOREIGN KEY (booking_id) REFERENCES bookings(id);

ALTER TABLE charge_entries ADD CONSTRAINT fk_069 FOREIGN KEY (quote_id) REFERENCES quotes(id);

ALTER TABLE charge_entries ADD CONSTRAINT fk_070 FOREIGN KEY (change_request_id) REFERENCES change_requests(id);

ALTER TABLE charge_entries ADD CONSTRAINT fk_071 FOREIGN KEY (created_by) REFERENCES users(id);

ALTER TABLE refund_obligations ADD CONSTRAINT fk_072 FOREIGN KEY (booking_id) REFERENCES bookings(id);

ALTER TABLE refund_obligations ADD CONSTRAINT fk_073 FOREIGN KEY (change_request_id) REFERENCES change_requests(id);

ALTER TABLE refund_obligations ADD CONSTRAINT fk_074 FOREIGN KEY (authorized_by) REFERENCES users(id);

ALTER TABLE refund_payments ADD CONSTRAINT fk_075 FOREIGN KEY (obligation_id) REFERENCES refund_obligations(id);

ALTER TABLE refund_payments ADD CONSTRAINT fk_076 FOREIGN KEY (operator_id) REFERENCES operators(id);

ALTER TABLE refund_payments ADD CONSTRAINT fk_077 FOREIGN KEY (confirmed_by) REFERENCES users(id);

ALTER TABLE fund_postings ADD CONSTRAINT fk_078 FOREIGN KEY (receipt_id) REFERENCES payment_receipts(id);

ALTER TABLE fund_postings ADD CONSTRAINT fk_079 FOREIGN KEY (booking_id) REFERENCES bookings(id);

ALTER TABLE fund_postings ADD CONSTRAINT fk_080 FOREIGN KEY (change_request_id) REFERENCES change_requests(id);

ALTER TABLE fund_postings ADD CONSTRAINT fk_081 FOREIGN KEY (refund_payment_id) REFERENCES refund_payments(id);

ALTER TABLE fund_postings ADD CONSTRAINT fk_082 FOREIGN KEY (created_by) REFERENCES users(id);

ALTER TABLE trip_updates ADD CONSTRAINT fk_083 FOREIGN KEY (trip_id) REFERENCES trips(id);

ALTER TABLE trip_updates ADD CONSTRAINT fk_084 FOREIGN KEY (created_by) REFERENCES users(id);

ALTER TABLE trip_updates ADD CONSTRAINT fk_085 FOREIGN KEY (corrects_update_id) REFERENCES trip_updates(id);

ALTER TABLE operation_requests ADD CONSTRAINT fk_086 FOREIGN KEY (actor_id) REFERENCES users(id);

ALTER TABLE audit_events ADD CONSTRAINT fk_087 FOREIGN KEY (actor_id) REFERENCES users(id);

ALTER TABLE audit_events ADD CONSTRAINT fk_088 FOREIGN KEY (operation_id) REFERENCES operation_requests(id);

ALTER TABLE trips ADD CONSTRAINT fkc_001 FOREIGN KEY (current_policy_id, id) REFERENCES trip_policies(id, trip_id);

ALTER TABLE trip_staff ADD CONSTRAINT fkc_002 FOREIGN KEY (staff_id, operator_id) REFERENCES operator_staff(id, operator_id);

ALTER TABLE trip_staff ADD CONSTRAINT fkc_003 FOREIGN KEY (trip_id, operator_id) REFERENCES trips(id, operator_id);

ALTER TABLE bookings ADD CONSTRAINT fkc_004 FOREIGN KEY (current_revision_id, id) REFERENCES booking_revisions(id, booking_id);

ALTER TABLE bookings ADD CONSTRAINT fkc_005 FOREIGN KEY (current_quote_id, id) REFERENCES quotes(id, booking_id);

ALTER TABLE booking_revisions ADD CONSTRAINT fkc_006 FOREIGN KEY (booking_id, trip_id) REFERENCES bookings(id, trip_id);

ALTER TABLE booking_revisions ADD CONSTRAINT fkc_007 FOREIGN KEY (policy_id, trip_id) REFERENCES trip_policies(id, trip_id);

ALTER TABLE booking_revisions ADD CONSTRAINT fkc_008 FOREIGN KEY (pickup_stop_id, trip_id) REFERENCES trip_stops(id, trip_id);

ALTER TABLE booking_revisions ADD CONSTRAINT fkc_009 FOREIGN KEY (dropoff_stop_id, trip_id) REFERENCES trip_stops(id, trip_id);

ALTER TABLE luggage_decisions ADD CONSTRAINT fkc_010 FOREIGN KEY (review_id, revision_id) REFERENCES booking_reviews(id, revision_id);

ALTER TABLE luggage_decisions ADD CONSTRAINT fkc_011 FOREIGN KEY (luggage_item_id, revision_id) REFERENCES luggage_items(id, revision_id);

ALTER TABLE quotes ADD CONSTRAINT fkc_012 FOREIGN KEY (revision_id, booking_id) REFERENCES booking_revisions(id, booking_id);

ALTER TABLE quotes ADD CONSTRAINT fkc_013 FOREIGN KEY (review_id, revision_id) REFERENCES booking_reviews(id, revision_id);

ALTER TABLE seat_allocations ADD CONSTRAINT fkc_014 FOREIGN KEY (booking_id, trip_id) REFERENCES bookings(id, trip_id);

ALTER TABLE seat_allocations ADD CONSTRAINT fkc_015 FOREIGN KEY (revision_id, booking_id, seat_count) REFERENCES booking_revisions(id, booking_id, seat_count);

ALTER TABLE seat_allocations ADD CONSTRAINT fkc_016 FOREIGN KEY (quote_id, booking_id) REFERENCES quotes(id, booking_id);

ALTER TABLE change_requests ADD CONSTRAINT fkc_017 FOREIGN KEY (accepted_proposal_id, id) REFERENCES change_proposals(id, change_request_id);

ALTER TABLE change_proposals ADD CONSTRAINT fkc_018 FOREIGN KEY (replacement_quote_id, replacement_booking_id) REFERENCES quotes(id, booking_id);

CREATE INDEX ix_trips_search ON trips(route_id, departure_at, status);

CREATE INDEX ix_bookings_owner ON bookings(owner_id, created_at DESC);

CREATE INDEX ix_bookings_trip_status ON bookings(trip_id, status);

CREATE INDEX ix_allocations_capacity ON seat_allocations(trip_id) WHERE status IN ('ACTIVE','CONSUMED');

CREATE UNIQUE INDEX uq_open_change ON change_requests(booking_id) WHERE status IN ('PENDING','WAITING_CUSTOMER');

CREATE UNIQUE INDEX uq_initial_charge ON charge_entries(booking_id) WHERE kind = 'INITIAL_QUOTE';

CREATE UNIQUE INDEX uq_receipt_allocation ON fund_postings(receipt_id) WHERE kind = 'ALLOCATE';

CREATE UNIQUE INDEX uq_transfer_side ON fund_postings(movement_key, receipt_id, kind) WHERE kind IN ('TRANSFER_IN','TRANSFER_OUT');

CREATE INDEX ix_funds_booking ON fund_postings(booking_id, receipt_id);

CREATE INDEX ix_audit_entity ON audit_events(entity_type, entity_id, created_at);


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


COMMIT;
