package com.gervasiodbjr.springailab.ingestao;

import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import org.springframework.ai.document.Document;
import org.springframework.ai.document.DocumentReader;
import org.springframework.ai.reader.TextReader;
import org.springframework.ai.reader.jsoup.JsoupDocumentReader;
import org.springframework.ai.reader.jsoup.config.JsoupDocumentReaderConfig;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.pdf.config.PdfDocumentReaderConfig;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Módulo 11 — Document Readers e ETL.
 * <p>
 * O E do ETL é um {@link DocumentReader} (PDF, Tika, Jsoup, texto), que devolve {@link Document}s com texto e
 * metadados; o T é um {@code DocumentTransformer}, aqui o {@link TokenTextSplitter}, que corta cada documento em
 * chunks de até N tokens. O L (gravar num VectorStore) fica para o módulo 12. A tela mostra o resultado de cada etapa:
 * os documentos lidos e os chunks, cada um com seus metadados.
 */
@Service
public class IngestaoService {

    private static final Encoding CODIFICACAO = Encodings.newLazyEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);
    private static final int PREVIA = 240;

    /** O leitor escolhido pela extensão do arquivo. */
    public enum Formato {
        PDF("PagePdfDocumentReader", "pdf"),
        HTML("JsoupDocumentReader", "html", "htm"),
        TEXTO("TextReader", "txt", "md", "csv"),
        TIKA("TikaDocumentReader", "docx", "doc", "odt", "rtf", "pptx", "xlsx");

        private final String leitor;
        private final List<String> extensoes;

        Formato(String leitor, String... extensoes) {
            this.leitor = leitor;
            this.extensoes = List.of(extensoes);
        }

        public String leitor() {
            return leitor;
        }

        public List<String> extensoes() {
            return extensoes;
        }

        public static Formato de(String nomeArquivo) {
            String nome = nomeArquivo == null ? "" : nomeArquivo.toLowerCase(Locale.ROOT);
            String extensao = nome.contains(".") ? nome.substring(nome.lastIndexOf('.') + 1) : "";
            for (Formato formato : values()) {
                if (formato.extensoes.contains(extensao)) {
                    return formato;
                }
            }
            throw new IllegalArgumentException(Idioma.t("Formato não suportado: ." + extensao
                    + " (use pdf, docx, html, txt e afins).",
                    "Unsupported format: ." + extensao + " (use pdf, docx, html, txt and similar)."));
        }
    }

    /**
     * Opções da tela.
     *
     * @param tamanhoChunk     tokens por chunk (TokenTextSplitter: chunkSize)
     * @param sobreposicao     tokens repetidos no começo do chunk seguinte
     * @param paginasPorDoc    PDF: páginas por Document
     * @param seletorHtml      HTML: seletor CSS da parte da página que vale (padrão body)
     * @param agruparPorElemento HTML: um Document por elemento do seletor
     */
    public record Opcoes(int tamanhoChunk, int sobreposicao, int paginasPorDoc, String seletorHtml,
                         boolean agruparPorElemento) {

        public Opcoes {
            if (tamanhoChunk < 10 || tamanhoChunk > 2000) {
                throw new IllegalArgumentException(Idioma.t("O tamanho do chunk deve ficar entre 10 e 2000 tokens.",
                        "The chunk size must be between 10 and 2000 tokens."));
            }
            if (sobreposicao < 0 || sobreposicao >= tamanhoChunk) {
                throw new IllegalArgumentException(Idioma.t("A sobreposição deve ser menor que o tamanho do chunk.",
                        "The overlap must be smaller than the chunk size."));
            }
            paginasPorDoc = Math.max(1, paginasPorDoc);
            seletorHtml = seletorHtml == null || seletorHtml.isBlank() ? "body" : seletorHtml.strip();
        }

        public static Opcoes padrao() {
            return new Opcoes(60, 0, 1, "body", false);
        }
    }

    public Resultado ingerir(String nomeArquivo, byte[] conteudo, Opcoes opcoes) {
        if (conteudo == null || conteudo.length == 0) {
            throw new IllegalArgumentException(Idioma.t("O arquivo está vazio.", "The file is empty."));
        }
        Formato formato = Formato.de(nomeArquivo);
        List<Document> lidos = ler(formato, nomeArquivo, conteudo, opcoes);

        TokenTextSplitter divisor = TokenTextSplitter.builder()
                .withChunkSize(opcoes.tamanhoChunk())
                .withChunkOverlap(opcoes.sobreposicao())
                .withMinChunkSizeChars(10)
                .withMinChunkLengthToEmbed(1)
                .withKeepSeparator(true)
                .build();

        List<DocumentoLido> documentos = new ArrayList<>();
        List<Chunk> chunks = new ArrayList<>();
        for (int i = 0; i < lidos.size(); i++) {
            Document documento = lidos.get(i);
            documentos.add(new DocumentoLido(i + 1, previa(documento.getText()), contar(documento.getText()),
                    texto(documento).length(), metadados(documento)));
            for (Document pedaco : divisor.apply(List.of(documento))) {
                chunks.add(new Chunk(chunks.size() + 1, i + 1, pedaco.getText(), contar(pedaco.getText()),
                        pedaco.getText().length(), metadados(pedaco)));
            }
        }
        return new Resultado(nomeArquivo, formato, formato.leitor(), conteudo.length, documentos, chunks);
    }

    private List<Document> ler(Formato formato, String nomeArquivo, byte[] conteudo, Opcoes opcoes) {
        // Os leitores pedem um Resource com nome e URL: um arquivo temporário com a extensão original resolve.
        String extensao = nomeArquivo.contains(".") ? nomeArquivo.substring(nomeArquivo.lastIndexOf('.')) : "";
        Path temporario = null;
        try {
            temporario = Files.createTempFile("lab-ingestao-", extensao);
            Files.write(temporario, conteudo);
            FileSystemResource recurso = new FileSystemResource(temporario);
            DocumentReader leitor = switch (formato) {
                case PDF -> new PagePdfDocumentReader(recurso, PdfDocumentReaderConfig.builder()
                        .withPagesPerDocument(opcoes.paginasPorDoc()).build());
                case HTML -> new JsoupDocumentReader(recurso, JsoupDocumentReaderConfig.builder()
                        .selector(opcoes.seletorHtml()).groupByElement(opcoes.agruparPorElemento())
                        .allElements(!opcoes.agruparPorElemento())
                        .metadataTags(List.of("description", "author")).build());
                case TEXTO -> new TextReader(recurso);
                case TIKA -> new TikaDocumentReader(recurso);
            };
            List<Document> documentos = leitor.get();
            if (documentos.isEmpty()) {
                throw new IllegalArgumentException(Idioma.t("O leitor não encontrou texto no arquivo.",
                        "The reader found no text in the file."));
            }
            return documentos;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            if (temporario != null) {
                try {
                    Files.deleteIfExists(temporario);
                } catch (IOException ignorada) {
                    // arquivo temporário: o sistema limpa depois
                }
            }
        }
    }

    private static String texto(Document documento) {
        return documento.getText() == null ? "" : documento.getText();
    }

    private static int contar(String texto) {
        return texto == null ? 0 : CODIFICACAO.countTokensOrdinary(texto);
    }

    private static String previa(String texto) {
        String limpo = texto == null ? "" : texto.strip();
        return limpo.length() <= PREVIA ? limpo : limpo.substring(0, PREVIA) + "…";
    }

    private static Map<String, String> metadados(Document documento) {
        Map<String, String> mapa = new LinkedHashMap<>();
        documento.getMetadata().forEach((chave, valor) -> {
            String texto = String.valueOf(valor);
            mapa.put(chave, texto.length() > 120 ? texto.substring(0, 120) + "…" : texto);
        });
        return mapa;
    }

    /** Um Document devolvido pelo leitor, antes de cortar. */
    public record DocumentoLido(int numero, String previa, int tokens, int caracteres, Map<String, String> metadados) {
    }

    /** Um pedaço devolvido pelo splitter; {@code origem} é o número do Document de onde saiu. */
    public record Chunk(int numero, int origem, String texto, int tokens, int caracteres,
                        Map<String, String> metadados) {
    }

    public record Resultado(String arquivo, Formato formato, String leitor, int bytes,
                            List<DocumentoLido> documentos, List<Chunk> chunks) {

        public int tokensTotais() {
            return chunks.stream().mapToInt(Chunk::tokens).sum();
        }

        public double mediaTokens() {
            return chunks.isEmpty() ? 0 : (double) tokensTotais() / chunks.size();
        }
    }
}
