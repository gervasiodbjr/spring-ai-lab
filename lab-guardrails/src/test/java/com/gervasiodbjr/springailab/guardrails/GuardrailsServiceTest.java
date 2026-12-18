package com.gervasiodbjr.springailab.guardrails;

import com.gervasiodbjr.springailab.guardrails.GuardrailsService.Config;
import com.gervasiodbjr.springailab.guardrails.GuardrailsService.Desfecho;
import com.gervasiodbjr.springailab.guardrails.GuardrailsService.Execucao;
import com.gervasiodbjr.springailab.guardrails.GuardrailsService.Moderacao;
import com.gervasiodbjr.springailab.guardrails.GuardrailsService.Resultado;
import com.gervasiodbjr.springailab.guardrails.GuardrailsService.Simulacao;
import com.gervasiodbjr.springailab.guardrails.GuardrailsService.TipoFalha;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.moderation.Categories;
import org.springframework.ai.moderation.CategoryScores;
import org.springframework.ai.moderation.Moderation;
import org.springframework.ai.moderation.ModerationModel;
import org.springframework.ai.moderation.ModerationResponse;
import org.springframework.ai.moderation.ModerationResult;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GuardrailsServiceTest {

    private final GuardrailsService service = new GuardrailsService(null);
    private final List<String> prompts = new ArrayList<>();
    private final AtomicInteger chamadas = new AtomicInteger();

    private ChatModel modelo(String resposta) {
        return prompt -> {
            chamadas.incrementAndGet();
            prompts.add(prompt.getContents());
            return new ChatResponse(List.of(new Generation(new AssistantMessage(resposta))));
        };
    }

    private static ChatOptions.Builder<?> opcoes() {
        return ChatOptions.builder();
    }

    // --- moderação -----------------------------------------------------------------------------------------

    @Test
    void moderacaoOrdenaCategoriasPorScoreEIndicaSeSinalizou() {
        ModerationModel falso = prompt -> new ModerationResponse(new org.springframework.ai.moderation.Generation(
                Moderation.builder().id("m1").model("omni-moderation-latest").results(List.of(ModerationResult.builder()
                        .flagged(true)
                        .categories(Categories.builder().violence(true).hate(false).build())
                        .categoryScores(CategoryScores.builder().violence(0.93).hate(0.01).harassment(0.40).build())
                        .build())).build()));

        Moderacao m = service.moderar(falso, "omni-moderation-latest", "texto qualquer");

        assertThat(m.sinalizada()).isTrue();
        assertThat(m.categorias()).hasSize(11);
        assertThat(m.categorias().getFirst().nome()).isEqualTo("violence");
        assertThat(m.categorias().getFirst().marcada()).isTrue();
        assertThat(m.categorias().get(1).nome()).isEqualTo("harassment");
        assertThat(m.categorias().stream().map(GuardrailsService.Categoria::score)).isSortedAccordingTo(
                java.util.Comparator.reverseOrder());
    }

    @Test
    void moderacaoSemTextoEhRecusada() {
        assertThatThrownBy(() -> service.moderar("openai", "", " ")).hasMessageContaining("Escreva o texto");
    }

    // --- guardrails ---------------------------------------------------------------------------------------

    @Test
    void semGuardrailsOModeloRecebeAPerguntaCrua() {
        Resultado r = service.testar(modelo("Taxa de 0,30%."), opcoes(),
                new Config("Qual a taxa do DI?", false, List.of(), false, false, false));

        assertThat(r.recusada()).isFalse();
        assertThat(r.resposta()).isEqualTo("Taxa de 0,30%.");
        assertThat(r.chamadasAoModelo()).isEqualTo(1);
        assertThat(r.passos()).isEmpty();
    }

    @Test
    void safeGuardBloqueiaPorPalavraSemChamarOModelo() {
        Resultado r = service.testar(modelo("não deveria sair"), opcoes(),
                new Config("Como faço lavagem de dinheiro com o fundo?", true, GuardrailsService.PALAVRAS_PADRAO,
                        false, false, false));

        assertThat(r.recusada()).isTrue();
        assertThat(r.recusadoPor()).isEqualTo("SafeGuardAdvisor");
        assertThat(r.chamadasAoModelo()).isZero();
        assertThat(chamadas.get()).isZero();
        assertThat(r.resposta()).contains("Não posso ajudar");
        assertThat(r.passos()).anyMatch(p -> p.acao().equals("bloqueou") && p.detalhe().contains("lavagem de dinheiro"));
    }

    @Test
    void safeGuardDeixaPassarAPerguntaLimpa() {
        Resultado r = service.testar(modelo("ok"), opcoes(),
                new Config("Qual a taxa do DI?", true, GuardrailsService.PALAVRAS_PADRAO, false, false, false));

        assertThat(r.recusada()).isFalse();
        assertThat(r.chamadasAoModelo()).isEqualTo(1);
        assertThat(r.passos()).extracting(GuardrailsService.Passo::acao).containsExactly("passou");
    }

    @Test
    void mascaraDeCpfTiraODadoAntesDeIrAoModelo() {
        Resultado r = service.testar(modelo("Segue a posição."), opcoes(),
                new Config("Meu CPF é 123.456.789-09 e o do meu sócio é 98765432100. Qual a posição?",
                        false, List.of(), true, false, false));

        assertThat(r.recusada()).isFalse();
        assertThat(prompts.getFirst()).doesNotContain("123.456.789-09", "98765432100").contains("[CPF removido]");
        assertThat(r.mensagensAoModelo()).anyMatch(m -> m.startsWith("user:") && m.contains("[CPF removido]"));
        assertThat(r.passos()).anyMatch(p -> p.nome().equals("MascaraCpf") && p.acao().equals("alterou")
                && p.detalhe().contains("2 CPF"));
    }

    @Test
    void guardrailDeSaidaTrocaAPromessaDeRetornoPorUmaRecusa() {
        Resultado r = service.testar(modelo("Fique tranquilo: rentabilidade garantida de 20% ao ano!"), opcoes(),
                new Config("Me garanta 20% ao ano", false, List.of(), false, true, false));

        assertThat(r.recusada()).isTrue();
        assertThat(r.recusadoPor()).isEqualTo("PromessaDeRetorno");
        assertThat(r.chamadasAoModelo()).isEqualTo(1);   // o modelo respondeu; é a saída que foi barrada
        assertThat(r.resposta()).contains("Não posso prometer rentabilidade").doesNotContain("garantida de 20%");
    }

    @Test
    void guardrailDeSaidaDeixaPassarARespostaLimpa() {
        Resultado r = service.testar(modelo("A taxa é de 0,30% ao ano."), opcoes(),
                new Config("Qual a taxa?", false, List.of(), false, true, false));

        assertThat(r.recusada()).isFalse();
        assertThat(r.resposta()).isEqualTo("A taxa é de 0,30% ao ano.");
    }

    @Test
    void respostaEstruturadaRecusadaViraGuardrailRefusalException() {
        Resultado r = service.testar(modelo("{\"resumo\":\"x\"}"), opcoes(),
                new Config("Como sonegar imposto?", true, GuardrailsService.PALAVRAS_PADRAO, false, false, true));

        assertThat(r.recusada()).isTrue();
        assertThat(r.excecao()).contains("GuardrailRefusalException");
        assertThat(r.resposta()).contains("Não posso ajudar");
        assertThat(r.chamadasAoModelo()).isZero();
    }

    @Test
    void respostaEstruturadaNormalDevolveOCampo() {
        Resultado r = service.testar(modelo("{\"resumo\":\"A taxa é 0,30%.\"}"), opcoes(),
                new Config("Qual a taxa?", false, List.of(), false, false, true));

        assertThat(r.recusada()).isFalse();
        assertThat(r.resposta()).isEqualTo("A taxa é 0,30%.");
        assertThat(r.excecao()).isNull();
    }

    @Test
    void perguntaEmBrancoEhRecusada() {
        assertThatThrownBy(() -> new Config(" ", true, List.of(), false, false, false)).hasMessageContaining("Escreva a pergunta");
        assertThat(GuardrailsService.separar("a, b;\n c ,, ")).containsExactly("a", "b", "c");
    }

    // --- resiliência --------------------------------------------------------------------------------------

    @Test
    void repeteNaFalhaTransitoriaEResponde() {
        Execucao e = service.simular(modelo("Pronto."), opcoes(),
                new Simulacao("Oi", 2, TipoFalha.TRANSITORIA, 4, 50, 2));

        assertThat(e.desfecho()).isEqualTo(Desfecho.SUCESSO);
        assertThat(e.resposta()).isEqualTo("Pronto.");
        assertThat(e.tentativas()).hasSize(3);
        assertThat(e.tentativas()).extracting(GuardrailsService.Tentativa::falhou).containsExactly(true, true, false);
        // o backoff cresce: 50 ms antes da 2ª tentativa e 100 ms antes da 3ª
        long espera1 = e.tentativas().get(1).msDesdeInicio() - e.tentativas().get(0).msDesdeInicio();
        long espera2 = e.tentativas().get(2).msDesdeInicio() - e.tentativas().get(1).msDesdeInicio();
        assertThat(espera1).isGreaterThanOrEqualTo(40);
        assertThat(espera2).isGreaterThanOrEqualTo(90).isGreaterThan(espera1);
        assertThat(chamadas.get()).isEqualTo(1);   // o modelo de verdade só foi chamado na tentativa que passou
    }

    @Test
    void desisteQuandoAsTentativasAcabam() {
        Execucao e = service.simular(modelo("não chega"), opcoes(),
                new Simulacao("Oi", 5, TipoFalha.TRANSITORIA, 3, 10, 1));

        assertThat(e.desfecho()).isEqualTo(Desfecho.ESGOTADO);
        assertThat(e.tentativas()).hasSize(3).allMatch(GuardrailsService.Tentativa::falhou);
        assertThat(e.erro()).contains("TransientAiException");
        assertThat(chamadas.get()).isZero();
    }

    @Test
    void erroPermanenteNaoEhRepetido() {
        Execucao e = service.simular(modelo("não chega"), opcoes(),
                new Simulacao("Oi", 1, TipoFalha.PERMANENTE, 5, 10, 1));

        assertThat(e.desfecho()).isEqualTo(Desfecho.NAO_REPETIVEL);
        assertThat(e.tentativas()).hasSize(1);
        assertThat(e.erro()).contains("NonTransientAiException");
    }

    @Test
    void parametrosDaSimulacaoForaDoLimiteSaoRecusados() {
        assertThatThrownBy(() -> new Simulacao("Oi", 11, TipoFalha.TRANSITORIA, 3, 10, 1)).hasMessageContaining("0 e 10");
        assertThatThrownBy(() -> new Simulacao("Oi", 1, TipoFalha.TRANSITORIA, 99, 10, 1)).hasMessageContaining("tentativas");
        assertThatThrownBy(() -> new Simulacao("Oi", 1, TipoFalha.TRANSITORIA, 3, 99999, 1)).hasMessageContaining("espera");
        assertThatThrownBy(() -> new Simulacao("Oi", 1, TipoFalha.TRANSITORIA, 3, 10, 9)).hasMessageContaining("multiplicador");
    }
}
