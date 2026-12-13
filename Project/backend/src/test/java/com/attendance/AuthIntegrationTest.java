package com.attendance;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.attendance.entity.PasswordResetOtp;
import com.attendance.repository.PasswordResetOtpRepository;
import com.attendance.service.EmailService;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.time.OffsetDateTime;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private EmailService emailService;

    @Autowired
    private PasswordResetOtpRepository passwordResetOtpRepository;

    @Test
    @DisplayName("Valid admin login should return 200 OK and JWT token")
    void testValidAdminLogin() throws Exception {
        Map<String, String> loginReq = Map.of(
                "username", "admin",
                "password", "Admin@123"
        );

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.token", notNullValue()))
                .andExpect(jsonPath("$.data.user.username", is("admin")))
                .andExpect(jsonPath("$.data.user.mobileNumber", is("+91 9876543200")))
                .andExpect(jsonPath("$.data.user.role", is("ROLE_ADMIN")));
    }

    @Test
    @DisplayName("Invalid password should return 401 Unauthorized")
    void testInvalidPasswordLogin() throws Exception {
        Map<String, String> loginReq = Map.of(
                "username", "admin",
                "password", "WrongPassword!"
        );

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success", is(false)));
    }

    @Test
    @DisplayName("GET /api/v1/attendance-sessions/active should be accessible with authenticated token")
    void testGetActiveSessionsAuthenticated() throws Exception {
        // First login as staff
        Map<String, String> loginReq = Map.of(
                "username", "aditya",
                "password", "Staff@123"
        );

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andReturn();

        String responseJson = loginResult.getResponse().getContentAsString();
        String token = objectMapper.readTree(responseJson).path("data").path("token").asText();

        mockMvc.perform(get("/api/v1/attendance-sessions/active")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)));
    }

    @Test
    @DisplayName("Staff role accessing Admin-only endpoint should be rejected with 403 Forbidden")
    void testStaffForbiddenOnAdminEndpoint() throws Exception {
        Map<String, String> loginReq = Map.of(
                "username", "aditya",
                "password", "Staff@123"
        );

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andReturn();

        String token = objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .path("data").path("token").asText();

        // Staff attempting to create a staff member
        Map<String, Object> createReq = Map.of(
                "username", "hacker",
                "password", "Pass123!",
                "staffCode", "EMP999",
                "firstName", "Hack",
                "lastName", "Er",
                "email", "hack@evil.com",
                "role", "ROLE_ADMIN"
        );

        mockMvc.perform(post("/api/v1/staff")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Send OTP for forgot password and reset password flow")
    void testSendOtpForgotPassword() throws Exception {
        Map<String, String> forgotReq = Map.of(
                "identifier", "teacher@attendance.edu"
        );

        mockMvc.perform(post("/api/v1/auth/forgot-password/send-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(forgotReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.maskedEmail", is("t***r@attendance.edu")));

        // Query the OTP generated in database
        PasswordResetOtp savedOtp = passwordResetOtpRepository
                .findTopByEmailIgnoreCaseAndUsedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
                        "teacher@attendance.edu", OffsetDateTime.now())
                .orElseThrow(() -> new AssertionError("Expected OTP to be saved in repository"));

        String realOtp = savedOtp.getOtpCode();

        Map<String, String> resetReq = Map.of(
                "email", "teacher@attendance.edu",
                "otp", realOtp,
                "newPassword", "NewTeacherPassword@123"
        );

        mockMvc.perform(post("/api/v1/auth/forgot-password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(resetReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)));

        // Verify login with new password succeeds
        Map<String, String> loginReq = Map.of(
                "username", "teacher",
                "password", "NewTeacherPassword@123"
        );

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)));
    }

    @Test
    @DisplayName("POST /api/v1/staff should reject missing mobileNumber and succeed when provided")
    void testCreateStaffMobileNumberRequired() throws Exception {
        Map<String, String> loginReq = Map.of(
                "username", "admin",
                "password", "Admin@123"
        );

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andReturn();

        String token = objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .path("data").path("token").asText();

        Map<String, Object> invalidCreateReq = Map.of(
                "username", "mobiletest1",
                "password", "Pass123!",
                "staffCode", "EMP950",
                "firstName", "Mobile",
                "lastName", "Missing",
                "email", "mobilemissing@attendance.edu",
                "role", "ROLE_STAFF"
        );

        mockMvc.perform(post("/api/v1/staff")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidCreateReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("VALIDATION_FAILED")))
                .andExpect(jsonPath("$.fieldErrors.mobileNumber", is("Mobile number is required")));

        Map<String, Object> validCreateReq = Map.of(
                "username", "mobiletest2",
                "password", "Pass123!",
                "staffCode", "EMP951",
                "firstName", "Mobile",
                "lastName", "Present",
                "email", "mobilepresent@attendance.edu",
                "mobileNumber", "+91 9876500001",
                "role", "ROLE_STAFF"
        );

        mockMvc.perform(post("/api/v1/staff")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validCreateReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.mobileNumber", is("+91 9876500001")));
    }

    @Test
    @DisplayName("Staff can update their username and receive a refreshed JWT")
    void testChangeUsernameAndJwtRefresh() throws Exception {
        Map<String, String> loginReq = Map.of(
                "username", "sujay",
                "password", "Staff@123"
        );
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andReturn();

        String token = objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .path("data").path("token").asText();

        // Duplicate username -> 409 Conflict
        mockMvc.perform(post("/api/v1/auth/change-username")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("newUsername", "admin"))))
                .andExpect(status().isConflict());

        // Valid new username -> 200 OK + fresh token + new username
        MvcResult updateRes = mockMvc.perform(post("/api/v1/auth/change-username")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("newUsername", "sujay_updated"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.username", is("sujay_updated")))
                .andReturn();

        String freshToken = objectMapper.readTree(updateRes.getResponse().getContentAsString())
                .path("data").path("token").asText();

        // Fresh token works on /api/v1/auth/me
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + freshToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username", is("sujay_updated")));

        // Restore original username
        mockMvc.perform(post("/api/v1/auth/change-username")
                        .header("Authorization", "Bearer " + freshToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("newUsername", "sujay"))))
                .andExpect(status().isOk());
    }
}
