package com.bpmengine.entity;

import com.bpmengine.constant.ApplicationStatus;
import com.bpmengine.exception.IllegalStateTransitionException;

import static com.bpmengine.constant.ApplicationStatus.APPROVED;
import static com.bpmengine.constant.ApplicationStatus.FAILED_DLQ;
import static com.bpmengine.constant.ApplicationStatus.MANUAL_REVIEW;
import static com.bpmengine.constant.ApplicationStatus.REJECTED;
import static com.bpmengine.constant.ApplicationStatus.SCORING;
import static com.bpmengine.constant.ApplicationStatus.SUBMITTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ApplicationTest {

    /** The transition matrix from TRD §2. Everything else must be rejected. */
    private static final Set<List<ApplicationStatus>> ALLOWED = Set.of(
            List.of(SUBMITTED, SCORING),
            List.of(SCORING, APPROVED),
            List.of(SCORING, REJECTED),
            List.of(SCORING, MANUAL_REVIEW),
            List.of(SCORING, FAILED_DLQ),
            List.of(MANUAL_REVIEW, APPROVED),
            List.of(MANUAL_REVIEW, REJECTED),
            List.of(FAILED_DLQ, SUBMITTED));

    private static final Instant SLA = Instant.parse("2026-12-15T08:00:00Z");

    @Test
    void submitStartsInSubmittedWithDefaults() {
        Application app = newApplication();

        assertThat(app.getId().version()).isEqualTo(7);
        assertThat(app.getStatus()).isEqualTo(SUBMITTED);
        assertThat(app.getRetryCount()).isZero();
        assertThat(app.isSlaBreached()).isFalse();
        assertThat(app.getSlaDeadline()).isEqualTo(SLA);
        assertThat(app.getCreditScore()).isNull();
        assertThat(app.getProcessInstanceId()).isNull();
    }

    static Stream<Arguments> allowedTransitions() {
        return ALLOWED.stream().map(t -> Arguments.of(t.get(0), t.get(1)));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("allowedTransitions")
    void allowedTransitionReturnsPreviousStatus(ApplicationStatus from, ApplicationStatus to) {
        Application app = applicationIn(from);

        ApplicationStatus previous = app.transitionTo(to);

        assertThat(previous).isEqualTo(from);
        assertThat(app.getStatus()).isEqualTo(to);
    }

    static Stream<Arguments> forbiddenTransitions() {
        return Arrays.stream(ApplicationStatus.values())
                .flatMap(from -> Arrays.stream(ApplicationStatus.values()).map(to -> List.of(from, to)))
                .filter(t -> !ALLOWED.contains(t))
                .map(t -> Arguments.of(t.get(0), t.get(1)));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("forbiddenTransitions")
    void forbiddenTransitionIsRejectedAndStatusUnchanged(ApplicationStatus from, ApplicationStatus to) {
        Application app = applicationIn(from);

        assertThatThrownBy(() -> app.transitionTo(to))
                .isInstanceOf(IllegalStateTransitionException.class)
                .hasMessageContaining(from.name())
                .hasMessageContaining(to.name());
        assertThat(app.getStatus()).isEqualTo(from);
    }

    @Test
    void incrementRetryCountDoesNotChangeStatus() {
        Application app = applicationIn(SCORING);

        app.incrementRetryCount();
        app.incrementRetryCount();

        assertThat(app.getRetryCount()).isEqualTo(2);
        assertThat(app.getStatus()).isEqualTo(SCORING);
    }

    @Test
    void manualRecoveryResetsRetryCountAndResubmits() {
        Application app = applicationIn(SCORING);
        app.incrementRetryCount();
        app.transitionTo(FAILED_DLQ);

        ApplicationStatus previous = app.recoverFromDlq();

        assertThat(previous).isEqualTo(FAILED_DLQ);
        assertThat(app.getStatus()).isEqualTo(SUBMITTED);
        assertThat(app.getRetryCount()).isZero();
        assertThat(app.getSlaDeadline()).isEqualTo(SLA);
    }

    @Test
    void manualRecoveryOutsideDlqIsRejectedWithoutResettingRetries() {
        Application app = applicationIn(SCORING);
        app.incrementRetryCount();

        assertThatThrownBy(app::recoverFromDlq).isInstanceOf(IllegalStateTransitionException.class);
        assertThat(app.getRetryCount()).isEqualTo(1);
    }

    @Test
    void recordsCreditScoreProcessInstanceAndSlaBreach() {
        Application app = newApplication();

        app.assignProcessInstance("pi-1");
        app.recordCreditScore(612);
        app.markSlaBreached();

        assertThat(app.getProcessInstanceId()).isEqualTo("pi-1");
        assertThat(app.getCreditScore()).isEqualTo(612);
        assertThat(app.isSlaBreached()).isTrue();
    }

    private static Application newApplication() {
        return Application.submit("APP-20261214-0001", "Jane Doe", "3171234567890001",
                new BigDecimal("25000000.00"), 24, SLA);
    }

    private static Application applicationIn(ApplicationStatus status) {
        Application app = newApplication();
        switch (status) {
            case SUBMITTED -> { }
            case SCORING -> app.transitionTo(SCORING);
            case APPROVED, REJECTED, MANUAL_REVIEW, FAILED_DLQ -> {
                app.transitionTo(SCORING);
                app.transitionTo(status);
            }
        }
        return app;
    }
}
