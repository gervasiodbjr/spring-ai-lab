package com.gervasiodbjr.springailab;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Módulos 19 e 20 de ponta a ponta, sem modelo: o app sobe o servidor MCP em /mcp e o cliente do módulo 19 se
 * conecta a ele pelo protocolo de verdade (handshake, tools/list, tools/call, resources/read). As conexões stdio
 * (npx) não são exercitadas aqui: baixariam pacotes da internet.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TelasDeMcpTests {

    @DynamicPropertySource
    static void propriedades(DynamicPropertyRegistry registry) {
        registry.add("lab.ai.provedores.openai.api-key", () -> "k");
        registry.add("lab.ai.provedores.openai.base-url", () -> "http://127.0.0.1:1/v1");
        registry.add("lab.ai.provedores.ollama.base-url", () -> "http://127.0.0.1:1");
        registry.add("lab.sessoes.url", () -> "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
    }

    @LocalServerPort
    int porta;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void paginasDosModulosExistem() throws Exception {
        assertThat(get("/modulos/mcp-client")).contains("Model Context Protocol", "Lab DTVM (este app, módulo 20)",
                "Diferença da 1.x").doesNotContain("Tela ainda não implementada");
        String servidor = get("/modulos/mcp-server");
        assertThat(servidor).contains("@McpTool", "claude mcp add --transport http lab-dtvm http://localhost:" + porta + "/mcp",
                "mcp-remote").doesNotContain("Tela ainda não implementada");
    }

    @Test
    void clienteInspecionaOServidorDoLab() throws Exception {
        String html = post("/modulos/mcp-client/inspecionar", "conexao=lab-local");
        assertThat(html).contains("lab-dtvm", "listarFundos", "consultarCotacao", "posicaoCliente", "somente leitura",
                "lab://clientes", "responder-cotista");
        assertThat(html).doesNotContain("class=\"erro\"");
    }

    @Test
    void clienteChamaUmaToolSemModelo() throws Exception {
        String html = post("/modulos/mcp-client/chamar", "conexao=lab-local&ferramenta=consultarCotacao&argumentos="
                + URLEncoder.encode("{\"fundo\":\"Multimercado\"}", StandardCharsets.UTF_8));
        assertThat(html).contains("consultarCotacao").contains("Multimercado").doesNotContain("class=\"erro\"");
    }

    @Test
    void toolComArgumentoInvalidoDevolveErroDaToolNaoDaTela() throws Exception {
        String html = post("/modulos/mcp-client/chamar", "conexao=lab-local&ferramenta=posicaoCliente&argumentos="
                + URLEncoder.encode("{\"codigoCliente\":\"NAO-EXISTE\"}", StandardCharsets.UTF_8));
        assertThat(html).contains("posicaoCliente").contains("erro");
    }

    @Test
    void argumentosForaDeJsonSaoExplicados() throws Exception {
        assertThat(post("/modulos/mcp-client/chamar", "conexao=lab-local&ferramenta=listarFundos&argumentos=nao+json"))
                .contains("objeto JSON");
    }

    @Test
    void servidorTambemEhVistoPelaTelaDoModulo20() throws Exception {
        assertThat(post("/modulos/mcp-server/inspecionar", "")).contains("consultarCotacao", "lab://clientes");
        assertThat(post("/modulos/mcp-server/recurso", "uri=lab%3A%2F%2Fclientes")).contains("C001");
    }

    @Test
    void conexaoSemTokenEhRecusadaPorEscrito() throws Exception {
        assertThat(post("/modulos/mcp-client/inspecionar", "conexao=github")).contains("indisponível")
                .contains("GITHUB_PERSONAL_ACCESS_TOKEN");
    }

    @Test
    void conexaoInexistenteEhExplicada() throws Exception {
        assertThat(post("/modulos/mcp-client/inspecionar", "conexao=nao-existe")).contains("não configurada");
    }

    @Test
    void conversaComProvedorForaDoArNaoDerrubaATela() throws Exception {
        String html = post("/modulos/mcp-client/conversar",
                "provedor=ollama&conexao=lab-local&pergunta=Qual+a+cota%3F&ferramentas=consultarCotacao");
        assertThat(html).contains("class=\"erro\"").doesNotContain("Resposta");
    }

    private String get(String caminho) throws Exception {
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).isEqualTo(200);
        return r.body();
    }

    private String post(String caminho, String formulario) throws Exception {
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(formulario)).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).isEqualTo(200);
        return r.body();
    }
}
