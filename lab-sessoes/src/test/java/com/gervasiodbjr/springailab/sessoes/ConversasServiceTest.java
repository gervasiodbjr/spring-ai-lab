package com.gervasiodbjr.springailab.sessoes;

import com.gervasiodbjr.springailab.provedores.LabAiProperties;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.provedores.TipoProvedor;
import com.gervasiodbjr.springailab.sessoes.ConversasService.Compactacao;
import com.gervasiodbjr.springailab.sessoes.ConversasService.Envio;
import com.gervasiodbjr.springailab.sessoes.ConversasService.Evento;
import com.gervasiodbjr.springailab.sessoes.ConversasService.Pedido;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.session.SessionService;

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

/**
 * A Session API de ponta a ponta contra um H2 em memória e um servidor falso da OpenAI. O servidor responde na ordem
 * da fila e guarda cada corpo recebido, então o teste confere o que o modelo <i>recebeu</i> a cada rodada.
 */
class ConversasServiceTest {

    private HttpServer servidor;
    private final List<String> requisicoes = new ArrayList<>();
    private final Deque<String> respostas = new ArrayDeque<>();
    private String url;
    private SessionService sessoes;
    private ProvedoresIA provedores;
    private ConversasService service;

    @BeforeEach
    void subir() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/chat/completions", troca -> {
            requisicoes.add(new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] corpo = respostas.poll().getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(200, corpo.length);
            troca.getResponseBody().write(corpo);
            troca.close();
        });
        servidor.start();

        Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
        mapa.put("openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null,
                "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1", "k", List.of("gpt-falso"), null, null, null));
        provedores = ProvedoresIA.criar(new LabAiProperties("openai", mapa));
        url = "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        sessoes = SessoesConfiguration.criarServico(url);
        service = new ConversasService(provedores, sessoes);
    }

    @AfterEach
    void derrubar() {
        servidor.stop(0);
    }

    private Pedido pedido(String sessao, String pergunta) {
        return new Pedido(sessao, pergunta, Compactacao.NENHUMA, 20, 10, false);
    }

    @Test
    void primeiraPerguntaCriaASessaoEGravaOsDoisEventos() {
        respostas.add(texto("Olá, Ana."));

        Envio envio = service.enviar("openai", "", pedido("", "Meu nome é Ana."));

        assertThat(envio.sessaoNova()).isTrue();
        assertThat(envio.resposta().texto()).isEqualTo("Olá, Ana.");
        assertThat(envio.eventosNoLog()).isEqualTo(2);
        assertThat(envio.eventosAtivos()).isEqualTo(2);
        List<Evento> eventos = service.eventos(envio.sessaoId());
        assertThat(eventos).extracting(Evento::papel).containsExactly("usuário", "assistente");
        assertThat(eventos).extracting(Evento::texto).containsExactly("Meu nome é Ana.", "Olá, Ana.");
        assertThat(service.listar()).hasSize(1);
        assertThat(service.listar().getFirst().titulo()).isEqualTo("Meu nome é Ana.");
        // O system prompt vai em toda requisição e não entra no log.
        assertThat(eventos).extracting(Evento::papel).doesNotContain("sistema");
    }

    @Test
    void asegundaPerguntaLevaOHistoricoDaSessao() {
        respostas.add(texto("Olá, Ana."));
        respostas.add(texto("Seu nome é Ana."));
        String id = service.enviar("openai", "", pedido("", "Meu nome é Ana.")).sessaoId();

        Envio segundo = service.enviar("openai", "", pedido(id, "Qual é o meu nome?"));

        assertThat(segundo.sessaoNova()).isFalse();
        assertThat(segundo.rodadas()).hasSize(1);
        assertThat(segundo.rodadas().getFirst().prompt()).extracting(m -> m.papel())
                .containsExactly("sistema", "usuário", "assistente", "usuário");
        assertThat(requisicoes.get(1)).contains("Meu nome é Ana.", "Olá, Ana.", "Qual é o meu nome?");
        assertThat(segundo.eventosNoLog()).isEqualTo(4);
    }

    @Test
    void sessoesSaoIsoladas() {
        respostas.add(texto("Oi."));
        respostas.add(texto("Não sei."));
        service.enviar("openai", "", pedido("", "Meu segredo é BDR."));

        Envio outra = service.enviar("openai", "", pedido("", "Qual é o segredo?"));

        assertThat(requisicoes.get(1)).doesNotContain("BDR");
        assertThat(outra.eventosNoLog()).isEqualTo(2);
        assertThat(service.listar()).hasSize(2);
    }

    @Test
    void asSessoesSobrevivemAUmNovoSessionService() {
        respostas.add(texto("Olá."));
        String id = service.enviar("openai", "", pedido("", "Oi")).sessaoId();

        // Outro SessionService sobre o mesmo banco: é o que acontece quando o app reinicia.
        ConversasService reaberto = new ConversasService(provedores, SessoesConfiguration.criarServico(url));

        assertThat(reaberto.listar()).extracting(ConversasService.Resumo::id).containsExactly(id);
        assertThat(reaberto.eventos(id)).hasSize(2);
    }

    @Test
    void sessaoInexistenteEhRecusada() {
        assertThatThrownBy(() -> service.enviar("openai", "", pedido("nao-existe", "Oi")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Sessão não encontrada");
    }

    @Test
    void janelaTiraOsTurnosAntigosDaVisaoMasOLogGuardaTudo() {
        for (String r : List.of("Ok 1.", "Ok 2.", "Ok 3.", "Ok 4.")) {
            respostas.add(texto(r));
        }
        Pedido p1 = new Pedido("", "Pergunta 1 sobre BDR", Compactacao.JANELA, 2, 1, false);
        String id = service.enviar("openai", "", p1).sessaoId();
        service.enviar("openai", "", new Pedido(id, "Pergunta 2", Compactacao.JANELA, 2, 1, false));

        // 3º turno: a visão passa de 2 turnos e a compaction mantém só o último.
        Envio terceiro = service.enviar("openai", "", new Pedido(id, "Pergunta 3", Compactacao.JANELA, 2, 1, false));

        assertThat(terceiro.compactacao()).isNotNull();
        assertThat(terceiro.compactacao().estrategia()).isEqualTo("window");
        assertThat(terceiro.compactacao().eventosCobertos()).isEqualTo(4);
        assertThat(terceiro.eventosAtivos()).isEqualTo(2);
        // O log só cresce: 6 mensagens + 1 fronteira.
        assertThat(terceiro.eventosNoLog()).isEqualTo(7);
        List<Evento> eventos = service.eventos(id);
        assertThat(eventos).filteredOn(e -> e.tipo().equals("COMPACTION")).hasSize(1);
        assertThat(eventos).filteredOn(Evento::ativo).extracting(Evento::texto).containsExactly("Pergunta 3", "Ok 3.");

        // O próximo prompt já não leva a pergunta 1.
        service.enviar("openai", "", new Pedido(id, "Pergunta 4", Compactacao.JANELA, 2, 1, false));
        assertThat(requisicoes.get(3)).doesNotContain("Pergunta 1").contains("Pergunta 3", "Pergunta 4");
        // Mas a busca no log inteiro ainda acha.
        assertThat(service.buscar(id, "BDR", false)).extracting(ConversasService.Achado::texto)
                .containsExactly("Pergunta 1 sobre BDR");
    }

    @Test
    void resumoSubstituiOsTurnosAntigosPorUmaMensagemDoModelo() {
        respostas.add(texto("Ok 1."));
        respostas.add(texto("Ok 2."));
        respostas.add(texto("Ok 3."));
        respostas.add(texto("O cliente Ana quer aplicar em renda fixa."));   // a chamada do resumidor
        respostas.add(texto("Ok 4."));
        Pedido base = new Pedido("", "Sou a Ana e quero aplicar em renda fixa", Compactacao.RESUMO, 2, 1, false);
        String id = service.enviar("openai", "", base).sessaoId();
        service.enviar("openai", "", new Pedido(id, "Pergunta 2", Compactacao.RESUMO, 2, 1, false));

        Envio terceiro = service.enviar("openai", "", new Pedido(id, "Pergunta 3", Compactacao.RESUMO, 2, 1, false));

        assertThat(terceiro.resumos()).hasSize(1);
        assertThat(terceiro.resumos().getFirst().prompt().toString()).contains("Sou a Ana", "Pergunta 2");
        assertThat(terceiro.compactacao().resumo()).anyMatch(t -> t.contains("O cliente Ana quer aplicar"));
        // O resumo entra como mensagem sintética na visão ativa.
        assertThat(service.eventos(id)).filteredOn(Evento::sintetico).isNotEmpty();

        service.enviar("openai", "", new Pedido(id, "Pergunta 4", Compactacao.RESUMO, 2, 1, false));
        assertThat(requisicoes.get(4)).contains("O cliente Ana quer aplicar").doesNotContain("Sou a Ana");
    }

    @Test
    void gatilhoNaoAtingidoNaoCompactaEAvisa() {
        respostas.add(texto("Ok."));

        Envio envio = service.enviar("openai", "", new Pedido("", "Oi", Compactacao.JANELA, 5, 1, false));

        assertThat(envio.compactacao()).isNull();
        assertThat(envio.avisos()).anyMatch(a -> a.contains("não rodou"));
        assertThat(envio.eventosNoLog()).isEqualTo(2);
    }

    @Test
    void compactarNaHoraIgnoraOGatilho() {
        respostas.add(texto("Ok 1."));
        respostas.add(texto("Ok 2."));
        String id = service.enviar("openai", "", pedido("", "Pergunta 1")).sessaoId();
        service.enviar("openai", "", pedido(id, "Pergunta 2"));

        var resultado = service.compactar("openai", "", id, Compactacao.JANELA, 1);

        assertThat(resultado.alterou()).isTrue();
        assertThat(resultado.info().eventosCobertos()).isEqualTo(2);
        assertThat(resultado.preservados()).isEqualTo(2);
        assertThat(service.listar().getFirst().eventosAtivos()).isEqualTo(2);
        assertThat(service.listar().getFirst().compactacoes()).isEqualTo(1);
    }

    @Test
    void compactarUmaSessaoQueCabeNaJanelaNaoMudaNada() {
        respostas.add(texto("Ok."));
        String id = service.enviar("openai", "", pedido("", "Pergunta 1")).sessaoId();

        var resultado = service.compactar("openai", "", id, Compactacao.JANELA, 5);

        assertThat(resultado.alterou()).isFalse();
        assertThat(service.eventos(id)).hasSize(2);
    }

    @Test
    void recallDeixaOModeloAcharOQueSaiuDaVisao() {
        respostas.add(texto("Ok 1."));
        respostas.add(texto("Ok 2."));
        respostas.add(texto("Ok 3."));
        // 4ª chamada: o modelo não vê mais a pergunta 1, então pede a busca; depois responde com o resultado.
        respostas.add(chamadaDeBusca("call_1", "{\"query\":\"BDR\"}"));
        respostas.add(texto("Você falou de BDR no começo."));
        Pedido p1 = new Pedido("", "Quero comprar BDR de empresas americanas", Compactacao.JANELA, 2, 1, true);
        String id = service.enviar("openai", "", p1).sessaoId();
        service.enviar("openai", "", new Pedido(id, "Pergunta 2", Compactacao.JANELA, 2, 1, true));
        service.enviar("openai", "", new Pedido(id, "Pergunta 3", Compactacao.JANELA, 2, 1, true));

        Envio quarto = service.enviar("openai", "", new Pedido(id, "O que eu pedi no começo?", Compactacao.JANELA, 2, 1, true));

        assertThat(quarto.resposta().texto()).isEqualTo("Você falou de BDR no começo.");
        assertThat(quarto.recall()).hasSize(1);
        assertThat(quarto.recall().getFirst().nome()).isEqualTo("conversation_search");
        assertThat(quarto.recall().getFirst().ok()).isTrue();
        assertThat(quarto.recall().getFirst().resultado()).contains("Quero comprar BDR de empresas americanas");
        // O id da sessão chegou à ferramenta pelo tool context (sessionIdInToolContext): sem ele, a busca falharia.
        assertThat(quarto.rodadas()).hasSize(2);
        assertThat(requisicoes.get(3)).contains("conversation_search");
        assertThat(requisicoes.get(4)).contains("\"role\":\"tool\"", "Quero comprar BDR");
    }

    @Test
    void semRecallAFerramentaNemEhOferecida() {
        respostas.add(texto("Ok."));

        service.enviar("openai", "", pedido("", "Oi"));

        assertThat(requisicoes.getFirst()).doesNotContain("conversation_search", "\"tools\"");
    }

    @Test
    void buscarComTodosExigeTodasAsPalavras() {
        respostas.add(texto("Anotado."));
        String id = service.enviar("openai", "", pedido("", "Prefiro renda fixa e liquidez diária")).sessaoId();

        assertThat(service.buscar(id, "renda, liquidez", true)).hasSize(1);
        assertThat(service.buscar(id, "renda, cripto", true)).isEmpty();
        assertThat(service.buscar(id, "renda, cripto", false)).hasSize(1);
        assertThat(service.buscar(id, "  ", false)).isEmpty();
    }

    @Test
    void excluirRemoveASessaoEOsEventos() {
        respostas.add(texto("Ok."));
        String id = service.enviar("openai", "", pedido("", "Oi")).sessaoId();

        service.excluir(id);

        assertThat(service.listar()).isEmpty();
        assertThat(service.resumo(id)).isNull();
        assertThat(sessoes.getEvents(id)).isEmpty();
    }

    // ---- JSON da OpenAI ----

    private static String chamadaDeBusca(String id, String argumentosJson) {
        return """
                {"id":"c1","object":"chat.completion","created":1,"model":"gpt-falso",
                 "choices":[{"index":0,"message":{"role":"assistant","content":null,"refusal":null,
                    "tool_calls":[{"id":"%s","type":"function","function":{"name":"conversation_search","arguments":"%s"}}]},
                  "logprobs":null,"finish_reason":"tool_calls"}],
                 "usage":{"prompt_tokens":30,"completion_tokens":10,"total_tokens":40}}"""
                .formatted(id, argumentosJson.replace("\\", "\\\\").replace("\"", "\\\""));
    }

    private static String texto(String conteudo) {
        return """
                {"id":"c2","object":"chat.completion","created":2,"model":"gpt-falso",
                 "choices":[{"index":0,"message":{"role":"assistant","content":"%s","refusal":null},
                             "logprobs":null,"finish_reason":"stop"}],
                 "usage":{"prompt_tokens":60,"completion_tokens":8,"total_tokens":68}}""".formatted(conteudo);
    }
}
