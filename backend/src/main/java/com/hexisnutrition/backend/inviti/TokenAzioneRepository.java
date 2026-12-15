package com.hexisnutrition.backend.inviti;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface TokenAzioneRepository extends JpaRepository<TokenAzione, UUID> {
    Optional<TokenAzione> findByTokenHash(String tokenHash);

    void deleteByTipoAndProfessionistaId(TipoToken tipo, UUID professionistaId);

    void deleteByTipoAndPazienteId(TipoToken tipo, UUID pazienteId);

    void deleteByScadenzaBefore(Instant istante);

    /** Proprietario di un token di reset appena consumato: uno dei due id è valorizzato. */
    interface ProprietarioToken {
        UUID getProfessionistaId();

        UUID getPazienteId();
    }

    /**
     * Consumo atomico (spec §13): cancella il token di reset valido e ne restituisce il proprietario in un solo
     * statement. Chi arriva secondo, con lo stesso token, trova 0 righe. Da chiamare dentro una transazione.
     */
    @Query(value = "DELETE FROM token_azione WHERE token_hash = :hash AND tipo = 'RESET_PASSWORD' "
            + "AND scadenza > now() RETURNING professionista_id AS \"professionistaId\", paziente_id AS \"pazienteId\"",
            nativeQuery = true)
    Optional<ProprietarioToken> consumaReset(@Param("hash") String hash);
}
