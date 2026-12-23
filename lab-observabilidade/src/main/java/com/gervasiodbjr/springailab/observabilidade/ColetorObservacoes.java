package com.gervasiodbjr.springailab.observabilidade;

import com.gervasiodbjr.springailab.core.i18n.Idioma;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationView;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Módulo 21 — o "backend" de observabilidade do Lab: um {@link ObservationHandler} que guarda em memória cada
 * observação encerrada (um <em>span</em>, na linguagem do tracing). O Spring AI abre uma observação para a chamada do
 * {@code ChatClient}, uma para cada advisor, uma para a chamada ao modelo e uma para cada tool; o Micrometer liga
 * cada uma à que estava aberta antes (a "pai"). Em produção, este papel é do tracer (OpenTelemetry → Tempo): o
 * handler muda, as observações do Spring AI são as mesmas.
 */
public class ColetorObservacoes implements ObservationHandler<Observation.Context> {

    static final int CAPACIDADE = 2000;
    private static final String CHAVE = "lab.observacao.aberta";

    private final AtomicLong sequencia = new AtomicLong();
    private final Deque<Span> spans = new ArrayDeque<>();

    public enum Tipo {
        PERGUNTA, CHAT_CLIENT, ADVISOR, MODELO, TOOL, HTTP, OUTRO;

        public String rotulo() {
            return switch (this) {
                case PERGUNTA -> Idioma.t("pergunta", "question");
                case CHAT_CLIENT -> "ChatClient";
                case ADVISOR -> "advisor";
                case MODELO -> Idioma.t("modelo", "model");
                case TOOL -> "tool";
                case HTTP -> "HTTP";
                case OUTRO -> Idioma.t("outro", "other");
            };
        }
    }

    /** @param traceId o id do span raiz da árvore; {@code paiId} é 0 na raiz */
    public record Span(long id, long paiId, long traceId, String nome, String rotulo, Tipo tipo, Instant inicio,
                       double ms, Map<String, String> atributos, Map<String, String> atributosDetalhados,
                       String erro, int nivel) {
        public boolean raiz() {
            return paiId == 0;
        }
    }

    private record Aberto(long id, long paiId, long traceId, long inicioNanos, Instant inicio) {
    }

    /** Um trace: a raiz mais os descendentes, em ordem de início, com o nível de cada um para indentar. */
    public record Traco(long id, String nome, Instant inicio, double ms, List<Span> spans, boolean comErro,
                        long tokensEntrada, long tokensSaida) {
    }

    /** Linha da tabela de métricas: o que o Micrometer agregaria em um timer por nome. */
    public record Metrica(String nome, Tipo tipo, long contagem, double mediaMs, double maxMs, long erros) {
    }

    @Override
    public boolean supportsContext(Observation.Context context) {
        return true;
    }

    @Override
    public void onStart(Observation.Context context) {
        long id = sequencia.incrementAndGet();
        long paiId = 0;
        long traceId = id;
        ObservationView pai = context.getParentObservation();
        if (pai != null) {
            Aberto aberto = pai.getContextView().get(CHAVE);
            if (aberto != null) {
                paiId = aberto.id();
                traceId = aberto.traceId();
            }
        }
        context.put(CHAVE, new Aberto(id, paiId, traceId, System.nanoTime(), Instant.now()));
    }

    @Override
    public void onStop(Observation.Context context) {
        Aberto aberto = context.get(CHAVE);
        if (aberto == null) {
            return;
        }
        double ms = (System.nanoTime() - aberto.inicioNanos()) / 1_000_000.0;
        Map<String, String> baixa = new LinkedHashMap<>();
        for (KeyValue kv : context.getLowCardinalityKeyValues()) {
            baixa.put(kv.getKey(), kv.getValue());
        }
        Map<String, String> alta = new LinkedHashMap<>();
        for (KeyValue kv : context.getHighCardinalityKeyValues()) {
            alta.put(kv.getKey(), kv.getValue());
        }
        String nome = context.getName();
        String rotulo = context.getContextualName() != null ? context.getContextualName() : nome;
        Throwable erro = context.getError();
        Span span = new Span(aberto.id(), aberto.paiId(), aberto.traceId(), nome, rotulo, tipoDe(nome), aberto.inicio(), ms,
                baixa, alta, erro == null ? null : erro.getClass().getSimpleName() + ": " + erro.getMessage(), 0);
        synchronized (spans) {
            spans.addLast(span);
            while (spans.size() > CAPACIDADE) {
                spans.removeFirst();
            }
        }
    }

