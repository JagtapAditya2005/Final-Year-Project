-- Flyway Migration V2: Default Seed Data
-- Seed standard departments and initial configuration metadata

-- Default Admin user (Password: Admin@123)
-- BCrypt hash for Admin@123: $2a$10$7zB3cWkQO7qLz0K4v2Z9qux2VnN6N8fK9J9zM6tXl8jQ0X4mG7aae (replaced/guaranteed by Spring DataInitializer)
INSERT INTO users (id, username, email, password_hash, role, enabled)
VALUES (1, 'admin', 'admin@attendance.edu', '$2a$10$XptfskLsT1l/bRTLRiiCgejHqOpgKjepgZZx8GqU3u2b7qO0l2E1q', 'ROLE_ADMIN', TRUE)
ON CONFLICT (username) DO NOTHING;

-- Default Teacher user (Password: Teacher@123)
INSERT INTO users (id, username, email, password_hash, role, enabled)
VALUES (2, 'teacher', 'teacher@attendance.edu', '$2a$10$XptfskLsT1l/bRTLRiiCgejHqOpgKjepgZZx8GqU3u2b7qO0l2E1q', 'ROLE_TEACHER', TRUE)
ON CONFLICT (username) DO NOTHING;

-- Default Staff users matching attendence_model dataset (EMP001 to EMP006)
-- Password for all seed staff: Staff@123
INSERT INTO users (id, username, email, password_hash, role, enabled)
VALUES 
(3, 'aditya', 'aditya@attendance.edu', '$2a$10$XptfskLsT1l/bRTLRiiCgejHqOpgKjepgZZx8GqU3u2b7qO0l2E1q', 'ROLE_STAFF', TRUE),
(4, 'sanket', 'sanket@attendance.edu', '$2a$10$XptfskLsT1l/bRTLRiiCgejHqOpgKjepgZZx8GqU3u2b7qO0l2E1q', 'ROLE_STAFF', TRUE),
(5, 'dnyaneshwar', 'dnyaneshwar@attendance.edu', '$2a$10$XptfskLsT1l/bRTLRiiCgejHqOpgKjepgZZx8GqU3u2b7qO0l2E1q', 'ROLE_STAFF', TRUE),
(6, 'sujay', 'sujay@attendance.edu', '$2a$10$XptfskLsT1l/bRTLRiiCgejHqOpgKjepgZZx8GqU3u2b7qO0l2E1q', 'ROLE_STAFF', TRUE),
(7, 'hod_mam', 'hod@attendance.edu', '$2a$10$XptfskLsT1l/bRTLRiiCgejHqOpgKjepgZZx8GqU3u2b7qO0l2E1q', 'ROLE_STAFF', TRUE),
(8, 'principal', 'principal@attendance.edu', '$2a$10$XptfskLsT1l/bRTLRiiCgejHqOpgKjepgZZx8GqU3u2b7qO0l2E1q', 'ROLE_STAFF', TRUE)
ON CONFLICT (username) DO NOTHING;

SELECT setval('users_id_seq', (SELECT MAX(id) FROM users));

-- Staff profiles for the enrolled individuals
INSERT INTO staff_profiles (id, user_id, staff_code, first_name, last_name, email, phone, department, designation, is_active)
VALUES
(1, 3, 'EMP001', 'Aditya', 'Patil', 'aditya@attendance.edu', '+91 9876543210', 'Computer Engineering', 'Assistant Professor', TRUE),
(2, 4, 'EMP002', 'Sanket', 'Kadam', 'sanket@attendance.edu', '+91 9876543211', 'Information Technology', 'Assistant Professor', TRUE),
(3, 5, 'EMP003', 'Dnyaneshwar', 'Shinde', 'dnyaneshwar@attendance.edu', '+91 9876543212', 'Electronics Engineering', 'Associate Professor', TRUE),
(4, 6, 'EMP004', 'Sujay', 'Babar', 'sujay@attendance.edu', '+91 9876543213', 'Computer Engineering', 'Assistant Professor', TRUE),
(5, 7, 'EMP005', 'HOD', 'Mam', 'hod@attendance.edu', '+91 9876543214', 'Computer Engineering', 'Head of Department', TRUE),
(6, 8, 'EMP006', 'Principal', 'Sir', 'principal@attendance.edu', '+91 9876543215', 'Administration', 'Principal', TRUE)
ON CONFLICT (staff_code) DO NOTHING;

SELECT setval('staff_profiles_id_seq', (SELECT MAX(id) FROM staff_profiles));

-- Biometric Enrollment records matching enrolled status
INSERT INTO biometric_enrollments (staff_profile_id, status, model_version, total_samples, notes, enrolled_at)
VALUES
(1, 'ENROLLED', 'facenet-vggface2-v2', 100, 'Trained with MediaPipe BlazeFace & FaceNet RBF SVM', CURRENT_TIMESTAMP),
(2, 'ENROLLED', 'facenet-vggface2-v2', 100, 'Trained with MediaPipe BlazeFace & FaceNet RBF SVM', CURRENT_TIMESTAMP),
(3, 'ENROLLED', 'facenet-vggface2-v2', 150, 'Trained with MediaPipe BlazeFace & FaceNet RBF SVM', CURRENT_TIMESTAMP),
(4, 'ENROLLED', 'facenet-vggface2-v2', 150, 'Trained with MediaPipe BlazeFace & FaceNet RBF SVM', CURRENT_TIMESTAMP),
(5, 'ENROLLED', 'facenet-vggface2-v2', 100, 'Trained with MediaPipe BlazeFace & FaceNet RBF SVM', CURRENT_TIMESTAMP),
(6, 'ENROLLED', 'facenet-vggface2-v2', 100, 'Trained with MediaPipe BlazeFace & FaceNet RBF SVM', CURRENT_TIMESTAMP)
ON CONFLICT (staff_profile_id) DO NOTHING;

-- Seed an active default demo session (Campus Main Building: Lat 18.5204, Lon 73.8567, 200m radius)
INSERT INTO attendance_sessions (id, name, description, start_time, end_time, center_latitude, center_longitude, permitted_radius_meters, status, created_by_user_id)
VALUES
(1, 'Morning Shift - Main Campus', 'Daily regular staff attendance session for Engineering Departments', 
 CURRENT_TIMESTAMP - INTERVAL '1 hour', CURRENT_TIMESTAMP + INTERVAL '8 hours', 18.520430, 73.856744, 250.0, 'ACTIVE', 2)
ON CONFLICT (id) DO NOTHING;

SELECT setval('attendance_sessions_id_seq', (SELECT MAX(id) FROM attendance_sessions));
