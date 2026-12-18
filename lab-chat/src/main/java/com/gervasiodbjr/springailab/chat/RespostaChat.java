package com.gervasiodbjr.springailab.chat;

import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

/**
 * Resultado de uma chamada síncrona, com o que as telas mostram.
 * Os contadores de tokens ficam nulos quando o provedor não os informa.
 *
 * @param motivoFim finishReason como o provedor informou (STOP, LENGTH, MAX_TOKENS, end_turn...)
 */
public record RespostaChat(String texto, String modelo, long latenciaMs,
                           Integer tokensPrompt, Integer tokensResposta, Integer tokensTotal,
                           String motivoFim) {

    /** Lê texto, modelo, motivo de fim e uso de tokens de um {@link ChatResponse}, seja qual for o provedor. */
    public static RespostaChat de(ChatResponse resposta, long latenciaMs) {
        Generation geracao = resposta == null ? null : resposta.getResult();
        String texto = geracao == null || geracao.getOutput().getText() == null ? "" : geracao.getOutput().getText();
        String motivoFim = geracao == null || geracao.getMetadata() == null ? null
                : geracao.getMetadata().getFinishReason();
        ChatResponseMetadata metadata = resposta == null ? null : resposta.getMetadata();
        Usage uso = metadata == null ? null : metadata.getUsage();
        return new RespostaChat(texto,
                metadata == null ? null : metadata.getModel(),
                latenciaMs,
                uso == null ? null : uso.getPromptTokens(),
                uso == null ? null : uso.getCompletionTokens(),
                uso == null ? null : uso.getTotalTokens(),
                motivoFim);
    }

    /** O modelo parou por limite de tokens (cada provedor usa um nome: length, MAX_TOKENS, max_tokens). */
    public boolean cortadaPorLimite() {
        return motivoFim != null && motivoFim.toLowerCase().matches("length|max_tokens|max_output_tokens");
    }
}
