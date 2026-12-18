package com.gervasiodbjr.springailab;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentLinkedQueue;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Módulos 6 e 7 de ponta a ponta pela tela: o provedor "openai" aponta para um servidor falso que responde com o que
 * a fila mandar, e o teste confere o HTML dos fragmentos de resultado (timeline, rodadas, buscas e comparação).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TelasDeFerramentasTests {

    private static HttpServer servidor;
    private static final ConcurrentLinkedQueue<String> RESPOSTAS = new ConcurrentLinkedQueue<>();

    @BeforeAll
    static void subirServidor() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/chat/completions", troca -> {
            troca.getRequestBody().readAllBytes();
            String resposta = RESPOSTAS.poll();
            byte[] corpo = (resposta == null ? texto("fila vazia") : resposta).getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(200, corpo.length);
            troca.getResponseBody().write(corpo);
            troca.close();
        });
        servidor.start();
    }

    @AfterAll
    static void derrubarServidor() {
        servidor.stop(0);
    }

    @DynamicPropertySource
    static void provedores(DynamicPropertyRegistry registry) {
        registry.add("lab.ai.provedores.openai.api-key", () -> "k");
        registry.add("lab.ai.provedores.openai.base-url", () -> "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1");
        registry.add("lab.ai.provedores.ollama.base-url", () -> "http://127.0.0.1:1");
    }

    @LocalServerPort
    int porta;


    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void limparFila() {
        RESPOSTAS.clear();
    }

    @Test
    void modulo6MostraATimelineEAResposta() throws Exception {
        RESPOSTAS.add(pedido("consultarCotacao", "{\"fundo\":\"Lab Renda Fixa DI FIF\"}"));
        RESPOSTAS.add(texto("A cota é 3,418275."));

        String html = post("/modulos/ferramentas/enviar", "provedor=openai&modelo=&pergunta=Qual+a+cota%3F"
                + "&ferramenta=consultarCotacao&ferramenta=listarFundos&cliente=");

        assertThat(html).contains("Timeline das ferramentas (1)", "consultarCotacao", "3.418275", "A cota é 3,418275.");
    }

    @Test
    void modulo7CompararMostraRodadasBuscasETabela() throws Exception {
        RESPOSTAS.add(pedido("toolSearchTool", "{\"query\":\"cota\"}"));
        RESPOSTAS.add(pedido("consultarCotacao", "{\"fundo\":\"Lab Renda Fixa DI FIF\"}"));
        RESPOSTAS.add(texto("Busca: 3,418275."));
        RESPOSTAS.add(pedido("consultarCotacao", "{\"fundo\":\"Lab Renda Fixa DI FIF\"}"));
        RESPOSTAS.add(texto("Todas: 3,418275."));

        String html = post("/modulos/tool-search/enviar",
                "provedor=openai&modelo=&pergunta=Qual+a+cota%3F&modo=COMPARAR&indice=REGEX");

        assertThat(html).contains("Tokens de prompt (soma)", "Tool Search (REGEX)", "Todas as ferramentas, em toda rodada",
                "1 de 51", "6 de 51", "51 de 51", "query: &quot;cota&quot;", "consultarCotacao", "Busca: 3,418275.", "Todas: 3,418275.",
                "o prompt somado foi");
    }

    @Test
    void modulo7ComLuceneMostraAPontuacao() throws Exception {
        RESPOSTAS.add(pedido("toolSearchTool", "{\"query\":\"taxa administração\"}"));
        RESPOSTAS.add(texto("ok"));

        String html = post("/modulos/tool-search/enviar",
                "provedor=openai&modelo=&pergunta=Taxa+de+adm%3F&modo=BUSCA&indice=LUCENE");

        assertThat(html).contains("Tool Search (LUCENE)", "consultarTaxaAdministracao (");
    }

    @Test
    void modulo8PausaMostraAprovarERetomaComADecisao() throws Exception {
        String ordem = "{\"codigoCliente\":\"C001\",\"fundo\":\"Lab Renda Fixa DI FIF\",\"tipo\":\"APLICACAO\",\"valor\":10000}";
        RESPOSTAS.add(pedido("emitirOrdem", ordem));

        String pausa = post("/modulos/confirmacao-tool/enviar",
                "provedor=openai&modelo=&pergunta=Aplique+10+mil&politica=METADATA");

        assertThat(pausa).contains("Aguardando a sua decisão", "emitirOrdem", "exige confirmação", "Aprovar", "Recusar",
                "decisao.call_1");
        String id = pausa.replaceAll("(?s).*name=\"id\" value=\"([^\"]+)\".*", "$1");
        assertThat(get("/modulos/confirmacao-tool/ordens")).contains("Nenhuma ordem emitida");

        RESPOSTAS.add(texto("Ordem emitida."));
        String fim = post("/modulos/confirmacao-tool/decidir", "id=" + id + "&decisao.call_1=APROVAR&motivo.call_1=");

        assertThat(fim).contains("Você aprovou emitirOrdem", "Executou emitirOrdem", "Resposta final", "Ordem emitida.");
        assertThat(get("/modulos/confirmacao-tool/ordens")).contains("ORD-0001", "C001", "REGISTRADA", "10.000,00");
        // Segunda decisão sobre a mesma pendência: recusada pelo serviço.
        assertThat(post("/modulos/confirmacao-tool/decidir", "id=" + id + "&decisao.call_1=APROVAR"))
                .contains("Pendência não encontrada");
    }

    @Test
    void telaDeAprovacaoRenderiza() throws Exception {
        assertThat(get("/modulos/confirmacao-tool")).contains("Tool Call Confirmation", "fromToolMetadata()",
                "emitirOrdem", "Livro de ordens", "data-id=\"misto\"", "Diferença da 1.x");
    }

    private static String pedido(String nome, String argumentosJson) {
        return """
                {"id":"c1","object":"chat.completion","created":1,"model":"gpt-falso",
                 "choices":[{"index":0,"message":{"role":"assistant","content":null,"refusal":null,
                    "tool_calls":[{"id":"call_1","type":"function",
                                   "function":{"name":"%s","arguments":%s}}]},
                  "logprobs":null,"finish_reason":"tool_calls"}],
                 "usage":{"prompt_tokens":30,"completion_tokens":10,"total_tokens":40}}"""
                .formatted(nome, "\"" + argumentosJson.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
    }

    private static String texto(String conteudo) {
        return """
                {"id":"c2","object":"chat.completion","created":2,"model":"gpt-falso",
                 "choices":[{"index":0,"message":{"role":"assistant","content":"%s","refusal":null},
                             "logprobs":null,"finish_reason":"stop"}],
                 "usage":{"prompt_tokens":60,"completion_tokens":8,"total_tokens":68}}""".formatted(conteudo);
    }

    private String get(String caminho) throws Exception {
        HttpResponse<String> resposta = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(resposta.statusCode()).isEqualTo(200);
        return resposta.body();
    }

    private String post(String caminho, String formulario) throws Exception {
        HttpResponse<String> resposta = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(formulario)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(resposta.statusCode()).isEqualTo(200);
        return resposta.body();
    }
}
