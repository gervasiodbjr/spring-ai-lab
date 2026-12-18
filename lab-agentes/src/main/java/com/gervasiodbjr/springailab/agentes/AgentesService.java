package com.gervasiodbjr.springailab.agentes;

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
                throw new IllegalArgumentException("Escreva a mensagem do cotista.");
            }
            if (padrao == null) {
                throw new IllegalArgumentException("Escolha um padrão.");
            }
            if (maxIteracoes < 1 || maxIteracoes > 5) {
                throw new IllegalArgumentException("O máximo de iterações fica entre 1 e 5.");
            }
            if (notaMinima < 1 || notaMinima > 10) {
                throw new IllegalArgumentException("A nota mínima fica entre 1 e 10.");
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
    // Prompts
    // -------------------------------------------------------------------------------------------------------

    static final String CONTEXTO = """
            Você trabalha no atendimento da Lab DTVM, uma administradora de fundos fictícia. \
            Escreva em português do Brasil. Nunca invente valores, prazos, números de protocolo ou dados do cotista.""";

    static final String SYS_EXTRAIR = CONTEXTO + """

            Tarefa: leia a mensagem do cotista e liste os fatos em tópicos curtos (fundo, valor, datas, o que ele pede, \
            o que ele sente). Use só o que está escrito. Se a mensagem não traz pedido nem problema, responda apenas NENHUM.""";

    static final String SYS_REDIGIR = CONTEXTO + """

            Tarefa: escreva a resposta ao cotista a partir dos fatos listados. Até 120 palavras, cordial, \
            com o próximo passo concreto.""";

    static final String SYS_REVISAR = CONTEXTO + """

            Tarefa: revise a resposta abaixo. Remova qualquer promessa de prazo, de resultado ou de rentabilidade, \
            mantenha o tom cordial e devolva só o texto final, sem comentários.""";

    static final String SYS_ROTEAR = CONTEXTO + """

            Tarefa: classifique a mensagem do cotista em uma categoria: RESGATE (pedido, prazo ou valor de resgate), \
            COBRANCA (taxas ou cobrança que ele não reconhece), ACESSO (login, token, aplicativo) ou DUVIDA_GERAL.""";

    static String sistemaDaRota(Categoria categoria) {
        return CONTEXTO + "\n\n" + switch (categoria) {
            case RESGATE -> "Você é da equipe de Operações de cotistas. Explique que o resgate segue o prazo de cotização "
                    + "do regulamento do fundo, peça o número do pedido se faltar e diga como acompanhar.";
            case COBRANCA -> "Você é da equipe do Financeiro. Explique que a cobrança será conferida no extrato, "
                    + "peça a data e o valor e descreva as taxas que um fundo costuma ter (administração e performance), "
                    + "sem afirmar qual delas foi cobrada.";
            case ACESSO -> "Você é do Suporte técnico. Dê os passos de diagnóstico (versão do aplicativo, número "
                    + "de celular cadastrado, nova solicitação do token) e diga quando abrir um chamado.";
            case DUVIDA_GERAL -> "Você é do Relacionamento. Responda de forma geral e ofereça direcionar a dúvida "
                    + "à equipe certa.";
        } + " Escreva até 120 palavras.";
    }

    static final String SYS_RISCO = CONTEXTO + """

            Tarefa: aponte riscos para a Lab DTVM nesta mensagem (ameaça de reclamação na CVM ou ouvidoria, prazo \
            regulatório, pedido que não pode ser atendido). Tópicos curtos; se não houver risco, diga "sem risco aparente".""";

    static final String SYS_HUMOR = CONTEXTO + """

            Tarefa: descreva em duas linhas o estado emocional do cotista e o quão urgente ele considera o assunto.""";

    static final String SYS_ACAO = CONTEXTO + """

            Tarefa: diga qual é a ação operacional necessária (que área age, o que verificar), em tópicos curtos.""";

    static final String SYS_AGREGAR = CONTEXTO + """

            Tarefa: com as três análises independentes abaixo (risco, humor e ação), escreva a resposta final ao \
            cotista. Até 120 palavras, cordial, com o próximo passo concreto. Não cite as análises.""";

    static final String SYS_GERAR = CONTEXTO + """

            Tarefa: escreva a resposta ao cotista. Até 120 palavras, cordial, com o próximo passo concreto. \
            Se houver críticas de uma versão anterior, corrija todas elas.""";

    static final String SYS_AVALIAR = CONTEXTO + """

            Tarefa: avalie a resposta ao cotista de 1 a 10 (empatia, precisão sem inventar dados, ausência de \
            promessa de prazo ou rentabilidade, clareza do próximo passo). Dê a nota e, se ela for menor que 10, \
            as críticas objetivas, uma por item.""";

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
            Passo fatos = texto(1, "Extrair os fatos", "extrator", SYS_EXTRAIR, mensagem);
            if (fatos.saida().strip().toUpperCase().startsWith("NENHUM")) {
                notas.add("Porta da cadeia: a mensagem não traz pedido nem problema, então o código parou aqui, sem "
                        + "chamar o redator.");
                return "Obrigado pelo contato! Se precisar de algo, é só escrever.";
            }
            Passo rascunho = texto(2, "Redigir a resposta", "redator", SYS_REDIGIR,
                    "Mensagem original:\n" + mensagem + "\n\nFatos:\n" + fatos.saida());
            return texto(3, "Revisar tom e promessas", "revisor", SYS_REVISAR, rascunho.saida()).saida();
        }

        /** Um classificador devolve a categoria como enum; o {@code switch} do código escolhe o prompt. */
        String roteamento(String mensagem) {
            Rota rota = estruturado(1, "Classificar a mensagem", "roteador", SYS_ROTEAR, mensagem, Rota.class);
            Categoria categoria = rota.categoria() == null ? Categoria.DUVIDA_GERAL : rota.categoria();
            if (rota.categoria() == null) {
                notas.add("O roteador não devolveu categoria: o código usou DUVIDA_GERAL como rota padrão.");
            }
            notas.add("Rota escolhida pelo código: " + categoria + ".");
            return texto(2, "Responder como " + categoria.name().toLowerCase(), "especialista " + categoria,
                    sistemaDaRota(categoria), mensagem).saida();
        }

        /** Três análises independentes ao mesmo tempo (sectioning) e um agregador. */
        String paralelizacao(String mensagem) {
            try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                CompletableFuture<Passo> risco = CompletableFuture.supplyAsync(
                        () -> texto(1, "Analisar o risco", "analista de risco", SYS_RISCO, mensagem, false), executor);
                CompletableFuture<Passo> humor = CompletableFuture.supplyAsync(
                        () -> texto(1, "Ler o humor", "analista de tom", SYS_HUMOR, mensagem, false), executor);
                CompletableFuture<Passo> acao = CompletableFuture.supplyAsync(
                        () -> texto(1, "Definir a ação", "analista operacional", SYS_ACAO, mensagem, false), executor);
                List<Passo> analises = new ArrayList<>();
                for (CompletableFuture<Passo> futuro : List.of(risco, humor, acao)) {
                    try {
                        analises.add(futuro.join());
                    } catch (CompletionException e) {
                        throw e.getCause() instanceof RuntimeException causa ? causa : e;
                    }
                }
                passos.addAll(analises);
                notas.add("As três análises rodaram ao mesmo tempo (threads virtuais): o tempo de parede é o da mais "
                        + "lenta, não a soma.");
                return texto(2, "Juntar as análises", "agregador", SYS_AGREGAR,
                        "Mensagem original:\n" + mensagem + "\n\nRisco:\n" + analises.get(0).saida()
                                + "\n\nHumor:\n" + analises.get(1).saida() + "\n\nAção:\n" + analises.get(2).saida())
                        .saida();
            }
        }

        /** Gera, avalia e, enquanto a nota do avaliador estiver abaixo do limiar, gera de novo com as críticas. */
        String avaliadorOtimizador(String mensagem, int maxIteracoes, int notaMinima) {
            String resposta = null;
            List<String> criticas = List.of();
            int etapa = 1;
            for (int i = 1; i <= maxIteracoes; i++) {
                String entrada = "Mensagem do cotista:\n" + mensagem;
                if (resposta != null) {
                    entrada += "\n\nVersão anterior:\n" + resposta + "\n\nCríticas a corrigir:\n- "
                            + String.join("\n- ", criticas);
                }
                resposta = texto(etapa++, "Gerar, versão " + i, "gerador", SYS_GERAR, entrada).saida();
                Avaliacao avaliacao = estruturado(etapa++, "Avaliar a versão " + i, "avaliador", SYS_AVALIAR,
                        "Mensagem do cotista:\n" + mensagem + "\n\nResposta:\n" + resposta, Avaliacao.class);
                criticas = avaliacao.criticas() == null ? List.of() : avaliacao.criticas();
                if (avaliacao.nota() >= notaMinima) {
                    notas.add("Versão " + i + " aprovada: nota " + avaliacao.nota() + " ≥ " + notaMinima
                            + " (o código compara a nota com o limiar).");
                    return resposta;
                }
                notas.add("Versão " + i + " reprovada: nota " + avaliacao.nota() + " < " + notaMinima + ".");
                if (criticas.isEmpty()) {
                    criticas = List.of("Melhore a resposta: a nota foi " + avaliacao.nota() + ".");
                }
            }
            notas.add("O limite de " + maxIteracoes + " iterações acabou sem a nota mínima: o código devolve a última "
                    + "versão. Todo laço precisa de um teto.");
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
