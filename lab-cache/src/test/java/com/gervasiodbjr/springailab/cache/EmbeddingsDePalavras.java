package com.gervasiodbjr.springailab.cache;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Embedding determinístico para testes: palavras em hash, textos com as mesmas palavras ficam próximos. */
final class EmbeddingsDePalavras implements EmbeddingModel {

    static final int DIMENSOES = 128;
    private static final Set<String> SEM_VALOR = Set.of("qual", "como", "quais", "para", "uma", "dos", "das", "que");

    @Override
    public EmbeddingResponse call(EmbeddingRequest requisicao) {
        List<Embedding> vetores = new ArrayList<>();
        for (String texto : requisicao.getInstructions()) {
            vetores.add(new Embedding(vetor(texto), vetores.size()));
        }
        return new EmbeddingResponse(vetores);
    }

    @Override
    public float[] embed(Document documento) {
        return vetor(documento.getText());
    }

    @Override
    public int dimensions() {
        return DIMENSOES;
    }

    static float[] vetor(String texto) {
        float[] vetor = new float[DIMENSOES];
        String limpo = Normalizer.normalize(texto.toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        for (String palavra : limpo.split("[^a-z0-9]+")) {
            if (palavra.length() > 2 && !SEM_VALOR.contains(palavra)) {
                vetor[Math.floorMod(palavra.hashCode(), DIMENSOES)] += 1;
            }
        }
        double norma = 0;
        for (float v : vetor) {
            norma += v * v;
        }
        norma = Math.sqrt(norma == 0 ? 1 : norma);
        for (int i = 0; i < vetor.length; i++) {
            vetor[i] /= (float) norma;
        }
        return vetor;
    }
}
