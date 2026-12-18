package com.gervasiodbjr.springailab;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Módulos 21, 22 e 23 pela tela, sem modelo no ar: as páginas, o painel de traces, os erros que aparecem em vez de
 * derrubar a tela e a pendência inexistente. Os fluxos com modelo (falso) estão nos testes de cada módulo.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TelasDeProducaoTests {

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
    void paginasExistemComAbasESemEmConstrucao() throws Exception {
        assertThat(get("/modulos/observabilidade")).contains("21 · Observabilidade", "Diferença da 1.x", "ColetorObservacoes")
                .doesNotContain("Tela ainda não implementada");
        assertThat(get("/modulos/avaliacao")).contains("22 · Avaliação", "RelevancyEvaluator", "FactCheckingEvaluator",
                "Qual o rendimento do Bitcoin").doesNotContain("Tela ainda não implementada");
        assertThat(get("/modulos/agente-final")).contains("23 · Agente da administradora", "AgenteService", "Livro de ordens")
                .doesNotContain("Tela ainda não implementada");
    }

    @Test
    void perguntaComModeloForaDoArApareceComoErroEOTraceFicaMarcado() throws Exception {
        String html = post("/modulos/observabilidade/executar", "provedor=ollama&pergunta=Oi");
        assertThat(html).contains("class=\"erro\"");

        String painel = get("/modulos/observabilidade/painel");
        assertThat(painel).contains("Traces recentes", "Métricas por observação", "lab.pergunta", "spring.ai.chat.client");

        assertThat(post("/modulos/observabilidade/limpar", "")).contains("Nenhum trace ainda");
    }

    @Test
    void perguntaEmBrancoEhRecusadaNoModulo21() throws Exception {
        assertThat(post("/modulos/observabilidade/executar", "provedor=ollama&pergunta=+"))
                .contains("Escreva a pergunta");
    }

    @Test
    void bateriaComProvedorForaDoArMostraOErroPorCasoSemDerrubarATela() throws Exception {
        String html = post("/modulos/avaliacao/bateria",
                "provedor=ollama&provedorEmb=ollama&provedorJuiz=ollama&topK=3&casos=taxa-di&casos=bitcoin");
        assertThat(html).contains("2 com erro", "Qual a taxa de administração do Lab Renda Fixa DI?")
                .contains("class=\"erro\"");
    }

    @Test
    void bateriaSemCasosEscolhidosEhRecusadaEForaDoLimiteTambem() throws Exception {
        assertThat(post("/modulos/avaliacao/bateria",
                "provedor=ollama&provedorEmb=ollama&provedorJuiz=ollama&casos=nao-existe"))
                .contains("Nenhuma pergunta da bateria");
        assertThat(post("/modulos/avaliacao/bateria", "provedor=ollama&provedorEmb=ollama&provedorJuiz=ollama&topK=99"))
                .contains("entre 1 e 10");
    }

    @Test
    void avaliacaoManualExigePerguntaERespostaEMostraErroDoJuiz() throws Exception {
        assertThat(post("/modulos/avaliacao/manual", "provedorJuiz=ollama&pergunta=Oi&resposta=+"))
                .contains("Preencha a pergunta e a resposta");
        assertThat(post("/modulos/avaliacao/manual", "provedorJuiz=ollama&pergunta=Oi&resposta=Olá&contexto=x"))
                .contains("class=\"erro\"");
    }

    @Test
    void agenteSemModeloMostraErroEPendenciaInexistenteEhRecusada() throws Exception {
        assertThat(post("/modulos/agente-final/enviar", "provedor=ollama&mensagem=Oi&usarMcp=true"))
                .contains("class=\"erro\"");
        assertThat(post("/modulos/agente-final/enviar", "provedor=ollama&mensagem=+"))
                .contains("Escreva a mensagem");
        assertThat(post("/modulos/agente-final/decidir", "id=nao-existe")).contains("Pendência não encontrada");
        assertThat(get("/modulos/agente-final/ordens")).contains("Nenhuma ordem emitida");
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
