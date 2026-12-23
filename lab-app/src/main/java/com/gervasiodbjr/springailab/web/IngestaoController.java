package com.gervasiodbjr.springailab.web;

import com.gervasiodbjr.springailab.core.catalogo.ModuloLab;
import com.gervasiodbjr.springailab.ingestao.DocumentosSinteticos;
import com.gervasiodbjr.springailab.ingestao.IngestaoService;
import com.gervasiodbjr.springailab.ingestao.IngestaoService.Opcoes;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * Módulo 11: recebe um arquivo (upload) ou um dos exemplos sintéticos e devolve os documentos lidos e os chunks.
 * Não chama nenhum modelo.
 */
@Controller
class IngestaoController {

    private final IngestaoService service;

    IngestaoController(IngestaoService service) {
        this.service = service;
    }

    @GetMapping("/modulos/ingestao")
    String pagina(Model model) {
        model.addAttribute("modulo", ModuloLab.porSlug("ingestao").orElseThrow());
        model.addAttribute("formatos", IngestaoService.Formato.values());
        return "modulos/ingestao";
    }

    @PostMapping("/modulos/ingestao/enviar")
    String enviar(@RequestParam(required = false) MultipartFile arquivo,
                  @RequestParam(defaultValue = "") String exemplo,
                  @RequestParam(defaultValue = "60") int tamanhoChunk,
                  @RequestParam(defaultValue = "0") int sobreposicao,
                  @RequestParam(defaultValue = "1") int paginasPorDoc,
                  @RequestParam(defaultValue = "body") String seletorHtml,
                  @RequestParam(defaultValue = "false") boolean agruparPorElemento, Model model) {
        try {
            Opcoes opcoes = new Opcoes(tamanhoChunk, sobreposicao, paginasPorDoc, seletorHtml, agruparPorElemento);
            if (arquivo != null && !arquivo.isEmpty()) {
                model.addAttribute("resultado", service.ingerir(arquivo.getOriginalFilename(), arquivo.getBytes(), opcoes));
            } else {
                model.addAttribute("resultado", exemplo(exemplo, opcoes));
            }
        } catch (IOException | RuntimeException e) {
            model.addAttribute("erro", Erros.descrever(e));
        }
        return "modulos/ingestao :: resultado";
    }

    private IngestaoService.Resultado exemplo(String formato, Opcoes opcoes) {
        return switch (formato) {
            case "pdf" -> service.ingerir("regulamento.pdf", DocumentosSinteticos.pdf(), opcoes);
            case "docx" -> service.ingerir("regulamento.docx", DocumentosSinteticos.docx(), opcoes);
            case "html" -> service.ingerir("regulamento.html", DocumentosSinteticos.html(), opcoes);
            case "txt" -> service.ingerir("regulamento.txt", DocumentosSinteticos.txt(), opcoes);
            default -> throw new IllegalArgumentException(Idioma.t("Escolha um arquivo ou um dos exemplos.",
                    "Choose a file or one of the examples."));
        };
    }
}
