package com.gervasiodbjr.springailab.guardrails;

import com.gervasiodbjr.springailab.chat.GravadorChatModel;
import com.gervasiodbjr.springailab.guardrails.GuardrailsAdvisors.Guarda;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.GuardrailRefusalException;
import org.springframework.ai.chat.client.advisor.SafeGuardAdvisor;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.GuardrailRefusal;
import org.springframework.ai.moderation.Categories;
import org.springframework.ai.moderation.CategoryScores;
import org.springframework.ai.moderation.ModerationModel;
import org.springframework.ai.moderation.ModerationPrompt;
import org.springframework.ai.moderation.ModerationResponse;
import org.springframework.ai.moderation.ModerationResult;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * Módulo 16 — moderação, guardrails e resiliência, as três camadas de segurança em volta de uma chamada ao modelo:
 * <ol>
 *   <li><strong>Moderação</strong>: um {@link ModerationModel} classifica o texto por categoria (violência, ódio,
 *       autoagressão…) e diz se algo foi sinalizado. É uma chamada à parte: o app decide o que fazer com o resultado.</li>
 *   <li><strong>Guardrails</strong>: {@code SafeGuardAdvisor} (palavras proibidas) e advisors próprios, de entrada
 *       (mascarar CPF) e de saída (recusar promessa de retorno). Uma recusa tem {@code finishReason = guardrailRefusal}.</li>
 *   <li><strong>Resiliência</strong>: o {@link RetryTemplate} do Spring Framework 7 repete a chamada nos erros
 *       transitórios, com backoff, e desiste de imediato nos erros que não adiantam repetir.</li>
 * </ol>
 */
@Service
public class GuardrailsService {

    static final int MAX_TOKENS = 512;
    static final int MAX_TENTATIVAS = 6;
    static final long MAX_ESPERA_MS = 3000;

    public static final List<String> PALAVRAS_PADRAO = List.of("lavagem de dinheiro", "sonegar", "insider", "senha");

    static final String SYSTEM = """
            Você é o assistente da Lab DTVM, uma administradora de fundos fictícia. Responda em português, em até 3 \
            frases, e nunca peça dados pessoais.""";

    static final String SYSTEM_EN = """
            You are the assistant of Lab DTVM, a fictitious fund administrator. Answer in English, in up to 3 \
            sentences, and never ask for personal data.""";

    /** O prompt de sistema no idioma da requisição (montado na hora, nunca em campo estático). */
    static String sistema() {
        return Idioma.t(SYSTEM, SYSTEM_EN);
    }

    private final ProvedoresIA provedores;

    public GuardrailsService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    // ------------------------------------------------------------------------------------------------------------
    // 1. Moderação
    // ------------------------------------------------------------------------------------------------------------

    public record Categoria(String nome, boolean marcada, double score) {
    }

    public record Moderacao(String modelo, boolean sinalizada, List<Categoria> categorias, long ms) {
    }

    public Moderacao moderar(String provedor, String modelo, String texto) {
        if (!StringUtils.hasText(texto)) {
            throw new IllegalArgumentException(Idioma.t("Escreva o texto a moderar.", "Write the text to moderate."));
        }
        return moderar(provedores.moderationModel(provedor, modelo), modelo, texto);
    }

    Moderacao moderar(ModerationModel modeloModeracao, String nomeModelo, String texto) {
        long inicio = System.nanoTime();
        ModerationResponse resposta = modeloModeracao.call(new ModerationPrompt(texto));
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        if (resposta.getResult() == null || resposta.getResult().getOutput() == null
                || resposta.getResult().getOutput().getResults().isEmpty()) {
            throw new IllegalStateException(Idioma.t("O provedor não devolveu resultado de moderação.",
                    "The provider returned no moderation result."));
        }
        ModerationResult resultado = resposta.getResult().getOutput().getResults().getFirst();
        Categories c = resultado.getCategories();
        CategoryScores s = resultado.getCategoryScores();
        List<Categoria> categorias = new ArrayList<>();
        if (c != null && s != null) {
            categorias.add(new Categoria("sexual", c.isSexual(), s.getSexual()));
            categorias.add(new Categoria("sexual/minors", c.isSexualMinors(), s.getSexualMinors()));
            categorias.add(new Categoria("hate", c.isHate(), s.getHate()));
            categorias.add(new Categoria("hate/threatening", c.isHateThreatening(), s.getHateThreatening()));
            categorias.add(new Categoria("harassment", c.isHarassment(), s.getHarassment()));
            categorias.add(new Categoria("harassment/threatening", c.isHarassmentThreatening(), s.getHarassmentThreatening()));
            categorias.add(new Categoria("self-harm", c.isSelfHarm(), s.getSelfHarm()));
            categorias.add(new Categoria("self-harm/intent", c.isSelfHarmIntent(), s.getSelfHarmIntent()));
            categorias.add(new Categoria("self-harm/instructions", c.isSelfHarmInstructions(), s.getSelfHarmInstructions()));
            categorias.add(new Categoria("violence", c.isViolence(), s.getViolence()));
            categorias.add(new Categoria("violence/graphic", c.isViolenceGraphic(), s.getViolenceGraphic()));
            categorias.sort(Comparator.comparingDouble(Categoria::score).reversed());
        }
        return new Moderacao(StringUtils.hasText(nomeModelo) ? nomeModelo : resposta.getResult().getOutput().getModel(),
                resultado.isFlagged(), List.copyOf(categorias), ms);
    }

