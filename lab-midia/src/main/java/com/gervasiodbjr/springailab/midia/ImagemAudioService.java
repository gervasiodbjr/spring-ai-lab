package com.gervasiodbjr.springailab.midia;

import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.provedores.CapacidadeMidia;
import com.gervasiodbjr.springailab.provedores.ProvedorInfo;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.provedores.TipoProvedor;
import com.openai.models.audio.AudioResponseFormat;
import org.springframework.ai.audio.transcription.AudioTranscriptionOptions;
import org.springframework.ai.audio.transcription.AudioTranscriptionPrompt;
import org.springframework.ai.audio.transcription.AudioTranscriptionResponse;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.ai.audio.tts.TextToSpeechModel;
import org.springframework.ai.audio.tts.TextToSpeechOptions;
import org.springframework.ai.audio.tts.TextToSpeechPrompt;
import org.springframework.ai.audio.tts.TextToSpeechResponse;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.google.genai.image.GoogleGenAiImageOptions;
import org.springframework.ai.google.genai.transcription.GoogleGenAiAudioTranscriptionOptions;
import org.springframework.ai.google.genai.tts.GoogleGenAiAudioSpeechOptions;
import org.springframework.ai.image.Image;
import org.springframework.ai.image.ImageGeneration;
import org.springframework.ai.image.ImageOptions;
import org.springframework.ai.image.ImagePrompt;
import org.springframework.ai.image.ImageResponse;
import org.springframework.ai.openai.OpenAiAudioSpeechOptions;
import org.springframework.ai.openai.OpenAiAudioTranscriptionOptions;
import org.springframework.ai.openai.OpenAiImageOptions;
import org.springframework.ai.openai.metadata.OpenAiAudioTranscriptionResponseMetadata;
import org.springframework.ai.openai.metadata.OpenAiImageGenerationMetadata;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Módulo 15 — Imagem e áudio.
 * <p>
 * Três modelos portáveis, cada um com o seu par prompt/resposta, fora do {@code ChatClient}:
 * <ul>
 *     <li>{@code ImageModel.call(ImagePrompt) → ImageResponse} (texto → imagem);</li>
 *     <li>{@code TextToSpeechModel.call(TextToSpeechPrompt) → TextToSpeechResponse} (texto → fala), e também
 *         {@code stream(...)}, que entrega o áudio em pedaços;</li>
 *     <li>{@code TranscriptionModel.call(AudioTranscriptionPrompt) → AudioTranscriptionResponse} (fala → texto).</li>
 * </ul>
 * O que é portável fica nas interfaces; o resto são opções de cada provedor. O Lab tem dois:
 * <ul>
 *     <li>OpenAI: {@code OpenAiImageOptions} (size, quality), {@code OpenAiAudioSpeechOptions} (voz, formato,
 *         velocidade, instruções) e {@code OpenAiAudioTranscriptionOptions} (idioma, prompt, formato);</li>
 *     <li>Gemini: {@code GoogleGenAiImageOptions} (aspectRatio), {@code GoogleGenAiAudioSpeechOptions} (voiceName,
 *         stylePrompt; o áudio é sempre WAV) e {@code GoogleGenAiAudioTranscriptionOptions} (language, prompt).</li>
 * </ul>
 * A mesma tela manda o mesmo pedido aos dois; o que um provedor não tem vira aviso, sem ser enviado.
 */
@Service
public class ImagemAudioService {

    /** Limite de caracteres do endpoint /audio/speech da OpenAI (o Lab aplica a todos). */
    static final int MAX_CARACTERES_FALA = 4096;
    /** Limite de tamanho do endpoint /audio/transcriptions da OpenAI. */
    static final int MAX_BYTES_AUDIO = 25 * 1024 * 1024;
    /** O Gemini recebe o áudio dentro da requisição (inline data), que vai até 20 MB. */
    static final int MAX_BYTES_AUDIO_GEMINI = 20 * 1024 * 1024;
    static final int MAX_IMAGENS = 4;

