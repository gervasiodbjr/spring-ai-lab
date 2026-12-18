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
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Módulo 9 de ponta a ponta pela tela: uma conversa de três perguntas na mesma sessão, com o servidor falso da OpenAI
 * e um H2 em memória, conferindo o HTML do resultado, do log, da busca, da compaction e da lista de sessões.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TelasDeSessoesTests {

    private static HttpServer servidor;
    private static final ConcurrentLinkedQueue<String> RESPOSTAS = new ConcurrentLinkedQueue<>();
    private static final Pattern ID = Pattern.compile("id=\"sessao-devolvida\"[^>]*data-id=\"([^\"]+)\"");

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
    static void propriedades(DynamicPropertyRegistry registry) {
        registry.add("lab.ai.provedores.openai.api-key", () -> "k");
        registry.add("lab.ai.provedores.openai.base-url", () -> "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1");
        registry.add("lab.ai.provedores.ollama.base-url", () -> "http://127.0.0.1:1");
        registry.add("lab.sessoes.url", () -> "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
    }

    @LocalServerPort
    int porta;

    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void limparFila() {
        RESPOSTAS.clear();
    }

    @Test
    void telaRenderizaComRoteirosEAbas() throws Exception {
        assertThat(get("/modulos/sessoes")).contains("Session API", "Compaction por janela (descarta)",
                "data-id=\"recall\"", "Sessões gravadas", "Diferença da 1.x", "SessionAdvisors");
    }

    @Test
    void paginaNaoRepeteOsFragmentosNemMostraMensagensDeErro() throws Exception {
        String html = get("/modulos/sessoes");
        assertThat(html).doesNotContain("Sessão não encontrada", "Nada encontrado");
        // A lista de sessões entra uma vez só, pelo th:replace.
        assertThat(html.split("id=\"sessoes\"", -1)).hasSize(2);
    }

    @Test
    void conversaNaMesmaSessaoMostraORespostaOPromptEOLog() throws Exception {
        RESPOSTAS.add(texto("Olá, Ana."));
        String primeiro = post("/modulos/sessoes/enviar", form("provedor", "openai", "pergunta", "Meu nome é Ana.",
                "compactacao", "NENHUMA"));
        assertThat(primeiro).contains("sessão nova", "Olá, Ana.", "O que o modelo recebeu", "Ida ao modelo 1");
        String id = idDe(primeiro);

        RESPOSTAS.add(texto("Seu nome é Ana."));
        String segundo = post("/modulos/sessoes/enviar", form("provedor", "openai", "sessao", id,
                "pergunta", "Qual é o meu nome?", "compactacao", "NENHUMA"));
        assertThat(segundo).contains("mesma sessão", "Seu nome é Ana.", "4 mensagem(ns)", "Meu nome é Ana.");

        String log = get("/modulos/sessoes/log?id=" + id);
        assertThat(log).contains("4 evento(s) no log", "4 na visão ativa", "Meu nome é Ana.", "Seu nome é Ana.", "na visão");
        assertThat(get("/modulos/sessoes/lista")).contains("Meu nome é Ana.", "Abrir", "Excluir");
        assertThat(get("/modulos/sessoes/buscar?id=" + id + "&termos=Ana&todos=false")).contains("Olá, Ana.", "usuário");
    }

    @Test
    void compactacaoPelaTelaMarcaOQueSaiuDaVisaoEOLogGuardaTudo() throws Exception {
        RESPOSTAS.add(texto("Ok 1."));
        RESPOSTAS.add(texto("Ok 2."));
        String id = idDe(post("/modulos/sessoes/enviar", form("provedor", "openai", "pergunta", "Pergunta 1 sobre BDR")));
        post("/modulos/sessoes/enviar", form("provedor", "openai", "sessao", id, "pergunta", "Pergunta 2"));

        String compactado = post("/modulos/sessoes/compactar", form("provedor", "openai", "sessao", id,
                "compactacao", "JANELA", "manter", "1"));
        assertThat(compactado).contains("Compaction window", "2 evento(s) saíram da visão");

        String log = get("/modulos/sessoes/log?id=" + id);
        assertThat(log).contains("fora da visão", "fronteira", "5 evento(s) no log", "2 na visão ativa", "Pergunta 1 sobre BDR");
        assertThat(get("/modulos/sessoes/buscar?id=" + id + "&termos=BDR&todos=false")).contains("Pergunta 1 sobre BDR");
    }

    @Test
    void excluirTiraASessaoDaLista() throws Exception {
        RESPOSTAS.add(texto("Ok."));
        String id = idDe(post("/modulos/sessoes/enviar", form("provedor", "openai", "pergunta", "Sessão para excluir")));
        assertThat(get("/modulos/sessoes/lista")).contains("Sessão para excluir");

        assertThat(post("/modulos/sessoes/excluir", form("id", id))).doesNotContain("Sessão para excluir");
    }

    @Test
    void sessaoInexistenteVoltaComoErroNaTela() throws Exception {
        assertThat(post("/modulos/sessoes/enviar", form("provedor", "openai", "sessao", "nao-existe", "pergunta", "Oi")))
                .contains("Sessão não encontrada");
    }

    private static String idDe(String html) {
        Matcher m = ID.matcher(html);
        assertThat(m.find()).as("o fragmento devolve o id da sessão").isTrue();
        return m.group(1);
    }

    private static String form(String... pares) {
        StringBuilder corpo = new StringBuilder();
        for (int i = 0; i < pares.length; i += 2) {
            corpo.append(i == 0 ? "" : "&").append(pares[i]).append('=')
                    .append(URLEncoder.encode(pares[i + 1], StandardCharsets.UTF_8));
        }
        return corpo.toString();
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
