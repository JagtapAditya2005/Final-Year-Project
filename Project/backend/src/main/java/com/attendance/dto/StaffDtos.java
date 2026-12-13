package com.attendance.dto;

import com.attendance.entity.EnrollmentStatus;
import com.attendance.entity.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

public class StaffDtos {

    public static class CreateStaffRequest {
        @NotBlank(message = "Username is required")
        @Size(min = 3, max = 50)
        private String username;

        @NotBlank(message = "Password is required")
        @Size(min = 6, message = "Password must be at least 6 characters")
        private String password;

        private String staffCode;

        @NotBlank(message = "First name is required")
        private String firstName;

        @NotBlank(message = "Last name is required")
        private String lastName;

        @NotBlank(message = "Email is required")
        @Email(message = "Must be a valid email address")
        private String email;

        @NotBlank(message = "Mobile number is required")
        @Size(max = 20, message = "Mobile number must not exceed 20 characters")
        private String mobileNumber;

        private String phone;
        private String department;
        private String designation;

        @NotNull(message = "Role is required")
        private Role role = Role.ROLE_STAFF;

        public CreateStaffRequest() {}

        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }

        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }

        public String getStaffCode() { return staffCode; }
        public void setStaffCode(String staffCode) { this.staffCode = staffCode; }

        public String getFirstName() { return firstName; }
        public void setFirstName(String firstName) { this.firstName = firstName; }

        public String getLastName() { return lastName; }
        public void setLastName(String lastName) { this.lastName = lastName; }

        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }

        public String getMobileNumber() { return mobileNumber; }
        public void setMobileNumber(String mobileNumber) { this.mobileNumber = mobileNumber; }

        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }

        public String getDepartment() { return department; }
        public void setDepartment(String department) { this.department = department; }

        public String getDesignation() { return designation; }
        public void setDesignation(String designation) { this.designation = designation; }

        private List<String> faceImages = new ArrayList<>();

        public Role getRole() { return role; }
        public void setRole(Role role) { this.role = role; }

        public List<String> getFaceImages() { return faceImages; }
        public void setFaceImages(List<String> faceImages) { this.faceImages = faceImages; }
    }

    public static class EnrollFaceRequest {
        private List<String> faceImages = new ArrayList<>();
        private boolean consentGiven = true;
        private String consentVersion = "v1";

        public EnrollFaceRequest() {}

        public EnrollFaceRequest(List<String> faceImages) {
            this.faceImages = faceImages != null ? faceImages : new ArrayList<>();
        }

        public List<String> getFaceImages() { return faceImages; }
        public void setFaceImages(List<String> faceImages) { this.faceImages = faceImages; }
        public boolean isConsentGiven() { return consentGiven; }
        public void setConsentGiven(boolean consentGiven) { this.consentGiven = consentGiven; }
        public String getConsentVersion() { return consentVersion; }
        public void setConsentVersion(String consentVersion) { this.consentVersion = consentVersion; }
    }

    public static class UpdateStaffRequest {
        @NotBlank(message = "First name is required")
        private String firstName;

        @NotBlank(message = "Last name is required")
        private String lastName;

        @NotBlank(message = "Email is required")
        @Email
        private String email;

        private String phone;
        private String mobileNumber;
        private String department;
        private String designation;

        public UpdateStaffRequest() {}

        public String getFirstName() { return firstName; }
        public void setFirstName(String firstName) { this.firstName = firstName; }

        public String getLastName() { return lastName; }
        public void setLastName(String lastName) { this.lastName = lastName; }

        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }

        public String getMobileNumber() { return mobileNumber; }
        public void setMobileNumber(String mobileNumber) { this.mobileNumber = mobileNumber; }

        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }

        public String getDepartment() { return department; }
        public void setDepartment(String department) { this.department = department; }

        public String getDesignation() { return designation; }
        public void setDesignation(String designation) { this.designation = designation; }
    }

    public static class StaffStatusRequest {
        private boolean active;

        public StaffStatusRequest() {}
        public StaffStatusRequest(boolean active) { this.active = active; }

        public boolean isActive() { return active; }
        public void setActive(boolean active) { this.active = active; }
    }

    public static class StaffResponseDto {
        private Long id;
        private Long userId;
        private String username;
        private String staffCode;
        private String firstName;
        private String lastName;
        private String fullName;
        private String email;
        private String mobileNumber;
        private String phone;
        private String department;
        private String designation;
        private boolean active;
        private EnrollmentStatus biometricStatus;
        private Integer totalSamples;
        private String modelVersion;
        private OffsetDateTime enrolledAt;
        private OffsetDateTime createdAt;

        public StaffResponseDto() {}

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }

        public Long getUserId() { return userId; }
        public void setUserId(Long userId) { this.userId = userId; }

        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }

        public String getStaffCode() { return staffCode; }
        public void setStaffCode(String staffCode) { this.staffCode = staffCode; }

        public String getFirstName() { return firstName; }
        public void setFirstName(String firstName) { this.firstName = firstName; }

        public String getLastName() { return lastName; }
        public void setLastName(String lastName) { this.lastName = lastName; }

        public String getFullName() { return fullName; }
        public void setFullName(String fullName) { this.fullName = fullName; }

        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }

        public String getMobileNumber() { return mobileNumber; }
        public void setMobileNumber(String mobileNumber) { this.mobileNumber = mobileNumber; }

        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }

        public String getDepartment() { return department; }
        public void setDepartment(String department) { this.department = department; }

        public String getDesignation() { return designation; }
        public void setDesignation(String designation) { this.designation = designation; }

        public boolean isActive() { return active; }
        public void setActive(boolean active) { this.active = active; }

        public EnrollmentStatus getBiometricStatus() { return biometricStatus; }
        public void setBiometricStatus(EnrollmentStatus biometricStatus) { this.biometricStatus = biometricStatus; }

        public Integer getTotalSamples() { return totalSamples; }
        public void setTotalSamples(Integer totalSamples) { this.totalSamples = totalSamples; }

        public String getModelVersion() { return modelVersion; }
        public void setModelVersion(String modelVersion) { this.modelVersion = modelVersion; }

        public OffsetDateTime getEnrolledAt() { return enrolledAt; }
        public void setEnrolledAt(OffsetDateTime enrolledAt) { this.enrolledAt = enrolledAt; }

        public OffsetDateTime getCreatedAt() { return createdAt; }
        public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
    }
}
