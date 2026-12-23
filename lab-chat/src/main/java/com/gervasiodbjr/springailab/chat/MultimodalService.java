package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.chat.GravadorChatModel.Chamada;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.provedores.ProvedorInfo;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.provedores.TipoProvedor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AbstractMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.part.MediaPart;
import org.springframework.ai.chat.messages.part.MessagePart;
import org.springframework.ai.chat.messages.part.TextPart;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.content.Media;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeType;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * Módulo 5 — Multimodal.
 * <p>
 * A imagem (ou o PDF) entra na mensagem do usuário como {@link Media}:
 * {@code .user(u -> u.text(pergunta).media(media...))}. Na 2.1 o {@code UserMessage} é uma lista ordenada de
 * {@link MessagePart}s — {@link TextPart} e {@link MediaPart} — e cada provedor converte as partes para o seu formato
 * (bloco {@code image_url} com data URL na OpenAI, {@code image}/{@code document} na Anthropic,
 * {@code inlineData} no Gemini, lista {@code images} em base64 no Ollama).
 * <p>
 * Dois modos de resposta: texto livre ({@code .content()}) ou {@link ComprovanteTransferencia} com
 * {@code .entity(...)}, juntando este módulo com o 4.
 */
@Service
public class MultimodalService {

    static final int MAX_TOKENS = 2048;
    static final int MAX_ANEXOS = 5;

    private static final JsonMapper JSON = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    private final ProvedoresIA provedores;

    public MultimodalService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    public Execucao perguntar(String provedor, String modelo, Pedido pedido) {
        if (pedido.anexos().isEmpty()) {
            throw new IllegalArgumentException(Idioma.t("Escolha uma imagem de exemplo ou envie um arquivo.",
                    "Choose a sample image or upload a file."));
        }
        if (pedido.anexos().size() > MAX_ANEXOS) {
            throw new IllegalArgumentException(Idioma.t("No máximo " + MAX_ANEXOS + " arquivos por pergunta.",
                    "At most " + MAX_ANEXOS + " files per question."));
        }
        List<String> avisos = new ArrayList<>();
        TipoProvedor tipo = provedores.provedor(provedor).map(ProvedorInfo::tipo).orElse(null);
        if (tipo == TipoProvedor.OLLAMA) {
            if (pedido.anexos().stream().anyMatch(a -> !a.imagem())) {
                throw new IllegalArgumentException(Idioma.t(
                        "O Ollama só recebe imagens: o OllamaChatModel manda toda mídia "
                        + "na lista images. Para PDF, use OpenAI, Anthropic ou Gemini.",
                        "Ollama only accepts images: OllamaChatModel sends all media "
                        + "in the images list. For PDF, use OpenAI, Anthropic or Gemini."));
            }
            avisos.add(Idioma.t(
                    "No Ollama, o modelo precisa ter visão (ex.: qwen2.5vl, gemma3, llama3.2-vision). "
                    + "Um modelo só de texto ignora a imagem ou devolve erro.",
                    "On Ollama, the model must have vision (e.g.: qwen2.5vl, gemma3, llama3.2-vision). "
                    + "A text-only model ignores the image or returns an error."));
        }

        Media[] midias = pedido.anexos().stream().map(Anexo::media).toArray(Media[]::new);
        GravadorChatModel gravador = new GravadorChatModel(provedores.chatModel(provedor, modelo));
        ChatClient.CallResponseSpec chamada = ChatClient.builder(gravador).build()
                .prompt()
                .options(provedores.opcoes(provedor, 0.0, MAX_TOKENS))
                .user(u -> u.text(pedido.pergunta()).media(midias))
                .call();

        long inicio = System.nanoTime();
        Object objeto = null;
        String erroConversao = null;
        try {
            if (pedido.modo() == Modo.COMPROVANTE) {
                objeto = chamada.entity(new BeanOutputConverter<>(ComprovanteTransferencia.class));
            } else {
                chamada.chatResponse();
            }
        } catch (RuntimeException e) {
            List<Chamada> feitas = gravador.chamadas();
            if (feitas.isEmpty() || feitas.getLast().resposta() == null) throw e;
            erroConversao = descrever(e);
        }
        long latenciaMs = (System.nanoTime() - inicio) / 1_000_000;

        Chamada feita = gravador.chamadas().getLast();
        ChatResponse resposta = feita.resposta();
        Generation geracao = resposta == null ? null : resposta.getResult();
        Usage uso = resposta == null || resposta.getMetadata() == null ? null : resposta.getMetadata().getUsage();
        List<ParteEnviada> partes = feita.prompt().getInstructions().stream()
                .flatMap(m -> partes(m).stream()).toList();

        return new Execucao(partes,
                geracao == null ? null : geracao.getOutput().getText(),
                geracao == null || geracao.getMetadata() == null ? null : geracao.getMetadata().getFinishReason(),
                objeto, objeto == null ? null : JSON.writeValueAsString(objeto), erroConversao, avisos, latenciaMs,
                uso == null ? null : uso.getPromptTokens(), uso == null ? null : uso.getCompletionTokens(),
                resposta == null || resposta.getMetadata() == null ? null : resposta.getMetadata().getModel());
    }

