package com.gervasiodbjr.springailab.provedores;

import com.sun.net.httpserver.HttpServer;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.image.GoogleGenAiImageModel;
import org.springframework.ai.google.genai.transcription.GoogleGenAiTranscriptionModel;
import org.springframework.ai.google.genai.tts.GoogleGenAiTextToSpeechModel;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.openai.OpenAiAudioSpeechModel;
import org.springframework.ai.openai.OpenAiAudioTranscriptionModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiImageModel;
import org.springframework.ai.retry.RetryUtils;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Monta os ChatModels sem chamar nenhum provedor: só confere a configuração e os tipos criados. */
class ProvedoresIATest {

    private static final String CHAVE_FALSA = "chave-de-teste";

    private final FabricaChatModel fabrica = new FabricaChatModel(RetryUtils.DEFAULT_RETRY_TEMPLATE,
            ObservationRegistry.NOOP, ToolCallingManager.builder().build());

    @Test
    void criaOChatModelDeCadaTipo() {
        ProvedoresIA provedores = new ProvedoresIA(propriedades(CHAVE_FALSA), fabrica);

        assertThat(provedores.chatModel("ollama", null)).isInstanceOf(OllamaChatModel.class);
        assertThat(provedores.chatModel("openai", null)).isInstanceOf(OpenAiChatModel.class);
        assertThat(provedores.chatModel("openrouter", null)).isInstanceOf(OpenAiChatModel.class);
        assertThat(provedores.chatModel("anthropic", null)).isInstanceOf(AnthropicChatModel.class);
        assertThat(provedores.chatModel("gemini", null)).isInstanceOf(GoogleGenAiChatModel.class);
    }

    @Test
    void reaproveitaOModeloEDiferenciaPorNome() {
        ProvedoresIA provedores = new ProvedoresIA(propriedades(CHAVE_FALSA), fabrica);

        assertThat(provedores.chatModel("ollama", "qwen3")).isSameAs(provedores.chatModel("ollama", null));
        assertThat(provedores.chatModel("ollama", "gemma3")).isNotSameAs(provedores.chatModel("ollama", "qwen3"));
    }

