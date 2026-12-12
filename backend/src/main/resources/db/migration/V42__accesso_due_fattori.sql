-- Accesso a due fattori (TOTP + codici di recupero), spec 2026-12-12.
ALTER TABLE professionisti
    ADD COLUMN totp_segreto_cifrato TEXT,
    ADD COLUMN totp_attivazione_cifrato TEXT,
    ADD COLUMN totp_attivazione_scade_il TIMESTAMPTZ,
    ADD COLUMN totp_attivazione_errori INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN due_fattori_attivo_dal TIMESTAMPTZ,
    ADD COLUMN ultimo_passo_totp BIGINT;

CREATE TABLE codici_recupero (
    id UUID PRIMARY KEY,
    professionista_id UUID NOT NULL REFERENCES professionisti(id) ON DELETE CASCADE,
    impronta TEXT NOT NULL,
    creato_il TIMESTAMPTZ NOT NULL DEFAULT now(),
    usato_il TIMESTAMPTZ,
    CONSTRAINT uq_codici_recupero_impronta UNIQUE (professionista_id, impronta)
);

CREATE TABLE sfide_accesso (
    id UUID PRIMARY KEY,
    impronta TEXT NOT NULL UNIQUE,
    professionista_id UUID NOT NULL REFERENCES professionisti(id) ON DELETE CASCADE,
    versione_sessione INTEGER NOT NULL,
    scade_il TIMESTAMPTZ NOT NULL,
    usata_il TIMESTAMPTZ,
    errori INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX idx_sfide_accesso_professionista ON sfide_accesso (professionista_id);

CREATE TABLE dispositivi_ricordati (
    id UUID PRIMARY KEY,
    impronta TEXT NOT NULL UNIQUE,
    professionista_id UUID NOT NULL REFERENCES professionisti(id) ON DELETE CASCADE,
    creato_il TIMESTAMPTZ NOT NULL DEFAULT now(),
    scade_il TIMESTAMPTZ NOT NULL,
    user_agent VARCHAR(120)
);
CREATE INDEX idx_dispositivi_ricordati_professionista ON dispositivi_ricordati (professionista_id);

CREATE TABLE tentativi_accesso (
    email TEXT PRIMARY KEY,
    errori_password INTEGER NOT NULL DEFAULT 0,
    errori_codice INTEGER NOT NULL DEFAULT 0,
    blocchi_codice_consecutivi INTEGER NOT NULL DEFAULT 0,
    bloccato_fino TIMESTAMPTZ
);

CREATE TABLE verifiche_chiavi (
    nome TEXT PRIMARY KEY,
    valore_cifrato TEXT NOT NULL
);

-- Solo inserimento, senza chiave esterna: la traccia deve sopravvivere al professionista.
CREATE TABLE interventi_sicurezza (
    id UUID PRIMARY KEY,
    professionista_id UUID,
    tipo TEXT NOT NULL,
    eseguito_da TEXT NOT NULL,
    eseguito_il TIMESTAMPTZ NOT NULL DEFAULT now(),
    verifica TEXT,
    nota TEXT
);

-- Recupero manuale (spec §10): una sola transazione, con la registrazione dell'intervento.
CREATE FUNCTION hexis_azzera_due_fattori_professionista(p_professionista UUID, p_tipo TEXT,
                                                        p_eseguito_da TEXT, p_verifica TEXT, p_nota TEXT)
RETURNS VOID AS $$
DECLARE
    v_email TEXT;
BEGIN
    SELECT email INTO v_email FROM professionisti WHERE id = p_professionista FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Professionista % inesistente', p_professionista;
    END IF;

    UPDATE professionisti
       SET totp_segreto_cifrato = NULL,
           totp_attivazione_cifrato = NULL,
           totp_attivazione_scade_il = NULL,
           totp_attivazione_errori = 0,
           due_fattori_attivo_dal = NULL,
           versione_sessione = versione_sessione + 1
     WHERE id = p_professionista;
    DELETE FROM codici_recupero WHERE professionista_id = p_professionista;
    DELETE FROM sfide_accesso WHERE professionista_id = p_professionista;
    DELETE FROM dispositivi_ricordati WHERE professionista_id = p_professionista;
    DELETE FROM tentativi_accesso WHERE email = lower(trim(v_email));

    INSERT INTO interventi_sicurezza (id, professionista_id, tipo, eseguito_da, verifica, nota)
    VALUES (gen_random_uuid(), p_professionista, p_tipo, p_eseguito_da, p_verifica, p_nota);
END;
$$ LANGUAGE plpgsql;

CREATE FUNCTION hexis_recupero_due_fattori(p_professionista UUID, p_eseguito_da TEXT, p_verifica TEXT, p_nota TEXT)
RETURNS VOID AS $$
BEGIN
    IF p_verifica IS NULL OR btrim(p_verifica) = '' THEN
        RAISE EXCEPTION 'La verifica dell''identita'' e'' obbligatoria';
    END IF;
    PERFORM hexis_azzera_due_fattori_professionista(p_professionista, 'RECUPERO_2FA', p_eseguito_da, p_verifica, p_nota);
END;
$$ LANGUAGE plpgsql;

-- Rotazione della chiave di cifratura: i segreti non sono piu' leggibili, si azzerano tutti.
CREATE FUNCTION hexis_azzera_due_fattori_tutti(p_eseguito_da TEXT, p_nota TEXT)
RETURNS VOID AS $$
DECLARE
    v_id UUID;
BEGIN
    FOR v_id IN SELECT id FROM professionisti
                 WHERE totp_segreto_cifrato IS NOT NULL OR totp_attivazione_cifrato IS NOT NULL
                 ORDER BY id LOOP
        PERFORM hexis_azzera_due_fattori_professionista(v_id, 'ROTAZIONE_CHIAVE', p_eseguito_da, NULL, p_nota);
    END LOOP;
    DELETE FROM verifiche_chiavi WHERE nome = 'due-fattori';
END;
$$ LANGUAGE plpgsql;
