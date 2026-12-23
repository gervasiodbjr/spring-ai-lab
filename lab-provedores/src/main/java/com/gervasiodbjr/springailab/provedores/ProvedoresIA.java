package com.gervasiodbjr.springailab.provedores;

import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.ai.audio.tts.TextToSpeechModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.image.ImageModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.util.StringUtils;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registro dos provedores configurados em {@code lab.ai.provedores}.
 * Entrega um {@link ChatModel} (ou um {@link ChatClient.Builder}) para qualquer par provedor + modelo,
 * criado na primeira vez e reaproveitado depois.
 */
public class ProvedoresIA {

    private final LabAiProperties propriedades;
    private final FabricaChatModel fabrica;
    private final FabricaModelosMidia fabricaMidia;
    private final Map<String, ChatModel> cache = new ConcurrentHashMap<>();
    private final Map<String, Object> cacheMidia = new ConcurrentHashMap<>();
    private final Map<String, org.springframework.ai.moderation.ModerationModel> cacheModeracao = new ConcurrentHashMap<>();
    private final Map<String, EmbeddingModel> cacheEmbeddings = new ConcurrentHashMap<>();
    private final FabricaEmbeddings fabricaEmbeddings;
    private final FabricaDecisao fabricaDecisao = new FabricaDecisao();
    private final Map<String, org.springframework.ai.decision.DecisionModel> cacheDecisao = new ConcurrentHashMap<>();

    /**
     * Cria o registro fora do Spring (testes, scripts), com retry padrão do Spring AI,
     * sem observabilidade e com o ToolCallingManager padrão.
     */
    public static ProvedoresIA criar(LabAiProperties propriedades) {
        return new ProvedoresIA(propriedades, new FabricaChatModel(
                org.springframework.ai.retry.RetryUtils.DEFAULT_RETRY_TEMPLATE,
                io.micrometer.observation.ObservationRegistry.NOOP,
                org.springframework.ai.model.tool.ToolCallingManager.builder().build()));
    }

    /** Como {@link #criar(LabAiProperties)}, com um registro de observação (módulo 21, nos testes). */
    public static ProvedoresIA criar(LabAiProperties propriedades, io.micrometer.observation.ObservationRegistry registro) {
        return new ProvedoresIA(propriedades, new FabricaChatModel(
                org.springframework.ai.retry.RetryUtils.DEFAULT_RETRY_TEMPLATE, registro,
                org.springframework.ai.model.tool.ToolCallingManager.builder().observationRegistry(registro).build()));
    }

    ProvedoresIA(LabAiProperties propriedades, FabricaChatModel fabrica) {
        this.propriedades = propriedades;
        this.fabrica = fabrica;
        this.fabricaMidia = new FabricaModelosMidia(fabrica.observationRegistry(), fabrica.retryTemplate());
        this.fabricaEmbeddings = new FabricaEmbeddings(fabrica.observationRegistry(), fabrica.retryTemplate());
        validarPadrao();
    }

    /** Todos os provedores do yaml, na ordem em que aparecem, inclusive os indisponíveis. */
    public List<ProvedorInfo> provedores() {
        return propriedades.provedores().entrySet().stream()
                .map(entrada -> info(entrada.getKey(), entrada.getValue()))
                .toList();
    }

    public java.util.Optional<ProvedorInfo> provedor(String id) {
        LabAiProperties.Provedor provedor = propriedades.provedores().get(id);
        return provedor == null ? java.util.Optional.empty() : java.util.Optional.of(info(id, provedor));
    }

    public String padrao() {
        return propriedades.padrao();
    }

    /** {@code modelo} vazio usa o primeiro modelo da lista do provedor. */
    public ChatModel chatModel(String idProvedor, String modelo) {
        LabAiProperties.Provedor provedor = propriedades.provedores().get(idProvedor);
        if (provedor == null) {
            throw new IllegalArgumentException(Idioma.t("Provedor não configurado em lab.ai.provedores: ",
                    "Provider not configured in lab.ai.provedores: ") + idProvedor);
        }
        if (!provedor.disponivel()) {
            throw new IllegalStateException(Idioma.t("Provedor ", "Provider ") + idProvedor
                    + Idioma.t(" indisponível: ", " unavailable: ") + motivo(provedor));
        }
        String modeloEfetivo = StringUtils.hasText(modelo) ? modelo.strip() : provedor.modeloPadrao();
        if (!StringUtils.hasText(modeloEfetivo)) {
            throw new IllegalStateException(Idioma.t("Provedor ", "Provider ") + idProvedor
                    + Idioma.t(" sem modelos em lab.ai.provedores.", " has no models in lab.ai.provedores.")
                    + idProvedor + ".modelos");
        }
        return cache.computeIfAbsent(idProvedor + "|" + modeloEfetivo,
                chave -> fabrica.criar(provedor, modeloEfetivo));
    }

