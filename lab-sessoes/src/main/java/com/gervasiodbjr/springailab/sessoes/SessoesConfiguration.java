package com.gervasiodbjr.springailab.sessoes;

import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.jdbc.JdbcSessionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import javax.sql.DataSource;
import java.time.Duration;

/**
 * Módulo 9 — monta o {@link SessionService} do Spring AI sobre JDBC.
 * <p>
 * Três peças, as mesmas de um app de verdade: um {@link JdbcSessionRepository} (o armazenamento: tabelas
 * {@code AI_SESSION}, {@code AI_SESSION_INDEX} e {@code AI_SESSION_EVENT}), o {@link DefaultSessionService} (regras:
 * versão otimista do log, compaction, TTL) e o schema, que o repositório <b>não</b> cria sozinho. O Spring Boot cria
 * pelo autoconfigure {@code spring-ai-autoconfigure-model-session-jdbc}; aqui o app roda o {@code schema-h2.sql} que
 * vem dentro do jar para deixar a etapa visível.
 * <p>
 * O banco é um H2 em arquivo ({@code ./dados/sessoes}), então as conversas sobrevivem a reiniciar o app. Troque a URL
 * pela propriedade {@code lab.sessoes.url}.
 */
@Configuration
public class SessoesConfiguration {

    /** Valor de {@code principalName} de toda sessão do lab; é o atributo que o repositório indexa por padrão. */
    public static final String USUARIO = "lab";

    /** Quanto tempo uma sessão vive sem ser excluída (TTL gravado em {@code expires_at}). */
    public static final Duration VALIDADE = Duration.ofDays(14);

    @Bean
    public SessionService sessionService(@Value("${lab.sessoes.url:jdbc:h2:file:./dados/sessoes}") String url) {
        return criarServico(url);
    }

    /** Também usado pelos testes, com um H2 em memória. */
    public static SessionService criarServico(String url) {
        DataSource dataSource = new SimpleDriverDataSource(new org.h2.Driver(), url, "sa", "");
        new ResourceDatabasePopulator(new ClassPathResource("org/springframework/ai/session/jdbc/schema-h2.sql"))
                .execute(dataSource);
        JdbcSessionRepository repositorio = JdbcSessionRepository.builder().dataSource(dataSource).build();
        return DefaultSessionService.builder()
                .sessionRepository(repositorio)
                .defaultTimeToLive(VALIDADE)
                .build();
    }
}
