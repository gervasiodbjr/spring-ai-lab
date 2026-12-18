package com.gervasiodbjr.springailab.chat;

import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Service;

/**
 * Módulo 2 — Troca de provedor (Portable Model API).
 * <p>
 * O código é o mesmo para todos os provedores: muda só o {@code ChatModel} por trás do {@link ChatClient}.
 * As opções vão como {@link ChatOptions} <em>portáveis</em> (temperatura, máximo de tokens), que cada
 * implementação traduz para o campo da sua própria API ({@code temperature}, {@code max_tokens},
 * {@code num_predict}, {@code maxOutputTokens}...).
 */
@Service
public class TrocaProvedorService {

    private final ProvedoresIA provedores;

    public TrocaProvedorService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    /**
     * Uma coluna da comparação.
     *
     * @param system texto de sistema; vazio não envia nenhum
     */
    public RespostaChat perguntar(String provedor, String modelo, String system, String mensagem,
                                  OpcoesPortaveis opcoes) {
        // ChatOptions portáveis, salvo a exceção configurada no yaml (OpenAI + max-completion-tokens).
        ChatOptions.Builder<?> portaveis = provedores.opcoes(provedor, opcoes.temperatura(), opcoes.maxTokens());

        ChatClient.ChatClientRequestSpec pedido = provedores.chatClientBuilder(provedor, modelo).build()
                .prompt()
                .options(portaveis)
                .user(mensagem);
        if (system != null && !system.isBlank()) {
            pedido = pedido.system(system);
        }

        long inicio = System.nanoTime();
        ChatResponse resposta = pedido.call().chatResponse();
        return RespostaChat.de(resposta, (System.nanoTime() - inicio) / 1_000_000);
    }

    /** Opções que todos os provedores entendem. Nulo = usar o padrão do provedor. */
    public record OpcoesPortaveis(Double temperatura, Integer maxTokens) {
    }
}
