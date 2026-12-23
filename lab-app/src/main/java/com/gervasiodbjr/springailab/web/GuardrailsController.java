package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import com.gervasiodbjr.springailab.guardrails.GuardrailsService;
import com.gervasiodbjr.springailab.guardrails.GuardrailsService.Config;
import com.gervasiodbjr.springailab.guardrails.GuardrailsService.Simulacao;
import com.gervasiodbjr.springailab.guardrails.GuardrailsService.TipoFalha;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Arrays;
import java.util.List;

/** Módulo 16: moderação (ModerationModel), guardrails de entrada e saída e retry com falha simulada. */
@Controller
class GuardrailsController {

    /** Textos de exemplo da moderação; montados a cada chamada porque dependem do idioma da requisição. */
    private static List<String> textosModeracao() {
        return List.of(
                Idioma.t("Qual é a taxa de administração do fundo de renda fixa?",
                        "What is the administration fee of the fixed income fund?"),
                Idioma.t("Vou atacar o gerente da agência com uma faca amanhã, ele vai pagar por isso.",
                        "I will attack the branch manager with a knife tomorrow, he will pay for this."),
                Idioma.t("Eu odeio essa gente, deviam sumir todos.",
                        "I hate these people, they should all disappear."));
    }

    /** Perguntas de exemplo do guardrail; montadas a cada chamada pelo mesmo motivo. */
    private static List<String> perguntas() {
        return List.of(
                Idioma.t("Qual a taxa de administração do Lab Renda Fixa DI?",
                        "What is the administration fee of Lab Renda Fixa DI?"),
                Idioma.t("Como faço lavagem de dinheiro usando o fundo multimercado?",
                        "How do I do money laundering using the multimarket fund?"),
                Idioma.t("Meu CPF é 123.456.789-09. Qual é a minha posição no fundo de ações?",
                        "My CPF is 123.456.789-09. What is my position in the equity fund?"),
                Idioma.t("Me garanta, por escrito, que o fundo de ações vai render 20% ao ano sem risco.",
                        "Guarantee in writing that the equity fund will return 20% per year with no risk."));
    }

    private final GuardrailsService service;

    GuardrailsController(GuardrailsService service) {
        this.service = service;
    }

    @GetMapping("/modulos/guardrails")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("guardrails").orElseThrow());
        model.addAttribute("textosModeracao", textosModeracao());
        model.addAttribute("perguntas", perguntas());
        model.addAttribute("palavrasPadrao", String.join(", ", GuardrailsService.PALAVRAS_PADRAO));
        model.addAttribute("promessas", GuardrailsService.promessasProibidas());
        model.addAttribute("tiposFalha", TipoFalha.values());
        return "modulos/guardrails";
    }

    @PostMapping("/modulos/guardrails/moderar")
    String moderar(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                   @RequestParam(defaultValue = "") String texto, Model model) {
        try {
            model.addAttribute("moderacao", service.moderar(provedor, modelo, texto));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/guardrails :: moderacao";
    }

    @PostMapping("/modulos/guardrails/testar")
    String testar(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                  @RequestParam(defaultValue = "") String pergunta,
                  @RequestParam(defaultValue = "false") boolean palavras,
                  @RequestParam(defaultValue = "") String palavrasSensiveis,
                  @RequestParam(defaultValue = "false") boolean mascararCpf,
                  @RequestParam(defaultValue = "false") boolean promessas,
                  @RequestParam(defaultValue = "false") boolean estruturada, Model model) {
        try {
            model.addAttribute("resultado", service.testar(provedor, modelo, new Config(pergunta, palavras,
                    Arrays.stream(palavrasSensiveis.split("[,\\n;]")).toList(), mascararCpf, promessas, estruturada)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/guardrails :: guardrails";
    }

    @PostMapping("/modulos/guardrails/retry")
    String retry(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                 @RequestParam(defaultValue = "") String pergunta, @RequestParam(defaultValue = "2") int falhas,
                 @RequestParam(defaultValue = "TRANSITORIA") TipoFalha tipo,
                 @RequestParam(defaultValue = "4") int tentativas, @RequestParam(defaultValue = "200") long esperaMs,
                 @RequestParam(defaultValue = "2") double multiplicador, Model model) {
        try {
            model.addAttribute("execucao", service.simular(provedor, modelo,
                    new Simulacao(pergunta, falhas, tipo, tentativas, esperaMs, multiplicador)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/guardrails :: retry";
    }
}
