package com.gervasiodbjr.springailab.observabilidade;

import io.micrometer.observation.ObservationRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Módulo 21 — o {@link ObservationRegistry} do app, com o {@link ColetorObservacoes} registrado. O lab-provedores
 * o entrega aos ChatModels, ao ToolCallingManager e aos ChatClients. Sem o Actuator no projeto, ninguém mais cria um
 * registro; com ele, o do Boot assume (e o coletor precisa ser registrado nele por um
 * {@code ObservationRegistryCustomizer}).
 */
@Configuration(proxyBeanMethods = false)
public class ObservabilidadeConfiguration {

    @Bean
    ColetorObservacoes coletorObservacoes() {
        return new ColetorObservacoes();
    }

    @Bean
    @ConditionalOnMissingBean(ObservationRegistry.class)
    ObservationRegistry observationRegistry(ColetorObservacoes coletor) {
        ObservationRegistry registro = ObservationRegistry.create();
        registro.observationConfig().observationHandler(coletor);
        return registro;
    }
}
