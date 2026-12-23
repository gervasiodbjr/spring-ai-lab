package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.chat.GravadorChatModel.Chamada;
import com.gervasiodbjr.springailab.chat.NotaCorretagem.Operacao;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClient.EntityParamSpec;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.converter.ListOutputConverter;
import org.springframework.ai.converter.MapOutputConverter;
import org.springframework.ai.converter.StructuredOutputConverter;
import org.springframework.ai.model.tool.StructuredOutputChatOptions;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Módulo 4 — Saída estruturada.
 * <p>
 * {@code chatClient.prompt()...call().entity(conversor, spec -> ...)} pede ao modelo um JSON e o converte num objeto
 * Java. O conversor ({@link StructuredOutputConverter}) tem dois papéis: {@code getFormat()} gera as instruções de
 * formato anexadas ao prompt (com o JSON Schema, no caso do {@link BeanOutputConverter}) e {@code convert()} limpa
 * a resposta (tags {@code <think>}, cercas de markdown) e desserializa.
 * <p>
 * Duas opções do {@link EntityParamSpec}, que podem ser combinadas:
 * <ul>
 *     <li>{@code useProviderStructuredOutput()}: em vez de texto no prompt, o schema vai como parâmetro da API do
 *     provedor ({@code response_format} na OpenAI, {@code format} no Ollama...), via
 *     {@link StructuredOutputChatOptions#getOutputSchema()};</li>
 *     <li>{@code validateSchema()}: o {@code StructuredOutputValidationAdvisor} valida o JSON contra o schema e,
 *     se falhar, chama o modelo de novo com o erro anexado (até 3 novas tentativas).</li>
 * </ul>
 * O ChatModel do provedor é embrulhado num {@link GravadorChatModel} para a tela mostrar cada prompt enviado.
 */
@Service
public class SaidaEstruturadaService {

    /** A nota inteira em JSON passa de mil tokens; modelos que "pensam" gastam outro tanto antes. */
    static final int MAX_TOKENS = 4096;

    /** Instrução de sistema, em método: o idioma é escolhido por requisição. */
    static String system() {
        return Idioma.t("""
                Você extrai dados de documentos da Lab DTVM, uma administradora de fundos fictícia.
                Use somente o que está no documento. Valores em reais com ponto decimal, datas no formato ISO.""",
                """
                You extract data from documents of Lab DTVM, a fictitious fund administrator.
                Use only what is in the document. Values in reais with a decimal point, dates in ISO format.""");
    }

    private static final JsonMapper JSON = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    private final ProvedoresIA provedores;

    public SaidaEstruturadaService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    /** O schema e as instruções de formato que o conversor do alvo gera, sem chamar o modelo. */
    public Previa previa(Alvo alvo) {
        StructuredOutputConverter<?> conversor = alvo.conversor();
        return new Previa(alvo, conversor.getClass().getSimpleName(), conversor.getJsonSchema(),
                conversor.getFormat());
    }

    public Execucao extrair(String provedor, String modelo, Pedido pedido) {
        Alvo alvo = pedido.alvo();
        StructuredOutputConverter<?> conversor = alvo.conversor();
        List<String> avisos = new ArrayList<>();

        boolean temSchema = StringUtils.hasText(conversor.getJsonSchema());
        boolean validar = pedido.validar() && temSchema;
        if (pedido.validar() && !temSchema) {
            avisos.add(Idioma.t(
                    conversor.getClass().getSimpleName() + " não tem JSON Schema: validateSchema() foi ignorado "
                    + "(o StructuredOutputValidationAdvisor não teria contra o que validar).",
                    conversor.getClass().getSimpleName() + " has no JSON Schema: validateSchema() was ignored "
                    + "(the StructuredOutputValidationAdvisor would have nothing to validate against)."));
        }
        if (pedido.nativo() && !temSchema) {
            avisos.add(Idioma.t(
                    "Sem JSON Schema, useProviderStructuredOutput() não tem o que mandar ao provedor: "
                    + "o ChatClient volta a anexar as instruções de formato ao prompt.",
                    "Without a JSON Schema, useProviderStructuredOutput() has nothing to send to the provider: "
                    + "the ChatClient goes back to appending the format instructions to the prompt."));
        }
        Consumer<EntityParamSpec> opcoes = spec -> {
            if (pedido.nativo()) spec.useProviderStructuredOutput();
            if (validar) spec.validateSchema();
        };

        GravadorChatModel gravador = new GravadorChatModel(provedores.chatModel(provedor, modelo));
        ChatClient.CallResponseSpec chamada = ChatClient.builder(gravador).build()
                .prompt()
                .options(provedores.opcoes(provedor, 0.0, MAX_TOKENS))
                .system(system())
                .user(pedido.textoDoUsuario())   // sem params: o texto não passa pelo template (pode ter chaves)
                .call();

        long inicio = System.nanoTime();
        Object objeto = null;
        String erroConversao = null;
        try {
            objeto = chamada.entity(conversor, opcoes);
        } catch (RuntimeException e) {
            List<Chamada> feitas = gravador.chamadas();
            if (feitas.isEmpty() || feitas.getLast().resposta() == null) {
                throw e;                                  // a chamada ao modelo falhou: o controller mostra o erro
            }
            erroConversao = descrever(e);                // o modelo respondeu, mas a resposta não converteu
        }
        long latenciaMs = (System.nanoTime() - inicio) / 1_000_000;

        List<Tentativa> tentativas = gravador.chamadas().stream().map(SaidaEstruturadaService::tentativa).toList();
        if (tentativas.size() > 1) {
            avisos.add(Idioma.t(
                    "O StructuredOutputValidationAdvisor rejeitou " + (tentativas.size() - 1)
                    + " resposta(s) e pediu de novo, com o erro de validação anexado à mensagem do usuário.",
                    "The StructuredOutputValidationAdvisor rejected " + (tentativas.size() - 1)
                    + " response(s) and asked again, with the validation error appended to the user message."));
        }
        Integer tokensPrompt = somar(gravador.chamadas(), true);
        Integer tokensResposta = somar(gravador.chamadas(), false);
        String modeloUsado = gravador.chamadas().stream().map(Chamada::resposta)
                .filter(r -> r != null && r.getMetadata() != null).map(r -> r.getMetadata().getModel())
                .reduce((a, b) -> b).orElse(null);

        List<NotaCorretagem.Conferencia> conferencias = objeto instanceof NotaCorretagem nota ? nota.conferir()
                : List.of();
        return new Execucao(alvo, tentativas, objeto, objeto == null ? null : objeto.getClass().getName(),
                objeto == null ? null : json(objeto), objeto == null ? null : String.valueOf(objeto),
                erroConversao, conferencias, avisos, latenciaMs, tokensPrompt, tokensResposta, modeloUsado);
    }

    private static Tentativa tentativa(Chamada chamada) {
        List<MensagemEnviada> mensagens = chamada.prompt().getInstructions().stream()
                .map(MensagemEnviada::de).toList();
        String schemaNativo = chamada.prompt().getOptions() instanceof StructuredOutputChatOptions opcoes
                              && StringUtils.hasText(opcoes.getOutputSchema()) ? opcoes.getOutputSchema() : null;
        ChatResponse resposta = chamada.resposta();
        Generation geracao = resposta == null ? null : resposta.getResult();
        String texto = geracao == null ? null : geracao.getOutput().getText();
        String motivoFim = geracao == null || geracao.getMetadata() == null ? null
                : geracao.getMetadata().getFinishReason();
        return new Tentativa(mensagens, schemaNativo, texto, jsonFormatado(texto), motivoFim, chamada.latenciaMs());
    }

    private static Integer somar(List<Chamada> chamadas, boolean prompt) {
        Integer total = null;
        for (Chamada chamada : chamadas) {
            ChatResponse resposta = chamada.resposta();
            Usage uso = resposta == null || resposta.getMetadata() == null ? null : resposta.getMetadata().getUsage();
            Integer parte = uso == null ? null : prompt ? uso.getPromptTokens() : uso.getCompletionTokens();
            if (parte != null) total = (total == null ? 0 : total) + parte;
        }
        return total;
    }

    private static String json(Object objeto) {
        try {
            return JSON.writeValueAsString(objeto);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** A resposta bruta indentada, quando ela é JSON puro; senão, nula (a tela mostra o texto como veio). */
    private static String jsonFormatado(String texto) {
        if (texto == null || texto.isBlank()) return null;
        try {
            return JSON.writeValueAsString(JSON.readTree(texto.strip()));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String descrever(Throwable e) {
        Throwable raiz = e;
        while (raiz.getCause() != null && raiz.getCause() != raiz) raiz = raiz.getCause();
        String mensagem = raiz.getMessage() == null ? "" : raiz.getMessage();
        if (mensagem.length() > 600) mensagem = mensagem.substring(0, 600) + "…";
        return raiz.getClass().getSimpleName() + ": " + mensagem;
    }

    /** Para que tipo Java a resposta é convertida, e com qual conversor. */
    public enum Alvo {
        NOTA("NotaCorretagem", "record com records aninhados, enums, LocalDate e BigDecimal",
                "record with nested records, enums, LocalDate and BigDecimal",
                () -> new BeanOutputConverter<>(NotaCorretagem.class)),
        OPERACOES("List<Operacao>", "tipo genérico: precisa de ParameterizedTypeReference",
                "generic type: needs a ParameterizedTypeReference",
                () -> new BeanOutputConverter<>(new ParameterizedTypeReference<List<Operacao>>() {
                })),
        MAPA("Map<String, Object>", "sem classe: MapOutputConverter, sem JSON Schema",
                "no class: MapOutputConverter, no JSON Schema",
                MapOutputConverter::new),
        LISTA("List<String>", "valores separados por vírgula: ListOutputConverter, sem JSON",
                "comma-separated values: ListOutputConverter, no JSON",
                ListOutputConverter::new);

        private final String tipo;
        private final String descricaoPortugues;
        private final String descricaoIngles;
        private final Supplier<StructuredOutputConverter<?>> fabrica;

        Alvo(String tipo, String descricaoPortugues, String descricaoIngles,
             Supplier<StructuredOutputConverter<?>> fabrica) {
            this.tipo = tipo;
            this.descricaoPortugues = descricaoPortugues;
            this.descricaoIngles = descricaoIngles;
            this.fabrica = fabrica;
        }

        public String tipo() {
            return tipo;
        }

        /** Texto escolhido em tempo de chamada (não na constante do enum). */
        public String descricao() {
            return Idioma.t(descricaoPortugues, descricaoIngles);
        }

        /** Um conversor novo: o BeanOutputConverter gera o schema no construtor. */
        public StructuredOutputConverter<?> conversor() {
            return fabrica.get();
        }

        public static Alvo de(String nome) {
            for (Alvo alvo : values()) {
                if (alvo.name().equals(nome)) return alvo;
            }
            return NOTA;
        }
    }

    /**
     * O que a tela manda.
     *
     * @param nativo  {@code useProviderStructuredOutput()}: schema como parâmetro da API, não como texto no prompt
     * @param validar {@code validateSchema()}: valida contra o schema e pede de novo se falhar
     */
    public record Pedido(String instrucao, String documento, Alvo alvo, boolean nativo, boolean validar) {

        public Pedido {
            instrucao = instrucao == null ? "" : instrucao.strip();
            documento = documento == null ? "" : documento.strip();
            alvo = alvo == null ? Alvo.NOTA : alvo;
        }

        String textoDoUsuario() {
            return documento.isEmpty() ? instrucao : instrucao + "\n\n---\n" + documento + "\n---";
        }
    }

    public record Previa(Alvo alvo, String conversor, String jsonSchema, String instrucoesFormato) {
    }

    public record MensagemEnviada(String papel, String texto) {
        static MensagemEnviada de(Message mensagem) {
            return new MensagemEnviada(mensagem.getMessageType().name(), mensagem.getText());
        }
    }

    /**
     * Uma chamada ao modelo (há mais de uma quando a validação pede de novo).
     *
     * @param schemaNativo  o {@code outputSchema} das opções, quando foi como parâmetro da API
     * @param respostaJson  a resposta indentada, se ela for JSON puro
     */
    public record Tentativa(List<MensagemEnviada> mensagens, String schemaNativo, String resposta,
                            String respostaJson, String motivoFim, long latenciaMs) {
    }

    /**
     * @param objeto        o objeto convertido, ou nulo se a conversão falhou
     * @param objetoJson    o objeto serializado de volta pelo Jackson (mostra o que de fato ficou no objeto)
     * @param conferencias  contas da nota refeitas em Java (só para {@link Alvo#NOTA})
     */
    public record Execucao(Alvo alvo, List<Tentativa> tentativas, Object objeto, String tipoJava, String objetoJson,
                           String objetoToString, String erroConversao, List<NotaCorretagem.Conferencia> conferencias,
                           List<String> avisos, long latenciaMs, Integer tokensPrompt, Integer tokensResposta,
                           String modelo) {
    }
}
