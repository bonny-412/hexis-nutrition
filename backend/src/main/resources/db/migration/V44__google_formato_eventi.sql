-- Formato degli eventi su Google: 1 = fino al 21/12/2026, 2 = luogo, disponibilità, titoli e colori nuovi.
-- Gli eventi già inviati restano a 1: li aggiorna la pulizia in sottofondo, solo da oggi in avanti.
ALTER TABLE google_eventi ADD COLUMN formato_inviato SMALLINT NOT NULL DEFAULT 1;
