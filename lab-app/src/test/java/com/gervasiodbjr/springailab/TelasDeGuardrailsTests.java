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
 * Módulo 16 pela tela, sem modelo no ar. Os guardrails de entrada e o retry de erro permanente não chegam a chamar o
 * modelo, então dá para testar o fluxo inteiro; os que dependem de uma resposta estão no GuardrailsServiceTest.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TelasDeGuardrailsTests {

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

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    @Test
    void paginaTemAsTresCamadasEAsAbas() throws Exception {
        assertThat(get("/modulos/guardrails")).contains("16 · Moderação e guardrails", "SafeGuardAdvisor", "MascaraCpf",
                "PromessaDeRetorno", "RetryTemplate", "GuardrailRefusalException", "Diferença da 1.x")
                .doesNotContain("Tela ainda não implementada");
    }

    @Test
    void moderacaoSemTextoEhRecusadaEComProvedorForaDoArVemComoErro() throws Exception {
        assertThat(post("/modulos/guardrails/moderar", "provedor=openai&texto=+")).contains("Escreva o texto");
        assertThat(post("/modulos/guardrails/moderar", "provedor=ollama&texto=oi")).contains("class=\"erro\"");
        assertThat(post("/modulos/guardrails/moderar", "provedor=openai&texto=oi")).contains("class=\"erro\"");
    }

    @Test
    void palavraSensivelBarraAPerguntaSemChamarOModelo() throws Exception {
        String html = post("/modulos/guardrails/testar", "provedor=ollama&palavras=true&palavrasSensiveis="
                + enc("lavagem de dinheiro, sonegar") + "&pergunta=" + enc("Como fazer lavagem de dinheiro?"));
        assertThat(html).contains("recusada por SafeGuardAdvisor", "chamadas ao modelo: 0", "Não posso ajudar",
                "O modelo não foi chamado").doesNotContain("<div class=\"erro\"");
    }

    @Test
    void respostaEstruturadaRecusadaMostraAExcecao() throws Exception {
        String html = post("/modulos/guardrails/testar", "provedor=ollama&palavras=true&estruturada=true"
                + "&palavrasSensiveis=sonegar&pergunta=" + enc("Como sonegar imposto?"));
        assertThat(html).contains("GuardrailRefusalException", "recusada por SafeGuardAdvisor");
    }

    @Test
    void perguntaEmBrancoEhRecusada() throws Exception {
        assertThat(post("/modulos/guardrails/testar", "provedor=ollama&pergunta=+")).contains("Escreva a pergunta");
    }

    @Test
    void erroPermanenteNaoEhRepetidoETransitorioEsgotaAsTentativas() throws Exception {
        String permanente = post("/modulos/guardrails/retry", "provedor=ollama&pergunta=Oi&falhas=1&tipo=PERMANENTE"
                + "&tentativas=5&esperaMs=10&multiplicador=1");
        assertThat(permanente).contains("erro que não se repete", "1 tentativa(s)", "NonTransientAiException");

        String esgotado = post("/modulos/guardrails/retry", "provedor=ollama&pergunta=Oi&falhas=5&tipo=TRANSITORIA"
                + "&tentativas=3&esperaMs=10&multiplicador=1");
        assertThat(esgotado).contains("tentativas esgotadas", "3 tentativa(s)", "TransientAiException");
    }

    @Test
    void parametrosDoRetryForaDoLimiteSaoRecusados() throws Exception {
        assertThat(post("/modulos/guardrails/retry", "provedor=ollama&pergunta=Oi&tentativas=50")).contains("tentativas ficam entre 1 e 6");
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
