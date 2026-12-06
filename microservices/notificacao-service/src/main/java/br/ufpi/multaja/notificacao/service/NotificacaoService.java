package br.ufpi.multaja.notificacao.service;

import br.ufpi.multaja.api.notificacao.NotificacaoDto;
import br.ufpi.multaja.api.notificacao.StatusNotificacao;
import br.ufpi.multaja.notificacao.entity.Notificacao;
import br.ufpi.multaja.notificacao.repository.NotificacaoRepository;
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

    /** RED stub: implemented in the GREEN step. */
    public NotificacaoDto buscar(Long id, UserContext ctx) {
        throw new UnsupportedOperationException("not implemented yet");
    }

    public static NotificacaoDto toDto(Notificacao n) {
        return new NotificacaoDto(n.getId(), n.getUnidadeId(), n.getUnidadeCodigo(), n.getProprietarioId(),
                n.getTipoInfracao().getId(), n.getTipoInfracao().getNome(), n.getDescricao(),
                n.getDataOcorrencia(), n.getDataRegistro(), n.getStatus(),
                n.getStatus() == StatusNotificacao.CONTESTADA);
    }
}
