package com.gervasiodbjr.springailab.sessoes;

import com.gervasiodbjr.springailab.chat.GravadorChatModel;
import com.gervasiodbjr.springailab.chat.RespostaChat;
import com.gervasiodbjr.springailab.ferramentas.GravadorFerramentas;
import com.gervasiodbjr.springailab.ferramentas.GravadorFerramentas.ChamadaFerramenta;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.session.CreateSessionRequest;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.EventQuery;
import org.springframework.ai.session.EventType;
import org.springframework.ai.session.Session;
import org.springframework.ai.session.SessionAttributes;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.compaction.ChatModelSummarizer;
import org.springframework.ai.session.compaction.CompactionBoundary;
import org.springframework.ai.session.compaction.CompactionResult;
import org.springframework.ai.session.compaction.CompactionStrategy;
import org.springframework.ai.session.compaction.EventText;
import org.springframework.ai.session.compaction.TurnCountTrigger;
import org.springframework.ai.session.compaction.WindowCompactionStrategy;
import org.springframework.ai.session.tool.SessionRecallTools;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Módulo 9 — Session API (a substituta do {@code ChatMemory} da 1.x).
 * <p>
 * A diferença de modelo mental: o {@code ChatMemory} guardava uma <b>lista de mensagens</b> por conversa e cortava
 * quando passava do limite. A Session API guarda um <b>log de eventos append-only</b> por sessão. Nada é apagado: a
 * compaction acrescenta um evento de fronteira ({@code COMPACTION}) que define a <i>visão ativa</i> (o que vai no
 * prompt), e os eventos cobertos continuam no log, disponíveis para busca. Isso dá três ferramentas que o
 * {@code ChatMemory} não tinha:
 * <ul>
 *   <li><b>visão ativa × log completo</b>: o prompt usa a primeira, a auditoria e o recall usam o segundo;</li>
 *   <li><b>compaction</b>: por janela de turnos (descarta) ou com resumo feito pelo modelo (substitui);</li>
 *   <li><b>recall</b>: a ferramenta {@code conversation_search} deixa o modelo achar o que saiu da visão.</li>
 * </ul>
 * Os advisors são dois: {@code SessionTurnAdvisor} (uma vez por chamada: cria a sessão, dispara a compaction) e
 * {@code SessionMemoryAdvisor} (uma vez por rodada do modelo: monta o histórico e grava as mensagens).
 */
@Service
public class ConversasService {

    static final int MAX_TOKENS = 1024;
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss").withZone(ZoneId.systemDefault());

    static final String SYSTEM = """
            Você é o assistente de relacionamento da Lab DTVM, uma administradora de fundos fictícia. Responda em \
            português, em poucas frases. Use o que o usuário já disse na conversa.""";

    /** Só entra no system prompt quando a ferramenta de recall está registrada: citar uma tool que não existe confunde o modelo. */
    static final String DICA_RECALL = """
             Se o usuário citar algo que você não vê mais no histórico, procure com a ferramenta conversation_search \
            antes de dizer que não sabe.""";

    static final String SYSTEM_EN = """
            You are the relationship assistant of Lab DTVM, a fictitious fund administrator. Answer in English, \
            in a few sentences. Use what the user has already said in the conversation.""";

    static final String DICA_RECALL_EN = """
             If the user mentions something you no longer see in the history, search with the conversation_search tool \
            before saying you don't know.""";

    private final ProvedoresIA provedores;
    private final SessionService sessoes;

    public ConversasService(ProvedoresIA provedores, SessionService sessoes) {
        this.provedores = provedores;
        this.sessoes = sessoes;
    }

    /** Como a sessão é compactada depois de uma chamada. */
    public enum Compactacao {
        /** O log só cresce e o prompt leva a conversa inteira. */
        NENHUMA,
        /** {@code WindowCompactionStrategy} sem resumidor: os turnos antigos saem da visão e ninguém os resume. */
        JANELA,
        /** {@code WindowCompactionStrategy} com {@code ChatModelSummarizer}: os turnos antigos viram um resumo. */
        RESUMO
    }

    /**
     * @param sessaoId       sessão existente; vazio cria uma nova
     * @param gatilhoTurnos  a compaction roda quando a visão passa deste número de turnos (TurnCountTrigger)
     * @param turnosMantidos quantos turnos recentes ficam na visão depois da compaction
     * @param recall         registra a ferramenta {@code conversation_search} e passa o id da sessão a ela
     */
    public record Pedido(String sessaoId, String pergunta, Compactacao compactacao, int gatilhoTurnos,
                         int turnosMantidos, boolean recall) {
        public Pedido {
            compactacao = compactacao == null ? Compactacao.NENHUMA : compactacao;
            gatilhoTurnos = Math.max(1, gatilhoTurnos);
            turnosMantidos = Math.max(1, turnosMantidos);
        }
    }

