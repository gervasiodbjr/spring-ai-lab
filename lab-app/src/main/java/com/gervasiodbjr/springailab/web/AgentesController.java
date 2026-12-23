package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.agentes.AgentesService;
import com.gervasiodbjr.springailab.agentes.AgentesService.Padrao;
import com.gervasiodbjr.springailab.agentes.AgentesService.Pedido;
import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** Módulo 18: os quatro workflow patterns sobre a mesma mensagem de cotista; mostra cada chamada do fluxo. */
@Controller
class AgentesController {

    /** Mensagens de cotistas de exemplo; montadas a cada chamada porque o texto depende do idioma da requisição. */
    private static List<String> mensagens() {
        return List.of(
                Idioma.t("Pedi o resgate total do fundo Multimercado há 3 dias e o dinheiro não caiu. Preciso dele para pagar uma "
                        + "dívida que vence amanhã. Se não resolverem hoje vou reclamar na CVM e encerrar minha conta.",
                        "I requested a full redemption of the Multimarket fund 3 days ago and the money has not arrived. I need it to "
                        + "pay a debt due tomorrow. If you don't resolve it today I will file a complaint with the CVM and close my account."),
                Idioma.t("Apareceu uma cobrança de taxa de performance no meu extrato que eu não reconheço. Podem me explicar?",
                        "A performance fee charge appeared on my statement that I don't recognize. Can you explain it?"),
                Idioma.t("Não consigo entrar no aplicativo: depois da atualização ele pede um token que nunca chega no meu celular.",
                        "I can't log into the app: after the update it asks for a token that never reaches my phone."),
                Idioma.t("Obrigado pelo atendimento de ontem, tudo certo por aqui.",
                        "Thank you for yesterday's service, everything is fine here."));
    }

    private final AgentesService service;

    AgentesController(AgentesService service) {
        this.service = service;
    }

    @GetMapping("/modulos/agentes")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("agentes").orElseThrow());
        model.addAttribute("mensagens", mensagens());
        model.addAttribute("padroes", Padrao.values());
        return "modulos/agentes";
    }

    @PostMapping("/modulos/agentes/executar")
    String executar(@RequestParam String provedor, @RequestParam(defaultValue = "") String modelo,
                    @RequestParam Padrao padrao, @RequestParam(defaultValue = "") String mensagem,
                    @RequestParam(defaultValue = "3") int maxIteracoes,
                    @RequestParam(defaultValue = "8") int notaMinima, Model model) {
        try {
            model.addAttribute("execucao", service.executar(
                    new Pedido(provedor, modelo, padrao, mensagem, maxIteracoes, notaMinima)));
        } catch (RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/agentes :: resultado";
    }
}
