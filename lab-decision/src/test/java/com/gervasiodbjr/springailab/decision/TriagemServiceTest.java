package com.gervasiodbjr.springailab.decision;

import com.gervasiodbjr.springailab.decision.TriagemService.Pedido;
import com.gervasiodbjr.springailab.decision.TriagemService.Triagem;
import org.junit.jupiter.api.Test;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.decision.DecisionPrompt;
import org.springframework.ai.decision.DecisionResponse;
import org.springframework.ai.decision.answer.ChoiceAnswer;
import org.springframework.ai.decision.answer.ScoreAnswer;
import org.springframework.ai.decision.answer.YesNoAnswer;
import org.springframework.ai.decision.input.FieldsInput;
import org.springframework.ai.decision.input.TextInput;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A triagem sobre um DecisionModel roteirizado: as regras do código lendo probabilidades conhecidas. */
class TriagemServiceTest {

    private final TriagemService service = new TriagemService(null);
    private final List<DecisionPrompt> prompts = new ArrayList<>();

    /** Responde ao que foi roteirizado: assunto, probabilidades de urgência, P(escalar) e probabilidades de humor. */
    private DecisionModel modelo(String assunto, double pAssunto, List<Double> urgencia, double pEscalar,
                                 List<Double> humor) {
        return prompt -> {
            prompts.add(prompt);
            Map<String, Double> probs = new LinkedHashMap<>();
            for (String opcao : List.of("resgate", "cobranca", "acesso", "informe", "outro")) {
                probs.put(opcao, opcao.equals(assunto) ? pAssunto : (1 - pAssunto) / 4);
            }
            return DecisionResponse.builder(prompt)
                    .answer(TriagemService.ASSUNTO, ChoiceAnswer.builder().value(assunto).probabilities(probs).build())
                    .answer(TriagemService.URGENCIA, ScoreAnswer.builder().value(esperado(urgencia))
                            .probabilities(urgencia).build())
                    .answer(TriagemService.ESCALAR, YesNoAnswer.builder().probability(pEscalar).build())
                    .answer(TriagemService.SATISFACAO, ScoreAnswer.builder().value(esperado(humor))
                            .probabilities(humor).build())
                    .build();
        };
    }

    private static double esperado(List<Double> p) {
        double v = 0;
        for (int i = 0; i < p.size(); i++) {
            v += i * p.get(i);
        }
        return v;
    }

    private Pedido pedido(boolean dados) {
        return new Pedido("x", "", "Quero resgatar tudo e ninguém me responde há 3 dias.", dados, 4, 0.6, 0.7);
    }

    @Test
    void assuntoSeguroViraFilaEUrgenciaViraPrioridade() {
        Triagem t = service.triar(modelo("resgate", 0.9, List.of(0.05, 0.1, 0.8, 0.05), 0.1, List.of(0.1, 0.7, 0.2)),
                "modelo-x", pedido(false));

        assertThat(t.encaminhamento().fila()).isEqualTo("Operações de cotistas");
        assertThat(t.encaminhamento().prioridade()).isEqualTo("alta");
        assertThat(t.encaminhamento().escalar()).isFalse();
        assertThat(t.encaminhamento().revisaoHumana()).isFalse();
        assertThat(t.respostas()).extracting(TriagemService.Resposta::nome)
                .containsExactly("assunto", "urgencia", "escalar", "satisfacao");
        TriagemService.Resposta assunto = t.respostas().getFirst();
        assertThat(assunto.resultado()).isEqualTo("resgate");
        assertThat(assunto.barras()).hasSize(5);
        assertThat(assunto.barras().stream().filter(TriagemService.Barra::escolhida)).hasSize(1);
        assertThat(t.respostas().get(1).barras()).extracting(TriagemService.Barra::rotulo)
                .containsExactly("baixa", "média", "alta", "crítica");
    }

    @Test
    void assuntoIncertoVaiParaUmaPessoa() {
        Triagem t = service.triar(modelo("cobranca", 0.4, List.of(0.1, 0.7, 0.1, 0.1), 0.1, List.of(0.1, 0.7, 0.2)),
                "m", pedido(false));

        assertThat(t.encaminhamento().revisaoHumana()).isTrue();
        assertThat(t.encaminhamento().fila()).isEqualTo("Triagem manual");
        assertThat(t.encaminhamento().motivos().getFirst()).contains("abaixo da confiança mínima");
    }

    @Test
    void ameacaAcimaDoLimiarEscalaESobeAPrioridade() {
        Triagem t = service.triar(modelo("cobranca", 0.9, List.of(0.8, 0.1, 0.05, 0.05), 0.85, List.of(0.1, 0.7, 0.2)),
                "m", pedido(false));

        assertThat(t.encaminhamento().escalar()).isTrue();
        assertThat(t.encaminhamento().fila()).isEqualTo("Supervisor (Financeiro)");
        assertThat(t.encaminhamento().prioridade()).isEqualTo("alta");

        Triagem abaixo = service.triar(modelo("cobranca", 0.9, List.of(0.8, 0.1, 0.05, 0.05), 0.6,
                List.of(0.1, 0.7, 0.2)), "m", pedido(false));
        assertThat(abaixo.encaminhamento().escalar()).isFalse();
        assertThat(abaixo.encaminhamento().prioridade()).isEqualTo("baixa");
    }

    @Test
    void clienteIrritadoSobeUmNivel() {
        Triagem t = service.triar(modelo("acesso", 0.9, List.of(0.1, 0.8, 0.05, 0.05), 0.1, List.of(0.8, 0.15, 0.05)),
                "m", pedido(false));

        assertThat(t.encaminhamento().prioridade()).isEqualTo("alta");
        assertThat(t.encaminhamento().motivos()).anyMatch(m -> m.contains("irritado"));
    }

    @Test
    void entradaDeTextoOuDeCamposConformeOPedido() {
        DecisionModel m = modelo("resgate", 0.9, List.of(0.1, 0.7, 0.1, 0.1), 0.1, List.of(0.1, 0.7, 0.2));
        service.triar(m, "m", pedido(false));
        service.triar(m, "m", pedido(true));

        assertThat(prompts.get(0).getInstructions()).isInstanceOf(TextInput.class);
        assertThat(prompts.get(1).getInstructions()).isInstanceOf(FieldsInput.class);
        assertThat(prompts.get(1).getQuestions().keySet()).containsExactly("assunto", "urgencia", "escalar", "satisfacao");
    }

    @Test
    void validaOPedido() {
        assertThatThrownBy(() -> new Pedido("x", "", " ", false, 0, 0.6, 0.7)).hasMessageContaining("texto do ticket");
        assertThatThrownBy(() -> new Pedido("x", "", "t", false, 0, 1.5, 0.7)).hasMessageContaining("entre 0 e 1");
    }
}
