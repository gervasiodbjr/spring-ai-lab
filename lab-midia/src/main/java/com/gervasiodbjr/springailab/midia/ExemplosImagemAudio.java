package com.gervasiodbjr.springailab.midia;

import com.gervasiodbjr.springailab.core.i18n.Idioma;

import java.util.List;

/** Exemplos prontos do módulo 15, no domínio da Lab DTVM. */
public final class ExemplosImagemAudio {

    /**
     * Vocabulário para o {@code prompt} da transcrição: ajuda o modelo a grafar siglas e nomes próprios.
     * Fica como constante porque é lido pela tela (lab-app) e são só nomes e siglas, iguais nos dois idiomas.
     */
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
                new ExemploImagem("icone", Idioma.t("Ícone do app", "App icon"),
                        Idioma.t("Ícone minimalista para o aplicativo de uma administradora de fundos: um gráfico de linha "
                        + "ascendente estilizado dentro de um escudo arredondado, azul-marinho e verde-água, "
                        + "fundo branco liso, estilo flat, sem nenhum texto.",
                        "Minimalist icon for a fund administrator's app: a stylized upward line chart inside a rounded "
                        + "shield, navy blue and aqua green, plain white background, flat style, with no text at all."),
                        "1024x1024",
                        Idioma.t("Prompt com estilo, cores e composição explícitos. \"Sem nenhum texto\" evita letras deformadas.",
                                "Prompt with explicit style, colors and composition. \"No text at all\" avoids garbled letters.")),
                new ExemploImagem("capa", Idioma.t("Capa de relatório", "Report cover"),
                        Idioma.t("Ilustração editorial horizontal para a capa do relatório trimestral de um fundo "
                        + "multimercado: um veleiro atravessando um mar de linhas de gráfico, ao amanhecer, "
                        + "paleta sóbria de azuis e dourado, estilo aquarela, sem texto nem números.",
                        "Horizontal editorial illustration for the quarterly report cover of a multimarket fund: a sailboat "
                        + "crossing a sea of chart lines at dawn, a sober palette of blues and gold, watercolor style, "
                        + "with no text or numbers."),
                        "1536x1024",
                        Idioma.t("Formato paisagem: largura e altura vão nas ImageOptions portáveis e viram size=1536x1024. "
                        + "Com dall-e-3, use 1792x1024 e veja o prompt revisado que o modelo devolve.",
                        "Landscape format: width and height go into the portable ImageOptions and become size=1536x1024. "
                        + "With dall-e-3, use 1792x1024 and check the revised prompt the model returns.")),
                new ExemploImagem("texto", Idioma.t("Texto dentro da imagem", "Text inside the image"),
                        Idioma.t("Cartaz simples, fundo azul-marinho, com a frase \"Resgate em D+1\" em letras brancas "
                        + "grandes e, embaixo, \"Lab Multimercado Macro FIF\" em letras menores.",
                        "Simple poster, navy blue background, with the phrase \"Redemption in D+1\" in large white letters "
                        + "and, below it, \"Lab Multimercado Macro FIF\" in smaller letters."),
                        "1024x1536",
                        Idioma.t("Teste de tipografia: confira se as duas frases saíram certas, letra por letra. Os gpt-image "
                        + "acertam bem mais que o dall-e-3.",
                        "Typography test: check whether both phrases came out right, letter by letter. The gpt-image "
                        + "models get it right much more often than dall-e-3.")));
    }

    public static List<ExemploFala> falas() {
        return List.of(
                new ExemploFala("comunicado", Idioma.t("Comunicado aos cotistas", "Notice to unitholders"),
                        Idioma.t("Prezados cotistas do Lab Multimercado Macro FIF. Informamos que, a partir de 2 de janeiro, "
                        + "os resgates passam a ser pagos em D+1. As demais condições do regulamento permanecem "
                        + "inalteradas. Em caso de dúvidas, fale com a Lab DTVM.",
                        "Dear unitholders of Lab Multimercado Macro FIF. We inform that, starting January 2, redemptions "
                        + "will be paid in D+1. The other terms of the fund rules remain unchanged. For questions, "
                        + "contact Lab DTVM."),
                        "sage",
                        Idioma.t("Fale em português do Brasil, com tom calmo, claro e institucional.",
                                "Speak in English, with a calm, clear and institutional tone."),
                        Idioma.t("Depois de ouvir, use \"Transcrever este áudio\": o texto de volta mostra o que o modelo de "
                        + "fala pronunciou e o de transcrição entendeu.",
                        "After listening, use \"Transcribe this audio\": the text returned shows what the speech model "
                        + "pronounced and what the transcription model understood.")),
                new ExemploFala("numeros", Idioma.t("Números e siglas", "Numbers and acronyms"),
                        Idioma.t("A cota fechou 16/12/2026 em R$ 2,10, alta de 0,48% no mês e de 12,3% em 12 meses, "
                        + "equivalente a 104% do CDI. O resgate de R$ 48.250,00 será pago em D+1.",
                        "The unit closed on 12/16/2026 at R$ 2.10, up 0.48% for the month and 12.3% over 12 months, "
                        + "equal to 104% of the CDI. The redemption of R$ 48,250.00 will be paid in D+1."),
                        "coral",
                        Idioma.t("Leia devagar os números, como um gerente de investimentos.",
                                "Read the numbers slowly, like an investment manager."),
                        Idioma.t("Datas, valores em reais, porcentagens e siglas (CDI, D+1) são onde a fala costuma tropeçar. "
                        + "Transcreva o resultado e compare os números com o original.",
                        "Dates, amounts in reais, percentages and acronyms (CDI, D+1) are where speech tends to trip. "
                        + "Transcribe the result and compare the numbers with the original.")),
                new ExemploFala("tom", Idioma.t("Mesmo texto, outro tom", "Same text, different tone"),
                        Idioma.t("Boa notícia: o fundo bateu o CDI pelo sexto mês seguido!",
                                "Good news: the fund beat the CDI for the sixth month in a row!"),
                        "ash",
                        Idioma.t("Fale animado e rápido, como num vídeo curto para redes sociais.",
                                "Speak in an upbeat, fast way, like a short video for social media."),
                        Idioma.t("Troque só as instruções (ou a voz) e gere de novo: o texto é o mesmo, o áudio muda. "
                        + "Com tts-1 as instruções não são enviadas.",
                        "Change only the instructions (or the voice) and generate again: the text is the same, the audio "
                        + "changes. With tts-1 the instructions are not sent.")));
    }
}