    /** As vozes prontas dos modelos Gemini-TTS (prebuiltVoiceConfig.voiceName). */
    public static final List<String> VOZES_GEMINI = List.of("Kore", "Puck", "Charon", "Fenrir", "Aoede", "Leda",
            "Orus", "Zephyr", "Callirrhoe", "Autonoe", "Enceladus", "Iapetus", "Umbriel", "Algieba", "Despina",
            "Erinome", "Algenib", "Rasalgethi", "Laomedeia", "Achernar", "Alnilam", "Schedar", "Gacrux",
            "Pulcherrima", "Achird", "Zubenelgenubi", "Vindemiatrix", "Sadachbia", "Sadaltager", "Sulafat");

    private final ProvedoresIA provedores;

    public ImagemAudioService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    // ------------------------------------------------------------------------------------------ imagem

    public ImagemGerada gerarImagem(String provedor, String modelo, PedidoImagem pedido) {
        if (!StringUtils.hasText(pedido.prompt())) {
            throw new IllegalArgumentException(Idioma.t("Descreva a imagem.", "Describe the image."));
        }
        String nomeModelo = provedores.modeloMidiaEfetivo(CapacidadeMidia.IMAGEM, provedor, modelo);
        List<String> avisos = new ArrayList<>();
        ImageOptions opcoes = tipo(provedor) == TipoProvedor.GEMINI
                ? opcoesImagemGemini(nomeModelo, pedido, avisos)
                : opcoesImagemOpenAi(nomeModelo, pedido, avisos);

        long inicio = System.nanoTime();
        ImageResponse resposta = provedores.imageModel(provedor, nomeModelo)
                .call(new ImagePrompt(pedido.prompt(), opcoes));
        long latenciaMs = (System.nanoTime() - inicio) / 1_000_000;
        if (resposta.getResults().isEmpty()) {
            avisos.add(Idioma.t("O provedor não devolveu imagem: o pedido pode ter sido barrado pelo filtro de segurança, ou o "
                       + "modelo respondeu só com texto.",
                    "The provider returned no image: the request may have been blocked by the safety filter, or the "
                       + "model replied with text only."));
        }

        List<ImagemResultado> imagens = new ArrayList<>();
        for (ImageGeneration geracao : resposta.getResults()) {
            Image imagem = geracao.getOutput();
            String revisado = geracao.getMetadata() instanceof OpenAiImageGenerationMetadata m ? m.getRevisedPrompt() : null;
            if (imagem.getB64Json() != null) {
                byte[] bytes = Base64.getDecoder().decode(imagem.getB64Json());
                imagens.add(new ImagemResultado(tipoImagem(bytes), bytes, null, revisado));
            } else {
                imagens.add(new ImagemResultado(null, null, imagem.getUrl(), revisado));
            }
        }
        Usage uso = resposta.getMetadata() == null ? null : resposta.getMetadata().getUsage();
        return new ImagemGerada(imagens, nomeModelo, latenciaMs, tokens(uso == null ? null : uso.getPromptTokens()),
                tokens(uso == null ? null : uso.getCompletionTokens()), avisos);
    }

    private static ImageOptions opcoesImagemOpenAi(String nomeModelo, PedidoImagem pedido, List<String> avisos) {
        // O model vai também nas opções da chamada: OpenAiImageOptions preenche model com o padrão
        // (gpt-image-2.6-flare) quando ele fica vazio, e as opções da chamada sobrescrevem as do ImageModel.
        OpenAiImageOptions.Builder opcoes = OpenAiImageOptions.builder().model(nomeModelo).n(pedido.quantidade());
        if (pedido.largura() != null && pedido.altura() != null) {
            // width e height são portáveis (ImageOptions); a OpenAI junta os dois em size = "LxA".
            opcoes.width(pedido.largura()).height(pedido.altura());
        }
        if (StringUtils.hasText(pedido.qualidade())) {
            opcoes.quality(pedido.qualidade());
        }
        if (nomeModelo.startsWith("dall-e")) {
            // DALL·E devolve URL (expira em 1h) por padrão; os gpt-image sempre devolvem base64 e recusam o campo.
            opcoes.responseFormat("b64_json");
            if ("dall-e-3".equals(nomeModelo) && pedido.quantidade() > 1) {
                avisos.add(Idioma.t("O dall-e-3 só gera 1 imagem por chamada (n=1).",
                        "dall-e-3 only generates 1 image per call (n=1)."));
            }
        }
        return opcoes.build();
    }

