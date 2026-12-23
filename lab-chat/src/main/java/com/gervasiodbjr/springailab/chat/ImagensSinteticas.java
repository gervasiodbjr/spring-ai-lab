package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.core.i18n.Idioma;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Imagens de exemplo do módulo 5, desenhadas com Java2D: nada binário no repositório e o conteúdo é conhecido,
 * para conferir a resposta do modelo. Os dados são fictícios.
 */
public final class ImagensSinteticas {

    /** Valores da cota do gráfico, jan a dez/2026. A maior queda é em julho: 2,08 → 1,96 (−0,12). */
    static final double[] COTAS = {1.95, 1.97, 2.01, 1.99, 2.04, 2.08, 1.96, 2.00, 2.03, 2.06, 2.09, 2.10};
    private static final String[] MESES = {"jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out",
            "nov", "dez"};

    /**
     * Uma imagem de exemplo: id (vai na URL), nome do arquivo e descrição para a tela nos dois idiomas.
     * {@link #descricao()} escolhe o texto na hora da chamada, não numa constante.
     */
    public record Amostra(String id, String arquivo, String descricaoPortugues, String descricaoIngles) {

        public String descricao() {
            return Idioma.t(descricaoPortugues, descricaoIngles);
        }
    }

    private static final List<Amostra> AMOSTRAS = List.of(
            new Amostra("comprovante", "comprovante-ted.png", "Comprovante de TED de um resgate",
                    "Transfer receipt (TED) for a redemption"),
            new Amostra("grafico", "grafico-cota.png", "Gráfico da cota do Lab Multimercado em 2026",
                    "Unit price chart of Lab Multimercado in 2026"));

    private static final Map<String, Supplier<BufferedImage>> DESENHOS = Map.of(
            "comprovante", ImagensSinteticas::comprovante,
            "grafico", ImagensSinteticas::grafico);

    private static final Map<String, byte[]> CACHE = new ConcurrentHashMap<>();

    private ImagensSinteticas() {
    }

    public static List<Amostra> amostras() {
        return AMOSTRAS;
    }

    public static Optional<Amostra> amostra(String id) {
        return AMOSTRAS.stream().filter(a -> a.id().equals(id)).findFirst();
    }

    /** O PNG da amostra (gerado na primeira vez). */
    public static byte[] png(String id) {
        Supplier<BufferedImage> desenho = DESENHOS.get(id);
        if (desenho == null) throw new IllegalArgumentException("Amostra desconhecida: " + id);
        return CACHE.computeIfAbsent(id, chave -> paraPng(desenho.get())).clone();
    }

    private static BufferedImage comprovante() {
        BufferedImage img = new BufferedImage(760, 560, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = iniciar(img, new Color(250, 250, 247));

        g.setColor(new Color(31, 58, 104));
        g.fillRect(0, 0, 760, 70);
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
        g.drawString("Lab DTVM", 30, 43);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16));
        g.drawString("Comprovante de transferência — TED", 400, 43);

        g.setColor(new Color(40, 40, 40));
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        g.drawString("Data/hora: 16/12/2026 às 14:32:07", 30, 105);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 30));
        g.drawString("R$ 48.250,00", 30, 150);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        g.drawString("Finalidade: Resgate de cotas — Lab Multimercado Macro FIF", 30, 180);

        bloco(g, 215, "REMETENTE", "Lab DTVM (fictícia)", "CNPJ 55.555.555/0001-55",
                "Banco 999 — Banco Lab S.A.   Agência 0001   Conta 12345-6");
        bloco(g, 335, "FAVORECIDO", "Carla Mendes", "CPF ***.456.789-**",
                "Banco 998 — Banco Exemplo S.A.   Agência 1234   Conta 98765-4");

        g.setColor(new Color(120, 120, 120));
        g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        g.drawString("Autenticação: 7F3A-91C2-0B4D-55E8", 30, 480);
        g.drawString("Controle: TED20261216000481", 30, 502);
        g.setFont(new Font(Font.SANS_SERIF, Font.ITALIC, 11));
        g.drawString("Documento fictício, gerado pelo Spring AI Lab.", 30, 535);
        g.dispose();
        return img;
    }

    private static void bloco(Graphics2D g, int y, String titulo, String nome, String documento, String conta) {
        g.setColor(new Color(225, 225, 220));
        g.fillRoundRect(25, y, 710, 100, 12, 12);
        g.setColor(new Color(110, 110, 110));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        g.drawString(titulo, 40, y + 24);
        g.setColor(new Color(30, 30, 30));
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
        g.drawString(nome + "   ·   " + documento, 40, y + 52);
        g.drawString(conta, 40, y + 80);
    }

    private static BufferedImage grafico() {
        int largura = 820, altura = 480, esq = 70, dir = 30, topo = 70, base = 60;
        BufferedImage img = new BufferedImage(largura, altura, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = iniciar(img, Color.WHITE);

        g.setColor(new Color(30, 30, 30));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
        g.drawString("Lab Multimercado Macro FIF — valor da cota em 2026 (R$)", esq, 38);

        double min = 1.90, max = 2.15;
        int areaL = largura - esq - dir, areaA = altura - topo - base;
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        for (double v = min; v <= max + 1e-9; v += 0.05) {
            int y = topo + (int) Math.round((max - v) / (max - min) * areaA);
            g.setColor(new Color(232, 232, 228));
            g.drawLine(esq, y, largura - dir, y);
            g.setColor(new Color(110, 110, 110));
            g.drawString(String.format("%.2f", v).replace('.', ','), 25, y + 4);
        }

        Path2D linha = new Path2D.Double();
        int[][] pontos = new int[COTAS.length][2];
        for (int i = 0; i < COTAS.length; i++) {
            int x = esq + (int) Math.round(i * areaL / (double) (COTAS.length - 1));
            int y = topo + (int) Math.round((max - COTAS[i]) / (max - min) * areaA);
            pontos[i] = new int[]{x, y};
            if (i == 0) linha.moveTo(x, y); else linha.lineTo(x, y);
            g.setColor(new Color(110, 110, 110));
            g.drawString(MESES[i], x - 10, altura - base + 22);
        }
        g.setColor(new Color(47, 92, 168));
        g.setStroke(new BasicStroke(3f));
        g.draw(linha);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        for (int i = 0; i < pontos.length; i++) {
            g.setColor(new Color(47, 92, 168));
            g.fillOval(pontos[i][0] - 5, pontos[i][1] - 5, 10, 10);
            g.setColor(new Color(40, 40, 40));
            g.drawString(String.format("%.2f", COTAS[i]).replace('.', ','), pontos[i][0] - 14, pontos[i][1] - 12);
        }
        g.dispose();
        return img;
    }

    private static Graphics2D iniciar(BufferedImage img, Color fundo) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(fundo);
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        return g;
    }

    private static byte[] paraPng(BufferedImage img) {
        try {
            ByteArrayOutputStream saida = new ByteArrayOutputStream();
            ImageIO.write(img, "png", saida);
            return saida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
