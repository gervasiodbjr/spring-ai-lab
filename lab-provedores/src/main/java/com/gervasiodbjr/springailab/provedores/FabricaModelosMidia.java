package com.gervasiodbjr.springailab.provedores;

import com.gervasiodbjr.springailab.core.i18n.Idioma;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.ai.audio.tts.TextToSpeechModel;
import org.springframework.ai.google.genai.image.GoogleGenAiImageConnectionDetails;
import org.springframework.ai.google.genai.image.GoogleGenAiImageModel;
import org.springframework.ai.google.genai.image.GoogleGenAiImageOptions;
import org.springframework.ai.google.genai.transcription.GoogleGenAiAudioTranscriptionOptions;
import org.springframework.ai.google.genai.transcription.GoogleGenAiTranscriptionConnectionDetails;
import org.springframework.ai.google.genai.transcription.GoogleGenAiTranscriptionModel;
import org.springframework.ai.google.genai.tts.GoogleGenAiAudioSpeechOptions;
import org.springframework.ai.google.genai.tts.GoogleGenAiTextToSpeechConnectionDetails;
import org.springframework.ai.google.genai.tts.GoogleGenAiTextToSpeechModel;
import org.springframework.ai.image.ImageModel;
import org.springframework.ai.openai.OpenAiAudioSpeechModel;
import org.springframework.ai.openai.OpenAiAudioSpeechOptions;
import org.springframework.ai.openai.OpenAiAudioTranscriptionModel;
import org.springframework.ai.openai.OpenAiAudioTranscriptionOptions;
import org.springframework.ai.openai.OpenAiImageModel;
import org.springframework.ai.moderation.ModerationModel;
import org.springframework.ai.openai.OpenAiImageOptions;
import org.springframework.ai.openai.OpenAiModerationModel;
import org.springframework.ai.openai.OpenAiModerationOptions;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.util.StringUtils;

import java.time.Duration;

/**
 * Monta os modelos de mídia (módulo 15) para os dois tipos de provedor que os têm no Spring AI 2.1:
 * <ul>
 *     <li>{@code openai}: {@code OpenAiImageModel}, {@code OpenAiAudioSpeechModel} e
 *         {@code OpenAiAudioTranscriptionModel}, do {@code spring-ai-openai} (a OpenAI ou uma API compatível,
 *         trocando a {@code base-url});</li>
 *     <li>{@code gemini}: {@code GoogleGenAiImageModel}, {@code GoogleGenAiTextToSpeechModel} e
 *         {@code GoogleGenAiTranscriptionModel}, de três artefatos separados do chat
 *         ({@code spring-ai-google-genai-image}, {@code -tts} e {@code -transcription}).</li>
 * </ul>
 * Ollama e Anthropic não implementam nenhuma das três interfaces. O Spring AI também tem
 * {@code StabilityAiImageModel} e {@code ElevenLabsTextToSpeechModel}, que o Lab não usa.
 */
class FabricaModelosMidia {

    /** Gerar uma imagem pode passar de um minuto, o timeout padrão do SDK da OpenAI. */
    static final Duration TIMEOUT_IMAGEM = Duration.ofMinutes(3);

    private final ObservationRegistry observationRegistry;
    private final RetryTemplate retryTemplate;

    FabricaModelosMidia(ObservationRegistry observationRegistry, RetryTemplate retryTemplate) {
        this.observationRegistry = observationRegistry;
        this.retryTemplate = retryTemplate;
    }

    ImageModel imagem(LabAiProperties.Provedor provedor, String modelo) {
        return switch (provedor.tipo()) {
            case OPENAI -> imagemOpenAi(provedor, modelo);
            case GEMINI -> new GoogleGenAiImageModel(
                    GoogleGenAiImageConnectionDetails.builder().genAiClient(ClienteGemini.criar(provedor)).build(),
                    GoogleGenAiImageOptions.builder().model(modelo).build(), retryTemplate, observationRegistry);
            default -> throw semMidia(provedor);
        };
    }

