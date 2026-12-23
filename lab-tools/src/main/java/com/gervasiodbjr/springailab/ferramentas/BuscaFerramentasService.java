package com.gervasiodbjr.springailab.ferramentas;

import com.gervasiodbjr.springailab.chat.GravadorChatModel;
import com.gervasiodbjr.springailab.chat.GravadorChatModel.Chamada;
import com.gervasiodbjr.springailab.chat.RespostaChat;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.ferramentas.GravadorBuscas.Busca;
import com.gervasiodbjr.springailab.ferramentas.GravadorFerramentas.ChamadaFerramenta;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.client.advisor.api.MemoryAdvisor;
import org.springframework.ai.chat.client.advisor.toolsearch.ToolSearchToolCallingAdvisor;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.toolsearch.ToolIndex;
import org.springframework.ai.tool.toolsearch.index.lucene.LuceneToolIndex;
import org.springframework.ai.tool.toolsearch.index.regex.RegexToolIndex;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Módulo 7 — Tool Search.
 * <p>
 * Com dezenas de ferramentas, mandar todas a cada rodada gasta tokens e confunde o modelo. O
 * {@link ToolSearchToolCallingAdvisor} troca o {@code ToolCallingAdvisor} padrão: indexa as ferramentas num
 * {@link ToolIndex} e manda ao modelo só uma, a {@code toolSearchTool}. O modelo busca por palavras-chave, o advisor
 * acrescenta à próxima rodada só as ferramentas encontradas, e o loop segue como no módulo 6.
 * <p>
 * Para comparar, {@link Modo#TODAS} usa o {@link ToolCallingAdvisor} comum com o catálogo inteiro. O ChatModel vai
 * embrulhado num {@link GravadorChatModel}: cada rodada (cada ida ao provedor) mostra as ferramentas enviadas e os
 * tokens de prompt.
 */
@Service
public class BuscaFerramentasService {

    static final int MAX_TOKENS = 2048;
    static final int MAX_RESULTADOS = 5;

    /** Instrução de sistema, em método: o idioma é escolhido por requisição. */
    static String system() {
        return Idioma.t("""
                Você é o assistente da Lab DTVM, uma administradora de fundos fictícia. Para dados de fundos, clientes, \
                operações, impostos, regulamentação, mercado e atendimento, use as ferramentas disponíveis: não invente \
                dados. Se nenhuma ferramenta servir, diga isso. Responda em português, de forma curta.""", """
                You are the assistant of Lab DTVM, a fictitious fund administrator. For data on funds, clients, \
                operations, taxes, regulation, market and customer service, use the available tools: do not invent \
                data. If no tool fits, say so. Answer in English, briefly.""");
    }

    private final ProvedoresIA provedores;

    public BuscaFerramentasService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    public enum Modo {
        /** ToolSearchToolCallingAdvisor: o modelo descobre as ferramentas por busca. */
        BUSCA,
        /** ToolCallingAdvisor comum: todas as ferramentas em toda rodada. */
        TODAS
    }

    public enum TipoIndice {
        /** Palavras da busca como expressão regular, sem nenhuma dependência. */
        REGEX,
        /** Índice Lucene, com pontuação por relevância. */
        LUCENE
    }

    public record Item(String nome, String categoria, String descricao, boolean real) {
    }

    /** O catálogo inteiro, para mostrar na tela. */
    public List<Item> catalogo() {
        return CatalogoFerramentas.todas().stream()
                .map(cb -> new Item(cb.getToolDefinition().name(), CatalogoFerramentas.categoria(cb.getToolDefinition().name()),
                        cb.getToolDefinition().description(), CatalogoFerramentas.real(cb.getToolDefinition().name())))
                .sorted(java.util.Comparator.comparing(Item::categoria).thenComparing(Item::nome))
                .toList();
    }

    public Execucao executar(String provedor, String modelo, Pedido pedido) {
        GravadorChatModel gravadorModelo = new GravadorChatModel(provedores.chatModel(provedor, modelo));
        GravadorFerramentas gravadorFerramentas = new GravadorFerramentas();
        List<ToolCallback> callbacks = CatalogoFerramentas.todas().stream().map(gravadorFerramentas::embrulhar).toList();

        GravadorBuscas gravadorBuscas = null;
        ToolIndex indice = null;
        Advisor advisor;
        if (pedido.modo() == Modo.BUSCA) {
            indice = pedido.indice() == TipoIndice.LUCENE ? new LuceneToolIndex() : new RegexToolIndex();
            gravadorBuscas = new GravadorBuscas(indice);
            advisor = ToolSearchToolCallingAdvisor.builder().toolIndex(gravadorBuscas).maxResults(MAX_RESULTADOS).build();
        } else {
            advisor = ToolCallingAdvisor.builder().build();
        }

        try {
            ChatClient client = ChatClient.builder(gravadorModelo)
                    .defaultToolCallbacks(callbacks)
                    .defaultAdvisors(advisor)
                    .build();
            long inicio = System.nanoTime();
            ChatResponse resposta = client.prompt()
                    .system(system())
                    .user(pedido.pergunta())
                    .options(provedores.opcoes(provedor, null, MAX_TOKENS))
                    // O ToolSearchToolCallingAdvisor exige um id de sessão: é nele que guarda as ferramentas descobertas.
                    .advisors(a -> a.param(MemoryAdvisor.CONVERSATION_ID, UUID.randomUUID().toString()))
                    .call().chatResponse();
            long latencia = (System.nanoTime() - inicio) / 1_000_000;

            List<Rodada> rodadas = rodadas(gravadorModelo.chamadas());
            int tokensPrompt = rodadas.stream().mapToInt(r -> r.tokensPrompt() == null ? 0 : r.tokensPrompt()).sum();
            int tokensResposta = rodadas.stream().mapToInt(r -> r.tokensResposta() == null ? 0 : r.tokensResposta()).sum();
            List<String> avisos = new ArrayList<>();
            List<Busca> buscas = gravadorBuscas == null ? List.of() : gravadorBuscas.buscas();
            if (pedido.modo() == Modo.BUSCA && buscas.isEmpty()) {
                avisos.add(Idioma.t("O modelo não usou a toolSearchTool. Modelos pequenos às vezes ignoram as ferramentas; "
                           + "tente um modelo maior.",
                           "The model did not use the toolSearchTool. Small models sometimes ignore the tools; "
                           + "try a bigger model."));
            }
            if (pedido.modo() == Modo.BUSCA && !buscas.isEmpty() && buscas.stream().allMatch(b -> b.encontradas().isEmpty())) {
                avisos.add(Idioma.t("A busca não encontrou nenhuma ferramenta: sem elas, o modelo responde só com o que sabe.",
                        "The search found no tool: without them, the model answers only with what it knows."));
            }
            return new Execucao(pedido.modo(), pedido.modo() == Modo.BUSCA ? pedido.indice() : null, callbacks.size(),
                    RespostaChat.de(resposta, latencia), rodadas, buscas, gravadorFerramentas.chamadas(),
                    tokensPrompt, tokensResposta, avisos);
        } finally {
            if (indice instanceof java.io.Closeable fechavel) {
                try {
                    fechavel.close();
                } catch (IOException ignorado) {
                    // índice em memória: nada a perder
                }
            }
        }
    }

    /** Roda os dois modos com a mesma pergunta, para comparar os tokens. */
    public List<Execucao> comparar(String provedor, String modelo, Pedido pedido) {
        return List.of(executar(provedor, modelo, pedido.comModo(Modo.BUSCA)),
                executar(provedor, modelo, pedido.comModo(Modo.TODAS)));
    }

    /** Cada chamada ao ChatModel é uma rodada: as ferramentas nas opções são as que o modelo viu. */
    private static List<Rodada> rodadas(List<Chamada> chamadas) {
        List<Rodada> rodadas = new ArrayList<>();
        int numero = 1;
        for (Chamada chamada : chamadas) {
            List<String> enviadas = chamada.prompt().getOptions() instanceof ToolCallingChatOptions opcoes
                    ? opcoes.getToolCallbacks().stream().map(cb -> cb.getToolDefinition().name()).sorted().toList()
                    : List.of();
            ChatResponse resposta = chamada.resposta();
            Usage uso = resposta == null || resposta.getMetadata() == null ? null : resposta.getMetadata().getUsage();
            List<String> pedidas = resposta == null || resposta.getResult() == null ? List.of()
                    : resposta.getResult().getOutput().getToolCalls().stream().map(t -> t.name()).toList();
            rodadas.add(new Rodada(numero++, enviadas, pedidas, uso == null ? null : uso.getPromptTokens(),
                    uso == null ? null : uso.getCompletionTokens(), chamada.latenciaMs()));
        }
        return rodadas;
    }

    /**
     * @param ferramentasEnviadas nomes das ferramentas que foram na requisição desta rodada
     * @param ferramentasPedidas  ferramentas que o modelo pediu em resposta (vazio na rodada final, que traz o texto)
     */
    public record Rodada(int numero, List<String> ferramentasEnviadas, List<String> ferramentasPedidas,
                         Integer tokensPrompt, Integer tokensResposta, long latenciaMs) {
    }

    public record Pedido(String pergunta, Modo modo, TipoIndice indice) {

        public Pedido {
            if (!StringUtils.hasText(pergunta)) {
                throw new IllegalArgumentException(Idioma.t("Escreva uma pergunta.", "Write a question."));
            }
            modo = modo == null ? Modo.BUSCA : modo;
            indice = indice == null ? TipoIndice.REGEX : indice;
        }

        Pedido comModo(Modo novo) {
            return new Pedido(pergunta, novo, indice);
        }
    }

    public record Execucao(Modo modo, TipoIndice indice, int totalFerramentas, RespostaChat resposta,
                           List<Rodada> rodadas, List<Busca> buscas, List<ChamadaFerramenta> chamadas,
                           int tokensPromptTotal, int tokensRespostaTotal, List<String> avisos) {
    }
}
