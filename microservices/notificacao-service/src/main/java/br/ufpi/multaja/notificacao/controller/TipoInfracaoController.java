package br.ufpi.multaja.notificacao.controller;

import br.ufpi.multaja.notificacao.repository.TipoInfracaoRepository;
import org.springframework.web.bind.annotation.RestController;

// RED stub: no mapping yet
@RestController
public class TipoInfracaoController {
    private final TipoInfracaoRepository tipoRepository;

    public TipoInfracaoController(TipoInfracaoRepository tipoRepository) {
        this.tipoRepository = tipoRepository;
    }
}
