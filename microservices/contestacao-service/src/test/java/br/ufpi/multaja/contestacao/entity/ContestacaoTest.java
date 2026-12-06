package br.ufpi.multaja.contestacao.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.ufpi.multaja.api.contestacao.StatusContestacao;
import br.ufpi.multaja.util.BadRequestException;
import br.ufpi.multaja.util.ConflictException;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** QUAL-01: the dispute state machine and the rejection-justification rule, pure and without Spring. */
class ContestacaoTest {

    static final String JA_ANALISADA = "Esta contestação já foi analisada.";
    static final String SEM_JUSTIFICATIVA = "Informe a justificativa da rejeição.";
    static final Instant ENVIO = Instant.parse("2026-12-05T10:00:00Z");
    static final Instant ANALISE = Instant.parse("2026-12-06T12:00:00Z");

    static Contestacao nova() {
        return new Contestacao(7L, 2L, "Não fui eu.", ENVIO);
    }

    @Test
    void aNewDisputeAwaitsAnalysisWithNoJustificationAndNoAnalysisDate() {
        Contestacao c = nova();

        assertThat(c.getStatus()).isEqualTo(StatusContestacao.AGUARDANDO_ANALISE);
        assertThat(c.getJustificativa()).isNull();
        assertThat(c.getDataAnalise()).isNull();
    }

    @Test
    void acceptingSetsAcceptedTheAnalysisDateAndTheTrimmedJustification() {
        Contestacao c = nova();

        c.aceitar("  Autorização confirmada.  ", ANALISE);

        assertThat(c.getStatus()).isEqualTo(StatusContestacao.ACEITA);
        assertThat(c.getDataAnalise()).isEqualTo(ANALISE);
        assertThat(c.getJustificativa()).isEqualTo("Autorização confirmada.");
    }

    @Test
    void acceptingWithANullOrBlankJustificationStoresNull() {
        Contestacao semTexto = nova();
        semTexto.aceitar(null, ANALISE);
        Contestacao emBranco = nova();
        emBranco.aceitar("   ", ANALISE);

        assertThat(semTexto.getStatus()).isEqualTo(StatusContestacao.ACEITA);
        assertThat(semTexto.getJustificativa()).isNull();
        assertThat(emBranco.getStatus()).isEqualTo(StatusContestacao.ACEITA);
        assertThat(emBranco.getJustificativa()).isNull();
    }

    @Test
    void rejectingSetsRejectedAndStoresTheJustificationTrimmed() {
        Contestacao c = nova();

        c.rejeitar("  As câmeras registraram o som.  ", ANALISE);

        assertThat(c.getStatus()).isEqualTo(StatusContestacao.REJEITADA);
        assertThat(c.getJustificativa()).isEqualTo("As câmeras registraram o som.");
        assertThat(c.getDataAnalise()).isEqualTo(ANALISE);
    }

    @Test
    void rejectingWithoutAJustificationIsABadRequestAndTheStatusStaysAwaiting() {
        for (String blank : new String[] {null, "   ", ""}) {
            Contestacao c = nova();

            assertThatThrownBy(() -> c.rejeitar(blank, ANALISE))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessage(SEM_JUSTIFICATIVA);
            assertThat(c.getStatus()).isEqualTo(StatusContestacao.AGUARDANDO_ANALISE);
            assertThat(c.getJustificativa()).isNull();
            assertThat(c.getDataAnalise()).isNull();
        }
    }

    @Test
    void acceptingAnAlreadyAcceptedDisputeIsAConflictAndNothingChanges() {
        Contestacao c = nova();
        c.aceitar("Primeira.", ANALISE);

        assertThatThrownBy(() -> c.aceitar("Segunda.", Instant.parse("2026-12-07T00:00:00Z")))
                .isInstanceOf(ConflictException.class)
                .hasMessage(JA_ANALISADA);
        assertThat(c.getJustificativa()).isEqualTo("Primeira.");
        assertThat(c.getDataAnalise()).isEqualTo(ANALISE);
    }

    @Test
    void rejectingAnAlreadyRejectedDisputeIsAConflictAndNothingChanges() {
        Contestacao c = nova();
        c.rejeitar("Primeira.", ANALISE);

        assertThatThrownBy(() -> c.rejeitar("Segunda.", Instant.parse("2026-12-07T00:00:00Z")))
                .isInstanceOf(ConflictException.class)
                .hasMessage(JA_ANALISADA);
        assertThat(c.getStatus()).isEqualTo(StatusContestacao.REJEITADA);
        assertThat(c.getJustificativa()).isEqualTo("Primeira.");
    }

    @Test
    void acceptingARejectedDisputeAndRejectingAnAcceptedOneAreConflicts() {
        Contestacao rejeitada = nova();
        rejeitada.rejeitar("Motivo.", ANALISE);
        Contestacao aceita = nova();
        aceita.aceitar(null, ANALISE);

        assertThatThrownBy(() -> rejeitada.aceitar(null, ANALISE)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> aceita.rejeitar("Motivo.", ANALISE)).isInstanceOf(ConflictException.class);
        assertThat(rejeitada.getStatus()).isEqualTo(StatusContestacao.REJEITADA);
        assertThat(aceita.getStatus()).isEqualTo(StatusContestacao.ACEITA);
    }

    @Test
    void theConflictWinsOverTheBlankJustificationSoALateAdminSeesAlreadyAnalyzed() {
        Contestacao c = nova();
        c.aceitar(null, ANALISE);

        assertThatThrownBy(() -> c.rejeitar("   ", ANALISE))
                .isInstanceOf(ConflictException.class)
                .hasMessage(JA_ANALISADA);
    }
}