    public record MensagemVista(String papel, String texto) {
    }

    /** Uma ida ao modelo: o que ele recebeu e o que respondeu. */
    public record Rodada(int ordem, List<MensagemVista> prompt, String resposta, long latenciaMs) {
    }

    /** O que uma compaction fez no log, lido do evento {@code COMPACTION}. */
    public record InfoCompactacao(String estrategia, int eventosCobertos, int tokensEconomizados, List<String> resumo) {
    }

    public record Envio(String sessaoId, boolean sessaoNova, RespostaChat resposta, List<Rodada> rodadas,
                        List<Rodada> resumos, List<ChamadaFerramenta> recall, int eventosNoLog, int eventosAtivos,
                        InfoCompactacao compactacao, List<String> avisos) {
    }

    public record Evento(int ordem, String id, String tipo, String papel, String texto, boolean sintetico,
                         boolean ativo, boolean comChamadas, String hora) {
    }

    public record Resumo(String id, String titulo, String criadaEm, String expiraEm, int eventosNoLog, int eventosAtivos,
                         int compactacoes, int turnosAtivos) {
    }

    public record Achado(String hora, String papel, String texto) {
    }

    public record ResultadoCompactacao(boolean alterou, InfoCompactacao info, int preservados, int fixados,
                                       List<Rodada> resumos) {
    }

    // ------------------------------------------------------------------------------------------------------------
    // sessões
    // ------------------------------------------------------------------------------------------------------------

    /**
     * Cria a sessão. Os metadados só entram na criação (o {@code SessionService} não tem "atualizar"). O
     * {@code principalName} é o atributo que o {@code JdbcSessionRepository} indexa: é por ele que a lista de sessões
     * é montada, já que a API não tem "listar tudo".
     */
    public Session criar(String titulo, String provedor, String modelo) {
        String id = UUID.randomUUID().toString();
        return sessoes.create(CreateSessionRequest.builder()
                .id(id)
                .metadata(SessionAttributes.PRINCIPAL_NAME, SessoesConfiguration.USUARIO)
                .metadata(SessionAttributes.AGENT_NAME, "assistente-lab")
                .metadata(SessionAttributes.AGENT_MODEL, provedor + (StringUtils.hasText(modelo) ? "/" + modelo : ""))
                .metadata("titulo", titulo)
                .build());
    }

    public List<Resumo> listar() {
        return sessoes.findByMetadata(SessionAttributes.PRINCIPAL_NAME, SessoesConfiguration.USUARIO).stream()
                .sorted(Comparator.comparing(Session::createdAt).reversed())
                .map(this::resumir)
                .toList();
    }

    public Resumo resumo(String id) {
        Session sessao = sessoes.findById(id);
        return sessao == null ? null : resumir(sessao);
    }

    public void excluir(String id) {
        sessoes.delete(id);
    }

    private Resumo resumir(Session sessao) {
        List<SessionEvent> log = sessoes.getEvents(sessao.id());
        int ativos = sessoes.getEvents(sessao.id(), EventFilter.active()).size();
        int compactacoes = (int) log.stream().filter(e -> EventType.COMPACTION.equals(e.getType())).count();
        int turnos = (int) sessoes.getEvents(sessao.id(), EventFilter.active()).stream()
                .filter(e -> !e.isSynthetic()).filter(SessionEvent::isTurnStart).count();
        Object titulo = sessao.metadata().get("titulo");
        return new Resumo(sessao.id(), titulo == null ? sessao.id() : titulo.toString(), HORA.format(sessao.createdAt()),
                sessao.expiresAt() == null ? "—" : HORA.format(sessao.expiresAt()), log.size(), ativos, compactacoes, turnos);
    }

    // ------------------------------------------------------------------------------------------------------------
    // o log
    // ------------------------------------------------------------------------------------------------------------

    /** O log completo na ordem em que foi gravado, marcando quais eventos ainda estão na visão ativa. */
    public List<Evento> eventos(String id) {
        Set<String> ativos = new HashSet<>();
        sessoes.getEvents(id, EventFilter.active()).forEach(e -> ativos.add(e.getId()));
        List<Evento> lista = new ArrayList<>();
        int ordem = 1;
        for (SessionEvent e : sessoes.getEvents(id)) {
            boolean fronteira = EventType.COMPACTION.equals(e.getType());
            String papel = fronteira ? "—" : papel(e.getMessage());
            String texto = fronteira ? descrever(CompactionBoundary.from(e)) : texto(e.getMessage());
            lista.add(new Evento(ordem++, e.getId(), e.getType().toString(), papel, texto, e.isSynthetic(),
                    !fronteira && ativos.contains(e.getId()), e.hasToolCalls(), HORA.format(e.getTimestamp())));
        }
        return lista;
    }

