package com.gervasiodbjr.springailab.provedores;

import com.gervasiodbjr.springailab.core.i18n.Idioma;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.google.genai.embedding.GoogleGenAiEmbeddingConnectionDetails;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingModel;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingOptions;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/**
 * Monta o {@link EmbeddingModel} de cada tipo de provedor (módulos 12 a 14): {@code openai} (a OpenAI ou uma API
 * compatível, trocando a {@code base-url}), {@code ollama} e {@code gemini} (artefato
 * {@code spring-ai-google-genai-embedding}). A Anthropic não tem embeddings.
 */
class FabricaEmbeddings {

    private static final String OLLAMA_URL_PADRAO = "http://localhost:11434";

    private final ObservationRegistry observationRegistry;
    private final RetryTemplate retryTemplate;

    FabricaEmbeddings(ObservationRegistry observationRegistry, RetryTemplate retryTemplate) {
        this.observationRegistry = observationRegistry;
        this.retryTemplate = retryTemplate;
    }

    EmbeddingModel criar(LabAiProperties.Provedor provedor, String modelo) {
        return switch (provedor.tipo()) {
            case OPENAI -> openAi(provedor, modelo);
            case OLLAMA -> ollama(provedor, modelo);
            case GEMINI -> gemini(provedor, modelo);
            default -> throw new IllegalArgumentException(Idioma.t("O Spring AI não tem EmbeddingModel para o tipo ",
                    "Spring AI has no EmbeddingModel for the type ") + provedor.tipo() + ".");
        };
    }

    private EmbeddingModel openAi(LabAiProperties.Provedor provedor, String modelo) {
        OpenAiEmbeddingOptions.Builder opcoes = OpenAiEmbeddingOptions.builder();
        opcoes.apiKey(provedor.apiKey()).model(modelo);
        if (StringUtils.hasText(provedor.baseUrl())) {
            opcoes.baseUrl(provedor.baseUrl());
        }
        return OpenAiEmbeddingModel.builder().options(opcoes.build()).observationRegistry(observationRegistry).build();
    }

    private EmbeddingModel ollama(LabAiProperties.Provedor provedor, String modelo) {
        String baseUrl = StringUtils.hasText(provedor.baseUrl()) ? provedor.baseUrl() : OLLAMA_URL_PADRAO;
        var requestFactory = new JdkClientHttpRequestFactory();
        requestFactory.setReadTimeout(provedor.readTimeout());
        OllamaApi api = OllamaApi.builder()
                .baseUrl(baseUrl)
                .restClientBuilder(RestClient.builder().requestFactory(requestFactory))
                .build();
        return OllamaEmbeddingModel.builder()
                .ollamaApi(api)
                .options(OllamaEmbeddingOptions.builder().model(modelo).build())
                .observationRegistry(observationRegistry)
                .build();
    }

    private EmbeddingModel gemini(LabAiProperties.Provedor provedor, String modelo) {
        return new GoogleGenAiTextEmbeddingModel(
                GoogleGenAiEmbeddingConnectionDetails.builder().genAiClient(ClienteGemini.criar(provedor)).build(),
                GoogleGenAiTextEmbeddingOptions.builder().model(modelo).build(), retryTemplate, observationRegistry);
    }
}
