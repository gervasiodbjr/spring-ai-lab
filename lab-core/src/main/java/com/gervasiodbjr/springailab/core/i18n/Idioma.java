package com.gervasiodbjr.springailab.core.i18n;

import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;

import java.util.Locale;

/**
 * Escolhe entre o texto em português (padrão) e em inglês conforme o idioma da requisição.
 * <p>
 * Fora de uma requisição (testes, inicialização, outras threads) o resultado é português, qualquer que seja o
 * idioma da máquina. O idioma é por thread: resolva o texto antes de entregar trabalho a outra thread.
 */
public final class Idioma {

    private Idioma() {
    }

    public static boolean ingles() {
        LocaleContext contexto = LocaleContextHolder.getLocaleContext();
        Locale locale = contexto == null ? null : contexto.getLocale();
        return locale != null && "en".equals(locale.getLanguage());
    }

    public static String t(String portugues, String ingles) {
        return ingles() ? ingles : portugues;
    }
}
