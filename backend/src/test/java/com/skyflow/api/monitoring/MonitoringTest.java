package com.skyflow.api.monitoring;

import com.skyflow.api.IntegrationTest;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
class MonitoringTest extends IntegrationTest {

    @Autowired
    private MeterRegistry registry;

    @Test
    void everyAnswerHasARequestId() throws Exception {
        mockMvc.perform(get("/api/airports"))
                .andExpect(header().string("X-Request-Id", matchesPattern("[0-9a-f]{32}")));
        mockMvc.perform(get("/api/airports").header("X-Request-Id", "from-nginx-123"))
                .andExpect(header().string("X-Request-Id", "from-nginx-123"));
    }

    @Test
    void aDangerousRequestIdIsReplaced() throws Exception {
        mockMvc.perform(get("/api/airports").header("X-Request-Id", "12345678 ERROR fake log line"))
                .andExpect(header().string("X-Request-Id", matchesPattern("[0-9a-f]{32}")));
    }

    @Test
    void aFailedRequestIsLoggedWithItsIdButWithoutTheLastName(CapturedOutput output) throws Exception {
        var request = new MockHttpServletRequest("GET", "/api/bookings/ABC234");
        request.setQueryString("lastName=Patel");
        request.addHeader("X-Request-Id", "failed-request-1");

        new RequestIdFilter().doFilter(request, new MockHttpServletResponse(), (req, res) ->
                ((MockHttpServletResponse) res).setStatus(500));

        assertThat(output).contains("[failed-request-1]").contains("GET /api/bookings/ABC234 -> 500")
                .doesNotContain("lastName=Patel");
    }

    @Test
    void bookingsAreCountedButFailedOnesAreNot() throws Exception {
        double held = count("held");
        double confirmed = count("confirmed");
        double cancelled = count("cancelled");

        String reference = holdTwoSeats("SF101");
        payFor(reference, "Patel");
        mockMvc.perform(post("/api/bookings/{ref}/cancel", reference)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lastName\": \"Patel\"}")).andExpect(status().isOk());
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isBadRequest());

        assertThat(count("held")).isEqualTo(held + 1);
        assertThat(count("confirmed")).isEqualTo(confirmed + 1);
        assertThat(count("cancelled")).isEqualTo(cancelled + 1);
    }

    /** Online, port 8080 is open to everyone: the numbers must not be there unless we ask for them. */
    @Test
    void theNumbersAreNotPublicByDefault() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")).andExpect(status().isNotFound());
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    private double count(String event) {
        return registry.get("skyflow.bookings").tag("event", event).counter().count();
    }
}
