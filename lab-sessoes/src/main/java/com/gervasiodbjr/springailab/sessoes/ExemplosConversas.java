package com.gervasiodbjr.springailab.sessoes;

import java.util.List;

/**
 * Roteiros da tela do módulo 9. Cada um é uma conversa de várias perguntas, que o usuário envia uma a uma na mesma
 * sessão, mais a configuração (compaction, gatilho, turnos mantidos, recall) que mostra o ponto.
 */
public final class ExemplosConversas {

    private static final List<String> PERFIL = List.of(
            "Sou a Ana e prefiro renda fixa com liquidez diária.",
            "Tenho R$ 20.000 para investir agora.",
            "Qual fundo da Lab DTVM combina com isso?",
            "O que eu disse sobre o meu perfil no começo da conversa?");

    private static final List<Exemplo> TODOS = List.of(
            new Exemplo("memoria", "Memória simples", "NENHUMA", 20, 10, false,
                    List.of("Meu nome é Ana e quero aplicar em renda fixa com liquidez diária.",
                            "Qual é o meu nome e o que eu quero?"),
                    "Sem compaction. A 2ª pergunta só funciona porque o SessionMemoryAdvisor monta o prompt com o log da "
                    + "sessão: veja \"O que o modelo recebeu\", a conversa inteira vai de novo a cada chamada. Cada "
                    + "pergunta acrescenta 2 eventos ao log (usuário e assistente)."),
            new Exemplo("janela", "Compaction por janela (descarta)", "JANELA", 2, 1, false, PERFIL,
                    "Gatilho de 2 turnos, janela de 1: na 3ª pergunta a visão passa do gatilho e a compaction tira os turnos "
                    + "antigos do prompt, sem resumir. O log continua com tudo (as linhas aparecem como \"fora da "
                    + "visão\"), mas o modelo já não enxerga o começo: na 4ª pergunta ele não sabe o perfil."),
            new Exemplo("resumo", "Compaction com resumo", "RESUMO", 2, 1, false, PERFIL,
                    "Mesma janela, mas com ChatModelSummarizer: antes de sair da visão, os turnos antigos viram um resumo "
                    + "feito pelo próprio modelo (uma chamada extra, mostrada abaixo). O resumo entra como evento sintético, "
                    + "e na 4ª pergunta o modelo ainda sabe o perfil. Custo: tokens e latência da chamada de resumo."),
            new Exemplo("recall", "Janela + recall", "JANELA", 2, 1, true, PERFIL,
                    "Mesma janela sem resumo, mas com a ferramenta conversation_search (SessionRecallTools). Na 4ª pergunta "
                    + "o modelo não vê o começo no prompt, mas pode procurar no log inteiro: a compaction tira da visão, "
                    + "não do log. Depende de o modelo decidir chamar a ferramenta."));

    private ExemplosConversas() {
    }

    public static List<Exemplo> todos() {
        return TODOS;
    }

    public record Exemplo(String id, String titulo, String compactacao, int gatilho, int manter, boolean recall,
                          List<String> perguntas, String explicacao) {
    }
}
