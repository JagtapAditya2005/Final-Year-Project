package com.attendance;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DeploymentReadinessTests {

    @Autowired
    private MockMvc mockMvc;

    @AfterEach
    void clearProps() {
        System.clearProperty("SPRING_DATASOURCE_URL");
        System.clearProperty("SPRING_DATASOURCE_USERNAME");
        System.clearProperty("SPRING_DATASOURCE_PASSWORD");
    }

    @Test
    void healthEndpointsArePublicAndReportDatabaseUp() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.database").value("UP"));

        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void normalizesNeonPostgresUrlIntoJdbcUrlWithSslMode() {
        System.setProperty(
                "SPRING_DATASOURCE_URL",
                "postgresql://neondb_owner:secretPass123@ep-sample-pooler.us-east-2.aws.neon.tech/neondb"
        );

        AttendanceApplication.normalizeDatasourceUrl();

        assertEquals(
                "jdbc:postgresql://ep-sample-pooler.us-east-2.aws.neon.tech:5432/neondb?sslmode=require",
                System.getProperty("SPRING_DATASOURCE_URL")
        );
        assertEquals("neondb_owner", System.getProperty("SPRING_DATASOURCE_USERNAME"));
        assertEquals("secretPass123", System.getProperty("SPRING_DATASOURCE_PASSWORD"));
    }
}
