package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.chat.MultimodalService.Modo;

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
                new Exemplo("descrever", "Comprovante → texto", List.of("comprovante"), Modo.TEXTO,
                        "Quem pagou, quem recebeu, quanto e por quê? Responda em uma frase.",
                        "Resposta certa: a Lab DTVM pagou R$ 48.250,00 a Carla Mendes, por resgate de cotas do "
                        + "Lab Multimercado Macro FIF. Veja em \"Partes enviadas\" a ordem: TextPart, depois MediaPart."),
                new Exemplo("extrair", "Comprovante → record", List.of("comprovante"), Modo.COMPROVANTE,
                        "Extraia os dados deste comprovante.",
                        "Imagem na entrada, record na saída: o .entity(...) do módulo 4 funciona igual com mídia. "
                        + "Confira o código de autenticação (7F3A-91C2-0B4D-55E8): é onde a leitura costuma errar."),
                new Exemplo("grafico", "Ler um gráfico", List.of("grafico"), Modo.TEXTO,
                        "Em que mês a cota teve a maior queda em relação ao mês anterior, e de quanto foi?",
                        "Resposta certa: julho, de 2,08 para 1,96 (−0,12, cerca de −5,8%). Os valores estão escritos "
                        + "nos pontos; sem eles, o modelo teria de estimar pela escala."),
                new Exemplo("comparar", "Duas imagens juntas", List.of("comprovante", "grafico"), Modo.TEXTO,
                        "O comprovante é de um resgate do fundo do gráfico. Usando o valor da cota de dezembro, "
                        + "a quantas cotas corresponde o valor transferido? Mostre a conta.",
                        "Duas MediaParts na mesma mensagem. Resposta certa: 48.250,00 ÷ 2,10 ≈ 22.976,19 cotas. "
                        + "O modelo precisa ler um número em cada imagem e fazer a conta."));
    }
}
