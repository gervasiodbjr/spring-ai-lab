package com.gervasiodbjr.springailab.chat;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Decorador de {@link ChatModel} que guarda cada {@link Prompt} enviado e a resposta recebida.
 * <p>
 * Serve para mostrar o que o ChatClient realmente mandou: as instruções de formato que o
 * {@code ChatModelCallAdvisor} anexa à mensagem do usuário, o {@code outputSchema} nas opções quando a saída nativa
 * está ligada e cada nova tentativa do {@code StructuredOutputValidationAdvisor}. {@link #getOptions()} delega ao
 * modelo real: é dele que o ChatClient parte para montar as opções, e é o tipo delas
 * ({@code StructuredOutputChatOptions}) que decide se o schema vai como parâmetro da API.
 * <p>
 * Um gravador por requisição: ele acumula estado.
 */
public class GravadorChatModel implements ChatModel {

    private final ChatModel delegado;
    private final List<Chamada> chamadas = Collections.synchronizedList(new ArrayList<>());

    public GravadorChatModel(ChatModel delegado) {
        this.delegado = delegado;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        Chamada chamada = new Chamada(prompt);
        chamadas.add(chamada);
        long inicio = System.nanoTime();
        ChatResponse resposta = delegado.call(prompt);
        chamada.resposta = resposta;
        chamada.latenciaMs = (System.nanoTime() - inicio) / 1_000_000;
        return resposta;
    }

    @Override
    public ChatOptions getOptions() {
        return delegado.getOptions();
    }

    public List<Chamada> chamadas() {
        return List.copyOf(chamadas);
    }

    /** Um prompt enviado e, se a chamada terminou, a resposta. */
    public static final class Chamada {
        private final Prompt prompt;
        private volatile ChatResponse resposta;
        private volatile long latenciaMs;

        Chamada(Prompt prompt) {
            this.prompt = prompt;
        }

        public Prompt prompt() {
            return prompt;
        }

        /** Nula se a chamada falhou (rede, provedor). */
        public ChatResponse resposta() {
            return resposta;
        }

        public long latenciaMs() {
            return latenciaMs;
        }
    }
}
