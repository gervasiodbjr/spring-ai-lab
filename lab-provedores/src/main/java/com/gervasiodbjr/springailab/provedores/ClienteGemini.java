package com.gervasiodbjr.springailab.provedores;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import org.springframework.util.StringUtils;

import java.time.Duration;

/**
 * O {@code Client} do SDK google-genai que o Lab usa para o Gemini, no chat e na mídia.
 * <p>
 * O SDK 2.x manda o cliente da Gemini Developer API (o que usa chave) para a versão {@code v1} da API. Os clientes
 * que o Spring AI monta, na autoconfig e nos {@code ConnectionDetails}, ficam na {@code v1beta}; um cliente montado
 * pela aplicação, como este, precisa fixá-la. Em 17/12/2026, a {@code v1} servia 29 modelos e a {@code v1beta} 73:
 * os preview ({@code gemini-3-flash-preview}) e os aliases {@code -latest} davam 404 na {@code v1}. Saída JSON e
 * function calling já funcionavam nas duas, ao contrário do que diz a nota de upgrade do Spring AI 2.1.1.
 */
final class ClienteGemini {

    static final String VERSAO_API = "v1beta";

    /** Gerar uma imagem pode passar de um minuto. */
    static final Duration TIMEOUT = Duration.ofMinutes(3);

    private ClienteGemini() {
    }

    /** Cliente na {@code v1beta}, com a {@code base-url} do yaml se houver. */
    static Client criar(LabAiProperties.Provedor provedor) {
        HttpOptions.Builder http = HttpOptions.builder()
                .apiVersion(VERSAO_API)
                .timeout((int) TIMEOUT.toMillis());
        if (StringUtils.hasText(provedor.baseUrl())) {
            http.baseUrl(provedor.baseUrl());
        }
        return Client.builder().apiKey(provedor.apiKey()).httpOptions(http.build()).build();
    }
}
