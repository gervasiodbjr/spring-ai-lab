package com.gervasiodbjr.springailab.ferramentas;

import com.gervasiodbjr.springailab.ferramentas.BuscaFerramentasService.Execucao;
import com.gervasiodbjr.springailab.ferramentas.BuscaFerramentasService.Modo;
import com.gervasiodbjr.springailab.ferramentas.BuscaFerramentasService.Pedido;
import com.gervasiodbjr.springailab.ferramentas.BuscaFerramentasService.Rodada;
import com.gervasiodbjr.springailab.ferramentas.BuscaFerramentasService.TipoIndice;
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

/** Tool Search de ponta a ponta contra um servidor falso da OpenAI com respostas em fila. */
class BuscaFerramentasServiceTest {

    private HttpServer servidor;
    private final List<String> requisicoes = new ArrayList<>();
    private final Deque<String> respostas = new ArrayDeque<>();
    private BuscaFerramentasService service;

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
        service = new BuscaFerramentasService(ProvedoresIA.criar(new LabAiProperties("openai", mapa)));
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    @Test
    void catalogoTemMaisDeCinquentaFerramentasComNomesUnicos() {
        var catalogo = service.catalogo();

        assertThat(catalogo).hasSize(3 + CatalogoFerramentas.QUANTIDADE_FICTICIAS).hasSizeGreaterThan(50);
        assertThat(catalogo).extracting(BuscaFerramentasService.Item::nome).doesNotHaveDuplicates();
        assertThat(catalogo).extracting(BuscaFerramentasService.Item::categoria).doesNotContain("—");
        assertThat(catalogo).filteredOn(BuscaFerramentasService.Item::real).hasSize(3);
    }

    @Test
    void comBuscaOModeloSoVeAToolSearchToolNaPrimeiraRodada() {
        respostas.add(pedido("toolSearchTool", "{\"query\":\"cota\"}"));
        respostas.add(pedido("consultarCotacao", "{\"fundo\":\"Lab Renda Fixa DI FIF\"}"));
        respostas.add(texto("A cota é 3,418275."));

        Execucao execucao = service.executar("openai", "", new Pedido("Qual a cota do DI?", Modo.BUSCA, TipoIndice.REGEX));

        assertThat(execucao.resposta().texto()).isEqualTo("A cota é 3,418275.");
        assertThat(execucao.rodadas()).hasSize(3);
        Rodada primeira = execucao.rodadas().getFirst();
        assertThat(primeira.ferramentasEnviadas()).containsExactly("toolSearchTool");
        assertThat(primeira.ferramentasPedidas()).containsExactly("toolSearchTool");
        // A busca achou a ferramenta, e só então ela foi para o modelo.
        assertThat(execucao.buscas()).hasSize(1);
        assertThat(execucao.buscas().getFirst().consulta()).isEqualTo("cota");
        assertThat(execucao.buscas().getFirst().encontradas()).extracting(e -> e.nome()).contains("consultarCotacao");
        assertThat(execucao.rodadas().get(1).ferramentasEnviadas()).contains("toolSearchTool", "consultarCotacao")
                .hasSizeLessThan(10);
        assertThat(execucao.chamadas()).extracting(c -> c.nome()).containsExactly("consultarCotacao");
        // O corpo da 1ª requisição leva 1 ferramenta, não 51.
        assertThat(requisicoes.getFirst()).contains("toolSearchTool").doesNotContain("consultarTaxaSelic");
    }

    @Test
    void comLuceneABuscaTambemFunciona() {
        respostas.add(pedido("toolSearchTool", "{\"query\":\"taxa de administração\"}"));
        respostas.add(texto("ok"));

        Execucao execucao = service.executar("openai", "", new Pedido("Taxa de adm?", Modo.BUSCA, TipoIndice.LUCENE));

        assertThat(execucao.indice()).isEqualTo(TipoIndice.LUCENE);
        assertThat(execucao.buscas().getFirst().encontradas()).extracting(e -> e.nome())
                .contains("consultarTaxaAdministracao");
    }

    @Test
    void semBuscaTodasAsFerramentasVaoEmToda_Rodada() {
        respostas.add(pedido("consultarCotacao", "{\"fundo\":\"Lab Renda Fixa DI FIF\"}"));
        respostas.add(texto("3,418275"));

        Execucao execucao = service.executar("openai", "", new Pedido("Qual a cota do DI?", Modo.TODAS, null));

        assertThat(execucao.buscas()).isEmpty();
        assertThat(execucao.rodadas()).hasSize(2);
        assertThat(execucao.rodadas()).allSatisfy(r -> assertThat(r.ferramentasEnviadas())
                .hasSize(3 + CatalogoFerramentas.QUANTIDADE_FICTICIAS));
        assertThat(requisicoes.getFirst()).contains("consultarTaxaSelic", "calcularImpostoRenda", "consultarCotacao");
    }

    @Test
    void modeloQueNaoBuscaGeraAviso() {
        respostas.add(texto("Chuto 2,5."));

        Execucao execucao = service.executar("openai", "", new Pedido("Qual a cota?", Modo.BUSCA, TipoIndice.REGEX));

        assertThat(execucao.buscas()).isEmpty();
        assertThat(execucao.avisos()).anyMatch(a -> a.contains("não usou a toolSearchTool"));
    }

    @Test
    void compararRodaOsDoisModos() {
        respostas.add(pedido("toolSearchTool", "{\"query\":\"cota\"}"));
        respostas.add(texto("a"));
        respostas.add(texto("b"));

        List<Execucao> execucoes = service.comparar("openai", "", new Pedido("Qual a cota?", Modo.BUSCA, TipoIndice.REGEX));

        assertThat(execucoes).extracting(Execucao::modo).containsExactly(Modo.BUSCA, Modo.TODAS);
        // Os 20 tokens de prompt do servidor falso são fixos; o que muda é o corpo enviado.
        assertThat(requisicoes.get(0).length()).isLessThan(requisicoes.get(requisicoes.size() - 1).length());
    }

    private static String pedido(String nome, String argumentosJson) {
        return """
                {"id":"c1","object":"chat.completion","created":1,"model":"gpt-falso",
                 "choices":[{"index":0,"message":{"role":"assistant","content":null,"refusal":null,
                    "tool_calls":[{"id":"call_1","type":"function",
                                   "function":{"name":"%s","arguments":%s}}]},
                  "logprobs":null,"finish_reason":"tool_calls"}],
                 "usage":{"prompt_tokens":30,"completion_tokens":10,"total_tokens":40}}"""
                .formatted(nome, "\"" + argumentosJson.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
    }

    private static String texto(String conteudo) {
        return """
                {"id":"c2","object":"chat.completion","created":2,"model":"gpt-falso",
                 "choices":[{"index":0,"message":{"role":"assistant","content":"%s","refusal":null},
                             "logprobs":null,"finish_reason":"stop"}],
                 "usage":{"prompt_tokens":60,"completion_tokens":8,"total_tokens":68}}""".formatted(conteudo);
    }
}
