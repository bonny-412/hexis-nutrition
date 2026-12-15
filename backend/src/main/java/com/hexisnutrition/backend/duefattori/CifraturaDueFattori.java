package com.hexisnutrition.backend.duefattori;

import com.hexisnutrition.backend.sicurezza.ChiaveIllegibileException;
import com.hexisnutrition.backend.sicurezza.CifraturaAesGcm;
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

/**
 * Cifra i segreti TOTP con {@code DUE_FATTORI_KEY}. L'AAD lega ogni cifrato al professionista e alla colonna:
 * un segreto copiato su un altro account, o dalla colonna "in attivazione" a quella attiva, non si decifra.
 */
/** {@code @DependsOn}: il controllo all'avvio gira prima, così una chiave malformata dà il suo messaggio chiaro. */
@Component
@DependsOn("controlloChiaveAvvio")
public class CifraturaDueFattori {

    private final CifraturaAesGcm cifratura;

    public CifraturaDueFattori(DueFattoriProperties proprieta) {
        // Chiave assente = funzione spenta (il controllo all'avvio ha già escluso i casi in cui non si può partire).
        this.cifratura = proprieta.chiavePresente()
                ? new CifraturaAesGcm(CifraturaAesGcm.decodificaChiave(proprieta.chiave(), "DUE_FATTORI_KEY"))
                : null;
    }

    public boolean disponibile() {
        return cifratura != null;
    }

    public String cifraSegreto(UUID professionista, byte[] segreto) {
        return cifra(segreto, aadSegreto(professionista));
    }

    public String cifraAttivazione(UUID professionista, byte[] segreto) {
        return cifra(segreto, aadAttivazione(professionista));
    }

    public byte[] decifraSegreto(UUID professionista, String cifrato) throws ChiaveIllegibileException {
        return decifra(cifrato, aadSegreto(professionista));
    }

    public byte[] decifraAttivazione(UUID professionista, String cifrato) throws ChiaveIllegibileException {
        return decifra(cifrato, aadAttivazione(professionista));
    }

    private String cifra(byte[] segreto, byte[] aad) {
        richiediChiave();
        return cifratura.cifra(Base64.getEncoder().encodeToString(segreto), aad);
    }

    private byte[] decifra(String cifrato, byte[] aad) throws ChiaveIllegibileException {
        richiediChiave();
        try {
            return Base64.getDecoder().decode(cifratura.decifra(cifrato, aad));
        } catch (IllegalArgumentException e) {
            throw new ChiaveIllegibileException("Segreto non decodificabile", e);
        }
    }

    private void richiediChiave() {
        if (cifratura == null) {
            throw new IllegalStateException("DUE_FATTORI_KEY non configurata: il secondo fattore è spento.");
        }
    }

    private static byte[] aadSegreto(UUID professionista) {
        return ("hexis:totp:v1:" + professionista).getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] aadAttivazione(UUID professionista) {
        return ("hexis:totp-attivazione:v1:" + professionista).getBytes(StandardCharsets.UTF_8);
    }
}
