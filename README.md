# Gestão Financeira

Sistema de Gestão Financeira e Regularidade Documental desenvolvido com **Angular**, **Spring Boot**, **MySQL** e **Docker**.

## Objetivo

Este projeto tem como objetivo fornecer uma plataforma para gerenciamento financeiro e controle de regularidade documental, permitindo o cadastro e gerenciamento de fornecedores, emissão automatizada de certidões de regularidade por CNPJ, organização de comprovantes vinculados a Notas de Empenho (NE)/processos e demais funcionalidades financeiras implementadas durante a evolução do sistema.

O sistema utiliza containers Docker orquestrados via Docker Compose para garantir portabilidade, facilidade de implantação e padronização do ambiente de desenvolvimento.

## Novas Funcionalidades (Módulo de Certidões e Regularidade)

- **Consulta Consolidada de Pessoa Jurídica (TCU):** Consulta automatizada por CNPJ na API pública do TCU, abrangendo **TCU (Licitantes Inidôneos)**, **CEIS**, **CNEP** e o status do **CNIA**, com recuperação de dados cadastrais da empresa (`razaoSocial`, `nomeFantasia`) e geração do comprovante em PDF (decodificado de Base64).
- **Escopo de Categorias de Certidões:** Planejamento e modelagem estruturada para cobrir:
  1. **Consolidada TCU** (`TCU`, `CEIS`, `CNEP` + PDF consolidado).
  2. **CNJ / CNIA** (consulta específica por CNPJ no portal do CNJ para improbidade administrativa e inelegibilidade quando necessário).
  3. **CADIN** (consulta de créditos não quitados do setor público com suporte a autenticação/certificado digital).
  4. **SICAF** (consulta de regularidade fiscal, trabalhista e impedimentos via autenticação com certificado digital).
- **Persistência Centralizada e Vínculo Documental:** Estrutura pensada com entidade única `Certidao` vinculada ao CNPJ e à Nota de Empenho (NE)/processo, salvando os arquivos PDF na pasta correlacionada para auditoria e conferência.

## Tecnologias Utilizadas

### Backend
- Java 17
- Spring Boot
- Spring Data JPA
- Hibernate
- Maven

### Frontend
- Angular
- TypeScript
- HTML
- CSS
- Nginx

### Banco de Dados
- MySQL 8

### DevOps
- Docker
- Docker Compose
- Git
- GitHub

## Arquitetura da Aplicação

```text
┌─────────────────────┐
│     Frontend        │
│      Angular        │
│   localhost:4200    │
└──────────┬──────────┘
           │ HTTP
           ▼
┌─────────────────────┐
│      Backend        │
│   Spring Boot API   │
│   localhost:8080    │
└──────────┬──────────┘
           │ JDBC
           ▼
┌─────────────────────┐
│      MySQL 8        │
│   localhost:3306    │
└─────────────────────┘
```

A aplicação é composta por três containers Docker principais:
1. Frontend Angular
2. Backend Spring Boot
3. Banco de Dados MySQL

Todos os serviços são orquestrados através do Docker Compose.

## Documentação Técnica — Requisição da Consulta Consolidada (TCU)

### 1. Visão Geral
Integração HTTP/REST com a API pública da **Consulta Consolidada de Pessoa Jurídica do Tribunal de Contas da União (TCU)** para verificação de regularidade por CNPJ e emissão do comprovante em PDF.

Em uma única chamada, o serviço consulta quatro bases cadastrais:
1. **TCU** — Cadastro de Licitantes Inidôneos.
2. **CNJ (CNIA)** — Cadastro Nacional de Condenações Cíveis por Ato de Improbidade Administrativa e Inelegibilidade.
3. **CEIS** — Cadastro Nacional de Empresas Inidôneas e Suspensas (Portal da Transparência).
4. **CNEP** — Cadastro Nacional de Empresas Punidas (Portal da Transparência).

### 2. Detalhes da Requisição HTTP

#### Endpoint e Método
- **Método HTTP:** `GET`
- **URL Base:** `https://certidoes-apf.apps.tcu.gov.br`
- **Recurso:** `/api/rest/publico/certidoes/{cnpj}`
- **URL Completa:**
  `GET https://certidoes-apf.apps.tcu.gov.br/api/rest/publico/certidoes/{cnpj}?seEmitirPDF=true`

#### Parâmetros de Entrada

| Parâmetro | Local | Tipo | Obrigatório | Descrição e Regra de Formatação |
| :--- | :--- | :--- | :--- | :--- |
| `cnpj` | Path | `String` | Sim | CNPJ da pessoa jurídica contendo **apenas os 14 dígitos numéricos**, sem pontuação (ex.: `00000000000191`). |
| `seEmitirPDF` | Query | `Boolean` | Recomendado | Quando `true`, preenche o atributo `certidaoPDF` com o arquivo PDF codificado em Base64. Quando omitido ou `false`, retorna `null` nesse campo. |

#### Cabeçalhos (Headers)

