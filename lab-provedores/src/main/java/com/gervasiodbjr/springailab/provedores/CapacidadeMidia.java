package com.gervasiodbjr.springailab.provedores;

/**
 * Os modelos de mídia do Spring AI, fora do chat (módulo 15). Cada um tem a própria interface portável:
 * {@code ImageModel}, {@code TextToSpeechModel} e {@code TranscriptionModel}.
 */
public enum CapacidadeMidia {

    IMAGEM("ImageModel", "imagem"),
    FALA("TextToSpeechModel", "fala"),
    TRANSCRICAO("TranscriptionModel", "transcricao");

    private final String interfaceSpringAi;
    private final String chaveYaml;

    CapacidadeMidia(String interfaceSpringAi, String chaveYaml) {
        this.interfaceSpringAi = interfaceSpringAi;
        this.chaveYaml = chaveYaml;
    }

    public String interfaceSpringAi() {
        return interfaceSpringAi;
    }

    /** Chave em {@code lab.ai.provedores.<id>.midia}. */
    public String chaveYaml() {
        return chaveYaml;
    }
}
