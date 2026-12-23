package com.gervasiodbjr.springailab.ferramentas;

import com.gervasiodbjr.springailab.chat.RespostaChat;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.ferramentas.GravadorFerramentas.ChamadaFerramenta;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Módulo 6 — Tool Calling.
 * <p>
 * Fluxo, por trás de um {@code .call()}: o ChatClient manda ao modelo o prompt e a lista de ferramentas (nome,
 * descrição, JSON Schema). Se o modelo responde com um pedido de chamada em vez de texto, o {@code ChatModel} executa
 * a {@link ToolCallback} correspondente, acrescenta o resultado à conversa e chama o modelo de novo, até vir texto.
 * <p>
 * O Lab registra as ferramentas de {@link FerramentasLab} com {@code .toolCallbacks(...)} (também há
 * {@code .tools(objeto)}, que faz o mesmo {@code ToolCallbacks.from} por dentro) e embrulha cada uma num
 * {@link GravadorFerramentas} para mostrar a timeline.
 */
@Service
public class FerramentasService {

    /** Cada rodada com ferramenta gasta tokens; modelos que "pensam" gastam mais ainda. */
    static final int MAX_TOKENS = 2048;

    /** Instrução de sistema, em método: o idioma é escolhido por requisição. */
    static String system() {
        return Idioma.t("""
                Você é o assistente da Lab DTVM, uma administradora de fundos fictícia. Para valores de cota, \
                patrimônio e posições de clientes, use as ferramentas disponíveis: não invente números. \
                Se não houver ferramenta para responder, diga isso. Responda em português, de forma curta.""", """
                You are the assistant of Lab DTVM, a fictitious fund administrator. For unit prices, \
                net assets and client positions, use the available tools: do not invent numbers. \
                If there is no tool to answer, say so. Answer in English, briefly.""");
    }

    private final ProvedoresIA provedores;

    public FerramentasService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    /** As ferramentas como o modelo as enxerga: nome, descrição e JSON Schema dos parâmetros. */
    public List<Definicao> catalogo() {
        return Arrays.stream(ToolCallbacks.from(new FerramentasLab()))
                .map(cb -> new Definicao(cb.getToolDefinition().name(), cb.getToolDefinition().description(),
                        cb.getToolDefinition().inputSchema(), cb.getToolMetadata().returnDirect()))
                .sorted(java.util.Comparator.comparing(Definicao::nome))   // a reflexão não garante a ordem dos métodos
                .toList();
    }

    public Execucao executar(String provedor, String modelo, Pedido pedido) {
        GravadorFerramentas gravador = new GravadorFerramentas();
        List<String> avisos = new ArrayList<>();
        // Um método com parâmetro ToolContext exige o contexto: sem .toolContext(...), o Spring AI lança
        // IllegalArgumentException em vez de devolver o erro ao modelo. Sem cliente logado, a tool nem é registrada.
        boolean semMinhaPosicao = !pedido.temClienteLogado() && pedido.ferramentas().contains("minhaPosicao");
        if (semMinhaPosicao) {
            avisos.add(Idioma.t("minhaPosicao não foi registrada: sem cliente logado não há ToolContext, e o Spring AI recusa "
                       + "a chamada de um método que exige ToolContext sem ele.",
                       "minhaPosicao was not registered: without a logged-in client there is no ToolContext, and Spring AI refuses "
                       + "the call of a method that requires a ToolContext without one."));
        }
        List<ToolCallback> callbacks = Arrays.stream(ToolCallbacks.from(new FerramentasLab()))
                .filter(cb -> pedido.ferramentas().contains(cb.getToolDefinition().name()))
                .filter(cb -> !(semMinhaPosicao && cb.getToolDefinition().name().equals("minhaPosicao")))
                .map(gravador::embrulhar)
                .toList();

        ChatClient.ChatClientRequestSpec spec = provedores.chatClientBuilder(provedor, modelo).build()
                .prompt()
                .system(system())
                .user(pedido.pergunta())
                .options(provedores.opcoes(provedor, null, MAX_TOKENS));
        if (!callbacks.isEmpty()) {
            spec = spec.toolCallbacks(callbacks);
        }
        if (pedido.temClienteLogado()) {
            spec = spec.toolContext(Map.of(FerramentasLab.CODIGO_CLIENTE, pedido.clienteLogado()));
        }

        long inicio = System.nanoTime();
        ChatResponse resposta = spec.call().chatResponse();
        RespostaChat respostaChat = RespostaChat.de(resposta, (System.nanoTime() - inicio) / 1_000_000);

        List<ChamadaFerramenta> chamadas = gravador.chamadas();
        if (callbacks.isEmpty()) {
            avisos.add(Idioma.t("Nenhuma ferramenta registrada: o modelo respondeu só com o que sabe.",
                    "No tool registered: the model answered only with what it knows."));
        } else if (chamadas.isEmpty()) {
            avisos.add(Idioma.t("O modelo não chamou nenhuma ferramenta. Modelos pequenos às vezes ignoram as tools; "
                       + "tente um modelo maior ou pergunte de forma mais direta.",
                       "The model did not call any tool. Small models sometimes ignore the tools; "
                       + "try a bigger model or ask more directly."));
        }
        if (pedido.temClienteLogado() && !pedido.ferramentas().contains("minhaPosicao")) {
            avisos.add(Idioma.t("Há cliente logado no ToolContext, mas minhaPosicao não está marcada: ninguém vai ler esse dado.",
                    "There is a logged-in client in the ToolContext, but minhaPosicao is not ticked: nobody will read this data."));
        }
        return new Execucao(respostaChat, chamadas, avisos);
    }

    public record Definicao(String nome, String descricao, String inputSchema, boolean returnDirect) {
    }

    /**
     * @param ferramentas  nomes das ferramentas registradas nesta chamada
     * @param clienteLogado vai no {@code ToolContext}; vazio = ninguém logado
     */
    public record Pedido(String pergunta, Set<String> ferramentas, String clienteLogado) {

        public Pedido {
            if (!StringUtils.hasText(pergunta)) {
                throw new IllegalArgumentException(Idioma.t("Escreva uma pergunta.", "Write a question."));
            }
            ferramentas = ferramentas == null ? Set.of() : Set.copyOf(ferramentas);
            clienteLogado = clienteLogado == null ? "" : clienteLogado.strip();
        }

        boolean temClienteLogado() {
            return !clienteLogado.isEmpty();
        }
    }

    public record Execucao(RespostaChat resposta, List<ChamadaFerramenta> chamadas, List<String> avisos) {
    }
}
