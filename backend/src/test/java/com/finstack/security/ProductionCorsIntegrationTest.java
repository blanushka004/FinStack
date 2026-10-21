package com.finstack.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("prod")
@TestPropertySource(properties = {
        "JWT_SECRET=test-secret-that-is-at-least-thirty-two-bytes-long",
        "FRONTEND_BASE_URL=https://fin-stack-phi.vercel.app",
        // A higher-priority internal property must not override the explicit runtime CORS origin.
        "app.email-verification.frontend-base-url=http://localhost:5173",
        "spring.datasource.url=jdbc:h2:mem:cors;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.kafka.listener.auto-startup=false"
})
class ProductionCorsIntegrationTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void productionLoginPreflightAllowsConfiguredVercelOrigin() throws Exception {
        mockMvc.perform(options("/api/v1/auth/login")
                        .header("Origin", "https://fin-stack-phi.vercel.app")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://fin-stack-phi.vercel.app"));
    }

    @Test
    void productionRejectsOtherBrowserOriginsAndProtectsApi() throws Exception {
        mockMvc.perform(options("/api/v1/auth/login")
                        .header("Origin", "https://untrusted.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/accounts")).andExpect(status().isUnauthorized());
    }
}
