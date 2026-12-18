package com.gervasiodbjr.springailab;

import com.gervasiodbjr.springailab.ingestao.DocumentosSinteticos;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Módulo 11 pela tela: a página, um exemplo sintético, um upload multipart e um erro. Sem modelo. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TelasDeIngestaoTests {

    @DynamicPropertySource
    static void propriedades(DynamicPropertyRegistry registry) {
        registry.add("lab.sessoes.url", () -> "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
    }

    @LocalServerPort
    int porta;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void paginaRenderizaComAsTresEtapas() throws Exception {
        assertThat(get("/modulos/ingestao")).contains("DocumentReader", "TokenTextSplitter", "Diferença da 1.x",
                "name=\"tamanhoChunk\"");
    }

    @Test
    void exemploPdfMostraDocumentosEChunksComMetadados() throws Exception {
        String html = postForm("/modulos/ingestao/enviar", "exemplo=pdf&tamanhoChunk=60");
        assertThat(html).contains("PagePdfDocumentReader", "3 document(s)", "Extract", "Transform", "Chunk 1",
                "page_number", "file_name");
    }

    @Test
    void uploadMultipartDeHtmlUsaOLeitorJsoup() throws Exception {
        String html = upload("regulamento.html", DocumentosSinteticos.html());
        assertThat(html).contains("JsoupDocumentReader", "taxa de administração");
    }

    @Test
    void erroDeOpcaoAparecePorEscritoEntaoNaoHaStackTrace() throws Exception {
        String html = postForm("/modulos/ingestao/enviar", "exemplo=txt&tamanhoChunk=5");
        assertThat(html).contains("entre 10 e 2000").doesNotContain("Chunk 1");
    }

    private String upload(String nome, byte[] conteudo) throws Exception {
        String limite = "----lab" + UUID.randomUUID();
        ByteArrayOutputStream corpo = new ByteArrayOutputStream();
        corpo.write(("--" + limite + "\r\nContent-Disposition: form-data; name=\"arquivo\"; filename=\"" + nome
                + "\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        corpo.write(conteudo);
        corpo.write(("\r\n--" + limite + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpResponse<String> resposta = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + porta + "/modulos/ingestao/enviar"))
                        .header("Content-Type", "multipart/form-data; boundary=" + limite)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(corpo.toByteArray())).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(resposta.statusCode()).isEqualTo(200);
        return resposta.body();
    }

    private String get(String caminho) throws Exception {
        HttpResponse<String> resposta = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(resposta.statusCode()).isEqualTo(200);
        return resposta.body();
    }

    private String postForm(String caminho, String formulario) throws Exception {
        HttpResponse<String> resposta = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(formulario)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(resposta.statusCode()).isEqualTo(200);
        return resposta.body();
    }
}
