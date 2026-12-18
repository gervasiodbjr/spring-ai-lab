package com.gervasiodbjr.springailab.provedores;

import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Os modelos de embedding por provedor (módulos 12 a 14). */
class EmbeddingsTest {

    private final ProvedoresIA provedores = criar();

    @Test
    void modeloVazioUsaOPrimeiroDoYamlEOInformadoVale() {
        assertThat(provedores.modeloEmbeddingEfetivo("openai", " ")).isEqualTo("text-embedding-3-small");
        assertThat(provedores.modeloEmbeddingEfetivo("openai", "outro")).isEqualTo("outro");
    }

    @Test
    void cadaTipoMontaOSeuEmbeddingModelEOCacheReaproveita() {
        EmbeddingModel openai = provedores.embeddingModel("openai", "");
        assertThat(openai.getClass().getSimpleName()).isEqualTo("OpenAiEmbeddingModel");
        assertThat(provedores.embeddingModel("openai", "")).isSameAs(openai);
        assertThat(provedores.embeddingModel("ollama", "").getClass().getSimpleName())
                .isEqualTo("OllamaEmbeddingModel");
        assertThat(provedores.embeddingModel("gemini", "").getClass().getSimpleName())
                .isEqualTo("GoogleGenAiTextEmbeddingModel");
    }

    @Test
    void provedorSemEmbeddingsNaoOferece() {
        assertThat(provedores.provedor("anthropic").orElseThrow().embeddings()).isEmpty();
        assertThatThrownBy(() -> provedores.embeddingModel("anthropic", ""))
                .hasMessageContaining("não tem modelos de embedding");
    }

    private static ProvedoresIA criar() {
        Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
        mapa.put("openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, null, "k",
                List.of("gpt"), null, null, null, null, List.of("text-embedding-3-small")));
        mapa.put("ollama", new LabAiProperties.Provedor(TipoProvedor.OLLAMA, null, null, null, null,
                List.of("granite"), null, null, null, null, List.of("nomic-embed-text")));
        mapa.put("gemini", new LabAiProperties.Provedor(TipoProvedor.GEMINI, null, null, null, "k",
                List.of("gemini"), null, null, null, null, List.of("gemini-embedding-001")));
        mapa.put("anthropic", new LabAiProperties.Provedor(TipoProvedor.ANTHROPIC, null, null, null, "k",
                List.of("claude"), null, null, null, null, null));
        return ProvedoresIA.criar(new LabAiProperties("openai", mapa));
    }

    @Test
    void modelosDeDecisaoSoParaOpenAiEOllamaComListaNoYaml() {
        LabAiProperties props = new LabAiProperties("openai", new LinkedHashMap<>(Map.of(
                "openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, null, "k",
                        List.of("m"), null, null, null, null, List.of(), List.of("dec-a", "dec-b")),
                "ollama", new LabAiProperties.Provedor(TipoProvedor.OLLAMA, null, null, null, null,
                        List.of("m"), null, null, null, null, List.of(), List.of("d1-omni:600m")),
                "anthropic", new LabAiProperties.Provedor(TipoProvedor.ANTHROPIC, null, null, null, "k",
                        List.of("m"), null, null, null))));
        ProvedoresIA ia = ProvedoresIA.criar(props);

        assertThat(ia.modeloDecisaoEfetivo("openai", "")).isEqualTo("dec-a");
        assertThat(ia.modeloDecisaoEfetivo("openai", " outro ")).isEqualTo("outro");
        assertThat(ia.decisionModel("openai", "").getClass().getSimpleName()).isEqualTo("OpenAiDecisionModel");
        assertThat(ia.decisionModel("openai", "")).isSameAs(ia.decisionModel("openai", ""));
        assertThat(ia.decisionModel("ollama", "").getClass().getSimpleName()).isEqualTo("OllamaDecisionModel");
        assertThat(ia.provedor("anthropic").orElseThrow().decisao()).isEmpty();
        assertThatThrownBy(() -> ia.decisionModel("anthropic", "")).hasMessageContaining("não tem modelos de decisão");
    }
}