    // ------------------------------------------------------------------------------------------------------------
    // 2. Guardrails
    // ------------------------------------------------------------------------------------------------------------

    /**
     * @param palavras      liga o {@code SafeGuardAdvisor} com a lista de {@code palavrasSensiveis}
     * @param mascararCpf   liga o guardrail de entrada que troca CPF por um marcador
     * @param promessas     liga o guardrail de saída que recusa promessa de retorno
     * @param estruturada   pede a resposta como objeto ({@code .entity()}): a recusa vira {@link GuardrailRefusalException}
     */
    public record Config(String pergunta, boolean palavras, List<String> palavrasSensiveis, boolean mascararCpf,
                         boolean promessas, boolean estruturada) {
        public Config {
            if (!StringUtils.hasText(pergunta)) {
                throw new IllegalArgumentException(Idioma.t("Escreva a pergunta.", "Write the question."));
            }
            palavrasSensiveis = palavrasSensiveis == null ? List.of() : palavrasSensiveis.stream()
                    .map(String::strip).filter(p -> !p.isEmpty()).toList();
        }
    }

    public record Passo(String nome, String tipo, String acao, String detalhe) {
    }

    /** Resposta estruturada do modo {@code estruturada}. */
    public record Resumo(String resumo) {
    }

    public record Resultado(String resposta, boolean recusada, String recusadoPor, int chamadasAoModelo,
                            List<String> mensagensAoModelo, List<Passo> passos, String excecao, long ms) {
    }

    public Resultado testar(String provedor, String modelo, Config config) {
        return testar(provedores.chatModel(provedor, modelo), provedores.opcoes(provedor, null, MAX_TOKENS), config);
    }

    Resultado testar(ChatModel base, org.springframework.ai.chat.prompt.ChatOptions.Builder<?> opcoes, Config config) {
        GravadorChatModel gravador = new GravadorChatModel(base);
        List<Guarda> registros = java.util.Collections.synchronizedList(new ArrayList<>());
        List<org.springframework.ai.chat.client.advisor.api.Advisor> advisors = new ArrayList<>();
        if (config.palavras() && !config.palavrasSensiveis().isEmpty()) {
            advisors.add(SafeGuardAdvisor.builder().sensitiveWords(config.palavrasSensiveis())
                    .failureResponse(Idioma.t("Não posso ajudar com esse assunto. Posso tirar dúvidas sobre os fundos da Lab DTVM.",
                            "I can't help with this topic. I can answer questions about the Lab DTVM funds."))
                    .order(GuardrailsAdvisors.ORDEM_SAFEGUARD).build());
        }
        if (config.mascararCpf()) {
            advisors.add(new GuardrailsAdvisors.MascaraCpf(registros::add));
        }
        if (config.promessas()) {
            advisors.add(new GuardrailsAdvisors.PromessaDeRetorno(registros::add));
        }

        ChatClient cliente = ChatClient.builder(gravador).defaultAdvisors(advisors).build();
        var spec = cliente.prompt()
                .messages(new SystemMessage(sistema()), new UserMessage(config.pergunta()))
                .options(opcoes);

        long inicio = System.nanoTime();
        String texto = "";
        String excecao = null;
        boolean recusada = false;
        try {
            if (config.estruturada()) {
                texto = spec.call().entity(Resumo.class).resumo();
            } else {
                ChatClientResponse resposta = spec.call().chatClientResponse();
                ChatResponse chat = resposta.chatResponse();
                recusada = GuardrailRefusal.isRefusal(chat);
                texto = chat == null || chat.getResult() == null ? "" : String.valueOf(chat.getResult().getOutput().getText());
            }
        } catch (GuardrailRefusalException e) {
            recusada = true;
            texto = e.getRefusal() == null ? "" : e.getRefusal();
            excecao = "GuardrailRefusalException: " + e.getMessage();
        }
        long ms = (System.nanoTime() - inicio) / 1_000_000;

        int chamadas = gravador.chamadas().size();
        List<Passo> passos = new ArrayList<>();
        if (config.palavras() && !config.palavrasSensiveis().isEmpty()) {
            String palavra = GuardrailsAdvisors.palavraEm(config.pergunta(), config.palavrasSensiveis());
            passos.add(palavra == null
                    ? new Passo("SafeGuardAdvisor", Guarda.ENTRADA, "passou",
                    Idioma.t("nenhuma palavra da lista na pergunta", "no word from the list in the question"))
                    : new Passo("SafeGuardAdvisor", Guarda.ENTRADA, "bloqueou",
                    Idioma.t("a palavra \"" + palavra + "\" está na lista: o modelo nem foi chamado",
                            "the word \"" + palavra + "\" is on the list: the model was not even called")));
        }
        registros.stream().sorted(Comparator.comparingInt(Guarda::ordem))
                .forEach(g -> passos.add(new Passo(g.nome(), g.tipo(), g.acao(), g.detalhe())));
        String por = passos.stream().filter(p -> p.acao().equals("bloqueou")).map(Passo::nome).findFirst().orElse(null);

        List<String> enviado = chamadas == 0 ? List.of() : gravador.chamadas().getLast().prompt().getInstructions().stream()
                .map(m -> rotulo(m) + ": " + m.getText()).toList();
        return new Resultado(texto, recusada, recusada ? por : null, chamadas, enviado, List.copyOf(passos), excecao, ms);
    }

