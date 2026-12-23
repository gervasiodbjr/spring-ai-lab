package com.gervasiodbjr.springailab.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.i18n.CookieLocaleResolver;
import org.springframework.web.servlet.i18n.LocaleChangeInterceptor;

import java.util.Locale;

/**
 * Português (padrão) e inglês. O idioma é trocado por {@code ?lang=en|pt-BR} e fica num cookie.
 * Textos curtos vêm de messages*.properties; as telas com muito texto têm uma variante em templates/en/.
 */
@Configuration
class I18nConfiguration implements WebMvcConfigurer {

    private final ApplicationContext contexto;

    I18nConfiguration(ApplicationContext contexto) {
        this.contexto = contexto;
    }

    @Bean
    LocaleResolver localeResolver() {
        CookieLocaleResolver resolver = new CookieLocaleResolver("lab-idioma");
        resolver.setDefaultLocale(Locale.forLanguageTag("pt-BR"));
        return resolver;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new LocaleChangeInterceptor() {
            {
                setParamName("lang");
                setIgnoreInvalidLocale(true);
            }
        });
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler,
                                   ModelAndView mv) {
                if (mv != null && mv.getViewName() != null) {
                    mv.setViewName(localizar(mv.getViewName()));
                }
            }
        });
    }

    /** "modulos/x :: fragmento" vira "en/modulos/x :: fragmento" quando a variante em inglês existe. */
    private String localizar(String view) {
        if (!"en".equals(LocaleContextHolder.getLocale().getLanguage())) {
            return view;
        }
        String template = view.split("::")[0].trim();
        return contexto.getResource("classpath:/templates/en/" + template + ".html").exists() ? "en/" + view : view;
    }
}
