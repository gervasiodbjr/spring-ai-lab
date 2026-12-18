package com.gervasiodbjr.springailab.agente;

import com.gervasiodbjr.springailab.agente.AgenteService.Pedido;
import com.gervasiodbjr.springailab.agente.AgenteService.Resultado;
import com.gervasiodbjr.springailab.ferramentas.AprovacaoService.Decisao;
import com.gervasiodbjr.springailab.ferramentas.LivroDeOrdens;
import com.gervasiodbjr.springailab.mcp.LabMcpProperties;
import com.gervasiodbjr.springailab.mcp.McpClienteService;
import com.gervasiodbjr.springailab.provedores.LabAiProperties;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.provedores.TipoProvedor;
import com.gervasiodbjr.springailab.rag.RagService;
import com.gervasiodbjr.springailab.sessoes.ConversasService;
import com.gervasiodbjr.springailab.sessoes.SessoesConfiguration;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.session.SessionService;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** O agente de ponta a ponta contra um servidor falso da OpenAI, com a Session API num H2 em memória. */
class AgenteServiceTest {

    private static final String ORDEM = "{\"codigoCliente\":\"C001\",\"fundo\":\"Lab Renda Fixa DI FIF\",\"tipo\":\"APLICACAO\",\"valor\":10000}";

    private HttpServer servidor;
    private final List<String> requisicoes = new ArrayList<>();
    private final Deque<String> respostas = new ArrayDeque<>();
    private LivroDeOrdens livro;
    private SessionService sessoes;
    private AgenteService agente;

