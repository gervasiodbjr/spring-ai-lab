package com.gervasiodbjr.springailab.chat;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Módulo 5 — alvo da extração a partir da imagem de um comprovante (junta o módulo 4 com o 5:
 * a mídia entra no prompt e a resposta sai como record).
 */
public record ComprovanteTransferencia(
        @JsonPropertyDescription("TED, PIX, DOC...") String tipo,
        @JsonPropertyDescription("Data e hora da transferência, ISO yyyy-MM-ddTHH:mm:ss") LocalDateTime dataHora,
        @JsonPropertyDescription("Valor em reais") BigDecimal valor,
        String finalidade,
        Parte remetente,
        Parte favorecido,
        @JsonPropertyDescription("Código de autenticação, exatamente como impresso") String autenticacao) {

    public record Parte(
            String nome,
            @JsonPropertyDescription("CPF ou CNPJ como aparece (pode estar mascarado)") String documento,
            @JsonPropertyDescription("Código do banco, 3 dígitos") String banco,
            String agencia,
            String conta) {
    }
}