    /**
     * Opções de uma requisição para o provedor. Normalmente as {@code ChatOptions} portáveis; a exceção é a
     * OpenAI com {@code max-completion-tokens: true}, em que o limite vai em {@code OpenAiChatOptions}
     * como {@code maxCompletionTokens} (a forma portável vira {@code max_tokens}, recusado pelos modelos
     * de raciocínio).
     */
    public ChatOptions.Builder<?> opcoes(String idProvedor, Double temperatura, Integer maxTokens) {
        // Também descarta a temperatura dos provedores que não a aceitam (aceita-temperatura: false no yaml).
        LabAiProperties.Provedor provedor = propriedades.provedores().get(idProvedor);
        if (provedor != null && !provedor.temperaturaAceita()) {
            temperatura = null;   // o provedor recusaria (OpenAI de raciocínio) ou ignoraria (Anthropic)
        }
        if (provedor != null && provedor.tipo() == TipoProvedor.OPENAI
                && Boolean.TRUE.equals(provedor.maxCompletionTokens())) {
            OpenAiChatOptions.Builder openAi = OpenAiChatOptions.builder();
            if (temperatura != null) {
                openAi.temperature(temperatura);
            }
            if (maxTokens != null) {
                openAi.maxCompletionTokens(maxTokens);
            }
            return openAi;
        }
        ChatOptions.Builder<?> portaveis = ChatOptions.builder();
        if (temperatura != null) {
            portaveis.temperature(temperatura);
        }
        if (maxTokens != null) {
            portaveis.maxTokens(maxTokens);
        }
        return portaveis;
    }

    /** Um ChatClient.Builder novo, ligado ao provedor e ao modelo escolhidos. */
    public ChatClient.Builder chatClientBuilder(String idProvedor, String modelo) {
        // Com o registro de observação do contexto, o ChatClient e os advisors também geram spans (módulo 21).
        return ChatClient.builder(chatModel(idProvedor, modelo), fabrica.observationRegistry(), null, null);
    }

    /**
     * Módulo 15: o {@link ImageModel} do provedor ({@code OpenAiImageModel} ou {@code GoogleGenAiImageModel}).
     * Modelo vazio usa o 1º do yaml.
     */
    public ImageModel imageModel(String idProvedor, String modelo) {
        return (ImageModel) modeloMidia(CapacidadeMidia.IMAGEM, idProvedor, modelo);
    }

    /**
     * Módulo 16: o {@code ModerationModel} do provedor ({@code OpenAiModerationModel}); só o tipo {@code openai}.
     * Modelo vazio usa o padrão do Spring AI ({@code omni-moderation-latest}).
     */
    public org.springframework.ai.moderation.ModerationModel moderationModel(String idProvedor, String modelo) {
        LabAiProperties.Provedor provedor = propriedades.provedores().get(idProvedor);
        if (provedor == null) {
            throw new IllegalArgumentException(Idioma.t("Provedor não configurado em lab.ai.provedores: ",
                    "Provider not configured in lab.ai.provedores: ") + idProvedor);
        }
        if (!provedor.disponivel()) {
            throw new IllegalStateException(Idioma.t("Provedor ", "Provider ") + idProvedor
                    + Idioma.t(" indisponível: ", " unavailable: ") + motivo(provedor));
        }
        return cacheModeracao.computeIfAbsent(idProvedor + "|" + (modelo == null ? "" : modelo.strip()),
                chave -> fabricaMidia.moderacao(provedor, modelo));
    }

    /** Módulo 15: o {@link TextToSpeechModel} do provedor ({@code OpenAiAudioSpeechModel} ou {@code GoogleGenAiTextToSpeechModel}). */
    public TextToSpeechModel textToSpeechModel(String idProvedor, String modelo) {
        return (TextToSpeechModel) modeloMidia(CapacidadeMidia.FALA, idProvedor, modelo);
    }

    /** Módulo 15: o {@link TranscriptionModel} do provedor ({@code OpenAiAudioTranscriptionModel} ou {@code GoogleGenAiTranscriptionModel}). */
    public TranscriptionModel transcriptionModel(String idProvedor, String modelo) {
        return (TranscriptionModel) modeloMidia(CapacidadeMidia.TRANSCRICAO, idProvedor, modelo);
    }

