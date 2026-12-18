package com.gervasiodbjr.springailab.ingestao;

import com.gervasiodbjr.springailab.ingestao.IngestaoService.Formato;
import com.gervasiodbjr.springailab.ingestao.IngestaoService.Opcoes;
import com.gervasiodbjr.springailab.ingestao.IngestaoService.Resultado;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Os quatro leitores sobre o mesmo regulamento e o corte em chunks. */
class IngestaoServiceTest {

    private final IngestaoService service = new IngestaoService();

    @Test
    void pdfVemEmUmDocumentoPorPaginaComNumeroDaPagina() {
        Resultado r = service.ingerir("regulamento.pdf", DocumentosSinteticos.pdf(), Opcoes.padrao());

        assertThat(r.formato()).isEqualTo(Formato.PDF);
        assertThat(r.documentos()).hasSize(3);
        assertThat(r.documentos().get(0).metadados()).containsKeys("page_number", "file_name");
        assertThat(r.documentos().get(0).previa().replaceAll("\\s+", " ")).contains("Capítulo 1");
        assertThat(r.chunks()).isNotEmpty();
    }

    @Test
    void pdfComTresPaginasPorDocumentoViraUmDocumento() {
        Resultado r = service.ingerir("regulamento.pdf", DocumentosSinteticos.pdf(),
                new Opcoes(60, 0, 3, null, false));

        assertThat(r.documentos()).hasSize(1);
    }

    @Test
    void docxPeloTika() {
        Resultado r = service.ingerir("regulamento.docx", DocumentosSinteticos.docx(), Opcoes.padrao());

        assertThat(r.formato()).isEqualTo(Formato.TIKA);
        assertThat(r.documentos()).hasSize(1);
        assertThat(r.chunks()).anyMatch(c -> c.texto().contains("taxa de administração"));
    }

    @Test
    void htmlPeloJsoupComSeletorEMetadadosDaPagina() {
        Resultado todo = service.ingerir("regulamento.html", DocumentosSinteticos.html(), Opcoes.padrao());
        assertThat(todo.documentos().get(0).metadados()).containsKey("title");

        Resultado secoes = service.ingerir("regulamento.html", DocumentosSinteticos.html(),
                new Opcoes(60, 0, 1, "section", true));
        assertThat(secoes.documentos()).hasSize(3);
        assertThat(secoes.documentos().get(0).previa()).doesNotContain("Início | Fundos");
    }

    @Test
    void textoComChunksMenoresGeraMaisChunksEComSobreposicaoRepeteTokens() {
        Resultado grande = service.ingerir("r.txt", DocumentosSinteticos.txt(), new Opcoes(200, 0, 1, null, false));
        Resultado pequeno = service.ingerir("r.txt", DocumentosSinteticos.txt(), new Opcoes(30, 0, 1, null, false));
        Resultado sobreposto = service.ingerir("r.txt", DocumentosSinteticos.txt(), new Opcoes(30, 10, 1, null, false));

        assertThat(pequeno.chunks().size()).isGreaterThan(grande.chunks().size());
        assertThat(pequeno.chunks()).allMatch(c -> c.tokens() <= 30);
        assertThat(sobreposto.tokensTotais()).isGreaterThan(pequeno.tokensTotais());
    }

    @Test
    void formatoDesconhecidoEArquivoVazioSaoRecusados() {
        assertThatThrownBy(() -> service.ingerir("a.exe", new byte[]{1}, Opcoes.padrao()))
                .hasMessageContaining("Formato não suportado");
        assertThatThrownBy(() -> service.ingerir("a.pdf", new byte[0], Opcoes.padrao()))
                .hasMessageContaining("vazio");
        assertThatThrownBy(() -> new Opcoes(30, 30, 1, null, false)).hasMessageContaining("sobreposição");
    }
}
