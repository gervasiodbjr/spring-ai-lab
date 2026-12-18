package com.gervasiodbjr.springailab.core.catalogo;

/** As fases de estudo, na ordem do planejamento (docs/planejamento.md). */
public enum Fase {

    FUNDAMENTOS(1, "Fundamentos"),
    FERRAMENTAS_E_ESTADO(2, "Ferramentas e estado"),
    DADOS(3, "Dados"),
    INTEGRACAO(4, "Integração"),
    PRODUCAO(5, "Produção"),
    PROJETO_FINAL(6, "Projeto final");

    private final int numero;
    private final String titulo;

    Fase(int numero, String titulo) {
        this.numero = numero;
        this.titulo = titulo;
    }

    public int numero() {
        return numero;
    }

    public String titulo() {
        return titulo;
    }
}
