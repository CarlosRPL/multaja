package br.ufpi.multaja.notificacao.service;

import br.ufpi.multaja.api.notificacao.MotivoBloqueio;
import br.ufpi.multaja.api.notificacao.StatusNotificacao;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Dispute deadline rule and the motivoBloqueio precedence table (status first, then deadline). Pure and static: the
 * clock is a parameter, so the boundaries are testable with a fixed Clock.
 *
 * <p>"5 dias corridos após o registro" is read as D+5 inclusive: D is the calendar day of data_registro in the clock's
 * zone (America/Fortaleza, never the UTC date) and the last allowed day is D+5. This interpretation must be confirmed
 * with the professor; it is a one-line change of {@link #DIAS} or of the comparison in {@link #noPrazo}.
 */
public final class PrazoContestacao {

    public static final int DIAS = 5;

    private PrazoContestacao() {}

    /** Last allowed day: the calendar day of the registration in {@code zone}, plus {@link #DIAS}. */
    public static LocalDate limite(Instant dataRegistro, ZoneId zone) {
        return dataRegistro.atZone(zone).toLocalDate().plusDays(DIAS);
    }

    /** True while today (in the clock's zone) is not after the limit (D+5 inclusive). */
    public static boolean noPrazo(Instant dataRegistro, Clock clock) {
        return !LocalDate.now(clock).isAfter(limite(dataRegistro, clock.getZone()));
    }

    /** Null means the notification can be disputed. CONTESTADA/ENCERRADA win over the deadline. */
    public static MotivoBloqueio motivoBloqueio(StatusNotificacao status, Instant dataRegistro, Clock clock) {
        return switch (status) {
            case CONTESTADA -> MotivoBloqueio.JA_CONTESTADA;
            case ENCERRADA -> MotivoBloqueio.ENCERRADA;
            case PENDENTE -> noPrazo(dataRegistro, clock) ? null : MotivoBloqueio.PRAZO_ENCERRADO;
        };
    }
}
