package com.gervasiodbjr.springailab.decision;

import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.decision.DecisionPrompt;
import org.springframework.ai.decision.DecisionResponse;
import org.springframework.ai.decision.answer.ChoiceAnswer;
import org.springframework.ai.decision.answer.DecisionAnswer;
import org.springframework.ai.decision.answer.RefusalAnswer;
import org.springframework.ai.decision.answer.ScoreAnswer;
import org.springframework.ai.decision.answer.YesNoAnswer;
import org.springframework.ai.decision.question.ChoiceQuestion;
import org.springframework.ai.decision.question.DecisionQuestion;
import org.springframework.ai.decision.question.ScoreQuestion;
import org.springframework.ai.decision.question.YesNoQuestion;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Módulo 17 — Decision Models.
 * <p>
 * Triagem de tickets de suporte da Lab DTVM. Um {@link DecisionPrompt} leva o texto do ticket e quatro perguntas
 * nomeadas: um {@link ChoiceQuestion} (o assunto), um {@link ScoreQuestion} (a urgência), um {@link YesNoQuestion}
 * (se é preciso escalar) e outro {@code ScoreQuestion} (a satisfação). Uma chamada responde às quatro, e cada
 * resposta traz a probabilidade de cada resultado possível.
 * <p>
 * O modelo não decide o que fazer: o <em>código</em> decide, lendo as probabilidades. Aqui, o assunto só vira fila
 * quando a opção mais provável passa da confiança mínima; abaixo disso o ticket vai para uma pessoa. O limiar do
 * "escalar" também é do código ({@code isYes(limiar)}).
 */
@Service
public class TriagemService {

    public static final String ASSUNTO = "assunto";
    public static final String URGENCIA = "urgencia";
    public static final String ESCALAR = "escalar";
    public static final String SATISFACAO = "satisfacao";

    /** Níveis são métodos (não constantes): os rótulos dependem do idioma da requisição; a ordem é a mesma. */
    static List<String> niveisUrgencia() {
        return List.of(Idioma.t("baixa", "low"), Idioma.t("média", "medium"),
                Idioma.t("alta", "high"), Idioma.t("crítica", "critical"));
    }

    static List<String> niveisSatisfacao() {
        return List.of(Idioma.t("irritado", "upset"), Idioma.t("neutro", "neutral"),
                Idioma.t("satisfeito", "satisfied"));
    }

    /** Fila de cada assunto. As chaves são os nomes das opções do {@code ChoiceQuestion}: não se traduzem. */
    static Map<String, String> filas() {
        return Map.of(
                "resgate", Idioma.t("Operações de cotistas", "Unitholder Operations"),
                "cobranca", Idioma.t("Financeiro", "Finance"),
                "acesso", Idioma.t("Suporte técnico", "Technical Support"),
                "informe", Idioma.t("Relacionamento", "Relationship"),
                "outro", Idioma.t("Triagem manual", "Manual triage"));
    }

    private final ProvedoresIA provedores;

    public TriagemService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    /** O que a tela manda. {@code dadosDoCliente} usa {@code DecisionInput.fields}; sem ele, só o texto. */
    public record Pedido(String provedor, String modelo, String ticket, boolean dadosDoCliente, int ticketsNoMes,
                         double confiancaMinima, double limiarEscalar) {

        public Pedido {
            if (ticket == null || ticket.isBlank()) {
                throw new IllegalArgumentException(Idioma.t("Escreva o texto do ticket.", "Write the ticket text."));
            }
            if (confiancaMinima < 0 || confiancaMinima > 1 || limiarEscalar < 0 || limiarEscalar > 1) {
                throw new IllegalArgumentException(Idioma.t("Os limiares ficam entre 0 e 1.",
                        "The thresholds must be between 0 and 1."));
            }
            if (ticketsNoMes < 0) {
                throw new IllegalArgumentException(Idioma.t("A quantidade de tickets no mês não pode ser negativa.",
                        "The number of tickets in the month cannot be negative."));
            }
        }
    }

    /** Uma opção de resposta e a probabilidade que o modelo lhe deu (nula se o provedor não informa). */
    public record Barra(String rotulo, Double probabilidade, boolean escolhida) {
    }

    /** A resposta a uma pergunta, pronta para mostrar. {@code recusada}: o provedor se recusou a responder. */
    public record Resposta(String nome, String tipo, String pergunta, String resultado, List<Barra> barras,
                           Double confianca, boolean recusada, String motivoRecusa) {
    }

    /** O que o código decidiu com as respostas. */
    public record Encaminhamento(String fila, String prioridade, boolean escalar, boolean revisaoHumana,
                                 List<String> motivos) {
    }

    public record Triagem(String modeloDecisao, long ms, Integer tokens, Map<String, Object> entrada,
                          List<Resposta> respostas, Encaminhamento encaminhamento) {
    }

