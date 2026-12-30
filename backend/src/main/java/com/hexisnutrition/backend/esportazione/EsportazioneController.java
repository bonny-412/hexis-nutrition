package com.hexisnutrition.backend.esportazione;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hexisnutrition.backend.agenda.AgendaTempo;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@RestController
public class EsportazioneController {

    private final RaccoltaDatiPaziente raccolta;
    private final ObjectMapper mapper;

    public EsportazioneController(RaccoltaDatiPaziente raccolta, ObjectMapper mapper) {
        this.raccolta = raccolta;
        this.mapper = mapper;
    }

    @GetMapping("/pazienti/{id}/esportazione")
    public ResponseEntity<byte[]> esporta(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id)
            throws IOException {
        DatiEsportati dati = raccolta.raccogli(professionistaId, id);
        // In memoria e non in streaming: un errore a metà deve dare un 500, non un file rotto.
        var zip = new ByteArrayOutputStream();
        try (var uscita = new ZipOutputStream(zip, StandardCharsets.UTF_8)) {
            voce(uscita, "dati.html", PaginaDatiPaziente.html(dati).getBytes(StandardCharsets.UTF_8));
            voce(uscita, "dati.json", mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(dati));
        }
        String nome = nomeFile(dati.paziente().cognome(), dati.paziente().nome(), LocalDate.now(AgendaTempo.FUSO));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nome + "\"")
                .body(zip.toByteArray());
    }

    private static void voce(ZipOutputStream uscita, String nome, byte[] contenuto) throws IOException {
        uscita.putNextEntry(new ZipEntry(nome));
        uscita.write(contenuto);
        uscita.closeEntry();
    }

    /** Solo lettere semplici, cifre e trattini: vale su ogni sistema. Un nome tutto in un altro alfabeto diventa «paziente». */
    static String nomeFile(String cognome, String nome, LocalDate oggi) {
        String pulito = Normalizer.normalize(cognome + " " + nome, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return "dati-" + (pulito.isEmpty() ? "paziente" : pulito) + "-" + oggi + ".zip";
    }
}
