package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.chat.NotaCorretagem.Conferencia;
import com.gervasiodbjr.springailab.chat.NotaCorretagem.Operacao;
import com.gervasiodbjr.springailab.chat.NotaCorretagem.Sinal;
import com.gervasiodbjr.springailab.chat.NotaCorretagem.TipoOperacao;
import com.gervasiodbjr.springailab.chat.SaidaEstruturadaService.Alvo;
import com.gervasiodbjr.springailab.chat.SaidaEstruturadaService.Execucao;
import com.gervasiodbjr.springailab.chat.SaidaEstruturadaService.Pedido;
import com.gervasiodbjr.springailab.chat.SaidaEstruturadaService.Previa;
import com.gervasiodbjr.springailab.provedores.LabAiProperties;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.provedores.TipoProvedor;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Saída estruturada contra um servidor falso da OpenAI, que responde com os textos da fila, na ordem. */
class SaidaEstruturadaServiceTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** O que um modelo bem-comportado devolveria para a nota do exemplo. */
    private static final String NOTA_JSON = """
            {"numero":"004817","dataPregao":"2026-12-16","corretora":"LAB CORRETORA DE VALORES S.A.",
             "cliente":"CARLA MENDES","codigoCliente":"C003",
             "operacoes":[
               {"tipo":"COMPRA","mercado":"VISTA","ticker":"VALE3","especificacao":"VALE3 ON NM","quantidade":200,"preco":61.35,"valor":12270.00},
               {"tipo":"COMPRA","mercado":"VISTA","ticker":"BOVA11","especificacao":"BOVA11 CI","quantidade":50,"preco":132.80,"valor":6640.00},
               {"tipo":"VENDA","mercado":"VISTA","ticker":"PETR4","especificacao":"PETR4 PN N2","quantidade":300,"preco":38.90,"valor":11670.00},
               {"tipo":"COMPRA","mercado":"FRACIONARIO","ticker":"ITUB4F","especificacao":"ITUB4F PN N1","quantidade":37,"preco":35.12,"valor":1299.44}],
             "resumo":{"vendasVista":11670.00,"comprasVista":20209.44,"taxaLiquidacao":7.97,"emolumentos":1.59,
               "corretagem":19.60,"iss":0.98,"irrf":0.58,"valorLiquido":8570.16,"sinalLiquido":"DEBITO",
               "dataLiquidacao":"2026-12-18"}}""";

    private HttpServer servidor;
    private final Queue<String> respostas = new ConcurrentLinkedQueue<>();
    private final List<String> recebidos = new CopyOnWriteArrayList<>();
    private SaidaEstruturadaService service;

    @BeforeEach
    void subirServidorFalso() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/chat/completions", troca -> {
            recebidos.add(new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String conteudo = respostas.poll();
            ObjectNode corpo = JSON.createObjectNode().put("id", "c1").put("object", "chat.completion")
                    .put("created", 1).put("model", "gpt-falso");
            ObjectNode escolha = corpo.putArray("choices").addObject().put("index", 0).put("finish_reason", "stop");
            escolha.putNull("logprobs");
            escolha.putObject("message").put("role", "assistant").put("content", conteudo).putNull("refusal");
            corpo.putObject("usage").put("prompt_tokens", 500).put("completion_tokens", 300).put("total_tokens", 800);
            byte[] bytes = JSON.writeValueAsBytes(corpo);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(200, bytes.length);
            troca.getResponseBody().write(bytes);
            troca.close();
        });
        servidor.start();

        String url = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1";
        Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
        mapa.put("openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, url, "k",
                List.of("gpt-falso"), null, null, null));
        service = new SaidaEstruturadaService(ProvedoresIA.criar(new LabAiProperties("openai", mapa)));
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    @Test
    void previaMostraSchemaDoRecordEInstrucoesDeFormato() {
        Previa previa = service.previa(Alvo.NOTA);

        assertThat(previa.conversor()).isEqualTo("BeanOutputConverter");
        assertThat(previa.jsonSchema())
                .contains("\"dataPregao\"", "\"format\" : \"date\"", "\"DEBITO\"", "\"FRACIONARIO\"",
                        "Código de negociação, ex.: PETR4, ITUB4F")
                .contains("\"additionalProperties\" : false");
        assertThat(previa.instrucoesFormato()).contains("Your response should be in JSON format", "\"operacoes\"");

        assertThat(service.previa(Alvo.MAPA).jsonSchema()).isEmpty();
        assertThat(service.previa(Alvo.OPERACOES).jsonSchema()).contains("\"type\" : \"array\"");
    }

    @Test
    void instrucoesNoPromptViramUmRecordConferido() {
        respostas.add("```json\n" + NOTA_JSON + "\n```");   // o MarkdownCodeBlockCleaner tira a cerca

        Execucao execucao = service.extrair("openai", null, pedido(Alvo.NOTA, false, false));

        assertThat(execucao.erroConversao()).isNull();
        NotaCorretagem nota = (NotaCorretagem) execucao.objeto();
        assertThat(nota.dataPregao()).isEqualTo(LocalDate.of(2026, 12, 16));
        assertThat(nota.operacoes()).extracting(Operacao::tipo)
                .containsExactly(TipoOperacao.COMPRA, TipoOperacao.COMPRA, TipoOperacao.VENDA, TipoOperacao.COMPRA);
        assertThat(nota.resumo().sinalLiquido()).isEqualTo(Sinal.DEBITO);
        assertThat(nota.resumo().valorLiquido()).isEqualByComparingTo(new BigDecimal("8570.16"));
        assertThat(execucao.conferencias()).isNotEmpty().allMatch(Conferencia::ok);
        assertThat(execucao.objetoJson()).contains("\"dataPregao\" : \"2026-12-16\"");

        assertThat(execucao.tentativas()).hasSize(1);
        assertThat(execucao.tentativas().getFirst().schemaNativo()).isNull();
        assertThat(execucao.tentativas().getFirst().mensagens().getLast().texto())
                .contains("Extraia todos os dados", "PETR4 PN N2", "Your response should be in JSON format");
        assertThat(recebidos.getFirst())
                .doesNotContain("response_format")
                .containsPattern("\"temperature\"\\s*:\\s*0\\.0");
        assertThat(execucao.tokensPrompt()).isEqualTo(500);
    }

    @Test
    void saidaNativaMandaOSchemaComoResponseFormat() {
        respostas.add(NOTA_JSON);

        Execucao execucao = service.extrair("openai", null, pedido(Alvo.NOTA, true, false));

        assertThat(execucao.objeto()).isInstanceOf(NotaCorretagem.class);
        assertThat(execucao.tentativas().getFirst().schemaNativo()).contains("\"operacoes\"");
        assertThat(execucao.tentativas().getFirst().mensagens().getLast().texto())
                .doesNotContain("Your response should be in JSON format");
        assertThat(recebidos.getFirst())
                .contains("\"response_format\"", "\"type\":\"json_schema\"", "\"strict\":true", "dataLiquidacao");
    }

    @Test
    void validacaoPedeDeNovoComOErro() {
        respostas.add(NOTA_JSON.replace("\"DEBITO\"", "\"D\""));   // fora do enum: o schema rejeita
        respostas.add(NOTA_JSON);

        Execucao execucao = service.extrair("openai", null, pedido(Alvo.NOTA, false, true));

        assertThat(execucao.erroConversao()).isNull();
        assertThat(execucao.tentativas()).hasSize(2);
        assertThat(execucao.avisos()).anyMatch(a -> a.contains("rejeitou 1 resposta"));
        assertThat(execucao.tentativas().get(1).mensagens().getLast().texto())
                .contains("Output JSON validation failed because of:");
        assertThat(recebidos.get(1)).contains("Output JSON validation failed");
        assertThat(execucao.tokensPrompt()).isEqualTo(1000);
    }

    @Test
    void semValidacaoORespostaForaDoEnumNaoConverte() {
        respostas.add(NOTA_JSON.replace("\"DEBITO\"", "\"D\""));

        Execucao execucao = service.extrair("openai", null, pedido(Alvo.NOTA, false, false));

        assertThat(execucao.objeto()).isNull();
        assertThat(execucao.erroConversao()).contains("Sinal");
        assertThat(execucao.tentativas().getFirst().respostaJson()).contains("\"sinalLiquido\" : \"D\"");
    }

    @Test
    void tipoGenericoEConversoresSemSchema() {
        respostas.add("[" + NOTA_JSON.substring(NOTA_JSON.indexOf("{\"tipo\""), NOTA_JSON.indexOf("],")) + "]");
        Execucao operacoes = service.extrair("openai", null, pedido(Alvo.OPERACOES, false, false));
        assertThat(operacoes.objeto()).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST)
                .hasSize(4).first().isInstanceOf(Operacao.class);

        respostas.add("VALE3, BOVA11, PETR4, ITUB4F");
        Execucao lista = service.extrair("openai", null, pedido(Alvo.LISTA, true, true));
        assertThat(lista.objeto()).isEqualTo(List.of("VALE3", "BOVA11", "PETR4", "ITUB4F"));
        assertThat(lista.avisos()).hasSize(2);
        assertThat(lista.tentativas().getFirst().schemaNativo()).isNull();
        assertThat(lista.tentativas().getFirst().mensagens().getLast().texto()).contains("comma-separated");

        respostas.add("{\"cliente\":\"CARLA MENDES\",\"quantidadeDeOperacoes\":4,\"valorLiquido\":8570.16}");
        Execucao mapa = service.extrair("openai", null, pedido(Alvo.MAPA, false, false));
        assertThat(mapa.objeto()).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsEntry("cliente", "CARLA MENDES").containsEntry("quantidadeDeOperacoes", 4);
    }

    private static Pedido pedido(Alvo alvo, boolean nativo, boolean validar) {
        ExemplosSaidaEstruturada.Exemplo exemplo = ExemplosSaidaEstruturada.todos().getFirst();
        return new Pedido(exemplo.instrucao(), exemplo.documento(), alvo, nativo, validar);
    }
}
