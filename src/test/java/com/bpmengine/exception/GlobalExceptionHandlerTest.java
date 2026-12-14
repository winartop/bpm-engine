package com.bpmengine.exception;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bpmengine.config.CorrelationIdFilter;
import com.bpmengine.entity.Application;
import com.bpmengine.constant.ApplicationStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = GlobalExceptionHandlerTest.ThrowingController.class)
@Import({GlobalExceptionHandlerTest.ThrowingController.class, CorrelationIdFilter.class})
class GlobalExceptionHandlerTest {

    static final UUID APP_ID = UUID.fromString("0190a1b2-0000-7000-8000-000000000001");

    @Autowired MockMvc mvc;

    @RestController
    static class ThrowingController {
        @GetMapping("/test/not-found")
        void notFound() { throw new ApplicationNotFoundException(APP_ID); }

        @GetMapping("/test/invalid-state")
        void invalidState() { throw new IllegalStateTransitionException(ApplicationStatus.APPROVED, ApplicationStatus.SCORING); }

        @GetMapping("/test/key-reuse")
        void keyReuse() { throw new IdempotencyKeyReuseException(APP_ID); }

        @GetMapping("/test/optimistic-lock")
        void optimisticLock() { throw new ObjectOptimisticLockingFailureException(Application.class, APP_ID); }

        @GetMapping("/test/unexpected")
        void unexpected() { throw new IllegalStateException("db password is hunter2"); }

        @PostMapping("/test/validate")
        void validate(@Valid @RequestBody Body body) { }

        @GetMapping("/test/header")
        void requiresHeader(@RequestHeader("X-Idempotency-Key") UUID key) { }
    }

    record Body(@NotBlank String applicantName) { }

    @Test
    void notFoundIs404() throws Exception {
        expectProblem(mvc.perform(get("/test/not-found")), 404, "urn:problem:bpm-engine:not-found")
                .andExpect(jsonPath("$.detail").value(containsString(APP_ID.toString())));
    }

    @Test
    void illegalTransitionIs409InvalidState() throws Exception {
        expectProblem(mvc.perform(get("/test/invalid-state")), 409, "urn:problem:bpm-engine:invalid-state")
                .andExpect(jsonPath("$.detail").value(containsString("APPROVED")));
    }

    @Test
    void keyReuseIs422() throws Exception {
        expectProblem(mvc.perform(get("/test/key-reuse")), 422, "urn:problem:bpm-engine:idempotency-key-reuse");
    }

    @Test
    void optimisticLockIs409ConcurrentModification() throws Exception {
        expectProblem(mvc.perform(get("/test/optimistic-lock")), 409, "urn:problem:bpm-engine:concurrent-modification");
    }

    @Test
    void unexpectedErrorIs500WithoutLeakingInternals() throws Exception {
        expectProblem(mvc.perform(get("/test/unexpected")), 500, "about:blank")
                .andExpect(content().string(not(containsString("hunter2"))));
    }

    @Test
    void invalidBodyIs400WithFieldErrors() throws Exception {
        expectProblem(mvc.perform(post("/test/validate").contentType(MediaType.APPLICATION_JSON).content("{}")),
                400, "urn:problem:bpm-engine:validation-error")
                .andExpect(jsonPath("$.errors[0].field").value("applicantName"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
    }

    @Test
    void missingHeaderIs400ValidationError() throws Exception {
        expectProblem(mvc.perform(get("/test/header")), 400, "urn:problem:bpm-engine:validation-error");
    }

    @Test
    void malformedHeaderIs400ValidationError() throws Exception {
        expectProblem(mvc.perform(get("/test/header").header("X-Idempotency-Key", "not-a-uuid")),
                400, "urn:problem:bpm-engine:validation-error");
    }

    @Test
    void problemCarriesTheSameCorrelationIdAsTheResponseHeader() throws Exception {
        mvc.perform(get("/test/not-found").header(CorrelationIdFilter.HEADER, "trace-123"))
                .andExpect(header().string(CorrelationIdFilter.HEADER, "trace-123"))
                .andExpect(jsonPath("$.correlationId").value("trace-123"));
    }

    private ResultActions expectProblem(ResultActions result, int status, String type) throws Exception {
        return result
                .andExpect(status().is(status))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(type))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.instance").value(containsString("/test/")))
                .andExpect(jsonPath("$.correlationId").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }
}
