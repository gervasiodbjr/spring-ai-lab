package com.gervasiodbjr.springailab.provedores;

/**
 * A implementação de {@code ChatModel} do Spring AI usada para um provedor.
 * O OpenRouter não tem tipo próprio: ele usa {@link #OPENAI} com outra {@code base-url},
 * como qualquer API compatível com a da OpenAI.
 */
public enum TipoProvedor {

    /** {@code OllamaChatModel}, modelos locais, sem chave. */
    OLLAMA(false, true, false),
    /** {@code OpenAiChatModel} (SDK oficial openai-java). Serve também para OpenRouter e afins. */
    OPENAI(true, true, true),
    /**
     * {@code AnthropicChatModel} (SDK oficial anthropic-java). A API 2026-10-21 não aceita temperature,
     * top_p nem top_k: o Spring AI descarta essas opções e só registra um WARN.
     */
    ANTHROPIC(true, false, false),
    /**
     * {@code GoogleGenAiChatModel}, Gemini pela Gemini Developer API (chave do AI Studio). Imagem, fala e transcrição
     * vêm de {@code spring-ai-google-genai-image}, {@code -tts} e {@code -transcription}.
     */
    GEMINI(true, true, true);

    private final boolean exigeApiKey;
    private final boolean aceitaTemperatura;
    private final boolean temMidia;

    TipoProvedor(boolean exigeApiKey, boolean aceitaTemperatura, boolean temMidia) {
        this.exigeApiKey = exigeApiKey;
        this.aceitaTemperatura = aceitaTemperatura;
        this.temMidia = temMidia;
    }

    public boolean exigeApiKey() {
        return exigeApiKey;
    }

    /** false quando o ChatModel descarta a temperatura portável (ChatOptions.temperature). */
    public boolean aceitaTemperatura() {
        return aceitaTemperatura;
    }

    /**
     * true quando o Spring AI tem {@code ImageModel}, {@code TextToSpeechModel} e {@code TranscriptionModel} para o
     * tipo (módulo 15): {@code openai} e {@code gemini}. Ollama e Anthropic não têm nenhum dos três.
     */
    public boolean temMidia() {
        return temMidia;
    }
}
