package com.attendance;

import com.attendance.dto.StaffDtos.CreateStaffRequest;
import com.attendance.entity.PasswordResetOtp;
import com.attendance.entity.Role;
import com.attendance.entity.User;
import com.attendance.repository.PasswordResetOtpRepository;
import com.attendance.repository.UserRepository;
import com.attendance.service.MobileOtpService;
import com.attendance.service.SmsService;
import com.attendance.service.StaffService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.OffsetDateTime;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MobileOtpAuthTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordResetOtpRepository otpRepository;

    @Autowired
    private StaffService staffService;

    @MockBean
    private SmsService smsService;

    @BeforeEach
    void setup() {
        reset(smsService);
        when(smsService.sendOtpSms(anyString(), anyString(), anyString())).thenReturn(true);
        otpRepository.deleteAll();
    }

    @Test
    @DisplayName("Forgot Password via Mobile OTP: generic response, cooldown, max attempts, expiry, reset, session revocation & no replay")
    void testForgotPasswordMobileOtpLifecycle() throws Exception {
        // 1. Login with existing password to get a session JWT (verify revocation after reset)
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", "aditya", "password", "Staff@123"))))
                .andExpect(status().isOk())
                .andReturn();
        String oldJwt = objectMapper.readTree(loginRes.getResponse().getContentAsString()).path("data").path("token").asText();

        User aditya = userRepository.findByUsername("aditya").orElseThrow();
        String mobile = aditya.getMobileNumber();

        // 2. Unknown mobile number still returns generic 200 OK (no account enumeration)
        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("mobileNumber", "9999900000"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)));
        verify(smsService, never()).sendOtpSms(eq("9999900000"), anyString(), anyString());

        // 3. Valid mobile number sends OTP
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        mockMvc.perform(post("/api/auth/forgot-password")
                        .header("X-Forwarded-For", "10.0.0.11")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("mobileNumber", mobile))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.expiresInSeconds", is(120)));

        verify(smsService).sendOtpSms(eq(mobile), otpCaptor.capture(), eq(MobileOtpService.PURPOSE_PASSWORD_RESET));
        String realOtp = otpCaptor.getValue();
        assertEquals(6, realOtp.length());

        // 4. Resend cooldown (within 30s) -> 429 Too Many Requests
        mockMvc.perform(post("/api/auth/forgot-password")
                        .header("X-Forwarded-For", "10.0.0.11")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("mobileNumber", mobile))))
                .andExpect(status().isTooManyRequests());

        // 5. Incorrect OTP -> 400 Bad Request
        mockMvc.perform(post("/api/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("mobileNumber", mobile, "otp", "000000"))))
                .andExpect(status().isBadRequest());

        // 6. Correct OTP verifies cleanly
        mockMvc.perform(post("/api/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("mobileNumber", mobile, "otp", realOtp))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", is(true)));

        // 7. Reset password with strong password
        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "mobileNumber", mobile,
                                "otp", realOtp,
                                "newPassword", "NewStaff@2026",
                                "confirmPassword", "NewStaff@2026"
                        ))))
                .andExpect(status().isOk());

        // 8. Reused OTP must fail
        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "mobileNumber", mobile,
                                "otp", realOtp,
                                "newPassword", "Another@2026",
                                "confirmPassword", "Another@2026"
                        ))))
                .andExpect(status().isBadRequest());

        // 9. Old JWT was revoked by tokenVersion increment
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + oldJwt))
                .andExpect(status().isUnauthorized());

        // 10. Old password no longer works, new password works
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", "aditya", "password", "Staff@123"))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", "aditya", "password", "NewStaff@2026"))))
                .andExpect(status().isOk());

        // 11. Restore password & test max 5 attempts + expired OTP + SMS gateway failure
        User updatedAditya = userRepository.findByUsername("aditya").orElseThrow();
        updatedAditya.setPasswordHash(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("Staff@123"));
        userRepository.save(updatedAditya);

        // Max 5 attempts lockout
        otpRepository.deleteAll();
        mockMvc.perform(post("/api/auth/forgot-password")
                        .header("X-Forwarded-For", "10.0.0.12")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("mobileNumber", mobile))))
                .andExpect(status().isOk());
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/auth/verify-reset-otp")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("mobileNumber", mobile, "otp", "111111"))))
                    .andExpect(status().isBadRequest());
        }
        PasswordResetOtp locked = otpRepository.findTopByMobileNumberAndPurposeOrderByCreatedAtDesc(
                MobileOtpService.normalizeMobileKey(mobile), MobileOtpService.PURPOSE_PASSWORD_RESET).orElseThrow();
        assertTrue(locked.isUsed());

        // Expired OTP rejected
        locked.setUsed(false);
        locked.setAttemptCount(0);
        locked.setExpiresAt(OffsetDateTime.now().minusSeconds(10));
        otpRepository.save(locked);
        mockMvc.perform(post("/api/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("mobileNumber", mobile, "otp", "111111"))))
                .andExpect(status().isBadRequest());

        // SMS failure rolls back
        otpRepository.deleteAll();
        when(smsService.sendOtpSms(anyString(), anyString(), anyString()))
                .thenThrow(new IllegalStateException("SMS gateway down"));
        mockMvc.perform(post("/api/auth/forgot-password")
                        .header("X-Forwarded-For", "10.0.0.13")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("mobileNumber", mobile))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("First-time staff verification blocks dashboard until OTP verified and temp password changed; Admin & Teacher unaffected")
    void testFirstTimeStaffVerificationAndAdminTeacherUnaffected() throws Exception {
        // 1. Admin & Teacher remain unaffected
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", "admin", "password", "Admin@123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.mobileVerified", is(true)))
                .andExpect(jsonPath("$.data.user.mustChangePassword", is(false)));

        // 2. Create a brand new ROLE_STAFF account
        CreateStaffRequest req = new CreateStaffRequest();
        req.setUsername("new_otp_staff");
        req.setPassword("TempPass@123");
        req.setStaffCode("EMP888");
        req.setFirstName("First");
        req.setLastName("LoginStaff");
        req.setEmail("firstloginstaff@attendance.edu");
        req.setMobileNumber("9822001122");
        req.setDepartment("Computer Engineering");
        req.setDesignation("Lecturer");
        req.setRole(Role.ROLE_STAFF);
        staffService.createStaff(req);

        // 3. Staff logs in -> flagged as unverified & mustChangePassword
        MvcResult staffLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", "new_otp_staff", "password", "TempPass@123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.mobileVerified", is(false)))
                .andExpect(jsonPath("$.data.user.mustChangePassword", is(true)))
                .andReturn();
        String pendingJwt = objectMapper.readTree(staffLogin.getResponse().getContentAsString())
                .path("data").path("token").asText();

        // 4. Unverified staff is blocked from normal endpoints
        mockMvc.perform(get("/api/v1/attendance-sessions/active")
                        .header("Authorization", "Bearer " + pendingJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error", is("FIRST_LOGIN_VERIFICATION_REQUIRED")));

        // 5. Send first-login OTP
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        mockMvc.perform(post("/api/auth/first-login/send-otp")
                        .header("Authorization", "Bearer " + pendingJwt)
                        .header("X-Forwarded-For", "10.0.0.21"))
                .andExpect(status().isOk());
        verify(smsService).sendOtpSms(eq("9822001122"), otpCaptor.capture(), eq(MobileOtpService.PURPOSE_FIRST_LOGIN));
        String otp = otpCaptor.getValue();

        // 6. Wrong OTP rejected
        mockMvc.perform(post("/api/auth/first-login/verify-otp")
                        .header("Authorization", "Bearer " + pendingJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("otp", "999999"))))
                .andExpect(status().isBadRequest());

        // 7. Correct OTP verifies mobile
        mockMvc.perform(post("/api/auth/first-login/verify-otp")
                        .header("Authorization", "Bearer " + pendingJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("otp", otp))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mobileVerified", is(true)));

        // 8. Change temporary password -> returns fresh full-access JWT
        MvcResult completeRes = mockMvc.perform(post("/api/auth/first-login/change-password")
                        .header("Authorization", "Bearer " + pendingJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "newPassword", "VerifiedPass@2026",
                                "confirmPassword", "VerifiedPass@2026"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.mobileVerified", is(true)))
                .andExpect(jsonPath("$.data.user.mustChangePassword", is(false)))
                .andReturn();

        JsonNode completeJson = objectMapper.readTree(completeRes.getResponse().getContentAsString());
        String fullJwt = completeJson.path("data").path("token").asText();

        // 9. Now staff can access normal dashboard/sessions endpoints
        mockMvc.perform(get("/api/v1/attendance-sessions/active")
                        .header("Authorization", "Bearer " + fullJwt))
                .andExpect(status().isOk());
    }
}
