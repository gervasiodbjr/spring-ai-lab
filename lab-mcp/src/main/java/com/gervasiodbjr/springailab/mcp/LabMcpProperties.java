package com.gervasiodbjr.springailab.mcp;

import com.gervasiodbjr.springailab.core.i18n.Idioma;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * As conexões do módulo 19, em {@code lab.mcp.conexoes} no yaml. O Lab abre as conexões sob demanda, pela tela,
 * em vez de deixar a autoconfig do starter conectar tudo na partida: um servidor stdio fora do ar (ou o
 * {@code npx} baixando um pacote) não pode impedir o app de subir.
 */
@ConfigurationProperties("lab.mcp")
public record LabMcpProperties(Map<String, Conexao> conexoes) {

    public LabMcpProperties {
        conexoes = conexoes == null ? Map.of() : new LinkedHashMap<>(conexoes);
    }

    public enum Tipo {
        /** Um processo filho falando JSON-RPC pela entrada e saída padrão. */
        STDIO,
        /** Streamable HTTP: um endpoint HTTP, no mesmo app ou remoto. */
        HTTP
    }

    /**
     * @param comando  stdio: o executável ({@code npx})
     * @param args     stdio: os argumentos
     * @param env      stdio: variáveis de ambiente do processo; um valor vazio marca a conexão como indisponível
     * @param url      http: a base da URL; {@code {porta}} vira a porta deste app
     * @param endpoint http: o caminho do endpoint MCP (padrão {@code /mcp})
     */
    public record Conexao(String nome, Tipo tipo, String descricao, String comando, List<String> args,
                          Map<String, String> env, String url, String endpoint, Boolean habilitado) {

        public Conexao {
            args = args == null ? List.of() : List.copyOf(args);
            env = env == null ? Map.of() : Map.copyOf(env);
        }

        public boolean disponivel() {
            return motivoIndisponivel() == null;
        }

        public String motivoIndisponivel() {
            if (Boolean.FALSE.equals(habilitado)) {
                return Idioma.t("desabilitada no yaml", "disabled in the yaml");
            }
            for (Map.Entry<String, String> variavel : env.entrySet()) {
                if (!StringUtils.hasText(variavel.getValue())) {
                    return Idioma.t("falta a variável ", "missing variable ") + variavel.getKey();
                }
            }
            return null;
        }
    }
}
