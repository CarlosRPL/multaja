package br.ufpi.multaja.notificacao.service;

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
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.UserContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class NotificacaoService {
    private final NotificacaoRepository repository;
    private final TipoInfracaoRepository tipoRepository;
    private final UsuarioGateway usuarioGateway;
    private final Clock clock;

    public NotificacaoService(NotificacaoRepository repository, TipoInfracaoRepository tipoRepository,
            UsuarioGateway usuarioGateway, Clock clock) {
        this.repository = repository;
        this.tipoRepository = tipoRepository;
        this.usuarioGateway = usuarioGateway;
        this.clock = clock;
    }

    /**
     * Deliberately NOT transactional: no database transaction is held open during the remote call, and the owner is
     * resolved BEFORE anything is written, so a 400/503 from usuario-service leaves nothing persisted. Owner, unit
     * code, status and registration time never come from the client.
     */
    public NotificacaoDto registrar(NovaNotificacaoRequest req) {
        TipoInfracao tipo = tipoRepository.findById(req.tipoInfracaoId())
                .orElseThrow(() -> new BadRequestException("Tipo de infração não encontrado."));
        UnidadeDto u = usuarioGateway.buscarUnidade(req.unidadeId());
        Notificacao n = new Notificacao(u.id(), u.codigo(), u.proprietarioId(), tipo, req.descricao().trim(),
                req.dataOcorrencia(), Instant.now(clock).truncatedTo(ChronoUnit.MILLIS), StatusNotificacao.PENDENTE);
        return toDto(repository.save(n));
    }

    /** Stateless: the owner id is a parameter of every call, nothing is cached or kept in fields. */
    public List<NotificacaoDto> listarMinhas(Long proprietarioId) {
        return repository.minhas(proprietarioId).stream().map(NotificacaoService::toDto).toList();
    }

    /**
     * Owner isolation by id: a foreign id and a missing id raise the same NotFoundException (same message), so the
     * response never reveals whether the notification exists. ADMIN sees any notification.
     */
    public NotificacaoDto buscar(Long id, UserContext ctx) {
        return repository.buscar(id)
                .filter(n -> ctx.isAdmin() || n.getProprietarioId().equals(ctx.userId()))
                .map(NotificacaoService::toDto)
                .orElseThrow(() -> new NotFoundException("Notificação não encontrada."));
    }

    /** Admin list: null filters mean "no restriction"; the repository already orders newest first. */
    public List<NotificacaoDto> listar(Long unidadeId, StatusNotificacao status) {
        return repository.filtrar(unidadeId, status).stream().map(NotificacaoService::toDto).toList();
    }

    public static NotificacaoDto toDto(Notificacao n) {
        return new NotificacaoDto(n.getId(), n.getUnidadeId(), n.getUnidadeCodigo(), n.getProprietarioId(),
                n.getTipoInfracao().getId(), n.getTipoInfracao().getNome(), n.getDescricao(),
                n.getDataOcorrencia(), n.getDataRegistro(), n.getStatus(),
                n.getStatus() == StatusNotificacao.CONTESTADA);
    }
}
