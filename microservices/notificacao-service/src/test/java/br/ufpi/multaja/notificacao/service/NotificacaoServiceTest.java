package br.ufpi.multaja.notificacao.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.ufpi.multaja.api.notificacao.MotivoBloqueio;
import br.ufpi.multaja.api.notificacao.NotificacaoDto;
import br.ufpi.multaja.api.notificacao.NovaNotificacaoRequest;
import br.ufpi.multaja.api.notificacao.StatusNotificacao;
import br.ufpi.multaja.api.usuario.UnidadeDto;
import br.ufpi.multaja.notificacao.client.UsuarioGateway;
import br.ufpi.multaja.notificacao.entity.Notificacao;
import br.ufpi.multaja.notificacao.entity.TipoInfracao;
import br.ufpi.multaja.notificacao.repository.NotificacaoRepository;
import br.ufpi.multaja.notificacao.repository.TipoInfracaoRepository;
import br.ufpi.multaja.util.BadRequestException;
import br.ufpi.multaja.util.ConflictException;
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.ServiceUnavailableException;
import br.ufpi.multaja.util.UnprocessableEntityException;
import br.ufpi.multaja.util.UserContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Owner isolation by id: a foreign id and a missing id are indistinguishable (404, same message). */
class NotificacaoServiceTest {

    static final String NAO_ENCONTRADA = "Notificação não encontrada.";

    final NotificacaoRepository repository = mock(NotificacaoRepository.class);
    final TipoInfracaoRepository tipoRepository = mock(TipoInfracaoRepository.class);
    final UsuarioGateway usuarioGateway = mock(UsuarioGateway.class);
    final Clock clock = Clock.fixed(Instant.parse("2026-12-06T17:30:00Z"), ZoneId.of("America/Fortaleza"));
    final NotificacaoService service = new NotificacaoService(repository, tipoRepository, usuarioGateway, clock);

    static Notificacao ownedBy(Long proprietarioId, StatusNotificacao status) {
        return new Notificacao(1L, "Apto 101", proprietarioId, new TipoInfracao("Barulho excessivo"),
                "Som alto após as 22h.", LocalDate.of(2026, 12, 3), Instant.parse("2026-12-04T15:00:00Z"), status);
    }

    @Test
    void foreignOwnerGetsNotFound() {
        when(repository.buscar(1L)).thenReturn(Optional.of(ownedBy(2L, StatusNotificacao.PENDENTE)));

        assertThatThrownBy(() -> service.buscar(1L, new UserContext(3L, "PROPRIETARIO")))
                .isInstanceOf(NotFoundException.class)
                .hasMessage(NAO_ENCONTRADA);
    }

