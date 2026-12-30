-- Da quando un paziente è archiviato e quando si è scelto di tenerlo: la Dashboard ripropone chi lo è da un anno.
-- Per chi è già archiviato la data vera non esiste: il conto parte da oggi.

ALTER TABLE pazienti
    ADD COLUMN archiviato_il TIMESTAMPTZ,
    ADD COLUMN conservato_il TIMESTAMPTZ;

UPDATE pazienti SET archiviato_il = now() WHERE archiviato;
