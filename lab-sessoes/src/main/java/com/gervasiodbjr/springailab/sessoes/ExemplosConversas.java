package com.gervasiodbjr.springailab.sessoes;

import com.gervasiodbjr.springailab.core.i18n.Idioma;

import java.util.List;

/**
 * Roteiros da tela do módulo 9. Cada um é uma conversa de várias perguntas, que o usuário envia uma a uma na mesma
 * sessão, mais a configuração (compaction, gatilho, turnos mantidos, recall) que mostra o ponto.
 * <p>
 * Os textos dependem do idioma da requisição, então são montados a cada chamada, não em campos estáticos.
 */
public final class ExemplosConversas {

    private ExemplosConversas() {
    }

    private static List<String> perfil() {
        return List.of(
                Idioma.t("Sou a Ana e prefiro renda fixa com liquidez diária.",
                        "I am Ana and I prefer fixed income with daily liquidity."),
                Idioma.t("Tenho R$ 20.000 para investir agora.",
                        "I have R$ 20,000 to invest now."),
                Idioma.t("Qual fundo da Lab DTVM combina com isso?",
                        "Which Lab DTVM fund fits this?"),
                Idioma.t("O que eu disse sobre o meu perfil no começo da conversa?",
                        "What did I say about my profile at the start of the conversation?"));
    }

    public static List<Exemplo> todos() {
        return List.of(
            new Exemplo("memoria", Idioma.t("Memória simples", "Simple memory"), "NENHUMA", 20, 10, false,
                    List.of(Idioma.t("Meu nome é Ana e quero aplicar em renda fixa com liquidez diária.",
                                    "My name is Ana and I want to invest in fixed income with daily liquidity."),
                            Idioma.t("Qual é o meu nome e o que eu quero?",
                                    "What is my name and what do I want?")),
                    Idioma.t("Sem compaction. A 2ª pergunta só funciona porque o SessionMemoryAdvisor monta o prompt com o log da "
                    + "sessão: veja \"O que o modelo recebeu\", a conversa inteira vai de novo a cada chamada. Cada "
                    + "pergunta acrescenta 2 eventos ao log (usuário e assistente).",
                    "No compaction. The 2nd question only works because the SessionMemoryAdvisor builds the prompt from the "
                    + "session log: see \"What the model received\"; the whole conversation is sent again on every call. Each "
                    + "question adds 2 events to the log (user and assistant).")),
            new Exemplo("janela", Idioma.t("Compaction por janela (descarta)", "Window compaction (discards)"),
                    "JANELA", 2, 1, false, perfil(),
                    Idioma.t("Gatilho de 2 turnos, janela de 1: na 3ª pergunta a visão passa do gatilho e a compaction tira os turnos "
                    + "antigos do prompt, sem resumir. O log continua com tudo (as linhas aparecem como \"fora da "
                    + "visão\"), mas o modelo já não enxerga o começo: na 4ª pergunta ele não sabe o perfil.",
                    "Trigger of 2 turns, window of 1: on the 3rd question the view passes the trigger and the compaction removes "
                    + "the old turns from the prompt, without summarizing. The log keeps everything (the lines appear as "
                    + "\"outside the view\"), but the model no longer sees the beginning: on the 4th question it does not know the profile.")),
            new Exemplo("resumo", Idioma.t("Compaction com resumo", "Compaction with summary"),
                    "RESUMO", 2, 1, false, perfil(),
                    Idioma.t("Mesma janela, mas com ChatModelSummarizer: antes de sair da visão, os turnos antigos viram um resumo "
                    + "feito pelo próprio modelo (uma chamada extra, mostrada abaixo). O resumo entra como evento sintético, "
                    + "e na 4ª pergunta o modelo ainda sabe o perfil. Custo: tokens e latência da chamada de resumo.",
                    "Same window, but with ChatModelSummarizer: before leaving the view, the old turns become a summary made by "
                    + "the model itself (an extra call, shown below). The summary enters as a synthetic event, and on the 4th "
                    + "question the model still knows the profile. Cost: tokens and latency of the summary call.")),
            new Exemplo("recall", Idioma.t("Janela + recall", "Window + recall"),
                    "JANELA", 2, 1, true, perfil(),
                    Idioma.t("Mesma janela sem resumo, mas com a ferramenta conversation_search (SessionRecallTools). Na 4ª pergunta "
                    + "o modelo não vê o começo no prompt, mas pode procurar no log inteiro: a compaction tira da visão, "
                    + "não do log. Depende de o modelo decidir chamar a ferramenta.",
                    "Same window without summary, but with the conversation_search tool (SessionRecallTools). On the 4th question "
                    + "the model does not see the beginning in the prompt, but it can search the whole log: compaction removes it "
                    + "from the view, not from the log. It depends on the model deciding to call the tool.")));
    }

    public record Exemplo(String id, String titulo, String compactacao, int gatilho, int manter, boolean recall,
                          List<String> perguntas, String explicacao) {
    }
}
