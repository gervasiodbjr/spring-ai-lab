package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.i18n.Idioma;

import java.net.ConnectException;

/** Transforma uma exceção da chamada ao modelo numa mensagem curta para a tela. */
final class Erros {

    private Erros() {
    }

    static String descrever(Throwable e) {
        Throwable raiz = e;
        boolean conexaoRecusada = e instanceof ConnectException;
        while (raiz.getCause() != null && raiz.getCause() != raiz) {
            raiz = raiz.getCause();
            conexaoRecusada |= raiz instanceof ConnectException;
        }
        String mensagem = raiz.getClass().getSimpleName() + ": " + raiz.getMessage();
        if (conexaoRecusada) {
            mensagem += Idioma.t(" — o serviço está no ar? Para o Ollama: ollama serve e ollama pull <modelo>.",
                    " — is the service running? For Ollama: ollama serve and ollama pull <model>.");
        }
        return mensagem;
    }
}
