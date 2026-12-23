package com.gervasiodbjr.springailab.agente;

import com.gervasiodbjr.springailab.chat.RespostaChat;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.ferramentas.AprovacaoService.ChamadaPendente;
import com.gervasiodbjr.springailab.ferramentas.AprovacaoService.Decisao;
import com.gervasiodbjr.springailab.ferramentas.AprovacaoService.Passo;
import com.gervasiodbjr.springailab.ferramentas.FerramentasLab;
import com.gervasiodbjr.springailab.ferramentas.GravadorFerramentas;
import com.gervasiodbjr.springailab.ferramentas.GravadorFerramentas.ChamadaFerramenta;
import com.gervasiodbjr.springailab.ferramentas.LivroDeOrdens;
import com.gervasiodbjr.springailab.ferramentas.LivroDeOrdens.Ordem;
import com.gervasiodbjr.springailab.ferramentas.OrdensLab;
import com.gervasiodbjr.springailab.mcp.McpClienteService;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.rag.RagService;
import com.gervasiodbjr.springailab.rag.RagService.Consulta;
import com.gervasiodbjr.springailab.rag.RagService.Trecho;
import com.gervasiodbjr.springailab.sessoes.ConversasService;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallConfirmationPolicy;
import org.springframework.ai.model.tool.ToolCallDecision;
import org.springframework.ai.model.tool.ToolCallDecisions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Módulo 23 — o agente da administradora: junta o que os módulos anteriores mostraram separados, num fluxo só.
 * <ol>
 *   <li><strong>Session API</strong> (9): a conversa mora numa sessão; cada turno carrega o histórico ativo e grava
 *       a pergunta e a resposta ao terminar.</li>
 *   <li><strong>RAG</strong> (12): os trechos dos regulamentos mais próximos da pergunta entram no system prompt.</li>
 *   <li><strong>MCP</strong> (19 e 20): as consultas (fundos, cotação, posição) chegam por um servidor MCP, o do
 *       próprio Lab, como se fosse de terceiros.</li>
 *   <li><strong>Tool com confirmação</strong> (8): {@code emitirOrdem} e {@code cancelarOrdem} só rodam depois de
 *       uma pessoa aprovar; o fluxo pausa e continua em outra requisição.</li>
 * </ol>
 * Só a pergunta e a resposta final entram na sessão: as chamadas de tool de um turno não são gravadas.
 */
@Service
public class AgenteService {

    static final int MAX_TOKENS = 2048;
    static final Duration VALIDADE = Duration.ofMinutes(30);
    static final String CONEXAO_MCP = "lab-local";

    /** O prompt de sistema do agente; método, não constante, para resolver o idioma da requisição. */
    static String system() {
        return Idioma.t("""
                Você é o agente da Lab DTVM, uma administradora de fundos fictícia. Atende cotistas em português, com \
                respostas curtas. Regras:
                - Dúvidas sobre regras dos fundos (taxas, prazos, riscos, política): responda só com os trechos dos \
                regulamentos abaixo e cite o fundo. Se os trechos não cobrem a pergunta, diga que não sabe.
                - Números de cotas, fundos e posições: use as ferramentas, não invente valores.
                - Aplicações e resgates: só emita a ordem quando o cliente, o fundo, o tipo e o valor estiverem claros. \
                A emissão depende da aprovação de uma pessoa; se for recusada, explique sem insistir.
                - Use o que o usuário já disse na conversa.""", """
                You are the agent of Lab DTVM, a fictitious fund administrator. You serve unitholders in English, with \
                short answers. Rules:
                - Questions about fund rules (fees, deadlines, risks, policy): answer only with the excerpts from the \
                fund rules below and cite the fund. If the excerpts do not cover the question, say you do not know.
                - Share counts, funds and positions: use the tools, do not invent values.
                - Investments and redemptions: only issue the order when the client, the fund, the type and the amount \
                are clear. Issuing depends on a person's approval; if it is declined, explain without insisting.
                - Use what the user has already said in the conversation.""");
    }

    private final ProvedoresIA provedores;
    private final RagService rag;
    private final SessionService sessoes;
    private final ConversasService conversas;
    private final McpClienteService mcp;
    private final LivroDeOrdens livro;
    private final Map<String, Pendencia> pendencias = new ConcurrentHashMap<>();

    public AgenteService(ProvedoresIA provedores, RagService rag, SessionService sessoes, ConversasService conversas,
                         McpClienteService mcp, LivroDeOrdens livro) {
        this.provedores = provedores;
        this.rag = rag;
        this.sessoes = sessoes;
        this.conversas = conversas;
        this.mcp = mcp;
        this.livro = livro;
    }

