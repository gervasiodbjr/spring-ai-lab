package com.gervasiodbjr.springailab.ingestao;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * O regulamento fictício do "Lab Renda Fixa DI FIF" em quatro formatos (TXT, HTML, PDF e DOCX), gerados na hora,
 * para a tela ter o que ingerir sem upload. O PDF tem uma página por capítulo.
 */
public final class DocumentosSinteticos {

    /** Um capítulo do regulamento. */
    public record Capitulo(String titulo, List<String> paragrafos) {
    }

    private static final List<Capitulo> CAPITULOS = List.of(
            new Capitulo("Capítulo 1 - Do fundo", List.of(
                    "O Lab Renda Fixa DI FIF é um fundo de investimento financeiro em cotas, constituído sob a forma de "
                    + "condomínio aberto, com prazo indeterminado de duração. A Lab DTVM atua como administradora.",
                    "O fundo destina-se a investidores em geral e busca acompanhar a variação do CDI, aplicando em "
                    + "títulos públicos federais e em operações compromissadas lastreadas nesses títulos.")),
            new Capitulo("Capítulo 2 - Da política de investimento", List.of(
                    "No mínimo 95% do patrimônio líquido do fundo será aplicado em ativos financeiros relacionados "
                    + "diretamente ou sintetizados via derivativos à taxa DI ou à taxa Selic.",
                    "É vedada a aplicação em ativos de crédito privado e a exposição a renda variável. A duração média "
                    + "da carteira não excederá 90 dias.",
                    "O fundo poderá realizar operações com derivativos exclusivamente para proteção da carteira, "
                    + "sem alavancagem.")),
            new Capitulo("Capítulo 3 - Das taxas e da movimentação", List.of(
                    "A taxa de administração é de 0,30% ao ano sobre o patrimônio líquido, provisionada diariamente e "
                    + "paga mensalmente. Não há taxa de performance nem taxa de ingresso ou de saída.",
                    "As aplicações são convertidas em cotas no mesmo dia da disponibilização dos recursos. Os resgates "
                    + "são convertidos na data da solicitação e pagos em D+0.",
                    "A aplicação inicial mínima é de R$ 1.000,00 e o saldo mínimo de permanência é de R$ 500,00.")));

    private DocumentosSinteticos() {
    }

    public static List<Capitulo> capitulos() {
        return CAPITULOS;
    }

    public static String titulo() {
        return "Regulamento do Lab Renda Fixa DI FIF";
    }

    public static byte[] txt() {
        StringBuilder sb = new StringBuilder(titulo()).append("\n\n");
        for (Capitulo c : CAPITULOS) {
            sb.append(c.titulo()).append("\n\n");
            c.paragrafos().forEach(p -> sb.append(p).append("\n\n"));
        }
        return sb.toString().stripTrailing().getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] html() {
        StringBuilder sb = new StringBuilder("<!DOCTYPE html><html lang=\"pt-BR\"><head><meta charset=\"UTF-8\">")
                .append("<title>").append(titulo()).append("</title>")
                .append("<meta name=\"author\" content=\"Lab DTVM\">")
                .append("<meta name=\"description\" content=\"Regulamento fictício de um fundo DI\"></head><body>")
                .append("<nav>Início | Fundos | Contato</nav><h1>").append(titulo()).append("</h1>");
        for (Capitulo c : CAPITULOS) {
            sb.append("<section><h2>").append(c.titulo()).append("</h2>");
            c.paragrafos().forEach(p -> sb.append("<p>").append(p).append("</p>"));
            sb.append("</section>");
        }
        sb.append("<footer>Lab DTVM - dados fictícios. <a href=\"https://example.com/lab\">Saiba mais</a></footer>")
                .append("</body></html>");
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] pdf() {
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream saida = new ByteArrayOutputStream()) {
            PDType1Font negrito = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDType1Font normal = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (Capitulo c : CAPITULOS) {
                PDPage pagina = new PDPage();
                documento.addPage(pagina);
                try (PDPageContentStream tela = new PDPageContentStream(documento, pagina)) {
                    float y = 740;
                    tela.beginText();
                    tela.setFont(negrito, 14);
                    tela.newLineAtOffset(60, y);
                    tela.showText(c.titulo());
                    tela.setFont(normal, 11);
                    for (String paragrafo : c.paragrafos()) {
                        tela.newLineAtOffset(0, -24);
                        for (String linha : quebrar(paragrafo, 85)) {
                            tela.showText(linha);
                            tela.newLineAtOffset(0, -15);
                        }
                    }
                    tela.endText();
                }
            }
            documento.save(saida);
            return saida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Um DOCX mínimo: [Content_Types].xml, a relação raiz e word/document.xml. */
    public static byte[] docx() {
        StringBuilder corpo = new StringBuilder();
        corpo.append(paragrafoDocx(titulo(), "Title"));
        for (Capitulo c : CAPITULOS) {
            corpo.append(paragrafoDocx(c.titulo(), "Heading1"));
            c.paragrafos().forEach(p -> corpo.append(paragrafoDocx(p, null)));
        }
        String documento = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>"
                + corpo + "</w:body></w:document>";
        String tipos = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument"
                + ".wordprocessingml.document.main+xml\"/></Types>";
        String relacoes = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                + "/officeDocument\" Target=\"word/document.xml\"/></Relationships>";
        try (ByteArrayOutputStream saida = new ByteArrayOutputStream();
             ZipOutputStream zip = new ZipOutputStream(saida)) {
            escrever(zip, "[Content_Types].xml", tipos);
            escrever(zip, "_rels/.rels", relacoes);
            escrever(zip, "word/document.xml", documento);
            zip.finish();
            return saida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String paragrafoDocx(String texto, String estilo) {
        String propriedades = estilo == null ? "" : "<w:pPr><w:pStyle w:val=\"" + estilo + "\"/></w:pPr>";
        return "<w:p>" + propriedades + "<w:r><w:t xml:space=\"preserve\">" + texto + "</w:t></w:r></w:p>";
    }

    private static void escrever(ZipOutputStream zip, String nome, String conteudo) throws IOException {
        zip.putNextEntry(new ZipEntry(nome));
        zip.write(conteudo.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static List<String> quebrar(String texto, int largura) {
        List<String> linhas = new ArrayList<>();
        StringBuilder atual = new StringBuilder();
        for (String palavra : texto.split(" ")) {
            if (atual.length() + palavra.length() + 1 > largura) {
                linhas.add(atual.toString());
                atual.setLength(0);
            }
            if (!atual.isEmpty()) {
                atual.append(' ');
            }
            atual.append(palavra);
        }
        linhas.add(atual.toString());
        return linhas;
    }
}
