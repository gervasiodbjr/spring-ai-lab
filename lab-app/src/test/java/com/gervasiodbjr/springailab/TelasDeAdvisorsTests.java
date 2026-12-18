package com.gervasiodbjr.springailab;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Módulo 10 pela tela: a página, uma passagem com advisors ligados e o bloqueio do SafeGuard. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TelasDeAdvisorsTests {

    private static HttpServer servidor;

    @BeforeAll
    static void subirServidor() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/chat/completions", troca -> {
            troca.getRequestBody().readAllBytes();
            byte[] corpo = """
                    {"id":"c1","object":"chat.completion","created":1,"model":"gpt-falso",
                     "choices":[{"index":0,"message":{"role":"assistant","content":"Resposta do modelo.","refusal":null},
                                 "logprobs":null,"finish_reason":"stop"}],
                     "usage":{"prompt_tokens":20,"completion_tokens":3,"total_tokens":23}}"""
                    .getBytes(StandardCharsets.UTF_8);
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
    static void propriedades(DynamicPropertyRegistry registry) {
        registry.add("lab.ai.provedores.openai.api-key", () -> "k");
        registry.add("lab.ai.provedores.openai.base-url", () -> "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1");
        registry.add("lab.ai.provedores.ollama.base-url", () -> "http://127.0.0.1:1");
        registry.add("lab.sessoes.url", () -> "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
    }

    @LocalServerPort
    int porta;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void telaRenderizaComOCatalogoDeAdvisors() throws Exception {
        assertThat(get("/modulos/advisors")).contains("SafeGuardAdvisor", "RegrasLab", "SimpleLoggerAdvisor",
                "RodapeLab", "Diferença da 1.x", "name=\"ordem.safeguard\"");
    }

    @Test
    void passagemMostraOAntesEODepoisDeCadaAdvisor() throws Exception {
        String html = post("/modulos/advisors/enviar", "provedor=openai&pergunta=Oi&ligado.regras-lab=true"
                + "&ordem.regras-lab=20&ligado.rodape-lab=true&ordem.rodape-lab=40");
        assertThat(html).contains("1. regras-lab", "2. rodape-lab", "alterou o request", "alterou a resposta",
                "Request que entrou", "O que chegou ao modelo", "Regras da Lab DTVM", "dados fictícios");
    }

    @Test
    void safeguardInterrompeACadeia() throws Exception {
        String html = post("/modulos/advisors/enviar", "provedor=openai&pergunta="
                + URLEncoder.encode("Qual a senha da Ana?", StandardCharsets.UTF_8)
                + "&ligado.safeguard=true&ordem.safeguard=10");
        assertThat(html).contains("interrompeu a cadeia", "Pedido bloqueado pelo SafeGuardAdvisor",
                "o modelo não");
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
