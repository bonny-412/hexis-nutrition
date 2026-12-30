package com.hexisnutrition.backend.esportazione;

import com.hexisnutrition.backend.agenda.AppuntamentoResponse;
import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.pazienti.PazienteNonTrovatoException;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import com.hexisnutrition.backend.support.PazienteDiProva;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RaccoltaDatiPazienteTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ProfessionistaRepository professionistaRepository;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private RaccoltaDatiPaziente raccolta;

    private UUID prof;
    private PazienteDiProva mario;

    @BeforeEach
    void unPaziente() throws Exception {
        prof = professionistaRepository.save(new Professionista("raccolta@test.it", "$2a$10$hash", "Anna", "Rossi")).getId();
        mario = nuovo("Mario", "Bianchi");
    }

    private PazienteDiProva nuovo(String nome, String cognome) throws Exception {
        return new PazienteDiProva(mockMvc, objectMapper, jwtService.generateToken(prof, Ruolo.PROFESSIONISTA), nome, cognome);
    }

    @Test
    void comprendeBozzeEAppuntamentiPassatiFuturiEAnnullatiDalPiuVecchio() throws Exception {
        UUID futuro = mario.appuntamento(jdbc, prof, LocalDate.now().plusDays(20), "PROGRAMMATA", null);
        UUID passato = mario.appuntamento(jdbc, prof, LocalDate.of(2026, 1, 10), "CONCLUSA", null);
        UUID annullato = mario.appuntamento(jdbc, prof, LocalDate.of(2026, 3, 1), "ANNULLATA", null);
        nuovo("Luca", "Verdi").appuntamento(jdbc, prof, LocalDate.of(2026, 3, 2), "ANNULLATA", null);

        DatiEsportati dati = raccolta.raccogli(prof, mario.id);

        assertThat(dati.versioneFormato()).isEqualTo(1);
        assertThat(dati.appuntamenti()).extracting(AppuntamentoResponse::id).containsExactly(passato, annullato, futuro);
        assertThat(dati.piani()).extracting(p -> p.piano().id()).containsExactlyInAnyOrder(mario.pianoAttivo, mario.bozza);
        assertThat(dati.visite()).extracting(v -> v.visita().id()).containsExactly(mario.visitaPlicometria, mario.visitaBia);
    }

    @Test
    void pazienteArchiviatoSiEsporta() throws Exception {
        mario.archivia();
        DatiEsportati dati = raccolta.raccogli(prof, mario.id);
        assertThat(dati.paziente().archiviato()).isTrue();
        assertThat(dati.visite()).hasSize(2);
    }

    @Test
    void pazienteDiUnAltroProfessionista() {
        UUID estraneo = professionistaRepository
                .save(new Professionista("estraneo@test.it", "$2a$10$hash", "Ugo", "Neri")).getId();
        assertThatThrownBy(() -> raccolta.raccogli(estraneo, mario.id)).isInstanceOf(PazienteNonTrovatoException.class);
    }

    @Test
    void nessunSegreto() throws Exception {
        jdbc.update("UPDATE pazienti SET password_hash = 'HASH-SEGRETO' WHERE id = ?", mario.id);
        String json = objectMapper.writeValueAsString(raccolta.raccogli(prof, mario.id));
        assertThat(json).contains("Bianchi").doesNotContain("HASH-SEGRETO", "passwordHash", "versioneSessione");
    }
}