    /**
     * @param sessaoId   vazio cria a sessão
     * @param provedorEmbedding vazio desliga o RAG
     * @param usarMcp    consultas pelo servidor MCP do Lab; desligado (ou indisponível), usa as mesmas tools direto
     */
    public record Pedido(String sessaoId, String mensagem, String provedorEmbedding, String modeloEmbedding,
                         boolean usarMcp) {
        public Pedido {
            if (!StringUtils.hasText(mensagem)) {
                throw new IllegalArgumentException(Idioma.t("Escreva a mensagem.", "Write the message."));
            }
        }
    }

    public record Resultado(String sessaoId, boolean sessaoNova, String idPendencia, List<ChamadaPendente> chamadas,
                            String textoParcial, RespostaChat resposta, List<Passo> passos,
                            List<ChamadaFerramenta> executadas, List<String> avisos) {
        public boolean pausado() {
            return idPendencia != null;
        }
    }

    public List<Ordem> ordens() {
        return livro.todas();
    }

    public void limparOrdens() {
        livro.limpar();
    }

    // ------------------------------------------------------------------------------------------------------------
    // um turno
    // ------------------------------------------------------------------------------------------------------------

    public Resultado enviar(String provedor, String modelo, Pedido pedido) {
        purgarVencidas();
        List<Passo> passos = new ArrayList<>();
        List<String> avisos = new ArrayList<>();

        boolean nova = !StringUtils.hasText(pedido.sessaoId());
        String sessaoId = nova ? conversas.criar(titulo(pedido.mensagem()), provedor, modelo).id() : pedido.sessaoId();
        if (sessoes.findById(sessaoId) == null) {
            throw new IllegalArgumentException(Idioma.t("Sessão não encontrada: ", "Session not found: ") + sessaoId);
        }
        List<Message> historico = sessoes.getActiveMessages(sessaoId);
        passos.add(new Passo("sessao",
                nova ? Idioma.t("Sessão criada", "Session created") : Idioma.t("Sessão retomada", "Session resumed"),
                historico.size() + Idioma.t(" mensagem(ns) no histórico ativo", " message(s) in the active history")));
        passos.add(new Passo("pergunta", Idioma.t("Mensagem", "Message"), pedido.mensagem()));

        String contextoRag = "";
        if (StringUtils.hasText(pedido.provedorEmbedding())) {
            try {
                List<Trecho> trechos = rag.buscar(pedido.provedorEmbedding(), pedido.modeloEmbedding(),
                        new Consulta(pedido.mensagem(), 3, 0, null)).trechos();
                contextoRag = formatar(trechos);
                passos.add(new Passo("rag", Idioma.t("RAG: " + trechos.size() + " trecho(s) dos regulamentos",
                        "RAG: " + trechos.size() + " excerpt(s) from the fund rules"),
                        trechos.stream().map(t -> "[" + t.metadados().getOrDefault("fundo", "?") + " · cap. "
                                + t.metadados().getOrDefault("capitulo", "?") + (t.score() == null ? "" : String.format(" · %.2f", t.score()))
                                + "] " + resumir(t.texto())).reduce((a, b) -> a + "\n" + b).orElse("")));
            } catch (RuntimeException e) {
                avisos.add(Idioma.t("RAG indisponível, o agente seguiu sem os regulamentos: ",
                        "RAG unavailable, the agent continued without the fund rules: ") + mensagem(e));
            }
        }

        List<Message> conversa = new ArrayList<>();
        conversa.add(new SystemMessage(system() + (contextoRag.isEmpty() ? "" : Idioma.t("\n\nTrechos dos regulamentos:\n",
                "\n\nFund rule excerpts:\n") + contextoRag)));
        conversa.addAll(historico);
        conversa.add(new UserMessage(pedido.mensagem()));

        Contexto contexto = new Contexto(pedido.usarMcp(), avisos);
        return rodar(provedor, modelo, sessaoId, nova, pedido.mensagem(), pedido.usarMcp(), contexto, conversa, passos, avisos);
    }

