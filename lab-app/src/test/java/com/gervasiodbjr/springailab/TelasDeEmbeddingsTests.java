package com.gervasiodbjr.springailab;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.net.InetSocketAddress;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** Módulo 14 pela tela: página, heatmap de similaridade e validação das frases. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TelasDeEmbeddingsTests {

    private static final int DIMENSOES = 128;
    private static final Pattern TEXTO_JSON = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static HttpServer servidor;

    @BeforeAll
    static void subirServidor() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/embeddings", TelasDeEmbeddingsTests::embeddings);
        servidor.createContext("/v1/chat/completions", troca -> {
            troca.getRequestBody().readAllBytes();
            responder(troca, """
                    {"id":"c1","object":"chat.completion","created":1,"model":"gpt-falso",
                     "choices":[{"index":0,"message":{"role":"assistant","content":"Resposta fixa.","refusal":null},
                                 "logprobs":null,"finish_reason":"stop"}],
                     "usage":{"prompt_tokens":20,"completion_tokens":3,"total_tokens":23}}""");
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
    void paginaOferecePerfisDeFrasesEModelos() throws Exception {
        assertThat(get("/modulos/embeddings")).contains("EmbeddingModel", "text-embedding-3-small",
                "Mesmo sentido, outras palavras", "Diferença da 1.x");
    }

    @Test
    void geraOHeatmapComDiagonalEParesOrdenados() throws Exception {
        String html = post("/modulos/embeddings/analisar", form("provedorEmb", "openai", "frases",
                "taxa de administração do fundo\nqual a taxa de administração do fundo\nprazo de resgate das cotas"));
        assertThat(html).contains("Heatmap de similaridade", "128 dimensões", "3 frases em uma chamada",
                "1,00", "#1 × #2", "Pares, do mais parecido");
    }

    @Test
    void poucasFrasesSaoExplicadasPorEscrito() throws Exception {
        String html = post("/modulos/embeddings/analisar", form("provedorEmb", "openai", "frases", "uma só"));
        assertThat(html).contains("de 2 a 12 frases").doesNotContain("Heatmap");
    }

    // ---- servidor falso -------------------------------------------------------------------------------------

    private static void embeddings(HttpExchange troca) throws IOException {
        String corpo = new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        boolean base64 = corpo.contains("\"encoding_format\":\"base64\"");
        String entrada = corpo.substring(corpo.indexOf("\"input\""));
        entrada = entrada.substring(entrada.indexOf(':') + 1);
        List<String> textos = new ArrayList<>();
        if (entrada.stripLeading().startsWith("[")) {
            Matcher m = TEXTO_JSON.matcher(entrada.substring(entrada.indexOf('['), entrada.indexOf(']') + 1));
            while (m.find()) {
                textos.add(m.group(1));
            }
        } else {
            Matcher m = TEXTO_JSON.matcher(entrada);
            if (m.find()) {
                textos.add(m.group(1));
            }
        }
        StringBuilder dados = new StringBuilder();
        for (int i = 0; i < textos.size(); i++) {
            float[] vetor = vetor(textos.get(i));
            String valor;
            if (base64) {
                ByteBuffer buffer = ByteBuffer.allocate(vetor.length * 4).order(ByteOrder.LITTLE_ENDIAN);
                for (float f : vetor) {
                    buffer.putFloat(f);
                }
                valor = "\"" + Base64.getEncoder().encodeToString(buffer.array()) + "\"";
            } else {
                StringBuilder lista = new StringBuilder("[");
                for (int j = 0; j < vetor.length; j++) {
                    lista.append(j == 0 ? "" : ",").append(vetor[j]);
                }
                valor = lista.append("]").toString();
            }
            dados.append(i == 0 ? "" : ",").append("{\"object\":\"embedding\",\"index\":").append(i)
                    .append(",\"embedding\":").append(valor).append("}");
        }
        responder(troca, "{\"object\":\"list\",\"data\":[" + dados + "],\"model\":\"emb-falso\","
                + "\"usage\":{\"prompt_tokens\":1,\"total_tokens\":1}}");
    }

    private static float[] vetor(String texto) {
        float[] vetor = new float[DIMENSOES];
        String limpo = Normalizer.normalize(texto.toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        for (String palavra : limpo.split("[^a-z0-9]+")) {
            if (palavra.length() > 2) {
                vetor[Math.floorMod(palavra.hashCode(), DIMENSOES)] += 1;
            }
        }
        double norma = 0;
        for (float v : vetor) {
            norma += v * v;
        }
        norma = Math.sqrt(norma == 0 ? 1 : norma);
        for (int i = 0; i < vetor.length; i++) {
            vetor[i] /= (float) norma;
        }
        return vetor;
    }

    private static void responder(HttpExchange troca, String json) throws IOException {
        byte[] corpo = json.getBytes(StandardCharsets.UTF_8);
        troca.getResponseHeaders().add("Content-Type", "application/json");
        troca.sendResponseHeaders(200, corpo.length);
        troca.getResponseBody().write(corpo);
        troca.close();
    }

    private static String form(String... pares) {
        StringBuilder corpo = new StringBuilder();
        for (int i = 0; i < pares.length; i += 2) {
            corpo.append(i == 0 ? "" : "&").append(pares[i]).append('=')
                    .append(URLEncoder.encode(pares[i + 1], StandardCharsets.UTF_8));
        }
        return corpo.toString();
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
