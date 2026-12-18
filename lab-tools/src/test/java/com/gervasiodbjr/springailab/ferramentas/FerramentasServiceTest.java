package com.gervasiodbjr.springailab.ferramentas;

import com.gervasiodbjr.springailab.ferramentas.FerramentasService.Definicao;
import com.gervasiodbjr.springailab.ferramentas.FerramentasService.Execucao;
import com.gervasiodbjr.springailab.ferramentas.FerramentasService.Pedido;
import com.gervasiodbjr.springailab.ferramentas.GravadorFerramentas.ChamadaFerramenta;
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

/**
 * Tool calling de ponta a ponta contra um servidor falso da OpenAI: ele responde com o que a fila mandar
 * (um pedido de ferramenta e depois o texto final) e guarda cada corpo recebido.
 */
class FerramentasServiceTest {

    private static final Set<String> TODAS = Set.of("listarFundos", "consultarCotacao", "posicaoCliente", "minhaPosicao");

    private HttpServer servidor;
    private final List<String> requisicoes = new ArrayList<>();
    private final Deque<String> respostas = new ArrayDeque<>();
    private FerramentasService service;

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
        service = new FerramentasService(ProvedoresIA.criar(new LabAiProperties("openai", mapa)));
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    @Test
    void catalogoTrazNomeDescricaoESchemaDeCadaFerramenta() {
        List<Definicao> catalogo = service.catalogo();

        assertThat(catalogo).extracting(Definicao::nome)
                .containsExactlyInAnyOrder("listarFundos", "consultarCotacao", "posicaoCliente", "minhaPosicao");
        Definicao cotacao = catalogo.stream().filter(d -> d.nome().equals("consultarCotacao")).findFirst().orElseThrow();
        assertThat(cotacao.descricao()).contains("valor da cota");
        assertThat(cotacao.inputSchema()).contains("\"fundo\"", "CNPJ do fundo");
        // O ToolContext não é parâmetro para o modelo.
        Definicao minha = catalogo.stream().filter(d -> d.nome().equals("minhaPosicao")).findFirst().orElseThrow();
        assertThat(minha.inputSchema()).doesNotContain("contexto", "codigoCliente");
    }

    @Test
    void modeloPedeAFerramentaOSpringExecutaEManda() {
        respostas.add(pedidoDeFerramenta("consultarCotacao", "{\"fundo\":\"Lab Renda Fixa DI FIF\"}"));
        respostas.add(texto("A cota é 3,418275."));

        Execucao execucao = service.executar("openai", "", new Pedido("Qual a cota do DI?", TODAS, "C001"));

        assertThat(execucao.resposta().texto()).isEqualTo("A cota é 3,418275.");
        assertThat(execucao.chamadas()).hasSize(1);
        ChamadaFerramenta chamada = execucao.chamadas().getFirst();
        assertThat(chamada.nome()).isEqualTo("consultarCotacao");
        assertThat(chamada.argumentos()).contains("Lab Renda Fixa DI FIF");
        assertThat(chamada.resultado()).contains("3.418275", "Lab Renda Fixa DI FIF", "2026-12-16");
        assertThat(chamada.ok()).isTrue();
        assertThat(execucao.avisos()).isEmpty();

        // 1ª requisição: as 4 ferramentas com schema. 2ª: o resultado volta como mensagem de papel tool.
        assertThat(requisicoes).hasSize(2);
        assertThat(requisicoes.getFirst()).contains("\"tools\"", "\"consultarCotacao\"", "\"posicaoCliente\"",
                "\"listarFundos\"", "\"minhaPosicao\"", "Qual a cota do DI?");
        assertThat(requisicoes.get(1)).contains("\"role\":\"tool\"", "call_1", "3.418275", "tool_calls");
    }

    @Test
    void soAsFerramentasMarcadasVaoParaOModelo() {
        respostas.add(texto("ok"));

        service.executar("openai", "", new Pedido("Oi", Set.of("posicaoCliente"), ""));

        assertThat(requisicoes.getFirst()).contains("\"posicaoCliente\"")
                .doesNotContain("consultarCotacao", "listarFundos", "minhaPosicao");
    }

    @Test
    void semFerramentasARequisicaoNaoTemToolsEHaAviso() {
        respostas.add(texto("Não sei."));

        Execucao execucao = service.executar("openai", "", new Pedido("Qual a cota?", Set.of(), ""));

        assertThat(requisicoes.getFirst()).doesNotContain("\"tools\"");
        assertThat(execucao.chamadas()).isEmpty();
        assertThat(execucao.avisos()).anyMatch(a -> a.contains("Nenhuma ferramenta registrada"));
    }

