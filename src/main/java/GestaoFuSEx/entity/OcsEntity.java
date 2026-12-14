package GestaoFuSEx.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

@Setter
@Getter
@Entity
@Table(name = "ocs")
public class OcsEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "numero_ocs", length = 30)
    private String numeroOcs;

    @Column(nullable = false)
    private String nome;

    @Column(unique = true, length = 30)
    private String cnpj;

    @Column(length = 50)
    private String nup;

    private String tipo;

    private String especialidade;

    private String codigoCredenciamento;

    private String fiscal;

    private String fiscalSubstituto;

    private LocalDate inicioVigencia;

    private LocalDate fimVigencia;

    private String endereco;

    private String cidade;

    private String uf;

    private String telefone;

    private String email;

    @Column(nullable = false)
    private Boolean ativa = true;

    public OcsEntity() {
    }
}