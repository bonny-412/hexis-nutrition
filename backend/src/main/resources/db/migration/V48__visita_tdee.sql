-- TDEE calcolato e salvato con la visita; il piano parte da qui. Nullo nelle visite precedenti
-- e negli obiettivi per cui non si suggeriscono calorie.

ALTER TABLE visite
    ADD COLUMN bmr_kcal NUMERIC(8,2),
    ADD COLUMN tdee_kcal NUMERIC(8,2),
    ADD COLUMN formula_bmr VARCHAR(20);
