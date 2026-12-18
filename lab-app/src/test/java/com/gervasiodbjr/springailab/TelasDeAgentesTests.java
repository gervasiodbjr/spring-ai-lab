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

/** Módulo 18 pela tela: a página e os erros. Os fluxos em si são cobertos no AgentesServiceTest. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TelasDeAgentesTests {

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
    void paginaOferecePadroesMensagensEAbas() throws Exception {
        String html = get("/modulos/agentes");
        assertThat(html).contains("Chain", "Routing", "Parallelization", "Evaluator-optimizer", "Mensagem 4",
                "Diferença da 1.x", "AgentesService").doesNotContain("Tela ainda não implementada");
    }

    @Test
    void mensagemEmBrancoEhRecusada() throws Exception {
        assertThat(post("/modulos/agentes/executar", "provedor=openai&padrao=CHAIN&mensagem=+"))
                .contains("Escreva a mensagem do cotista").doesNotContain("Resposta final");
    }

    @Test
    void iteracoesForaDoLimiteSaoRecusadas() throws Exception {
        assertThat(post("/modulos/agentes/executar",
                "provedor=openai&padrao=AVALIADOR_OTIMIZADOR&maxIteracoes=9&mensagem="
                        + URLEncoder.encode("Oi", StandardCharsets.UTF_8))).contains("entre 1 e 5");
    }

    @Test
    void provedorForaDoArNaoDerrubaATela() throws Exception {
        String html = post("/modulos/agentes/executar", "provedor=ollama&padrao=ROTEAMENTO&mensagem=Quero+meu+resgate");
        assertThat(html).contains("class=\"erro\"").doesNotContain("Resposta final");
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
