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
import br.ufpi.multaja.api.notificacao.MotivoBloqueio;
import br.ufpi.multaja.util.BadRequestException;
import br.ufpi.multaja.util.ConflictException;
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.UnprocessableEntityException;
import br.ufpi.multaja.util.UserContext;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificacaoService {
    private static final DateTimeFormatter DD_MM_YYYY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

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
        return toDto(repository.save(n), clock);
    }

    /** Stateless: the owner id is a parameter of every call, nothing is cached or kept in fields. */
    public List<NotificacaoDto> listarMinhas(Long proprietarioId) {
        return repository.minhas(proprietarioId).stream().map(n -> toDto(n, clock)).toList();
    }

    /**
     * Owner isolation by id: a foreign id and a missing id raise the same NotFoundException (same message), so the
     * response never reveals whether the notification exists. ADMIN sees any notification.
     */
    public NotificacaoDto buscar(Long id, UserContext ctx) {
        return repository.buscar(id)
                .filter(n -> ctx.isAdmin() || n.getProprietarioId().equals(ctx.userId()))
                .map(n -> toDto(n, clock))
                .orElseThrow(() -> new NotFoundException("Notificação não encontrada."));
    }

    /** Admin list: null filters mean "no restriction"; the repository already orders newest first. */
    public List<NotificacaoDto> listar(Long unidadeId, StatusNotificacao status) {
        return repository.filtrar(unidadeId, status).stream().map(n -> toDto(n, clock)).toList();
    }

    /**
     * Owner dispute check under a row lock (the transaction holds it until commit). A missing id and a foreign owner
     * are indistinguishable (404): the snapshot proprietario_id is the one who may dispute. Status is checked before
     * the deadline, the same precedence as motivoBloqueio on the DTO.
     */
    @Transactional
    public void contestar(Long id, Long proprietarioId) {
        Notificacao n = repository.buscarParaAtualizar(id)
                .filter(x -> x.getProprietarioId().equals(proprietarioId))
                .orElseThrow(() -> new NotFoundException("Notificação não encontrada."));
        MotivoBloqueio motivo = PrazoContestacao.motivoBloqueio(n.getStatus(), n.getDataRegistro(), clock);
        if (motivo == null) {
            n.marcarContestada(); // dirty checking writes it at commit
            return;
        }
        // Switch EXPRESSION: the compiler enforces exhaustiveness, so a new MotivoBloqueio constant cannot fall
        // through and answer 204 without having moved the notification to CONTESTADA.
        throw switch (motivo) {
            case JA_CONTESTADA -> new ConflictException("Esta notificação já foi contestada.");
            case ENCERRADA -> new ConflictException("Esta notificação está encerrada.");
            case PRAZO_ENCERRADO -> new UnprocessableEntityException("O prazo para contestar terminou em "
                    + PrazoContestacao.limite(n.getDataRegistro(), clock.getZone()).format(DD_MM_YYYY) + ".");
        };
    }

    /** Idempotent: ENCERRADA is a no-op, so a retry after a lost response heals. PENDENTE has no dispute to close. */
    @Transactional
    public void encerrar(Long id) {
        Notificacao n = repository.buscarParaAtualizar(id)
                .orElseThrow(() -> new NotFoundException("Notificação não encontrada."));
        switch (n.getStatus()) {
            case ENCERRADA -> { }
            case CONTESTADA -> n.marcarEncerrada();
            case PENDENTE -> throw new ConflictException("A notificação não possui contestação em aberto.");
        }
    }

    public static NotificacaoDto toDto(Notificacao n, Clock clock) {
        MotivoBloqueio motivo = PrazoContestacao.motivoBloqueio(n.getStatus(), n.getDataRegistro(), clock);
        return new NotificacaoDto(n.getId(), n.getUnidadeId(), n.getUnidadeCodigo(), n.getProprietarioId(),
                n.getTipoInfracao().getId(), n.getTipoInfracao().getNome(), n.getDescricao(),
                n.getDataOcorrencia(), n.getDataRegistro(), n.getStatus(),
                n.getStatus() == StatusNotificacao.CONTESTADA,
                PrazoContestacao.limite(n.getDataRegistro(), clock.getZone()), motivo == null, motivo);
    }
}
