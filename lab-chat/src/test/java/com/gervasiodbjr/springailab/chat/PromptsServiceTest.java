package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.chat.ExemplosPrompt.Exemplo;
import com.gervasiodbjr.springailab.chat.ExemplosPrompt.Variavel;
import com.gervasiodbjr.springailab.chat.PromptsService.Delimitador;
import com.gervasiodbjr.springailab.chat.PromptsService.MensagemRenderizada;
import com.gervasiodbjr.springailab.chat.PromptsService.Pedido;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Templates renderizados com PromptTemplate e enviados pelo ChatClient a um servidor falso da OpenAI. */
class PromptsServiceTest {

    private HttpServer servidor;
    private final AtomicReference<String> recebido = new AtomicReference<>();
    private PromptsService service;

    @BeforeEach
    void subirServidorFalso() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/chat/completions", troca -> {
            recebido.set(new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] corpo = """
                    {"id":"c1","object":"chat.completion","created":1,"model":"gpt-falso",
                     "choices":[{"index":0,"message":{"role":"assistant","content":"ok","refusal":null},
                                 "logprobs":null,"finish_reason":"stop"}],
                     "usage":{"prompt_tokens":20,"completion_tokens":1,"total_tokens":21}}"""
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
        service = new PromptsService(ProvedoresIA.criar(new LabAiProperties("openai", mapa)));
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    @Test
    void renderizaSystemEUserComAsVariaveis() {
        List<MensagemRenderizada> mensagens = service.renderizar(pedido(exemplo("resumo-fundo"), null, false))
                .mensagens();

        assertThat(mensagens).extracting(MensagemRenderizada::papel).containsExactly("SYSTEM", "USER");
        assertThat(mensagens.get(0).texto()).contains("assistente da Lab DTVM", "perfil Conservador")
                .doesNotContain("{");
        assertThat(mensagens.get(1).texto()).contains("até 3 frases", "Lab Renda Fixa DI FIF", "Ana Ribeiro");
    }

    @Test
    void variavelSemValorFalhaComValidationModeThrow() {
        Exemplo exemplo = exemplo("resumo-fundo");
        Map<String, Object> semCliente = valores(exemplo);
        semCliente.remove("cliente");

        assertThatThrownBy(() -> service.renderizar(
                new Pedido(exemplo.system(), exemplo.user(), semCliente, Delimitador.CHAVES, false)))
                .hasMessageContaining("cliente");
    }

    @Test
    void jsonNoTemplateExigeOutroDelimitador() {
        Exemplo exemplo = exemplo("delimitadores");

        String user = service.renderizar(pedido(exemplo, Delimitador.ANGULARES, false)).mensagens().get(1).texto();
        assertThat(user).contains("{\"categoria\":", "Mensagem de Bruno Tavares:");

        assertThatThrownBy(() -> service.renderizar(pedido(exemplo, Delimitador.CHAVES, false)))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void chatClientEnviaOsTemplatesRenderizadosComPapeisSeparados() {
        PromptsService.Execucao execucao = service.executar("openai", null,
                pedido(exemplo("resumo-fundo"), null, false));

        assertThat(execucao.resposta().texto()).isEqualTo("ok");
        assertThat(recebido.get())
                .containsPattern("\"role\"\\s*:\\s*\"system\"")
                .contains("assistente da Lab DTVM", "Lab Renda Fixa DI FIF")
                .doesNotContain("{empresa}", "{fundo}")
                .containsPattern("\"max_tokens\"\\s*:\\s*1024");
    }

    @Test
    void tudoNoUserNaoEnviaMensagemDeSistema() {
        PromptsService.Execucao execucao = service.executar("openai", null,
                pedido(exemplo("delimitadores"), null, true));

        assertThat(execucao.renderizacao().mensagens()).extracting(MensagemRenderizada::papel).containsExactly("USER");
        assertThat(recebido.get())
                .doesNotContainPattern("\"role\"\\s*:\\s*\"system\"")
                .contains("Você classifica mensagens", "Bruno Tavares")
                .doesNotContain("<cliente>");
    }

    private static Pedido pedido(Exemplo exemplo, Delimitador delimitador, boolean tudoNoUser) {
        return new Pedido(exemplo.system(), exemplo.user(), valores(exemplo),
                delimitador == null ? exemplo.delimitador() : delimitador, tudoNoUser);
    }

    private static Map<String, Object> valores(Exemplo exemplo) {
        Map<String, Object> valores = new LinkedHashMap<>();
        for (Variavel v : exemplo.variaveis()) valores.put(v.nome(), v.valor());
        return valores;
    }

    private static Exemplo exemplo(String id) {
        return ExemplosPrompt.todos().stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow();
    }
}
