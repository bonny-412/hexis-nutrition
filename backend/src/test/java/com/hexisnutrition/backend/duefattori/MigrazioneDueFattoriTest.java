package com.hexisnutrition.backend.duefattori;

import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MigrazioneDueFattoriTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    private UUID creaProfessionistaConDueFattori(String email) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO professionisti (id, email, password_hash, nome, cognome, totp_segreto_cifrato, " +
                "totp_attivazione_cifrato, totp_attivazione_scade_il, totp_attivazione_errori, due_fattori_attivo_dal, " +
                "ultimo_passo_totp) VALUES (?, ?, 'hash', 'Anna', 'Rossi', 'segreto', 'attivazione', now(), 2, now(), 99)",
                id, email);
        jdbc.update("INSERT INTO codici_recupero (id, professionista_id, impronta) VALUES (?, ?, 'a'), (?, ?, 'b')",
                UUID.randomUUID(), id, UUID.randomUUID(), id);
        jdbc.update("INSERT INTO sfide_accesso (id, impronta, professionista_id, versione_sessione, scade_il) " +
                "VALUES (?, 's', ?, 0, now() + interval '5 minutes')", UUID.randomUUID(), id);
        jdbc.update("INSERT INTO dispositivi_ricordati (id, impronta, professionista_id, scade_il) " +
                "VALUES (?, 'd', ?, now() + interval '30 days')", UUID.randomUUID(), id);
        jdbc.update("INSERT INTO tentativi_accesso (email, errori_password, errori_codice, blocchi_codice_consecutivi) " +
                "VALUES (?, 3, 2, 1)", email.trim().toLowerCase());
        return id;
    }

    private int conta(String tabella) {
        return jdbc.queryForObject("SELECT count(*) FROM " + tabella, Integer.class);
    }

    @Test
    void ilRecuperoManualeAzzeraTuttoEAlzaLaVersione() {
        UUID id = creaProfessionistaConDueFattori(" Anna@Studio.it");

        jdbc.queryForList("SELECT hexis_recupero_due_fattori(?, 'andrea', 'telefonata al numero in rubrica', 'telefono perso')", id);

        assertThat(conta("codici_recupero")).isZero();
        assertThat(conta("sfide_accesso")).isZero();
        assertThat(conta("dispositivi_ricordati")).isZero();
        assertThat(conta("tentativi_accesso")).isZero();
        Map<String, Object> p = jdbc.queryForMap("SELECT * FROM professionisti WHERE id = ?", id);
        assertThat(p.get("totp_segreto_cifrato")).isNull();
        assertThat(p.get("totp_attivazione_cifrato")).isNull();
        assertThat(p.get("totp_attivazione_scade_il")).isNull();
        assertThat(p.get("totp_attivazione_errori")).isEqualTo(0);
        assertThat(p.get("due_fattori_attivo_dal")).isNull();
        assertThat(p.get("ultimo_passo_totp")).isEqualTo(99L);
        assertThat(p.get("versione_sessione")).isEqualTo(1);
        List<Map<String, Object>> interventi = jdbc.queryForList("SELECT * FROM interventi_sicurezza");
        assertThat(interventi).hasSize(1);
        assertThat(interventi.get(0).get("tipo")).isEqualTo("RECUPERO_2FA");
        assertThat(interventi.get(0).get("eseguito_da")).isEqualTo("andrea");
        assertThat(interventi.get(0).get("verifica")).isEqualTo("telefonata al numero in rubrica");
        assertThat(interventi.get(0).get("nota")).isEqualTo("telefono perso");
        assertThat(interventi.get(0).get("professionista_id")).isEqualTo(id);
    }

    @Test
    void ilRecuperoSenzaVerificaFallisce() {
        UUID id = creaProfessionistaConDueFattori("anna@studio.it");

        assertThatThrownBy(() -> jdbc.queryForList("SELECT hexis_recupero_due_fattori(?, 'andrea', '  ', 'x')", id))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.queryForList("SELECT hexis_recupero_due_fattori(?, 'andrea', 'ok', 'x')", UUID.randomUUID()))
                .isInstanceOf(DataAccessException.class);

        assertThat(conta("codici_recupero")).isEqualTo(2);
        assertThat(conta("interventi_sicurezza")).isZero();
    }

    @Test
    void laRotazioneAzzeraTuttiEDimenticaLaVerifica() {
        UUID a = creaProfessionistaConDueFattori("anna@studio.it");
        UUID senza = UUID.randomUUID();
        jdbc.update("INSERT INTO professionisti (id, email, password_hash, nome, cognome) VALUES (?, 'b@studio.it', 'h', 'B', 'B')", senza);
        jdbc.update("INSERT INTO verifiche_chiavi (nome, valore_cifrato) VALUES ('due-fattori', 'x'), ('altra', 'y')");

        jdbc.queryForList("SELECT hexis_azzera_due_fattori_tutti('andrea', 'rotazione chiave')");

        assertThat(conta("codici_recupero")).isZero();
        assertThat(jdbc.queryForObject("SELECT versione_sessione FROM professionisti WHERE id = ?", Integer.class, a)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT versione_sessione FROM professionisti WHERE id = ?", Integer.class, senza)).isZero();
        assertThat(jdbc.queryForList("SELECT professionista_id FROM interventi_sicurezza WHERE tipo = 'ROTAZIONE_CHIAVE'", UUID.class))
                .containsExactly(a);
        assertThat(jdbc.queryForList("SELECT nome FROM verifiche_chiavi", String.class)).containsExactly("altra");
    }
}
