package com.gervasiodbjr.springailab.cache;

import com.gervasiodbjr.springailab.cache.CacheSemanticoService.Backend;
import com.gervasiodbjr.springailab.cache.CacheSemanticoService.Pedido;
import com.gervasiodbjr.springailab.cache.CacheSemanticoService.Resultado;
import com.gervasiodbjr.springailab.provedores.LabAiProperties;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.provedores.TipoProvedor;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * O SemanticCacheAdvisor oficial sobre o cache em memória, contra um servidor falso da OpenAI: o contador de chamadas
 * de chat mostra se a pergunta chegou ao modelo.
 */
class CacheSemanticoServiceTest {

    private static final Pattern TEXTO_JSON = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");

    private HttpServer servidor;
    private final AtomicInteger chamadasDeChat = new AtomicInteger();
    private CacheSemanticoService service;

    @BeforeEach
    void subirServidorFalso() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/embeddings", this::embeddings);
        servidor.createContext("/v1/chat/completions", troca -> {
            troca.getRequestBody().readAllBytes();
            int n = chamadasDeChat.incrementAndGet();
            responder(troca, """
                    {"id":"c1","object":"chat.completion","created":1,"model":"gpt-falso",
                     "choices":[{"index":0,"message":{"role":"assistant","content":"Resposta %d.","refusal":null},
                                 "logprobs":null,"finish_reason":"stop"}],
                     "usage":{"prompt_tokens":20,"completion_tokens":3,"total_tokens":23}}""".formatted(n));
        });
        servidor.start();
        String url = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1";
        Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
        mapa.put("openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, url, "k",
                List.of("gpt-falso"), null, null, null, null, List.of("emb-falso")));
        service = new CacheSemanticoService(ProvedoresIA.criar(new LabAiProperties("openai", mapa)),
                false, "localhost", 6379);
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    private Pedido pedido(String pergunta, String escopo, double limiar) {
        return new Pedido(Backend.MEMORIA, "openai", "", "openai", "", pergunta, escopo, limiar, 0);
    }

    @Test
    void segundaPerguntaParecidaVemDoCacheESemChamarOModelo() {
        Resultado primeira = service.perguntar(pedido("taxa de administração do fundo multimercado", "A", 0.8));
        Resultado segunda = service.perguntar(pedido("qual a taxa de administração do fundo multimercado", "A", 0.8));

        assertThat(primeira.acerto()).isFalse();
        assertThat(primeira.chamadasAoModelo()).isEqualTo(1);
        assertThat(primeira.eventos()).extracting(e -> e.tipo().name()).containsExactly("CONSULTA", "GRAVACAO");

        assertThat(segunda.acerto()).isTrue();
        assertThat(segunda.chamadasAoModelo()).isZero();
        assertThat(segunda.resposta().texto()).isEqualTo(primeira.resposta().texto()).isEqualTo("Resposta 1.");
        assertThat(segunda.tokensEconomizados()).isEqualTo(23);
        assertThat(segunda.eventos()).hasSize(1);
        assertThat(segunda.eventos().getFirst().score()).isGreaterThan(0.8);
        assertThat(chamadasDeChat).hasValue(1);
        assertThat(segunda.totais().acertos()).isEqualTo(1);
        assertThat(segunda.totais().perguntas()).isEqualTo(2);
    }

    @Test
    void perguntaDiferenteVaiAoModelo() {
        service.perguntar(pedido("taxa de administração do fundo multimercado", "A", 0.8));
        Resultado outra = service.perguntar(pedido("prazo de resgate das cotas de ações", "A", 0.8));

        assertThat(outra.acerto()).isFalse();
        assertThat(chamadasDeChat).hasValue(2);
    }

    @Test
    void outroEscopoNaoEnxergaOCacheDeOutro() {
        service.perguntar(pedido("saldo da minha conta corrente", "A", 0.8));
        Resultado deB = service.perguntar(pedido("saldo da minha conta corrente", "B", 0.8));

        assertThat(deB.acerto()).isFalse();
        assertThat(chamadasDeChat).hasValue(2);
    }

    @Test
    void semEscopoOAdvisorIgnoraOCache() {
        Resultado a = service.perguntar(pedido("prazo de resgate das cotas", "", 0.8));
        Resultado b = service.perguntar(pedido("prazo de resgate das cotas", "", 0.8));

        assertThat(a.ignorouOCache()).isTrue();
        assertThat(b.acerto()).isFalse();
        assertThat(b.eventos()).isEmpty();
        assertThat(chamadasDeChat).hasValue(2);
    }

    @Test
    void limiarMaisAltoTrocaAcertoPorFalhaSemPerderOCache() {
        service.perguntar(pedido("taxa de administração do fundo multimercado", "A", 0.5));

        assertThat(service.perguntar(pedido("taxa do fundo multimercado", "A", 0.99)).acerto()).isFalse();
        assertThat(service.perguntar(pedido("taxa do fundo multimercado", "A", 0.5)).acerto()).isTrue();
    }

    @Test
    void limparEsvaziaOCacheEZeraOsTotais() {
        service.perguntar(pedido("prazo de resgate das cotas", "A", 0.8));
        assertThat(service.entradas("openai", "")).hasSize(1);

        service.limpar(Backend.MEMORIA, "openai", "");

        assertThat(service.entradas("openai", "")).isEmpty();
        assertThat(service.totais(Backend.MEMORIA, "openai", "").perguntas()).isZero();
        assertThat(service.perguntar(pedido("prazo de resgate das cotas", "A", 0.8)).acerto()).isFalse();
    }

    @Test
    void redisDesligadoExplicaComoLigar() {
        assertThat(service.statusRedis()).contains("lab.cache.redis.habilitado=true");
        assertThatThrownBy(() -> service.perguntar(new Pedido(Backend.REDIS, "openai", "", "openai", "",
                "x y z", "A", 0.8, 0))).hasMessageContaining("Redis não está disponível");
    }

    /** Só roda com um Redis Stack em localhost:6379 (docker compose up -d redis); sem ele, é ignorado. */
    static boolean redisNoAr() {
        try (java.net.Socket socket = new java.net.Socket()) {
            socket.connect(new InetSocketAddress("localhost", 6379), 300);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIf("redisNoAr")
    void redisOficialAcertaAReformulacaoEIsolaOEscopo() {
        CacheSemanticoService comRedis = new CacheSemanticoService(service.provedores(), true, "localhost", 6379);
        comRedis.limpar(Backend.REDIS, "openai", "");
        Pedido primeira = new Pedido(Backend.REDIS, "openai", "", "openai", "",
                "taxa de administração do fundo multimercado", "A", 0.8, 60);
        Pedido reformulada = new Pedido(Backend.REDIS, "openai", "", "openai", "",
                "qual a taxa de administração do fundo multimercado", "A", 0.8, 60);
        Pedido outroEscopo = new Pedido(Backend.REDIS, "openai", "", "openai", "",
                "taxa de administração do fundo multimercado", "B", 0.8, 60);

        assertThat(comRedis.statusRedis()).isNull();
        assertThat(comRedis.perguntar(primeira).acerto()).isFalse();
        Resultado acerto = comRedis.perguntar(reformulada);
        assertThat(acerto.acerto()).isTrue();
        assertThat(acerto.chamadasAoModelo()).isZero();
        assertThat(acerto.resposta().texto()).isEqualTo("Resposta 1.");
        assertThat(comRedis.perguntar(outroEscopo).acerto()).isFalse();
        assertThat(chamadasDeChat).hasValue(2);

        comRedis.limpar(Backend.REDIS, "openai", "");
        assertThat(comRedis.perguntar(reformulada).acerto()).isFalse();
        comRedis.limpar(Backend.REDIS, "openai", "");
    }

    // ---- servidor falso -------------------------------------------------------------------------------------

    private void embeddings(HttpExchange troca) throws IOException {
        String corpo = new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        boolean base64 = corpo.contains("\"encoding_format\":\"base64\"");
        String entrada = corpo.substring(corpo.indexOf("\"input\""));
        entrada = entrada.substring(entrada.indexOf(':') + 1);
        List<String> textos = textosDe(entrada);
        StringBuilder dados = new StringBuilder();
        for (int i = 0; i < textos.size(); i++) {
            float[] vetor = EmbeddingsDePalavras.vetor(descapar(textos.get(i)));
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

    /** Lê as strings JSON de "input" (uma só ou uma lista), respeitando aspas e escapes: o texto pode ter ']'. */
    private static List<String> textosDe(String entrada) {
        List<String> textos = new ArrayList<>();
        String resto = entrada.stripLeading();
        boolean lista = resto.startsWith("[");
        int i = lista ? 1 : 0;
        while (i < resto.length()) {
            char c = resto.charAt(i);
            if (c == '"') {
                StringBuilder texto = new StringBuilder();
                i++;
                while (resto.charAt(i) != '"') {
                    if (resto.charAt(i) == '\\') {
                        texto.append(resto.charAt(i++));
                    }
                    texto.append(resto.charAt(i++));
                }
                textos.add(texto.toString());
                if (!lista) {
                    break;
                }
            } else if (c == ']') {
                break;
            }
            i++;
        }
        return textos;
    }

    /** O SDK da OpenAI manda o acento ora cru, ora como \\uXXXX: o vetor falso precisa do mesmo texto nos dois casos. */
    private static String descapar(String json) {
        Matcher m = Pattern.compile("\\\\u([0-9a-fA-F]{4})").matcher(json);
        StringBuilder saida = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(saida, Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(m.group(1), 16))));
        }
        return m.appendTail(saida).toString();
    }

    private static void responder(HttpExchange troca, String json) throws IOException {
        byte[] corpo = json.getBytes(StandardCharsets.UTF_8);
        troca.getResponseHeaders().add("Content-Type", "application/json");
        troca.sendResponseHeaders(200, corpo.length);
        troca.getResponseBody().write(corpo);
        troca.close();
    }
}
