package com.gervasiodbjr.springailab.ferramentas;

import org.springframework.ai.tool.toolsearch.ToolIndex;
import org.springframework.ai.tool.toolsearch.ToolReference;
import org.springframework.ai.tool.toolsearch.ToolSearchRequest;
import org.springframework.ai.tool.toolsearch.ToolSearchResponse;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Decorador de {@link ToolIndex} que registra cada busca que o modelo fez com a ferramenta {@code toolSearchTool}:
 * a consulta, o limite e as ferramentas que o índice devolveu, com a pontuação. Um por requisição.
 */
public class GravadorBuscas implements ToolIndex {

    private final ToolIndex delegado;
    private final List<Busca> buscas = Collections.synchronizedList(new ArrayList<>());
    private volatile int indexadas;

    public GravadorBuscas(ToolIndex delegado) {
        this.delegado = delegado;
    }

    @Override
    public void indexTool(String sessionId, ToolReference toolReference) {
        indexadas++;
        delegado.indexTool(sessionId, toolReference);
    }

    @Override
    public void indexTools(String sessionId, List<ToolReference> toolReferences) {
        indexadas += toolReferences.size();
        delegado.indexTools(sessionId, toolReferences);
    }

    @Override
    public ToolSearchResponse search(ToolSearchRequest request) {
        long inicio = System.nanoTime();
        ToolSearchResponse resposta = delegado.search(request);
        List<Encontrada> encontradas = resposta == null || resposta.toolReferences() == null ? List.of()
                : resposta.toolReferences().stream()
                        .map(r -> new Encontrada(r.toolName(), r.relevanceScore())).toList();
        buscas.add(new Busca(request.query(), request.maxResults(), request.categoryFilter(), encontradas,
                (System.nanoTime() - inicio) / 1_000_000));
        return resposta;
    }

    @Override
    public void clearIndex(String sessionId) {
        delegado.clearIndex(sessionId);
    }

    public List<Busca> buscas() {
        return List.copyOf(buscas);
    }

    /** Quantas ferramentas o advisor pôs no índice. */
    public int indexadas() {
        return indexadas;
    }

    public record Encontrada(String nome, Double pontuacao) {
    }

    public record Busca(String consulta, Integer maximo, String categoria, List<Encontrada> encontradas, long tempoMs) {
    }
}