    /** As partes de uma mensagem como foram enviadas, na ordem: é isso que o provedor converte. */
    private static List<ParteEnviada> partes(Message mensagem) {
        String papel = mensagem.getMessageType().name();
        List<ParteEnviada> partes = new ArrayList<>();
        if (!(mensagem instanceof AbstractMessage comPartes)) {      // getParts() é de AbstractMessage
            partes.add(new ParteEnviada(papel, Idioma.t("texto", "text"), mensagem.getText()));
            return partes;
        }
        for (MessagePart parte : comPartes.getParts()) {
            if (parte instanceof TextPart texto) {
                partes.add(new ParteEnviada(papel, "TextPart", texto.text()));
            } else if (parte instanceof MediaPart midia) {
                Media m = midia.media();
                partes.add(new ParteEnviada(papel, "MediaPart", m.getName() + " · " + m.getMimeType() + " · "
                        + tamanho(m.getDataAsByteArray().length)));
            } else {
                partes.add(new ParteEnviada(papel, parte.getClass().getSimpleName(), ""));
            }
        }
        return partes;
    }

    static String tamanho(long bytes) {
        return bytes < 1024 ? bytes + " B" : bytes < 1024 * 1024 ? (bytes / 1024) + " KB"
                : String.format("%.1f MB", bytes / (1024.0 * 1024));
    }

    private static String descrever(Throwable e) {
        Throwable raiz = e;
        while (raiz.getCause() != null && raiz.getCause() != raiz) raiz = raiz.getCause();
        String mensagem = raiz.getMessage() == null ? "" : raiz.getMessage();
        if (mensagem.length() > 600) mensagem = mensagem.substring(0, 600) + "…";
        return raiz.getClass().getSimpleName() + ": " + mensagem;
    }

    public enum Modo {
        TEXTO("Texto livre — .content()", "Free text — .content()"),
        COMPROVANTE("ComprovanteTransferencia — .entity(...)", "ComprovanteTransferencia (transfer receipt) — .entity(...)");

        private final String descricaoPortugues;
        private final String descricaoIngles;

        Modo(String descricaoPortugues, String descricaoIngles) {
            this.descricaoPortugues = descricaoPortugues;
            this.descricaoIngles = descricaoIngles;
        }

        /** Texto escolhido em tempo de chamada (não na constante do enum). */
        public String descricao() {
            return Idioma.t(descricaoPortugues, descricaoIngles);
        }

        public static Modo de(String nome) {
            return "COMPROVANTE".equals(nome) ? COMPROVANTE : TEXTO;
        }
    }

    /**
     * Um arquivo enviado pela tela ou uma imagem de exemplo. O tipo é descoberto pelos primeiros bytes, não pelo
     * Content-Type do navegador nem pela extensão.
     */
    public record Anexo(String nome, MimeType tipo, byte[] bytes) {

        public static Anexo de(String nome, byte[] bytes) {
            MimeType tipo = detectar(bytes);
            if (tipo == null) {
                throw new IllegalArgumentException(Idioma.t("Formato não aceito: " + nome
                        + ". Envie PNG, JPEG, GIF, WebP ou PDF.",
                        "Unsupported format: " + nome + ". Send PNG, JPEG, GIF, WebP or PDF."));
            }
            return new Anexo(nome == null || nome.isBlank() ? Idioma.t("arquivo", "file") : nome, tipo, bytes);
        }

        boolean imagem() {
            return "image".equals(tipo.getType());
        }

        Media media() {
            return Media.builder().mimeType(tipo).data(bytes).name(nome).build();
        }

        static MimeType detectar(byte[] b) {
            if (b == null || b.length < 12) return null;
            if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return Media.Format.IMAGE_PNG;
            if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return Media.Format.IMAGE_JPEG;
            if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') return Media.Format.IMAGE_GIF;
            if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return Media.Format.IMAGE_WEBP;
            if (b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') return Media.Format.DOC_PDF;
            return null;
        }
    }

    public record Pedido(String pergunta, List<Anexo> anexos, Modo modo) {
        public Pedido {
            pergunta = pergunta == null || pergunta.isBlank()
                    ? Idioma.t("Descreva esta imagem.", "Describe this image.") : pergunta.strip();
            anexos = anexos == null ? List.of() : List.copyOf(anexos);
            modo = modo == null ? Modo.TEXTO : modo;
        }
    }

    /** @param tipo TextPart ou MediaPart */
    public record ParteEnviada(String papel, String tipo, String conteudo) {
    }

    public record Execucao(List<ParteEnviada> partes, String resposta, String motivoFim, Object objeto,
                           String objetoJson, String erroConversao, List<String> avisos, long latenciaMs,
                           Integer tokensPrompt, Integer tokensResposta, String modelo) {
    }
}