    TextToSpeechModel fala(LabAiProperties.Provedor provedor, String modelo) {
        return switch (provedor.tipo()) {
            case OPENAI -> falaOpenAi(provedor, modelo);
            case GEMINI -> GoogleGenAiTextToSpeechModel.builder()
                    .connectionDetails(GoogleGenAiTextToSpeechConnectionDetails.builder()
                            .genAiClient(ClienteGemini.criar(provedor)).build())
                    .options(GoogleGenAiAudioSpeechOptions.builder().model(modelo).build())
                    .retryTemplate(retryTemplate)
                    .observationRegistry(observationRegistry)
                    .build();
            default -> throw semMidia(provedor);
        };
    }

    TranscriptionModel transcricao(LabAiProperties.Provedor provedor, String modelo) {
        return switch (provedor.tipo()) {
            case OPENAI -> transcricaoOpenAi(provedor, modelo);
            case GEMINI -> GoogleGenAiTranscriptionModel.builder()
                    .connectionDetails(GoogleGenAiTranscriptionConnectionDetails.builder()
                            .client(ClienteGemini.criar(provedor)).build())
                    .options(GoogleGenAiAudioTranscriptionOptions.builder().model(modelo).build())
                    .retryTemplate(retryTemplate)
                    .observationRegistry(observationRegistry)
                    .build();
            default -> throw semMidia(provedor);
        };
    }

    /** Módulo 16: só o tipo {@code openai} tem {@code ModerationModel} no Lab (a OpenAI ou uma API compatível). */
    ModerationModel moderacao(LabAiProperties.Provedor provedor, String modelo) {
        if (provedor.tipo() != TipoProvedor.OPENAI) {
            throw new IllegalArgumentException(Idioma.t("O Lab só tem ModerationModel para o tipo openai (a OpenAI ou uma API "
                    + "compatível que implemente /v1/moderations); o tipo " + provedor.tipo() + " não tem.",
                    "The Lab only has a ModerationModel for the openai type (OpenAI or an API compatible that implements "
                    + "/v1/moderations); the type " + provedor.tipo() + " does not have one."));
        }
        OpenAiModerationOptions.Builder opcoes = OpenAiModerationOptions.builder().apiKey(provedor.apiKey());
        if (StringUtils.hasText(modelo)) {
            opcoes.model(modelo);
        }
        if (StringUtils.hasText(provedor.baseUrl())) {
            opcoes.baseUrl(provedor.baseUrl());
        }
        return OpenAiModerationModel.builder().options(opcoes.build()).build();
    }

    private ImageModel imagemOpenAi(LabAiProperties.Provedor provedor, String modelo) {
        OpenAiImageOptions.Builder opcoes = OpenAiImageOptions.builder()
                .apiKey(provedor.apiKey()).model(modelo).timeout(TIMEOUT_IMAGEM);
        if (StringUtils.hasText(provedor.baseUrl())) {
            opcoes.baseUrl(provedor.baseUrl());
        }
        return OpenAiImageModel.builder().options(opcoes.build()).observationRegistry(observationRegistry).build();
    }

    private TextToSpeechModel falaOpenAi(LabAiProperties.Provedor provedor, String modelo) {
        OpenAiAudioSpeechOptions.Builder opcoes = OpenAiAudioSpeechOptions.builder()
                .apiKey(provedor.apiKey()).model(modelo);
        if (StringUtils.hasText(provedor.baseUrl())) {
            opcoes.baseUrl(provedor.baseUrl());
        }
        return OpenAiAudioSpeechModel.builder().options(opcoes.build()).observationRegistry(observationRegistry).build();
    }

    private TranscriptionModel transcricaoOpenAi(LabAiProperties.Provedor provedor, String modelo) {
        OpenAiAudioTranscriptionOptions.Builder opcoes = OpenAiAudioTranscriptionOptions.builder()
                .apiKey(provedor.apiKey()).model(modelo);
        if (StringUtils.hasText(provedor.baseUrl())) {
            opcoes.baseUrl(provedor.baseUrl());
        }
        return OpenAiAudioTranscriptionModel.builder().options(opcoes.build())
                .observationRegistry(observationRegistry).build();
    }

    private static IllegalArgumentException semMidia(LabAiProperties.Provedor provedor) {
        return new IllegalArgumentException(Idioma.t("O Spring AI não tem modelos de imagem, fala nem transcrição para o tipo ",
                "Spring AI has no image, speech or transcription models for the type ") + provedor.tipo() + ".");
    }
}