    static Tipo tipoDe(String nome) {
        if (nome == null) {
            return Tipo.OUTRO;
        }
        if (nome.startsWith("lab.")) {
            return Tipo.PERGUNTA;
        }
        if (nome.contains("advisor")) {
            return Tipo.ADVISOR;
        }
        if (nome.contains("tool")) {
            return Tipo.TOOL;
        }
        if (nome.contains("chat.client")) {
            return Tipo.CHAT_CLIENT;
        }
        if (nome.contains("http")) {
            return Tipo.HTTP;
        }
        if (nome.startsWith("gen_ai") || nome.contains("chat.model") || nome.contains("model")) {
            return Tipo.MODELO;
        }
        return Tipo.OUTRO;
    }

    /** O último id usado: serve para achar o trace criado depois de um ponto. */
    public long ultimoId() {
        return sequencia.get();
    }

    public void limpar() {
        synchronized (spans) {
            spans.clear();
        }
    }

    public int total() {
        synchronized (spans) {
            return spans.size();
        }
    }

    /** Os traces mais recentes primeiro. Um trace sem raiz (a raiz ainda aberta ou já descartada) fica de fora. */
    public List<Traco> traces(int limite) {
        List<Span> copia;
        synchronized (spans) {
            copia = new ArrayList<>(spans);
        }
        Map<Long, List<Span>> porTrace = new TreeMap<>(Comparator.reverseOrder());
        for (Span s : copia) {
            porTrace.computeIfAbsent(s.traceId(), k -> new ArrayList<>()).add(s);
        }
        List<Traco> resultado = new ArrayList<>();
        for (Map.Entry<Long, List<Span>> e : porTrace.entrySet()) {
            Traco traco = montar(e.getKey(), e.getValue());
            if (traco != null) {
                resultado.add(traco);
                if (resultado.size() >= limite) {
                    break;
                }
            }
        }
        return resultado;
    }

    public Traco traco(long id) {
        List<Span> doTrace;
        synchronized (spans) {
            doTrace = spans.stream().filter(s -> s.traceId() == id).toList();
        }
        return montar(id, doTrace);
    }

    private static Traco montar(long id, List<Span> doTrace) {
        Span raiz = doTrace.stream().filter(Span::raiz).findFirst().orElse(null);
        if (raiz == null) {
            return null;
        }
        Map<Long, List<Span>> filhos = new LinkedHashMap<>();
        for (Span s : doTrace) {
            filhos.computeIfAbsent(s.paiId(), k -> new ArrayList<>()).add(s);
        }
        List<Span> ordenados = new ArrayList<>();
        percorrer(raiz, 0, filhos, ordenados);
        long entrada = 0;
        long saida = 0;
        boolean erro = false;
        for (Span s : ordenados) {
            erro |= s.erro() != null;
            if (s.tipo() == Tipo.MODELO) {
                entrada += numero(s.atributosDetalhados().get("gen_ai.usage.input_tokens"));
                saida += numero(s.atributosDetalhados().get("gen_ai.usage.output_tokens"));
            }
        }
        return new Traco(id, raiz.rotulo(), raiz.inicio(), raiz.ms(), List.copyOf(ordenados), erro, entrada, saida);
    }

    private static void percorrer(Span span, int nivel, Map<Long, List<Span>> filhos, List<Span> saida) {
        saida.add(new Span(span.id(), span.paiId(), span.traceId(), span.nome(), span.rotulo(), span.tipo(),
                span.inicio(), span.ms(), span.atributos(), span.atributosDetalhados(), span.erro(), nivel));
        List<Span> lista = filhos.getOrDefault(span.id(), List.of()).stream()
                .sorted(Comparator.comparing(Span::inicio).thenComparing(Span::id)).toList();
        for (Span filho : lista) {
            percorrer(filho, nivel + 1, filhos, saida);
        }
    }

    private static long numero(String texto) {
        try {
            return texto == null ? 0 : Long.parseLong(texto.strip());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Agregado por nome de observação (mais lento primeiro), como um timer do Micrometer. */
    public List<Metrica> metricas() {
        List<Span> copia;
        synchronized (spans) {
            copia = new ArrayList<>(spans);
        }
        Map<String, List<Span>> porNome = new LinkedHashMap<>();
        for (Span s : copia) {
            porNome.computeIfAbsent(s.nome(), k -> new ArrayList<>()).add(s);
        }
        return porNome.entrySet().stream().map(e -> {
            List<Span> lista = e.getValue();
            return new Metrica(e.getKey(), lista.getFirst().tipo(), lista.size(),
                    lista.stream().mapToDouble(Span::ms).average().orElse(0),
                    lista.stream().mapToDouble(Span::ms).max().orElse(0),
                    lista.stream().filter(s -> s.erro() != null).count());
        }).sorted(Comparator.comparingDouble(Metrica::mediaMs).reversed()).toList();
    }
}
