package com.gervasiodbjr.springailab.avaliacao;

import com.gervasiodbjr.springailab.avaliacao.AvaliacaoService.Config;
import com.gervasiodbjr.springailab.avaliacao.AvaliacaoService.Geracao;
import com.gervasiodbjr.springailab.avaliacao.AvaliacaoService.Relatorio;
import com.gervasiodbjr.springailab.avaliacao.AvaliacaoService.Resultado;
import com.gervasiodbjr.springailab.provedores.LabAiProperties;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.provedores.TipoProvedor;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** O juiz é um servidor falso da OpenAI que responde YES/NO na ordem em que os evaluators perguntam. */
class AvaliacaoServiceTest {

    private HttpServer servidor;
    private final Deque<String> veredictos = new ArrayDeque<>();
    private final List<String> prompts = new ArrayList<>();
    private AvaliacaoService service;

    @BeforeEach
    void subir() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/chat/completions", troca -> {
            prompts.add(new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String veredicto = veredictos.isEmpty() ? "yes" : veredictos.poll();
            byte[] corpo = """
                    {"id":"c","object":"chat.completion","created":1,"model":"gpt-falso",
                     "choices":[{"index":0,"message":{"role":"assistant","content":"%s","refusal":null},
                                 "logprobs":null,"finish_reason":"stop"}],
                     "usage":{"prompt_tokens":5,"completion_tokens":1,"total_tokens":6}}""".formatted(veredicto)
                    .getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(200, corpo.length);
            troca.getResponseBody().write(corpo);
            troca.close();
        });
        servidor.start();
        String url = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1";
        Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
        mapa.put("openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, url, "k",
                List.of("gpt-falso"), null, null, null));
        service = new AvaliacaoService(ProvedoresIA.criar(new LabAiProperties("openai", mapa)), null);
    }

    @AfterEach
    void derrubar() {
        servidor.stop(0);
    }

    private static Config config(String... casos) {
        return new Config("openai", "", "openai", "", "openai", "", 3, Set.of(casos));
    }

    @Test
    void bateriaTemCasosNoCorpusEForaDele() {
        assertThat(AvaliacaoService.bateria()).hasSizeGreaterThanOrEqualTo(6);
        assertThat(AvaliacaoService.bateria()).extracting(AvaliacaoService.Caso::categoria)
                .contains(AvaliacaoService.DENTRO, AvaliacaoService.FORA);
    }

    @Test
    void relevanciaEFidelidadeSaoAvaliadasPorCaso() {
        // caso 1: relevante e fiel; caso 2: relevante mas alucinou (fidelidade "no")
        veredictos.addAll(List.of("YES", "yes", "YES", "no"));

        Relatorio relatorio = service.rodar(config("taxa-di", "resgate-macro"),
                pergunta -> new Geracao("Resposta para " + pergunta, List.of("Trecho do regulamento")));

        assertThat(relatorio.resultados()).hasSize(2);
        assertThat(relatorio.relevantes()).isEqualTo(2);
        assertThat(relatorio.fieis()).isEqualTo(1);
        assertThat(relatorio.aprovados()).isEqualTo(1);
        assertThat(relatorio.resultados().get(1).fidelidade().aprovado()).isFalse();
        assertThat(relatorio.resultados().get(0).relevancia().nota()).isEqualTo(1f);
        assertThat(prompts).hasSize(4);
        assertThat(prompts.getFirst()).contains("Trecho do regulamento", "Resposta para Qual a taxa");
    }

    @Test
    void falhaEmUmCasoNaoDerrubaABateria() {
        Relatorio relatorio = service.rodar(config("taxa-di", "bitcoin"), pergunta -> {
            if (pergunta.contains("Bitcoin")) {
                throw new IllegalStateException("Ollama fora do ar");
            }
            return new Geracao("ok", List.of("ctx"));
        });

        assertThat(relatorio.erros()).isEqualTo(1);
        assertThat(relatorio.avaliados()).isEqualTo(1);
        assertThat(relatorio.resultados().get(1).erro()).contains("Ollama fora do ar");
        assertThat(relatorio.resultados().get(1).ok()).isFalse();
    }

    @Test
    void avaliacaoManualUsaOContextoInformado() {
        veredictos.addAll(List.of("YES", "NO"));

        Resultado r = service.avaliar("openai", "", "Qual a taxa?", "A taxa é de 5% ao ano.", "A taxa é de 0,30% ao ano.");

        assertThat(r.relevancia().aprovado()).isTrue();
        assertThat(r.fidelidade().aprovado()).isFalse();
        assertThat(prompts.get(1)).contains("A taxa é de 0,30% ao ano.", "A taxa é de 5% ao ano.");
    }

    @Test
    void entradasInvalidasSaoRecusadas() {
        assertThatThrownBy(() -> service.avaliar("openai", "", " ", "x", "y")).hasMessageContaining("Preencha");
        assertThatThrownBy(() -> new Config("a", "", "a", "", "a", "", 0, null)).hasMessageContaining("topK");
        assertThatThrownBy(() -> service.rodar(config("nao-existe"), p -> new Geracao("", List.of())))
                .hasMessageContaining("Nenhuma pergunta");
    }
}