    /**
     * Módulos 12 a 14: o {@link EmbeddingModel} do provedor ({@code OpenAiEmbeddingModel}, {@code OllamaEmbeddingModel}
     * ou {@code GoogleGenAiTextEmbeddingModel}). Modelo vazio usa o 1º de {@code embeddings} no yaml.
     */
    public EmbeddingModel embeddingModel(String idProvedor, String modelo) {
        LabAiProperties.Provedor provedor = propriedades.provedores().get(idProvedor);
        String modeloEfetivo = modeloEmbeddingEfetivo(idProvedor, modelo);
        return cacheEmbeddings.computeIfAbsent(idProvedor + "|" + modeloEfetivo,
                chave -> fabricaEmbeddings.criar(provedor, modeloEfetivo));
    }

    /**
     * Módulo 17: o {@link org.springframework.ai.decision.DecisionModel} do provedor ({@code OpenAiDecisionModel} ou
     * {@code OllamaDecisionModel}). Modelo vazio usa o 1º de {@code decisao} no yaml.
     */
    public org.springframework.ai.decision.DecisionModel decisionModel(String idProvedor, String modelo) {
        LabAiProperties.Provedor provedor = propriedades.provedores().get(idProvedor);
        String modeloEfetivo = modeloDecisaoEfetivo(idProvedor, modelo);
        return cacheDecisao.computeIfAbsent(idProvedor + "|" + modeloEfetivo,
                chave -> fabricaDecisao.criar(provedor, modeloEfetivo));
    }

    /** O nome do modelo de decisão que {@link #decisionModel} usaria: o informado ou o 1º do yaml. */
    public String modeloDecisaoEfetivo(String idProvedor, String modelo) {
        LabAiProperties.Provedor provedor = propriedades.provedores().get(idProvedor);
        if (provedor == null) {
            throw new IllegalArgumentException(Idioma.t("Provedor não configurado em lab.ai.provedores: ",
                    "Provider not configured in lab.ai.provedores: ") + idProvedor);
        }
        if (provedor.decisao().isEmpty()) {
            throw new IllegalArgumentException(Idioma.t("O provedor ", "The provider ") + idProvedor
                    + Idioma.t(" não tem modelos de decisão: ", " has no decision models: ")
                    + "lab.ai.provedores." + idProvedor
                    + Idioma.t(".decisao está vazio (só a OpenAI e o Ollama têm ",
                            ".decisao is empty (only OpenAI and Ollama have ")
                    + Idioma.t("DecisionModel no Lab).", "a DecisionModel in the Lab)."));
        }
        if (!provedor.disponivel()) {
            throw new IllegalStateException(Idioma.t("Provedor ", "Provider ") + idProvedor
                    + Idioma.t(" indisponível: ", " unavailable: ") + motivo(provedor));
        }
        return StringUtils.hasText(modelo) ? modelo.strip() : provedor.decisao().getFirst();
    }

    /** O nome do modelo de embedding que {@link #embeddingModel} usaria: o informado ou o 1º do yaml. */
    public String modeloEmbeddingEfetivo(String idProvedor, String modelo) {
        LabAiProperties.Provedor provedor = propriedades.provedores().get(idProvedor);
        if (provedor == null) {
            throw new IllegalArgumentException(Idioma.t("Provedor não configurado em lab.ai.provedores: ",
                    "Provider not configured in lab.ai.provedores: ") + idProvedor);
        }
        if (provedor.embeddings().isEmpty()) {
            throw new IllegalArgumentException(Idioma.t("O provedor ", "The provider ") + idProvedor
                    + Idioma.t(" não tem modelos de embedding: ", " has no embedding models: ")
                    + "lab.ai.provedores." + idProvedor
                    + Idioma.t(".embeddings está vazio (a Anthropic, por exemplo, não ",
                            ".embeddings is empty (Anthropic, for example, has no ")
                    + Idioma.t("tem EmbeddingModel no Spring AI).", "EmbeddingModel in Spring AI)."));
        }
        if (!provedor.disponivel()) {
            throw new IllegalStateException(Idioma.t("Provedor ", "Provider ") + idProvedor
                    + Idioma.t(" indisponível: ", " unavailable: ") + motivo(provedor));
        }
        return StringUtils.hasText(modelo) ? modelo.strip() : provedor.embeddings().getFirst();
    }

