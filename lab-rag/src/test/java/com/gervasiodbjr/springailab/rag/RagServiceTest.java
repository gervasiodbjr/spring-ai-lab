package com.gervasiodbjr.springailab.rag;

import com.gervasiodbjr.springailab.provedores.LabAiProperties;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.provedores.TipoProvedor;
import com.gervasiodbjr.springailab.rag.RagService.Busca;
import com.gervasiodbjr.springailab.rag.RagService.Consulta;
import com.gervasiodbjr.springailab.rag.RagService.Resposta;
import com.gervasiodbjr.springailab.rag.RagService.Trecho;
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
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Indexação, busca com filtro e RAG pelo ChatClient, contra um servidor falso da OpenAI que devolve embeddings
 * determinísticos (palavras em hash: textos com as mesmas palavras ficam próximos) e uma resposta fixa de chat.
 */
class RagServiceTest {

    private static final int DIMENSOES = 128;
    private static final Pattern TEXTO_JSON = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");

    private HttpServer servidor;
    private final List<String> pedidosDeChat = new CopyOnWriteArrayList<>();
    private RagService service;

    @BeforeEach
    void subirServidorFalso() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/embeddings", this::embeddings);
        servidor.createContext("/v1/chat/completions", troca -> {
            pedidosDeChat.add(new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            responder(troca, """
                    {"id":"c1","object":"chat.completion","created":1,"model":"gpt-falso",
                     "choices":[{"index":0,"message":{"role":"assistant","content":"Resposta fixa.","refusal":null},
                                 "logprobs":null,"finish_reason":"stop"}],
                     "usage":{"prompt_tokens":20,"completion_tokens":3,"total_tokens":23}}""");
        });
        servidor.start();

        String url = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1";
        Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
        mapa.put("openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, url, "k",
                List.of("gpt-falso"), null, null, null, null, List.of("emb-falso")));
        service = new RagService(ProvedoresIA.criar(new LabAiProperties("openai", mapa)));
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    @Test
    void indexaOCorpusUmaVezSo() {
        RagService.Indexacao primeira = service.indexar("openai", "");
        RagService.Indexacao segunda = service.indexar("openai", "");

        assertThat(primeira.jaIndexado()).isFalse();
        assertThat(primeira.documentos()).isEqualTo(12);
        assertThat(primeira.chunks()).isGreaterThanOrEqualTo(12);
        assertThat(primeira.dimensoes()).isEqualTo(DIMENSOES);
        assertThat(primeira.modeloEmbedding()).isEqualTo("emb-falso");
        assertThat(segunda.jaIndexado()).isTrue();
    }

    @Test
    void buscaTrazOTrechoCertoComScoresEmOrdemDecrescente() {
        service.indexar("openai", "");

        Busca busca = service.buscar("openai", "", new Consulta("taxa de performance de 20% sobre o CDI", 3, 0, ""));

        assertThat(busca.trechos()).hasSize(3);
        assertThat(busca.trechos().get(0).metadados()).containsEntry("fundo", RegulamentosLab.MACRO)
                .containsEntry("capitulo", "3");
        assertThat(busca.trechos()).extracting(Trecho::score).doesNotContainNull().isSortedAccordingTo(
                java.util.Comparator.reverseOrder());
        assertThat(busca.filtroInterpretado()).isNull();
    }

    @Test
    void filtroDeMetadadosRestringeOsTrechos() {
        service.indexar("openai", "");

        Busca soDi = service.buscar("openai", "", new Consulta("taxa de administração", 10, 0,
                "fundo == 'Lab Renda Fixa DI FIF'"));
        assertThat(soDi.trechos()).isNotEmpty()
                .allSatisfy(t -> assertThat(t.metadados()).containsEntry("fundo", RegulamentosLab.DI));
        assertThat(soDi.filtroInterpretado()).contains("fundo");

        Busca composto = service.buscar("openai", "", new Consulta("taxa de administração", 10, 0,
                "capitulo >= 3 && classe != 'Renda Fixa'"));
        assertThat(composto.trechos()).isNotEmpty().allSatisfy(t -> {
            assertThat(Integer.parseInt(t.metadados().get("capitulo"))).isGreaterThanOrEqualTo(3);
            assertThat(t.metadados().get("classe")).isNotEqualTo("Renda Fixa");
        });
    }

    @Test
    void limiarAltoDescartaTudoEFiltroInvalidoEExplicado() {
        service.indexar("openai", "");

        assertThat(service.buscar("openai", "", new Consulta("pizza de calabresa", 5, 0.95, "")).trechos()).isEmpty();
        assertThatThrownBy(() -> service.buscar("openai", "", new Consulta("x", 5, 0, "capitulo >>> 3")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Filtro inválido");
    }

    @Test
    void semIndexarAAcaoPedeParaIndexar() {
        assertThatThrownBy(() -> service.buscar("openai", "", new Consulta("x", 3, 0, "")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Indexar");
        assertThatThrownBy(() -> new Consulta("x", 0, 0, "")).hasMessageContaining("topK");
    }

    @Test
    void perguntaComRagInjetaOsTrechosNoPromptEPodeComparar() {
        service.indexar("openai", "");

        Resposta resposta = service.perguntar("openai", "", "openai", "",
                new Consulta("Em quanto tempo recebo um resgate do fundo de ações?", 2, 0,
                        "classe == 'Ações'"), false, true);

        assertThat(resposta.comRag().texto()).isEqualTo("Resposta fixa.");
        assertThat(resposta.recuperados()).hasSize(2)
                .allSatisfy(t -> assertThat(t.metadados()).containsEntry("classe", "Ações"));
        // o último papel USER do prompt carrega o contexto recuperado
        String doUsuario = resposta.promptAoModelo().getLast().texto();
        assertThat(doUsuario).contains("Em quanto tempo recebo", resposta.recuperados().get(0).texto().substring(0, 30));
        assertThat(resposta.semRag()).isNotNull();
        assertThat(pedidosDeChat).hasSize(2);   // com RAG e sem RAG
        assertThat(pedidosDeChat.get(1)).doesNotContain("Lab Ações Dividendos");
    }

    // ---- servidor falso -------------------------------------------------------------------------------------

    private void embeddings(HttpExchange troca) throws IOException {
        String corpo = new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        boolean base64 = corpo.contains("\"encoding_format\":\"base64\"");
        String entrada = corpo.substring(corpo.indexOf("\"input\""));
        entrada = entrada.substring(entrada.indexOf(':') + 1);
        List<String> textos = new ArrayList<>();
        if (entrada.stripLeading().startsWith("[")) {
            String lista = entrada.substring(entrada.indexOf('['), entrada.indexOf(']') + 1);
            Matcher m = TEXTO_JSON.matcher(lista);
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

    /** Saco de palavras em hash, normalizado: textos com palavras em comum têm cosseno alto. */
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
}
