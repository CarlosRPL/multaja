package br.ufpi.multaja.notificacao.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.ufpi.multaja.api.notificacao.NotificacaoDto;
import br.ufpi.multaja.api.notificacao.StatusNotificacao;
import br.ufpi.multaja.notificacao.client.UsuarioGateway;
import br.ufpi.multaja.notificacao.entity.Notificacao;
import br.ufpi.multaja.notificacao.entity.TipoInfracao;
import br.ufpi.multaja.notificacao.repository.NotificacaoRepository;
import br.ufpi.multaja.notificacao.repository.TipoInfracaoRepository;
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.UserContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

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
        assertThat(NotificacaoService.toDto(ownedBy(2L, StatusNotificacao.CONTESTADA)).contestacaoEmAberto()).isTrue();
        assertThat(NotificacaoService.toDto(ownedBy(2L, StatusNotificacao.PENDENTE)).contestacaoEmAberto()).isFalse();
        assertThat(NotificacaoService.toDto(ownedBy(2L, StatusNotificacao.ENCERRADA)).contestacaoEmAberto()).isFalse();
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
}
