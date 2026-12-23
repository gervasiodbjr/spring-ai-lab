package com.gervasiodbjr.springailab.provedores;

import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.ollama.OllamaDecisionModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.systemone.api.SystemOneClient;
import org.springframework.ai.ollama.decision.OllamaDecisionOptions;
import org.springframework.ai.openai.OpenAiDecisionModel;
import org.springframework.ai.openai.OpenAiDecisionOptions;
import org.springframework.util.StringUtils;

/**
 * Monta o {@link DecisionModel} (módulo 17) de cada tipo de provedor que o tem: {@code openai} (a API Decisions, um
 * endpoint à parte do chat) e {@code ollama} (o endpoint {@code /v1/systemone}, só para modelos com a capacidade
 * {@code decision}, como o {@code d1-omni}). Anthropic e Gemini não têm DecisionModel no Lab.
 */
class FabricaDecisao {

    DecisionModel criar(LabAiProperties.Provedor provedor, String modelo) {
        return switch (provedor.tipo()) {
            case OPENAI -> openAi(provedor, modelo);
            case OLLAMA -> ollama(provedor, modelo);
            default -> throw new IllegalArgumentException(Idioma.t("O Lab não tem DecisionModel para o tipo ",
                    "The Lab has no DecisionModel for the type ") + provedor.tipo() + ".");
        };
    }

    private DecisionModel openAi(LabAiProperties.Provedor provedor, String modelo) {
        OpenAiDecisionOptions.Builder opcoes = OpenAiDecisionOptions.builder().apiKey(provedor.apiKey()).model(modelo);
        if (StringUtils.hasText(provedor.baseUrl())) {
            opcoes.baseUrl(provedor.baseUrl());
        }
        return OpenAiDecisionModel.builder().options(opcoes.build()).build();
    }

    private DecisionModel ollama(LabAiProperties.Provedor provedor, String modelo) {
        String baseUrl = StringUtils.hasText(provedor.baseUrl()) ? provedor.baseUrl() : FabricaChatModel.OLLAMA_URL_PADRAO;
        // O Ollama serve o protocolo System One em /v1/systemone; ele não exige chave, o cliente pede uma qualquer.
        SystemOneClient cliente = SystemOneClient.builder()
                .baseUrl(baseUrl)
                .apiKey("ollama")
                .defaultModel(modelo)
                .timeout(provedor.readTimeout())
                .build();
        // O OllamaApi serve ao gerenciamento de modelos (pull); a decisão em si vai pelo SystemOneClient.
        OllamaApi api = OllamaApi.builder().baseUrl(baseUrl).build();
        return OllamaDecisionModel.builder()
                .ollamaApi(api)
                .systemOneClient(cliente)
                .decisionOptions(OllamaDecisionOptions.builder().model(modelo).build())
                .build();
    }
}
