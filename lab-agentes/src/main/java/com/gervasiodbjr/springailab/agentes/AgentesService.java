package com.gervasiodbjr.springailab.agentes;

import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Módulo 18 — Agentes: workflow patterns.
 * <p>
 * Os quatro padrões de "Building Effective Agents" que não precisam de nenhum framework além do
 * {@link ChatClient}: o <em>fluxo é código Java</em> e o modelo só preenche cada passo. É isso que separa um
 * <em>workflow</em> (caminho definido pelo código) de um <em>agente</em> (o modelo escolhe o caminho).
 * <ul>
 *     <li><b>Chain</b>: cada chamada recebe a saída da anterior;</li>
 *     <li><b>Routing</b>: uma chamada classifica a entrada e o código escolhe o prompt especializado;</li>
 *     <li><b>Parallelization</b>: análises independentes rodam ao mesmo tempo e uma chamada final as junta;</li>
 *     <li><b>Evaluator-optimizer</b>: um gerador escreve, um avaliador critica, e o laço repete até a nota passar.</li>
 * </ul>
 * O domínio é o mesmo nos quatro: a mensagem de um cotista à Lab DTVM, respondida por escrito.
 */
@Service
public class AgentesService {

    static final int MAX_TOKENS = 2048;

    public enum Padrao {
        CHAIN("Chain"), ROTEAMENTO("Routing"), PARALELIZACAO("Parallelization"),
        AVALIADOR_OTIMIZADOR("Evaluator-optimizer");

        private final String rotulo;

        Padrao(String rotulo) {
            this.rotulo = rotulo;
        }

        public String rotulo() {
            return rotulo;
        }
    }

    /** As rotas do padrão routing. */
    public enum Categoria {
        RESGATE, COBRANCA, ACESSO, DUVIDA_GERAL
    }

    /** Saída estruturada do roteador. */
    public record Rota(Categoria categoria, String justificativa) {
    }

    /** Saída estruturada do avaliador: o código compara a {@code nota} com o limiar, não o modelo. */
    public record Avaliacao(int nota, List<String> criticas) {
    }

    public record Pedido(String provedor, String modelo, Padrao padrao, String mensagem, int maxIteracoes,
                         int notaMinima) {

        public Pedido {
            if (mensagem == null || mensagem.isBlank()) {
                throw new IllegalArgumentException(Idioma.t("Escreva a mensagem do cotista.",
                        "Write the unitholder's message."));
            }
            if (padrao == null) {
                throw new IllegalArgumentException(Idioma.t("Escolha um padrão.", "Choose a pattern."));
            }
            if (maxIteracoes < 1 || maxIteracoes > 5) {
                throw new IllegalArgumentException(Idioma.t("O máximo de iterações fica entre 1 e 5.",
                        "The maximum number of iterations must be between 1 and 5."));
            }
            if (notaMinima < 1 || notaMinima > 10) {
                throw new IllegalArgumentException(Idioma.t("A nota mínima fica entre 1 e 10.",
                        "The minimum score must be between 1 and 10."));
            }
        }
    }

    /**
     * Uma chamada ao modelo. Passos com a mesma {@code etapa} rodaram em paralelo.
     * {@code entrada} é o que o código montou para o passo; {@code saida} é o que o modelo devolveu.
     */
    public record Passo(int etapa, String nome, String papel, String entrada, String saida, long ms, Integer tokens) {
    }

    /**
     * O resultado de um workflow. {@code ms} é o tempo de parede; {@code msSomado} é a soma dos tempos dos passos
     * (igual a {@code ms} nos fluxos sequenciais, maior na paralelização).
     */
    public record Execucao(Padrao padrao, List<Passo> passos, String resposta, long ms, long msSomado,
                           Integer tokens, List<String> notas) {

        public int chamadas() {
            return passos.size();
        }
    }

    private final ProvedoresIA provedores;

    public AgentesService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    public Execucao executar(Pedido pedido) {
        ChatClient client = provedores.chatClientBuilder(pedido.provedor(), pedido.modelo())
                .defaultOptions(provedores.opcoes(pedido.provedor(), null, MAX_TOKENS))
                .build();
        return executar(client, pedido);
    }

