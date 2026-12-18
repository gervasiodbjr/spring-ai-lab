package com.gervasiodbjr.springailab.embeddings;

import com.gervasiodbjr.springailab.embeddings.EmbeddingsService.Analise;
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
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** Matriz de similaridade contra um servidor OpenAI falso com embeddings por palavras em hash. */
class EmbeddingsServiceTest {

    private static final int DIMENSOES = 64;

    private HttpServer servidor;
    private EmbeddingsService service;

    @BeforeEach
    void subirServidorFalso() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/embeddings", this::embeddings);
        servidor.start();
        String url = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1";
        Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
        mapa.put("openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, url, "k",
                List.of("gpt-falso"), null, null, null, null, List.of("emb-falso")));
        service = new EmbeddingsService(ProvedoresIA.criar(new LabAiProperties("openai", mapa)));
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    @Test
    void separaUmaFrasePorLinhaSemLinhasEmBranco() {
        assertThat(EmbeddingsService.separar(" a b \r\n\n c d\n  \n")).containsExactly("a b", "c d");
        assertThat(EmbeddingsService.separar(null)).isEmpty();
    }

    @Test
    void matrizTemDiagonalUmSimetriaEParesEmOrdem() {
        Analise analise = service.analisar("openai", "", List.of("taxa de administração do fundo",
                "qual a taxa de administração do fundo", "prazo de resgate das cotas"));

        assertThat(analise.modeloEmbedding()).isEqualTo("emb-falso");
        assertThat(analise.dimensoes()).isEqualTo(DIMENSOES);
        assertThat(analise.frases()).hasSize(3);
        assertThat(analise.frases().getFirst().inicio()).hasSize(8);
        assertThat(analise.frases().getFirst().norma()).isCloseTo(1.0, within(1e-5));
        for (int i = 0; i < 3; i++) {
            assertThat(analise.matriz().get(i).get(i)).isEqualTo(1.0);
            for (int j = 0; j < 3; j++) {
                assertThat(analise.matriz().get(i).get(j)).isCloseTo(analise.matriz().get(j).get(i), within(1e-9));
            }
        }
        assertThat(analise.pares()).hasSize(3);
        assertThat(analise.pares().getFirst().a()).isEqualTo(1);
        assertThat(analise.pares().getFirst().b()).isEqualTo(2);
        assertThat(analise.pares().getFirst().similaridade()).isGreaterThan(0.9);
        assertThat(analise.pares()).extracting(EmbeddingsService.Par::similaridade)
                .isSortedAccordingTo(java.util.Comparator.reverseOrder());
        assertThat(analise.pares().getLast().similaridade()).isLessThan(0.3);
    }

    @Test
    void cossenoDeVetoresConhecidos() {
        assertThat(EmbeddingsService.cosseno(new float[]{1, 0}, new float[]{0, 1})).isZero();
        assertThat(EmbeddingsService.cosseno(new float[]{1, 2}, new float[]{2, 4})).isCloseTo(1.0, within(1e-9));
        assertThat(EmbeddingsService.cosseno(new float[]{1, 0}, new float[]{-1, 0})).isCloseTo(-1.0, within(1e-9));
        assertThat(EmbeddingsService.cosseno(new float[]{0, 0}, new float[]{1, 1})).isZero();
    }

    @Test
    void recusaQuantidadeOuTamanhoForaDosLimites() {
        assertThatThrownBy(() -> service.analisar("openai", "", List.of("só uma")))
                .hasMessageContaining("de 2 a 12 frases");
        assertThatThrownBy(() -> service.analisar("openai", "", java.util.Collections.nCopies(13, "x y")))
                .hasMessageContaining("de 2 a 12 frases");
        assertThatThrownBy(() -> service.analisar("openai", "", List.of("a".repeat(501), "b")))
                .hasMessageContaining("até 500 caracteres");
    }

    // ---- servidor falso -------------------------------------------------------------------------------------

    private void embeddings(HttpExchange troca) throws IOException {
        String corpo = new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        boolean base64 = corpo.contains("\"encoding_format\":\"base64\"");
        String entrada = corpo.substring(corpo.indexOf("\"input\""));
        entrada = entrada.substring(entrada.indexOf(':') + 1).stripLeading();
        List<String> textos = new ArrayList<>();
        boolean lista = entrada.startsWith("[");
        int i = lista ? 1 : 0;
        while (i < entrada.length()) {
            char c = entrada.charAt(i);
            if (c == '"') {
                StringBuilder texto = new StringBuilder();
                i++;
                while (entrada.charAt(i) != '"') {
                    if (entrada.charAt(i) == '\\') {
                        texto.append(entrada.charAt(i++));
                    }
                    texto.append(entrada.charAt(i++));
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
        StringBuilder dados = new StringBuilder();
        for (int k = 0; k < textos.size(); k++) {
            float[] vetor = vetor(textos.get(k));
            String valor;
            if (base64) {
                ByteBuffer buffer = ByteBuffer.allocate(vetor.length * 4).order(ByteOrder.LITTLE_ENDIAN);
                for (float f : vetor) {
                    buffer.putFloat(f);
                }
                valor = "\"" + Base64.getEncoder().encodeToString(buffer.array()) + "\"";
            } else {
                StringBuilder l = new StringBuilder("[");
                for (int j = 0; j < vetor.length; j++) {
                    l.append(j == 0 ? "" : ",").append(vetor[j]);
                }
                valor = l.append("]").toString();
            }
            dados.append(k == 0 ? "" : ",").append("{\"object\":\"embedding\",\"index\":").append(k)
                    .append(",\"embedding\":").append(valor).append("}");
        }
        byte[] resposta = ("{\"object\":\"list\",\"data\":[" + dados + "],\"model\":\"emb-falso\","
                + "\"usage\":{\"prompt_tokens\":1,\"total_tokens\":1}}").getBytes(StandardCharsets.UTF_8);
        troca.getResponseHeaders().add("Content-Type", "application/json");
        troca.sendResponseHeaders(200, resposta.length);
        troca.getResponseBody().write(resposta);
        troca.close();
    }

    private static float[] vetor(String texto) {
        float[] vetor = new float[DIMENSOES];
        String limpo = Normalizer.normalize(texto.toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        for (String palavra : limpo.split("[^a-z0-9]+")) {
            if (palavra.length() > 2 && !palavra.equals("qual")) {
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
}