    @Test
    void missingIdGetsTheSameMessage() {
        when(repository.buscar(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.buscar(999L, new UserContext(3L, "PROPRIETARIO")))
                .isInstanceOf(NotFoundException.class)
                .hasMessage(NAO_ENCONTRADA);
    }

    @Test
    void owningOwnerGetsTheDto() {
        when(repository.buscar(1L)).thenReturn(Optional.of(ownedBy(2L, StatusNotificacao.PENDENTE)));

        NotificacaoDto dto = service.buscar(1L, new UserContext(2L, "PROPRIETARIO"));

        assertThat(dto.proprietarioId()).isEqualTo(2L);
        assertThat(dto.unidadeCodigo()).isEqualTo("Apto 101");
        assertThat(dto.tipoInfracaoNome()).isEqualTo("Barulho excessivo");
    }

    @Test
    void adminGetsTheDtoOfAnyOwner() {
        when(repository.buscar(1L)).thenReturn(Optional.of(ownedBy(2L, StatusNotificacao.PENDENTE)));

        NotificacaoDto dto = service.buscar(1L, new UserContext(1L, "ADMIN"));

        assertThat(dto.proprietarioId()).isEqualTo(2L);
    }

    @Test
    void openDisputeFlagIsTrueOnlyForContestada() {
        assertThat(NotificacaoService.toDto(ownedBy(2L, StatusNotificacao.CONTESTADA), clock).contestacaoEmAberto()).isTrue();
        assertThat(NotificacaoService.toDto(ownedBy(2L, StatusNotificacao.PENDENTE), clock).contestacaoEmAberto()).isFalse();
        assertThat(NotificacaoService.toDto(ownedBy(2L, StatusNotificacao.ENCERRADA), clock).contestacaoEmAberto()).isFalse();
    }

    @Test
    void listarDelegatesToFiltrarAndKeepsRepositoryOrder() {
        Notificacao nova = ownedBy(2L, StatusNotificacao.PENDENTE);
        Notificacao antiga = new Notificacao(1L, "Apto 101", 2L, new TipoInfracao("Animais em área comum"),
                "Cachorro solto.", LocalDate.of(2026, 12, 1), Instant.parse("2026-12-02T15:00:00Z"),
                StatusNotificacao.PENDENTE);
        when(repository.filtrar(1L, StatusNotificacao.PENDENTE)).thenReturn(List.of(nova, antiga));

        List<NotificacaoDto> lista = service.listar(1L, StatusNotificacao.PENDENTE);

        assertThat(lista).extracting(NotificacaoDto::tipoInfracaoNome)
                .containsExactly("Barulho excessivo", "Animais em área comum");
        verify(repository).filtrar(1L, StatusNotificacao.PENDENTE);
    }

    static NovaNotificacaoRequest req(String descricao) {
        return new NovaNotificacaoRequest(1L, 1L, descricao, LocalDate.of(2026, 12, 6));
    }

    @Test
    void registrarStoresTheSnapshotWithServerOwnedFields() {
        when(tipoRepository.findById(1L)).thenReturn(Optional.of(new TipoInfracao("Barulho excessivo")));
        when(usuarioGateway.buscarUnidade(1L)).thenReturn(new UnidadeDto(1L, "Apto 101", 2L));
        when(repository.save(any(Notificacao.class))).thenAnswer(i -> i.getArgument(0));

        NotificacaoDto dto = service.registrar(req("  texto  "));

        ArgumentCaptor<Notificacao> saved = ArgumentCaptor.forClass(Notificacao.class);
        verify(repository).save(saved.capture());
        Notificacao n = saved.getValue();
        assertThat(n.getStatus()).isEqualTo(StatusNotificacao.PENDENTE);
        assertThat(n.getProprietarioId()).isEqualTo(2L);
        assertThat(n.getUnidadeCodigo()).isEqualTo("Apto 101");
        assertThat(n.getDataRegistro()).isEqualTo(Instant.parse("2026-12-06T17:30:00Z"));
        assertThat(n.getDescricao()).isEqualTo("texto");
        assertThat(dto.status()).isEqualTo(StatusNotificacao.PENDENTE);
        assertThat(dto.contestacaoEmAberto()).isFalse();
    }

    @Test
    void registrarWithUnknownTypeIs400AndNothingElseHappens() {
        when(tipoRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.registrar(req("texto")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Tipo de infração não encontrado.");
        verify(usuarioGateway, never()).buscarUnidade(any());
        verify(repository, never()).save(any());
    }

    @Test
    void registrarPropagatesServiceUnavailableAndNeverSaves() {
        when(tipoRepository.findById(1L)).thenReturn(Optional.of(new TipoInfracao("Barulho excessivo")));
        when(usuarioGateway.buscarUnidade(1L)).thenThrow(new ServiceUnavailableException("indisponível"));

        assertThatThrownBy(() -> service.registrar(req("texto")))
                .isInstanceOf(ServiceUnavailableException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void registrarPropagatesUnknownUnitAndNeverSaves() {
        when(tipoRepository.findById(1L)).thenReturn(Optional.of(new TipoInfracao("Barulho excessivo")));
        when(usuarioGateway.buscarUnidade(1L)).thenThrow(new BadRequestException("Unidade não encontrada."));

        assertThatThrownBy(() -> service.registrar(req("texto")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Unidade não encontrada.");
        verify(repository, never()).save(any());
    }

    /** Registered 2026-11-27T12:00Z (D = 11-27, limit 12-02): expired at the fixture clock (2026-12-06). */
    static Notificacao expirada(Long proprietarioId) {
        return new Notificacao(1L, "Apto 101", proprietarioId, new TipoInfracao("Barulho excessivo"),
                "Som alto após as 22h.", LocalDate.of(2026, 11, 26), Instant.parse("2026-11-27T12:00:00Z"),
                StatusNotificacao.PENDENTE);
    }

    @Test
    void toDtoComputesTheDeadlineFieldsForEveryStatus() {
        NotificacaoDto pendente = NotificacaoService.toDto(ownedBy(2L, StatusNotificacao.PENDENTE), clock);
        NotificacaoDto contestada = NotificacaoService.toDto(ownedBy(2L, StatusNotificacao.CONTESTADA), clock);
        NotificacaoDto encerrada = NotificacaoService.toDto(ownedBy(2L, StatusNotificacao.ENCERRADA), clock);

        assertThat(pendente.prazoLimite()).isEqualTo(LocalDate.of(2026, 12, 9));
        assertThat(pendente.podeContestar()).isTrue();
        assertThat(pendente.motivoBloqueio()).isNull();
        assertThat(contestada.podeContestar()).isFalse();
        assertThat(contestada.motivoBloqueio()).isEqualTo(MotivoBloqueio.JA_CONTESTADA);
        assertThat(encerrada.podeContestar()).isFalse();
        assertThat(encerrada.motivoBloqueio()).isEqualTo(MotivoBloqueio.ENCERRADA);
    }

    @Test
    void toDtoOfAnExpiredPendenteIsBlockedByTheDeadline() {
        NotificacaoDto dto = NotificacaoService.toDto(expirada(2L), clock);

        assertThat(dto.prazoLimite()).isEqualTo(LocalDate.of(2026, 12, 2));
        assertThat(dto.podeContestar()).isFalse();
        assertThat(dto.motivoBloqueio()).isEqualTo(MotivoBloqueio.PRAZO_ENCERRADO);
    }

    @Test
    void contestarWithAForeignOwnerIsNotFound() {
        when(repository.buscarParaAtualizar(1L)).thenReturn(Optional.of(ownedBy(2L, StatusNotificacao.PENDENTE)));

        assertThatThrownBy(() -> service.contestar(1L, 3L))
                .isInstanceOf(NotFoundException.class)
                .hasMessage(NAO_ENCONTRADA);
    }

    @Test
    void contestarWithAnUnknownIdIsNotFoundWithTheSameMessage() {
        when(repository.buscarParaAtualizar(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.contestar(999L, 2L))
                .isInstanceOf(NotFoundException.class)
                .hasMessage(NAO_ENCONTRADA);
    }

    @Test
    void contestarOnAlreadyContestadaIsConflict() {
        when(repository.buscarParaAtualizar(1L)).thenReturn(Optional.of(ownedBy(2L, StatusNotificacao.CONTESTADA)));

        assertThatThrownBy(() -> service.contestar(1L, 2L))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Esta notificação já foi contestada.");
    }

    @Test
    void contestarOnEncerradaIsConflict() {
        when(repository.buscarParaAtualizar(1L)).thenReturn(Optional.of(ownedBy(2L, StatusNotificacao.ENCERRADA)));

        assertThatThrownBy(() -> service.contestar(1L, 2L))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Esta notificação está encerrada.");
    }

    @Test
    void contestarAfterTheDeadlineIsUnprocessableWithTheLimitDate() {
        when(repository.buscarParaAtualizar(1L)).thenReturn(Optional.of(expirada(2L)));

        assertThatThrownBy(() -> service.contestar(1L, 2L))
                .isInstanceOf(UnprocessableEntityException.class)
                .hasMessage("O prazo para contestar terminou em 02/12/2026.");
    }

    @Test
    void contestarWithinTheDeadlineMarksContestadaReadingThroughTheLockedQuery() {
        Notificacao n = ownedBy(2L, StatusNotificacao.PENDENTE);
        when(repository.buscarParaAtualizar(1L)).thenReturn(Optional.of(n));

        service.contestar(1L, 2L);

        assertThat(n.getStatus()).isEqualTo(StatusNotificacao.CONTESTADA);
        verify(repository).buscarParaAtualizar(1L);
        verify(repository, never()).buscar(any());
    }

    @Test
    void encerrarMovesContestadaToEncerrada() {
        Notificacao n = ownedBy(2L, StatusNotificacao.CONTESTADA);
        when(repository.buscarParaAtualizar(1L)).thenReturn(Optional.of(n));

        service.encerrar(1L);

        assertThat(n.getStatus()).isEqualTo(StatusNotificacao.ENCERRADA);
    }

    @Test
    void encerrarIsIdempotentOnEncerrada() {
        Notificacao n = ownedBy(2L, StatusNotificacao.ENCERRADA);
        when(repository.buscarParaAtualizar(1L)).thenReturn(Optional.of(n));

        service.encerrar(1L);

        assertThat(n.getStatus()).isEqualTo(StatusNotificacao.ENCERRADA);
    }

    @Test
    void encerrarOnPendenteIsConflict() {
        when(repository.buscarParaAtualizar(1L)).thenReturn(Optional.of(ownedBy(2L, StatusNotificacao.PENDENTE)));

        assertThatThrownBy(() -> service.encerrar(1L))
                .isInstanceOf(ConflictException.class)
                .hasMessage("A notificação não possui contestação em aberto.");
    }

    @Test
    void encerrarWithAnUnknownIdIsNotFound() {
        when(repository.buscarParaAtualizar(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.encerrar(999L))
                .isInstanceOf(NotFoundException.class)
                .hasMessage(NAO_ENCONTRADA);
    }

    @Test
    void entityTransitionsRejectEveryIllegalMove() {
        assertThatThrownBy(() -> ownedBy(2L, StatusNotificacao.CONTESTADA).marcarContestada())
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> ownedBy(2L, StatusNotificacao.ENCERRADA).marcarContestada())
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> ownedBy(2L, StatusNotificacao.PENDENTE).marcarEncerrada())
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> ownedBy(2L, StatusNotificacao.ENCERRADA).marcarEncerrada())
                .isInstanceOf(ConflictException.class);
    }
}
