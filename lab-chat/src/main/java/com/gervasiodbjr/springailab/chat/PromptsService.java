package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.chat.prompt.SystemPromptTemplate;
import org.springframework.ai.template.TemplateRenderer;
import org.springframework.ai.template.ValidationMode;
import org.springframework.ai.template.st.StTemplateRenderer;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Módulo 3 — Prompts e templates.
 * <p>
 * Dois caminhos para o mesmo resultado:
 * <ul>
 *     <li>{@link #renderizar}: {@link PromptTemplate} e {@link SystemPromptTemplate} montam as mensagens sem chamar o
 *     modelo. Serve para ver o texto final e os erros de template de graça;</li>
 *     <li>{@link #executar}: a API fluente do {@link ChatClient} ({@code .system(s -> s.text(..).params(..))},
 *     {@code .user(u -> u.text(..).params(..))}) renderiza os mesmos templates e chama o modelo.</li>
 * </ul>
 * Os dois usam o mesmo {@link TemplateRenderer} (StringTemplate), com o delimitador escolhido na tela e
 * {@link ValidationMode#THROW}: variável sem valor vira erro antes de gastar uma chamada.
 */
@Service
public class PromptsService {

    /** Limite de resposta fixo: alto o bastante para modelos que "pensam" antes de responder. */
    static final int MAX_TOKENS = 1024;

    private final ProvedoresIA provedores;

    public PromptsService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    /** Monta as mensagens que iriam para o modelo, sem chamá-lo. */
    public Renderizacao renderizar(Pedido pedido) {
        TemplateRenderer renderer = pedido.delimitador().renderer();
        Map<String, Object> variaveis = pedido.variaveis();
        List<MensagemRenderizada> mensagens = new ArrayList<>();

        if (pedido.tudoNoUser()) {
            Message user = PromptTemplate.builder().template(pedido.juntarNoUser()).renderer(renderer).build()
                    .createMessage(variaveis);
            mensagens.add(MensagemRenderizada.de(user));
        } else {
            if (pedido.temSystem()) {
                Message system = SystemPromptTemplate.builder().template(pedido.system()).renderer(renderer).build()
                        .createMessage(variaveis);
                mensagens.add(MensagemRenderizada.de(system));
            }
            Message user = PromptTemplate.builder().template(pedido.user()).renderer(renderer).build()
                    .createMessage(variaveis);
            mensagens.add(MensagemRenderizada.de(user));
        }
        return new Renderizacao(mensagens);
    }

    /** Renderiza (para validar e mostrar) e chama o modelo com a API fluente do ChatClient. */
    public Execucao executar(String provedor, String modelo, Pedido pedido) {
        Renderizacao renderizacao = renderizar(pedido);   // template inválido para aqui, sem gastar a chamada
        Map<String, Object> variaveis = pedido.variaveis();

        ChatClient.ChatClientRequestSpec spec = provedores.chatClientBuilder(provedor, modelo).build()
                .prompt()
                .options(provedores.opcoes(provedor, null, MAX_TOKENS))
                .templateRenderer(pedido.delimitador().renderer());

        if (pedido.tudoNoUser()) {
            String texto = pedido.juntarNoUser();
            spec = spec.user(u -> comParametros(u.text(texto), variaveis));
        } else {
            if (pedido.temSystem()) {
                spec = spec.system(s -> {
                    s.text(pedido.system());
                    if (!variaveis.isEmpty()) s.params(variaveis);
                });
            }
            spec = spec.user(u -> comParametros(u.text(pedido.user()), variaveis));
        }

        long inicio = System.nanoTime();
        ChatResponse resposta = spec.call().chatResponse();
        return new Execucao(renderizacao, RespostaChat.de(resposta, (System.nanoTime() - inicio) / 1_000_000));
    }

    private static void comParametros(ChatClient.PromptUserSpec user, Map<String, Object> variaveis) {
        if (!variaveis.isEmpty()) user.params(variaveis);
    }

    /** Delimitadores das variáveis. O padrão do Spring AI é {@code {variavel}}. */
    public enum Delimitador {
        CHAVES('{', '}'),
        ANGULARES('<', '>');

        private final char inicio;
        private final char fim;

        Delimitador(char inicio, char fim) {
            this.inicio = inicio;
            this.fim = fim;
        }

        public String exemplo() {
            return inicio + "variavel" + fim;
        }

        public TemplateRenderer renderer() {
            return StTemplateRenderer.builder()
                    .startDelimiterToken(inicio)
                    .endDelimiterToken(fim)
                    .validationMode(ValidationMode.THROW)
                    .build();
        }
    }

    /**
     * O que a tela manda.
     *
     * @param tudoNoUser true junta o system no começo da mensagem de usuário (não envia mensagem de sistema)
     */
    public record Pedido(String system, String user, Map<String, Object> variaveis, Delimitador delimitador,
                         boolean tudoNoUser) {

        public Pedido {
            system = system == null ? "" : system;
            user = user == null ? "" : user;
            variaveis = variaveis == null ? Map.of() : new LinkedHashMap<>(variaveis);
            delimitador = delimitador == null ? Delimitador.CHAVES : delimitador;
        }

        boolean temSystem() {
            return !system.isBlank();
        }

        String juntarNoUser() {
            return temSystem() ? system.strip() + "\n\n" + user : user;
        }
    }

    /** Uma mensagem já renderizada: papel (SYSTEM, USER) e texto final. */
    public record MensagemRenderizada(String papel, String texto) {
        static MensagemRenderizada de(Message mensagem) {
            return new MensagemRenderizada(mensagem.getMessageType().name(), mensagem.getText());
        }
    }

    public record Renderizacao(List<MensagemRenderizada> mensagens) {
    }

    public record Execucao(Renderizacao renderizacao, RespostaChat resposta) {
    }
}
