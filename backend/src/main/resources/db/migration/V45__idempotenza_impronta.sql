-- Secondo giro con gli agenti (26/12/2026), difetto D1: dopo una risposta persa, un valore corretto prima di
-- riprovare veniva ignorato, perché la stessa chiave ripeteva la prima risposta senza guardare il contenuto.
-- impronta = SHA-256 di query e corpo della richiesta. NULL sulle righe precedenti (durano al massimo 24 ore).
ALTER TABLE richieste_idempotenti ADD COLUMN impronta VARCHAR(64);