    @Test
    void modeloQueIgnoraAsFerramentasGeraAviso() {
        respostas.add(texto("Chuto 2,5."));

        Execucao execucao = service.executar("openai", "", new Pedido("Qual a cota?", TODAS, ""));

        assertThat(execucao.chamadas()).isEmpty();
        assertThat(execucao.avisos()).anyMatch(a -> a.contains("não chamou nenhuma ferramenta"));
    }

    @Test
    void erroDaFerramentaViraResultadoParaOModeloENaTimeline() {
        respostas.add(pedidoDeFerramenta("posicaoCliente", "{\"codigoCliente\":\"C999\"}"));
        respostas.add(texto("Esse cliente não existe."));

        Execucao execucao = service.executar("openai", "", new Pedido("Posição da C999", TODAS, ""));

        ChamadaFerramenta chamada = execucao.chamadas().getFirst();
        assertThat(chamada.ok()).isFalse();
        assertThat(chamada.erro()).contains("Cliente não encontrado: C999", "C001");
        assertThat(chamada.resultado()).isNull();
        // A conversa seguiu: a mensagem do erro foi para o modelo, que respondeu.
        assertThat(requisicoes.get(1)).contains("\"role\":\"tool\"", "Cliente não encontrado");
        assertThat(execucao.resposta().texto()).isEqualTo("Esse cliente não existe.");
    }

    @Test
    void toolContextChegaNaFerramentaSemPassarPeloModelo() {
        respostas.add(pedidoDeFerramenta("minhaPosicao", "{}"));
        respostas.add(texto("Seu saldo é R$ 189.000,00."));

        Execucao execucao = service.executar("openai", "", new Pedido("Meu saldo?", TODAS, "C003"));

        ChamadaFerramenta chamada = execucao.chamadas().getFirst();
        assertThat(chamada.nome()).isEqualTo("minhaPosicao");
        assertThat(chamada.resultado()).contains("Carla Mendes", "saldoTotal");
        // C003 nunca aparece na requisição que o modelo vê, só o resultado volta (com o nome da cliente).
        assertThat(requisicoes.getFirst()).doesNotContain("C003");
    }

    @Test
    void semClienteLogadoMinhaPosicaoNemEhRegistrada() {
        respostas.add(texto("Não consigo ver o seu saldo."));

        Execucao execucao = service.executar("openai", "", new Pedido("Meu saldo?", TODAS, ""));

        assertThat(requisicoes.getFirst()).contains("\"posicaoCliente\"").doesNotContain("minhaPosicao");
        assertThat(execucao.avisos()).anyMatch(a -> a.contains("minhaPosicao não foi registrada"));
    }

    @Test
    void ferramentasDoLabCalculamOSaldoComOsDadosSinteticos() {
        FerramentasLab.PosicaoCliente posicao = new FerramentasLab().posicaoCliente("c002");

        // 40000 x 3.418275 = 136731.00 e 25000 x 2.104533 = 52613.325 (arredondado para 52613.32, HALF_EVEN)
        assertThat(posicao.saldoTotal()).isEqualByComparingTo("189344.32");
        assertThat(posicao.posicoes()).hasSize(2);
        assertThat(new FerramentasLab().consultarCotacao("dividendos").cnpj()).isEqualTo("33.333.333/0001-33");
        assertThatThrownBy(() -> new FerramentasLab().consultarCotacao("xpto"))
                .hasMessageContaining("Fundo não encontrado");
    }

    @Test
    void perguntaVaziaEhRecusada() {
        assertThatThrownBy(() -> new Pedido("  ", TODAS, "")).hasMessageContaining("pergunta");
    }

    private static String pedidoDeFerramenta(String nome, String argumentosJson) {
        return """
                {"id":"c1","object":"chat.completion","created":1,"model":"gpt-falso",
                 "choices":[{"index":0,"message":{"role":"assistant","content":null,"refusal":null,
                    "tool_calls":[{"id":"call_1","type":"function",
                                   "function":{"name":"%s","arguments":%s}}]},
                  "logprobs":null,"finish_reason":"tool_calls"}],
                 "usage":{"prompt_tokens":30,"completion_tokens":10,"total_tokens":40}}"""
                .formatted(nome, jsonString(argumentosJson));
    }

    private static String texto(String conteudo) {
        return """
                {"id":"c2","object":"chat.completion","created":2,"model":"gpt-falso",
                 "choices":[{"index":0,"message":{"role":"assistant","content":"%s","refusal":null},
                             "logprobs":null,"finish_reason":"stop"}],
                 "usage":{"prompt_tokens":60,"completion_tokens":8,"total_tokens":68}}""".formatted(conteudo);
    }

    /** "arguments" da OpenAI é uma string com JSON dentro. */
    private static String jsonString(String json) {
        return "\"" + json.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
