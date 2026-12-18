package com.gervasiodbjr.springailab.core.dominio;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Base em memória do domínio fictício, usada por todos os módulos.
 * Nomes, CNPJs e valores são inventados.
 */
public final class DadosSinteticos {

    public static final List<Fundo> FUNDOS = List.of(
            new Fundo("11.111.111/0001-11", "Lab Renda Fixa DI FIF", "Renda Fixa",
                    new BigDecimal("1250000000.00"), new BigDecimal("3.418275")),
            new Fundo("22.222.222/0001-22", "Lab Multimercado Macro FIF", "Multimercado",
                    new BigDecimal("480000000.00"), new BigDecimal("2.104533")),
            new Fundo("33.333.333/0001-33", "Lab Ações Dividendos FIF", "Ações",
                    new BigDecimal("215000000.00"), new BigDecimal("1.876410")));

    public static final List<Cliente> CLIENTES = List.of(
            new Cliente("C001", "Ana Ribeiro", "Conservador"),
            new Cliente("C002", "Bruno Tavares", "Moderado"),
            new Cliente("C003", "Carla Mendes", "Arrojado"));

    public static final List<Posicao> POSICOES = List.of(
            new Posicao("C001", "11.111.111/0001-11", new BigDecimal("150000.000000")),
            new Posicao("C002", "11.111.111/0001-11", new BigDecimal("40000.000000")),
            new Posicao("C002", "22.222.222/0001-22", new BigDecimal("25000.000000")),
            new Posicao("C003", "33.333.333/0001-33", new BigDecimal("90000.000000")));

    private DadosSinteticos() {
    }

    public static Optional<Fundo> fundo(String cnpj) {
        return FUNDOS.stream().filter(fundo -> fundo.cnpj().equals(cnpj)).findFirst();
    }

    public static List<Posicao> posicoesDoCliente(String codigoCliente) {
        return POSICOES.stream().filter(posicao -> posicao.codigoCliente().equals(codigoCliente)).toList();
    }
}
