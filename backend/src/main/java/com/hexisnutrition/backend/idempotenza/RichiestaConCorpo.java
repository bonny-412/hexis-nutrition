package com.hexisnutrition.backend.idempotenza;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/** Richiesta con il corpo già letto in memoria: il filtro ne calcola l'impronta e il controller lo rilegge. */
class RichiestaConCorpo extends HttpServletRequestWrapper {

    private final byte[] corpo;

    RichiestaConCorpo(HttpServletRequest request) throws IOException {
        super(request);
        this.corpo = request.getInputStream().readAllBytes();
    }

    byte[] corpo() {
        return corpo;
    }

    @Override
    public ServletInputStream getInputStream() {
        var flusso = new ByteArrayInputStream(corpo);
        return new ServletInputStream() {
            @Override
            public int read() {
                return flusso.read();
            }

            @Override
            public int read(byte[] b, int off, int len) {
                return flusso.read(b, off, len);
            }

            @Override
            public boolean isFinished() {
                return flusso.available() == 0;
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setReadListener(ReadListener listener) {
                throw new UnsupportedOperationException();
            }
        };
    }

    @Override
    public BufferedReader getReader() {
        String codifica = getCharacterEncoding();
        return new BufferedReader(new InputStreamReader(getInputStream(),
                codifica == null ? StandardCharsets.UTF_8 : Charset.forName(codifica)));
    }
}