    /** Aplica as decisões a uma pendência e continua o turno. A chamada sem decisão é recusada. */
    public Resultado decidir(String idPendencia, Map<String, Decisao> decisoes) {
        Pendencia pendencia = idPendencia == null ? null : pendencias.remove(idPendencia);
        if (pendencia == null) {
            throw new IllegalArgumentException(Idioma.t("Pendência não encontrada: já foi decidida ou expirou.",
                    "Pending request not found: it was already decided or expired."));
        }
        List<Passo> passos = new ArrayList<>(pendencia.passos());
        List<String> avisos = new ArrayList<>();
        AssistantMessage pausada = pendencia.resposta().getResult().getOutput();
        List<String> chaves = ToolCallDecisions.toolCallKeys(pausada);
        List<ToolCallDecision> lista = new ArrayList<>();
        for (int i = 0; i < chaves.size(); i++) {
            String chave = chaves.get(i);
            String nome = pausada.getToolCalls().get(i).name() + " (" + pausada.getToolCalls().get(i).arguments() + ")";
            Decisao decisao = decisoes.get(chave);
            if (decisao != null && decisao.aprovar()) {
                lista.add(ToolCallDecision.allow(chave));
                passos.add(new Passo("aprovada", Idioma.t("Você aprovou ", "You approved ") + nome, ""));
            } else {
                String motivo = decisao == null ? "" : decisao.motivo();
                lista.add(StringUtils.hasText(motivo) ? ToolCallDecision.deny(chave, motivo) : ToolCallDecision.deny(chave));
                passos.add(new Passo("recusada", Idioma.t("Você recusou ", "You declined ") + nome,
                        StringUtils.hasText(motivo) ? motivo : ToolCallDecision.DEFAULT_DENY_MESSAGE));
            }
        }
        Contexto contexto = new Contexto(pendencia.usarMcp(), avisos);
        ToolCallingChatOptions opcoes = ToolCallingChatOptions.builder().toolCallbacks(contexto.callbacks()).build();
        ToolExecutionResult execucao = contexto.gerente().executeToolCalls(new Prompt(pendencia.conversa(), opcoes),
                pendencia.resposta(), new ToolCallDecisions(lista));
        return rodar(pendencia.provedor(), pendencia.modelo(), pendencia.sessaoId(), pendencia.sessaoNova(),
                pendencia.mensagem(), pendencia.usarMcp(), contexto, execucao.conversationHistory(), passos, avisos);
    }

    private Resultado rodar(String provedor, String modelo, String sessaoId, boolean nova, String mensagem,
                            boolean usarMcp, Contexto contexto, List<Message> conversa, List<Passo> passos,
                            List<String> avisos) {
        ChatClient client = provedores.chatClientBuilder(provedor, modelo)
                .defaultToolCallbacks(contexto.callbacks())
                .defaultAdvisors(ToolCallingAdvisor.builder().toolCallingManager(contexto.gerente()).build())
                .build();
        long inicio = System.nanoTime();
        ChatResponse resposta = client.prompt()
                .messages(conversa)
                .options(provedores.opcoes(provedor, null, MAX_TOKENS))
                .call().chatResponse();
        long latencia = (System.nanoTime() - inicio) / 1_000_000;

        List<ChamadaFerramenta> executadas = contexto.gravador().chamadas();
        for (ChamadaFerramenta c : executadas) {
            passos.add(new Passo(c.ok() ? "executada" : "erro",
                    Idioma.t("Executou ", "Ran ") + c.nome() + " (" + contexto.origem(c.nome()) + ")",
                    c.argumentos() + "  →  " + (c.ok() ? c.resultado() : c.erro())));
        }

        if (ToolCallDecisions.isAwaitingDecision(resposta)) {
            AssistantMessage pausada = resposta.getResult().getOutput();
            List<String> aguardando = ToolCallDecisions.awaitingDecision(resposta);
            List<String> chaves = ToolCallDecisions.toolCallKeys(pausada);
            List<ChamadaPendente> chamadas = new ArrayList<>();
            for (int i = 0; i < chaves.size(); i++) {
                AssistantMessage.ToolCall chamada = pausada.getToolCalls().get(i);
                chamadas.add(new ChamadaPendente(chaves.get(i), chamada.name(), chamada.arguments(),
                        aguardando.contains(chaves.get(i))));
            }
            String id = UUID.randomUUID().toString();
            passos.add(new Passo("pausa",
                    Idioma.t("Pausa: " + chamadas.size() + " chamada(s) à espera de decisão",
                            "Pause: " + chamadas.size() + " call(s) awaiting decision"),
                    Idioma.t("Nada foi executado nesta resposta do modelo. A sessão só recebe o turno quando ele terminar.",
                            "Nothing was executed in this model response. The session only receives the turn when it finishes.")));
            pendencias.put(id, new Pendencia(id, provedor, modelo, sessaoId, nova, mensagem, usarMcp, conversa, resposta,
                    List.copyOf(passos), Instant.now()));
            return new Resultado(sessaoId, nova, id, chamadas, pausada.getText(), null, List.copyOf(passos), executadas,
                    List.copyOf(avisos));
        }

        RespostaChat respostaChat = RespostaChat.de(resposta, latencia);
        passos.add(new Passo("resposta", Idioma.t("Resposta do agente", "Agent reply"), respostaChat.texto()));
        if (StringUtils.hasText(respostaChat.texto())) {
            sessoes.appendMessage(sessaoId, new UserMessage(mensagem));
            sessoes.appendMessage(sessaoId, new AssistantMessage(respostaChat.texto()));
            passos.add(new Passo("sessao", Idioma.t("Turno gravado na sessão", "Turn saved to the session"),
                    Idioma.t("pergunta e resposta; ", "question and reply; ")
                    + sessoes.getActiveMessages(sessaoId).size()
                    + Idioma.t(" mensagem(ns) ativas agora", " message(s) active now")));
        } else {
            avisos.add(Idioma.t("O modelo respondeu vazio: o turno não foi gravado na sessão.",
                    "The model replied empty: the turn was not saved to the session."));
        }
        return new Resultado(sessaoId, nova, null, List.of(), "", respostaChat, List.copyOf(passos), executadas,
                List.copyOf(avisos));
    }

