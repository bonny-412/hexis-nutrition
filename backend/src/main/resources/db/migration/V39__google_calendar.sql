-- Un collegamento Google Calendar per professionista.
CREATE TABLE google_collegamenti (
    professionista_id UUID PRIMARY KEY REFERENCES professionisti(id) ON DELETE CASCADE,
    email_google TEXT NOT NULL,
    refresh_token_cifrato TEXT,
    stato TEXT NOT NULL CHECK (stato IN ('ATTIVO', 'DA_RIFARE', 'SCOLLEGANDO')),
    sync_token TEXT,
    ultimo_invio TIMESTAMPTZ,
    ultima_lettura TIMESTAMPTZ,
    collegato_il TIMESTAMPTZ NOT NULL
);

-- Corrispondenza appuntamento <-> evento Google e stato "da allineare".
-- appuntamento_id NON ha una foreign key: la riga deve sopravvivere all'eliminazione dell'appuntamento
-- per sapere quale evento cancellare su Google.
CREATE TABLE google_eventi (
    appuntamento_id UUID PRIMARY KEY,
    professionista_id UUID NOT NULL REFERENCES professionisti(id) ON DELETE CASCADE,
    evento_google_id TEXT,
    da_allineare BOOLEAN NOT NULL,
    da_allineare_dal TIMESTAMPTZ,
    versione BIGINT NOT NULL DEFAULT 0,
    etag_inviato TEXT,
    aggiornato_google TIMESTAMPTZ,
    tentativi INT NOT NULL DEFAULT 0,
    prossimo_tentativo TIMESTAMPTZ,
    ultimo_errore TEXT
);

CREATE INDEX idx_google_eventi_da_allineare ON google_eventi(da_allineare, prossimo_tentativo);
CREATE INDEX idx_google_eventi_professionista_evento ON google_eventi(professionista_id, evento_google_id);

-- Richieste di collegamento in corso: lo state OAuth è a uso singolo e scade.
CREATE TABLE google_richieste_collegamento (
    state TEXT PRIMARY KEY,
    professionista_id UUID NOT NULL REFERENCES professionisti(id) ON DELETE CASCADE,
    code_verifier TEXT NOT NULL,
    scade_il TIMESTAMPTZ NOT NULL
);

-- Avvisi sulle modifiche arrivate da Google e rifiutate o sovrapposte.
CREATE TABLE google_avvisi (
    id UUID PRIMARY KEY,
    professionista_id UUID NOT NULL REFERENCES professionisti(id) ON DELETE CASCADE,
    appuntamento_id UUID,
    testo VARCHAR(300) NOT NULL,
    creato_il TIMESTAMPTZ NOT NULL DEFAULT now(),
    letto_il TIMESTAMPTZ
);

CREATE INDEX idx_google_avvisi_professionista ON google_avvisi(professionista_id);
