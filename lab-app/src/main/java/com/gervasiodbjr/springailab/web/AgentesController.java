package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.agentes.AgentesService;
import com.gervasiodbjr.springailab.agentes.AgentesService.Padrao;
import com.gervasiodbjr.springailab.agentes.AgentesService.Pedido;
import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** Módulo 18: os quatro workflow patterns sobre a mesma mensagem de cotista; mostra cada chamada do fluxo. */
@Controller
class AgentesController {

    private static final List<String> MENSAGENS = List.of(
            "Pedi o resgate total do fundo Multimercado há 3 dias e o dinheiro não caiu. Preciso dele para pagar uma "
                    + "dívida que vence amanhã. Se não resolverem hoje vou reclamar na CVM e encerrar minha conta.",
            "Apareceu uma cobrança de taxa de performance no meu extrato que eu não reconheço. Podem me explicar?",
            "Não consigo entrar no aplicativo: depois da atualização ele pede um token que nunca chega no meu celular.",
            "Obrigado pelo atendimento de ontem, tudo certo por aqui.");

    private final AgentesService service;

    AgentesController(AgentesService service) {
        this.service = service;
    }

    @GetMapping("/modulos/agentes")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("agentes").orElseThrow());
        model.addAttribute("mensagens", MENSAGENS);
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
