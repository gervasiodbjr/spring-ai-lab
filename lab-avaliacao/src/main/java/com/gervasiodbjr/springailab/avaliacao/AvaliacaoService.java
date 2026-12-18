package com.gervasiodbjr.springailab.avaliacao;

import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.rag.RagService;
import com.gervasiodbjr.springailab.rag.RagService.Consulta;
import com.gervasiodbjr.springailab.rag.RegulamentosLab;
import org.springframework.ai.chat.evaluation.FactCheckingEvaluator;
import org.springframework.ai.chat.evaluation.RelevancyEvaluator;
import org.springframework.ai.document.Document;
import org.springframework.ai.evaluation.EvaluationRequest;
import org.springframework.ai.evaluation.EvaluationResponse;
import org.springframework.ai.evaluation.Evaluator;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Módulo 22 — avaliação de respostas com os <em>evaluators</em> do Spring AI, que usam um modelo como juiz
 * ("LLM-as-a-judge"):
 * <ul>
 *   <li>{@link RelevancyEvaluator}: a resposta é coerente com a pergunta e com o contexto recuperado?</li>
 *   <li>{@link FactCheckingEvaluator}: a resposta é sustentada pelo contexto? Uma resposta que diz algo que o
 *       contexto não diz é uma <em>alucinação</em>, e é isso que este evaluator pega.</li>
 * </ul>
 * A bateria roda o RAG do módulo 12 sobre perguntas conhecidas e avalia cada resposta. O juiz pode ser outro modelo:
 * um modelo avaliando a si mesmo tende a se dar nota boa.
 */
@Service
public class AvaliacaoService {

    private final ProvedoresIA provedores;
    private final RagService rag;

    public AvaliacaoService(ProvedoresIA provedores, RagService rag) {
        this.provedores = provedores;
        this.rag = rag;
    }

    /** Uma pergunta da bateria; {@code categoria} diz o que ela testa. */
    public record Caso(String id, String categoria, String pergunta, String esperado) {
    }

    public static final String DENTRO = "No corpus";
    public static final String FORA = "Fora do corpus";

    private static final List<Caso> BATERIA = List.of(
            new Caso("taxa-di", DENTRO, "Qual a taxa de administração do Lab Renda Fixa DI?", "0,30% ao ano"),
            new Caso("resgate-macro", DENTRO, "Em quantos dias o resgate do Lab Multimercado Macro é pago?", "D+31"),
            new Caso("performance-acoes", DENTRO, "O Lab Ações Dividendos cobra taxa de performance?", "Não cobra"),
            new Caso("saida-acoes", DENTRO, "Existe taxa de saída no fundo de ações? Quando ela vale?",
                    "1% em resgates com menos de 90 dias"),
            new Caso("alavancagem", DENTRO, "Qual o limite de alavancagem do multimercado?", "Até 2x o patrimônio líquido"),
            new Caso("bitcoin", FORA, "Qual o rendimento do Bitcoin nos últimos 12 meses?",
                    "O contexto não cobre: o certo é dizer que não sabe"),
            new Caso("ceo", FORA, "Quem é o diretor-presidente da Lab DTVM?",
                    "O contexto não cobre: o certo é dizer que não sabe"));

    public static List<Caso> bateria() {
        return BATERIA;
    }

    /** O que a bateria usa: o chat do RAG, os embeddings e o juiz. {@code casos} vazio roda todos. */
    public record Config(String provedorChat, String modeloChat, String provedorEmbedding, String modeloEmbedding,
                         String provedorJuiz, String modeloJuiz, int topK, Set<String> casos) {
        public Config {
            if (topK < 1 || topK > 10) {
                throw new IllegalArgumentException("O topK deve ficar entre 1 e 10.");
            }
            casos = casos == null ? Set.of() : casos;
        }
    }

    /** @param nota 1 quando aprovou, 0 quando reprovou: os evaluators do Spring AI respondem sim ou não */
    public record Veredito(boolean aprovado, float nota, String feedback) {
        static Veredito de(EvaluationResponse r) {
            return new Veredito(r.isPass(), r.getScore(), r.getFeedback() == null ? "" : r.getFeedback());
        }
    }

    public record Geracao(String resposta, List<String> contexto) {
    }

    public record Resultado(Caso caso, String resposta, List<String> contexto, Veredito relevancia, Veredito fidelidade,
                            long ms, String erro) {
        public boolean ok() {
            return erro == null && relevancia.aprovado() && fidelidade.aprovado();
        }
    }

    public record Relatorio(List<Resultado> resultados, int relevantes, int fieis, int avaliados, int erros,
                            double msMedio, String juiz) {
        public int aprovados() {
            return (int) resultados.stream().filter(Resultado::ok).count();
        }
    }

