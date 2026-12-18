package com.gervasiodbjr.springailab.ferramentas;

import java.util.List;

/** Pedidos prontos da tela do módulo 8. */
public final class ExemplosAprovacao {

    private static final List<Exemplo> TODOS = List.of(
            new Exemplo("aplicar", "Emitir uma ordem (pede aprovação)",
                    "Aplique R$ 10.000 do cliente C001 no Lab Renda Fixa DI FIF.", "METADATA",
                    "emitirOrdem tem requiresConfirmation = true: o modelo pede a chamada, o Spring AI pausa e nada "
                    + "executa até você aprovar ou recusar. Confira o livro de ordens antes e depois."),
            new Exemplo("resgatar", "Recusar com um motivo",
                    "Resgate R$ 5.000 do cliente C002 no Lab Renda Fixa DI FIF.", "METADATA",
                    "Recuse e escreva o motivo: o texto volta ao modelo como resultado da ferramenta e ele "
                    + "responde com base nele. Nada vai para o livro de ordens."),
            new Exemplo("misto", "Resposta com várias chamadas",
                    "Qual a posição do cliente C002? E aplique R$ 1.000 dele no Lab Multimercado Macro FIF.", "METADATA",
                    "Se o modelo pedir, na mesma resposta, uma ferramenta de leitura e a emitirOrdem, a resposta "
                    + "inteira pausa: nem a leitura roda antes da decisão. Todas as chamadas precisam de decisão."),
            new Exemplo("leitura", "Só leitura (não pausa)",
                    "Qual a posição do cliente C003?", "METADATA",
                    "posicaoCliente não exige confirmação: roda direto, sem pausa."),
            new Exemplo("tudo", "Política: confirmar tudo",
                    "Qual o valor da cota do Lab Renda Fixa DI FIF?", "TODAS",
                    "ToolCallConfirmationPolicy.forTools(...) com todos os nomes: até a leitura inofensiva pede "
                    + "aprovação."),
            new Exemplo("sem-politica", "Política: nenhuma (perigoso)",
                    "Aplique R$ 2.500 do cliente C003 no Lab Ações Dividendos FIF.", "NENHUMA",
                    "ToolCallConfirmationPolicy.none() ignora o requiresConfirmation: a ordem sai sem ninguém "
                    + "aprovar. É o que acontece quando alguém desliga a política."));

    private ExemplosAprovacao() {
    }

    public static List<Exemplo> todos() {
        return TODOS;
    }

    public record Exemplo(String id, String titulo, String pergunta, String politica, String explicacao) {
    }
}
