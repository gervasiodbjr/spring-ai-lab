package com.gervasiodbjr.springailab.ferramentas;

import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Módulo 8 — as ordens emitidas pela ferramenta {@code emitirOrdem}, em memória. É o efeito colateral que a aprovação
 * humana protege: a tela mostra este livro para provar se a ordem foi (ou não) executada.
 */
@Component
public class LivroDeOrdens {

    private final List<Ordem> ordens = new ArrayList<>();
    private int proximo = 1;

    public synchronized Ordem registrar(String codigoCliente, String cnpjFundo, String fundo, String tipo, BigDecimal valor) {
        Ordem ordem = new Ordem("ORD-%04d".formatted(proximo++), codigoCliente, cnpjFundo, fundo, tipo, valor,
                "REGISTRADA", LocalDateTime.now().withNano(0).toString());
        ordens.add(ordem);
        return ordem;
    }

    public synchronized Optional<Ordem> buscar(String numero) {
        return ordens.stream().filter(o -> o.numero().equalsIgnoreCase(numero.strip())).findFirst();
    }

    public synchronized Ordem cancelar(String numero) {
        Ordem ordem = buscar(numero).orElseThrow(() -> new IllegalArgumentException(
                Idioma.t("Ordem não encontrada: " + numero, "Order not found: " + numero)));
        if (!"REGISTRADA".equals(ordem.status())) {
            throw new IllegalStateException(Idioma.t(
                    "A ordem " + ordem.numero() + " já está " + ordem.status() + ".",
                    "Order " + ordem.numero() + " is already " + ordem.status() + "."));
        }
        Ordem cancelada = new Ordem(ordem.numero(), ordem.codigoCliente(), ordem.cnpjFundo(), ordem.fundo(), ordem.tipo(),
                ordem.valor(), "CANCELADA", ordem.emitidaEm());
        ordens.set(ordens.indexOf(ordem), cancelada);
        return cancelada;
    }

    public synchronized List<Ordem> todas() {
        return List.copyOf(ordens);
    }

    public synchronized void limpar() {
        ordens.clear();
        proximo = 1;
    }

    public record Ordem(String numero, String codigoCliente, String cnpjFundo, String fundo, String tipo, BigDecimal valor,
                        String status, String emitidaEm) {
    }
}
