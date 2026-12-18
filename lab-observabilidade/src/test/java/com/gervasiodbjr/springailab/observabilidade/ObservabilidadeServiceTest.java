package com.gervasiodbjr.springailab.observabilidade;

import com.gervasiodbjr.springailab.observabilidade.ColetorObservacoes.Span;
import com.gervasiodbjr.springailab.observabilidade.ColetorObservacoes.Tipo;
import com.gervasiodbjr.springailab.observabilidade.ObservabilidadeService.Execucao;
import com.gervasiodbjr.springailab.observabilidade.ObservabilidadeService.Pedido;
import com.gervasiodbjr.springailab.provedores.LabAiProperties;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.provedores.TipoProvedor;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Módulo 21 contra um servidor falso da OpenAI: confere a árvore de spans que o Spring AI gera de verdade. */
class ObservabilidadeServiceTest {

    private HttpServer servidor;
    private final Deque<String> respostas = new ArrayDeque<>();
    private ColetorObservacoes coletor;
    private ObservabilidadeService service;

    @BeforeEach
    void subir() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/chat/completions", troca -> {
            troca.getRequestBody().readAllBytes();
            String corpo = respostas.poll();
            int status = corpo == null ? 500 : 200;
            byte[] bytes = (corpo == null ? "{\"error\":{\"message\":\"sem resposta\"}}" : corpo).getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(status, bytes.length);
            troca.getResponseBody().write(bytes);
            troca.close();
        });
        servidor.start();
        String url = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1";
        Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
        mapa.put("openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, url, "k",
                List.of("gpt-falso"), null, null, null));
        coletor = new ColetorObservacoes();
        ObservationRegistry registro = ObservationRegistry.create();
        registro.observationConfig().observationHandler(coletor);
        service = new ObservabilidadeService(ProvedoresIA.criar(new LabAiProperties("openai", mapa), registro), registro, coletor);
    }

    @AfterEach
    void derrubar() {
        servidor.stop(0);
    }

    @Test
    void perguntaSimplesGeraUmTraceComChatClientEModelo() {
        respostas.add(texto("Olá!"));

        Execucao execucao = service.executar("openai", "", new Pedido("Oi", false, false));

        assertThat(execucao.resposta()).isEqualTo("Olá!");
        assertThat(execucao.traco()).isNotNull();
        List<Span> spans = execucao.traco().spans();
        assertThat(spans.getFirst().tipo()).isEqualTo(Tipo.PERGUNTA);
        assertThat(spans.getFirst().nivel()).isZero();
        assertThat(spans).extracting(Span::tipo).contains(Tipo.CHAT_CLIENT, Tipo.MODELO);
        assertThat(spans).filteredOn(s -> s.tipo() != Tipo.PERGUNTA).allMatch(s -> s.nivel() >= 1);
        assertThat(execucao.traco().tokensEntrada()).isEqualTo(60);
        assertThat(execucao.traco().tokensSaida()).isEqualTo(8);
        System.out.println("SPANS: " + spans.stream().map(s -> "  ".repeat(s.nivel()) + s.nome() + " [" + s.tipo() + "]").toList());
    }

    @Test
    void toolEAdvisorApareceNoMesmoTrace() {
        respostas.add(chamada("call_1", "consultarCotacao", "{\"fundo\":\"Multimercado\"}"));
        respostas.add(texto("A cota está em tal valor."));

        Execucao execucao = service.executar("openai", "", new Pedido("Qual a cota do Multimercado?", true, true));

        List<Span> spans = execucao.traco().spans();
        System.out.println("SPANS: " + spans.stream().map(s -> "  ".repeat(s.nivel()) + s.nome() + " [" + s.tipo() + "]").toList());
        assertThat(spans).extracting(Span::tipo).contains(Tipo.TOOL, Tipo.ADVISOR);
        assertThat(spans.stream().filter(s -> s.tipo() == Tipo.MODELO).count()).isEqualTo(2);
        assertThat(execucao.traco().tokensEntrada()).isEqualTo(30 + 60);
        assertThat(coletor.metricas()).isNotEmpty();
    }

    @Test
    void erroDoProvedorFicaMarcadoNoSpan() {
        assertThatThrownBy(() -> service.executar("openai", "", new Pedido("Oi", false, false)))
                .isInstanceOf(RuntimeException.class);

        assertThat(coletor.traces(5)).hasSize(1);
        assertThat(coletor.traces(5).getFirst().comErro()).isTrue();
    }

    @Test
    void perguntaEmBrancoEhRecusada() {
        assertThatThrownBy(() -> new Pedido(" ", false, false)).hasMessageContaining("Escreva a pergunta");
    }

    @Test
    void coletorGuardaNoMaximoACapacidadeELimpa() {
        ObservationRegistry registro = ObservationRegistry.create();
        ColetorObservacoes pequeno = new ColetorObservacoes();
        registro.observationConfig().observationHandler(pequeno);
        for (int i = 0; i < ColetorObservacoes.CAPACIDADE + 50; i++) {
            io.micrometer.observation.Observation.createNotStarted("lab.teste", registro).observe(() -> { });
        }
        assertThat(pequeno.total()).isEqualTo(ColetorObservacoes.CAPACIDADE);
        pequeno.limpar();
        assertThat(pequeno.total()).isZero();
    }

    @Test
    void classificaOsTiposPeloNome() {
        assertThat(ColetorObservacoes.tipoDe("spring.ai.tool")).isEqualTo(Tipo.TOOL);
        assertThat(ColetorObservacoes.tipoDe("spring.ai.advisor")).isEqualTo(Tipo.ADVISOR);
        assertThat(ColetorObservacoes.tipoDe("spring.ai.chat.client")).isEqualTo(Tipo.CHAT_CLIENT);
        assertThat(ColetorObservacoes.tipoDe("gen_ai.client.operation")).isEqualTo(Tipo.MODELO);
        assertThat(ColetorObservacoes.tipoDe("lab.pergunta")).isEqualTo(Tipo.PERGUNTA);
    }

    private static String chamada(String id, String nome, String argumentosJson) {
        return """
                {"id":"c1","object":"chat.completion","created":1,"model":"gpt-falso",
                 "choices":[{"index":0,"message":{"role":"assistant","content":null,"refusal":null,
                    "tool_calls":[{"id":"%s","type":"function","function":{"name":"%s","arguments":"%s"}}]},
                  "logprobs":null,"finish_reason":"tool_calls"}],
                 "usage":{"prompt_tokens":30,"completion_tokens":10,"total_tokens":40}}"""
                .formatted(id, nome, argumentosJson.replace("\\", "\\\\").replace("\"", "\\\""));
    }

    private static String texto(String conteudo) {
        return """
                {"id":"c2","object":"chat.completion","created":2,"model":"gpt-falso",
                 "choices":[{"index":0,"message":{"role":"assistant","content":"%s","refusal":null},
                             "logprobs":null,"finish_reason":"stop"}],
                 "usage":{"prompt_tokens":60,"completion_tokens":8,"total_tokens":68}}""".formatted(conteudo);
    }
}
