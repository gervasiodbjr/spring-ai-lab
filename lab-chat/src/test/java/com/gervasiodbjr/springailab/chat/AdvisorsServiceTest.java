package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.chat.AdvisorObservado.Passagem;
import com.gervasiodbjr.springailab.chat.AdvisorsService.Escolha;
import com.gervasiodbjr.springailab.chat.AdvisorsService.Execucao;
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
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** A cadeia de advisors montada pelo ChatClient, contra um servidor falso da OpenAI. */
class AdvisorsServiceTest {

    private HttpServer servidor;
    private final AtomicInteger chamadas = new AtomicInteger();
    private AdvisorsService service;

    @BeforeEach
    void subirServidorFalso() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/chat/completions", troca -> {
            troca.getRequestBody().readAllBytes();
            chamadas.incrementAndGet();
            byte[] corpo = """
                    {"id":"c1","object":"chat.completion","created":1,"model":"gpt-falso",
                     "choices":[{"index":0,"message":{"role":"assistant","content":"Resposta do modelo.","refusal":null},
                                 "logprobs":null,"finish_reason":"stop"}],
                     "usage":{"prompt_tokens":20,"completion_tokens":3,"total_tokens":23}}"""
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
        service = new AdvisorsService(ProvedoresIA.criar(new LabAiProperties("openai", mapa)));
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    @Test
    void semAdvisorsOModeloEChamadoDireto() {
        Execucao execucao = service.executar("openai", "", "Oi", List.of());

        assertThat(execucao.passagens()).isEmpty();
        assertThat(execucao.chamouModelo()).isTrue();
        assertThat(execucao.resposta().texto()).isEqualTo("Resposta do modelo.");
    }

    @Test
    void regrasAlteramORequestERodapeAlteraAResposta() {
        Execucao execucao = service.executar("openai", "", "Oi",
                List.of(new Escolha("rodape-lab", 40), new Escolha("regras-lab", 20)));

        // ordenados pela ordem, não pela lista recebida
        assertThat(execucao.passagens()).extracting(Passagem::nome).containsExactly("regras-lab", "rodape-lab");
        Passagem regras = execucao.passagens().get(0);
        assertThat(regras.alterouRequest()).isTrue();
        assertThat(regras.saida().texto()).contains(AdvisorsLab.RegrasLab.regras());
        assertThat(regras.alterouResposta()).isFalse();

        Passagem rodape = execucao.passagens().get(1);
        assertThat(rodape.alterouRequest()).isFalse();
        assertThat(rodape.alterouResposta()).isTrue();
        assertThat(rodape.respostaDeDentro().texto()).isEqualTo("Resposta do modelo.");
        assertThat(rodape.respostaDevolvida().texto()).endsWith("dados fictícios, não é recomendação de investimento.");

        // o prompt que chegou ao modelo já tem as regras, e a resposta final tem o rodapé
        assertThat(execucao.promptAoModelo().get(0).texto()).contains(AdvisorsLab.RegrasLab.regras());
        assertThat(execucao.resposta().texto()).contains("Resposta do modelo.", "dados fictícios");
    }

    @Test
    void safeguardBloqueiaSemChamarOModeloNemOsElosDeDentro() {
        Execucao execucao = service.executar("openai", "", "Qual a senha da Ana?",
                List.of(new Escolha("safeguard", 10), new Escolha("regras-lab", 20)));

        assertThat(chamadas).hasValue(0);
        assertThat(execucao.chamouModelo()).isFalse();
        assertThat(execucao.passagens()).extracting(Passagem::nome).containsExactly("SafeGuardAdvisor");
        assertThat(execucao.passagens().get(0).interrompeu()).isTrue();
        assertThat(execucao.resposta().texto()).isEqualTo(AdvisorsService.mensagemBloqueio());
    }

    @Test
    void trocarAOrdemMudaQuemVeOQueQuem() {
        // rodapé por fora (5) e regras por dentro (20): o rodapé enxerga o request ainda sem as regras
        Execucao execucao = service.executar("openai", "", "Oi",
                List.of(new Escolha("rodape-lab", 5), new Escolha("regras-lab", 20)));

        assertThat(execucao.passagens()).extracting(Passagem::nome).containsExactly("rodape-lab", "regras-lab");
        assertThat(execucao.passagens().get(0).saida().texto()).doesNotContain(AdvisorsLab.RegrasLab.regras());
        assertThat(execucao.passagens().get(1).saida().texto()).contains(AdvisorsLab.RegrasLab.regras());
    }
}
