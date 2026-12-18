package GestaoFuSEx.auth;

import lombok.Getter;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
public class Sessao {

    public static final String USER_AGENT_PADRAO =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:162.0) Gecko/20100101 Firefox/162.0";

    private volatile String cookieSicaf;
    private volatile String userAgentSicaf = USER_AGENT_PADRAO;

    @Getter
    private volatile LocalDateTime atualizadoEm;

    public void atualizarSessaoSicaf(String cookie, String userAgent) {
        if (cookie == null || cookie.isBlank()) {
            throw new IllegalArgumentException("O Cookie da sessão SICAF não pode ser vazio.");
        }
        this.cookieSicaf = cookie.trim();
        this.userAgentSicaf = (userAgent != null && !userAgent.isBlank())
                ? userAgent.trim()
                : USER_AGENT_PADRAO;
        this.atualizadoEm = LocalDateTime.now();
    }

    public String getCookieSicafObrigatorio() {
        String atual = this.cookieSicaf;
        if (atual == null || atual.isBlank()) {
            throw new IllegalStateException("Sessão do SICAF não configurada. Atualize o Cookie antes de emitir.");
        }
        return atual;
    }

    public String getUserAgentSicaf() {
        String atual = this.userAgentSicaf;
        return (atual != null && !atual.isBlank()) ? atual : USER_AGENT_PADRAO;
    }

    public boolean possuiSessaoAtiva() {
        return this.cookieSicaf != null && !this.cookieSicaf.isBlank();
    }

    public void limparSessaoSicaf() {
        this.cookieSicaf = null;
        this.userAgentSicaf = USER_AGENT_PADRAO;
        this.atualizadoEm = null;
    }
}