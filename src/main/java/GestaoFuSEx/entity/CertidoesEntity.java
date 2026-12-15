package GestaoFuSEx.entity;

import GestaoFuSEx.entity.CertidoesEntity;
import GestaoFuSEx.entity.SituacaoCertidao;
import GestaoFuSEx.entity.CategoriaCertidao;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "certidoes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CertidoesEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 14)
    private String cnpj;

    @Column(name = "razao_social", length = 255)
    private String razaoSocial;

    @Column(name = "numero_ne", length = 60)
    private String numeroNe;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CategoriaCertidao categoria;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private SituacaoCertidao situacao;

    @Column(length = 100)
    private String emissor;

    @Column(name = "data_emissao", nullable = false)
    private LocalDateTime dataEmissao;

    @Column(name = "data_validade")
    private LocalDate dataValidade;

    @Column(name = "caminho_arquivo_pdf", length = 500)
    private String caminhoArquivoPdf;

    @Column(columnDefinition = "TEXT")
    private String observacao;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private LocalDateTime criadoEm;

    @Column(name = "atualizado_em", nullable = false)
    private LocalDateTime atualizadoEm;

    @PrePersist
    protected void onCreate() {
        LocalDateTime agora = LocalDateTime.now();
        this.criadoEm = agora;
        this.atualizadoEm = agora;
        if (this.dataEmissao == null) {
            this.dataEmissao = agora;
        }
        if (this.cnpj != null) {
            this.cnpj = this.cnpj.replaceAll("\\D", "");
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.atualizadoEm = LocalDateTime.now();
        if (this.cnpj != null) {
            this.cnpj = this.cnpj.replaceAll("\\D", "");
        }
    }
}