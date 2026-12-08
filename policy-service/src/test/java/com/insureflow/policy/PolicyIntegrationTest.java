package com.insureflow.policy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.insureflow.common.web.InsureFlowHeaders;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability(tracing = false)
@ActiveProfiles({"test", "text-logs"})
class PolicyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void unauthenticatedPolicyRequestReturns401WithCorrelationId() throws Exception {
        mockMvc.perform(get("/api/policies")
                        .header(InsureFlowHeaders.CORRELATION_ID_HEADER, "corr-test-401"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(InsureFlowHeaders.CORRELATION_ID_HEADER, "corr-test-401"))
                .andExpect(jsonPath("$.correlationId").value("corr-test-401"));
    }

    @Test
    void fullPolicyCrudAndRoleAccessWorkflow() throws Exception {
        String customerToken = login("customer1", "Customer@123");
        String customer2Token = login("customer2", "Customer@123");
        String adjusterToken = login("adjuster1", "Adjuster@123");

        // Customer calculates a premium quote before purchasing
        String quoteBody = """
                {
                  "policyType": "LIFE",
                  "coverageAmount": 120000.00,
                  "deductible": 1000.00,
                  "holderAge": 34,
                  "riskTier": "LOW"
                }
                """;
        mockMvc.perform(post("/api/policies/calculate-premium")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(quoteBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.annualPremium").isNumber())
                .andExpect(jsonPath("$.monthlyPremium").isNumber());

        // Customer creates a policy
        String createBody = """
                {
                  "holderName": "Alex Rivera",
                  "policyType": "LIFE",
                  "coverageAmount": 120000.00,
                  "deductible": 1000.00,
                  "holderAge": 34,
                  "riskTier": "LOW"
                }
                """;
        MvcResult createResult = mockMvc.perform(post("/api/policies")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.policyType").value("LIFE"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();

        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString());
        long policyId = created.get("id").asLong();

        // Customer2 cannot view Customer1's policy
        mockMvc.perform(get("/api/policies/{id}", policyId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer2Token))
                .andExpect(status().isForbidden());

        // Adjuster can view all policies and verify coverage
        mockMvc.perform(get("/api/policies/{id}/verify?claimAmount=5000.00", policyId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adjusterToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true));

        // Owner updates policy and recalculates premium
        String updateBody = """
                {
                  "holderName": "Alex Rivera",
                  "policyType": "LIFE",
                  "coverageAmount": 150000.00,
                  "deductible": 1000.00,
                  "holderAge": 34,
                  "riskTier": "MEDIUM"
                }
                """;
        mockMvc.perform(put("/api/policies/{id}", policyId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverageAmount").value(150000.0));

        // Owner cancels via DELETE
        mockMvc.perform(delete("/api/policies/{id}", policyId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isNoContent());

        // Verify reflects CANCELLED
        mockMvc.perform(get("/api/policies/{id}/verify", policyId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void registerCustomerAndExposeActuatorHealth() throws Exception {
        String regBody = """
                {
                  "username": "newcust99",
                  "email": "newcust99@insureflow.io",
                  "fullName": "Sam Taylor",
                  "password": "Password@123"
                }
                """;
        MvcResult res = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(regBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role").value("CUSTOMER"))
                .andReturn();

        assertThat(objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText())
                .isNotBlank();

        // Duplicate username -> 409 Conflict
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(regBody))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/metrics/insureflow.premium.calculations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("insureflow.premium.calculations"));

        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk());
    }

    private String login(String username, String password) throws Exception {
        String body = """
                {"usernameOrEmail": "%s", "password": "%s"}
                """.formatted(username, password);
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken")
                .asText();
    }
}