    Execucao executar(ChatClient client, Pedido pedido) {
        long inicio = System.nanoTime();
        Workflow fluxo = new Workflow(client);
        String resposta = switch (pedido.padrao()) {
            case CHAIN -> fluxo.chain(pedido.mensagem());
            case ROTEAMENTO -> fluxo.roteamento(pedido.mensagem());
            case PARALELIZACAO -> fluxo.paralelizacao(pedido.mensagem());
            case AVALIADOR_OTIMIZADOR -> fluxo.avaliadorOtimizador(pedido.mensagem(), pedido.maxIteracoes(),
                    pedido.notaMinima());
        };
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        List<Passo> passos = List.copyOf(fluxo.passos);
        long somado = passos.stream().mapToLong(Passo::ms).sum();
        Integer tokens = passos.stream().map(Passo::tokens).filter(java.util.Objects::nonNull)
                .reduce(Integer::sum).orElse(null);
        return new Execucao(pedido.padrao(), passos, resposta, ms, somado, tokens, List.copyOf(fluxo.notas));
    }

    // -------------------------------------------------------------------------------------------------------
    // Prompts (métodos, não constantes: o idioma é resolvido na requisição)
    // -------------------------------------------------------------------------------------------------------

    static String contexto() {
        return Idioma.t("""
                Você trabalha no atendimento da Lab DTVM, uma administradora de fundos fictícia. \
                Escreva em português do Brasil. Nunca invente valores, prazos, números de protocolo ou dados do cotista.""", """
                You work in customer service at Lab DTVM, a fictitious fund administrator. \
                Write in English. Never invent values, deadlines, protocol numbers or unitholder data.""");
    }

    static String sysExtrair() {
        return contexto() + Idioma.t("""

                Tarefa: leia a mensagem do cotista e liste os fatos em tópicos curtos (fundo, valor, datas, o que ele pede, \
                o que ele sente). Use só o que está escrito. Se a mensagem não traz pedido nem problema, responda apenas NENHUM.""", """

                Task: read the unitholder's message and list the facts in short bullet points (fund, amount, dates, what they ask for, \
                how they feel). Use only what is written. If the message has no request and no problem, reply only NENHUM.""");
    }

    static String sysRedigir() {
        return contexto() + Idioma.t("""

                Tarefa: escreva a resposta ao cotista a partir dos fatos listados. Até 120 palavras, cordial, \
                com o próximo passo concreto.""", """

                Task: write the reply to the unitholder based on the listed facts. Up to 120 words, warm, \
                with the next concrete step.""");
    }

    static String sysRevisar() {
        return contexto() + Idioma.t("""

                Tarefa: revise a resposta abaixo. Remova qualquer promessa de prazo, de resultado ou de rentabilidade, \
                mantenha o tom cordial e devolva só o texto final, sem comentários.""", """

                Task: review the reply below. Remove any promise of deadline, result or return, \
                keep a warm tone and return only the final text, with no comments.""");
    }

    static String sysRotear() {
        return contexto() + Idioma.t("""

                Tarefa: classifique a mensagem do cotista em uma categoria: RESGATE (pedido, prazo ou valor de resgate), \
                COBRANCA (taxas ou cobrança que ele não reconhece), ACESSO (login, token, aplicativo) ou DUVIDA_GERAL.""", """

                Task: classify the unitholder's message into one category: RESGATE (redemption request, deadline or amount), \
                COBRANCA (fees or charges they do not recognize), ACESSO (login, token, app) or DUVIDA_GERAL (general question).
                Reply with the category token exactly as written above.""");
    }

    static String sistemaDaRota(Categoria categoria) {
        return contexto() + "\n\n" + switch (categoria) {
            case RESGATE -> Idioma.t("Você é da equipe de Operações de cotistas. Explique que o resgate segue o prazo de cotização "
                    + "do regulamento do fundo, peça o número do pedido se faltar e diga como acompanhar.",
                    "You are on the unitholder Operations team. Explain that the redemption follows the fund's unit-pricing deadline "
                    + "in the fund rules, ask for the request number if it is missing and say how to track it.");
            case COBRANCA -> Idioma.t("Você é da equipe do Financeiro. Explique que a cobrança será conferida no extrato, "
                    + "peça a data e o valor e descreva as taxas que um fundo costuma ter (administração e performance), "
                    + "sem afirmar qual delas foi cobrada.",
                    "You are on the Finance team. Explain that the charge will be checked against the statement, "
                    + "ask for the date and the amount and describe the fees a fund usually has (administration and performance), "
                    + "without stating which one was charged.");
            case ACESSO -> Idioma.t("Você é do Suporte técnico. Dê os passos de diagnóstico (versão do aplicativo, número "
                    + "de celular cadastrado, nova solicitação do token) e diga quando abrir um chamado.",
                    "You are on the Technical Support team. Give the diagnostic steps (app version, registered mobile "
                    + "number, a new token request) and say when to open a ticket.");
            case DUVIDA_GERAL -> Idioma.t("Você é do Relacionamento. Responda de forma geral e ofereça direcionar a dúvida "
                    + "à equipe certa.",
                    "You are on the Relationship team. Answer in general terms and offer to route the question "
                    + "to the right team.");
        } + Idioma.t(" Escreva até 120 palavras.", " Write up to 120 words.");
    }

