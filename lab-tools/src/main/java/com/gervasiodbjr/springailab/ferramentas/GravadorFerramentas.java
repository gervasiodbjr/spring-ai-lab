package com.gervasiodbjr.springailab.ferramentas;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Decorador de {@link ToolCallback} que registra cada execução: argumentos que o modelo mandou, resultado (ou erro) e
 * tempo. É a "timeline" da tela. O Spring AI executa as ferramentas dentro do {@code ChatModel}, sem aviso a quem
 * chamou o {@code ChatClient}; embrulhar o callback é a forma mais simples de enxergar isso.
 * <p>
 * Um gravador por requisição: ele acumula estado.
 */
public class GravadorFerramentas {

    private final long inicio = System.nanoTime();
    private final AtomicInteger ordem = new AtomicInteger();
    private final List<ChamadaFerramenta> chamadas = Collections.synchronizedList(new ArrayList<>());

    public ToolCallback embrulhar(ToolCallback delegado) {
        return new Gravada(delegado);
    }

    /** As execuções na ordem em que começaram. */
    public List<ChamadaFerramenta> chamadas() {
        synchronized (chamadas) {
            return chamadas.stream().sorted(java.util.Comparator.comparingInt(ChamadaFerramenta::ordem)).toList();
        }
    }

    /**
     * @param inicioMs   quando começou, em ms desde o início da requisição
     * @param erro       mensagem da exceção; nula se a ferramenta terminou bem. O Spring AI devolve esse texto ao modelo
     */
    public record ChamadaFerramenta(int ordem, String nome, String argumentos, String resultado, String erro,
                                    long inicioMs, long duracaoMs) {
        public boolean ok() {
            return erro == null;
        }
    }

    private final class Gravada implements ToolCallback {

        private final ToolCallback delegado;

        Gravada(ToolCallback delegado) {
            this.delegado = delegado;
        }

        @Override
        public ToolDefinition getToolDefinition() {
            return delegado.getToolDefinition();
        }

        @Override
        public ToolMetadata getToolMetadata() {
            return delegado.getToolMetadata();
        }

        @Override
        public String call(String argumentos) {
            return registrar(argumentos, () -> delegado.call(argumentos));
        }

        @Override
        public String call(String argumentos, ToolContext contexto) {
            return registrar(argumentos, () -> delegado.call(argumentos, contexto));
        }

        private String registrar(String argumentos, Supplier<String> execucao) {
            int numero = ordem.incrementAndGet();
            long comeco = System.nanoTime();
            String nome = delegado.getToolDefinition().name();
            try {
                String resultado = execucao.get();
                chamadas.add(new ChamadaFerramenta(numero, nome, argumentos, resultado, null,
                        ms(comeco - inicio), ms(System.nanoTime() - comeco)));
                return resultado;
            } catch (RuntimeException e) {
                Throwable causa = e;   // o Spring AI embrulha a exceção do método em ToolExecutionException
                while (causa.getCause() != null && causa.getCause() != causa) {
                    causa = causa.getCause();
                }
                chamadas.add(new ChamadaFerramenta(numero, nome, argumentos, null, causa.getMessage(),
                        ms(comeco - inicio), ms(System.nanoTime() - comeco)));
                throw e;
            }
        }

        private static long ms(long nanos) {
            return nanos / 1_000_000;
        }
    }
}
