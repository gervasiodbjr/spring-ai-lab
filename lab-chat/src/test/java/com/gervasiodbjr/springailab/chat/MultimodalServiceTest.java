package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.chat.MultimodalService.Anexo;
import com.gervasiodbjr.springailab.chat.MultimodalService.Execucao;
import com.gervasiodbjr.springailab.chat.MultimodalService.Modo;
import com.gervasiodbjr.springailab.chat.MultimodalService.ParteEnviada;
import com.gervasiodbjr.springailab.chat.MultimodalService.Pedido;
import com.gervasiodbjr.springailab.provedores.LabAiProperties;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.provedores.TipoProvedor;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Imagens enviadas pelo ChatClient a um servidor falso da OpenAI. */
class MultimodalServiceTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private HttpServer servidor;
    private final Queue<String> respostas = new ConcurrentLinkedQueue<>();
    private final List<String> recebidos = new CopyOnWriteArrayList<>();
    private MultimodalService service;

    @BeforeEach
    void subirServidorFalso() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/chat/completions", troca -> {
            recebidos.add(new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            ObjectNode corpo = JSON.createObjectNode().put("id", "c1").put("object", "chat.completion")
                    .put("created", 1).put("model", "gpt-falso");
            ObjectNode escolha = corpo.putArray("choices").addObject().put("index", 0).put("finish_reason", "stop");
            escolha.putNull("logprobs");
            escolha.putObject("message").put("role", "assistant").put("content", respostas.poll()).putNull("refusal");
            corpo.putObject("usage").put("prompt_tokens", 900).put("completion_tokens", 40).put("total_tokens", 940);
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
        mapa.put("ollama", new LabAiProperties.Provedor(TipoProvedor.OLLAMA, null, null, "http://127.0.0.1:1", null,
                List.of("qwen2.5vl"), null, null, null));
        service = new MultimodalService(ProvedoresIA.criar(new LabAiProperties("openai", mapa)));
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    @Test
    void amostrasSaoPngsValidos() throws IOException {
        for (ImagensSinteticas.Amostra amostra : ImagensSinteticas.amostras()) {
            byte[] png = ImagensSinteticas.png(amostra.id());
            assertThat(Anexo.detectar(png)).hasToString("image/png");
            assertThat(ImageIO.read(new ByteArrayInputStream(png)).getWidth()).isGreaterThan(700);
        }
    }

    @Test
    void imagemVaiComoImageUrlDepoisDoTexto() {
        respostas.add("A Lab DTVM pagou R$ 48.250,00 a Carla Mendes.");
        byte[] png = ImagensSinteticas.png("comprovante");

        Execucao execucao = service.perguntar("openai", null,
                new Pedido("Quem pagou?", List.of(Anexo.de("comprovante-ted.png", png)), Modo.TEXTO));

        assertThat(execucao.resposta()).contains("48.250,00");
        assertThat(execucao.partes()).extracting(ParteEnviada::tipo).containsExactly("TextPart", "MediaPart");
        assertThat(execucao.partes().get(1).conteudo()).contains("comprovante-ted.png", "image/png", "KB");
        assertThat(execucao.tokensPrompt()).isEqualTo(900);

        JsonNode conteudo = JSON.readTree(recebidos.getFirst()).get("messages").get(0).get("content");
        assertThat(conteudo.get(0).get("type").asString()).isEqualTo("text");
        assertThat(conteudo.get(0).get("text").asString()).isEqualTo("Quem pagou?");
        assertThat(conteudo.get(1).get("type").asString()).isEqualTo("image_url");
        assertThat(conteudo.get(1).get("image_url").get("url").asString())
                .isEqualTo("data:image/png;base64," + Base64.getEncoder().encodeToString(png));
    }

    @Test
    void duasImagensNaMesmaMensagem() {
        respostas.add("22.976,19 cotas");

        Execucao execucao = service.perguntar("openai", null, new Pedido("Quantas cotas?", List.of(
                Anexo.de("comprovante-ted.png", ImagensSinteticas.png("comprovante")),
                Anexo.de("grafico-cota.png", ImagensSinteticas.png("grafico"))), Modo.TEXTO));

        assertThat(execucao.partes()).extracting(ParteEnviada::tipo)
                .containsExactly("TextPart", "MediaPart", "MediaPart");
        JsonNode conteudo = JSON.readTree(recebidos.getFirst()).get("messages").get(0).get("content");
        assertThat(conteudo).hasSize(3);
        assertThat(conteudo.get(2).get("type").asString()).isEqualTo("image_url");
    }

    @Test
    void imagemNaEntradaRecordNaSaida() {
        respostas.add("""
                {"tipo":"TED","dataHora":"2026-12-16T14:32:07","valor":48250.00,
                 "finalidade":"Resgate de cotas — Lab Multimercado Macro FIF",
                 "remetente":{"nome":"Lab DTVM","documento":"55.555.555/0001-55","banco":"999","agencia":"0001","conta":"12345-6"},
                 "favorecido":{"nome":"Carla Mendes","documento":"***.456.789-**","banco":"998","agencia":"1234","conta":"98765-4"},
                 "autenticacao":"7F3A-91C2-0B4D-55E8"}""");

        Execucao execucao = service.perguntar("openai", null, new Pedido("Extraia.",
                List.of(Anexo.de("c.png", ImagensSinteticas.png("comprovante"))), Modo.COMPROVANTE));

        ComprovanteTransferencia c = (ComprovanteTransferencia) execucao.objeto();
        assertThat(c.valor()).isEqualByComparingTo(new BigDecimal("48250.00"));
        assertThat(c.dataHora()).isEqualTo(LocalDateTime.of(2026, 12, 16, 14, 32, 7));
        assertThat(c.favorecido().nome()).isEqualTo("Carla Mendes");
        assertThat(execucao.partes().getFirst().conteudo()).contains("Extraia.", "JSON Schema");
    }

    @Test
    void recusaArquivoQueNaoEImagemNemPdf() {
        byte[] texto = "isto não é uma imagem, é texto".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> Anexo.de("foto.png", texto)).hasMessageContaining("Formato não aceito");

        byte[] pdf = "%PDF-1.7\n%falso\n".getBytes(StandardCharsets.US_ASCII);
        assertThat(Anexo.de("nota.pdf", pdf).tipo()).hasToString("application/pdf");
        assertThatThrownBy(() -> service.perguntar("ollama", null,
                new Pedido("?", List.of(Anexo.de("nota.pdf", pdf)), Modo.TEXTO)))
                .hasMessageContaining("O Ollama só recebe imagens");

        assertThatThrownBy(() -> service.perguntar("openai", null, new Pedido("?", List.of(), Modo.TEXTO)))
                .hasMessageContaining("Escolha uma imagem");
        assertThat(recebidos).isEmpty();
    }
}