    static String sysRisco() {
        return contexto() + Idioma.t("""

                Tarefa: aponte riscos para a Lab DTVM nesta mensagem (ameaça de reclamação na CVM ou ouvidoria, prazo \
                regulatório, pedido que não pode ser atendido). Tópicos curtos; se não houver risco, diga "sem risco aparente".""", """

                Task: point out risks for Lab DTVM in this message (threat of a complaint to the CVM or ombudsman, regulatory \
                deadline, request that cannot be met). Short bullet points; if there is no risk, say "no apparent risk".""");
    }

    static String sysHumor() {
        return contexto() + Idioma.t("""

                Tarefa: descreva em duas linhas o estado emocional do cotista e o quão urgente ele considera o assunto.""", """

                Task: describe in two lines the unitholder's emotional state and how urgent they consider the matter.""");
    }

    static String sysAcao() {
        return contexto() + Idioma.t("""

                Tarefa: diga qual é a ação operacional necessária (que área age, o que verificar), em tópicos curtos.""", """

                Task: say which operational action is needed (which team acts, what to check), in short bullet points.""");
    }

    static String sysAgregar() {
        return contexto() + Idioma.t("""

                Tarefa: com as três análises independentes abaixo (risco, humor e ação), escreva a resposta final ao \
                cotista. Até 120 palavras, cordial, com o próximo passo concreto. Não cite as análises.""", """

                Task: using the three independent analyses below (risk, mood and action), write the final reply to the \
                unitholder. Up to 120 words, warm, with the next concrete step. Do not quote the analyses.""");
    }

    static String sysGerar() {
        return contexto() + Idioma.t("""

                Tarefa: escreva a resposta ao cotista. Até 120 palavras, cordial, com o próximo passo concreto. \
                Se houver críticas de uma versão anterior, corrija todas elas.""", """

                Task: write the reply to the unitholder. Up to 120 words, warm, with the next concrete step. \
                If there are critiques of a previous version, fix all of them.""");
    }

    static String sysAvaliar() {
        return contexto() + Idioma.t("""

                Tarefa: avalie a resposta ao cotista de 1 a 10 (empatia, precisão sem inventar dados, ausência de \
                promessa de prazo ou rentabilidade, clareza do próximo passo). Dê a nota e, se ela for menor que 10, \
                as críticas objetivas, uma por item.""", """

                Task: evaluate the reply to the unitholder from 1 to 10 (empathy, accuracy without inventing data, no promise \
                of deadline or return, clarity of the next step). Give the score (field nota) and, if it is lower than 10, \
                the objective critiques (field criticas), one per item.""");
    }

    // -------------------------------------------------------------------------------------------------------
    // Os fluxos
    // -------------------------------------------------------------------------------------------------------

    /** O estado de uma execução: o cliente, os passos já feitos e as notas que o código quer mostrar. */
    private static final class Workflow {

        private final ChatClient client;
        final List<Passo> passos = new ArrayList<>();
        final List<String> notas = new ArrayList<>();

        Workflow(ChatClient client) {
            this.client = client;
        }

