package com.gervasiodbjr.springailab.ferramentas;

import com.gervasiodbjr.springailab.ferramentas.AprovacaoService.Decisao;
import com.gervasiodbjr.springailab.ferramentas.AprovacaoService.Pedido;
import com.gervasiodbjr.springailab.ferramentas.AprovacaoService.Politica;
import com.gervasiodbjr.springailab.ferramentas.AprovacaoService.Resultado;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Aprovação humana de ponta a ponta contra um servidor falso da OpenAI: o teste confere que a ferramenta com
 * requiresConfirmation não roda antes da decisão, e o que o modelo recebe depois de aprovar ou recusar.
 */
class AprovacaoServiceTest {

    private static final String ORDEM = "{\"codigoCliente\":\"C001\",\"fundo\":\"Lab Renda Fixa DI FIF\",\"tipo\":\"APLICACAO\",\"valor\":10000}";

    private HttpServer servidor;
    private final List<String> requisicoes = new ArrayList<>();
    private final Deque<String> respostas = new ArrayDeque<>();
    private LivroDeOrdens livro;
    private AprovacaoService service;

    @BeforeEach
    void subirServidorFalso() throws IOException {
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

        String url = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1";
        Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
        mapa.put("openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, url, "k",
                List.of("gpt-falso"), null, null, null));
        livro = new LivroDeOrdens();
        service = new AprovacaoService(ProvedoresIA.criar(new LabAiProperties("openai", mapa)), livro);
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    @Test
    void ferramentasMarcadasExigemConfirmacaoNosMetadados() {
        assertThat(service.ferramentas()).filteredOn(AprovacaoService.Info::exigeConfirmacao)
                .extracting(AprovacaoService.Info::nome).containsExactlyInAnyOrder("emitirOrdem", "cancelarOrdem");
        assertThat(service.ferramentas()).extracting(AprovacaoService.Info::nome)
                .contains("consultarOrdem", "consultarCotacao", "posicaoCliente");
    }

    @Test
    void emitirOrdemPausaENadaExecutaAteADecisao() {
        respostas.add(pedido(chamada("call_1", "emitirOrdem", ORDEM)));

        Resultado pausa = service.iniciar("openai", "", new Pedido("Aplique 10 mil", Politica.METADATA));

        assertThat(pausa.pausado()).isTrue();
        assertThat(pausa.resposta()).isNull();
        assertThat(pausa.chamadas()).hasSize(1);
        assertThat(pausa.chamadas().getFirst().nome()).isEqualTo("emitirOrdem");
        assertThat(pausa.chamadas().getFirst().chave()).isEqualTo("call_1");
        assertThat(pausa.chamadas().getFirst().exigeConfirmacao()).isTrue();
        assertThat(pausa.chamadas().getFirst().argumentos()).contains("C001", "10000");
        assertThat(pausa.executadas()).isEmpty();
        assertThat(livro.todas()).isEmpty();
        assertThat(requisicoes).hasSize(1);
    }

    @Test
    void aprovarExecutaAFerramentaEContinuaAConversa() {
        respostas.add(pedido(chamada("call_1", "emitirOrdem", ORDEM)));
        respostas.add(texto("Ordem emitida."));
        Resultado pausa = service.iniciar("openai", "", new Pedido("Aplique 10 mil", Politica.METADATA));

        Resultado fim = service.decidir(pausa.idPendencia(), Map.of("call_1", new Decisao(true, "")));

        assertThat(fim.pausado()).isFalse();
        assertThat(fim.resposta().texto()).isEqualTo("Ordem emitida.");
        assertThat(livro.todas()).hasSize(1);
        assertThat(livro.todas().getFirst().numero()).isEqualTo("ORD-0001");
        assertThat(livro.todas().getFirst().status()).isEqualTo("REGISTRADA");
        assertThat(fim.executadas()).extracting(c -> c.nome()).containsExactly("emitirOrdem");
        // A 2ª requisição leva a conversa inteira: a chamada pausada e o resultado da ferramenta.
        assertThat(requisicoes).hasSize(2);
        assertThat(requisicoes.get(1)).contains("Aplique 10 mil", "\"tool_calls\"", "\"role\":\"tool\"", "ORD-0001");
        assertThat(fim.passos()).extracting(p -> p.tipo()).contains("pergunta", "pausa", "aprovada", "executada", "resposta");
    }