| Header | Valor Recomendado | Finalidade |
| :--- | :--- | :--- |
| `Accept` | `application/json` | Define o formato esperado da resposta estruturada. |
| `User-Agent` | `Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36` | Identifica a chamada como um cliente web padrão. Evita bloqueios de WAF e encerramento abrupto de conexão (`ECONNRESET`) observados com clientes genéricos ou strings mínimas. |
| `Connection` | `close` ou `keep-alive` | Caso ocorra reinicialização de socket em proxies intermediários, recomenda-se testar `Connection: close`. |

#### Autenticação
- **Tipo:** Pública (não exige token Bearer, certificado digital A1/A3 ou sessão autenticada Gov.br).

### 3. Estrutura da Resposta (`200 OK`)

#### Dicionário de Dados do Payload JSON

| Campo | Tipo | Descrição |
| :--- | :--- | :--- |
| `certidaoPDF` | `String` (Base64) \| `null` | Conteúdo binário do PDF oficial consolidado codificado em Base64 (inicia com `JVBERi0...`, equivalente a `%PDF-`). Retorna `null` se `seEmitirPDF` não for `true`. |
| `cnpj` | `String` | CNPJ consultado formatado com máscara (`00.000.000/0001-91`). |
| `razaoSocial` | `String` | Razão social oficial recuperada na consulta. |
| `nomeFantasia` | `String` \| `null` | Nome fantasia da empresa, quando disponível. |
| `uf` | `String` \| `null` | Unidade Federativa da pessoa jurídica, quando retornada pela base. |
| `seCnpjEncontradoNaBaseTcu` | `Boolean` | Indica se o CNPJ foi localizado na base de consulta. |
| `dataHoraGeracaoInMillis` | `Long` | Carimbo de tempo interno da geração. |
| `certidoes` | `Array<Object>` | Lista detalhada contendo o status individual de cada um dos 4 cadastros verificados. |

#### Estrutura dos Objetos em `certidoes[]`

| Campo | Tipo | Valores Possíveis / Descrição |
| :--- | :--- | :--- |
| `tipo` | `String` | Identificador curto do cadastro: `Inidôneos`, `CNIA`, `CEIS` ou `CNEP`. |
| `emissor` | `String` | Órgão responsável pela base (`TCU`, `CNJ` ou `Portal da Transparência`). |
| `descricao` | `String` | Nome completo do cadastro consultado. |
| `situacao` | `String` | Resultado da verificação: `NADA_CONSTA`, `CONSTA` ou `SISTEMA_INDISPONIVEL`. |
| `dataHoraEmissao` | `String` | Data e hora da consulta no formato `dd/MM/yyyy HH:mm`. |
| `linkConsultaManual` | `String` | URL oficial para emissão ou verificação individual no portal de origem. |
| `observacao` | `String` \| `null` | Informações complementares sobre ocorrências ou indisponibilidade. |
| `tempoGeracao` | `Integer` | Tempo de processamento da consulta individual em milissegundos. |

#### Exemplo de Resposta Validada

{
  "certidaoPDF": "JVBERi0xLjYKJfbk/N8KMSAwIG9iago8PAovVHlwZSAvQ2F0YWxvZwovVmVyc2lvbiAvMS43...",
  "certidoes": [
    {
      "dataHoraEmissao": "14/12/2026 20:59",
      "descricao": "Licitantes Inidôneos",
      "emissor": "TCU",
      "linkConsultaManual": "https://certidoes.apps.tcu.gov.br/lista-inidoneos",
      "observacao": null,
      "situacao": "NADA_CONSTA",
      "tempoGeracao": 17,
      "tipo": "Inidôneos"
    },
    {
      "dataHoraEmissao": "14/12/2026 20:59",
      "descricao": "CNIA - Cadastro Nacional de Condenações Cíveis por Ato de Improbidade Administrativa e Inelegibilidade",
      "emissor": "CNJ",
      "linkConsultaManual": "https://www.cnj.jus.br/improbidade_adm/consultar_requerido.php",
      "observacao": null,
      "situacao": "SISTEMA_INDISPONIVEL",
      "tempoGeracao": 0,
      "tipo": "CNIA"
    },
    {
      "dataHoraEmissao": "14/12/2026 20:59",
      "descricao": "Cadastro Nacional de Empresas Inidôneas e Suspensas",
      "emissor": "Portal da Transparência",
      "linkConsultaManual": "http://www.portaltransparencia.gov.br/sancoes/ceis",
      "observacao": null,
      "situacao": "NADA_CONSTA",
      "tempoGeracao": 348,
      "tipo": "CEIS"
    },
    {
      "dataHoraEmissao": "14/12/2026 20:59",
      "descricao": "CNEP - Cadastro Nacional de Empresas Punidas",
      "emissor": "Portal da Transparência",
      "linkConsultaManual": "http://www.portaltransparencia.gov.br/sancoes/cnep",
      "observacao": null,
      "situacao": "NADA_CONSTA",
      "tempoGeracao": 159,
      "tipo": "CNEP"
    }
  ],
  "cnpj": "00.000.000/0001-91",
  "dataHoraGeracaoInMillis": 0,
  "nomeFantasia": "BB",
  "razaoSocial": "Banco do Brasil S.A.",
  "seCnpjEncontradoNaBaseTcu": true,
  "uf": null
}