    /** {@code searchEvents} varre o log inteiro, inclusive os eventos que a compaction tirou da visão. */
    public List<Achado> buscar(String id, String termos, boolean todos) {
        List<String> palavras = Arrays.stream(termos == null ? new String[0] : termos.split("[,;]"))
                .map(String::trim).filter(StringUtils::hasText).toList();
        if (palavras.isEmpty()) {
            return List.of();
        }
        EventQuery consulta = EventQuery.builder().keywords(palavras)
                .matchMode(todos ? EventQuery.MatchMode.ALL : EventQuery.MatchMode.ANY).pageSize(50).build();
        return sessoes.searchEvents(id, consulta).stream()
                .map(e -> new Achado(HORA.format(e.getTimestamp()), papel(e.getMessage()), texto(e.getMessage())))
                .toList();
    }

    // ------------------------------------------------------------------------------------------------------------
    // uma chamada
    // ------------------------------------------------------------------------------------------------------------

    public Envio enviar(String provedor, String modelo, Pedido pedido) {
        boolean nova = !StringUtils.hasText(pedido.sessaoId());
        String id = nova ? criar(titulo(pedido.pergunta()), provedor, modelo).id() : pedido.sessaoId();
        if (sessoes.findById(id) == null) {
            throw new IllegalArgumentException(Idioma.t("Sessão não encontrada: " + id, "Session not found: " + id));
        }
        int compactacoesAntes = contarCompactacoes(id);

        ChatModel modeloBase = provedores.chatModel(provedor, modelo);
        GravadorChatModel gravadorModelo = new GravadorChatModel(modeloBase);
        GravadorChatModel gravadorResumo = new GravadorChatModel(modeloBase);
        GravadorFerramentas gravadorRecall = new GravadorFerramentas();

        SessionAdvisors.Builder advisors = SessionAdvisors.builder(sessoes).sessionIdInToolContext(pedido.recall());
        if (pedido.compactacao() != Compactacao.NENHUMA) {
            advisors.compaction(new TurnCountTrigger(pedido.gatilhoTurnos()),
                    estrategia(pedido.compactacao(), pedido.turnosMantidos(), gravadorResumo));
        }
        ChatClient.Builder cliente = ChatClient.builder(gravadorModelo).defaultAdvisors(advisors.build());
        if (pedido.recall()) {
            List<ToolCallback> ferramentas = Arrays.stream(ToolCallbacks.from(SessionRecallTools.builder(sessoes).build()))
                    .map(gravadorRecall::embrulhar).toList();
            cliente.defaultToolCallbacks(ferramentas);
        }

        long inicio = System.nanoTime();
        ChatResponse resposta = cliente.build().prompt()
                .system(pedido.recall() ? Idioma.t(SYSTEM, SYSTEM_EN) + Idioma.t(DICA_RECALL, DICA_RECALL_EN)
                        : Idioma.t(SYSTEM, SYSTEM_EN))
                .user(pedido.pergunta())
                .options(provedores.opcoes(provedor, null, MAX_TOKENS))
                .advisors(SessionAdvisors.session(id))
                .call().chatResponse();
        long latencia = (System.nanoTime() - inicio) / 1_000_000;

        List<SessionEvent> log = sessoes.getEvents(id);
        int ativos = sessoes.getEvents(id, EventFilter.active()).size();
        InfoCompactacao compactacao = null;
        List<String> avisos = new ArrayList<>();
        if (contarCompactacoes(id) > compactacoesAntes) {
            compactacao = ultimaCompactacao(log);
        } else if (pedido.compactacao() != Compactacao.NENHUMA) {
            avisos.add(Idioma.t("A compaction não rodou: o gatilho dispara quando a visão passa de " + pedido.gatilhoTurnos()
                    + " turno(s).", "The compaction did not run: the trigger fires when the view passes " + pedido.gatilhoTurnos()
                    + " turn(s)."));
        }
        return new Envio(id, nova, RespostaChat.de(resposta, latencia), rodadas(gravadorModelo), rodadas(gravadorResumo),
                gravadorRecall.chamadas(), log.size(), ativos, compactacao, avisos);
    }

