package com.gervasiodbjr.springailab.decision;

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

    static final List<String> NIVEIS_URGENCIA = List.of("baixa", "média", "alta", "crítica");
    static final List<String> NIVEIS_SATISFACAO = List.of("irritado", "neutro", "satisfeito");
    static final Map<String, String> FILAS = Map.of(
            "resgate", "Operações de cotistas",
            "cobranca", "Financeiro",
            "acesso", "Suporte técnico",
            "informe", "Relacionamento",
            "outro", "Triagem manual");

    private final ProvedoresIA provedores;

    public TriagemService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    /** O que a tela manda. {@code dadosDoCliente} usa {@code DecisionInput.fields}; sem ele, só o texto. */
    public record Pedido(String provedor, String modelo, String ticket, boolean dadosDoCliente, int ticketsNoMes,
                         double confiancaMinima, double limiarEscalar) {

        public Pedido {
            if (ticket == null || ticket.isBlank()) {
                throw new IllegalArgumentException("Escreva o texto do ticket.");
            }
            if (confiancaMinima < 0 || confiancaMinima > 1 || limiarEscalar < 0 || limiarEscalar > 1) {
                throw new IllegalArgumentException("Os limiares ficam entre 0 e 1.");
            }
            if (ticketsNoMes < 0) {
                throw new IllegalArgumentException("A quantidade de tickets no mês não pode ser negativa.");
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
        Map<String, DecisionQuestion> perguntas = new LinkedHashMap<>();
        perguntas.put(ASSUNTO, ChoiceQuestion.builder()
                .text("Qual é o assunto principal do ticket?")
                .option("resgate", "Pedido, prazo ou valor de um resgate ou de uma aplicação em fundo")
                .option("cobranca", "Taxas, tarifas ou uma cobrança que o cliente não reconhece")
                .option("acesso", "Login, senha, token ou erro no aplicativo ou no site")
                .option("informe", "Informe de rendimentos, extrato, nota ou outro documento")
                .option("outro", "Qualquer outro assunto, ou mais de um sem um principal")
                .build());
        perguntas.put(URGENCIA, ScoreQuestion.builder()
                .text("Quão urgente é atender este ticket?")
                .level("baixa", "Dúvida geral, sem prazo e sem prejuízo")
                .level("média", "Precisa de resposta em alguns dias")
                .level("alta", "Há prazo próximo ou dinheiro parado")
                .level("crítica", "Prejuízo financeiro em curso ou risco regulatório")
                .build());
        perguntas.put(ESCALAR, YesNoQuestion.builder()
                .text("O cliente ameaça cancelar a conta ou reclamar à ouvidoria, ao Procon ou à CVM?")
                .whenYes("O texto cita cancelamento, ouvidoria, Procon, CVM, Banco Central ou processo")
                .whenNo("O cliente só pede ajuda ou informação, sem ameaça")
                .build());
        perguntas.put(SATISFACAO, ScoreQuestion.of("Qual é o humor do cliente?", NIVEIS_SATISFACAO.toArray(String[]::new)));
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

        String fila = "Triagem manual";
        if (resposta.isRefused(ASSUNTO)) {
            revisao = true;
            motivos.add("O modelo recusou classificar o assunto: o ticket vai para uma pessoa.");
        } else {
            ChoiceAnswer assunto = resposta.getChoice(ASSUNTO);
            Double p = assunto.getProbability();
            if (p != null && p < pedido.confiancaMinima()) {
                revisao = true;
                motivos.add("Assunto \"" + assunto.getValue() + "\" com " + percentual(p)
                        + ", abaixo da confiança mínima de " + percentual(pedido.confiancaMinima())
                        + ": o ticket vai para uma pessoa.");
            } else {
                fila = FILAS.getOrDefault(assunto.getValue(), "Triagem manual");
                motivos.add("Assunto \"" + assunto.getValue() + "\"" + (p == null ? "" : " com " + percentual(p))
                        + " → fila " + fila + ".");
            }
        }

        int nivel = resposta.isRefused(URGENCIA) ? 1 : resposta.getScore(URGENCIA).getNearestLevel();
        boolean escalar = !resposta.isRefused(ESCALAR) && resposta.getYesNo(ESCALAR).isYes(pedido.limiarEscalar());
        if (escalar) {
            nivel = Math.max(nivel, 2);
            fila = "Supervisor (" + fila + ")";
            motivos.add("Ameaça de cancelamento ou de reclamação (" + percentual(resposta.getYesNo(ESCALAR).getProbability())
                    + " de \"sim\", limiar " + percentual(pedido.limiarEscalar()) + "): vai ao supervisor, prioridade ao menos alta.");
        }
        if (!resposta.isRefused(SATISFACAO) && resposta.getScore(SATISFACAO).getNearestLevel() == 0 && nivel < 3) {
            nivel++;
            motivos.add("Cliente irritado: a prioridade sobe um nível.");
        }
        return new Encaminhamento(fila, NIVEIS_URGENCIA.get(Math.min(nivel, NIVEIS_URGENCIA.size() - 1)), escalar,
                revisao, motivos);
    }

    private static Resposta mostrar(String nome, DecisionQuestion pergunta, DecisionResponse resposta) {
        if (resposta.isRefused(nome)) {
            RefusalAnswer recusa = resposta.getAnswer(nome, RefusalAnswer.class);
            return new Resposta(nome, tipo(pergunta), pergunta.getText(), "recusada", List.of(), null, true,
                    recusa.getReason());
        }
        DecisionAnswer resposta1 = resposta.getAnswer(nome);
        return switch (resposta1) {
            case YesNoAnswer sn -> new Resposta(nome, "sim ou não", pergunta.getText(), sn.isYes() ? "sim" : "não",
                    List.of(new Barra("sim", sn.getProbability(), sn.isYes()),
                            new Barra("não", 1 - sn.getProbability(), !sn.isYes())), null, false, null);
            case ChoiceAnswer escolha -> {
                List<Barra> barras = new ArrayList<>();
                for (String opcao : ((ChoiceQuestion) pergunta).getOptionNames()) {
                    barras.add(new Barra(opcao, escolha.getProbability(opcao), opcao.equals(escolha.getValue())));
                }
                yield new Resposta(nome, "escolha", pergunta.getText(), escolha.getValue(), barras,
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
                yield new Resposta(nome, "nota", pergunta.getText(), niveis.get(nota.getNearestLevel()), barras,
                        nota.getConfidence(), false, null);
            }
            default -> throw new IllegalStateException("Resposta de um tipo desconhecido: " + resposta1);
        };
    }

    private static String tipo(DecisionQuestion pergunta) {
        return pergunta instanceof ChoiceQuestion ? "escolha" : pergunta instanceof ScoreQuestion ? "nota" : "sim ou não";
    }

    private static String percentual(double p) {
        return Math.round(p * 100) + "%";
    }
}