    /** As perguntas, na ordem em que a tela as lista. Um {@link LinkedHashMap}: a ordem pode mudar a resposta. */
    static Map<String, DecisionQuestion> perguntas() {
        List<String> urgencia = niveisUrgencia();
        Map<String, DecisionQuestion> perguntas = new LinkedHashMap<>();
        perguntas.put(ASSUNTO, ChoiceQuestion.builder()
                .text(Idioma.t("Qual é o assunto principal do ticket?", "What is the main subject of the ticket?"))
                .option("resgate", Idioma.t("Pedido, prazo ou valor de um resgate ou de uma aplicação em fundo",
                        "Request, deadline or amount of a redemption or an investment in a fund"))
                .option("cobranca", Idioma.t("Taxas, tarifas ou uma cobrança que o cliente não reconhece",
                        "Fees, charges or a charge the client does not recognize"))
                .option("acesso", Idioma.t("Login, senha, token ou erro no aplicativo ou no site",
                        "Login, password, token or an error in the app or website"))
                .option("informe", Idioma.t("Informe de rendimentos, extrato, nota ou outro documento",
                        "Income statement, statement, note or another document"))
                .option("outro", Idioma.t("Qualquer outro assunto, ou mais de um sem um principal",
                        "Any other subject, or more than one without a main one"))
                .build());
        perguntas.put(URGENCIA, ScoreQuestion.builder()
                .text(Idioma.t("Quão urgente é atender este ticket?", "How urgent is it to handle this ticket?"))
                .level(urgencia.get(0), Idioma.t("Dúvida geral, sem prazo e sem prejuízo",
                        "General question, no deadline and no loss"))
                .level(urgencia.get(1), Idioma.t("Precisa de resposta em alguns dias",
                        "Needs an answer within a few days"))
                .level(urgencia.get(2), Idioma.t("Há prazo próximo ou dinheiro parado",
                        "There is a near deadline or money on hold"))
                .level(urgencia.get(3), Idioma.t("Prejuízo financeiro em curso ou risco regulatório",
                        "Financial loss in progress or regulatory risk"))
                .build());
        perguntas.put(ESCALAR, YesNoQuestion.builder()
                .text(Idioma.t("O cliente ameaça cancelar a conta ou reclamar à ouvidoria, ao Procon ou à CVM?",
                        "Does the client threaten to close the account or complain to the ombudsman, Procon or the CVM?"))
                .whenYes(Idioma.t("O texto cita cancelamento, ouvidoria, Procon, CVM, Banco Central ou processo",
                        "The text mentions cancellation, ombudsman, Procon, CVM, Central Bank or a lawsuit"))
                .whenNo(Idioma.t("O cliente só pede ajuda ou informação, sem ameaça",
                        "The client only asks for help or information, with no threat"))
                .build());
        perguntas.put(SATISFACAO, ScoreQuestion.of(Idioma.t("Qual é o humor do cliente?", "What is the client's mood?"),
                niveisSatisfacao().toArray(String[]::new)));
        return perguntas;
    }

    public Triagem triar(Pedido pedido) {
        DecisionModel modelo = provedores.decisionModel(pedido.provedor(), pedido.modelo());
        return triar(modelo, provedores.modeloDecisaoEfetivo(pedido.provedor(), pedido.modelo()), pedido);
    }

    /** A triagem sobre um {@link DecisionModel} qualquer (os testes passam um roteirizado). */
    Triagem triar(DecisionModel modelo, String nomeDoModelo, Pedido pedido) {
        DecisionPrompt.Builder prompt = DecisionPrompt.builder().questions(perguntas());
        Map<String, Object> entrada = new LinkedHashMap<>();
        if (pedido.dadosDoCliente()) {
            entrada.put("mensagem", pedido.ticket().strip());
            entrada.put("tickets_abertos_no_mes", pedido.ticketsNoMes());
            prompt.fields(entrada);
        } else {
            entrada.put("texto", pedido.ticket().strip());
            prompt.text(pedido.ticket().strip());
        }
        long inicio = System.nanoTime();
        DecisionResponse resposta = modelo.call(prompt.build());
        long ms = (System.nanoTime() - inicio) / 1_000_000;

        List<Resposta> respostas = new ArrayList<>();
        for (Map.Entry<String, DecisionQuestion> pergunta : perguntas().entrySet()) {
            respostas.add(mostrar(pergunta.getKey(), pergunta.getValue(), resposta));
        }
        Integer tokens = resposta.getMetadata() == null || resposta.getMetadata().getUsage() == null ? null
                : resposta.getMetadata().getUsage().getTotalTokens();
        return new Triagem(nomeDoModelo, ms, tokens, entrada, respostas, decidir(resposta, pedido));
    }