    // ------------------------------------------------------------------------------------------------------------
    // ferramentas
    // ------------------------------------------------------------------------------------------------------------

    /** Ferramentas, gravador e gerente de um turno (o gerente carrega a política de confirmação). */
    private final class Contexto {
        private final GravadorFerramentas gravador = new GravadorFerramentas();
        private final Map<String, String> origens = new java.util.HashMap<>();
        private final List<ToolCallback> callbacks = new ArrayList<>();
        private final ToolCallingManager gerente;

        Contexto(boolean usarMcp, List<String> avisos) {
            List<ToolCallback> leitura = new ArrayList<>();
            String origemLeitura = Idioma.t("tool local", "local tool");
            if (usarMcp) {
                try {
                    leitura.addAll(mcp.ferramentas(CONEXAO_MCP, Set.of()));
                    origemLeitura = "MCP " + CONEXAO_MCP;
                } catch (RuntimeException e) {
                    avisos.add(Idioma.t("MCP indisponível (", "MCP unavailable (") + mensagem(e)
                            + Idioma.t("): as consultas rodaram como tools locais.",
                                    "): the queries ran as local tools."));
                }
            }
            if (leitura.isEmpty()) {
                leitura.addAll(Arrays.asList(ToolCallbacks.from(new FerramentasLab())));
            }
            for (ToolCallback cb : leitura) {
                origens.put(cb.getToolDefinition().name(), origemLeitura);
                callbacks.add(gravador.embrulhar(cb));
            }
            for (ToolCallback cb : ToolCallbacks.from(new OrdensLab(livro))) {
                origens.put(cb.getToolDefinition().name(), cb.getToolMetadata().requiresConfirmation()
                        ? Idioma.t("tool local, exige aprovação", "local tool, requires approval")
                        : Idioma.t("tool local", "local tool"));
                callbacks.add(gravador.embrulhar(cb));
            }
            this.gerente = ToolCallingManager.builder()
                    .toolCallConfirmationPolicy(ToolCallConfirmationPolicy.fromToolMetadata()).build();
        }

        GravadorFerramentas gravador() {
            return gravador;
        }

        List<ToolCallback> callbacks() {
            return callbacks;
        }

        ToolCallingManager gerente() {
            return gerente;
        }

        String origem(String nome) {
            return origens.getOrDefault(nome, "tool");
        }
    }

    /** O que o app guarda entre o pedido e a decisão. */
    record Pendencia(String id, String provedor, String modelo, String sessaoId, boolean sessaoNova, String mensagem,
                     boolean usarMcp, List<Message> conversa, ChatResponse resposta, List<Passo> passos,
                     Instant criadaEm) {
    }

    private void purgarVencidas() {
        Instant limite = Instant.now().minus(VALIDADE);
        pendencias.values().removeIf(p -> p.criadaEm().isBefore(limite));
    }

    static String formatar(List<Trecho> trechos) {
        StringBuilder sb = new StringBuilder();
        for (Trecho t : trechos) {
            sb.append("- [").append(t.metadados().getOrDefault("fundo", "?")).append(", ")
                    .append(t.metadados().getOrDefault("titulo_capitulo", "")).append("] ").append(t.texto()).append('\n');
        }
        return sb.toString().strip();
    }

    private static String titulo(String mensagem) {
        String limpa = mensagem.strip().replaceAll("\\s+", " ");
        return limpa.length() > 40 ? limpa.substring(0, 40) + "…" : limpa;
    }

    private static String resumir(String texto) {
        String limpo = texto.replaceAll("\\s+", " ").strip();
        return limpo.length() > 140 ? limpo.substring(0, 140) + "…" : limpo;
    }

    private static String mensagem(Throwable e) {
        Throwable raiz = e;
        while (raiz.getCause() != null && raiz.getCause() != raiz) {
            raiz = raiz.getCause();
        }
        String texto = raiz.getMessage() == null ? raiz.getClass().getSimpleName() : raiz.getMessage();
        return texto.length() > 200 ? texto.substring(0, 200) + "…" : texto;
    }
}
