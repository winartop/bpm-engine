package com.bpmengine.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bpmengine.entity.IdempotencyKey;
import com.bpmengine.exception.IdempotencyKeyReuseException;
import com.bpmengine.repository.IdempotencyKeyRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class IdempotencyServiceTest {

    record Req(String name) { }

    record Res(String id) { }

    private static final UUID KEY = UUID.randomUUID();
    private static final String PATH = "/api/v1/applications";

    private final IdempotencyKeyRepository keys = mock(IdempotencyKeyRepository.class);
    private final IdempotencyService service = new IdempotencyService(keys,
            new TransactionTemplate(mock(PlatformTransactionManager.class)), new ObjectMapper());

    @SuppressWarnings("unchecked")
    private final Supplier<Res> action = mock(Supplier.class);

    private IdempotencyService.Result<Res> execute(Req request) {
        return service.execute(KEY, PATH, request, Res.class, 202, action);
    }

    /** Runs one successful request and returns the row it stored. */
    private IdempotencyKey storedRow(Req request) {
        when(action.get()).thenReturn(new Res("app-1"));
        execute(request);
        ArgumentCaptor<IdempotencyKey> captor = ArgumentCaptor.forClass(IdempotencyKey.class);
        verify(keys).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @Test
    void newKeyClaimsKeyBeforeRunningActionAndStoresResponse() {
        when(action.get()).thenReturn(new Res("app-1"));

        IdempotencyService.Result<Res> result = execute(new Req("a"));

        assertThat(result).isEqualTo(new IdempotencyService.Result<>(202, new Res("app-1")));
        ArgumentCaptor<IdempotencyKey> captor = ArgumentCaptor.forClass(IdempotencyKey.class);
        InOrder order = inOrder(keys, action);
        order.verify(keys).saveAndFlush(captor.capture());
        order.verify(action).get();
        IdempotencyKey row = captor.getValue();
        assertThat(row.getRequestHash()).matches("[0-9a-f]{64}");
        assertThat(row.getResponseStatus()).isEqualTo(202);
        assertThat(row.getResponseBody()).isEqualTo("{\"id\":\"app-1\"}");
    }

    @Test
    void sameKeySameRequestReplaysWithoutRunningAction() {
        IdempotencyKey row = storedRow(new Req("a"));
        when(keys.findById(row.getId())).thenReturn(Optional.of(row));
        when(action.get()).thenReturn(new Res("app-2"));

        assertThat(execute(new Req("a"))).isEqualTo(new IdempotencyService.Result<>(202, new Res("app-1")));
        verify(action).get(); // only the first request
    }

    @Test
    void sameKeyDifferentRequestThrowsReuse() {
        IdempotencyKey row = storedRow(new Req("a"));
        when(keys.findById(row.getId())).thenReturn(Optional.of(row));

        assertThatThrownBy(() -> execute(new Req("b"))).isInstanceOf(IdempotencyKeyReuseException.class);
    }

    @Test
    void lostRaceReplaysWinnerResponse() {
        IdempotencyKey winner = storedRow(new Req("a"));
        IdempotencyKeyRepository racing = mock(IdempotencyKeyRepository.class);
        when(racing.findById(winner.getId())).thenReturn(Optional.empty(), Optional.of(winner));
        when(racing.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate key"));
        IdempotencyService loser = new IdempotencyService(racing,
                new TransactionTemplate(mock(PlatformTransactionManager.class)), new ObjectMapper());
        @SuppressWarnings("unchecked")
        Supplier<Res> loserAction = mock(Supplier.class);

        assertThat(loser.execute(KEY, PATH, new Req("a"), Res.class, 202, loserAction).body())
                .isEqualTo(new Res("app-1"));
        verify(loserAction, never()).get();
    }

    @Test
    void otherConstraintViolationIsRethrown() {
        when(keys.findById(any())).thenReturn(Optional.empty());
        when(action.get()).thenThrow(new DataIntegrityViolationException("uk_applications_application_number"));

        assertThatThrownBy(() -> execute(new Req("a")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_applications_application_number");
    }
}
