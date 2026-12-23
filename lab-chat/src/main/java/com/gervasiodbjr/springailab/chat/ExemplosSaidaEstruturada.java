package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.chat.SaidaEstruturadaService.Alvo;
import com.gervasiodbjr.springailab.core.i18n.Idioma;

import java.util.List;

/** Exemplos prontos do módulo 4. A nota é inventada; as contas fecham, para a conferência em Java dar certo. */
public final class ExemplosSaidaEstruturada {

    private ExemplosSaidaEstruturada() {
    }

    /**
     * Nota de corretagem fictícia, no layout de texto das notas do mercado. Contas:
     * vendas 11.670,00 − compras 20.209,44 − taxas 30,14 − IRRF 0,58 = −8.570,16 (débito).
     */
    public static final String NOTA = """
            NOTA DE CORRETAGEM                         Nr. nota: 004817    Folha: 1    Data pregão: 16/12/2026
            LAB CORRETORA DE VALORES S.A. (fictícia)   CNPJ 44.444.444/0001-44
            Cliente: CARLA MENDES                      Código do cliente: C003

            NEGÓCIOS REALIZADOS
            Q  Negociação   C/V  Tipo mercado  Especificação do título   Quantidade   Preço/Ajuste   Valor/Ajuste  D/C
            1  1-BOVESPA    C    VISTA         VALE3 ON NM                      200          61,35      12.270,00  D
            1  1-BOVESPA    C    VISTA         BOVA11 CI                         50         132,80       6.640,00  D
            1  1-BOVESPA    V    VISTA         PETR4 PN N2                      300          38,90      11.670,00  C
            1  1-BOVESPA    C    FRACIONARIO   ITUB4F PN N1                      37          35,12       1.299,44  D

            RESUMO DOS NEGÓCIOS                      RESUMO FINANCEIRO
            Vendas à vista          11.670,00        Valor líquido das operações      8.539,44 D
            Compras à vista         20.209,44        Taxa de liquidação                   7,97 D
            Opções - compras             0,00        Emolumentos                          1,59 D
            Opções - vendas              0,00        Corretagem                          19,60 D
            Valor das operações     31.879,44        ISS (São Paulo)                      0,98 D
                                                     I.R.R.F. s/ operações, base 11.670,00    0,58
                                                     Líquido para 18/12/2026          8.570,16 D
            """;

    /**
     * @param alvo       o tipo Java para o qual a resposta é convertida
     * @param explicacao o que observar ao rodar
     */
    public record Exemplo(String id, String titulo, Alvo alvo, String instrucao, String documento,
                          String explicacao) {
    }

    public static List<Exemplo> todos() {
        return List.of(
                new Exemplo("nota", Idioma.t("Nota de corretagem → record", "Brokerage note → record"), Alvo.NOTA,
                        Idioma.t("Extraia todos os dados desta nota de corretagem.",
                                "Extract all the data from this brokerage note."), NOTA,
                        Idioma.t("Clique em \"Ver schema\" para ver o JSON Schema gerado a partir do record e as instruções "
                        + "que vão no fim da mensagem do usuário. Depois extraia: a conferência é feita em Java, "
                        + "com o objeto. Ligue \"Saída nativa\" e compare o prompt enviado: as instruções somem e o "
                        + "schema vai nas opções da requisição.",
                        "Click \"View schema\" to see the JSON Schema generated from the record and the instructions "
                        + "that go at the end of the user message. Then extract: the check is done in Java, "
                        + "on the object. Turn on \"Native output\" and compare the prompt sent: the instructions disappear and the "
                        + "schema goes in the request options.")),
                new Exemplo("operacoes", Idioma.t("Só as operações → List<Operacao>", "Only the trades → List<Operacao>"),
                        Alvo.OPERACOES,
                        Idioma.t("Liste as operações desta nota de corretagem.",
                                "List the trades in this brokerage note."), NOTA,
                        Idioma.t("Tipo genérico: List<Operacao>.class não existe em Java, por isso o conversor recebe um "
                        + "ParameterizedTypeReference e o schema tem \"type\": \"array\" na raiz. Com a saída nativa "
                        + "na OpenAI a chamada falha: a API de Structured Outputs só aceita objeto na raiz.",
                        "Generic type: List<Operacao>.class does not exist in Java, so the converter receives a "
                        + "ParameterizedTypeReference and the schema has \"type\": \"array\" at the root. With native output "
                        + "on OpenAI the call fails: the Structured Outputs API only accepts an object at the root.")),
                new Exemplo("mapa", Idioma.t("Sem classe → Map<String, Object>", "No class → Map<String, Object>"),
                        Alvo.MAPA,
                        Idioma.t("Monte um resumo desta nota com as chaves: cliente, data, quantidadeDeOperacoes, "
                        + "valorLiquido e sinal (D ou C).",
                        "Build a summary of this note with the keys: cliente, data, quantidadeDeOperacoes, "
                        + "valorLiquido and sinal (D or C)."), NOTA,
                        Idioma.t("O MapOutputConverter não gera schema: as instruções só pedem \"um JSON\". As chaves que "
                        + "voltam dependem do que o modelo entendeu, e os números chegam como Integer ou Double.",
                        "MapOutputConverter does not generate a schema: the instructions only ask for \"a JSON\". The keys "
                        + "that come back depend on what the model understood, and the numbers arrive as Integer or Double.")),
                new Exemplo("tickers", Idioma.t("Lista de textos → List<String>", "List of texts → List<String>"),
                        Alvo.LISTA,
                        Idioma.t("Quais ativos foram negociados nesta nota? Responda só com os códigos de negociação.",
                                "Which assets were traded in this note? Answer only with the trading codes."), NOTA,
                        Idioma.t("O ListOutputConverter pede valores separados por vírgula e quebra o texto com o "
                        + "ConversionService do Spring. Não há JSON nem schema: se o modelo escrever uma frase antes, "
                        + "ela vira o primeiro item da lista.",
                        "ListOutputConverter asks for comma-separated values and splits the text with the "
                        + "Spring ConversionService. There is no JSON or schema: if the model writes a sentence first, "
                        + "it becomes the first item of the list.")));
    }
}
