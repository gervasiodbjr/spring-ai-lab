package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.chat.SaidaEstruturadaService.Alvo;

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
                new Exemplo("nota", "Nota de corretagem → record", Alvo.NOTA,
                        "Extraia todos os dados desta nota de corretagem.", NOTA,
                        "Clique em \"Ver schema\" para ver o JSON Schema gerado a partir do record e as instruções "
                        + "que vão no fim da mensagem do usuário. Depois extraia: a conferência é feita em Java, "
                        + "com o objeto. Ligue \"Saída nativa\" e compare o prompt enviado: as instruções somem e o "
                        + "schema vai nas opções da requisição."),
                new Exemplo("operacoes", "Só as operações → List<Operacao>", Alvo.OPERACOES,
                        "Liste as operações desta nota de corretagem.", NOTA,
                        "Tipo genérico: List<Operacao>.class não existe em Java, por isso o conversor recebe um "
                        + "ParameterizedTypeReference e o schema tem \"type\": \"array\" na raiz. Com a saída nativa "
                        + "na OpenAI a chamada falha: a API de Structured Outputs só aceita objeto na raiz."),
                new Exemplo("mapa", "Sem classe → Map<String, Object>", Alvo.MAPA,
                        "Monte um resumo desta nota com as chaves: cliente, data, quantidadeDeOperacoes, "
                        + "valorLiquido e sinal (D ou C).", NOTA,
                        "O MapOutputConverter não gera schema: as instruções só pedem \"um JSON\". As chaves que "
                        + "voltam dependem do que o modelo entendeu, e os números chegam como Integer ou Double."),
                new Exemplo("tickers", "Lista de textos → List<String>", Alvo.LISTA,
                        "Quais ativos foram negociados nesta nota? Responda só com os códigos de negociação.", NOTA,
                        "O ListOutputConverter pede valores separados por vírgula e quebra o texto com o "
                        + "ConversionService do Spring. Não há JSON nem schema: se o modelo escrever uma frase antes, "
                        + "ela vira o primeiro item da lista."));
    }
}