    @BeforeEach
    void subir() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/chat/completions", troca -> {
            requisicoes.add(new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            responder(troca, 200, respostas.poll());
        });
        servidor.createContext("/v1/embeddings", troca -> {
            troca.getRequestBody().readAllBytes();
            responder(troca, 500, "{\"error\":{\"message\":\"embeddings fora do ar\"}}");
        });
        servidor.start();

        String url = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1";
        Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
        mapa.put("openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, url, "k",
                List.of("gpt-falso"), null, null, null, null, List.of("emb-falso")));
        ProvedoresIA provedores = ProvedoresIA.criar(new LabAiProperties("openai", mapa));
        sessoes = SessoesConfiguration.criarServico("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        livro = new LivroDeOrdens();
        agente = new AgenteService(provedores, new RagService(provedores), sessoes, new ConversasService(provedores, sessoes),
                new McpClienteService(new LabMcpProperties(Map.of()), provedores, new MockEnvironment()), livro);
    }

    @AfterEach
    void derrubar() {
        servidor.stop(0);
    }

    private Pedido pedido(String sessao, String mensagem) {
        return new Pedido(sessao, mensagem, "", "", false);
    }

    @Test
    void turnoSimplesGravaPerguntaERespostaNaSessao() {
        respostas.add(texto("Olá! Como posso ajudar?"));

        Resultado r = agente.enviar("openai", "", pedido("", "Oi"));

        assertThat(r.pausado()).isFalse();
        assertThat(r.sessaoNova()).isTrue();
        assertThat(r.resposta().texto()).isEqualTo("Olá! Como posso ajudar?");
        List<Message> mensagens = sessoes.getActiveMessages(r.sessaoId());
        assertThat(mensagens).extracting(Message::getText).containsExactly("Oi", "Olá! Como posso ajudar?");
        assertThat(r.passos()).extracting(p -> p.tipo()).contains("sessao", "pergunta", "resposta");
    }

    @Test
    void oSegundoTurnoLevaOHistoricoDaSessao() {
        respostas.add(texto("Prazer, Ana."));
        respostas.add(texto("Seu nome é Ana."));
        Resultado primeiro = agente.enviar("openai", "", pedido("", "Meu nome é Ana"));

        Resultado segundo = agente.enviar("openai", "", pedido(primeiro.sessaoId(), "Qual é o meu nome?"));

        assertThat(segundo.sessaoNova()).isFalse();
        assertThat(requisicoes.getLast()).contains("Meu nome é Ana", "Prazer, Ana.", "Qual é o meu nome?");
        assertThat(sessoes.getActiveMessages(primeiro.sessaoId())).hasSize(4);
    }

    @Test
    void consultaRodaSemPausaComoToolLocalQuandoOMcpEstaDesligado() {
        respostas.add(chamada("call_1", "posicaoCliente", "{\"codigoCliente\":\"C001\"}"));
        respostas.add(texto("Segue a posição."));

        Resultado r = agente.enviar("openai", "", pedido("", "Qual a posição do C001?"));

        assertThat(r.pausado()).isFalse();
        assertThat(r.executadas()).extracting(c -> c.nome()).containsExactly("posicaoCliente");
        assertThat(r.passos()).anyMatch(p -> p.titulo().contains("posicaoCliente") && p.titulo().contains("tool local"));
    }

    @Test
    void mcpIndisponivelCaiParaToolLocalComAviso() {
        respostas.add(texto("Certo."));

        Resultado r = agente.enviar("openai", "", new Pedido("", "Oi", "", "", true));

        assertThat(r.avisos()).anyMatch(a -> a.contains("MCP indisponível") && a.contains("tools locais"));
        assertThat(r.resposta().texto()).isEqualTo("Certo.");
    }

    @Test
    void emitirOrdemPausaENadaEhGravadoAteADecisao() {
        respostas.add(chamada("call_1", "emitirOrdem", ORDEM));

        Resultado pausa = agente.enviar("openai", "", pedido("", "Aplique 10 mil do C001 no DI"));

        assertThat(pausa.pausado()).isTrue();
        assertThat(pausa.chamadas()).hasSize(1);
        assertThat(pausa.chamadas().getFirst().nome()).isEqualTo("emitirOrdem");
        assertThat(pausa.chamadas().getFirst().exigeConfirmacao()).isTrue();
        assertThat(livro.todas()).isEmpty();
        assertThat(sessoes.getActiveMessages(pausa.sessaoId())).isEmpty();
    }

    @Test
    void aprovarExecutaAOrdemEFechaOTurnoNaSessao() {
        respostas.add(chamada("call_1", "emitirOrdem", ORDEM));
        Resultado pausa = agente.enviar("openai", "", pedido("", "Aplique 10 mil do C001 no DI"));
        respostas.add(texto("Ordem emitida."));

        Resultado fim = agente.decidir(pausa.idPendencia(), Map.of("call_1", new Decisao(true, "")));

        assertThat(fim.pausado()).isFalse();
        assertThat(fim.sessaoId()).isEqualTo(pausa.sessaoId());
        assertThat(livro.todas()).hasSize(1);
        assertThat(fim.executadas()).extracting(c -> c.nome()).containsExactly("emitirOrdem");
        assertThat(sessoes.getActiveMessages(pausa.sessaoId())).extracting(Message::getText)
                .containsExactly("Aplique 10 mil do C001 no DI", "Ordem emitida.");
        assertThatThrownBy(() -> agente.decidir(pausa.idPendencia(), Map.of()))
                .hasMessageContaining("Pendência não encontrada");
    }

    @Test
    void recusarNaoExecutaENaoCriaOrdem() {
        respostas.add(chamada("call_1", "emitirOrdem", ORDEM));
        Resultado pausa = agente.enviar("openai", "", pedido("", "Aplique 10 mil do C001 no DI"));
        respostas.add(texto("Tudo bem, não emiti."));

        Resultado fim = agente.decidir(pausa.idPendencia(), Map.of("call_1", new Decisao(false, "Valor errado")));

        assertThat(livro.todas()).isEmpty();
        assertThat(fim.resposta().texto()).isEqualTo("Tudo bem, não emiti.");
        assertThat(requisicoes.getLast()).contains("Valor errado");
        assertThat(fim.passos()).anyMatch(p -> p.tipo().equals("recusada"));
    }

    @Test
    void ragForaDoArNaoImpedeOAtendimento() {
        respostas.add(texto("Não sei dizer."));

        Resultado r = agente.enviar("openai", "", new Pedido("", "Qual a taxa do DI?", "openai", "", false));

        assertThat(r.avisos()).anyMatch(a -> a.contains("RAG indisponível"));
        assertThat(r.resposta().texto()).isEqualTo("Não sei dizer.");
    }

    @Test
    void entradasInvalidasSaoRecusadas() {
        assertThatThrownBy(() -> pedido("", " ")).hasMessageContaining("Escreva a mensagem");
        assertThatThrownBy(() -> agente.enviar("openai", "", pedido("nao-existe", "Oi")))
                .hasMessageContaining("Sessão não encontrada");
    }

    private static void responder(com.sun.net.httpserver.HttpExchange troca, int status, String corpo) throws IOException {
        byte[] bytes = (corpo == null ? "{\"error\":{\"message\":\"sem resposta\"}}" : corpo).getBytes(StandardCharsets.UTF_8);
        troca.getResponseHeaders().add("Content-Type", "application/json");
        troca.sendResponseHeaders(corpo == null ? 500 : status, bytes.length);
        troca.getResponseBody().write(bytes);
        troca.close();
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
