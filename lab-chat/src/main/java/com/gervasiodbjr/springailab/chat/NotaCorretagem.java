package com.gervasiodbjr.springailab.chat;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.gervasiodbjr.springailab.core.i18n.Idioma;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Módulo 4 — o alvo da extração: uma nota de corretagem como record Java.
 * <p>
 * O {@code BeanOutputConverter} gera o JSON Schema a partir deste tipo (via victools): records aninhados viram
 * objetos, enums viram {@code "enum": [...]}, {@code LocalDate} vira {@code "format": "date"} e as descrições de
 * {@link JsonPropertyDescription} vão para o schema, onde o modelo as lê.
 */
public record NotaCorretagem(
        @JsonPropertyDescription("Número da nota") String numero,
        @JsonPropertyDescription("Data do pregão, no formato ISO yyyy-MM-dd") LocalDate dataPregao,
        @JsonPropertyDescription("Nome da corretora que emitiu a nota") String corretora,
        @JsonPropertyDescription("Nome do cliente") String cliente,
        @JsonPropertyDescription("Código do cliente na corretora") String codigoCliente,
        @JsonPropertyDescription("Uma entrada por linha de negócio realizado") List<Operacao> operacoes,
        ResumoFinanceiro resumo) {

    public enum TipoOperacao { COMPRA, VENDA }

    public enum Mercado { VISTA, FRACIONARIO, OPCAO_COMPRA, OPCAO_VENDA, TERMO }

    public enum Sinal { DEBITO, CREDITO }

    public record Operacao(
            @JsonPropertyDescription("C na nota = COMPRA, V = VENDA") TipoOperacao tipo,
            Mercado mercado,
            @JsonPropertyDescription("Código de negociação, ex.: PETR4, ITUB4F") String ticker,
            @JsonPropertyDescription("Especificação do título como aparece na nota") String especificacao,
            int quantidade,
            @JsonPropertyDescription("Preço unitário em reais") BigDecimal preco,
            @JsonPropertyDescription("Valor da operação em reais (quantidade x preço)") BigDecimal valor) {
    }

    public record ResumoFinanceiro(
            @JsonPropertyDescription("Total das vendas à vista") BigDecimal vendasVista,
            @JsonPropertyDescription("Total das compras à vista") BigDecimal comprasVista,
            BigDecimal taxaLiquidacao,
            BigDecimal emolumentos,
            BigDecimal corretagem,
            BigDecimal iss,
            @JsonPropertyDescription("I.R.R.F. retido sobre operações") BigDecimal irrf,
            @JsonPropertyDescription("Valor líquido da nota, sempre positivo; o sinal vai em sinalLiquido")
            BigDecimal valorLiquido,
            Sinal sinalLiquido,
            @JsonPropertyDescription("Data de liquidação (\"Líquido para\"), no formato ISO yyyy-MM-dd")
            LocalDate dataLiquidacao) {
    }

    /** Uma conferência feita em Java sobre o objeto extraído. */
    public record Conferencia(String descricao, String esperado, String extraido, boolean ok) {
    }

    /**
     * Confere as contas da nota com o objeto já tipado: prova de que o resultado é um objeto Java de verdade, com
     * {@code BigDecimal} e enums, e não só um texto parecido com JSON. Campos nulos (o modelo não achou) não quebram:
     * a conferência aparece como falha.
     */
    public List<Conferencia> conferir() {
        List<Conferencia> conferencias = new ArrayList<>();
        List<Operacao> lista = operacoes == null ? List.of() : operacoes;

        for (Operacao op : lista) {
            if (op == null) continue;
            BigDecimal esperado = op.preco() == null ? null
                    : op.preco().multiply(BigDecimal.valueOf(op.quantidade())).setScale(2, RoundingMode.HALF_UP);
            conferencias.add(comparar(op.ticker() + Idioma.t(": quantidade × preço", ": quantity × price"),
                    esperado, op.valor()));
        }
        if (resumo == null) {
            conferencias.add(new Conferencia(Idioma.t("Resumo financeiro", "Financial summary"),
                    Idioma.t("presente", "present"), Idioma.t("ausente", "missing"), false));
            return conferencias;
        }
        conferencias.add(comparar(Idioma.t("Soma das vendas", "Sum of sales"),
                somar(lista, TipoOperacao.VENDA), resumo.vendasVista()));
        conferencias.add(comparar(Idioma.t("Soma das compras", "Sum of purchases"),
                somar(lista, TipoOperacao.COMPRA), resumo.comprasVista()));

        BigDecimal liquido = liquidoCalculado();
        BigDecimal extraido = resumo.valorLiquido() == null || resumo.sinalLiquido() == null ? null
                : resumo.sinalLiquido() == Sinal.DEBITO ? resumo.valorLiquido().negate() : resumo.valorLiquido();
        conferencias.add(comparar(Idioma.t("Líquido = vendas − compras − taxas − IRRF (negativo = débito)",
                "Net = sales − purchases − fees − IRRF (negative = debit)"), liquido, extraido));
        return conferencias;
    }

    private BigDecimal liquidoCalculado() {
        BigDecimal[] partes = {resumo.vendasVista(), resumo.comprasVista(), resumo.taxaLiquidacao(),
                resumo.emolumentos(), resumo.corretagem(), resumo.iss(), resumo.irrf()};
        for (BigDecimal parte : partes) {
            if (parte == null) return null;
        }
        return resumo.vendasVista().subtract(resumo.comprasVista()).subtract(resumo.taxaLiquidacao())
                .subtract(resumo.emolumentos()).subtract(resumo.corretagem()).subtract(resumo.iss())
                .subtract(resumo.irrf());
    }

    private static BigDecimal somar(List<Operacao> operacoes, TipoOperacao tipo) {
        BigDecimal soma = BigDecimal.ZERO;
        for (Operacao op : operacoes) {
            if (op == null || op.tipo() != tipo) continue;
            if (op.valor() == null) return null;
            soma = soma.add(op.valor());
        }
        return soma;
    }

    private static Conferencia comparar(String descricao, BigDecimal esperado, BigDecimal extraido) {
        boolean ok = esperado != null && extraido != null && esperado.compareTo(extraido) == 0;
        return new Conferencia(descricao, texto(esperado), texto(extraido), ok);
    }

    private static String texto(BigDecimal valor) {
        return Objects.toString(valor == null ? null : valor.setScale(2, RoundingMode.HALF_UP).toPlainString(), "—");
    }
}