        /** Extrai fatos, redige e revisa. Entre o 1º e o 2º passo há uma porta: sem pedido, a cadeia para. */
        String chain(String mensagem) {
            Passo fatos = texto(1, Idioma.t("Extrair os fatos", "Extract the facts"),
                    Idioma.t("extrator", "extractor"), sysExtrair(), mensagem);
            if (fatos.saida().strip().toUpperCase().startsWith("NENHUM")) {
                notas.add(Idioma.t("Porta da cadeia: a mensagem não traz pedido nem problema, então o código parou aqui, sem "
                        + "chamar o redator.",
                        "Chain gate: the message has no request or problem, so the code stopped here without "
                        + "calling the writer."));
                return Idioma.t("Obrigado pelo contato! Se precisar de algo, é só escrever.",
                        "Thank you for contacting us! If you need anything, just write back.");
            }
            Passo rascunho = texto(2, Idioma.t("Redigir a resposta", "Write the reply"),
                    Idioma.t("redator", "writer"), sysRedigir(),
                    Idioma.t("Mensagem original:\n", "Original message:\n") + mensagem
                            + Idioma.t("\n\nFatos:\n", "\n\nFacts:\n") + fatos.saida());
            return texto(3, Idioma.t("Revisar tom e promessas", "Review tone and promises"),
                    Idioma.t("revisor", "reviewer"), sysRevisar(), rascunho.saida()).saida();
        }

        /** Um classificador devolve a categoria como enum; o {@code switch} do código escolhe o prompt. */
        String roteamento(String mensagem) {
            Rota rota = estruturado(1, Idioma.t("Classificar a mensagem", "Classify the message"),
                    Idioma.t("roteador", "router"), sysRotear(), mensagem, Rota.class);
            Categoria categoria = rota.categoria() == null ? Categoria.DUVIDA_GERAL : rota.categoria();
            if (rota.categoria() == null) {
                notas.add(Idioma.t("O roteador não devolveu categoria: o código usou DUVIDA_GERAL como rota padrão.",
                        "The router returned no category: the code used DUVIDA_GERAL as the default route."));
            }
            notas.add(Idioma.t("Rota escolhida pelo código: ", "Route chosen by the code: ") + categoria + ".");
            return texto(2, Idioma.t("Responder como ", "Answer as ") + categoria.name().toLowerCase(),
                    Idioma.t("especialista ", "specialist ") + categoria,
                    sistemaDaRota(categoria), mensagem).saida();
        }

        /** Três análises independentes ao mesmo tempo (sectioning) e um agregador. */
        String paralelizacao(String mensagem) {
            // Idioma é por thread: os textos são resolvidos aqui, antes de entregar o trabalho às threads virtuais.
            String sysRisco = sysRisco();
            String sysHumor = sysHumor();
            String sysAcao = sysAcao();
            String sysAgregar = sysAgregar();
            String nomeRisco = Idioma.t("Analisar o risco", "Assess the risk");
            String nomeHumor = Idioma.t("Ler o humor", "Read the mood");
            String nomeAcao = Idioma.t("Definir a ação", "Define the action");
            String papelRisco = Idioma.t("analista de risco", "risk analyst");
            String papelHumor = Idioma.t("analista de tom", "tone analyst");
            String papelAcao = Idioma.t("analista operacional", "operations analyst");
            try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                CompletableFuture<Passo> risco = CompletableFuture.supplyAsync(
                        () -> texto(1, nomeRisco, papelRisco, sysRisco, mensagem, false), executor);
                CompletableFuture<Passo> humor = CompletableFuture.supplyAsync(
                        () -> texto(1, nomeHumor, papelHumor, sysHumor, mensagem, false), executor);
                CompletableFuture<Passo> acao = CompletableFuture.supplyAsync(
                        () -> texto(1, nomeAcao, papelAcao, sysAcao, mensagem, false), executor);
                List<Passo> analises = new ArrayList<>();
                for (CompletableFuture<Passo> futuro : List.of(risco, humor, acao)) {
                    try {
                        analises.add(futuro.join());
                    } catch (CompletionException e) {
                        throw e.getCause() instanceof RuntimeException causa ? causa : e;
                    }
                }
                passos.addAll(analises);
                notas.add(Idioma.t("As três análises rodaram ao mesmo tempo (threads virtuais): o tempo de parede é o da mais "
                        + "lenta, não a soma.",
                        "The three analyses ran at the same time (virtual threads): the wall time is that of the slowest, "
                        + "not the sum."));
                return texto(2, Idioma.t("Juntar as análises", "Combine the analyses"),
                        Idioma.t("agregador", "aggregator"), sysAgregar,
                        Idioma.t("Mensagem original:\n", "Original message:\n") + mensagem
                                + Idioma.t("\n\nRisco:\n", "\n\nRisk:\n") + analises.get(0).saida()
                                + Idioma.t("\n\nHumor:\n", "\n\nMood:\n") + analises.get(1).saida()
                                + Idioma.t("\n\nAção:\n", "\n\nAction:\n") + analises.get(2).saida())
                        .saida();
            }
        }

