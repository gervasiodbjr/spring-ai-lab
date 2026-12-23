package com.gervasiodbjr.springailab.ferramentas;

import com.gervasiodbjr.springailab.core.i18n.Idioma;

import java.util.List;

/** Pedidos prontos da tela do módulo 8. */
public final class ExemplosAprovacao {

    private ExemplosAprovacao() {
    }

    /** Método, não constante: os textos mudam de idioma por requisição. */
    public static List<Exemplo> todos() {
        return List.of(
                new Exemplo("aplicar", Idioma.t("Emitir uma ordem (pede aprovação)", "Place an order (asks for approval)"),
                        Idioma.t("Aplique R$ 10.000 do cliente C001 no Lab Renda Fixa DI FIF.",
                                "Invest R$ 10,000 of client C001 in Lab Renda Fixa DI FIF."), "METADATA",
                        Idioma.t("emitirOrdem tem requiresConfirmation = true: o modelo pede a chamada, o Spring AI pausa e nada "
                                + "executa até você aprovar ou recusar. Confira o livro de ordens antes e depois.",
                                "emitirOrdem has requiresConfirmation = true: the model asks for the call, Spring AI pauses and nothing "
                                + "runs until you approve or decline. Check the order book before and after.")),
                new Exemplo("resgatar", Idioma.t("Recusar com um motivo", "Decline with a reason"),
                        Idioma.t("Resgate R$ 5.000 do cliente C002 no Lab Renda Fixa DI FIF.",
                                "Redeem R$ 5,000 of client C002 from Lab Renda Fixa DI FIF."), "METADATA",
                        Idioma.t("Recuse e escreva o motivo: o texto volta ao modelo como resultado da ferramenta e ele "
                                + "responde com base nele. Nada vai para o livro de ordens.",
                                "Decline and write the reason: the text goes back to the model as the tool result and it "
                                + "answers based on it. Nothing goes to the order book.")),
                new Exemplo("misto", Idioma.t("Resposta com várias chamadas", "Response with several calls"),
                        Idioma.t("Qual a posição do cliente C002? E aplique R$ 1.000 dele no Lab Multimercado Macro FIF.",
                                "What is the position of client C002? And invest R$ 1,000 of theirs in Lab Multimercado Macro FIF."),
                        "METADATA",
                        Idioma.t("Se o modelo pedir, na mesma resposta, uma ferramenta de leitura e a emitirOrdem, a resposta "
                                + "inteira pausa: nem a leitura roda antes da decisão. Todas as chamadas precisam de decisão.",
                                "If the model asks, in the same response, for a read tool and for emitirOrdem, the whole response "
                                + "pauses: not even the read runs before the decision. Every call needs a decision.")),
                new Exemplo("leitura", Idioma.t("Só leitura (não pausa)", "Read only (does not pause)"),
                        Idioma.t("Qual a posição do cliente C003?", "What is the position of client C003?"), "METADATA",
                        Idioma.t("posicaoCliente não exige confirmação: roda direto, sem pausa.",
                                "posicaoCliente does not require confirmation: it runs straight away, without a pause.")),
                new Exemplo("tudo", Idioma.t("Política: confirmar tudo", "Policy: confirm everything"),
                        Idioma.t("Qual o valor da cota do Lab Renda Fixa DI FIF?",
                                "What is the unit price of Lab Renda Fixa DI FIF?"), "TODAS",
                        Idioma.t("ToolCallConfirmationPolicy.forTools(...) com todos os nomes: até a leitura inofensiva pede "
                                + "aprovação.",
                                "ToolCallConfirmationPolicy.forTools(...) with all names: even the harmless read asks "
                                + "for approval.")),
                new Exemplo("sem-politica", Idioma.t("Política: nenhuma (perigoso)", "Policy: none (dangerous)"),
                        Idioma.t("Aplique R$ 2.500 do cliente C003 no Lab Ações Dividendos FIF.",
                                "Invest R$ 2,500 of client C003 in Lab Ações Dividendos FIF."), "NENHUMA",
                        Idioma.t("ToolCallConfirmationPolicy.none() ignora o requiresConfirmation: a ordem sai sem ninguém "
                                + "aprovar. É o que acontece quando alguém desliga a política.",
                                "ToolCallConfirmationPolicy.none() ignores requiresConfirmation: the order goes out without anyone "
                                + "approving. This is what happens when someone turns the policy off.")));
    }

    public record Exemplo(String id, String titulo, String pergunta, String politica, String explicacao) {
    }
}
