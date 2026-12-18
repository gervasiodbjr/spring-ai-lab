package com.gervasiodbjr.springailab.cache;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.BatchingStrategy;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingOptions;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.util.List;

/**
 * Embute só o texto do {@link Document}, sem os metadados.
 * <p>
 * Ao gravar uma entrada, o {@code DefaultSemanticCache} do Redis cria um documento cujo texto é a pergunta e cujos
 * metadados são o hash do escopo e a resposta; o {@code RedisVectorStore} embute o documento <em>formatado</em>
 * ({@code context_hash: ...\nresponse: ...\n\n<pergunta>}). Na consulta, só a pergunta é embutida. Com um modelo de
 * embedding genérico, o hash e a resposta entram no vetor guardado e derrubam a similaridade com a mesma pergunta
 * feita de novo. Este decorador faz os dois lados embutirem a pergunta e nada mais.
 */
final class EmbeddingSoDoTexto implements EmbeddingModel {

    private final EmbeddingModel delegado;

    EmbeddingSoDoTexto(EmbeddingModel delegado) {
        this.delegado = delegado;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest requisicao) {
        return delegado.call(requisicao);
    }

    @Override
    public float[] embed(Document documento) {
        return delegado.embed(documento.getText());
    }

    @Override
    public List<float[]> embed(List<Document> documentos, EmbeddingOptions opcoes, BatchingStrategy estrategia) {
        return delegado.embed(documentos.stream().map(Document::getText).toList());
    }

    @Override
    public int dimensions() {
        return delegado.dimensions();
    }
}
