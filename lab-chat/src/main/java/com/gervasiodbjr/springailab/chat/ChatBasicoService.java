package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

/**
 * Módulo 1 — Chat básico.
 * O mesmo ChatClient atende uma chamada síncrona ({@code .call()}) e uma em streaming ({@code .stream()}),
 * em qualquer provedor e modelo configurado em {@code lab.ai.provedores}.
 */
@Service
public class ChatBasicoService {

    /** Instrução de sistema, em método: o idioma é escolhido por requisição. */
    static String system() {
        return Idioma.t("""
                Você é o assistente da Lab DTVM, uma administradora de fundos fictícia.
                Responda em português do Brasil, de forma curta e direta.""", """
                You are the assistant of Lab DTVM, a fictitious fund administrator.
                Answer in English, briefly and directly.""");
    }

    private final ProvedoresIA provedores;

    public ChatBasicoService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    /** Espera a resposta inteira e devolve texto, latência e uso de tokens. */
    public RespostaChat perguntar(String provedor, String modelo, String mensagem) {
        long inicio = System.nanoTime();
        ChatResponse resposta = cliente(provedor, modelo).prompt().user(mensagem).call().chatResponse();
        return RespostaChat.de(resposta, (System.nanoTime() - inicio) / 1_000_000);
    }

    /** Devolve os pedaços da resposta à medida que o modelo os gera. */
    public Flux<String> perguntarEmStreaming(String provedor, String modelo, String mensagem) {
        return cliente(provedor, modelo).prompt().user(mensagem).stream().content();
    }

    /** {@code provedor} vazio usa lab.ai.padrao; {@code modelo} vazio usa o 1º modelo do provedor. */
    private ChatClient cliente(String provedor, String modelo) {
        String id = provedor == null || provedor.isBlank() ? provedores.padrao() : provedor;
        return provedores.chatClientBuilder(id, modelo).defaultSystem(system()).build();
    }
}
