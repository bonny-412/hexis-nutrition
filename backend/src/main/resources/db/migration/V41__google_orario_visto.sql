-- Orario dell'evento come Google lo ha visto l'ultima volta (inviato da Hexis o letto da Google). Serve a capire se
-- un evento letto con un orario diverso da quello di Hexis è stato spostato davvero su Google o porta ancora il
-- vecchio orario di una modifica di Hexis non ancora inviata (per esempio dopo un ritocco del solo titolo).
ALTER TABLE google_eventi ADD COLUMN orario_visto TEXT;
