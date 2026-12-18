package com.gervasiodbjr.springailab.ferramentas;

import java.util.List;

/** Perguntas prontas da tela do módulo 7. */
public final class ExemplosBusca {

    private static final List<Exemplo> TODOS = List.of(
            new Exemplo("cotacao", "Ferramenta real: cotação",
                    "Qual o valor da cota do Lab Renda Fixa DI FIF?",
                    "O modelo busca algo como \"cota\", o índice devolve consultarCotacao entre outras, e só essas vão na "
                    + "rodada seguinte. Esta ferramenta é real, com os dados do módulo 6."),
            new Exemplo("posicao", "Ferramenta real: posição do cliente",
                    "Quanto o cliente C002 tem aplicado no total?",
                    "O mesmo caminho para posicaoCliente, outra das 3 ferramentas reais."),
            new Exemplo("taxa", "Ferramenta fictícia: taxa de administração",
                    "Qual a taxa de administração do Lab Multimercado Macro FIF?",
                    "consultarTaxaAdministracao é uma das 48 fictícias: devolve um texto sintético, mas o modelo só a "
                    + "conhece depois da busca."),
            new Exemplo("imposto", "Várias ferramentas candidatas",
                    "Quanto de imposto de renda eu pagaria resgatando R$ 50.000 de um fundo de renda fixa depois de 400 dias?",
                    "Tributário tem várias ferramentas parecidas (IR, IOF, come-cotas, alíquota): veja quantas a busca "
                    + "devolve e qual o modelo escolhe."),
            new Exemplo("sem-ferramenta", "Nenhuma ferramenta serve",
                    "Qual a previsão do tempo para amanhã em São Paulo?",
                    "Nenhuma das 51 ferramentas trata disso. O modelo pode buscar e não achar nada, ou nem buscar."));

    private ExemplosBusca() {
    }

    public static List<Exemplo> todos() {
        return TODOS;
    }

    public record Exemplo(String id, String titulo, String pergunta, String explicacao) {
    }
}
