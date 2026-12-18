package com.gervasiodbjr.springailab.ferramentas;

import java.util.List;
import java.util.Set;

/** Perguntas prontas da tela do módulo 6, cada uma exercitando um comportamento do tool calling. */
public final class ExemplosFerramentas {

    private static final Set<String> TODAS = Set.of("listarFundos", "consultarCotacao", "posicaoCliente", "minhaPosicao");

    private static final List<Exemplo> TODOS = List.of(
            new Exemplo("cotacao", "Uma ferramenta",
                    "Qual o valor da cota do Lab Renda Fixa DI FIF?", TODAS, "",
                    "O modelo devolve um pedido de chamada (nome + argumentos em JSON), o Spring AI executa o método Java e "
                    + "manda o resultado de volta: duas idas ao modelo para uma ferramenta."),
            new Exemplo("posicao", "Argumento extraído do texto",
                    "Quanto a cliente C002 tem aplicado no total? Detalhe por fundo.", TODAS, "",
                    "O código C002 sai da pergunta e entra como argumento da ferramenta posicaoCliente."),
            new Exemplo("encadeada", "Duas ferramentas em sequência",
                    "Qual é o fundo com o maior patrimônio líquido e quanto vale a cota dele?", TODAS, "",
                    "Pode haver mais de uma rodada: listarFundos primeiro e, com o resultado, consultarCotacao. "
                    + "Modelos fortes pedem as duas; os pequenos às vezes respondem só com a primeira."),
            new Exemplo("contexto", "ToolContext (dado que o modelo não vê)",
                    "Qual é o meu saldo total aplicado?", TODAS, "C003",
                    "minhaPosicao não tem parâmetros: o código do cliente logado vai em .toolContext(...) e só o método "
                    + "Java o lê. Procure C003 no corpo da requisição: ele não está lá."),
            new Exemplo("erro", "Ferramenta que falha",
                    "Qual a posição da cliente C999?", TODAS, "",
                    "O método lança IllegalArgumentException. O Spring AI devolve a mensagem ao modelo como resultado da "
                    + "ferramenta e ele explica o problema (ou tenta de novo com outro código)."),
            new Exemplo("sem-ferramentas", "Sem ferramentas (para comparar)",
                    "Qual o valor da cota do Lab Renda Fixa DI FIF?", Set.of(), "",
                    "Mesma pergunta do primeiro exemplo, sem nenhuma tool registrada: o modelo não tem como saber o valor "
                    + "e responde que não sabe ou inventa um número."));

    private ExemplosFerramentas() {
    }

    public static List<Exemplo> todos() {
        return TODOS;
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
