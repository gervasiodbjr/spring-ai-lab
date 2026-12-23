package com.gervasiodbjr.springailab.observabilidade;

import com.gervasiodbjr.springailab.ferramentas.FerramentasLab;
import com.gervasiodbjr.springailab.observabilidade.ColetorObservacoes.Metrica;
import com.gervasiodbjr.springailab.observabilidade.ColetorObservacoes.Traco;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * Módulo 21 — faz uma pergunta com o {@code ChatClient} ligado ao registro de observação e devolve o trace que ela
 * gerou. A pergunta roda dentro de uma observação raiz ({@code lab.pergunta}): tudo o que o Spring AI abrir
 * dentro dela vira filho, e o trace fica numa árvore só.
 */
@Service
public class ObservabilidadeService {

    static final int MAX_TOKENS = 1024;

    static final String SYSTEM = """
            Você é o assistente de operações da Lab DTVM, uma administradora de fundos fictícia. Use as ferramentas \
            para consultar dados e não invente números. Responda em português, em poucas frases.""";

    static final String SYSTEM_EN = """
            You are the operations assistant of Lab DTVM, a fictitious fund administrator. Use the tools \
            to look up data and do not invent numbers. Answer in English, in a few sentences.""";

    private final ProvedoresIA provedores;
    private final ObservationRegistry registro;
    private final ColetorObservacoes coletor;

    public ObservabilidadeService(ProvedoresIA provedores, ObservationRegistry registro, ColetorObservacoes coletor) {
        this.provedores = provedores;
        this.registro = registro;
        this.coletor = coletor;
    }

    /** @param ferramentas registra as tools do módulo 6; @param advisor liga um advisor (SimpleLoggerAdvisor) */
    public record Pedido(String pergunta, boolean ferramentas, boolean advisor) {
        public Pedido {
            if (!StringUtils.hasText(pergunta)) {
                throw new IllegalArgumentException(Idioma.t("Escreva a pergunta.", "Write the question."));
            }
        }
    }

    public record Execucao(String resposta, Traco traco, boolean observando) {
    }

    public Execucao executar(String provedor, String modelo, Pedido pedido) {
        ChatClient.Builder builder = provedores.chatClientBuilder(provedor, modelo);
        if (pedido.advisor()) {
            builder.defaultAdvisors(new SimpleLoggerAdvisor());
        }
        ChatClient cliente = builder.build();

        long antes = coletor.ultimoId();
        Observation raiz = Observation.createNotStarted("lab.pergunta", registro)
                .contextualName(Idioma.t("pergunta ao ChatClient", "question to the ChatClient"))
                .lowCardinalityKeyValue("lab.provedor", provedor)
                .highCardinalityKeyValue("lab.pergunta", resumir(pedido.pergunta()));
        ChatResponse resposta = raiz.observe(() -> {
                var spec = cliente.prompt()
                    .messages(new SystemMessage(Idioma.t(SYSTEM, SYSTEM_EN)), new UserMessage(pedido.pergunta()))
                    .options(provedores.opcoes(provedor, null, MAX_TOKENS));
            if (pedido.ferramentas()) {
                spec = spec.toolCallbacks(ToolCallbacks.from(new FerramentasLab()));
            }
            return spec.call().chatResponse();
        });
        String texto = resposta == null || resposta.getResult() == null ? ""
                : String.valueOf(resposta.getResult().getOutput().getText());
        Traco traco = coletor.traces(50).stream().filter(t -> t.id() > antes).findFirst().orElse(null);
        return new Execucao(texto, traco, !registro.isNoop());
    }

    public List<Traco> traces() {
        return coletor.traces(20);
    }

    public List<Metrica> metricas() {
        return coletor.metricas();
    }

    public void limpar() {
        coletor.limpar();
    }

    private static String resumir(String texto) {
        String limpo = texto.strip().replaceAll("\\s+", " ");
        return limpo.length() > 120 ? limpo.substring(0, 120) + "…" : limpo;
    }
}
