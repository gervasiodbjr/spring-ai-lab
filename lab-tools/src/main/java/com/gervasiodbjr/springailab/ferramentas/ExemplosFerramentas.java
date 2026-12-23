package com.gervasiodbjr.springailab.ferramentas;

import com.gervasiodbjr.springailab.core.i18n.Idioma;

import java.util.List;
import java.util.Set;

/** Perguntas prontas da tela do módulo 6, cada uma exercitando um comportamento do tool calling. */
public final class ExemplosFerramentas {

    private static final Set<String> TODAS = Set.of("listarFundos", "consultarCotacao", "posicaoCliente", "minhaPosicao");

    private ExemplosFerramentas() {
    }

    /** Método, não constante: os textos mudam de idioma por requisição. */
    public static List<Exemplo> todos() {
        return List.of(
                new Exemplo("cotacao", Idioma.t("Uma ferramenta", "One tool"),
                        Idioma.t("Qual o valor da cota do Lab Renda Fixa DI FIF?",
                                "What is the unit price of Lab Renda Fixa DI FIF?"), TODAS, "",
                        Idioma.t("O modelo devolve um pedido de chamada (nome + argumentos em JSON), o Spring AI executa o método Java e "
                                + "manda o resultado de volta: duas idas ao modelo para uma ferramenta.",
                                "The model returns a call request (name + arguments in JSON), Spring AI runs the Java method and "
                                + "sends the result back: two trips to the model for one tool.")),
                new Exemplo("posicao", Idioma.t("Argumento extraído do texto", "Argument extracted from the text"),
                        Idioma.t("Quanto a cliente C002 tem aplicado no total? Detalhe por fundo.",
                                "How much has client C002 invested in total? Give details per fund."), TODAS, "",
                        Idioma.t("O código C002 sai da pergunta e entra como argumento da ferramenta posicaoCliente.",
                                "The code C002 comes from the question and goes in as the argument of the posicaoCliente tool.")),
                new Exemplo("encadeada", Idioma.t("Duas ferramentas em sequência", "Two tools in sequence"),
                        Idioma.t("Qual é o fundo com o maior patrimônio líquido e quanto vale a cota dele?",
                                "Which fund has the largest net assets and how much is its unit price?"), TODAS, "",
                        Idioma.t("Pode haver mais de uma rodada: listarFundos primeiro e, com o resultado, consultarCotacao. "
                                + "Modelos fortes pedem as duas; os pequenos às vezes respondem só com a primeira.",
                                "There can be more than one round: listarFundos first and, with its result, consultarCotacao. "
                                + "Strong models ask for both; small ones sometimes answer with only the first.")),
                new Exemplo("contexto", Idioma.t("ToolContext (dado que o modelo não vê)", "ToolContext (data the model does not see)"),
                        Idioma.t("Qual é o meu saldo total aplicado?", "What is my total invested balance?"), TODAS, "C003",
                        Idioma.t("minhaPosicao não tem parâmetros: o código do cliente logado vai em .toolContext(...) e só o método "
                                + "Java o lê. Procure C003 no corpo da requisição: ele não está lá.",
                                "minhaPosicao has no parameters: the logged-in client code goes in .toolContext(...) and only the "
                                + "Java method reads it. Look for C003 in the request body: it is not there.")),
                new Exemplo("erro", Idioma.t("Ferramenta que falha", "Tool that fails"),
                        Idioma.t("Qual a posição da cliente C999?", "What is the position of client C999?"), TODAS, "",
                        Idioma.t("O método lança IllegalArgumentException. O Spring AI devolve a mensagem ao modelo como resultado da "
                                + "ferramenta e ele explica o problema (ou tenta de novo com outro código).",
                                "The method throws IllegalArgumentException. Spring AI returns the message to the model as the tool "
                                + "result and it explains the problem (or tries again with another code).")),
                new Exemplo("sem-ferramentas", Idioma.t("Sem ferramentas (para comparar)", "No tools (for comparison)"),
                        Idioma.t("Qual o valor da cota do Lab Renda Fixa DI FIF?",
                                "What is the unit price of Lab Renda Fixa DI FIF?"), Set.of(), "",
                        Idioma.t("Mesma pergunta do primeiro exemplo, sem nenhuma tool registrada: o modelo não tem como saber o valor "
                                + "e responde que não sabe ou inventa um número.",
                                "Same question as the first example, with no tool registered: the model has no way to know the value "
                                + "and answers that it does not know or makes up a number.")));
    }

    /**
     * @param ferramentas nomes das ferramentas marcadas ao carregar o exemplo
     * @param cliente     cliente logado (ToolContext); vazio = ninguém logado
     */
    public record Exemplo(String id, String titulo, String pergunta, Set<String> ferramentas, String cliente,
                          String explicacao) {
        public String ferramentasCsv() {
            return String.join(",", ferramentas);
        }
    }
}
