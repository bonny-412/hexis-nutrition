package com.hexisnutrition.backend.googlecalendar;

/** Stato del collegamento di un professionista con Google Calendar. */
public enum StatoCollegamento {
    ATTIVO,
    /** Accesso revocato o scaduto: serve ricollegare. */
    DA_RIFARE,
    /** Scollegamento in corso: i job di invio e di lettura saltano il professionista. */
    SCOLLEGANDO,
    /** Sospeso per sicurezza (reset password, revoca): serve un nuovo consenso per riattivarlo. */
    SOSPESO
}
