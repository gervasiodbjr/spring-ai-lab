package com.gervasiodbjr.springailab.chat;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Decorador que mostra o que um advisor fez. Ele fica entre a cadeia e o advisor real e tira quatro fotos:
 * <ol>
 *     <li>o request que <b>entrou</b> no advisor;</li>
 *     <li>o request que <b>saiu</b> dele rumo ao próximo elo (a chamada {@code chain.nextCall}, interceptada por um
 *     proxy da cadeia). Fica nulo se o advisor não chamou a cadeia, como o SafeGuard ao bloquear;</li>
 *     <li>a resposta que <b>voltou</b> do próximo elo;</li>
 *     <li>a resposta que o advisor <b>devolveu</b> a quem o chamou.</li>
 * </ol>
 * Um decorador por requisição: ele guarda o estado da passagem.
 */
public final class AdvisorObservado implements CallAdvisor {

    private final CallAdvisor real;
    private final int ordem;
    private volatile Passagem passagem;

    AdvisorObservado(CallAdvisor real, int ordem) {
        this.real = real;
        this.ordem = ordem;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        Foto entrada = Foto.de(request);
        Foto[] saida = new Foto[1];
        FotoResposta[] voltou = new FotoResposta[1];
        CallAdvisorChain observada = (CallAdvisorChain) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{CallAdvisorChain.class}, (proxy, metodo, args) -> {
                    if (!metodo.getName().equals("nextCall")) {
                        try {
                            return metodo.invoke(chain, args);
                        } catch (java.lang.reflect.InvocationTargetException e) {
                            throw e.getCause();
                        }
                    }
                    saida[0] = Foto.de((ChatClientRequest) args[0]);
                    ChatClientResponse resposta = chain.nextCall((ChatClientRequest) args[0]);
                    voltou[0] = FotoResposta.de(resposta);
                    return resposta;
                });
        ChatClientResponse devolvida = real.adviseCall(request, observada);
        passagem = new Passagem(real.getName(), ordem, entrada, saida[0], voltou[0], FotoResposta.de(devolvida));
        return devolvida;
    }

    @Override
    public String getName() {
        return real.getName();
    }

    @Override
    public int getOrder() {
        return ordem;
    }

    /** Nula se o advisor lançou exceção antes de devolver. */
    Passagem passagem() {
        return passagem;
    }

    Advisor real() {
        return real;
    }

    /** Mensagem do prompt: papel e texto. */
    public record Linha(String papel, String texto) {
    }

    /** O request num ponto da cadeia: as mensagens e as chaves do contexto. */
    public record Foto(List<Linha> mensagens, Map<String, String> contexto) {

        static Foto de(ChatClientRequest request) {
            List<Linha> linhas = new ArrayList<>();
            for (Message mensagem : request.prompt().getInstructions()) {
                linhas.add(new Linha(mensagem.getMessageType().name(), mensagem.getText()));
            }
            Map<String, String> contexto = new java.util.LinkedHashMap<>();
            request.context().forEach((chave, valor) -> contexto.put(chave, String.valueOf(valor)));
            return new Foto(linhas, contexto);
        }

        public String texto() {
            StringBuilder sb = new StringBuilder();
            mensagens.forEach(m -> sb.append('[').append(m.papel()).append("] ").append(m.texto()).append('\n'));
            return sb.toString().stripTrailing();
        }
    }

    /** A resposta num ponto da cadeia: o texto (vazio se não houve chamada ao modelo). */
    public record FotoResposta(String texto) {

        static FotoResposta de(ChatClientResponse resposta) {
            ChatResponse chat = resposta == null ? null : resposta.chatResponse();
            String texto = chat == null || chat.getResult() == null || chat.getResult().getOutput().getText() == null
                    ? "" : chat.getResult().getOutput().getText();
            return new FotoResposta(texto);
        }
    }

    /** O que um advisor viu e fez numa chamada. */
    public record Passagem(String nome, int ordem, Foto entrada, Foto saida, FotoResposta respostaDeDentro,
                           FotoResposta respostaDevolvida) {

        /** O advisor não chamou o próximo elo: a cadeia parou nele. */
        public boolean interrompeu() {
            return saida == null;
        }

        public boolean alterouRequest() {
            return saida != null && !saida.texto().equals(entrada.texto());
        }

        public boolean alterouResposta() {
            return respostaDeDentro != null && !respostaDeDentro.texto().equals(respostaDevolvida.texto());
        }
    }
}
