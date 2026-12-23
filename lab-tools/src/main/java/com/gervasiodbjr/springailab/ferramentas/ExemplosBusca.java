package com.gervasiodbjr.springailab.ferramentas;

import com.gervasiodbjr.springailab.core.i18n.Idioma;

import java.util.List;

/** Perguntas prontas da tela do módulo 7. */
public final class ExemplosBusca {

    private ExemplosBusca() {
    }

    /** Método, não constante: os textos mudam de idioma por requisição. */
    public static List<Exemplo> todos() {
        return List.of(
                new Exemplo("cotacao", Idioma.t("Ferramenta real: cotação", "Real tool: unit price"),
                        Idioma.t("Qual o valor da cota do Lab Renda Fixa DI FIF?",
                                "What is the unit price of Lab Renda Fixa DI FIF?"),
                        Idioma.t("O modelo busca algo como \"cota\", o índice devolve consultarCotacao entre outras, e só essas vão na "
                                + "rodada seguinte. Esta ferramenta é real, com os dados do módulo 6.",
                                "The model searches for something like \"unit price\", the index returns consultarCotacao among others, and only those go in "
                                + "the next round. This tool is real, with the module 6 data.")),
                new Exemplo("posicao", Idioma.t("Ferramenta real: posição do cliente", "Real tool: client position"),
                        Idioma.t("Quanto o cliente C002 tem aplicado no total?",
                                "How much has client C002 invested in total?"),
                        Idioma.t("O mesmo caminho para posicaoCliente, outra das 3 ferramentas reais.",
                                "The same path for posicaoCliente, another of the 3 real tools.")),
                new Exemplo("taxa", Idioma.t("Ferramenta fictícia: taxa de administração",
                                "Fictitious tool: administration fee"),
                        Idioma.t("Qual a taxa de administração do Lab Multimercado Macro FIF?",
                                "What is the administration fee of Lab Multimercado Macro FIF?"),
                        Idioma.t("consultarTaxaAdministracao é uma das 48 fictícias: devolve um texto sintético, mas o modelo só a "
                                + "conhece depois da busca.",
                                "consultarTaxaAdministracao is one of the 48 fictitious ones: it returns synthetic text, but the model only "
                                + "knows it after the search.")),
                new Exemplo("imposto", Idioma.t("Várias ferramentas candidatas", "Several candidate tools"),
                        Idioma.t("Quanto de imposto de renda eu pagaria resgatando R$ 50.000 de um fundo de renda fixa depois de 400 dias?",
                                "How much income tax would I pay redeeming R$ 50,000 from a fixed income fund after 400 days?"),
                        Idioma.t("Tributário tem várias ferramentas parecidas (IR, IOF, come-cotas, alíquota): veja quantas a busca "
                                + "devolve e qual o modelo escolhe.",
                                "Tax has several similar tools (IR, IOF, come-cotas, tax rate): see how many the search "
                                + "returns and which one the model chooses.")),
                new Exemplo("sem-ferramenta", Idioma.t("Nenhuma ferramenta serve", "No tool fits"),
                        Idioma.t("Qual a previsão do tempo para amanhã em São Paulo?",
                                "What is the weather forecast for tomorrow in São Paulo?"),
                        Idioma.t("Nenhuma das 51 ferramentas trata disso. O modelo pode buscar e não achar nada, ou nem buscar.",
                                "None of the 51 tools deals with this. The model may search and find nothing, or not search at all.")));
    }

    public record Exemplo(String id, String titulo, String pergunta, String explicacao) {
    }
}