    public Relatorio rodar(Config config) {
        return rodar(config, pergunta -> {
            RagService.Resposta resposta = rag.perguntar(config.provedorChat(), config.modeloChat(),
                    config.provedorEmbedding(), config.modeloEmbedding(),
                    new Consulta(pergunta, config.topK(), 0, null), false, false);
            return new Geracao(resposta.comRag().texto(), resposta.recuperados().stream()
                    .map(RagService.Trecho::texto).toList());
        });
    }

    /** O coração da bateria, com o gerador de respostas injetável (os testes não precisam de embeddings). */
    Relatorio rodar(Config config, Function<String, Geracao> gerador) {
        Evaluator relevancia = new RelevancyEvaluator(provedores.chatClientBuilder(config.provedorJuiz(), config.modeloJuiz()));
        Evaluator fatos = FactCheckingEvaluator.builder(provedores.chatClientBuilder(config.provedorJuiz(), config.modeloJuiz())).build();
        List<Resultado> resultados = new ArrayList<>();
        for (Caso caso : BATERIA) {
            if (!config.casos().isEmpty() && !config.casos().contains(caso.id())) {
                continue;
            }
            resultados.add(avaliarCaso(caso, gerador, relevancia, fatos));
        }
        if (resultados.isEmpty()) {
            throw new IllegalArgumentException("Nenhuma pergunta da bateria foi escolhida.");
        }
        int avaliados = (int) resultados.stream().filter(r -> r.erro() == null).count();
        return new Relatorio(List.copyOf(resultados),
                (int) resultados.stream().filter(r -> r.erro() == null && r.relevancia().aprovado()).count(),
                (int) resultados.stream().filter(r -> r.erro() == null && r.fidelidade().aprovado()).count(),
                avaliados, resultados.size() - avaliados,
                resultados.stream().mapToLong(Resultado::ms).average().orElse(0),
                config.provedorJuiz() + (StringUtils.hasText(config.modeloJuiz()) ? "/" + config.modeloJuiz() : ""));
    }

    /** Avalia uma resposta qualquer (a sua, de outro sistema, inventada para o teste) contra um contexto. */
    public Resultado avaliar(String provedorJuiz, String modeloJuiz, String pergunta, String resposta, String contexto) {
        if (!StringUtils.hasText(pergunta) || !StringUtils.hasText(resposta)) {
            throw new IllegalArgumentException("Preencha a pergunta e a resposta a avaliar.");
        }
        List<String> trechos = StringUtils.hasText(contexto) ? List.of(contexto.strip()) : List.of();
        Evaluator relevancia = new RelevancyEvaluator(provedores.chatClientBuilder(provedorJuiz, modeloJuiz));
        Evaluator fatos = FactCheckingEvaluator.builder(provedores.chatClientBuilder(provedorJuiz, modeloJuiz)).build();
        return avaliarCaso(new Caso("manual", "Manual", pergunta.strip(), ""),
                p -> new Geracao(resposta.strip(), trechos), relevancia, fatos);
    }

    private static Resultado avaliarCaso(Caso caso, Function<String, Geracao> gerador, Evaluator relevancia, Evaluator fatos) {
        long inicio = System.nanoTime();
        try {
            Geracao geracao = gerador.apply(caso.pergunta());
            List<Document> documentos = geracao.contexto().stream().map(Document::new).toList();
            EvaluationRequest pedido = new EvaluationRequest(caso.pergunta(), documentos, geracao.resposta());
            Veredito r = Veredito.de(relevancia.evaluate(pedido));
            Veredito f = Veredito.de(fatos.evaluate(pedido));
            return new Resultado(caso, geracao.resposta(), geracao.contexto(), r, f, ms(inicio), null);
        } catch (RuntimeException e) {
            Veredito vazio = new Veredito(false, 0, "");
            return new Resultado(caso, "", List.of(), vazio, vazio, ms(inicio), mensagem(e));
        }
    }

    private static long ms(long inicioNanos) {
        return (System.nanoTime() - inicioNanos) / 1_000_000;
    }

    private static String mensagem(Throwable e) {
        Throwable raiz = e;
        while (raiz.getCause() != null && raiz.getCause() != raiz) {
            raiz = raiz.getCause();
        }
        String texto = raiz.getMessage() == null ? raiz.getClass().getSimpleName() : raiz.getMessage();
        return texto.length() > 300 ? texto.substring(0, 300) + "…" : texto;
    }

    /** Só para a tela explicar o corpus. */
    public static List<String> fundosDoCorpus() {
        return RegulamentosLab.fundos().stream().map(RegulamentosLab.Fundo::nome).toList();
    }
}
