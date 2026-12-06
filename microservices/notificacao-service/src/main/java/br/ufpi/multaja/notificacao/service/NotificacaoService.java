package br.ufpi.multaja.notificacao.service;

import br.ufpi.multaja.api.notificacao.NotificacaoDto;
import br.ufpi.multaja.api.notificacao.StatusNotificacao;
import br.ufpi.multaja.notificacao.entity.Notificacao;
import br.ufpi.multaja.notificacao.repository.NotificacaoRepository;
import br.ufpi.multaja.util.NotFoundException;
import br.ufpi.multaja.util.UserContext;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class NotificacaoService {
    private final NotificacaoRepository repository;

    public NotificacaoService(NotificacaoRepository repository) {
        this.repository = repository;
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

    public static NotificacaoDto toDto(Notificacao n) {
        return new NotificacaoDto(n.getId(), n.getUnidadeId(), n.getUnidadeCodigo(), n.getProprietarioId(),
                n.getTipoInfracao().getId(), n.getTipoInfracao().getNome(), n.getDescricao(),
                n.getDataOcorrencia(), n.getDataRegistro(), n.getStatus(),
                n.getStatus() == StatusNotificacao.CONTESTADA);
    }
}