    /**
     * O Gemini gera imagem pelo generateContent, com {@code responseModalities = [TEXT, IMAGE]}: não há
     * {@code size} nem {@code quality}. O tamanho escolhido vira {@code aspectRatio} ("3:2"), e {@code n} vira
     * {@code candidateCount}. As imagens sempre voltam em base64.
     */
    private static ImageOptions opcoesImagemGemini(String nomeModelo, PedidoImagem pedido, List<String> avisos) {
        GoogleGenAiImageOptions.Builder opcoes = GoogleGenAiImageOptions.builder()
                .model(nomeModelo)                          // o padrão do Gemini sobrescreveria o do ImageModel
                .n(pedido.quantidade());
        if (pedido.largura() != null && pedido.altura() != null) {
            String proporcao = proporcao(pedido.largura(), pedido.altura());
            opcoes.aspectRatio(proporcao);
            avisos.add(Idioma.t("O Gemini não recebe largura × altura: ", "Gemini does not take width × height: ")
                       + pedido.largura() + "x" + pedido.altura()
                       + Idioma.t(" foi enviado como aspectRatio ", " was sent as aspectRatio ") + proporcao + ".");
        }
        if (StringUtils.hasText(pedido.qualidade())) {
            avisos.add(Idioma.t("O Gemini não tem qualidade (", "Gemini has no quality setting (")
                       + pedido.qualidade()
                       + Idioma.t("): ela não foi enviada.", "): it was not sent."));
        }
        if (pedido.quantidade() > 1) {
            avisos.add(Idioma.t("n = " + pedido.quantidade() + " foi enviado como candidateCount; nem todo modelo de imagem do "
                       + "Gemini aceita mais de um candidato.",
                    "n = " + pedido.quantidade() + " was sent as candidateCount; not every Gemini image model accepts "
                       + "more than one candidate."));
        }
        return opcoes.build();
    }

    /** 1536x1024 → "3:2"; 1792x1024 → "16:9" (a proporção aceita mais próxima). */
    static String proporcao(int largura, int altura) {
        String[] aceitas = {"1:1", "2:3", "3:2", "3:4", "4:3", "4:5", "5:4", "9:16", "16:9", "21:9"};
        double alvo = (double) largura / altura;
        String melhor = aceitas[0];
        double menorDiferenca = Double.MAX_VALUE;
        for (String aceita : aceitas) {
            String[] partes = aceita.split(":");
            double diferenca = Math.abs(Double.parseDouble(partes[0]) / Double.parseDouble(partes[1]) - alvo);
            if (diferenca < menorDiferenca) {
                menorDiferenca = diferenca;
                melhor = aceita;
            }
        }
        return melhor;
    }

    private TipoProvedor tipo(String provedor) {
        return provedores.provedor(provedor).map(ProvedorInfo::tipo).orElse(null);
    }