        /** Gera, avalia e, enquanto a nota do avaliador estiver abaixo do limiar, gera de novo com as críticas. */
        String avaliadorOtimizador(String mensagem, int maxIteracoes, int notaMinima) {
            String resposta = null;
            List<String> criticas = List.of();
            int etapa = 1;
            for (int i = 1; i <= maxIteracoes; i++) {
                String entrada = Idioma.t("Mensagem do cotista:\n", "Unitholder message:\n") + mensagem;
                if (resposta != null) {
                    entrada += Idioma.t("\n\nVersão anterior:\n", "\n\nPrevious version:\n") + resposta
                            + Idioma.t("\n\nCríticas a corrigir:\n- ", "\n\nCritiques to fix:\n- ")
                            + String.join("\n- ", criticas);
                }
                resposta = texto(etapa++, Idioma.t("Gerar, versão ", "Generate, version ") + i,
                        Idioma.t("gerador", "generator"), sysGerar(), entrada).saida();
                Avaliacao avaliacao = estruturado(etapa++, Idioma.t("Avaliar a versão ", "Evaluate version ") + i,
                        Idioma.t("avaliador", "evaluator"), sysAvaliar(),
                        Idioma.t("Mensagem do cotista:\n", "Unitholder message:\n") + mensagem
                                + Idioma.t("\n\nResposta:\n", "\n\nReply:\n") + resposta, Avaliacao.class);
                criticas = avaliacao.criticas() == null ? List.of() : avaliacao.criticas();
                if (avaliacao.nota() >= notaMinima) {
                    notas.add(Idioma.t("Versão ", "Version ") + i + Idioma.t(" aprovada: nota ", " approved: score ")
                            + avaliacao.nota() + " ≥ " + notaMinima
                            + Idioma.t(" (o código compara a nota com o limiar).",
                                    " (the code compares the score with the threshold)."));
                    return resposta;
                }
                notas.add(Idioma.t("Versão ", "Version ") + i + Idioma.t(" reprovada: nota ", " rejected: score ")
                        + avaliacao.nota() + " < " + notaMinima + ".");
                if (criticas.isEmpty()) {
                    criticas = List.of(Idioma.t("Melhore a resposta: a nota foi ", "Improve the reply: the score was ")
                            + avaliacao.nota() + ".");
                }
            }
            notas.add(Idioma.t("O limite de " + maxIteracoes + " iterações acabou sem a nota mínima: o código devolve a última "
                    + "versão. Todo laço precisa de um teto.",
                    "The limit of " + maxIteracoes + " iterations ended without the minimum score: the code returns the last "
                    + "version. Every loop needs a ceiling."));
            return resposta;
        }

        private Passo texto(int etapa, String nome, String papel, String system, String entrada) {
            return texto(etapa, nome, papel, system, entrada, true);
        }

        /** {@code registrar=false} quando o chamador junta os passos depois (execução em threads). */
        private Passo texto(int etapa, String nome, String papel, String system, String entrada, boolean registrar) {
            long inicio = System.nanoTime();
            ChatResponse resposta = client.prompt()
                    .messages(new SystemMessage(system), new UserMessage(entrada))
                    .call().chatResponse();
            long ms = (System.nanoTime() - inicio) / 1_000_000;
            String saida = resposta == null || resposta.getResult() == null ? ""
                    : String.valueOf(resposta.getResult().getOutput().getText()).strip();
            Passo passo = new Passo(etapa, nome, papel, entrada, saida, ms, tokens(resposta));
            if (registrar) {
                passos.add(passo);
            }
            return passo;
        }

        private <T> T estruturado(int etapa, String nome, String papel, String system, String entrada, Class<T> tipo) {
            long inicio = System.nanoTime();
            var resposta = client.prompt()
                    .messages(new SystemMessage(system), new UserMessage(entrada))
                    .call().responseEntity(tipo);
            long ms = (System.nanoTime() - inicio) / 1_000_000;
            T valor = resposta.entity();
            passos.add(new Passo(etapa, nome, papel, entrada, String.valueOf(valor), ms, tokens(resposta.response())));
            return valor;
        }

        private static Integer tokens(ChatResponse resposta) {
            Usage uso = resposta == null || resposta.getMetadata() == null ? null : resposta.getMetadata().getUsage();
            return uso == null || uso.getTotalTokens() == null || uso.getTotalTokens() == 0 ? null
                    : uso.getTotalTokens();
        }
    }
}
