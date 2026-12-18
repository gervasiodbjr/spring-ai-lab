package com.gervasiodbjr.springailab.provedores;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Configuração {@code lab.ai.*} do application.yaml.
 *
 * <pre>
 * lab:
 *   ai:
 *     padrao: ollama                # provedor do ChatClient.Builder injetado pelo Spring
 *     provedores:
 *       openrouter:                 # id livre, aparece na tela
 *         tipo: openai              # ollama | openai | anthropic | gemini
 *         base-url: https://openrouter.ai/api/v1
 *         api-key: ${OPENROUTER_API_KEY:}
 *         modelos: [anthropic/claude-sonnet-5.5, openai/gpt-6.3-astra]   # o 1º é o padrão
 *       openai:
 *         tipo: openai
 *         api-key: ${OPENAI_API_KEY:}
 *         modelos: [gpt-6.3-astra]
 *         midia:                    # módulo 15; os tipos openai e gemini têm imagem, fala e transcrição
 *           imagem: [gpt-image-2.6-flare, dall-e-3]
 *           fala: [gpt-4o-mini-tts, tts-1]
 *           transcricao: [gpt-4o-transcribe, whisper-1]
 * </pre>
 *
 * @param padrao     id do provedor padrão
 * @param provedores provedores por id, na ordem do yaml
 */
@ConfigurationProperties("lab.ai")
public record LabAiProperties(String padrao, Map<String, Provedor> provedores) {

    public LabAiProperties {
        provedores = provedores == null ? Map.of() : new LinkedHashMap<>(provedores);
    }

    /**
     * @param tipo       implementação usada
     * @param nome       nome para a tela (padrão: o id)
     * @param habilitado false tira o provedor da lista mesmo com chave
     * @param baseUrl    endpoint; vazio usa o padrão do provedor
     * @param apiKey     chave; leia de variável de ambiente, nunca escreva a chave no yaml
     * @param modelos    modelos oferecidos na tela; o primeiro é o padrão. Outros nomes também são aceitos.
     * @param maxCompletionTokens só para tipo openai: envia o maxTokens portável como
     *                   {@code max_completion_tokens}, que os modelos de raciocínio da OpenAI exigem
     *                   (eles recusam {@code max_tokens}). Deixe vazio para APIs compatíveis, como o OpenRouter.
     * @param aceitaTemperatura false não envia a temperatura (modelos de raciocínio da OpenAI só aceitam o
     *                   valor padrão). Vazio usa o padrão do tipo: a Anthropic não aceita, os demais aceitam.
     * @param readTimeout só para tipo ollama: quanto esperar pela resposta. Sem streaming, o Ollama só
     *                   responde depois de gerar tudo (e de carregar o modelo, na 1ª chamada); o padrão do
     *                   cliente HTTP, 10s, é pouco para modelo local. Vazio usa {@link #READ_TIMEOUT_PADRAO}.
     * @param midia      modelos de imagem, fala e transcrição (módulo 15). Lista vazia: o provedor não oferece
     *                   aquela capacidade na tela.
     * @param embeddings modelos de embedding (módulos 12 a 14), o 1º é o padrão. Lista vazia: o provedor não
     *                   oferece embeddings na tela (a Anthropic não tem EmbeddingModel no Spring AI).
     * @param decisao    modelos de decisão (módulo 17), o 1º é o padrão. Lista vazia: o provedor não oferece a
     *                   tela de Decision (só a OpenAI e o Ollama têm DecisionModel no Lab).
     */
    public record Provedor(TipoProvedor tipo, String nome, Boolean habilitado, String baseUrl, String apiKey,
                           List<String> modelos, Boolean maxCompletionTokens, Boolean aceitaTemperatura,
                           Duration readTimeout, Midia midia, List<String> embeddings, List<String> decisao) {

        public static final Duration READ_TIMEOUT_PADRAO = Duration.ofMinutes(5);

        @ConstructorBinding
        public Provedor {
            modelos = modelos == null ? List.of() : List.copyOf(modelos);
            readTimeout = readTimeout == null ? READ_TIMEOUT_PADRAO : readTimeout;
            midia = midia == null ? Midia.NENHUMA : midia;
            embeddings = embeddings == null ? List.of() : List.copyOf(embeddings);
            decisao = decisao == null ? List.of() : List.copyOf(decisao);
        }

        /** Sem modelos de decisão: o formato anterior ao módulo 17, usado nos testes dos módulos 12 a 14. */
        public Provedor(TipoProvedor tipo, String nome, Boolean habilitado, String baseUrl, String apiKey,
                        List<String> modelos, Boolean maxCompletionTokens, Boolean aceitaTemperatura,
                        Duration readTimeout, Midia midia, List<String> embeddings) {
            this(tipo, nome, habilitado, baseUrl, apiKey, modelos, maxCompletionTokens, aceitaTemperatura,
                    readTimeout, midia, embeddings, null);
        }

        /** Sem modelos de embedding: o formato anterior ao módulo 12, usado nos testes dos módulos 9 a 11 e 15. */
        public Provedor(TipoProvedor tipo, String nome, Boolean habilitado, String baseUrl, String apiKey,
                        List<String> modelos, Boolean maxCompletionTokens, Boolean aceitaTemperatura,
                        Duration readTimeout, Midia midia) {
            this(tipo, nome, habilitado, baseUrl, apiKey, modelos, maxCompletionTokens, aceitaTemperatura,
                    readTimeout, midia, null, null);
        }

        /** Sem modelos de mídia: o formato anterior ao módulo 15, usado nos testes dos módulos de chat. */
        public Provedor(TipoProvedor tipo, String nome, Boolean habilitado, String baseUrl, String apiKey,
                        List<String> modelos, Boolean maxCompletionTokens, Boolean aceitaTemperatura,
                        Duration readTimeout) {
            this(tipo, nome, habilitado, baseUrl, apiKey, modelos, maxCompletionTokens, aceitaTemperatura,
                    readTimeout, null, null, null);
        }

        /** Habilitado e, se o tipo pede, com chave preenchida. */
        public boolean disponivel() {
            return !Boolean.FALSE.equals(habilitado) && (!tipo.exigeApiKey() || StringUtils.hasText(apiKey));
        }

        /** A temperatura portável chega ao modelo? O yaml manda; sem valor, vale o padrão do tipo. */
        public boolean temperaturaAceita() {
            return aceitaTemperatura != null ? aceitaTemperatura : tipo.aceitaTemperatura();
        }

        public String modeloPadrao() {
            return modelos.isEmpty() ? null : modelos.getFirst();
        }
    }

    /**
     * Modelos de mídia de um provedor ({@code lab.ai.provedores.<id>.midia}). O 1º de cada lista é o padrão.
     */
    public record Midia(List<String> imagem, List<String> fala, List<String> transcricao) {

        public static final Midia NENHUMA = new Midia(null, null, null);

        public Midia {
            imagem = imagem == null ? List.of() : List.copyOf(imagem);
            fala = fala == null ? List.of() : List.copyOf(fala);
            transcricao = transcricao == null ? List.of() : List.copyOf(transcricao);
        }

        public List<String> modelos(CapacidadeMidia capacidade) {
            return switch (capacidade) {
                case IMAGEM -> imagem;
                case FALA -> fala;
                case TRANSCRICAO -> transcricao;
            };
        }
    }
}
