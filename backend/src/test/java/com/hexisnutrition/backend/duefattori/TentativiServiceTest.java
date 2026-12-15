package com.hexisnutrition.backend.duefattori;

import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TentativiServiceTest extends AbstractIntegrationTest {

    private static final String EMAIL = "anna@studio.it";

    @Autowired
    private TentativiService tentativi;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private JdbcTemplate jdbc;

    private TransactionTemplate tx() {
        return new TransactionTemplate(transactionManager);
    }

    private void erroreDiPassword(String email) {
        tx().executeWithoutResult(s -> tentativi.erroreDiPassword(tentativi.blocca(email)));
    }

    private void erroreDiCodice(String email) {
        tx().executeWithoutResult(s -> tentativi.erroreDiCodice(tentativi.blocca(email)));
    }

    private void bloccaEAspettaTroppiTentativi(String email, long minutiAttesi) {
        assertThatThrownBy(() -> tx().executeWithoutResult(s -> tentativi.blocca(email)))
                .isInstanceOfSatisfying(TroppiTentativiException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(e.getReason()).isEqualTo("Troppi tentativi. Riprova tra " + minutiAttesi + " minuti.");
                });
    }

    private void scadiIlBlocco(String email) {
        jdbc.update("UPDATE tentativi_accesso SET bloccato_fino = now() - interval '1 minute' WHERE email = ?", email);
    }

    @Test
    void minutiRimastiSiArrotondanoPerEccesso() {
        assertThat(TentativiService.minutiRimasti(java.time.Duration.ofMillis(840_500))).isEqualTo(15);
        assertThat(TentativiService.minutiRimasti(java.time.Duration.ofMinutes(15))).isEqualTo(15);
        assertThat(TentativiService.minutiRimasti(java.time.Duration.ofMillis(1))).isEqualTo(1);
        assertThat(TentativiService.minutiRimasti(java.time.Duration.ofMillis(-5))).isEqualTo(1);
    }

    @Test
    void novePasswordSbagliateNonBloccanoIlDecimoSi() {
        for (int i = 0; i < 9; i++) {
            erroreDiPassword(EMAIL);
        }
        tx().executeWithoutResult(s -> tentativi.blocca(EMAIL)); // la nona non blocca ancora
        erroreDiPassword(EMAIL); // decima
        bloccaEAspettaTroppiTentativi(EMAIL, 15);
        assertThat(jdbc.queryForObject("SELECT errori_password FROM tentativi_accesso WHERE email = ?",
                Integer.class, EMAIL)).isZero();
    }

    @Test
    void emailConMaiuscoleESpaziUsaLaStessaRiga() {
        tx().executeWithoutResult(s -> tentativi.erroreDiPassword(tentativi.blocca(" Anna@Studio.IT ")));
        tx().executeWithoutResult(s -> tentativi.erroreDiPassword(tentativi.blocca("anna@studio.it")));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tentativi_accesso", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT errori_password FROM tentativi_accesso WHERE email = ?",
                Integer.class, EMAIL)).isEqualTo(2);
    }

    @Test
    void erroriDiCodiceBloccanoPer15MinPoi60MinPoi24Ore() {
        for (int i = 0; i < 5; i++) {
            erroreDiCodice(EMAIL);
        }
        bloccaEAspettaTroppiTentativi(EMAIL, 15);
        scadiIlBlocco(EMAIL);

        for (int i = 0; i < 5; i++) {
            erroreDiCodice(EMAIL);
        }
        bloccaEAspettaTroppiTentativi(EMAIL, 60);
        scadiIlBlocco(EMAIL);

        for (int i = 0; i < 5; i++) {
            erroreDiCodice(EMAIL);
        }
        bloccaEAspettaTroppiTentativi(EMAIL, 24 * 60);
        assertThat(jdbc.queryForObject("SELECT blocchi_codice_consecutivi FROM tentativi_accesso WHERE email = ?",
                Integer.class, EMAIL)).isEqualTo(3);
    }

    @Test
    void riuscitoAzzeraTuttoCompresiIBlocchiConsecutivi() {
        for (int i = 0; i < 5; i++) {
            erroreDiCodice(EMAIL);
        }
        scadiIlBlocco(EMAIL);
        erroreDiPassword(EMAIL);
        tx().executeWithoutResult(s -> tentativi.riuscito(tentativi.blocca(EMAIL)));

        var riga = jdbc.queryForMap("SELECT * FROM tentativi_accesso WHERE email = ?", EMAIL);
        assertThat(riga.get("errori_password")).isEqualTo(0);
        assertThat(riga.get("errori_codice")).isEqualTo(0);
        assertThat(riga.get("blocchi_codice_consecutivi")).isEqualTo(0);
        assertThat(riga.get("bloccato_fino")).isNull();

        // Dopo il successo il blocco successivo torna a 15 minuti.
        for (int i = 0; i < 5; i++) {
            erroreDiCodice(EMAIL);
        }
        bloccaEAspettaTroppiTentativi(EMAIL, 15);
    }

    @Test
    void dieciThreadSullaStessaEmailNonPerdonoAggiornamenti() throws Exception {
        ExecutorService esecutore = Executors.newFixedThreadPool(10);
        try {
            CountDownLatch via = new CountDownLatch(1);
            List<Future<Boolean>> futuri = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                Callable<Boolean> richiesta = () -> {
                    via.await();
                    try {
                        tx().executeWithoutResult(s -> tentativi.erroreDiPassword(tentativi.blocca(EMAIL)));
                        return true;
                    } catch (TroppiTentativiException e) {
                        return false;
                    }
                };
                futuri.add(esecutore.submit(richiesta));
            }
            via.countDown();
            for (Future<Boolean> futuro : futuri) {
                // Nessuna delle dieci vede il blocco: lo scatta solo la decima, dopo il suo controllo.
                assertThat(futuro.get(30, TimeUnit.SECONDS)).isTrue();
            }
        } finally {
            esecutore.shutdownNow();
        }
        // Il 10° errore ha scattato il blocco e azzerato il contatore: se ne fosse stato perso uno, il blocco non ci sarebbe.
        assertThat(jdbc.queryForObject("SELECT bloccato_fino IS NOT NULL FROM tentativi_accesso WHERE email = ?",
                Boolean.class, EMAIL)).isTrue();
        assertThat(jdbc.queryForObject("SELECT errori_password FROM tentativi_accesso WHERE email = ?",
                Integer.class, EMAIL)).isZero();
        bloccaEAspettaTroppiTentativi(EMAIL, 15);
    }

    @Test
    void novePasswordInParalleloLasciaEsattamenteNoveErrori() throws Exception {
        ExecutorService esecutore = Executors.newFixedThreadPool(9);
        try {
            CountDownLatch via = new CountDownLatch(1);
            List<Future<?>> futuri = new ArrayList<>();
            for (int i = 0; i < 9; i++) {
                futuri.add(esecutore.submit(() -> {
                    via.await();
                    tx().executeWithoutResult(s -> tentativi.erroreDiPassword(tentativi.blocca(EMAIL)));
                    return null;
                }));
            }
            via.countDown();
            for (Future<?> futuro : futuri) {
                futuro.get(30, TimeUnit.SECONDS);
            }
        } finally {
            esecutore.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT errori_password FROM tentativi_accesso WHERE email = ?",
                Integer.class, EMAIL)).isEqualTo(9);
        assertThat(jdbc.queryForObject("SELECT bloccato_fino FROM tentativi_accesso WHERE email = ?",
                java.sql.Timestamp.class, EMAIL)).isNull();
    }
}
