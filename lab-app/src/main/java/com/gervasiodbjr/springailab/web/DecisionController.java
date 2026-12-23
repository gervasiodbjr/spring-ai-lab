package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.decision.TriagemService;
import com.gervasiodbjr.springailab.decision.TriagemService.Pedido;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** Módulo 17: triagem de tickets de suporte com um DecisionModel; mostra as probabilidades e o que o código decidiu. */
@Controller
class DecisionController {

    /** Tickets de exemplo; montados a cada chamada porque o texto depende do idioma da requisição. */
    private static List<String> tickets() {
        return List.of(
                Idioma.t("Pedi o resgate total do fundo Multimercado há 3 dias e o dinheiro não caiu. Preciso dele para pagar uma "
                        + "dívida que vence amanhã. Se não resolverem hoje vou reclamar na CVM e encerrar minha conta.",
                        "I requested a full redemption of the Multimarket fund 3 days ago and the money has not arrived. I need it to "
                        + "pay a debt due tomorrow. If you don't resolve it today I will file a complaint with the CVM and close my account."),
                Idioma.t("Bom dia! Gostaria de saber como emitir o informe de rendimentos do ano passado. Sem pressa.",
                        "Good morning! I would like to know how to issue last year's income statement. No rush."),
                Idioma.t("Apareceu uma cobrança de taxa de performance no meu extrato que eu não reconheço. Podem me explicar?",
                        "A performance fee charge appeared on my statement that I don't recognize. Can you explain it?"),
                Idioma.t("Não consigo entrar no aplicativo: depois da atualização ele pede um token que nunca chega no meu celular.",
                        "I can't log into the app: after the update it asks for a token that never reaches my phone."),
                Idioma.t("Obrigado pelo atendimento de ontem, tudo certo por aqui.",
                        "Thank you for yesterday's service, everything is fine here."));
    }

    private final TriagemService service;

    DecisionController(TriagemService service) {
        this.service = service;
    }

    @GetMapping("/modulos/decision")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("decision").orElseThrow());
        model.addAttribute("tickets", tickets());
        return "modulos/decision";
    }

    @PostMapping("/modulos/decision/triar")
    String triar(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                 @RequestParam(defaultValue = "") String ticket,
                 @RequestParam(defaultValue = "false") boolean dadosDoCliente,
                 @RequestParam(defaultValue = "0") int ticketsNoMes,
                 @RequestParam(defaultValue = "0.6") double confiancaMinima,
                 @RequestParam(defaultValue = "0.7") double limiarEscalar, Model model) {
        try {
            model.addAttribute("triagem", service.triar(new Pedido(provedor, modelo, ticket, dadosDoCliente,
                    ticketsNoMes, confiancaMinima, limiarEscalar)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/decision :: resultado";
    }
}