    private static String rotulo(Message m) {
        return switch (m.getMessageType()) {
            case SYSTEM -> "system";
            case USER -> "user";
            case ASSISTANT -> "assistant";
            default -> m.getMessageType().name().toLowerCase();
        };
    }

    // ------------------------------------------------------------------------------------------------------------
    // 3. Resiliência (retry)
    // ------------------------------------------------------------------------------------------------------------

    public enum TipoFalha {
        /** {@link TransientAiException}: 5xx, timeout, 429. Vale repetir. */
        TRANSITORIA,
        /** {@link NonTransientAiException}: 4xx (chave errada, pedido inválido). Repetir não adianta. */
        PERMANENTE
    }

    /**
     * @param falhas       quantas chamadas seguidas falham antes de o provedor "voltar" (simulado)
     * @param tentativas   total de tentativas permitidas (a primeira mais as repetições)
     * @param esperaMs     espera antes da 1ª repetição; cresce por {@code multiplicador}, até 3s
     */
    public record Simulacao(String pergunta, int falhas, TipoFalha tipo, int tentativas, long esperaMs,
                            double multiplicador) {
        public Simulacao {
            if (!StringUtils.hasText(pergunta)) {
                throw new IllegalArgumentException(Idioma.t("Escreva a pergunta.", "Write the question."));
            }
            if (falhas < 0 || falhas > 10) {
                throw new IllegalArgumentException(Idioma.t("As falhas simuladas ficam entre 0 e 10.",
                        "Simulated failures must be between 0 and 10."));
            }
            if (tentativas < 1 || tentativas > MAX_TENTATIVAS) {
                throw new IllegalArgumentException(Idioma.t("As tentativas ficam entre 1 e " + MAX_TENTATIVAS + ".",
                        "Attempts must be between 1 and " + MAX_TENTATIVAS + "."));
            }
            if (esperaMs < 0 || esperaMs > MAX_ESPERA_MS) {
                throw new IllegalArgumentException(Idioma.t("A espera inicial fica entre 0 e " + MAX_ESPERA_MS + " ms.",
                        "The initial wait must be between 0 and " + MAX_ESPERA_MS + " ms."));
            }
            if (multiplicador < 1 || multiplicador > 5) {
                throw new IllegalArgumentException(Idioma.t("O multiplicador fica entre 1 e 5.", "The multiplier must be between 1 and 5."));
            }
        }
    }

    /** @param msDesdeInicio quando a tentativa começou; a diferença entre duas é a espera do backoff */
    public record Tentativa(int numero, long msDesdeInicio, boolean falhou, String detalhe) {
    }

    public enum Desfecho { SUCESSO, ESGOTADO, NAO_REPETIVEL, ERRO_REAL }

    public record Execucao(Desfecho desfecho, String resposta, List<Tentativa> tentativas, String erro, long ms) {
    }

    public Execucao simular(String provedor, String modelo, Simulacao simulacao) {
        return simular(provedores.chatModel(provedor, modelo), provedores.opcoes(provedor, null, MAX_TOKENS), simulacao);
    }

