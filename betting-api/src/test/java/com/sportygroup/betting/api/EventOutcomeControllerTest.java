package com.sportygroup.betting.api;

import com.sportygroup.betting.api.dto.EventOutcomeRequest;
import com.sportygroup.betting.api.service.EventOutcomeService;
import com.sportygroup.betting.api.service.EventPublicationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.concurrent.TimeoutException;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EventOutcomeController.class)
class EventOutcomeControllerTest {
    private static final String PATH = "/api/events/outcomes";
    private static final String VALID = """
            {"eventId":1001,"eventName":"India vs Australia","eventWinnerId":10}
            """;
    private static final EventOutcomeRequest REQUEST = new EventOutcomeRequest(1001L, "India vs Australia", 10L);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private EventOutcomeService service;

    @Test
    void acceptsValidOutcomeAfterPublication() throws Exception {
        submit(VALID).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.eventId").value(1001))
                .andExpect(jsonPath("$.message").value("Event outcome published successfully"));
        verify(service).publishOutcome(REQUEST);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"eventName":"Final","eventWinnerId":10} | eventId | Event ID is required
            {"eventId":1,"eventWinnerId":10} | eventName | Event name is required
            {"eventId":1,"eventName":"Final"} | eventWinnerId | Event winner ID is required
            {"eventId":-1,"eventName":"Final","eventWinnerId":10} | eventId | Event ID must be positive
            {"eventId":0,"eventName":"Final","eventWinnerId":10} | eventId | Event ID must be positive
            {"eventId":1,"eventName":"  ","eventWinnerId":10} | eventName | Event name is required
            {"eventId":1,"eventName":"Final","eventWinnerId":0} | eventWinnerId | Event winner ID must be positive
            {"eventId":1,"eventName":"Final","eventWinnerId":-1} | eventWinnerId | Event winner ID must be positive
            """)
    void reportsInvalidFieldWithoutPublishing(String body, String field, String message) throws Exception {
        problem(submit(body), 400, "Validation failed")
                .andExpect(jsonPath("$.errors." + field + "[0]").value(message));
        verifyNoInteractions(service);
    }

    @Test
    void reportsAllMissingFieldsTogether() throws Exception {
        problem(submit("{}"), 400, "Validation failed")
                .andExpect(jsonPath("$.detail").value("One or more request fields are invalid"))
                .andExpect(jsonPath("$.errors.eventId[0]").value("Event ID is required"))
                .andExpect(jsonPath("$.errors.eventName[0]").value("Event name is required"))
                .andExpect(jsonPath("$.errors.eventWinnerId[0]").value("Event winner ID is required"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "{\"eventId\":\"1001\"}", "{\"eventId\":1.5}",
            "{\"eventName\":42}", "{\"eventWinnerId\":false}"})
    void rejectsMissingMalformedOrWronglyTypedBody(String body) throws Exception {
        problem(submit(body), 400, "Invalid request body")
                .andExpect(jsonPath("$.detail").value("Request body contains malformed JSON or invalid field types"));
        verifyNoInteractions(service);
    }

    @Test
    void preservesSupportedMediaTypesOnUnsupportedContentType() throws Exception {
        problem(mvc.perform(post(PATH).contentType(MediaType.TEXT_PLAIN).content(VALID)),
                415, "Unsupported Media Type")
                .andExpect(header().string("Accept", containsString("application/json")));
        verifyNoInteractions(service);
    }

    @Test
    void preservesAllowHeaderOnUnsupportedMethod() throws Exception {
        problem(mvc.perform(get(PATH)), 405, "Method Not Allowed")
                .andExpect(header().string("Allow", containsString("POST")));
        verifyNoInteractions(service);
    }

    @Test
    void reportsUncertainPublicationWithoutDisclosingBrokerDetails() throws Exception {
        doThrow(new EventPublicationException("private-broker", new TimeoutException()))
                .when(service).publishOutcome(REQUEST);

        problem(submit(VALID), 503, "Event publication failed")
                .andExpect(jsonPath("$.detail").value("Unable to confirm event publication. Please try again later."))
                .andExpect(content().string(not(containsString("private-broker"))));
    }

    @Test
    void hidesUnexpectedExceptionDetails() throws Exception {
        doThrow(new IllegalStateException("sensitive details")).when(service).publishOutcome(REQUEST);

        problem(submit(VALID), 500, "Internal server error")
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred while processing the request"))
                .andExpect(content().string(not(containsString("sensitive details"))));
    }

    private ResultActions submit(String body) throws Exception {
        return mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions problem(ResultActions response, int code, String title) throws Exception {
        return response.andExpect(status().is(code))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value(title))
                .andExpect(jsonPath("$.status").value(code))
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.instance").value(PATH))
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(content().string(not(containsString("Exception"))));
    }
}