    @Test
    void provedorSemChaveFicaIndisponivel() {
        ProvedoresIA provedores = new ProvedoresIA(propriedades(""), fabrica);

        assertThat(provedores.provedores())
                .extracting(ProvedorInfo::id, ProvedorInfo::disponivel, ProvedorInfo::indisponivelPorque)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("ollama", true, null),
                        org.assertj.core.groups.Tuple.tuple("openai", false, "sem api-key"),
                        org.assertj.core.groups.Tuple.tuple("anthropic", false, "sem api-key"),
                        org.assertj.core.groups.Tuple.tuple("gemini", false, "sem api-key"),
                        org.assertj.core.groups.Tuple.tuple("openrouter", false, "sem api-key"));
        assertThatThrownBy(() -> provedores.chatModel("openai", null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("sem api-key");
    }

    @Test
    void criaOsModelosDeMidiaParaOpenAiEGemini() {
        ProvedoresIA provedores = new ProvedoresIA(propriedades(CHAVE_FALSA), fabrica);

        assertThat(provedores.imageModel("openai", null)).isInstanceOf(OpenAiImageModel.class);
        assertThat(provedores.textToSpeechModel("openai", null)).isInstanceOf(OpenAiAudioSpeechModel.class);
        assertThat(provedores.transcriptionModel("openai", "whisper-1")).isInstanceOf(OpenAiAudioTranscriptionModel.class);
        assertThat(provedores.imageModel("openai", "gpt-image-2.6-flare")).isSameAs(provedores.imageModel("openai", ""));
        assertThat(provedores.modeloMidiaEfetivo(CapacidadeMidia.FALA, "openai", " ")).isEqualTo("gpt-4o-mini-tts");

        assertThat(provedores.imageModel("gemini", null)).isInstanceOf(GoogleGenAiImageModel.class);
        assertThat(provedores.textToSpeechModel("gemini", null)).isInstanceOf(GoogleGenAiTextToSpeechModel.class);
        assertThat(provedores.transcriptionModel("gemini", null)).isInstanceOf(GoogleGenAiTranscriptionModel.class);

        assertThatThrownBy(() -> provedores.imageModel("anthropic", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("não tem ImageModel para ANTHROPIC");
        assertThatThrownBy(() -> provedores.transcriptionModel("openrouter", null))
                .hasMessageContaining("midia.transcricao está vazio");
        assertThat(provedores.provedor("openai").orElseThrow().oferece(CapacidadeMidia.IMAGEM)).isTrue();
        assertThat(provedores.provedor("openrouter").orElseThrow().oferece(CapacidadeMidia.IMAGEM)).isFalse();
    }

    /** O SDK google-genai 2.x iria para a v1, que não serve os modelos preview: o Lab fixa a v1beta. */
    @Test
    void chatDoGeminiUsaAV1betaEABaseUrlDoYaml() throws Exception {
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        Map<String, String> caminhos = new LinkedHashMap<>();
        servidor.createContext("/", troca -> {
            caminhos.put("chamada", troca.getRequestURI().getPath());
            byte[] corpo = """
                    {"candidates":[{"content":{"role":"model","parts":[{"text":"ok"}]},"finishReason":"STOP"}]}"""
                    .getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(200, corpo.length);
            troca.getResponseBody().write(corpo);
            troca.close();
        });
        servidor.start();
        try {
            Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
            mapa.put("gemini", provedor(TipoProvedor.GEMINI, CHAVE_FALSA,
                    "http://127.0.0.1:" + servidor.getAddress().getPort(), "gemini-3-flash-preview"));
            ProvedoresIA provedores = new ProvedoresIA(new LabAiProperties("gemini", mapa), fabrica);

            String resposta = provedores.chatClientBuilder("gemini", null).build().prompt("Oi").call().content();

            assertThat(resposta).isEqualTo("ok");
            assertThat(caminhos.get("chamada")).isEqualTo("/v1beta/models/gemini-3-flash-preview:generateContent");
        } finally {
            servidor.stop(0);
        }
    }

    @Test
    void recusaPadraoInexistenteOuIndisponivel() {
        Map<String, LabAiProperties.Provedor> mapa = propriedades("").provedores();

        assertThatThrownBy(() -> new ProvedoresIA(new LabAiProperties("xpto", mapa), fabrica))
                .hasMessageContaining("não está em lab.ai.provedores");
        assertThatThrownBy(() -> new ProvedoresIA(new LabAiProperties("anthropic", mapa), fabrica))
                .hasMessageContaining("indisponível");
    }

    private static LabAiProperties propriedades(String chave) {
        Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
        mapa.put("ollama", provedor(TipoProvedor.OLLAMA, null, null, "qwen3", "gemma3"));
        mapa.put("openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, null, chave,
                List.of("gpt-6.3-astra"), null, null, null, new LabAiProperties.Midia(
                List.of("gpt-image-2.6-flare"), List.of("gpt-4o-mini-tts"), List.of("gpt-4o-transcribe"))));
        mapa.put("anthropic", provedor(TipoProvedor.ANTHROPIC, chave, null, "claude-sonnet-5-5"));
        mapa.put("gemini", new LabAiProperties.Provedor(TipoProvedor.GEMINI, null, null, null, chave,
                List.of("gemini-4-carbon"), null, null, null, new LabAiProperties.Midia(
                List.of("gemini-3.1-flash-image"), List.of("gemini-3.8-flash-tts"), List.of("gemini-3.5-transcribe"))));
        mapa.put("openrouter", provedor(TipoProvedor.OPENAI, chave, "https://openrouter.ai/api/v1",
                "anthropic/claude-sonnet-5.5"));
        return new LabAiProperties("ollama", mapa);
    }

    private static LabAiProperties.Provedor provedor(TipoProvedor tipo, String chave, String baseUrl,
                                                     String... modelos) {
        return new LabAiProperties.Provedor(tipo, null, null, baseUrl, chave, List.of(modelos), null, null, null);
    }
}
