package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.chat.TrocaProvedorService.OpcoesPortaveis;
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
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Portable Model API sem gastar créditos: um servidor HTTP local imita as APIs da OpenAI, do Ollama e da
 * Anthropic e guarda o JSON que cada ChatModel enviou. O teste confere que as mesmas ChatOptions portáveis
 * viram o campo certo em cada API e que o modelo configurado no provedor não se perde.
 */
class TrocaProvedorServiceTest {

    private HttpServer servidor;
    private final Map<String, String> recebido = new ConcurrentHashMap<>();
    private TrocaProvedorService service;

    @BeforeEach
    void subirServidorFalso() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        responder("/v1/chat/completions", """
                {"id":"c1","object":"chat.completion","created":1,"model":"gpt-falso",
                 "choices":[{"index":0,"message":{"role":"assistant","content":"ok openai","refusal":null},
                             "logprobs":null,"finish_reason":"stop"}],
                 "usage":{"prompt_tokens":11,"completion_tokens":2,"total_tokens":13}}""");
        responder("/api/chat", """
                {"model":"llama-falso","created_at":"2026-12-16T00:00:00Z",
                 "message":{"role":"assistant","content":"ok ollama"},
                 "done":true,"done_reason":"stop","prompt_eval_count":12,"eval_count":3}""");
        responder("/v1/messages", """
                {"id":"msg_1","type":"message","role":"assistant","model":"claude-falso",
                 "content":[{"type":"text","text":"ok anthropic","citations":null}],
                 "stop_reason":"end_turn","stop_sequence":null,
                 "usage":{"input_tokens":13,"output_tokens":4,"cache_creation_input_tokens":null,
                          "cache_read_input_tokens":null,"server_tool_use":null,"service_tier":null}}""");
        servidor.start();

        String url = "http://127.0.0.1:" + servidor.getAddress().getPort();
        Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
        mapa.put("ollama", new LabAiProperties.Provedor(TipoProvedor.OLLAMA, null, null, url, null,
                List.of("llama-falso"), null, null, null));
        mapa.put("openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, url + "/v1", "k",
                List.of("gpt-falso"), null, null, null));
        mapa.put("anthropic", new LabAiProperties.Provedor(TipoProvedor.ANTHROPIC, null, null, url, "k",
                List.of("claude-falso"), null, null, null));
        // Mesma API da OpenAI, mas como os modelos de raciocínio: exige max_completion_tokens.
        mapa.put("openai-raciocinio", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, url + "/v1", "k",
                List.of("gpt-raciocinio"), true, false, null));
        service = new TrocaProvedorService(ProvedoresIA.criar(new LabAiProperties("ollama", mapa)));
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    @Test
    void mesmasOpcoesPortaveisViramOCampoDeCadaApi() {
        OpcoesPortaveis opcoes = new OpcoesPortaveis(0.3, 77);

        RespostaChat openai = service.perguntar("openai", null, "Seja breve.", "Oi?", opcoes);
        RespostaChat ollama = service.perguntar("ollama", null, "Seja breve.", "Oi?", opcoes);
        RespostaChat anthropic = service.perguntar("anthropic", null, "Seja breve.", "Oi?", opcoes);

        assertThat(openai.texto()).isEqualTo("ok openai");
        assertThat(openai.tokensPrompt()).isEqualTo(11);
        assertThat(ollama.texto()).isEqualTo("ok ollama");
        assertThat(ollama.tokensResposta()).isEqualTo(3);
        assertThat(anthropic.texto()).isEqualTo("ok anthropic");
        assertThat(anthropic.tokensPrompt()).isEqualTo(13);

        String corpoOpenAi = recebido.get("/v1/chat/completions");
        assertThat(corpoOpenAi).containsPattern("\"model\"\\s*:\\s*\"gpt-falso\"")
                .containsPattern("\"temperature\"\\s*:\\s*0\\.3")
                .containsPattern("\"max(_completion)?_tokens\"\\s*:\\s*77")
                .contains("Seja breve.");

        String corpoOllama = recebido.get("/api/chat");
        assertThat(corpoOllama).containsPattern("\"model\"\\s*:\\s*\"llama-falso\"")
                .containsPattern("\"temperature\"\\s*:\\s*0\\.3")
                .containsPattern("\"num_predict\"\\s*:\\s*77");

        // Limite da portabilidade: a API da Anthropic (versão 2026-10-21) não aceita mais temperature,
        // top_p nem top_k. O AnthropicChatModel descarta essas opções e só registra um WARN.
        String corpoAnthropic = recebido.get("/v1/messages");
        assertThat(corpoAnthropic).containsPattern("\"model\"\\s*:\\s*\"claude-falso\"")
                .containsPattern("\"max_tokens\"\\s*:\\s*77")
                .contains("Seja breve.")
                .doesNotContain("\"temperature\"");
    }

    @Test
    void semOpcoesOProvedorUsaOsPadroesDele() {
        service.perguntar("openai", "gpt-outro", "", "Oi?", new OpcoesPortaveis(null, null));

        String corpo = recebido.get("/v1/chat/completions");
        assertThat(corpo).containsPattern("\"model\"\\s*:\\s*\"gpt-outro\"").doesNotContain("\"temperature\"");
    }

    @Test
    void comMaxCompletionTokensOLimiteVaiNoCampoQueOsModelosDeRaciocinioExigem() {
        service.perguntar("openai-raciocinio", null, "", "Oi?", new OpcoesPortaveis(0.2, 99));

        String corpo = recebido.get("/v1/chat/completions");
        assertThat(corpo).containsPattern("\"model\"\\s*:\\s*\"gpt-raciocinio\"")
                .containsPattern("\"max_completion_tokens\"\\s*:\\s*99")
                .doesNotContain("\"max_tokens\"")
                .doesNotContain("\"temperature\"");   // aceita-temperatura: false
    }

    private void responder(String caminho, String json) {
        servidor.createContext(caminho, troca -> {
            recebido.put(caminho, new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] corpo = json.getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(200, corpo.length);
            troca.getResponseBody().write(corpo);
            troca.close();
        });
    }
}
