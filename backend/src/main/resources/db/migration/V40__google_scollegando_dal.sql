-- Istante in cui il collegamento è passato a SCOLLEGANDO: lo scollegamento attende qualche decina di secondi
-- prima di eliminare i dati, per lasciare finire gli invii in corso (che potrebbero creare eventi su Google).
ALTER TABLE google_collegamenti ADD COLUMN scollegando_dal TIMESTAMPTZ;
