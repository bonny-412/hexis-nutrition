package com.hexisnutrition.backend.duefattori;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Senza chiave (funzione spenta) ogni operazione di gestione risponde 404 (spec §9), senza toccare il database. */
class DueFattoriServiceSpentoTest {

    @Test
    void conFunzioneSpentaTutteLeOperazioniDanno404() {
        CifraturaDueFattori spenta = mock(CifraturaDueFattori.class);
        when(spenta.disponibile()).thenReturn(false);
        DueFattoriService service = new DueFattoriService(null, null, null, null, null, null, spenta,
                new DueFattoriProperties(null, false), null, null, null);
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> service.avviaAttivazione(id, "x")).isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode().value()).isEqualTo(404);
        assertThatThrownBy(() -> service.confermaAttivazione(id, "123456"))
                .extracting(e -> ((ResponseStatusException) e).getStatusCode().value()).isEqualTo(404);
        assertThatThrownBy(() -> service.disattiva(id, new DisattivazioneRequest("x", "123456", null)))
                .extracting(e -> ((ResponseStatusException) e).getStatusCode().value()).isEqualTo(404);
        assertThatThrownBy(() -> service.rigeneraCodici(id, new RigeneraCodiciRequest("123456", null)))
                .extracting(e -> ((ResponseStatusException) e).getStatusCode().value()).isEqualTo(404);
        assertThatThrownBy(() -> service.dimenticaDispositivi(id))
                .extracting(e -> ((ResponseStatusException) e).getStatusCode().value()).isEqualTo(404);
    }
}
