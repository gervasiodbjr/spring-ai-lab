package com.gervasiodbjr.springailab.provedores;

import java.util.List;
import java.util.Map;

/**
 * O que a tela precisa saber de um provedor. Não carrega a chave.
 *
 * @param indisponivelPorque motivo, quando {@code disponivel} é false
 * @param aceitaTemperatura  false quando a temperatura não é enviada a este provedor
 * @param modelosMidia       modelos de imagem, fala e transcrição (módulo 15); vazio para quem não oferece
 * @param embeddings         modelos de embedding (módulos 12 a 14); vazio para quem não oferece
 * @param decisao            modelos de decisão (módulo 17); vazio para quem não oferece
 */
public record ProvedorInfo(String id, String nome, TipoProvedor tipo, boolean disponivel, String indisponivelPorque,
                           List<String> modelos, String modeloPadrao, boolean aceitaTemperatura,
                           Map<CapacidadeMidia, List<String>> modelosMidia, List<String> embeddings,
                           List<String> decisao) {

    public List<String> modelosDe(CapacidadeMidia capacidade) {
        return modelosMidia.getOrDefault(capacidade, List.of());
    }

    /** Tem modelos dessa capacidade no yaml (disponível ou não). */
    public boolean oferece(CapacidadeMidia capacidade) {
        return !modelosDe(capacidade).isEmpty();
    }
}
