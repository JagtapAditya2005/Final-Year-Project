package com.attendance.config;

import com.attendance.entity.*;
import com.attendance.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

@Component
public class DataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final UserRepository userRepository;
    private final StaffProfileRepository staffProfileRepository;
    private final BiometricEnrollmentRepository biometricEnrollmentRepository;
    private final AttendanceSessionRepository attendanceSessionRepository;
    private final PasswordEncoder passwordEncoder;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AttendancePolicyRepository attendancePolicyRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LeaveTypeRepository leaveTypeRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LeaveBalanceRepository leaveBalanceRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SalaryStructureRepository salaryStructureRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DepartmentRepository departmentRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DesignationRepository designationRepository;

    @Value("${app.admin.email:${ADMIN_EMAIL:}}")
    private String customAdminEmail;

    @Value("${app.seed.enabled:true}")
    private boolean seedEnabled;

    @Value("${app.seed.reset-passwords:false}")
    private boolean resetSeedPasswords;

    public DataInitializer(
            UserRepository userRepository,
            StaffProfileRepository staffProfileRepository,
            BiometricEnrollmentRepository biometricEnrollmentRepository,
            AttendanceSessionRepository attendanceSessionRepository,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.staffProfileRepository = staffProfileRepository;
        this.biometricEnrollmentRepository = biometricEnrollmentRepository;
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!seedEnabled) {
            log.info("Default account seeding disabled via app.seed.enabled=false.");
            return;
        }
        log.info("Checking and seeding default system accounts and sessions...");

        // 0. Ensure default attendance policy and leave types exist (including H2 test mode)
        seedDefaultPoliciesAndLeaveTypes();

        // 1. Admin
        User admin = userRepository.findByUsername("admin").orElseGet(() -> {
            String initEmail = (customAdminEmail != null && !customAdminEmail.isBlank()) 
                    ? customAdminEmail.trim() 
                    : "admin@attendance.edu";
            User u = new User("admin", initEmail, passwordEncoder.encode("Admin@123"), Role.ROLE_ADMIN, "+91 9876543200");
            return userRepository.save(u);
        });
        if (admin.getMobileNumber() == null || admin.getMobileNumber().isBlank()) {
            admin.setMobileNumber("+91 9876543200");
            userRepository.save(admin);
        }
        // Only reset seed passwords when explicitly opted in (prevents overwriting user password changes)
        if (resetSeedPasswords && !passwordEncoder.matches("Admin@123", admin.getPasswordHash())) {
            admin.setPasswordHash(passwordEncoder.encode("Admin@123"));
            userRepository.save(admin);
        }
        if (customAdminEmail != null && !customAdminEmail.isBlank() && !admin.getEmail().equalsIgnoreCase(customAdminEmail.trim())) {
            var existingUser = userRepository.findByEmail(customAdminEmail.trim().toLowerCase());
            if (existingUser.isEmpty() || existingUser.get().getId().equals(admin.getId())) {
                admin.setEmail(customAdminEmail.trim().toLowerCase());
                userRepository.save(admin);
                log.info("Admin account email set to: {}", customAdminEmail.trim());
            }
        }

        // 2. Teacher
        User teacher = userRepository.findByUsername("teacher").orElseGet(() -> {
            User u = new User("teacher", "teacher@attendance.edu", passwordEncoder.encode("Teacher@123"), Role.ROLE_TEACHER, "+91 9876543201");
            return userRepository.save(u);
        });
        if (teacher.getMobileNumber() == null || teacher.getMobileNumber().isBlank()) {
            teacher.setMobileNumber("+91 9876543201");
            userRepository.save(teacher);
        }
        if (resetSeedPasswords && !passwordEncoder.matches("Teacher@123", teacher.getPasswordHash())) {
            teacher.setPasswordHash(passwordEncoder.encode("Teacher@123"));
            userRepository.save(teacher);
        }

        // 3. Staff Accounts matching face-service dataset
        createOrUpdateStaff("aditya", "aditya@attendance.edu", "Staff@123", "EMP001", "Aditya", "Patil",
                "Computer Engineering", "Assistant Professor", "+91 9876543210", 100);
        createOrUpdateStaff("sanket", "sanket@attendance.edu", "Staff@123", "EMP002", "Sanket", "Kadam",
                "Information Technology", "Assistant Professor", "+91 9876543211", 100);
        createOrUpdateStaff("dnyaneshwar", "dnyaneshwar@attendance.edu", "Staff@123", "EMP003", "Dnyaneshwar", "Shinde",
                "Electronics Engineering", "Associate Professor", "+91 9876543212", 150);
        createOrUpdateStaff("sujay", "sujay@attendance.edu", "Staff@123", "EMP004", "Sujay", "Babar",
                "Computer Engineering", "Assistant Professor", "+91 9876543213", 150);
        createOrUpdateStaff("hod_mam", "hod@attendance.edu", "Staff@123", "EMP005", "HOD", "Mam",
                "Computer Engineering", "Head of Department", "+91 9876543214", 100);
        createOrUpdateStaff("principal", "principal@attendance.edu", "Staff@123", "EMP006", "Principal", "Sir",
                "Administration", "Principal", "+91 9876543215", 100);

        // 4. Default Active Attendance Session
        if (attendanceSessionRepository.count() == 0) {
            AttendanceSession session = new AttendanceSession(
                    "Morning Shift - Main Campus",
                    "Daily regular staff attendance session for Engineering Departments",
                    OffsetDateTime.now().minusHours(1),
                    OffsetDateTime.now().plusHours(8),
                    18.520430, // Default Pune Engineering Campus coordinates
                    73.856744,
                    250.0, // 250 meters permitted radius
                    SessionStatus.ACTIVE,
                    teacher
            );
            attendanceSessionRepository.save(session);
            log.info("Initialized default attendance session: ID {}", session.getId());
        }

        log.info("System accounts and seed data verified successfully.");
    }

    private void createOrUpdateStaff(String username, String email, String rawPassword, String staffCode,
                                     String firstName, String lastName, String department, String designation,
                                     String phone, int samples) {
        User user = userRepository.findByUsername(username).orElseGet(() -> {
            User u = new User(username, email, passwordEncoder.encode(rawPassword), Role.ROLE_STAFF, phone);
            return userRepository.save(u);
        });
        if (user.getMobileNumber() == null || user.getMobileNumber().isBlank()) {
            user.setMobileNumber(phone);
            userRepository.save(user);
        }

        if (resetSeedPasswords && !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            user.setPasswordHash(passwordEncoder.encode(rawPassword));
            userRepository.save(user);
        }

        StaffProfile profile = staffProfileRepository.findByStaffCode(staffCode).orElseGet(() -> {
            StaffProfile p = new StaffProfile(user, staffCode, firstName, lastName, email, phone, department, designation);
            return staffProfileRepository.save(p);
        });

        if (profile.getUser() == null) {
            profile.setUser(user);
            staffProfileRepository.save(profile);
        }

        syncDepartmentAndDesignation(profile, department, designation);
        ensureStaffDefaults(profile);

        // Biometric enrollment record
        biometricEnrollmentRepository.findByStaffProfileId(profile.getId()).orElseGet(() -> {
            BiometricEnrollment be = new BiometricEnrollment(profile, EnrollmentStatus.ENROLLED, "facenet-vggface2-v2", samples);
            be.setEnrolledAt(OffsetDateTime.now().minusDays(3));
            be.setConsentGiven(true);
            be.setConsentTimestamp(OffsetDateTime.now().minusDays(3));
            be.setConsentVersion("v1-seed");
            be.setNotes("Trained with MediaPipe BlazeFace & FaceNet RBF SVM");
            return biometricEnrollmentRepository.save(be);
        });
    }

    private void seedDefaultPoliciesAndLeaveTypes() {
        if (attendancePolicyRepository != null && attendancePolicyRepository.count() == 0) {
            AttendancePolicy policy = new AttendancePolicy();
            policy.setPolicyName("DEFAULT_CAMPUS_POLICY");
            attendancePolicyRepository.save(policy);
        }
        if (leaveTypeRepository != null && leaveTypeRepository.count() == 0) {
            leaveTypeRepository.saveAll(List.of(
                    new LeaveType("CL", "Casual Leave", 12, true, true, "Paid annual casual leave"),
                    new LeaveType("SL", "Sick Leave", 10, true, true, "Paid medical / sick leave"),
                    new LeaveType("EL", "Earned Leave", 15, true, false, "Paid earned / privilege leave"),
                    new LeaveType("LWP", "Leave Without Pay", 0, false, true, "Unpaid leave subject to salary deduction")
            ));
        }
    }

    private void syncDepartmentAndDesignation(StaffProfile profile, String deptName, String desigName) {
        boolean dirty = false;
        if (departmentRepository != null && deptName != null && !deptName.isBlank() && profile.getDepartmentId() == null) {
            Department dept = departmentRepository.findByNameIgnoreCase(deptName.trim())
                    .orElseGet(() -> departmentRepository.save(
                            new Department(deptName.trim().toUpperCase().replaceAll("[^A-Z0-9]+", "_"), deptName.trim(), null)));
            profile.setDepartmentId(dept.getId());
            dirty = true;
        }
        if (designationRepository != null && desigName != null && !desigName.isBlank() && profile.getDesignationId() == null) {
            Designation desig = designationRepository.findByNameIgnoreCase(desigName.trim())
                    .orElseGet(() -> designationRepository.save(
                            new Designation(desigName.trim().toUpperCase().replaceAll("[^A-Z0-9]+", "_"), desigName.trim(), null)));
            profile.setDesignationId(desig.getId());
            dirty = true;
        }
        if (dirty) {
            staffProfileRepository.save(profile);
        }
    }

    private void ensureStaffDefaults(StaffProfile profile) {
        if (salaryStructureRepository != null && salaryStructureRepository.findByStaffProfileId(profile.getId()).isEmpty()) {
            SalaryStructure ss = new SalaryStructure();
            ss.setStaffProfile(profile);
            ss.setMonthlyBasicSalary(new BigDecimal("50000.00"));
            ss.setAllowances(new BigDecimal("10000.00"));
            ss.setEffectiveFrom(LocalDate.now());
            salaryStructureRepository.save(ss);
        }
        if (leaveBalanceRepository != null && leaveTypeRepository != null) {
            int year = LocalDate.now().getYear();
            for (LeaveType lt : leaveTypeRepository.findByActiveTrueOrderByIdAsc()) {
                if (leaveBalanceRepository.findByStaffProfileIdAndLeaveTypeIdAndLeaveYear(profile.getId(), lt.getId(), year).isEmpty()) {
                    LeaveBalance lb = new LeaveBalance();
                    lb.setStaffProfile(profile);
                    lb.setLeaveType(lt);
                    lb.setLeaveYear(year);
                    BigDecimal quota = BigDecimal.valueOf(lt.getAnnualQuota());
                    lb.setAllocatedDays(quota);
                    lb.setUsedDays(BigDecimal.ZERO);
                    lb.setRemainingDays(quota);
                    leaveBalanceRepository.save(lb);
                }
            }
        }
    }
}