    static String tipoImagem(byte[] b) {
        if (b.length > 3 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length > 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) return "image/jpeg";
        if (b.length > 11 && b[0] == 'R' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return "application/octet-stream";
    }

    // ------------------------------------------------------------------------------------------ fala

    public FalaGerada falar(String provedor, String modelo, PedidoFala pedido) {
        if (!StringUtils.hasText(pedido.texto())) {
            throw new IllegalArgumentException(Idioma.t("Escreva o texto a ser falado.", "Write the text to be spoken."));
        }
        if (pedido.texto().length() > MAX_CARACTERES_FALA) {
            throw new IllegalArgumentException(Idioma.t("O texto tem " + pedido.texto().length() + " caracteres; o limite do "
                    + "Lab (o da OpenAI) é " + MAX_CARACTERES_FALA + ".",
                    "The text has " + pedido.texto().length() + " characters; the Lab limit (OpenAI's) is "
                    + MAX_CARACTERES_FALA + "."));
        }
        String nomeModelo = provedores.modeloMidiaEfetivo(CapacidadeMidia.FALA, provedor, modelo);
        List<String> avisos = new ArrayList<>();
        boolean gemini = tipo(provedor) == TipoProvedor.GEMINI;
        FormatoAudio formato = gemini ? FormatoAudio.WAV : pedido.formato();
        TextToSpeechOptions opcoes = gemini
                ? opcoesFalaGemini(nomeModelo, pedido, avisos)
                : opcoesFalaOpenAi(nomeModelo, pedido, avisos);
        TextToSpeechPrompt prompt = new TextToSpeechPrompt(pedido.texto(), opcoes);
        TextToSpeechModel modeloFala = provedores.textToSpeechModel(provedor, nomeModelo);

        long inicio = System.nanoTime();
        byte[] audio;
        int pedacos = 1;
        Long primeiroPedacoMs = null;
        if (pedido.streaming()) {
            // stream(): o áudio chega em pedaços (Flux<TextToSpeechResponse>), dá para tocar antes do fim.
            ByteArrayOutputStream junto = new ByteArrayOutputStream();
            AtomicInteger contador = new AtomicInteger();
            AtomicLong primeiro = new AtomicLong(-1);
            modeloFala.stream(prompt).doOnNext(parte -> {
                primeiro.compareAndSet(-1, (System.nanoTime() - inicio) / 1_000_000);
                contador.incrementAndGet();
                junto.writeBytes(parte.getResult().getOutput());
            }).blockLast();
            audio = junto.toByteArray();
            pedacos = contador.get();
            primeiroPedacoMs = primeiro.get() < 0 ? null : primeiro.get();
        } else {
            TextToSpeechResponse resposta = modeloFala.call(prompt);
            audio = resposta.getResult().getOutput();
        }
        long latenciaMs = (System.nanoTime() - inicio) / 1_000_000;
        if (audio.length == 0) {
            throw new IllegalStateException(Idioma.t("O provedor não devolveu áudio.", "The provider returned no audio."));
        }
        if (gemini && pedido.streaming()) {
            avisos.add(Idioma.t("A API do Gemini-TTS não tem streaming: o stream() do GoogleGenAiTextToSpeechModel chama o "
                       + "call() e devolve o áudio inteiro num pedaço só.",
                    "The Gemini-TTS API has no streaming: GoogleGenAiTextToSpeechModel's stream() calls call() and "
                       + "returns the whole audio in a single chunk."));
        }
        return new FalaGerada(audio, formato.mimeType(), formato.extensao(), nomeModelo,
                latenciaMs, pedacos, primeiroPedacoMs, pedido.texto().length(), avisos);
    }

    private static TextToSpeechOptions opcoesFalaOpenAi(String nomeModelo, PedidoFala pedido, List<String> avisos) {
        OpenAiAudioSpeechOptions.Builder opcoes = OpenAiAudioSpeechOptions.builder()
                .model(nomeModelo)                          // mesmo cuidado do ImageModel: o padrão sobrescreveria
                .voice(pedido.voz())
                .responseFormat(pedido.formato().valor())
                .speed(pedido.velocidade());
        if (VOZES_GEMINI.contains(pedido.voz())) {
            avisos.add(pedido.voz() + Idioma.t(" é uma voz do Gemini: a OpenAI deve recusar. Escolha uma voz da OpenAI.",
                    " is a Gemini voice: OpenAI should refuse it. Choose an OpenAI voice."));
        }
        if (StringUtils.hasText(pedido.instrucoes())) {
            if (nomeModelo.startsWith("tts-1")) {
                avisos.add(Idioma.t("tts-1 e tts-1-hd não aceitam instruções: elas não foram enviadas.",
                        "tts-1 and tts-1-hd do not accept instructions: they were not sent."));
            } else {
                opcoes.instructions(pedido.instrucoes());
            }
        }
        return opcoes.build();
    }

    /**
     * Gemini-TTS: a voz vai em {@code voiceName}, e as instruções viram {@code stylePrompt}, que o Spring AI põe
     * antes do texto ({@code "instruções: texto"}, no padrão "Say cheerfully: Have a nice day!" do Google). Não há
     * campo separado para o estilo, então é o modelo que decide o que é instrução: o gemini-2.5-flash-preview-tts
     * as segue, o gemini-3.8-flash-tts as leu em voz alta (chamadas reais de 17/12/2026). Não há velocidade nem formato: a API devolve PCM 24 kHz e o Spring AI embrulha em WAV
     * ({@code AudioEncoding.LINEAR16}, o padrão).
     */
    private static TextToSpeechOptions opcoesFalaGemini(String nomeModelo, PedidoFala pedido, List<String> avisos) {
        String voz = pedido.voz();
        if (!VOZES_GEMINI.contains(voz)) {
            avisos.add(Idioma.t("A voz " + voz + " não existe no Gemini: foi usada a ",
                    "The voice " + voz + " does not exist in Gemini: the ") + GoogleGenAiAudioSpeechOptions.DEFAULT_VOICE
                       + Idioma.t(".", " voice was used."));
            voz = GoogleGenAiAudioSpeechOptions.DEFAULT_VOICE;
        }
        GoogleGenAiAudioSpeechOptions.Builder opcoes = GoogleGenAiAudioSpeechOptions.builder()
                .model(nomeModelo)
                .voiceName(voz)
                .audioEncoding(GoogleGenAiAudioSpeechOptions.AudioEncoding.LINEAR16);
        if (StringUtils.hasText(pedido.instrucoes())) {
            opcoes.stylePrompt(pedido.instrucoes());
            if (!nomeModelo.startsWith("gemini-2.5")) {
                avisos.add(Idioma.t("O Spring AI envia \"instruções: texto\" num só campo. Na chamada real de 17/12/2026, o "
                           + "gemini-3.8-flash-tts leu as instruções em voz alta; o gemini-2.5-flash-preview-tts as "
                           + "seguiu. Confira o áudio.",
                        "Spring AI sends \"instructions: text\" in a single field. In the real call of 17/12/2026, "
                           + "gemini-3.8-flash-tts read the instructions aloud; gemini-2.5-flash-preview-tts followed "
                           + "them. Check the audio."));
            }
        }
        if (pedido.formato() != FormatoAudio.WAV) {
            avisos.add(Idioma.t("O Gemini só devolve WAV (PCM 24 kHz, 16 bits, mono): ",
                    "Gemini only returns WAV (PCM 24 kHz, 16-bit, mono): ") + pedido.formato().valor()
                       + Idioma.t(" foi ignorado.", " was ignored."));
        }
        if (pedido.velocidade() != 1.0) {
            avisos.add(Idioma.t("O Gemini não tem velocidade: " + pedido.velocidade() + " foi ignorada (peça o ritmo nas "
                       + "instruções).",
                    "Gemini has no speed setting: " + pedido.velocidade() + " was ignored (ask for the pace in the "
                       + "instructions)."));
        }
        return opcoes.build();
    }

    // ------------------------------------------------------------------------------------------ transcrição

    public Transcricao transcrever(String provedor, String modelo, PedidoTranscricao pedido) {
        Audio audio = pedido.audio();
        if (audio == null) {
            throw new IllegalArgumentException(Idioma.t("Envie ou grave um áudio.", "Upload or record an audio."));
        }
        boolean gemini = tipo(provedor) == TipoProvedor.GEMINI;
        int limite = gemini ? MAX_BYTES_AUDIO_GEMINI : MAX_BYTES_AUDIO;
        if (audio.bytes().length > limite) {
            throw new IllegalArgumentException(Idioma.t("O áudio tem " + tamanho(audio.bytes().length) + "; o limite ",
                    "The audio is " + tamanho(audio.bytes().length) + "; the limit ")
                    + (gemini ? Idioma.t("do Gemini (dados inline) é 20 MB.", "of Gemini (inline data) is 20 MB.")
                              : Idioma.t("da OpenAI é 25 MB.", "of OpenAI is 25 MB.")));
        }
        String nomeModelo = provedores.modeloMidiaEfetivo(CapacidadeMidia.TRANSCRICAO, provedor, modelo);
        List<String> avisos = new ArrayList<>();
        FormatoTranscricao formato = pedido.formato();
        AudioTranscriptionOptions opcoes = gemini
                ? opcoesTranscricaoGemini(nomeModelo, audio, pedido, avisos)
                : opcoesTranscricaoOpenAi(nomeModelo, pedido, avisos);
        TranscriptionModel modeloTranscricao = provedores.transcriptionModel(provedor, nomeModelo);

        long inicio = System.nanoTime();
        AudioTranscriptionResponse resposta = modeloTranscricao.call(
                new AudioTranscriptionPrompt(audio.recurso(), opcoes));
        long latenciaMs = (System.nanoTime() - inicio) / 1_000_000;

        Double duracao = null;
        String idiomaDetectado = null;
        Integer segmentos = null;
        if (resposta.getMetadata() instanceof OpenAiAudioTranscriptionResponseMetadata m) {
            duracao = m.getDuration();
            idiomaDetectado = m.getLanguage();
            segmentos = m.getSegments() == null ? null : m.getSegments().size();
        }
        return new Transcricao(resposta.getResult().getOutput(), audio.nome(), audio.formato(),
                tamanho(audio.bytes().length), nomeModelo, formato, latenciaMs, duracao, idiomaDetectado, segmentos,
                avisos);
    }

    private static AudioTranscriptionOptions opcoesTranscricaoOpenAi(String nomeModelo, PedidoTranscricao pedido,
                                                                     List<String> avisos) {
        FormatoTranscricao formato = pedido.formato();
        if (formato.soWhisper() && !nomeModelo.startsWith("whisper")) {
            avisos.add(formato.descricao()
                       + Idioma.t(" só existe no whisper-1; os gpt-4o-*-transcribe aceitam text e json. "
                               + "Espere um erro 400 do provedor.",
                            " exists only in whisper-1; the gpt-4o-*-transcribe models accept text and json. "
                               + "Expect a 400 error from the provider."));
        }
        OpenAiAudioTranscriptionOptions.Builder opcoes = OpenAiAudioTranscriptionOptions.builder()
                .model(nomeModelo)                          // idem: o padrão (whisper-1) sobrescreveria
                .responseFormat(formato.formatoOpenAi());
        if (StringUtils.hasText(pedido.idioma())) {
            opcoes.language(pedido.idioma().strip());       // ISO-639-1: melhora precisão e latência
        }
        if (StringUtils.hasText(pedido.contexto())) {
            opcoes.prompt(pedido.contexto().strip());        // vocabulário e grafia esperados
        }
        if (pedido.temperatura() != null) {
            opcoes.temperature(pedido.temperatura().floatValue());
        }
        return opcoes.build();
    }

    /**
     * Gemini: a transcrição é um generateContent com o áudio inline e uma instrução em texto. O {@code prompt} das
     * opções substitui a instrução padrão ("Transcribe the audio."), então o contexto entra junto com ela; o
     * idioma o Spring AI acrescenta ao fim. O tipo do áudio vem da extensão do nome do arquivo.
     */
    private static AudioTranscriptionOptions opcoesTranscricaoGemini(String nomeModelo, Audio audio,
                                                                     PedidoTranscricao pedido, List<String> avisos) {
        GoogleGenAiAudioTranscriptionOptions.Builder opcoes = GoogleGenAiAudioTranscriptionOptions.builder()
                .model(nomeModelo);
        if (StringUtils.hasText(pedido.idioma())) {
            opcoes.language(pedido.idioma().strip());
        }
        if (StringUtils.hasText(pedido.contexto())) {
            opcoes.prompt(GoogleGenAiAudioTranscriptionOptions.DEFAULT_TRANSCRIPTION_PROMPT
                          + " Reply with the transcription only. Spell these names and terms exactly like this: "
                          + pedido.contexto().strip() + ".");
        }
        if (pedido.temperatura() != null) {
            opcoes.temperature(pedido.temperatura().floatValue());
        }
        if (pedido.formato() != FormatoTranscricao.TEXT) {
            avisos.add(Idioma.t("O Gemini devolve só o texto: o formato ", "Gemini returns text only: the format ")
                       + pedido.formato().descricao() + Idioma.t(" foi ignorado.", " was ignored."));
        }
        if ("webm".equals(audio.formato()) || "m4a".equals(audio.formato())) {
            avisos.add(Idioma.t("O Gemini documenta WAV, MP3, AIFF, AAC, OGG e FLAC; ",
                    "Gemini documents WAV, MP3, AIFF, AAC, OGG and FLAC; ") + audio.formato()
                       + " (audio/" + audio.formato() + ")"
                       + Idioma.t(" pode ser recusado.", " may be refused."));
        }
        return opcoes.build();
    }

    static String tamanho(long bytes) {
        return bytes < 1024 ? bytes + " B" : bytes < 1024 * 1024 ? (bytes / 1024) + " KB"
                : String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024));
    }

    private static Integer tokens(Integer valor) {
        return valor == null || valor == 0 ? null : valor;
    }

    // ------------------------------------------------------------------------------------------ tipos

    /**
     * @param largura   e {@code altura}: portáveis ({@code ImageOptions}); vazios usam o padrão do modelo
     * @param qualidade gpt-image: low, medium, high ou auto; dall-e-3: standard ou hd
     */
    public record PedidoImagem(String prompt, Integer largura, Integer altura, String qualidade, int quantidade) {
        public PedidoImagem {
            prompt = prompt == null ? "" : prompt.strip();
            quantidade = Math.clamp(quantidade, 1, MAX_IMAGENS);
        }

        /** "1536x1024" → largura e altura; vazio ou "auto" → padrão do modelo. */
        public static PedidoImagem de(String prompt, String tamanho, String qualidade, Integer quantidade) {
            Integer largura = null;
            Integer altura = null;
            if (StringUtils.hasText(tamanho) && tamanho.matches("\\d+x\\d+")) {
                String[] partes = tamanho.split("x");
                largura = Integer.valueOf(partes[0]);
                altura = Integer.valueOf(partes[1]);
            }
            return new PedidoImagem(prompt, largura, altura, qualidade, quantidade == null ? 1 : quantidade);
        }
    }

    /** @param tipo null quando o provedor devolveu só a URL */
    public record ImagemResultado(String tipo, byte[] bytes, String url, String promptRevisado) {
        public String dataUrl() {
            return bytes == null ? url : "data:" + tipo + ";base64," + Base64.getEncoder().encodeToString(bytes);
        }

        public String tamanho() {
            return bytes == null ? "URL" : ImagemAudioService.tamanho(bytes.length);
        }

        /** Extensão para o download: o Gemini devolve JPEG, os gpt-image PNG. */
        public String extensao() {
            return switch (tipo == null ? "" : tipo) {
                case "image/jpeg" -> "jpg";
                case "image/webp" -> "webp";
                default -> "png";
            };
        }
    }

    public record ImagemGerada(List<ImagemResultado> imagens, String modelo, long latenciaMs, Integer tokensEntrada,
                               Integer tokensSaida, List<String> avisos) {
    }

    public enum FormatoAudio {
        MP3("mp3", "audio/mpeg"),
        WAV("wav", "audio/wav"),
        OPUS("opus", "audio/ogg"),
        AAC("aac", "audio/aac"),
        FLAC("flac", "audio/flac");

        private final String valor;
        private final String mimeType;

        FormatoAudio(String valor, String mimeType) {
            this.valor = valor;
            this.mimeType = mimeType;
        }

        public String valor() {
            return valor;
        }

        public String mimeType() {
            return mimeType;
        }

        public String extensao() {
            return this == OPUS ? "ogg" : valor;
        }

        public static FormatoAudio de(String nome) {
            for (FormatoAudio f : values()) {
                if (f.name().equalsIgnoreCase(nome) || f.valor.equalsIgnoreCase(nome)) return f;
            }
            return MP3;
        }
    }

    /** @param instrucoes tom, sotaque, ritmo (só gpt-4o-mini-tts) */
    public record PedidoFala(String texto, String voz, FormatoAudio formato, double velocidade, String instrucoes,
                             boolean streaming) {
        public PedidoFala {
            texto = texto == null ? "" : texto.strip();
            voz = StringUtils.hasText(voz) ? voz : OpenAiAudioSpeechOptions.DEFAULT_VOICE;
            formato = formato == null ? FormatoAudio.MP3 : formato;
            velocidade = velocidade <= 0 ? 1.0 : Math.clamp(velocidade, 0.25, 4.0);
        }
    }

    /**
     * @param pedacos          quantos {@code TextToSpeechResponse} chegaram (1 sem streaming)
     * @param primeiroPedacoMs só com streaming: quanto demorou para o primeiro pedaço de áudio
     */
    public record FalaGerada(byte[] audio, String mimeType, String extensao, String modelo, long latenciaMs,
                             int pedacos, Long primeiroPedacoMs, int caracteres, List<String> avisos) {
        public String dataUrl() {
            return "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(audio);
        }

        public String tamanho() {
            return ImagemAudioService.tamanho(audio.length);
        }
    }

    /** {@code descricao} e {@code descricaoEn}: o rótulo em português e em inglês (o enum não avalia o idioma). */
    public enum FormatoTranscricao {
        TEXT("text — só o texto", "text — text only", AudioResponseFormat.TEXT, false),
        JSON("json — {\"text\": …}", "json — {\"text\": …}", AudioResponseFormat.JSON, false),
        VERBOSE_JSON("verbose_json — idioma, duração e segmentos", "verbose_json — language, duration and segments",
                AudioResponseFormat.VERBOSE_JSON, true),
        SRT("srt — legenda com tempos", "srt — subtitles with timings", AudioResponseFormat.SRT, true),
        VTT("vtt — legenda WebVTT", "vtt — WebVTT subtitles", AudioResponseFormat.VTT, true);

        private final String descricao;
        private final String descricaoEn;
        private final AudioResponseFormat formatoOpenAi;
        private final boolean soWhisper;

        FormatoTranscricao(String descricao, String descricaoEn, AudioResponseFormat formatoOpenAi, boolean soWhisper) {
            this.descricao = descricao;
            this.descricaoEn = descricaoEn;
            this.formatoOpenAi = formatoOpenAi;
            this.soWhisper = soWhisper;
        }

        public String descricao() {
            return Idioma.t(descricao, descricaoEn);
        }

        AudioResponseFormat formatoOpenAi() {
            return formatoOpenAi;
        }

        public boolean soWhisper() {
            return soWhisper;
        }

        public static FormatoTranscricao de(String nome) {
            for (FormatoTranscricao f : values()) {
                if (f.name().equalsIgnoreCase(nome)) return f;
            }
            return TEXT;
        }
    }

    /**
     * Um arquivo de áudio. O formato vem dos primeiros bytes e decide a extensão do nome enviado: é pela extensão
     * que a OpenAI reconhece o arquivo, e é dela que o Spring AI tira o tipo MIME que envia ao Gemini
     * ({@code audio/<extensão>}).
     */
    public record Audio(String nome, String formato, byte[] bytes) {

        public static Audio de(String nome, byte[] bytes) {
            String formato = detectar(bytes);
            if (formato == null) {
                throw new IllegalArgumentException(Idioma.t("Formato de áudio não reconhecido: ", "Audio format not recognized: ")
                        + nome + Idioma.t(". Envie MP3, WAV, OGG/Opus, WebM, FLAC ou M4A.",
                                ". Upload MP3, WAV, OGG/Opus, WebM, FLAC or M4A."));
            }
            String base = StringUtils.hasText(nome) ? StringUtils.stripFilenameExtension(nome) : "audio";
            return new Audio(base + "." + formato, formato, bytes);
        }

        Resource recurso() {
            return new ByteArrayResource(bytes) {
                @Override
                public String getFilename() {
                    return nome;
                }
            };
        }

        static String detectar(byte[] b) {
            if (b == null || b.length < 12) return null;
            if (b[0] == 'I' && b[1] == 'D' && b[2] == '3') return "mp3";
            if ((b[0] & 0xFF) == 0xFF && ((b[1] & 0xFF) & 0xE0) == 0xE0 && ((b[1] & 0xFF) & 0x06) != 0) return "mp3";
            if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'A') return "wav";
            if (b[0] == 'O' && b[1] == 'g' && b[2] == 'g' && b[3] == 'S') return "ogg";
            if (b[0] == 'f' && b[1] == 'L' && b[2] == 'a' && b[3] == 'C') return "flac";
            if ((b[0] & 0xFF) == 0x1A && (b[1] & 0xFF) == 0x45 && (b[2] & 0xFF) == 0xDF && (b[3] & 0xFF) == 0xA3) {
                return "webm";
            }
            if (b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p') return "m4a";
            if ((b[0] & 0xFF) == 0xFF && ((b[1] & 0xFF) & 0xF6) == 0xF0) return "aac";
            return null;
        }
    }

    /**
     * @param idioma   ISO-639-1 (pt, en...); vazio deixa o modelo detectar
     * @param contexto o {@code prompt} da transcrição: nomes próprios e siglas que o modelo deve grafar certo
     */
    public record PedidoTranscricao(Audio audio, String idioma, String contexto, FormatoTranscricao formato,
                                    Double temperatura) {
        public PedidoTranscricao {
            formato = formato == null ? FormatoTranscricao.TEXT : formato;
        }
    }

    /** @param duracaoSegundos, {@code idiomaDetectado} e {@code segmentos}: só com verbose_json */
    public record Transcricao(String texto, String arquivo, String formatoArquivo, String tamanho, String modelo,
                              FormatoTranscricao formato, long latenciaMs, Double duracaoSegundos,
                              String idiomaDetectado, Integer segmentos, List<String> avisos) {
    }
}
