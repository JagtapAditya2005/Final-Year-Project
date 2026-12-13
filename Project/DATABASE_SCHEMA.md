# DATABASE_SCHEMA.md — PostgreSQL 18 Schema (Flyway V1–V7)

**Database:** `attendance_db` (PostgreSQL 18.7, `:5432`)  
**Migrations:** Flyway `V1` through `V7` (all 7 applied cleanly in `flyway_schema_history`).

---

## 1. Entity Groups & Table Summary (21 Domain Tables + Flyway History)

### Identity, Organization & Security
- **`users`** (`id`, `username`, `email`, `password_hash`, `role`, `enabled`, `created_at`, `updated_at`, `mobile_number`)
- **`departments`** *(V7)* (`id`, `code`, `name`, `description`, `active`, `created_at`, `updated_at`)
- **`designations`** *(V7)* (`id`, `code`, `name`, `description`, `active`, `created_at`, `updated_at`)
- **`staff_profiles`** (`id`, `user_id` FK->`users`, `staff_code` UNIQUE, `first_name`, `last_name`, `email` UNIQUE, `phone`, `department`, `designation`, `is_active`, `created_at`, `updated_at`, `department_id` FK->`departments`, `designation_id` FK->`designations`)
- **`password_reset_otps`** (`id`, `email`, `otp_code`, `expires_at`, `used`, `created_at`, `attempt_count` *(V7)*, `last_attempt_at` *(V7)*)
- **`audit_logs`** (`id`, `user_id` FK->`users`, `action`, `entity_type`, `entity_id`, `details`, `ip_address`, `created_at`)

### Biometrics & Templates
- **`biometric_enrollments`** (`id`, `staff_profile_id` UNIQUE FK->`staff_profiles`, `status`, `model_version`, `total_samples`, `face_reference_hash`, `notes`, `enrolled_at`, `updated_at`, `face_embedding_json`, `consent_given` *(V7)*, `consent_timestamp` *(V7)*, `consent_version` *(V7)*, `retention_until` *(V7)*, `deleted_at` *(V7)*)
- **`face_templates`** *(V7)* (`id`, `staff_profile_id` FK->`staff_profiles`, `template_label`, `embedding_json`, `quality_score`, `model_version`, `active`, `created_at`)

### Geofenced Attendance & Telemetry
- **`attendance_sessions`** (`id`, `name`, `description`, `start_time`, `end_time`, `center_latitude`, `center_longitude`, `permitted_radius_meters`, `status`, `created_by_user_id` FK->`users`, `created_at`, `updated_at`, `department`)
- **`attendance_records`** (`id`, `session_id` FK->`attendance_sessions`, `staff_profile_id` FK->`staff_profiles`, `marked_at`, `status`, `distance_meters`, `confidence_score`, `verification_method`, `ip_address`, `device_info`, `remarks`, `is_corrected`, `corrected_by_user_id`, `correction_reason`, `corrected_at`, `check_out_at` *(V7)*, `check_out_latitude` *(V7)*, `check_out_longitude` *(V7)*, `check_out_distance_meters` *(V7)*, `check_out_confidence_score` *(V7)*, `worked_minutes` *(V7)*, `is_late` *(V7)*, `late_minutes` *(V7)*, `is_early_leave` *(V7)*, `early_leave_minutes` *(V7)*, `is_half_day` *(V7)*, `verification_session_id` *(V7)*)
  - Constraint: `uk_session_staff UNIQUE (session_id, staff_profile_id)` prevents duplicate check-in records per session.
- **`attendance_corrections`** *(V7)* (`id`, `attendance_record_id` FK->`attendance_records`, `staff_profile_id` FK->`staff_profiles`, `requested_by_user_id`, `previous_status`, `requested_status`, `requested_check_in_at`, `requested_check_out_at`, `reason`, `approval_status`, `reviewed_by_user_id`, `review_remarks`, `reviewed_at`, `created_at`)
- **`verification_attempts`** (`id`, `session_id` FK->`attendance_sessions`, `staff_profile_id` FK->`staff_profiles`, `attempted_at`, `success`, `failure_reason TEXT` *(widened V7)*, `distance_meters`, `confidence_score`, `client_latitude`, `client_longitude`, `ip_address`)
- **`verification_timings`** *(V7)* (`id`, `verification_session_id`, `staff_profile_id` FK->`staff_profiles`, `session_id` FK->`attendance_sessions`, `request_type`, `outcome`, `camera_capture_ms`, `face_detection_ms`, `liveness_ms`, `embedding_ms`, `matching_ms`, `geofence_ms`, `db_save_ms`, `total_ms`, `created_at`)

### Leaves, Holidays, Policies & Payroll
- **`attendance_policies`** *(V7)* (`id`, `policy_name` UNIQUE, `shift_start_time`, `shift_end_time`, `grace_minutes`, `early_leave_grace_minutes`, `half_day_threshold_minutes`, `full_day_min_minutes`, `default_geofence_radius_meters`, `max_gps_accuracy_meters`, `liveness_min_score`, `face_match_threshold`, `working_days_per_month`, `late_grace_count_per_month`, `late_deduction_per_instance`, `half_day_deduction_factor`, `unpaid_absent_deduction_factor`, `active`, `updated_by_user_id`, `updated_at`)
- **`leave_types`** *(V7)* (`id`, `code` UNIQUE, `name`, `annual_quota`, `paid`, `allow_half_day`, `description`, `active`) — seeded: `CL`, `SL`, `EL`, `LWP`.
- **`leave_balances`** *(V7)* (`id`, `staff_profile_id` FK->`staff_profiles`, `leave_type_id` FK->`leave_types`, `leave_year`, `allocated_days`, `used_days`, `remaining_days`, `updated_at`)
- **`leave_requests`** *(V7)* (`id`, `staff_profile_id` FK->`staff_profiles`, `leave_type_id` FK->`leave_types`, `start_date`, `end_date`, `total_days`, `half_day`, `half_day_session`, `reason`, `status`, `reviewed_by_user_id`, `review_remarks`, `reviewed_at`, `created_at`)
- **`on_duty_requests`** *(V7)* (`id`, `staff_profile_id` FK->`staff_profiles`, `duty_date`, `end_date`, `purpose`, `location_name`, `remarks`, `status`, `reviewed_by_user_id`, `review_remarks`, `reviewed_at`, `created_at`)
- **`holidays`** *(V7)* (`id`, `holiday_date` UNIQUE, `name`, `holiday_type`, `description`, `active`, `created_at`)
- **`salary_structures`** *(V7)* (`id`, `staff_profile_id` UNIQUE FK->`staff_profiles`, `monthly_basic_salary`, `allowances`, `effective_from`, `updated_at`)
- **`salary_deductions`** *(V7)* (`id`, `staff_profile_id` FK->`staff_profiles`, `payroll_year`, `payroll_month`, `working_days`, `present_days`, `paid_leave_days`, `unpaid_leave_days`, `half_days`, `late_count`, `absent_days`, `gross_salary`, `late_deduction_amount`, `half_day_deduction_amount`, `absent_deduction_amount`, `unpaid_leave_deduction_amount`, `total_deduction`, `net_salary`, `policy_snapshot`, `calculated_by_user_id`, `calculated_at`)