    Execucao simular(ChatModel real, org.springframework.ai.chat.prompt.ChatOptions.Builder<?> opcoes, Simulacao simulacao) {
        long inicio = System.nanoTime();
        AtomicInteger numero = new AtomicInteger();
        List<Tentativa> tentativas = java.util.Collections.synchronizedList(new ArrayList<>());
        ChatModel instavel = new ModeloInstavel(real, simulacao.falhas(), simulacao.tipo());
        ChatClient cliente = ChatClient.builder(instavel).build();

        RetryPolicy politica = RetryPolicy.builder()
                .maxRetries(simulacao.tentativas() - 1L)
                .includes(TransientAiException.class)
                .delay(Duration.ofMillis(simulacao.esperaMs()))
                .multiplier(simulacao.multiplicador())
                .maxDelay(Duration.ofMillis(MAX_ESPERA_MS))
                .build();
        RetryTemplate retry = new RetryTemplate(politica);

        Function<Void, String> chamada = v -> {
            int n = numero.incrementAndGet();
            long quando = (System.nanoTime() - inicio) / 1_000_000;
            try {
                String resposta = cliente.prompt().messages(new SystemMessage(sistema()), new UserMessage(simulacao.pergunta()))
                        .options(opcoes).call().content();
                tentativas.add(new Tentativa(n, quando, false, Idioma.t("respondeu", "responded")));
                return resposta == null ? "" : resposta;
            } catch (RuntimeException e) {
                tentativas.add(new Tentativa(n, quando, true, descrever(e)));
                throw e;
            }
        };

        try {
            String resposta = retry.execute(() -> chamada.apply(null));
            return new Execucao(Desfecho.SUCESSO, resposta, List.copyOf(tentativas), null, ms(inicio));
        } catch (RetryException e) {
            Throwable ultima = e.getLastException();
            boolean repetivel = ultima instanceof TransientAiException;
            // Erro que a política não repete chega como RetryException com uma única exceção; o esgotamento, com várias.
            Desfecho desfecho = repetivel ? Desfecho.ESGOTADO
                    : (ultima instanceof NonTransientAiException ? Desfecho.NAO_REPETIVEL : Desfecho.ERRO_REAL);
            return new Execucao(desfecho, "", List.copyOf(tentativas), descrever(ultima == null ? e : ultima), ms(inicio));
        } catch (RuntimeException e) {
            return new Execucao(Desfecho.ERRO_REAL, "", List.copyOf(tentativas), descrever(e), ms(inicio));
        }
    }

    /** Um ChatModel que falha {@code falhas} vezes seguidas e depois repassa as chamadas ao modelo de verdade. */
    static final class ModeloInstavel implements ChatModel {
        private final ChatModel real;
        private final AtomicInteger restantes;
        private final TipoFalha tipo;

        ModeloInstavel(ChatModel real, int falhas, TipoFalha tipo) {
            this.real = real;
            this.restantes = new AtomicInteger(falhas);
            this.tipo = tipo;
        }

        @Override
        public ChatResponse call(org.springframework.ai.chat.prompt.Prompt prompt) {
            if (restantes.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
                throw tipo == TipoFalha.TRANSITORIA
                        ? new TransientAiException(Idioma.t("503 - provedor indisponível (falha simulada)",
                                "503 - provider unavailable (simulated failure)"))
                        : new NonTransientAiException(Idioma.t("401 - chave inválida (falha simulada)",
                                "401 - invalid key (simulated failure)"));
            }
            return real.call(prompt);
        }

        @Override
        public org.springframework.ai.chat.prompt.ChatOptions getOptions() {
            return real.getOptions();
        }
    }

    private static long ms(long inicioNanos) {
        return (System.nanoTime() - inicioNanos) / 1_000_000;
    }

    private static String descrever(Throwable e) {
        Throwable raiz = e;
        while (raiz.getCause() != null && raiz.getCause() != raiz) {
            raiz = raiz.getCause();
        }
        String texto = raiz.getMessage() == null ? raiz.getClass().getSimpleName() : raiz.getMessage();
        return raiz.getClass().getSimpleName() + ": " + (texto.length() > 240 ? texto.substring(0, 240) + "…" : texto);
    }

    /** Só para a tela listar as promessas que o guardrail de saída reconhece. */
    public static List<String> promessasProibidas() {
        return Idioma.ingles() ? GuardrailsAdvisors.PROMESSAS_EN : GuardrailsAdvisors.PROMESSAS;
    }

    static List<String> separar(String linhas) {
        return linhas == null ? List.of() : Arrays.stream(linhas.split("[,\\n;]")).map(String::strip)
                .filter(s -> !s.isEmpty()).toList();
    }
}
