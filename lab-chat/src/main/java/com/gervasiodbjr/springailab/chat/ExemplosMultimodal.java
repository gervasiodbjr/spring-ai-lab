package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.chat.MultimodalService.Modo;
import com.gervasiodbjr.springailab.core.i18n.Idioma;

import java.util.List;

/** Exemplos prontos do módulo 5, sobre as imagens de {@link ImagensSinteticas}. */
public final class ExemplosMultimodal {

    private ExemplosMultimodal() {
    }

    /**
     * @param amostras   ids das imagens de exemplo anexadas
     * @param explicacao o que observar e a resposta certa, para conferir
     */
    public record Exemplo(String id, String titulo, List<String> amostras, Modo modo, String pergunta,
                          String explicacao) {
    }

    public static List<Exemplo> todos() {
        return List.of(
                new Exemplo("descrever", Idioma.t("Comprovante → texto", "Receipt → text"), List.of("comprovante"), Modo.TEXTO,
                        Idioma.t("Quem pagou, quem recebeu, quanto e por quê? Responda em uma frase.",
                                "Who paid, who received, how much and why? Answer in one sentence."),
                        Idioma.t("Resposta certa: a Lab DTVM pagou R$ 48.250,00 a Carla Mendes, por resgate de cotas do "
                        + "Lab Multimercado Macro FIF. Veja em \"Partes enviadas\" a ordem: TextPart, depois MediaPart.",
                        "Correct answer: Lab DTVM paid R$ 48.250,00 to Carla Mendes, for a redemption of units of "
                        + "Lab Multimercado Macro FIF. See the order in \"Sent parts\": TextPart, then MediaPart.")),
                new Exemplo("extrair", Idioma.t("Comprovante → record", "Receipt → record"), List.of("comprovante"),
                        Modo.COMPROVANTE,
                        Idioma.t("Extraia os dados deste comprovante.", "Extract the data from this receipt."),
                        Idioma.t("Imagem na entrada, record na saída: o .entity(...) do módulo 4 funciona igual com mídia. "
                        + "Confira o código de autenticação (7F3A-91C2-0B4D-55E8): é onde a leitura costuma errar.",
                        "Image in, record out: the .entity(...) from module 4 works the same way with media. "
                        + "Check the authentication code (7F3A-91C2-0B4D-55E8): that is where reading usually goes wrong.")),
                new Exemplo("grafico", Idioma.t("Ler um gráfico", "Read a chart"), List.of("grafico"), Modo.TEXTO,
                        Idioma.t("Em que mês a cota teve a maior queda em relação ao mês anterior, e de quanto foi?",
                                "In which month did the unit price have the biggest drop compared to the previous month, and by how much?"),
                        Idioma.t("Resposta certa: julho, de 2,08 para 1,96 (−0,12, cerca de −5,8%). Os valores estão escritos "
                        + "nos pontos; sem eles, o modelo teria de estimar pela escala.",
                        "Correct answer: July, from 2.08 to 1.96 (−0.12, about −5.8%). The values are written "
                        + "on the points; without them, the model would have to estimate from the scale.")),
                new Exemplo("comparar", Idioma.t("Duas imagens juntas", "Two images together"),
                        List.of("comprovante", "grafico"), Modo.TEXTO,
                        Idioma.t("O comprovante é de um resgate do fundo do gráfico. Usando o valor da cota de dezembro, "
                        + "a quantas cotas corresponde o valor transferido? Mostre a conta.",
                        "The receipt is for a redemption from the fund in the chart. Using the unit price of December, "
                        + "how many units does the transferred amount correspond to? Show the calculation."),
                        Idioma.t("Duas MediaParts na mesma mensagem. Resposta certa: 48.250,00 ÷ 2,10 ≈ 22.976,19 cotas. "
                        + "O modelo precisa ler um número em cada imagem e fazer a conta.",
                        "Two MediaParts in the same message. Correct answer: 48.250,00 ÷ 2,10 ≈ 22.976,19 units. "
                        + "The model needs to read a number in each image and do the calculation.")));
    }
}
