package com.gervasiodbjr.springailab.provedores;

import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.util.StringUtils;

/**
 * Monta um {@link ChatModel} para um provedor e um modelo, com o builder de cada implementação.
 * É o que a autoconfig de cada starter faria, só que para vários provedores ao mesmo tempo
 * (a autoconfig ativa um só, escolhido por {@code spring.ai.model.chat}).
 */
class FabricaChatModel {

    static final String OLLAMA_URL_PADRAO = "http://localhost:11434";

    private final RetryTemplate retryTemplate;
    private final ObservationRegistry observationRegistry;
    private final ToolCallingManager toolCallingManager;

    FabricaChatModel(RetryTemplate retryTemplate, ObservationRegistry observationRegistry,
                     ToolCallingManager toolCallingManager) {
        this.retryTemplate = retryTemplate;
        this.observationRegistry = observationRegistry;
        this.toolCallingManager = toolCallingManager;
    }

    ObservationRegistry observationRegistry() {
        return observationRegistry;
    }

    RetryTemplate retryTemplate() {
        return retryTemplate;
    }

    ChatModel criar(LabAiProperties.Provedor provedor, String modelo) {
        return switch (provedor.tipo()) {
            case OLLAMA -> ollama(provedor, modelo);
            case OPENAI -> openAi(provedor, modelo);
            case ANTHROPIC -> anthropic(provedor, modelo);
            case GEMINI -> gemini(provedor, modelo);
        };
    }

    private ChatModel ollama(LabAiProperties.Provedor provedor, String modelo) {
        String baseUrl = StringUtils.hasText(provedor.baseUrl()) ? provedor.baseUrl() : OLLAMA_URL_PADRAO;
        // O OllamaApi monta o próprio RestClient (ignora spring.http.client.*); com Reactor Netty no
        // classpath ele usaria read timeout de 10s. O cliente do JDK não exige dependência extra.
        var requestFactory = new JdkClientHttpRequestFactory();
        requestFactory.setReadTimeout(provedor.readTimeout());
        OllamaApi api = OllamaApi.builder()
                .baseUrl(baseUrl)
                .restClientBuilder(RestClient.builder().requestFactory(requestFactory))
                .build();
        return OllamaChatModel.builder()
                .ollamaApi(api)
                .options(OllamaChatOptions.builder().model(modelo).build())
                .retryTemplate(retryTemplate)
                .observationRegistry(observationRegistry)
                .toolCallingManager(toolCallingManager)
                .build();
    }

    /** OpenAI e qualquer API compatível (OpenRouter, Groq, LM Studio...), trocando só a base-url. */
    private ChatModel openAi(LabAiProperties.Provedor provedor, String modelo) {
        OpenAiChatOptions.Builder opcoes = OpenAiChatOptions.builder().apiKey(provedor.apiKey()).model(modelo);
        if (StringUtils.hasText(provedor.baseUrl())) {
            opcoes.baseUrl(provedor.baseUrl());
        }
        return OpenAiChatModel.builder()
                .options(opcoes.build())
                .observationRegistry(observationRegistry)
                .toolCallingManager(toolCallingManager)
                .build();
    }

    private ChatModel anthropic(LabAiProperties.Provedor provedor, String modelo) {
        AnthropicChatOptions.Builder opcoes = AnthropicChatOptions.builder().apiKey(provedor.apiKey()).model(modelo);
        if (StringUtils.hasText(provedor.baseUrl())) {
            opcoes.baseUrl(provedor.baseUrl());
        }
        return AnthropicChatModel.builder()
                .options(opcoes.build())
                .observationRegistry(observationRegistry)
                .toolCallingManager(toolCallingManager)
                .build();
    }

    /**
     * Gemini Developer API (chave do Google AI Studio), na {@code v1beta} ({@link ClienteGemini}): sem ela, o SDK 2.x
     * usaria a {@code v1}, que não serve os modelos preview nem os aliases {@code -latest}. Para Vertex AI seria
     * project + location.
     */
    private ChatModel gemini(LabAiProperties.Provedor provedor, String modelo) {
        return GoogleGenAiChatModel.builder()
                .genAiClient(ClienteGemini.criar(provedor))
                .options(GoogleGenAiChatOptions.builder().model(modelo).build())
                .retryTemplate(retryTemplate)
                .observationRegistry(observationRegistry)
                .toolCallingManager(toolCallingManager)
                .build();
    }
}
