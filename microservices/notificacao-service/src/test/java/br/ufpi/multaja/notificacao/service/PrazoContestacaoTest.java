package br.ufpi.multaja.notificacao.service;

import static org.assertj.core.api.Assertions.assertThat;

import br.ufpi.multaja.api.notificacao.MotivoBloqueio;
import br.ufpi.multaja.api.notificacao.StatusNotificacao;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/** QUAL-01: deadline boundaries (D+5 inclusive) in America/Fortaleza with a fixed Clock. */
class PrazoContestacaoTest {

    static final ZoneId FORTALEZA = ZoneId.of("America/Fortaleza");

    /** 2026-12-06T02:30:00Z is 2026-12-05 23:30 in Fortaleza, so D = 12-05 (the UTC date would be 12-06). */
    static final Instant REGISTRO = Instant.parse("2026-12-06T02:30:00Z");

    /** Fixed clock at an offset date-time or a UTC instant; the clock zone is always Fortaleza. */
    static Clock at(String isoOffsetDateTime) {
        return Clock.fixed(OffsetDateTime.parse(isoOffsetDateTime).toInstant(), FORTALEZA);
    }

    @Test
    void limiteUsesTheFortalezaCalendarDayNotTheUtcDate() {
        assertThat(PrazoContestacao.limite(REGISTRO, FORTALEZA)).isEqualTo(LocalDate.of(2026, 12, 10));
    }

    @Test
    void noPrazoOnDayD() {
        assertThat(PrazoContestacao.noPrazo(REGISTRO, at("2026-12-05T12:00:00-03:00"))).isTrue();
    }

    @Test
    void noPrazoOnTheLastSecondOfDPlus5() {
        assertThat(PrazoContestacao.noPrazo(REGISTRO, at("2026-12-10T23:59:59-03:00"))).isTrue();
    }

    @Test
    void foraDoPrazoOnTheFirstSecondOfDPlus6() {
        assertThat(PrazoContestacao.noPrazo(REGISTRO, at("2026-12-11T00:00:00-03:00"))).isFalse();
    }

    @Test
    void theUtcInstantAroundLocalMidnightFlipsTheDeadline() {
        assertThat(PrazoContestacao.noPrazo(REGISTRO, at("2026-12-11T02:59:59Z"))).isTrue();
        assertThat(PrazoContestacao.noPrazo(REGISTRO, at("2026-12-11T03:00:00Z"))).isFalse();
    }

    @Test
    void statusWinsOverTheDeadline() {
        Clock dentro = at("2026-12-06T15:00:00Z");
        Clock fora = at("2027-01-20T15:00:00Z");

        assertThat(PrazoContestacao.motivoBloqueio(StatusNotificacao.CONTESTADA, REGISTRO, dentro))
                .isEqualTo(MotivoBloqueio.JA_CONTESTADA);
        assertThat(PrazoContestacao.motivoBloqueio(StatusNotificacao.CONTESTADA, REGISTRO, fora))
                .isEqualTo(MotivoBloqueio.JA_CONTESTADA);
        assertThat(PrazoContestacao.motivoBloqueio(StatusNotificacao.ENCERRADA, REGISTRO, dentro))
                .isEqualTo(MotivoBloqueio.ENCERRADA);
        assertThat(PrazoContestacao.motivoBloqueio(StatusNotificacao.ENCERRADA, REGISTRO, fora))
                .isEqualTo(MotivoBloqueio.ENCERRADA);
    }

    @Test
    void pendenteIsOpenWithinTheDeadlineAndBlockedAfterIt() {
        assertThat(PrazoContestacao.motivoBloqueio(StatusNotificacao.PENDENTE, REGISTRO, at("2026-12-10T12:00:00-03:00")))
                .isNull();
        assertThat(PrazoContestacao.motivoBloqueio(StatusNotificacao.PENDENTE, REGISTRO, at("2026-12-11T03:00:00Z")))
                .isEqualTo(MotivoBloqueio.PRAZO_ENCERRADO);
    }
}
