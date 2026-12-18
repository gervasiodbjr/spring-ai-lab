package com.gervasiodbjr.springailab.mcp;

import com.gervasiodbjr.springailab.mcp.LabMcpProperties.Conexao;
import com.gervasiodbjr.springailab.mcp.LabMcpProperties.Tipo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LabMcpPropertiesTest {

    private static Conexao stdio(Map<String, String> env, Boolean habilitado) {
        return new Conexao("x", Tipo.STDIO, "", "npx", List.of("-y", "pacote"), env, null, null, habilitado);
    }

    @Test
    void conexaoSemVariavelObrigatoriaFicaIndisponivel() {
        Conexao github = stdio(Map.of("GITHUB_PERSONAL_ACCESS_TOKEN", ""), null);
        assertThat(github.disponivel()).isFalse();
        assertThat(github.motivoIndisponivel()).contains("GITHUB_PERSONAL_ACCESS_TOKEN");
    }

    @Test
    void conexaoComVariavelPreenchidaEstaDisponivel() {
        assertThat(stdio(Map.of("TOKEN", "abc"), null).disponivel()).isTrue();
        assertThat(stdio(null, null).disponivel()).isTrue();
    }

    @Test
    void habilitadoFalseDesligaAConexao() {
        assertThat(stdio(Map.of(), false).motivoIndisponivel()).contains("desabilitada");
    }

    @Test
    void nomeDaToolNoModeloBatePeloFinalDoNomeDoServidor() {
        assertThat(McpClienteService.nomeBate("consultarCotacao", "consultarCotacao")).isTrue();
        assertThat(McpClienteService.nomeBate("spring_ai_mcp_client_lab_local_consultarCotacao", "consultarCotacao")).isTrue();
        assertThat(McpClienteService.nomeBate("spring_ai_mcp_client_fs_read_text_file", "read-text-file")).isTrue();
        assertThat(McpClienteService.nomeBate("spring_ai_mcp_client_fs_write_file", "read_file")).isFalse();
    }
}
