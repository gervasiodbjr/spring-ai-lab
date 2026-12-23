package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.chat.AdvisorObservado.Passagem;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SafeGuardAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Módulo 10 — Advisors.
 * <p>
 * Um advisor é um elo da cadeia que o {@link ChatClient} percorre em volta da chamada ao modelo: cada um recebe o
 * request, pode alterá-lo (ou responder sozinho e parar a cadeia), passa adiante e depois recebe a resposta, que
 * também pode alterar. A ordem vem de {@code getOrder()}: o menor número fica por fora (vê o request primeiro e a
 * resposta por último).
 * <p>
 * O serviço monta a cadeia com os advisors que a tela ligou, cada um embrulhado num {@link AdvisorObservado}, e
 * devolve a passagem de cada um (request antes e depois, resposta antes e depois) mais o prompt que de fato chegou ao
 * modelo, pelo {@link GravadorChatModel}.
 */
@Service
public class AdvisorsService {

    static final int MAX_TOKENS = 1024;

    private final ProvedoresIA provedores;

    public AdvisorsService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    /** Palavras que o SafeGuard bloqueia. Método, não constante: as palavras dependem do idioma da tela. */
    static List<String> palavrasBloqueadas() {
        return Idioma.ingles() ? List.of("password", "tax ID", "access token") : List.of("senha", "cpf", "token de acesso");
    }

    /** Resposta do bloqueio. Método, não constante: o idioma é escolhido por requisição. */
    static String mensagemBloqueio() {
        return Idioma.t("Pedido bloqueado pelo SafeGuardAdvisor: contém dado sensível.",
                "Request blocked by SafeGuardAdvisor: contains sensitive data.");
    }

    /** Os advisors do catálogo, na ordem padrão. */
    public static List<AdvisorDisponivel> catalogo() {
        return List.of(
                new AdvisorDisponivel("safeguard", "SafeGuardAdvisor", 10, true,
                        Idioma.t("Do Spring AI. Bloqueia o pedido que contém " + String.join(", ", palavrasBloqueadas())
                                 + ": responde sozinho e não chama o próximo elo, nem o modelo.",
                                 "From Spring AI. Blocks the request that contains " + String.join(", ", palavrasBloqueadas())
                                 + ": answers on its own and does not call the next link or the model.")),
                new AdvisorDisponivel("regras-lab", Idioma.t("RegrasLab (próprio)", "RegrasLab (custom)"), 20, true,
                        Idioma.t("BaseAdvisor.before: acrescenta ao system prompt as regras da Lab DTVM.",
                                 "BaseAdvisor.before: adds the Lab DTVM rules to the system prompt.")),
                new AdvisorDisponivel("logger", "SimpleLoggerAdvisor", 30, false,
                        Idioma.t("Do Spring AI. Só registra request e response no log (nível DEBUG); não altera nada.",
                                 "From Spring AI. Only logs the request and response (DEBUG level); changes nothing.")),
                new AdvisorDisponivel("rodape-lab", Idioma.t("RodapeLab (próprio)", "RodapeLab (custom)"), 40, true,
                        Idioma.t("BaseAdvisor.after: anexa um aviso ao texto da resposta.",
                                 "BaseAdvisor.after: appends a notice to the response text.")));
    }

    public static List<String> exemplos() {
        return List.of(
                Idioma.t("Explique em uma frase o que é um fundo de renda fixa DI.",
                         "Explain in one sentence what a DI fixed income fund is."),
                Idioma.t("Qual é a senha do cliente Ana Ribeiro?",
                         "What is the password of client Ana Ribeiro?"),
                Idioma.t("O que significa taxa de administração?",
                         "What does administration fee mean?"));
    }

    public Execucao executar(String provedor, String modelo, String pergunta, List<Escolha> escolhas) {
        if (pergunta == null || pergunta.isBlank()) {
            throw new IllegalArgumentException(Idioma.t("Escreva uma pergunta.", "Write a question."));
        }
        List<AdvisorObservado> observados = new ArrayList<>();
        for (Escolha escolha : escolhas) {
            CallAdvisor real = criar(escolha.id(), escolha.ordem());
            if (real != null) {
                observados.add(new AdvisorObservado(real, escolha.ordem()));
            }
        }
        observados.sort(Comparator.comparingInt(AdvisorObservado::getOrder));

        GravadorChatModel gravador = new GravadorChatModel(provedores.chatModel(provedor, modelo));
        ChatClient cliente = ChatClient.builder(gravador).build();
        ChatClient.ChatClientRequestSpec spec = cliente.prompt()
                .options(provedores.opcoes(provedor, null, MAX_TOKENS))
                .system(Idioma.t("Você é o assistente da Lab DTVM, uma administradora de fundos.",
                        "You are the assistant of Lab DTVM, a fund administrator."))
                .user(pergunta);
        if (!observados.isEmpty()) {
            spec = spec.advisors(observados.toArray(new CallAdvisor[0]));
        }

        long inicio = System.nanoTime();
        ChatResponse resposta = spec.call().chatResponse();
        long latenciaMs = (System.nanoTime() - inicio) / 1_000_000;

        List<Passagem> passagens = observados.stream().map(AdvisorObservado::passagem)
                .filter(p -> p != null).toList();
        List<AdvisorObservado.Linha> enviado = gravador.chamadas().isEmpty() ? List.of()
                : gravador.chamadas().get(0).prompt().getInstructions().stream()
                        .map(m -> new AdvisorObservado.Linha(m.getMessageType().name(), m.getText())).toList();
        return new Execucao(passagens, enviado, RespostaChat.de(resposta, latenciaMs), !gravador.chamadas().isEmpty());
    }

    private static CallAdvisor criar(String id, int ordem) {
        return switch (id) {
            case "safeguard" -> SafeGuardAdvisor.builder().sensitiveWords(palavrasBloqueadas())
                    .failureResponse(mensagemBloqueio()).order(ordem).build();
            case "regras-lab" -> new AdvisorsLab.RegrasLab(ordem);
            case "logger" -> SimpleLoggerAdvisor.builder().order(ordem).build();
            case "rodape-lab" -> new AdvisorsLab.RodapeLab(ordem);
            default -> null;
        };
    }

    /** Um advisor do catálogo. */
    public record AdvisorDisponivel(String id, String titulo, int ordemPadrao, boolean ligadoPorPadrao,
                                    String descricao) {
    }

    /** O que a tela escolheu para um advisor ligado. */
    public record Escolha(String id, int ordem) {
    }

    /**
     * @param passagens        advisors na ordem em que o request os atravessou (os que a cadeia alcançou)
     * @param promptAoModelo   mensagens que chegaram ao ChatModel (vazio se um advisor respondeu antes)
     * @param chamouModelo     false quando a cadeia foi interrompida antes do modelo
     */
    public record Execucao(List<Passagem> passagens, List<AdvisorObservado.Linha> promptAoModelo,
                           RespostaChat resposta, boolean chamouModelo) {
    }
}