### 4. Regras de Negócio e Tratamento na Aplicação

1. **Sanitização do CNPJ:** Antes de montar a URI, remover caracteres não numéricos (`\D`) e validar os 14 dígitos.
2. **Decodificação e Persistência do PDF:**
   - Validar se `certidaoPDF` não é nulo nem vazio.
   - Converter a string Base64 para array de bytes (`Base64.getDecoder().decode(certidaoPDF)`).
   - Salvar o arquivo binário resultante diretamente na pasta correlacionada à Nota de Empenho / Processo (ex.: `03_TCU_CEIS_CNEP_{cnpj}.pdf`).
3. **Tratamento do Item `CNIA` (`SISTEMA_INDISPONIVEL`):**
   - É comportamento recorrente da API do TCU retornar `"tipo": "CNIA"` com `"situacao": "SISTEMA_INDISPONIVEL"`.
   - Portanto, a emissão da certidão consolidada do TCU **não dispensa** a consulta separada no portal do CNJ (`https://www.cnj.jus.br/improbidade_adm/consultar_requerido.php`) para comprovar a ausência de condenações por improbidade administrativa.
4. **Resiliência e Tratamento de Erros de Rede:**
   - Implementar política de retry curto (ex.: 2 a 3 tentativas com intervalo breve) e timeout configurado no cliente HTTP para mitigar eventuais quedas de conexão (`ECONNRESET` / `SocketException`) ou instabilidades momentâneas nos serviços externos.

## Estrutura do Projeto

GestaoFinanceira/
├── docker-compose.yml
├── Dockerfile
├── README.md
├── .env
├── .env.example
├── src/
│   └── Backend Spring Boot
├── frontend/
│   └── frontend/
│       └── Aplicação Angular
└── target/

## Configuração das Variáveis de Ambiente

Crie um arquivo chamado `.env` na raiz do projeto a partir do `.env.example`.

Exemplo:
DB_URL=jdbc:mysql://mysql:3306/gestao_financeira
DB_USER=root
DB_PASSWORD=SUA_SENHA
MYSQL_DATABASE=gestao_financeira
MYSQL_ROOT_PASSWORD=SUA_SENHA

## Segurança

O arquivo `.env` não deve ser enviado para o GitHub. Ele está configurado no `.gitignore` para proteger credenciais e informações sensíveis. Utilize o arquivo `.env.example` como modelo para novos ambientes.

## Executando Localmente sem Docker

### Backend
Executar através da IDE (**IntelliJ IDEA** ou **VS Code**):
1. Configure as variáveis de ambiente: `DB_URL`, `DB_USER` e `DB_PASSWORD`.
2. Execute a classe `GestaoFinanceiraApplication`.

## Executando com Docker

### Construir e iniciar os containers
docker compose up --build -d

### Verificar containers em execução
docker ps

Resultado esperado:
- `gestaofinanceira-frontend`
- `gestaofinanceira-backend`
- `gestaofinanceira-db`

### Visualizar logs

Frontend:
docker logs -f gestaofinanceira-frontend

Backend:
docker logs -f gestaofinanceira-backend

Banco de Dados:
docker logs -f gestaofinanceira-db

### Parar os containers
docker compose down

### Recriar os containers
docker compose up --build -d

## Endereços da Aplicação

- **Frontend:** `http://localhost:4200`
- **Backend:** `http://localhost:8080`
- **Banco de Dados:** `localhost:3306`

## Banco de Dados

- **Banco utilizado:** `gestao_financeira`

O banco é inicializado automaticamente pelo container MySQL quando executado pela primeira vez. Os dados são persistidos através do volume Docker `mysql_data`, garantindo que as informações não sejam perdidas ao reiniciar os containers.

## Comandos Úteis

Listar containers:
docker ps

Listar volumes:
docker volume ls

Entrar no banco MySQL:
docker exec -it gestaofinanceira-db mysql -u root -p

Listar redes Docker:
docker network ls

Remover ambiente completo:
docker compose down -v

## Fluxo de Desenvolvimento

1. Criar uma branch de feature.
2. Desenvolver a funcionalidade.
3. Testar a aplicação localmente.
4. Validar os containers Docker.
5. Realizar commit.
6. Enviar para o GitHub.
7. Realizar merge na branch `main`.

## Próximas Evoluções

- Implementação do módulo de emissão e armazenamento de certidões (`CONSOLIDADA_TCU`, `CNJ_CNIA`, `CADIN`, `SICAF`)
- Autenticação com Spring Security
- JWT
- Controle de perfis e permissões
- Dashboard financeiro
- Relatórios
- Testes automatizados
- CI/CD com GitHub Actions
- Deploy em nuvem

## Autor

Desenvolvido por: **Pablo Alberto Centurion Leguizamon Junior**

Projeto desenvolvido para estudo e aplicação prática de:
- Java
- Spring Boot
- Angular
- Docker
- MySQL
- Arquitetura de Software
- DevOps
