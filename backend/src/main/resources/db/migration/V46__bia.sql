-- Bioimpedenziometria (BIA) di una visita, letta dal CSV di BodyGram o scritta a mano: al massimo una per visita.
-- I valori restano come li dà BodyGram; percentuali e acqua intracellulare si calcolano in lettura.

CREATE TABLE bia (
    id UUID PRIMARY KEY,
    visita_id UUID NOT NULL UNIQUE REFERENCES visite(id),
    origine VARCHAR(10) NOT NULL,
    data_esame DATE,
    peso_esame_kg NUMERIC(6,2),
    altezza_esame_cm NUMERIC(4,1),
    rz_ohm NUMERIC(6,1) NOT NULL,
    xc_ohm NUMERIC(6,1) NOT NULL,
    angolo_fase NUMERIC(4,1),
    massa_grassa_kg NUMERIC(5,1),
    massa_magra_kg NUMERIC(5,1),
    massa_muscolo_scheletrica_kg NUMERIC(5,1),
    acqua_totale_l NUMERIC(5,1),
    acqua_extracellulare_l NUMERIC(5,1),
    metabolismo_basale_kcal NUMERIC(6,1),
    creato_il TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_bia_impedenza_positiva CHECK (rz_ohm > 0 AND xc_ohm > 0)
);