    /**
     * Compacta na hora, sem esperar o gatilho: é o {@code SessionService.compact} que o {@code SessionTurnAdvisor}
     * chama depois de cada chamada, aqui com um gatilho que sempre dispara.
     */
    public ResultadoCompactacao compactar(String provedor, String modelo, String id, Compactacao tipo, int turnosMantidos) {
        if (sessoes.findById(id) == null) {
            throw new IllegalArgumentException(Idioma.t("Sessão não encontrada: " + id, "Session not found: " + id));
        }
        if (tipo == null || tipo == Compactacao.NENHUMA) {
            throw new IllegalArgumentException(Idioma.t("Escolha JANELA ou RESUMO.", "Choose WINDOW or SUMMARY."));
        }
        GravadorChatModel gravadorResumo = new GravadorChatModel(provedores.chatModel(provedor, modelo));
        int antes = contarCompactacoes(id);
        CompactionResult resultado = sessoes.compact(id, pedido -> true, estrategia(tipo, Math.max(1, turnosMantidos), gravadorResumo));
        boolean alterou = contarCompactacoes(id) > antes;
        InfoCompactacao info = alterou ? ultimaCompactacao(sessoes.getEvents(id)) : null;
        return new ResultadoCompactacao(alterou, info, resultado.preservedEvents().size(), resultado.pinnedEvents().size(),
                rodadas(gravadorResumo));
    }

    private static CompactionStrategy estrategia(Compactacao tipo, int turnosMantidos, GravadorChatModel gravadorResumo) {
        WindowCompactionStrategy.Builder estrategia = WindowCompactionStrategy.builder().lastTurns(turnosMantidos);
        if (tipo == Compactacao.RESUMO) {
            estrategia.summarizer(ChatModelSummarizer.builder(gravadorResumo).build());
        }
        return estrategia.build();
    }

    // ------------------------------------------------------------------------------------------------------------
    // leitura
    // ------------------------------------------------------------------------------------------------------------

    private int contarCompactacoes(String id) {
        return (int) sessoes.getEvents(id).stream().filter(e -> EventType.COMPACTION.equals(e.getType())).count();
    }

    private InfoCompactacao ultimaCompactacao(List<SessionEvent> log) {
        SessionEvent fronteira = log.stream().filter(e -> EventType.COMPACTION.equals(e.getType()))
                .reduce((a, b) -> b).orElseThrow();
        CompactionBoundary limite = CompactionBoundary.from(fronteira);
        Set<String> idsResumo = new HashSet<>(limite.summaryEventIds());
        List<String> resumo = log.stream().filter(e -> idsResumo.contains(e.getId())).map(e -> texto(e.getMessage())).toList();
        return new InfoCompactacao(limite.strategy(), limite.coveredEventCount(), limite.tokensEstimatedSaved(), resumo);
    }

    private static String descrever(CompactionBoundary limite) {
        return Idioma.t("Fronteira: " + limite.coveredEventCount() + " evento(s) saíram da visão (estratégia " + limite.strategy()
                + ", ~" + limite.tokensEstimatedSaved() + " tokens a menos). Preservados: " + limite.preservedEventIds().size()
                + ", resumo: " + limite.summaryEventIds().size() + " evento(s).",
                "Boundary: " + limite.coveredEventCount() + " event(s) left the view (strategy " + limite.strategy()
                + ", ~" + limite.tokensEstimatedSaved() + " fewer tokens). Kept: " + limite.preservedEventIds().size()
                + ", summary: " + limite.summaryEventIds().size() + " event(s).");
    }

    private static List<Rodada> rodadas(GravadorChatModel gravador) {
        List<Rodada> lista = new ArrayList<>();
        int ordem = 1;
        for (GravadorChatModel.Chamada chamada : gravador.chamadas()) {
            List<MensagemVista> prompt = chamada.prompt().getInstructions().stream()
                    .map(m -> new MensagemVista(papel(m), texto(m))).toList();
            String resposta = chamada.resposta() == null || chamada.resposta().getResult() == null ? ""
                    : texto(chamada.resposta().getResult().getOutput());
            lista.add(new Rodada(ordem++, prompt, resposta, chamada.latenciaMs()));
        }
        return lista;
    }

    private static String papel(Message mensagem) {
        return switch (mensagem.getMessageType()) {
            case USER -> Idioma.t("usuário", "user");
            case ASSISTANT -> Idioma.t("assistente", "assistant");
            case SYSTEM -> Idioma.t("sistema", "system");
            case TOOL -> Idioma.t("ferramenta", "tool");
        };
    }

    /** O texto da mensagem; com chamadas de ferramenta, no formato que o resumidor também usa. */
    private static String texto(Message mensagem) {
        if (mensagem instanceof AssistantMessage assistente && assistente.hasToolCalls()
                || mensagem instanceof ToolResponseMessage) {
            return EventText.of(mensagem);
        }
        return mensagem.getText() == null ? "" : mensagem.getText();
    }

    private static String titulo(String pergunta) {
        String limpa = pergunta == null ? "" : pergunta.strip().replaceAll("\\s+", " ");
        return limpa.length() <= 48 ? limpa : limpa.substring(0, 47) + "…";
    }
}
