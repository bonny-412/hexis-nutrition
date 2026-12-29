-- Altri valori del referto BodyGram: tessuto magro di braccia e gambe (a-LST, l-LST) dal CSV;
-- idratazione tissutale e indice nutrizionale (CHI), che nel CSV non ci sono, scritti a mano.

ALTER TABLE bia
    ADD COLUMN tessuto_magro_braccia_kg NUMERIC(5,1),
    ADD COLUMN tessuto_magro_gambe_kg NUMERIC(5,1),
    ADD COLUMN idratazione_perc NUMERIC(4,1),
    ADD COLUMN indice_nutrizionale NUMERIC(6,1);
