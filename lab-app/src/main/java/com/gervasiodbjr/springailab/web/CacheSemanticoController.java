package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.cache.CacheSemanticoService;
import com.gervasiodbjr.springailab.cache.CacheSemanticoService.Backend;
import com.gervasiodbjr.springailab.cache.CacheSemanticoService.Pedido;
import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Módulo 13: pergunta ao modelo atrás do {@code SemanticCacheAdvisor}, em memória ou no Redis, e mostra se a
 * pergunta foi acerto ou falha de cache, o score e a chamada que se economizou. Cada rota devolve um fragmento.
 */
@Controller
class CacheSemanticoController {

    /** Pares (pergunta, reformulação, outro assunto) com o vocabulário do corpus do Lab. */
    /** Perguntas de exemplo; montadas a cada chamada porque o texto depende do idioma da requisição. */
    private static List<String> perguntas() {
        return List.of(
                Idioma.t("Qual é a taxa de administração do fundo de renda fixa DI?",
                        "What is the administration fee of the fixed income DI fund?"),
                Idioma.t("Me diga a taxa de administração cobrada pelo fundo de renda fixa DI.",
                        "Tell me the administration fee charged by the fixed income DI fund."),
                Idioma.t("Em quantos dias recebo o resgate do fundo de ações?",
                        "In how many days do I receive the redemption from the equity fund?"),
                Idioma.t("Quanto tempo leva para cair o dinheiro do resgate do fundo de ações?",
                        "How long does it take for the redemption money from the equity fund to arrive?"),
                Idioma.t("O fundo multimercado cobra taxa de performance?",
                        "Does the multimarket fund charge a performance fee?"));
    }

    private final CacheSemanticoService service;

    CacheSemanticoController(CacheSemanticoService service) {
        this.service = service;
    }

    @GetMapping("/modulos/cache-semantico")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("cache-semantico").orElseThrow());
        model.addAttribute("perguntas", perguntas());
        model.addAttribute("redisEndereco", service.redisEndereco());
        model.addAttribute("redisProblema", service.statusRedis());
        return "modulos/cache-semantico";
    }

    @PostMapping("/modulos/cache-semantico/perguntar")
    String perguntar(@RequestParam(defaultValue = "MEMORIA") Backend backend,
                     @RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                     @RequestParam String provedorEmb, @RequestParam(defaultValue = "") String modeloEmb,
                     @RequestParam(defaultValue = "") String pergunta, @RequestParam(defaultValue = "") String escopo,
                     @RequestParam(defaultValue = "0.85") double limiar,
                     @RequestParam(defaultValue = "0") long ttl, Model model) {
        try {
            model.addAttribute("resultado", service.perguntar(new Pedido(backend, provedor, modelo, provedorEmb,
                    modeloEmb, pergunta, escopo, limiar, ttl)));
            adicionarEntradas(provedorEmb, modeloEmb, backend, model);
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/cache-semantico :: resultado";
    }

    @PostMapping("/modulos/cache-semantico/limpar")
    String limpar(@RequestParam(defaultValue = "MEMORIA") Backend backend, @RequestParam String provedorEmb,
                  @RequestParam(defaultValue = "") String modeloEmb, Model model) {
        try {
            service.limpar(backend, provedorEmb, modeloEmb);
            model.addAttribute("limpo", true);
            adicionarEntradas(provedorEmb, modeloEmb, backend, model);
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/cache-semantico :: resultado";
    }

    private void adicionarEntradas(String provedorEmb, String modeloEmb, Backend backend, Model model) {
        if (backend == Backend.MEMORIA) {
            model.addAttribute("entradas", service.entradas(provedorEmb, modeloEmb));
        }
    }
}