    @Test
    void recusarComMotivoVoltaAoModeloENaoExecuta() {
        respostas.add(pedido(chamada("call_1", "emitirOrdem", ORDEM)));
        respostas.add(texto("Entendi, não emiti."));
        Resultado pausa = service.iniciar("openai", "", new Pedido("Aplique 10 mil", Politica.METADATA));

        Resultado fim = service.decidir(pausa.idPendencia(), Map.of("call_1", new Decisao(false, "O gestor não autorizou.")));

        assertThat(livro.todas()).isEmpty();
        assertThat(fim.executadas()).isEmpty();
        assertThat(requisicoes.get(1)).contains("\"role\":\"tool\"", "O gestor não autorizou.");
        assertThat(fim.resposta().texto()).isEqualTo("Entendi, não emiti.");
    }

    @Test
    void recusarSemMotivoUsaAMensagemPadrao() {
        respostas.add(pedido(chamada("call_1", "emitirOrdem", ORDEM)));
        respostas.add(texto("ok"));
        Resultado pausa = service.iniciar("openai", "", new Pedido("Aplique", Politica.METADATA));

        service.decidir(pausa.idPendencia(), Map.of("call_1", new Decisao(false, "")));

        assertThat(requisicoes.get(1)).contains(mensagemPadrao());
    }

    @Test
    void ferramentaDeLeituraNaoPausa() {
        respostas.add(pedido(chamada("call_1", "posicaoCliente", "{\"codigoCliente\":\"C003\"}")));
        respostas.add(texto("Saldo ok."));

        Resultado resultado = service.iniciar("openai", "", new Pedido("Posição da C003", Politica.METADATA));

        assertThat(resultado.pausado()).isFalse();
        assertThat(resultado.executadas()).extracting(c -> c.nome()).containsExactly("posicaoCliente");
        assertThat(resultado.resposta().texto()).isEqualTo("Saldo ok.");
    }

    @Test
    void respostaComLeituraEOrdemPausaInteiraSemExecutarNada() {
        respostas.add(pedido(chamada("call_1", "posicaoCliente", "{\"codigoCliente\":\"C001\"}"),
                chamada("call_2", "emitirOrdem", ORDEM)));

        Resultado pausa = service.iniciar("openai", "", new Pedido("Veja a posição e aplique", Politica.METADATA));

        assertThat(pausa.pausado()).isTrue();
        assertThat(pausa.chamadas()).extracting(c -> c.nome()).containsExactly("posicaoCliente", "emitirOrdem");
        assertThat(pausa.chamadas()).extracting(c -> c.exigeConfirmacao()).containsExactly(false, true);
        assertThat(pausa.executadas()).isEmpty();
        assertThat(livro.todas()).isEmpty();
    }

    @Test
    void aprovarUmaERecusarOutraNaMesmaResposta() {
        respostas.add(pedido(chamada("call_1", "posicaoCliente", "{\"codigoCliente\":\"C001\"}"),
                chamada("call_2", "emitirOrdem", ORDEM)));
        respostas.add(texto("Só consultei."));
        Resultado pausa = service.iniciar("openai", "", new Pedido("Veja a posição e aplique", Politica.METADATA));

        Resultado fim = service.decidir(pausa.idPendencia(),
                Map.of("call_1", new Decisao(true, ""), "call_2", new Decisao(false, "Sem autorização.")));

        assertThat(fim.executadas()).extracting(c -> c.nome()).containsExactly("posicaoCliente");
        assertThat(livro.todas()).isEmpty();
        assertThat(requisicoes.get(1)).contains("Ana Ribeiro", "Sem autorização.");
    }

    @Test
    void politicaTodasPedeAprovacaoAteDaLeitura() {
        respostas.add(pedido(chamada("call_1", "consultarCotacao", "{\"fundo\":\"DI\"}")));

        Resultado pausa = service.iniciar("openai", "", new Pedido("Cota do DI", Politica.TODAS));

        assertThat(pausa.pausado()).isTrue();
        assertThat(pausa.chamadas().getFirst().exigeConfirmacao()).isTrue();
    }

