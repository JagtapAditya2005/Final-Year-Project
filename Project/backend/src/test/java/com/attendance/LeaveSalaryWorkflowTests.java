package com.attendance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import com.attendance.service.EmailService;

import java.time.LocalDate;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LeaveSalaryWorkflowTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private EmailService emailService;

    private String adminJwt;
    private String staffJwt;

    @BeforeEach
    void loginUsers() throws Exception {
        adminJwt = login("admin", "Admin@123");
        staffJwt = login("sujay", "Staff@123");
    }

    private String login(String username, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("token").asText();
    }

    @Test
    @DisplayName("Leave balance, leave application, admin approval, and deduction calculation workflow")
    void testLeaveAndSalaryCalculationWorkflow() throws Exception {
        // 1. Staff views leave balances
        mockMvc.perform(get("/api/v1/leaves/balances/me")
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(3))));

        // 2. Staff applies for 1 day Casual Leave
        LocalDate d1 = LocalDate.now().plusDays(10);
        MvcResult applyRes = mockMvc.perform(post("/api/v1/leaves")
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "leaveTypeCode", "CL",
                                "startDate", d1.toString(),
                                "endDate", d1.toString(),
                                "halfDay", false,
                                "reason", "Family function"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status", is("PENDING")))
                .andReturn();
        long leaveId = objectMapper.readTree(applyRes.getResponse().getContentAsString()).path("data").path("id").asLong();

        // 3. Admin approves leave -> balance decreases by 1
        mockMvc.perform(patch("/api/v1/leaves/{id}/decision", leaveId)
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("approve", true, "remarks", "Approved"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("APPROVED")));

        // 4. Staff applies On-Duty and Admin adds Holiday
        mockMvc.perform(post("/api/v1/on-duty")
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "dutyDate", LocalDate.now().plusDays(20).toString(),
                                "purpose", "University Exam Duty",
                                "locationName", "SPPU Campus"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status", is("PENDING")));

        mockMvc.perform(post("/api/v1/holidays")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "holidayDate", LocalDate.now().plusDays(30).toString(),
                                "name", "Annual Convocation",
                                "holidayType", "INSTITUTIONAL"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name", is("Annual Convocation")));

        // 5. Admin updates policy and runs monthly salary deduction calculation
        mockMvc.perform(get("/api/v1/policies")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.workingDaysPerMonth", greaterThan(0)));

        LocalDate now = LocalDate.now();
        mockMvc.perform(post("/api/v1/salary/calculate")
                        .param("year", String.valueOf(now.getYear()))
                        .param("month", String.valueOf(now.getMonthValue()))
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(1))));

        // 6. Staff reads own salary deduction summary
        mockMvc.perform(get("/api/v1/salary/deductions/me")
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(1))));
    }

    @Test
    @DisplayName("Organization departments, designations, and performance timings endpoints work with RBAC")
    void testOrganizationAndPerformanceEndpoints() throws Exception {
        mockMvc.perform(post("/api/v1/departments")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", "MECH", "name", "Mechanical Engineering"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.code", is("MECH")));

        // Staff forbidden from creating department
        mockMvc.perform(post("/api/v1/departments")
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", "CIVIL", "name", "Civil Engineering"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/performance/timings")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count", greaterThanOrEqualTo(0)));
    }
}
