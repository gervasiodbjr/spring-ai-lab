package com.gervasiodbjr.springailab.provedores;

import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.retry.RetryUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.retry.RetryTemplate;

/**
 * Liga o registro de provedores ao contexto.
 * Use junto com {@code spring.ai.model.chat=none}, que desliga os ChatModels da autoconfig.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LabAiProperties.class)
public class ProvedoresConfiguration {

    @Bean
    ProvedoresIA provedoresIA(LabAiProperties propriedades,
                              ObjectProvider<RetryTemplate> retryTemplate,
                              ObjectProvider<ObservationRegistry> observationRegistry,
                              ObjectProvider<ToolCallingManager> toolCallingManager) {
        FabricaChatModel fabrica = new FabricaChatModel(
                // RetryTemplate da autoconfig (spring.ai.retry.*), usado por Ollama e Gemini.
                // OpenAI e Anthropic usam o retry dos próprios SDKs.
                retryTemplate.getIfAvailable(() -> RetryUtils.DEFAULT_RETRY_TEMPLATE),
                observationRegistry.getIfUnique(() -> ObservationRegistry.NOOP),
                toolCallingManager.getIfAvailable(() -> ToolCallingManager.builder().build()));
        return new ProvedoresIA(propriedades, fabrica);
    }

    /**
     * O ChatModel do provedor padrão. Por ser o único ChatModel do contexto, é ele que o
     * {@code ChatClient.Builder} da autoconfig usa quando um módulo só pede o Builder.
     */
    @Bean
    @Primary
    ChatModel chatModelPadrao(ProvedoresIA provedores) {
        return provedores.chatModel(provedores.padrao(), null);
    }
}
