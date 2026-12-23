package com.gervasiodbjr.springailab.embeddings;

import com.gervasiodbjr.springailab.provedores.ProvedoresIA;
import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Módulo 14 — Embedding Model.
 * <p>
 * Embute as frases numa única chamada ({@code embedForResponse}), devolve os vetores e calcula a matriz de
 * similaridade do cosseno entre todos os pares: é o que a tela pinta como heatmap. Dois textos com o mesmo sentido
 * ficam perto (cosseno perto de 1) mesmo sem compartilhar palavras; é isso que o cache semântico (13) e o RAG (12)
 * usam por baixo.
 */
@Service
public class EmbeddingsService {

    static final int MIN_FRASES = 2;
    static final int MAX_FRASES = 12;
    static final int MAX_CARACTERES = 500;
    static final int DIMENSOES_MOSTRADAS = 8;

    private final ProvedoresIA provedores;

    public EmbeddingsService(ProvedoresIA provedores) {
        this.provedores = provedores;
    }

    /**
     * Uma frase e o que se vê do vetor dela.
     *
     * @param inicio as primeiras dimensões do vetor
     * @param norma  o comprimento do vetor (alguns modelos já devolvem vetores normalizados, de norma 1)
     */
    public record Frase(int numero, String texto, double norma, List<Float> inicio) {
    }

    /** Um par de frases e a similaridade do cosseno entre elas. */
    public record Par(int a, int b, String textoA, String textoB, double similaridade) {
    }

    /**
     * @param matriz  {@code matriz[i][j]} é a similaridade entre a frase i e a j (a diagonal vale 1)
     * @param pares   os pares distintos, do mais parecido ao menos parecido
     */
    public record Analise(String modeloEmbedding, int dimensoes, long ms, List<Frase> frases,
                          List<List<Double>> matriz, List<Par> pares) {
    }

    /** Separa o texto da tela em frases: uma por linha, sem linhas em branco. */
    public static List<String> separar(String texto) {
        if (texto == null) {
            return List.of();
        }
        return Arrays.stream(texto.split("\\R")).map(String::strip).filter(linha -> !linha.isEmpty()).toList();
    }

    public Analise analisar(String provedor, String modelo, List<String> frases) {
        if (frases.size() < MIN_FRASES || frases.size() > MAX_FRASES) {
            throw new IllegalArgumentException(Idioma.t("Informe de " + MIN_FRASES + " a " + MAX_FRASES
                    + " frases, uma por linha (recebi " + frases.size() + ").",
                    "Enter " + MIN_FRASES + " to " + MAX_FRASES
                    + " sentences, one per line (received " + frases.size() + ")."));
        }
        for (String frase : frases) {
            if (frase.length() > MAX_CARACTERES) {
                throw new IllegalArgumentException(Idioma.t("Cada frase pode ter até " + MAX_CARACTERES + " caracteres.",
                        "Each sentence can have up to " + MAX_CARACTERES + " characters."));
            }
        }
        EmbeddingModel embeddings = provedores.embeddingModel(provedor, modelo);
        long inicio = System.nanoTime();
        EmbeddingResponse resposta = embeddings.embedForResponse(frases);
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        if (resposta.getResults().size() != frases.size()) {
            throw new IllegalStateException(Idioma.t("O modelo devolveu " + resposta.getResults().size()
                    + " vetores para " + frases.size() + " frases.",
                    "The model returned " + resposta.getResults().size()
                    + " vectors for " + frases.size() + " sentences."));
        }
        List<float[]> vetores = resposta.getResults().stream().map(e -> e.getOutput()).toList();

        List<Frase> mostradas = new ArrayList<>();
        for (int i = 0; i < frases.size(); i++) {
            float[] v = vetores.get(i);
            List<Float> primeiras = new ArrayList<>();
            for (int d = 0; d < Math.min(DIMENSOES_MOSTRADAS, v.length); d++) {
                primeiras.add(v[d]);
            }
            mostradas.add(new Frase(i + 1, frases.get(i), norma(v), primeiras));
        }

        List<List<Double>> matriz = new ArrayList<>();
        List<Par> pares = new ArrayList<>();
        for (int i = 0; i < vetores.size(); i++) {
            List<Double> linha = new ArrayList<>();
            for (int j = 0; j < vetores.size(); j++) {
                double s = i == j ? 1.0 : cosseno(vetores.get(i), vetores.get(j));
                linha.add(s);
                if (j > i) {
                    pares.add(new Par(i + 1, j + 1, frases.get(i), frases.get(j), s));
                }
            }
            matriz.add(linha);
        }
        pares.sort(Comparator.comparingDouble(Par::similaridade).reversed());
        return new Analise(provedores.modeloEmbeddingEfetivo(provedor, modelo), vetores.getFirst().length, ms,
                mostradas, matriz, pares);
    }

    /** Cosseno do ângulo entre dois vetores: 1 = mesma direção, 0 = sem relação, -1 = opostos. */
    static double cosseno(float[] a, float[] b) {
        double produto = 0;
        for (int i = 0; i < a.length; i++) {
            produto += (double) a[i] * b[i];
        }
        double denominador = norma(a) * norma(b);
        return denominador == 0 ? 0 : produto / denominador;
    }

    static double norma(float[] v) {
        double soma = 0;
        for (float x : v) {
            soma += (double) x * x;
        }
        return Math.sqrt(soma);
    }
}
