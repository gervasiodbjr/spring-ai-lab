package com.gervasiodbjr.springailab.midia;

import java.util.List;

/** Exemplos prontos do módulo 15, no domínio da Lab DTVM. */
public final class ExemplosImagemAudio {

    /** Vocabulário para o {@code prompt} da transcrição: ajuda o modelo a grafar siglas e nomes próprios. */
    public static final String CONTEXTO_TRANSCRICAO =
            "Lab DTVM, Lab Multimercado Macro FIF, cotistas, cota, resgate, D+1, CVM 175, CDI.";

    private ExemplosImagemAudio() {
    }

    /** @param explicacao o que observar no resultado */
    public record ExemploImagem(String id, String titulo, String prompt, String tamanho, String explicacao) {
    }

    /**
     * @param voz        uma das vozes da OpenAI
     * @param instrucoes como falar (só gpt-4o-mini-tts)
     */
    public record ExemploFala(String id, String titulo, String texto, String voz, String instrucoes,
                              String explicacao) {
    }

    public static List<ExemploImagem> imagens() {
        return List.of(
                new ExemploImagem("icone", "Ícone do app",
                        "Ícone minimalista para o aplicativo de uma administradora de fundos: um gráfico de linha "
                        + "ascendente estilizado dentro de um escudo arredondado, azul-marinho e verde-água, "
                        + "fundo branco liso, estilo flat, sem nenhum texto.",
                        "1024x1024",
                        "Prompt com estilo, cores e composição explícitos. \"Sem nenhum texto\" evita letras deformadas."),
                new ExemploImagem("capa", "Capa de relatório",
                        "Ilustração editorial horizontal para a capa do relatório trimestral de um fundo "
                        + "multimercado: um veleiro atravessando um mar de linhas de gráfico, ao amanhecer, "
                        + "paleta sóbria de azuis e dourado, estilo aquarela, sem texto nem números.",
                        "1536x1024",
                        "Formato paisagem: largura e altura vão nas ImageOptions portáveis e viram size=1536x1024. "
                        + "Com dall-e-3, use 1792x1024 e veja o prompt revisado que o modelo devolve."),
                new ExemploImagem("texto", "Texto dentro da imagem",
                        "Cartaz simples, fundo azul-marinho, com a frase \"Resgate em D+1\" em letras brancas "
                        + "grandes e, embaixo, \"Lab Multimercado Macro FIF\" em letras menores.",
                        "1024x1536",
                        "Teste de tipografia: confira se as duas frases saíram certas, letra por letra. Os gpt-image "
                        + "acertam bem mais que o dall-e-3."));
    }

    public static List<ExemploFala> falas() {
        return List.of(
                new ExemploFala("comunicado", "Comunicado aos cotistas",
                        "Prezados cotistas do Lab Multimercado Macro FIF. Informamos que, a partir de 2 de janeiro, "
                        + "os resgates passam a ser pagos em D+1. As demais condições do regulamento permanecem "
                        + "inalteradas. Em caso de dúvidas, fale com a Lab DTVM.",
                        "sage", "Fale em português do Brasil, com tom calmo, claro e institucional.",
                        "Depois de ouvir, use \"Transcrever este áudio\": o texto de volta mostra o que o modelo de "
                        + "fala pronunciou e o de transcrição entendeu."),
                new ExemploFala("numeros", "Números e siglas",
                        "A cota fechou 16/12/2026 em R$ 2,10, alta de 0,48% no mês e de 12,3% em 12 meses, "
                        + "equivalente a 104% do CDI. O resgate de R$ 48.250,00 será pago em D+1.",
                        "coral", "Leia devagar os números, como um gerente de investimentos.",
                        "Datas, valores em reais, porcentagens e siglas (CDI, D+1) são onde a fala costuma tropeçar. "
                        + "Transcreva o resultado e compare os números com o original."),
                new ExemploFala("tom", "Mesmo texto, outro tom",
                        "Boa notícia: o fundo bateu o CDI pelo sexto mês seguido!",
                        "ash", "Fale animado e rápido, como num vídeo curto para redes sociais.",
                        "Troque só as instruções (ou a voz) e gere de novo: o texto é o mesmo, o áudio muda. "
                        + "Com tts-1 as instruções não são enviadas."));
    }
}
