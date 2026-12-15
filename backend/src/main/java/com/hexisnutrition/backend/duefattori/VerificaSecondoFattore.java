package com.hexisnutrition.backend.duefattori;

import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.sicurezza.ChiaveIllegibileException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.OptionalLong;

/**
 * Verifica di un codice del secondo fattore con i consumi condizionati di spec §6. Va chiamata dentro una
 * transazione, con la riga del professionista già bloccata ({@code perVerifica}) e la riga dei tentativi già
 * bloccata ({@link TentativiService#blocca}).
 * <p>
 * Su un codice sbagliato conta l'errore sul contatore dei codici ({@link TentativiService#erroreDiCodice}); su un
 * codice giusto <b>non</b> azzera i contatori: lo fa il chiamante a operazione completa
 * ({@link TentativiService#riuscito}), perché login, disattivazione e rigenerazione hanno altri passi da compiere.
 * Un segreto non decifrabile lancia {@link ChiaveIllegibileException} senza toccare i contatori.
 */
@Component
public class VerificaSecondoFattore {

    public enum Mezzo { TOTP, RECUPERO }

    /** {@code mezzo} è valorizzato solo se {@code riuscito}. */
    public record Esito(boolean riuscito, Mezzo mezzo) {
    }

    private final ProfessionistaRepository professionistaRepository;
    private final CodiceRecuperoRepository codiceRecuperoRepository;
    private final CifraturaDueFattori cifratura;
    private final TentativiService tentativiService;

    public VerificaSecondoFattore(ProfessionistaRepository professionistaRepository,
                                  CodiceRecuperoRepository codiceRecuperoRepository,
                                  CifraturaDueFattori cifratura,
                                  TentativiService tentativiService) {
        this.professionistaRepository = professionistaRepository;
        this.codiceRecuperoRepository = codiceRecuperoRepository;
        this.cifratura = cifratura;
        this.tentativiService = tentativiService;
    }

    /**
     * @param codice          TOTP già normalizzato (6 cifre), oppure {@code null}
     * @param codiceRecupero  codice di recupero già normalizzato e di formato valido, oppure {@code null}
     */
    public Esito verifica(Professionista bloccato, TentativiAccesso riga, String codice, String codiceRecupero) {
        boolean riuscito;
        Mezzo mezzo;
        if (codice != null) {
            mezzo = Mezzo.TOTP;
            riuscito = verificaTotp(bloccato, codice);
        } else {
            mezzo = Mezzo.RECUPERO;
            riuscito = codiceRecuperoRepository.consuma(bloccato.getId(),
                    CodiciRecupero.impronta(codiceRecupero), Instant.now()) == 1;
        }
        if (!riuscito) {
            tentativiService.erroreDiCodice(riga);
            return new Esito(false, null);
        }
        return new Esito(true, mezzo);
    }

    private boolean verificaTotp(Professionista bloccato, String codice) {
        String cifrato = bloccato.getTotpSegretoCifrato();
        if (cifrato == null) {
            return false;
        }
        byte[] segreto = cifratura.decifraSegreto(bloccato.getId(), cifrato);
        OptionalLong passo = Totp.verifica(segreto, codice, Instant.now());
        if (passo.isEmpty() || professionistaRepository.consumaPassoTotp(bloccato.getId(), passo.getAsLong()) != 1) {
            return false;
        }
        bloccato.registraPassoTotp(passo.getAsLong());
        return true;
    }
}
