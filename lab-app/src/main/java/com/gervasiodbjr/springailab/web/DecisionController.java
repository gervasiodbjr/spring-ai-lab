package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.decision.TriagemService;
import com.gervasiodbjr.springailab.decision.TriagemService.Pedido;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** Módulo 17: triagem de tickets de suporte com um DecisionModel; mostra as probabilidades e o que o código decidiu. */
@Controller
class DecisionController {

    private static final List<String> TICKETS = List.of(
            "Pedi o resgate total do fundo Multimercado há 3 dias e o dinheiro não caiu. Preciso dele para pagar uma "
                    + "dívida que vence amanhã. Se não resolverem hoje vou reclamar na CVM e encerrar minha conta.",
            "Bom dia! Gostaria de saber como emitir o informe de rendimentos do ano passado. Sem pressa.",
            "Apareceu uma cobrança de taxa de performance no meu extrato que eu não reconheço. Podem me explicar?",
            "Não consigo entrar no aplicativo: depois da atualização ele pede um token que nunca chega no meu celular.",
            "Obrigado pelo atendimento de ontem, tudo certo por aqui.");

    private final TriagemService service;

    DecisionController(TriagemService service) {
        this.service = service;
    }

    @GetMapping("/modulos/decision")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("decision").orElseThrow());
        model.addAttribute("tickets", TICKETS);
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
