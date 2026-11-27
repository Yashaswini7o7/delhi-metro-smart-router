package com.metro.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Boots the whole app (no ML service, no LLM key) and calls the real endpoints. */
@SpringBootTest
@AutoConfigureMockMvc
class ApiIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void routeEndpointReturnsARoute() throws Exception {
        mvc.perform(get("/api/v1/route").param("from", "Hauz Khas").param("to", "Rajiv Chowk")
                        .param("at", "2026-12-01T09:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interchanges").value(0))
                .andExpect(jsonPath("$.fareInr").value(32));
    }

    @Test
    void unknownStationGives404WithSuggestions() throws Exception {
        mvc.perform(get("/api/v1/route").param("from", "Noida").param("to", "Saket"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("STATION_NOT_FOUND"))
                .andExpect(jsonPath("$.suggestions").isNotEmpty());
    }

    @Test
    void askEndpointWorksWithoutAnLlmKey() throws Exception {
        mvc.perform(post("/api/v1/ask").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"from CP to Saket avoiding crowds\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.understood.from").value("Rajiv Chowk"))
                .andExpect(jsonPath("$.understood.mode").value("LEAST_CROWDED"))
                .andExpect(jsonPath("$.understood.parsedBy").value("rules"));
    }

    @Test
    void blankAskIsABadRequest() throws Exception {
        mvc.perform(post("/api/v1/ask").contentType(MediaType.APPLICATION_JSON).content("{\"query\":\"\"}"))
                .andExpect(status().isBadRequest());
    }
}
