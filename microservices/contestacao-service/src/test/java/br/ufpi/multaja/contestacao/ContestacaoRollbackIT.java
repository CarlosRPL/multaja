package br.ufpi.multaja.contestacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import br.ufpi.multaja.api.contestacao.ContestacaoDto;
import br.ufpi.multaja.api.contestacao.StatusContestacao;
import br.ufpi.multaja.contestacao.client.NotificacaoGateway;
import br.ufpi.multaja.contestacao.service.ContestacaoService;
import br.ufpi.multaja.util.BadRequestException;
import br.ufpi.multaja.util.ConflictException;
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.ServiceUnavailableException;
import br.ufpi.multaja.util.UnprocessableEntityException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Rollback and race proof on real PostgreSQL 17 (ARQ-04, QUAL-01). Deliberately NO transaction on this class or its
 * methods: a test-managed transaction would wrap the service call and hide the very rollback under test. The remote
 * dependency is a mock; only the database is real. Skipped (never failed) where no Docker daemon is reachable.
 */
@SpringBootTest(properties = "eureka.client.enabled=false")
@Testcontainers(disabledWithoutDocker = true)
class ContestacaoRollbackIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired ContestacaoService service;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean NotificacaoGateway gateway;

    @AfterEach
    void cleanTestRows() {
        jdbc.update("delete from contestacao where notificacao_id >= 9000");
    }

    int rows(long notificacaoId) {
        return jdbc.queryForObject("select count(*) from contestacao where notificacao_id = ?", Integer.class, notificacaoId);
    }

    long seedAwaiting(long notificacaoId) {
        return jdbc.queryForObject("""
                insert into contestacao (notificacao_id, proprietario_id, texto, data_envio, status)
                values (?, 2, 'Texto', now(), 'AGUARDANDO_ANALISE') returning id""", Long.class, notificacaoId);
    }

    Map<String, Object> row(long id) {
        return jdbc.queryForMap("select status, justificativa, data_analise from contestacao where id = ?", id);
    }

    /** Runs both tasks at the same instant; each result is the value or the cause of the ExecutionException. */
    static List<Object> race(Callable<?> a, Callable<?> b) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<?> task : List.of(a, b)) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> f : futures) {
                try {
                    results.add(f.get());
                } catch (ExecutionException e) {
                    results.add(e.getCause());
                }
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    static long failures(List<Object> results, Class<? extends Throwable> type) {
        return results.stream().filter(type::isInstance).count();
    }

    static long successes(List<Object> results) {
        return results.stream().filter(r -> !(r instanceof Throwable)).count();
    }

    @Test
    void flywayIsAtVersion3AndTheDemoDisputesAreSeeded() {
        String version = jdbc.queryForObject(
                "select version from flyway_schema_history where success order by installed_rank desc limit 1", String.class);
        List<Map<String, Object>> seeded = jdbc.queryForList(
                "select notificacao_id, proprietario_id, status from contestacao where id in (1, 2, 3) order by id");

        assertThat(version).isEqualTo("3");
        assertThat(seeded).hasSize(3);
        assertThat(seeded.get(0)).containsEntry("notificacao_id", 101L).containsEntry("proprietario_id", 4L)
                .containsEntry("status", "AGUARDANDO_ANALISE");
        assertThat(seeded.get(1)).containsEntry("notificacao_id", 102L).containsEntry("proprietario_id", 2L)
                .containsEntry("status", "ACEITA");
        assertThat(seeded.get(2)).containsEntry("notificacao_id", 103L).containsEntry("proprietario_id", 3L)
                .containsEntry("status", "REJEITADA");
    }

    @Test
    void contestarWithASuccessfulRemoteCallCommitsExactlyOneRow() {
        doNothing().when(gateway).contestar(anyLong(), anyLong());

        ContestacaoDto dto = service.contestar(9001L, "Não fui eu.", 2L);

        assertThat(dto.status()).isEqualTo(StatusContestacao.AGUARDANDO_ANALISE);
        assertThat(rows(9001L)).isEqualTo(1);
    }

    @Test
    void everyRemoteFailureRollsTheInsertBack() {
        RuntimeException[] failures = {
                new UnprocessableEntityException("O prazo para contestar terminou em 01/12/2026."),
                new ConflictException("Esta notificação está encerrada."),
                new NotFoundException("Notificação não encontrada."),
                new ServiceUnavailableException("Serviço de notificações indisponível, tente novamente.")};
        long id = 9010L;

        for (RuntimeException failure : failures) {
            doThrow(failure).when(gateway).contestar(anyLong(), anyLong());
            long notificacaoId = id++;

            assertThatThrownBy(() -> service.contestar(notificacaoId, "Texto", 2L)).isInstanceOf(failure.getClass());
            assertThat(rows(notificacaoId)).as("rows after " + failure.getClass().getSimpleName()).isZero();
        }
    }

    @Test
    void twoConcurrentSubmissionsGiveOneSuccessOneConflictOneRowAndOneRemoteCall() throws Exception {
        doAnswer(inv -> {
            Thread.sleep(600);
            return null;
        }).when(gateway).contestar(anyLong(), anyLong());

        List<Object> results = race(() -> service.contestar(9020L, "Texto A", 2L), () -> service.contestar(9020L, "Texto B", 2L));

        assertThat(successes(results)).isEqualTo(1);
        assertThat(failures(results, ConflictException.class)).isEqualTo(1);
        assertThat(rows(9020L)).isEqualTo(1);
        verify(gateway, times(1)).contestar(anyLong(), anyLong());
    }

    @Test
    void anOutageWhileClosingLeavesTheDisputeUntouchedAndTheSameRequestSucceedsAfterRecovery() {
        long id = seedAwaiting(9030L);
        doThrow(new ServiceUnavailableException("Serviço de notificações indisponível, tente novamente."))
                .when(gateway).encerrar(9030L);

        assertThatThrownBy(() -> service.responder(id, true, null)).isInstanceOf(ServiceUnavailableException.class);

        Map<String, Object> after = row(id);
        assertThat(after.get("status")).isEqualTo("AGUARDANDO_ANALISE");
        assertThat(after.get("justificativa")).isNull();
        assertThat(after.get("data_analise")).isNull();

        doNothing().when(gateway).encerrar(9030L); // recovery: /encerrar is idempotent, the same request now succeeds
        assertThat(service.responder(id, true, null).status()).isEqualTo(StatusContestacao.ACEITA);
        assertThat(row(id).get("status")).isEqualTo("ACEITA");
    }

    @Test
    void twoConcurrentAnswersGiveOneSuccessOneConflictAndOneClose() throws Exception {
        long id = seedAwaiting(9040L);
        doAnswer(inv -> {
            Thread.sleep(600);
            return null;
        }).when(gateway).encerrar(anyLong());

        List<Object> results = race(() -> service.responder(id, true, null), () -> service.responder(id, true, null));

        assertThat(successes(results)).isEqualTo(1);
        assertThat(failures(results, ConflictException.class)).isEqualTo(1);
        assertThat(row(id).get("status")).isEqualTo("ACEITA");
        verify(gateway, times(1)).encerrar(9040L);
    }

    @Test
    void theDatabaseItselfRefusesARejectionWithABlankJustification() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into contestacao (notificacao_id, proprietario_id, texto, data_envio, status, justificativa, data_analise)
                values (9050, 2, 'Texto', now(), 'REJEITADA', ' ', now())"""))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_contestacao_rejeicao");
        assertThat(rows(9050L)).isZero();
    }

    @Test
    void aValidationFailureOnTheAnswerNeverTouchesTheRemoteService() {
        long id = seedAwaiting(9060L);

        assertThatThrownBy(() -> service.responder(id, false, "   ")).isInstanceOf(BadRequestException.class);
        verifyNoInteractions(gateway);
        assertThat(row(id).get("status")).isEqualTo("AGUARDANDO_ANALISE");
    }
}
