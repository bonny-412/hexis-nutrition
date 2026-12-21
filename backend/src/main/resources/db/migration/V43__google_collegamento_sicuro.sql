-- Collegamento sicuro a Google Calendar: legame della richiesta OAuth alla sessione, sospensione del
-- collegamento, livello di dettaglio degli eventi inviati.
-- Le richieste in corso non hanno il legame alla sessione: si scartano (l'utente ripete il collegamento).
DELETE FROM google_richieste_collegamento;
ALTER TABLE google_richieste_collegamento
    ADD COLUMN legame_hash TEXT NOT NULL,
    ADD COLUMN versione_sessione INTEGER NOT NULL,
    ADD COLUMN creata_il TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN ritornata_il TIMESTAMPTZ,
    ADD COLUMN ritorno_hash TEXT,
    ADD COLUMN codice_cifrato TEXT,
    ADD COLUMN errore_google VARCHAR(100);

ALTER TABLE google_collegamenti DROP CONSTRAINT google_collegamenti_stato_check;
ALTER TABLE google_collegamenti ADD CONSTRAINT google_collegamenti_stato_check
    CHECK (stato IN ('ATTIVO', 'DA_RIFARE', 'SCOLLEGANDO', 'SOSPESO'));
ALTER TABLE google_collegamenti
    ADD COLUMN google_sub TEXT,
    ADD COLUMN sospeso_dal TIMESTAMPTZ,
    ADD COLUMN motivo_sospensione TEXT CHECK (motivo_sospensione IN ('RESET_PASSWORD', 'REVOCA_SICUREZZA')),
    ADD COLUMN dettagli TEXT NOT NULL DEFAULT 'RIDOTTI' CHECK (dettagli IN ('RIDOTTI', 'COMPLETI')),
    ADD COLUMN lettura_dovuta BOOLEAN NOT NULL DEFAULT false;
CREATE UNIQUE INDEX ux_google_collegamenti_sub ON google_collegamenti(google_sub) WHERE google_sub IS NOT NULL;

ALTER TABLE google_eventi
    ADD COLUMN dettagli_inviati TEXT CHECK (dettagli_inviati IN ('RIDOTTI', 'COMPLETI')),
    ADD COLUMN pulizia_saltata_il TIMESTAMPTZ;
UPDATE google_eventi SET dettagli_inviati = 'COMPLETI' WHERE evento_google_id IS NOT NULL;
