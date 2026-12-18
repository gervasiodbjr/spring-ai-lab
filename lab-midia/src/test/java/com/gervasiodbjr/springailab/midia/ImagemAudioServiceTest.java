package com.gervasiodbjr.springailab.midia;

import com.gervasiodbjr.springailab.midia.ImagemAudioService.Audio;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.FalaGerada;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.FormatoAudio;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.FormatoTranscricao;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.ImagemGerada;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.PedidoFala;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.PedidoImagem;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.PedidoTranscricao;
import com.gervasiodbjr.springailab.midia.ImagemAudioService.Transcricao;
import com.gervasiodbjr.springailab.provedores.LabAiProperties;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.provedores.TipoProvedor;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Imagem, fala e transcrição contra servidores falsos da OpenAI e do Gemini: confere o que o Spring AI envia e o que
 * devolve.
 */
class ImagemAudioServiceTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** PNG mínimo (1x1): basta para conferir o base64 de ida e volta. */
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");
    private static final byte[] MP3_FALSO = {'I', 'D', '3', 4, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 5, 6, 7, 8};

    private HttpServer servidor;
    private final Map<String, String> recebidos = new ConcurrentHashMap<>();
    private final Map<String, String> tiposRecebidos = new ConcurrentHashMap<>();
    private ImagemAudioService service;

    @BeforeEach
    void subirServidorFalso() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/images/generations", troca -> {
            JsonNode pedido = guardar("imagem", troca);
            ObjectNode corpo = JSON.createObjectNode().put("created", 1);
            var dados = corpo.putArray("data");
            for (int i = 0; i < pedido.path("n").asInt(1); i++) {
                dados.addObject().put("b64_json", Base64.getEncoder().encodeToString(PNG))
                        .put("revised_prompt", "um escudo azul " + i);
            }
            responder(troca, "application/json", JSON.writeValueAsBytes(corpo));
        });
        servidor.createContext("/v1/audio/speech", troca -> {
            guardar("fala", troca);
            responder(troca, "audio/mpeg", MP3_FALSO);
        });
        servidor.createContext("/v1/audio/transcriptions", troca -> {
            String corpo = new String(troca.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1);
            recebidos.put("transcricao", corpo);
            tiposRecebidos.put("transcricao", troca.getRequestHeaders().getFirst("Content-Type"));
            if (corpo.contains("verbose_json")) {
                responder(troca, "application/json", """
                        {"task":"transcribe","language":"portuguese","duration":3.5,
                         "text":"Resgate em D+1.","segments":[]}""".getBytes(StandardCharsets.UTF_8));
            } else {
                responder(troca, "application/json",
                        "{\"text\":\"Prezados cotistas do Lab Multimercado Macro FIF.\"}".getBytes(StandardCharsets.UTF_8));
            }
        });
        // Gemini: os três modelos chamam POST /v1beta/models/{modelo}:generateContent; responde conforme o modelo.
        servidor.createContext("/v1beta/models/", troca -> {
            String caminho = troca.getRequestURI().getPath();
            ObjectNode corpo = JSON.createObjectNode();
            var partes = corpo.putArray("candidates").addObject().put("finishReason", "STOP")
                    .putObject("content").put("role", "model").putArray("parts");
            if (caminho.contains("-image")) {
                guardar("gemini-imagem", troca);
                partes.addObject().put("text", "Aqui está.");
                partes.addObject().putObject("inlineData").put("mimeType", "image/png")
                        .put("data", Base64.getEncoder().encodeToString(PNG));
            } else if (caminho.contains("-tts")) {
                guardar("gemini-fala", troca);
                partes.addObject().putObject("inlineData").put("mimeType", "audio/L16;codec=pcm;rate=24000")
                        .put("data", Base64.getEncoder().encodeToString(new byte[480]));
            } else {
                guardar("gemini-transcricao", troca);
                partes.addObject().put("text", "Resgate do Lab Multimercado Macro FIF em D+1.");
            }
            corpo.putObject("usageMetadata").put("promptTokenCount", 12).put("candidatesTokenCount", 34)
                    .put("totalTokenCount", 46);
            recebidos.put("caminho", caminho);
            responder(troca, "application/json", JSON.writeValueAsBytes(corpo));
        });
        servidor.start();

        String url = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1";
        Map<String, LabAiProperties.Provedor> mapa = new LinkedHashMap<>();
        mapa.put("openai", new LabAiProperties.Provedor(TipoProvedor.OPENAI, null, null, url, "k",
                List.of("gpt-falso"), null, null, null, new LabAiProperties.Midia(
                List.of("gpt-image-2.6-flare", "dall-e-3"), List.of("gpt-4o-mini-tts", "tts-1"),
                List.of("gpt-4o-transcribe", "whisper-1"))));
        mapa.put("gemini", new LabAiProperties.Provedor(TipoProvedor.GEMINI, null, null,
                "http://127.0.0.1:" + servidor.getAddress().getPort(), "k", List.of("gemini-falso"), null, null, null,
                new LabAiProperties.Midia(List.of("gemini-3.1-flash-image"), List.of("gemini-3.8-flash-tts"),
                        List.of("gemini-3.5-transcribe"))));
        mapa.put("anthropic", new LabAiProperties.Provedor(TipoProvedor.ANTHROPIC, null, null, url, "k",
                List.of("claude-sonnet-5-5"), null, null, null));
        service = new ImagemAudioService(ProvedoresIA.criar(new LabAiProperties("openai", mapa)));
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    @Test
    void geraImagemComTamanhoPortavelEQualidadeDaOpenAi() {
        ImagemGerada gerada = service.gerarImagem("openai", "", PedidoImagem.de("Um escudo azul.", "1536x1024",
                "high", 2));

        JsonNode pedido = JSON.readTree(recebidos.get("imagem"));
        assertThat(pedido.get("model").asString()).isEqualTo("gpt-image-2.6-flare");
        assertThat(pedido.get("prompt").asString()).isEqualTo("Um escudo azul.");
        assertThat(pedido.get("size").asString()).isEqualTo("1536x1024");     // width + height → size
        assertThat(pedido.get("quality").asString()).isEqualTo("high");
        assertThat(pedido.get("n").asInt()).isEqualTo(2);
        assertThat(pedido.has("response_format")).isFalse();                    // gpt-image recusaria

        assertThat(gerada.imagens()).hasSize(2);
        assertThat(gerada.imagens().getFirst().bytes()).isEqualTo(PNG);
        assertThat(gerada.imagens().getFirst().tipo()).isEqualTo("image/png");
        assertThat(gerada.imagens().getFirst().dataUrl()).startsWith("data:image/png;base64,iVBOR");
        assertThat(gerada.imagens().get(1).promptRevisado()).isEqualTo("um escudo azul 1");
    }

    @Test
    void dallEPedeBase64EAvisaQueSoGeraUma() {
        ImagemGerada gerada = service.gerarImagem("openai", "dall-e-3",
                PedidoImagem.de("Um escudo.", "", "", 3));

        JsonNode pedido = JSON.readTree(recebidos.get("imagem"));
        assertThat(pedido.get("model").asString()).isEqualTo("dall-e-3");
        assertThat(pedido.get("response_format").asString()).isEqualTo("b64_json");
        assertThat(pedido.has("size")).isFalse();
        assertThat(gerada.avisos()).anyMatch(a -> a.contains("só gera 1 imagem"));
    }

    @Test
    void falaEnviaVozFormatoEInstrucoes() {
        FalaGerada fala = service.falar("openai", null, new PedidoFala("Prezados cotistas.", "sage",
                FormatoAudio.MP3, 1.25, "Tom calmo.", false));

        JsonNode pedido = JSON.readTree(recebidos.get("fala"));
        assertThat(pedido.get("model").asString()).isEqualTo("gpt-4o-mini-tts");
        assertThat(pedido.get("input").asString()).isEqualTo("Prezados cotistas.");
        assertThat(pedido.get("voice").asString()).isEqualTo("sage");
        assertThat(pedido.get("response_format").asString()).isEqualTo("mp3");
        assertThat(pedido.get("speed").asDouble()).isEqualTo(1.25);
        assertThat(pedido.get("instructions").asString()).isEqualTo("Tom calmo.");

        assertThat(fala.audio()).isEqualTo(MP3_FALSO);
        assertThat(fala.dataUrl()).startsWith("data:audio/mpeg;base64,");
        assertThat(fala.pedacos()).isEqualTo(1);
    }

    @Test
    void falaPorStreamingJuntaOsPedacos() {
        FalaGerada fala = service.falar("openai", "tts-1", new PedidoFala("Oi.", "alloy", FormatoAudio.WAV, 1.0,
                "Ignorado no tts-1.", true));

        JsonNode pedido = JSON.readTree(recebidos.get("fala"));
        assertThat(pedido.get("model").asString()).isEqualTo("tts-1");
        assertThat(pedido.get("stream_format").asString()).isEqualTo("audio");
        assertThat(pedido.has("instructions")).isFalse();
        assertThat(fala.avisos()).anyMatch(a -> a.contains("não aceitam instruções"));
        assertThat(fala.audio()).isEqualTo(MP3_FALSO);
        assertThat(fala.pedacos()).isGreaterThanOrEqualTo(1);
        assertThat(fala.primeiroPedacoMs()).isNotNull();
        assertThat(fala.mimeType()).isEqualTo("audio/wav");
    }

    @Test
    void transcreveMandandoOArquivoComAExtensaoCerta() {
        Audio audio = Audio.de("gravacao.bin", wav());
        assertThat(audio.nome()).isEqualTo("gravacao.wav");

        Transcricao transcricao = service.transcrever("openai", null, new PedidoTranscricao(audio, "pt",
                ExemplosImagemAudio.CONTEXTO_TRANSCRICAO, FormatoTranscricao.JSON, null));

        String corpo = recebidos.get("transcricao");
        assertThat(tiposRecebidos.get("transcricao")).startsWith("multipart/form-data");
        assertThat(corpo).contains("filename=\"gravacao.wav\"", "gpt-4o-transcribe", "Lab DTVM, Lab Multimercado");
        assertThat(campo(corpo, "language")).isEqualTo("pt");
        assertThat(campo(corpo, "response_format")).isEqualTo("json");
        assertThat(transcricao.texto()).isEqualTo("Prezados cotistas do Lab Multimercado Macro FIF.");
        assertThat(transcricao.avisos()).isEmpty();
    }

    @Test
    void verboseJsonTrazDuracaoEIdiomaEAvisaForaDoWhisper() {
        Transcricao transcricao = service.transcrever("openai", "whisper-1", new PedidoTranscricao(
                Audio.de("a.mp3", MP3_FALSO), null, null, FormatoTranscricao.VERBOSE_JSON, 0.0));

        assertThat(transcricao.texto()).isEqualTo("Resgate em D+1.");
        assertThat(transcricao.duracaoSegundos()).isEqualTo(3.5);
        assertThat(transcricao.idiomaDetectado()).isEqualTo("portuguese");
        assertThat(transcricao.avisos()).isEmpty();

        Transcricao foraDoWhisper = service.transcrever("openai", "gpt-4o-transcribe", new PedidoTranscricao(
                Audio.de("a.mp3", MP3_FALSO), null, null, FormatoTranscricao.VERBOSE_JSON, null));
        assertThat(foraDoWhisper.avisos()).anyMatch(a -> a.contains("só existe no whisper-1"));
    }

    @Test
    void recusaEntradasInvalidasSemChamarOProvedor() {
        assertThatThrownBy(() -> Audio.de("nota.txt", "isto é texto, não áudio".getBytes(StandardCharsets.UTF_8)))
                .hasMessageContaining("Formato de áudio não reconhecido");
        assertThat(Audio.de("x", new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0, 0, 0, 0, 0, 0, 0, 0}).formato())
                .isEqualTo("webm");
        assertThatThrownBy(() -> service.falar("openai", null,
                new PedidoFala("x".repeat(4097), null, null, 1, null, false)))
                .hasMessageContaining("limite do Lab (o da OpenAI) é 4096");
        assertThatThrownBy(() -> service.gerarImagem("anthropic", null, PedidoImagem.de("x", null, null, 1)))
                .hasMessageContaining("não tem ImageModel para ANTHROPIC");
        assertThatThrownBy(() -> service.gerarImagem("openai", null, PedidoImagem.de(" ", null, null, 1)))
                .hasMessageContaining("Descreva a imagem");
        assertThat(recebidos).isEmpty();
    }

    @Test
    void geminiGeraImagemComProporcaoEmVezDeTamanho() {
        ImagemGerada gerada = service.gerarImagem("gemini", "", PedidoImagem.de("Um escudo azul.", "1536x1024",
                "high", 1));

        assertThat(recebidos.get("caminho")).isEqualTo("/v1beta/models/gemini-3.1-flash-image:generateContent");
        String pedido = JSON.readTree(recebidos.get("gemini-imagem")).toString();
        assertThat(pedido).contains("Um escudo azul.", "\"IMAGE\"", "\"aspectRatio\":\"3:2\"")
                .doesNotContain("high");
        assertThat(gerada.imagens()).hasSize(1);
        assertThat(gerada.imagens().getFirst().bytes()).isEqualTo(PNG);
        assertThat(gerada.tokensEntrada()).isEqualTo(12);
        assertThat(gerada.avisos()).anyMatch(a -> a.contains("aspectRatio 3:2"))
                .anyMatch(a -> a.contains("não tem qualidade"));
    }

    @Test
    void geminiFalaSempreEmWavComVozDoGeminiEEstilo() {
        FalaGerada fala = service.falar("gemini", null, new PedidoFala("Prezados cotistas.", "sage",
                FormatoAudio.MP3, 1.25, "Tom calmo.", true));

        String pedido = JSON.readTree(recebidos.get("gemini-fala")).toString();
        assertThat(pedido).contains("Tom calmo.: Prezados cotistas.", "\"voiceName\":\"Kore\"", "\"AUDIO\"");
        assertThat(fala.mimeType()).isEqualTo("audio/wav");
        assertThat(fala.extensao()).isEqualTo("wav");
        assertThat(new String(fala.audio(), 0, 4, StandardCharsets.US_ASCII)).isEqualTo("RIFF");
        assertThat(fala.audio()).hasSize(44 + 480);                              // cabeçalho WAV + PCM
        assertThat(fala.pedacos()).isEqualTo(1);
        assertThat(fala.avisos()).anyMatch(a -> a.contains("não existe no Gemini"))
                .anyMatch(a -> a.contains("só devolve WAV"))
                .anyMatch(a -> a.contains("não tem velocidade"))
                .anyMatch(a -> a.contains("não tem streaming"))
                .anyMatch(a -> a.contains("leu as instruções em voz alta"));
    }

    @Test
    void geminiTranscreveComIdiomaEContextoNaInstrucao() {
        Transcricao transcricao = service.transcrever("gemini", null, new PedidoTranscricao(
                Audio.de("nota.mp3", MP3_FALSO), "pt", "Lab DTVM, FIF, D+1", FormatoTranscricao.SRT, 0.0));

        assertThat(recebidos.get("caminho")).isEqualTo("/v1beta/models/gemini-3.5-transcribe:generateContent");
        String pedido = JSON.readTree(recebidos.get("gemini-transcricao")).toString();
        assertThat(pedido).contains("\"mimeType\":\"audio/mp3\"", "Lab DTVM, FIF, D+1",
                "The audio language is pt.");
        assertThat(transcricao.texto()).isEqualTo("Resgate do Lab Multimercado Macro FIF em D+1.");
        assertThat(transcricao.duracaoSegundos()).isNull();
        assertThat(transcricao.avisos()).anyMatch(a -> a.contains("devolve só o texto"));
    }

    /** WAV PCM 16 bits, mono, 8 kHz, 0,1 s de silêncio. */
    private static byte[] wav() {
        int amostras = 800;
        ByteBuffer b = ByteBuffer.allocate(44 + amostras * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + amostras * 2)
                .put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(8000).putInt(16000).putShort((short) 2).putShort((short) 16)
                .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(amostras * 2);
        return b.array();
    }

    /** O valor de um campo do multipart/form-data. */
    private static String campo(String corpo, String nome) {
        int i = corpo.indexOf("name=\"" + nome + "\"");
        assertThat(i).as("campo " + nome).isNotNegative();
        String resto = corpo.substring(corpo.indexOf("\r\n\r\n", i) + 4);
        return resto.substring(0, resto.indexOf("\r\n"));
    }

    private JsonNode guardar(String chave, HttpExchange troca) throws IOException {
        String corpo = new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        recebidos.put(chave, corpo);
        return JSON.readTree(corpo);
    }

    private static void responder(HttpExchange troca, String tipo, byte[] corpo) throws IOException {
        troca.getResponseHeaders().add("Content-Type", tipo);
        troca.sendResponseHeaders(200, corpo.length);
        troca.getResponseBody().write(corpo);
        troca.close();
    }
}
