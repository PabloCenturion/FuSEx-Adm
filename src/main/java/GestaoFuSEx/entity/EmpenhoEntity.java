package GestaoFuSEx.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "empenhos")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpenhoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Identificador para evitar duplicidade ao reimportar a planilha
    @Column(name = "chave_unica", unique = true, length = 320)
    private String chaveUnica;

    @Column(name = "mes_referencia", length = 40)
    private String mesReferencia; // Ex: "FEVEREIRO DE 2026"

    @Column(name = "numero_empenho", length = 100)
    private String numeroEmpenho; // Coluna "NR EMPENHO"

    @Column
    private Integer ano;

    @Column(name = "data_emissao")
    private LocalDate dataEmissao;

    @Column(name = "tesouraria", nullable = false)
    private boolean tesouraria;

    @Column(name = "empenhada", nullable = false)
    private boolean empenhada;

    @Column(name = "nome_ocs", nullable = false, length = 255)
    private String nomeOcs; // Coluna "Nome"

    @Column(length = 30)
    private String cnpj;

    @Column(length = 80)
    private String guia;

    @Column(name = "plano_interno", length = 150)
    private String planoInterno;

    @Column(length = 120)
    private String mapa;

    @Column(name = "valor_unitario", precision = 15, scale = 2)
    private BigDecimal valorUnitario; // Coluna "Valor"

    @Column(name = "valor_total", precision = 15, scale = 2)
    private BigDecimal valorTotal; // Coluna "Valor T"

    // Valor efetivo considerado nos cálculos (Valor T se existir, senão Valor)
    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal valor;

    @Column(name = "nup_processo", length = 100)
    private String nupProcesso;

    @Column(name = "numero_nfs", length = 255)
    private String numeroNfs;

    @Column(name = "ordem_bancaria", length = 255)
    private String ordemBancaria;

    @Column(name = "possui_ordem_bancaria", nullable = false)
    private boolean possuiOrdemBancaria;

    private String objeto;

    @Enumerated(EnumType.STRING)
    private TipoEmpenho tipo;

    @Enumerated(EnumType.STRING)
    private StatusEmpenho status;

    private String observacao;

    // Relacionamentos opcionais (para não travar a importação caso não exista cadastro prévio)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fornecedor_id")
    private FornecedorEntity fornecedor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ocs_id")
    private OcsEntity ocs;
}