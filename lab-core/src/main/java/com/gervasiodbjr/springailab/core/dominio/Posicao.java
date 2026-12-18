package com.gervasiodbjr.springailab.core.dominio;

import java.math.BigDecimal;

/** Quantidade de cotas de um cliente num fundo. */
public record Posicao(String codigoCliente, String cnpjFundo, BigDecimal quantidadeCotas) {
}
