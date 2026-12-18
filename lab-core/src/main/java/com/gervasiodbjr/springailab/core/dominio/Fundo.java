package com.gervasiodbjr.springailab.core.dominio;

import java.math.BigDecimal;

/** Fundo de investimento fictício administrado pela "Lab DTVM" (dados sintéticos). */
public record Fundo(String cnpj, String nome, String classe, BigDecimal patrimonioLiquido, BigDecimal valorCota) {
}