    @Test
    void politicaNenhumaIgnoraORequiresConfirmation() {
        respostas.add(pedido(chamada("call_1", "emitirOrdem", ORDEM)));
        respostas.add(texto("Emitida sem ninguém aprovar."));

        Resultado resultado = service.iniciar("openai", "", new Pedido("Aplique 10 mil", Politica.NENHUMA));

        assertThat(resultado.pausado()).isFalse();
        assertThat(livro.todas()).hasSize(1);
        assertThat(resultado.avisos()).anyMatch(a -> a.contains("sem aprovação"));
    }

    @Test
    void pendenciaSoPodeSerDecididaUmaVez() {
        respostas.add(pedido(chamada("call_1", "emitirOrdem", ORDEM)));
        respostas.add(texto("ok"));
        Resultado pausa = service.iniciar("openai", "", new Pedido("Aplique", Politica.METADATA));
        service.decidir(pausa.idPendencia(), Map.of("call_1", new Decisao(true, "")));

        assertThatThrownBy(() -> service.decidir(pausa.idPendencia(), Map.of("call_1", new Decisao(true, ""))))
                .hasMessageContaining("Pendência não encontrada");
        assertThat(livro.todas()).hasSize(1);   // sem repetição: a ordem não saiu duas vezes
    }

    @Test
    void decisaoFaltandoEhTratadaComoRecusa() {
        respostas.add(pedido(chamada("call_1", "emitirOrdem", ORDEM)));
        respostas.add(texto("ok"));
        Resultado pausa = service.iniciar("openai", "", new Pedido("Aplique", Politica.METADATA));

        service.decidir(pausa.idPendencia(), Map.of());

        assertThat(livro.todas()).isEmpty();
    }

    @Test
    void erroDaFerramentaAprovadaVoltaAoModelo() {
        respostas.add(pedido(chamada("call_1", "emitirOrdem",
                "{\"codigoCliente\":\"C001\",\"fundo\":\"Lab Renda Fixa DI FIF\",\"tipo\":\"RESGATE\",\"valor\":99999999}")));
        respostas.add(texto("Saldo insuficiente."));
        Resultado pausa = service.iniciar("openai", "", new Pedido("Resgate tudo", Politica.METADATA));

        Resultado fim = service.decidir(pausa.idPendencia(), Map.of("call_1", new Decisao(true, "")));

        assertThat(fim.executadas().getFirst().erro()).contains("Saldo insuficiente");
        assertThat(livro.todas()).isEmpty();
        assertThat(requisicoes.get(1)).contains("Saldo insuficiente");
    }

    static String mensagemPadrao() {
        return org.springframework.ai.model.tool.ToolCallDecision.DEFAULT_DENY_MESSAGE;
    }

    private static String chamada(String id, String nome, String argumentosJson) {
        return """
                {"id":"%s","type":"function","function":{"name":"%s","arguments":"%s"}}"""
                .formatted(id, nome, argumentosJson.replace("\\", "\\\\").replace("\"", "\\\""));
    }

    private static String pedido(String... chamadas) {
        return """
                {"id":"c1","object":"chat.completion","created":1,"model":"gpt-falso",
                 "choices":[{"index":0,"message":{"role":"assistant","content":null,"refusal":null,
                    "tool_calls":[%s]},
                  "logprobs":null,"finish_reason":"tool_calls"}],
                 "usage":{"prompt_tokens":30,"completion_tokens":10,"total_tokens":40}}"""
                .formatted(String.join(",", chamadas));
    }

    private static String texto(String conteudo) {
        return """
                {"id":"c2","object":"chat.completion","created":2,"model":"gpt-falso",
                 "choices":[{"index":0,"message":{"role":"assistant","content":"%s","refusal":null},
                             "logprobs":null,"finish_reason":"stop"}],
                 "usage":{"prompt_tokens":60,"completion_tokens":8,"total_tokens":68}}""".formatted(conteudo);
    }
}
