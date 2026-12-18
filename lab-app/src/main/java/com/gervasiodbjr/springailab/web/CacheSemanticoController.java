package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.cache.CacheSemanticoService;
import com.gervasiodbjr.springailab.cache.CacheSemanticoService.Backend;
import com.gervasiodbjr.springailab.cache.CacheSemanticoService.Pedido;
import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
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
    private static final List<String> PERGUNTAS = List.of(
            "Qual é a taxa de administração do fundo de renda fixa DI?",
            "Me diga a taxa de administração cobrada pelo fundo de renda fixa DI.",
            "Em quantos dias recebo o resgate do fundo de ações?",
            "Quanto tempo leva para cair o dinheiro do resgate do fundo de ações?",
            "O fundo multimercado cobra taxa de performance?");

    private final CacheSemanticoService service;

    CacheSemanticoController(CacheSemanticoService service) {
        this.service = service;
    }

    @GetMapping("/modulos/cache-semantico")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("cache-semantico").orElseThrow());
        model.addAttribute("perguntas", PERGUNTAS);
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