    /** As regras do <em>código</em>: o que fazer com as probabilidades. */
    static Encaminhamento decidir(DecisionResponse resposta, Pedido pedido) {
        List<String> motivos = new ArrayList<>();
        boolean revisao = false;

        String fila = Idioma.t("Triagem manual", "Manual triage");
        if (resposta.isRefused(ASSUNTO)) {
            revisao = true;
            motivos.add(Idioma.t("O modelo recusou classificar o assunto: o ticket vai para uma pessoa.",
                    "The model refused to classify the subject: the ticket goes to a person."));
        } else {
            ChoiceAnswer assunto = resposta.getChoice(ASSUNTO);
            Double p = assunto.getProbability();
            if (p != null && p < pedido.confiancaMinima()) {
                revisao = true;
                motivos.add(Idioma.t("Assunto \"", "Subject \"") + assunto.getValue()
                        + Idioma.t("\" com ", "\" with ") + percentual(p)
                        + Idioma.t(", abaixo da confiança mínima de ", ", below the minimum confidence of ")
                        + percentual(pedido.confiancaMinima())
                        + Idioma.t(": o ticket vai para uma pessoa.", ": the ticket goes to a person."));
            } else {
                fila = filas().getOrDefault(assunto.getValue(), Idioma.t("Triagem manual", "Manual triage"));
                motivos.add(Idioma.t("Assunto \"", "Subject \"") + assunto.getValue() + "\""
                        + (p == null ? "" : Idioma.t(" com ", " with ") + percentual(p))
                        + Idioma.t(" → fila ", " → queue ") + fila + ".");
            }
        }

        int nivel = resposta.isRefused(URGENCIA) ? 1 : resposta.getScore(URGENCIA).getNearestLevel();
        boolean escalar = !resposta.isRefused(ESCALAR) && resposta.getYesNo(ESCALAR).isYes(pedido.limiarEscalar());
        if (escalar) {
            nivel = Math.max(nivel, 2);
            fila = "Supervisor (" + fila + ")";
            motivos.add(Idioma.t("Ameaça de cancelamento ou de reclamação (", "Threat of cancellation or complaint (")
                    + percentual(resposta.getYesNo(ESCALAR).getProbability())
                    + Idioma.t(" de \"sim\", limiar ", " for \"yes\", threshold ") + percentual(pedido.limiarEscalar())
                    + Idioma.t("): vai ao supervisor, prioridade ao menos alta.",
                            "): goes to the supervisor, priority at least high."));
        }
        if (!resposta.isRefused(SATISFACAO) && resposta.getScore(SATISFACAO).getNearestLevel() == 0 && nivel < 3) {
            nivel++;
            motivos.add(Idioma.t("Cliente irritado: a prioridade sobe um nível.",
                    "Upset client: the priority goes up one level."));
        }
        List<String> urgencia = niveisUrgencia();
        return new Encaminhamento(fila, urgencia.get(Math.min(nivel, urgencia.size() - 1)), escalar,
                revisao, motivos);
    }

    private static Resposta mostrar(String nome, DecisionQuestion pergunta, DecisionResponse resposta) {
        if (resposta.isRefused(nome)) {
            RefusalAnswer recusa = resposta.getAnswer(nome, RefusalAnswer.class);
            return new Resposta(nome, tipo(pergunta), pergunta.getText(),
                    Idioma.t("recusada", "refused"), List.of(), null, true, recusa.getReason());
        }
        DecisionAnswer resposta1 = resposta.getAnswer(nome);
        return switch (resposta1) {
            case YesNoAnswer sn -> new Resposta(nome, Idioma.t("sim ou não", "yes or no"), pergunta.getText(),
                    sn.isYes() ? Idioma.t("sim", "yes") : Idioma.t("não", "no"),
                    List.of(new Barra(Idioma.t("sim", "yes"), sn.getProbability(), sn.isYes()),
                            new Barra(Idioma.t("não", "no"), 1 - sn.getProbability(), !sn.isYes())), null, false, null);
            case ChoiceAnswer escolha -> {
                List<Barra> barras = new ArrayList<>();
                for (String opcao : ((ChoiceQuestion) pergunta).getOptionNames()) {
                    barras.add(new Barra(opcao, escolha.getProbability(opcao), opcao.equals(escolha.getValue())));
                }
                yield new Resposta(nome, Idioma.t("escolha", "choice"), pergunta.getText(), escolha.getValue(), barras,
                        escolha.getConfidence(), false, null);
            }
            case ScoreAnswer nota -> {
                List<String> niveis = ((ScoreQuestion) pergunta).getLevelLabels();
                List<Barra> barras = new ArrayList<>();
                for (int i = 0; i < niveis.size(); i++) {
                    Double p = nota.getProbabilities() == null || nota.getProbabilities().size() <= i ? null
                            : nota.getProbabilities().get(i);
                    barras.add(new Barra(niveis.get(i), p, i == nota.getNearestLevel()));
                }
                yield new Resposta(nome, Idioma.t("nota", "score"), pergunta.getText(),
                        niveis.get(nota.getNearestLevel()), barras, nota.getConfidence(), false, null);
            }
            default -> throw new IllegalStateException(Idioma.t("Resposta de um tipo desconhecido: ",
                    "Answer of an unknown type: ") + resposta1);
        };
    }

    private static String tipo(DecisionQuestion pergunta) {
        return pergunta instanceof ChoiceQuestion ? Idioma.t("escolha", "choice")
                : pergunta instanceof ScoreQuestion ? Idioma.t("nota", "score")
                : Idioma.t("sim ou não", "yes or no");
    }

    private static String percentual(double p) {
        return Math.round(p * 100) + "%";
    }
}
