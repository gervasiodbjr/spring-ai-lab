package com.gervasiodbjr.springailab.ferramentas;

import com.gervasiodbjr.springailab.chat.RespostaChat;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.ferramentas.GravadorFerramentas.ChamadaFerramenta;
import com.gervasiodbjr.springailab.ferramentas.LivroDeOrdens.Ordem;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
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
 * Módulo 8 — Tool Call Confirmation (aprovação humana).
 * <p>
 * Quando o modelo pede uma ferramenta marcada com {@code requiresConfirmation}, o {@link ToolCallingManager} não a
 * executa: a política ({@link ToolCallConfirmationPolicy}) manda pausar, o {@link ToolCallingAdvisor} devolve a
 * resposta do modelo ao chamador e {@link ToolCallDecisions#awaitingDecision} lista as chamadas à espera de decisão.
 * O Spring AI não guarda nada enquanto espera: a resposta pausada é uma {@code ChatResponse} comum e a retomada é
 * outra requisição. Este serviço faz o papel do app e guarda, por pendência, a conversa e a resposta pausada
 * ({@link Pendencia}); {@link #decidir} chama {@code executeToolCalls(prompt, resposta, decisões)} e continua a conversa
 * com o histórico devolvido.
 * <p>
 * O estado fica em memória e some ao reiniciar o app; um app de verdade persistiria a pendência e identificaria quem
 * aprova (o framework não autentica o aprovador nem impede que a mesma decisão seja aplicada duas vezes: aqui a
 * pendência é removida ao decidir).
 */
@Service
public class AprovacaoService {

    static final int MAX_TOKENS = 2048;
    static final Duration VALIDADE = Duration.ofMinutes(30);

    /** Instrução de sistema, em método: o idioma é escolhido por requisição. */
    static String system() {
        return Idioma.t("""
                Você é o assistente de operações da Lab DTVM, uma administradora de fundos fictícia. Use as ferramentas \
                para consultar dados e para emitir ou cancelar ordens; não invente números. Se uma ferramenta devolver \
                um erro ou uma recusa, explique ao usuário o que aconteceu, sem insistir. Responda em português, curto.""", """
                You are the operations assistant of Lab DTVM, a fictitious fund administrator. Use the tools \
                to query data and to place or cancel orders; do not invent numbers. If a tool returns \
                an error or a refusal, explain to the user what happened, without insisting. Answer in English, briefly.""");
    }

    private final ProvedoresIA provedores;
    private final LivroDeOrdens livro;
    private final Map<String, Pendencia> pendencias = new ConcurrentHashMap<>();

    public AprovacaoService(ProvedoresIA provedores, LivroDeOrdens livro) {
        this.provedores = provedores;
        this.livro = livro;
    }

    /** Qual política de confirmação o {@link ToolCallingManager} usa. */
    public enum Politica {
        /** {@code fromToolMetadata()}: só as ferramentas com requiresConfirmation (a padrão do Spring AI). */
        METADATA,
        /** {@code forTools(todos os nomes)}: toda chamada pede aprovação. */
        TODAS,
        /** {@code none()}: ninguém é consultado; o requiresConfirmation é ignorado. */
        NENHUMA
    }

    public List<Ordem> ordens() {
        return livro.todas();
    }

    public void limparOrdens() {
        livro.limpar();
    }

    /** O JSON Schema e os metadados das ferramentas, para a tela mostrar quais exigem confirmação. */
    public List<Info> ferramentas() {
        return Arrays.stream(ferramentasBase())
                .map(cb -> new Info(cb.getToolDefinition().name(), cb.getToolDefinition().description(),
                        cb.getToolMetadata().requiresConfirmation()))
                .sorted(java.util.Comparator.comparing(Info::nome))
                .toList();
    }

    public Resultado iniciar(String provedor, String modelo, Pedido pedido) {
        purgarVencidas();
        List<Message> conversa = List.of(new SystemMessage(system()), new UserMessage(pedido.pergunta()));
        List<Passo> passos = new ArrayList<>();
        passos.add(new Passo("pergunta", Idioma.t("Pergunta", "Question"), pedido.pergunta()));
        Contexto contexto = new Contexto(pedido.politica());
        return rodar(provedor, modelo, contexto, conversa, passos, null);
    }

    /**
     * Aplica as decisões a uma pendência e continua a conversa. Cada chamada da resposta pausada precisa de decisão;
     * a que faltar é recusada.
     */
    public Resultado decidir(String idPendencia, Map<String, Decisao> decisoes) {
        Pendencia pendencia = idPendencia == null ? null : pendencias.remove(idPendencia);
        if (pendencia == null) {
            throw new IllegalArgumentException(Idioma.t("Pendência não encontrada: já foi decidida ou expirou.",
                    "Pending decision not found: it was already decided or expired."));
        }
        List<Passo> passos = new ArrayList<>(pendencia.passos());
        AssistantMessage pausada = pendencia.resposta().getResult().getOutput();
        List<ToolCallDecision> lista = new ArrayList<>();
        for (String chave : ToolCallDecisions.toolCallKeys(pausada)) {
            Decisao decisao = decisoes.get(chave);
            if (decisao != null && decisao.aprovar()) {
                lista.add(ToolCallDecision.allow(chave));
                passos.add(new Passo("aprovada", Idioma.t("Você aprovou ", "You approved ") + nomeDaChamada(pausada, chave), ""));
            } else {
                String motivo = decisao == null ? "" : decisao.motivo();
                lista.add(StringUtils.hasText(motivo) ? ToolCallDecision.deny(chave, motivo) : ToolCallDecision.deny(chave));
                passos.add(new Passo("recusada", Idioma.t("Você recusou ", "You declined ") + nomeDaChamada(pausada, chave),
                        StringUtils.hasText(motivo) ? motivo : ToolCallDecision.DEFAULT_DENY_MESSAGE));
            }
        }

        Contexto contexto = new Contexto(pendencia.politica());
        ToolCallingChatOptions opcoes = ToolCallingChatOptions.builder().toolCallbacks(contexto.callbacks()).build();
        ToolExecutionResult execucao = contexto.gerente().executeToolCalls(new Prompt(pendencia.conversa(), opcoes),
                pendencia.resposta(), new ToolCallDecisions(lista));
        return rodar(pendencia.provedor(), pendencia.modelo(), contexto, execucao.conversationHistory(), passos, pendencia.id());
    }

    private Resultado rodar(String provedor, String modelo, Contexto contexto, List<Message> conversa, List<Passo> passos,
                            String idAnterior) {
        ChatClient client = ChatClient.builder(provedores.chatModel(provedor, modelo))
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
            passos.add(new Passo(c.ok() ? "executada" : "erro", Idioma.t("Executou ", "Executed ") + c.nome(),
                    c.argumentos() + "  →  " + (c.ok() ? c.resultado() : c.erro())));
        }

        if (ToolCallDecisions.isAwaitingDecision(resposta)) {
            AssistantMessage mensagem = resposta.getResult().getOutput();
            List<String> aguardando = ToolCallDecisions.awaitingDecision(resposta);
            List<String> chaves = ToolCallDecisions.toolCallKeys(mensagem);
            List<ChamadaPendente> chamadas = new ArrayList<>();
            for (int i = 0; i < chaves.size(); i++) {
                AssistantMessage.ToolCall chamada = mensagem.getToolCalls().get(i);
                chamadas.add(new ChamadaPendente(chaves.get(i), chamada.name(), chamada.arguments(),
                        aguardando.contains(chaves.get(i))));
            }
            String id = UUID.randomUUID().toString();
            passos.add(new Passo("pausa", Idioma.t("Pausa: ", "Pause: ") + chamadas.size()
                    + Idioma.t(" chamada(s) à espera de decisão", " call(s) awaiting a decision"),
                    Idioma.t("Nada foi executado nesta resposta do modelo.", "Nothing was executed in this model response.")));
            pendencias.put(id, new Pendencia(id, provedor, modelo, contexto.politica(), conversa, resposta, List.copyOf(passos), Instant.now()));
            return new Resultado(id, chamadas, mensagem.getText(), null, List.copyOf(passos), executadas, List.of());
        }

        RespostaChat respostaChat = RespostaChat.de(resposta, latencia);
        passos.add(new Passo("resposta", Idioma.t("Resposta do modelo", "Model response"), respostaChat.texto()));
        List<String> avisos = new ArrayList<>();
        if (contexto.politica() == Politica.NENHUMA && executadas.stream().anyMatch(c -> "emitirOrdem".equals(c.nome()) || "cancelarOrdem".equals(c.nome()))) {
            avisos.add(Idioma.t("Política NENHUMA: a ferramenta com requiresConfirmation rodou sem aprovação de ninguém.",
                    "Policy NENHUMA: the tool with requiresConfirmation ran without anyone's approval."));
        }
        return new Resultado(null, List.of(), "", respostaChat, List.copyOf(passos), executadas, avisos);
    }

    private ToolCallback[] ferramentasBase() {
        List<ToolCallback> todas = new ArrayList<>(Arrays.asList(ToolCallbacks.from(new OrdensLab(livro))));
        for (ToolCallback real : ToolCallbacks.from(new FerramentasLab())) {
            if (Set.of("consultarCotacao", "posicaoCliente").contains(real.getToolDefinition().name())) {
                todas.add(real);
            }
        }
        return todas.toArray(new ToolCallback[0]);
    }

    private static String nomeDaChamada(AssistantMessage mensagem, String chave) {
        List<String> chaves = ToolCallDecisions.toolCallKeys(mensagem);
        int i = chaves.indexOf(chave);
        return i < 0 ? chave : mensagem.getToolCalls().get(i).name() + " (" + mensagem.getToolCalls().get(i).arguments() + ")";
    }

    private void purgarVencidas() {
        Instant limite = Instant.now().minus(VALIDADE);
        pendencias.values().removeIf(p -> p.criadaEm().isBefore(limite));
    }

    /** Ferramentas, gravador e gerente de uma requisição (o gerente carrega a política). */
    private final class Contexto {
        private final Politica politica;
        private final GravadorFerramentas gravador = new GravadorFerramentas();
        private final List<ToolCallback> callbacks;
        private final ToolCallingManager gerente;

        Contexto(Politica politica) {
            this.politica = politica;
            this.callbacks = Arrays.stream(ferramentasBase()).map(gravador::embrulhar).toList();
            ToolCallConfirmationPolicy regra = switch (politica) {
                case METADATA -> ToolCallConfirmationPolicy.fromToolMetadata();
                case TODAS -> ToolCallConfirmationPolicy.forTools(callbacks.stream()
                        .map(cb -> cb.getToolDefinition().name()).toArray(String[]::new));
                case NENHUMA -> ToolCallConfirmationPolicy.none();
            };
            this.gerente = ToolCallingManager.builder().toolCallConfirmationPolicy(regra).build();
        }

        Politica politica() {
            return politica;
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
    }

    /** O que o app precisa guardar entre o pedido e a decisão: a conversa e a resposta pausada, com as chamadas; o provedor e o modelo seguem os mesmos na retomada. */
    record Pendencia(String id, String provedor, String modelo, Politica politica, List<Message> conversa, ChatResponse resposta, List<Passo> passos,
                     Instant criadaEm) {
    }

    public record Info(String nome, String descricao, boolean exigeConfirmacao) {
    }

    public record Pedido(String pergunta, Politica politica) {
        public Pedido {
            if (!StringUtils.hasText(pergunta)) {
                throw new IllegalArgumentException(Idioma.t("Escreva um pedido.", "Write a request."));
            }
            politica = politica == null ? Politica.METADATA : politica;
        }
    }

    /** @param aprovar false recusa; {@code motivo} (opcional) volta ao modelo como resultado da ferramenta */
    public record Decisao(boolean aprovar, String motivo) {
    }

    /**
     * @param chave          id da chamada (ou {@code #0}, {@code #1}... se não houver id): a chave da decisão
     * @param exigeConfirmacao se a política mandou pausar esta chamada; as demais também precisam de decisão
     */
    public record ChamadaPendente(String chave, String nome, String argumentos, boolean exigeConfirmacao) {
    }

    public record Passo(String tipo, String titulo, String detalhe) {
    }

    /**
     * @param idPendencia nulo quando a conversa terminou; senão, a decisão pendente
     * @param resposta    nula enquanto houver pendência
     */
    public record Resultado(String idPendencia, List<ChamadaPendente> chamadas, String textoParcial, RespostaChat resposta,
                            List<Passo> passos, List<ChamadaFerramenta> executadas, List<String> avisos) {
        public boolean pausado() {
            return idPendencia != null;
        }
    }
}