    /** O nome do modelo que {@link #imageModel} e afins usariam: o informado ou o 1º da lista do yaml. */
    public String modeloMidiaEfetivo(CapacidadeMidia capacidade, String idProvedor, String modelo) {
        LabAiProperties.Provedor provedor = provedorMidia(capacidade, idProvedor);
        if (StringUtils.hasText(modelo)) {
            return modelo.strip();
        }
        List<String> modelos = provedor.midia().modelos(capacidade);
        if (modelos.isEmpty()) {
            throw new IllegalArgumentException(Idioma.t("Informe o modelo: lab.ai.provedores.",
                    "Enter the model: lab.ai.provedores.") + idProvedor + ".midia."
                    + capacidade.chaveYaml() + Idioma.t(" está vazio.", " is empty."));
        }
        return modelos.getFirst();
    }

    private LabAiProperties.Provedor provedorMidia(CapacidadeMidia capacidade, String idProvedor) {
        LabAiProperties.Provedor provedor = propriedades.provedores().get(idProvedor);
        if (provedor == null) {
            throw new IllegalArgumentException(Idioma.t("Provedor não configurado em lab.ai.provedores: ",
                    "Provider not configured in lab.ai.provedores: ") + idProvedor);
        }
        if (!provedor.tipo().temMidia()) {
            throw new IllegalArgumentException(Idioma.t("O Spring AI 2.1 não tem ", "Spring AI 2.1 has no ")
                    + capacidade.interfaceSpringAi()
                    + Idioma.t(" para ", " for ") + provedor.tipo()
                    + Idioma.t(": no Lab, imagem, fala e transcrição vêm dos tipos openai ",
                            ": in the Lab, image, speech and transcription come from the openai "
                            + "and gemini types ")
                    + Idioma.t("(a OpenAI ou uma API compatível) e gemini.", "(OpenAI or a compatible API) and gemini."));
        }
        if (!provedor.disponivel()) {
            throw new IllegalStateException(Idioma.t("Provedor ", "Provider ") + idProvedor
                    + Idioma.t(" indisponível: ", " unavailable: ") + motivo(provedor));
        }
        return provedor;
    }

    private Object modeloMidia(CapacidadeMidia capacidade, String idProvedor, String modelo) {
        LabAiProperties.Provedor provedor = provedorMidia(capacidade, idProvedor);
        String modeloEfetivo = modeloMidiaEfetivo(capacidade, idProvedor, modelo);
        return cacheMidia.computeIfAbsent(capacidade + "|" + idProvedor + "|" + modeloEfetivo,
                chave -> switch (capacidade) {
                    case IMAGEM -> fabricaMidia.imagem(provedor, modeloEfetivo);
                    case FALA -> fabricaMidia.fala(provedor, modeloEfetivo);
                    case TRANSCRICAO -> fabricaMidia.transcricao(provedor, modeloEfetivo);
                });
    }

    private void validarPadrao() {
        LabAiProperties.Provedor padrao = propriedades.provedores().get(propriedades.padrao());
        if (padrao == null) {
            throw new IllegalStateException("lab.ai.padrao=" + propriedades.padrao()
                    + Idioma.t(" não está em lab.ai.provedores ", " is not in lab.ai.provedores ")
                    + propriedades.provedores().keySet());
        }
        if (!padrao.disponivel()) {
            throw new IllegalStateException(Idioma.t("O provedor padrão lab.ai.padrao=",
                    "The default provider lab.ai.padrao=") + propriedades.padrao()
                    + Idioma.t(" está indisponível: ", " is unavailable: ") + motivo(padrao));
        }
    }

    private static ProvedorInfo info(String id, LabAiProperties.Provedor provedor) {
        return new ProvedorInfo(id, StringUtils.hasText(provedor.nome()) ? provedor.nome() : id, provedor.tipo(),
                provedor.disponivel(), provedor.disponivel() ? null : motivo(provedor),
                provedor.modelos(), provedor.modeloPadrao(), provedor.temperaturaAceita(), midia(provedor),
                provedor.embeddings(), provedor.decisao());
    }

    private static Map<CapacidadeMidia, List<String>> midia(LabAiProperties.Provedor provedor) {
        Map<CapacidadeMidia, List<String>> modelos = new EnumMap<>(CapacidadeMidia.class);
        for (CapacidadeMidia capacidade : CapacidadeMidia.values()) {
            modelos.put(capacidade, provedor.midia().modelos(capacidade));
        }
        return modelos;
    }

    private static String motivo(LabAiProperties.Provedor provedor) {
        if (Boolean.FALSE.equals(provedor.habilitado())) {
            return Idioma.t("desabilitado no yaml", "disabled in the yaml");
        }
        return provedor.disponivel() ? null : Idioma.t("sem api-key", "no api-key");
    }
}
