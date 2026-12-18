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

/** Módulo 17 pela tela: a página e os erros de provedor. As probabilidades são cobertas no TriagemServiceTest. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TelasDeDecisionTests {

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
    void paginaOferecePerguntasTicketsEProvedoresComDecisao() throws Exception {
        String html = get("/modulos/decision");
        assertThat(html).contains("DecisionModel", "gpt-6-luna", "d1-omni:600m", "Ticket 5", "Diferença da 1.x",
                "ChoiceQuestion");
        assertThat(html).doesNotContain("data-modelos=\"claude");
    }

    @Test
    void provedorSemDecisaoEhExplicadoPorEscrito() throws Exception {
        String html = post("/modulos/decision/triar", "provedor=anthropic&ticket=" + URLEncoder.encode("Oi", StandardCharsets.UTF_8));
        assertThat(html).contains("não tem modelos de decisão").doesNotContain("O que o código decidiu");
    }

    @Test
    void ticketEmBrancoEhRecusado() throws Exception {
        assertThat(post("/modulos/decision/triar", "provedor=openai&ticket=+")).contains("Escreva o texto do ticket");
    }

    @Test
    void provedorForaDoArNaoDerrubaATela() throws Exception {
        String html = post("/modulos/decision/triar", "provedor=ollama&ticket=Quero+meu+resgate");
        assertThat(html).contains("class=\"erro\"").doesNotContain("O que o código decidiu");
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
