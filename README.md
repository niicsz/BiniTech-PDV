# 🛒 BiniTech PDV

Plataforma **SaaS multi-tenant** de Frente de Caixa (PDV — Ponto de Venda), desenvolvida com **Arquitetura Hexagonal**, utilizando **Spring Boot 3** no backend e **Angular 21** no frontend. Cada lojista opera em um *tenant* isolado, com cobrança recorrente via **Asaas**.

> Este repositório contém **apenas o backend** (API REST). O frontend Angular vive em repositório próprio e é deployado separadamente: **[niicsz/BiniTech-PDV-frontend](https://github.com/niicsz/BiniTech-PDV-frontend)**. O backend expõe a API em `/api/**` e libera o domínio do frontend via CORS (`CORS_ALLOWED_ORIGINS`).

O login, as credenciais e as sessões têm banco exclusivo no repositório independente [BiniTech Auth](https://github.com/niicsz/BiniTech-Auth), organizado em arquitetura hexagonal e reutilizável por outras aplicações via HTTP. Para executar o PDV com login, inicie também esse serviço e configure `AUTH_SERVICE_URL`. Seu código, build, CI e deploy são mantidos no repositório próprio.

---

## 📋 Índice

- [Visão Geral](#-visão-geral)
- [Multi-Tenancy](#-multi-tenancy)
- [Billing e Planos](#-billing-e-planos)
- [Tecnologias](#-tecnologias)
- [Arquitetura](#-arquitetura)
- [Pré-requisitos](#-pré-requisitos)
- [Configuração e Execução](#-configuração-e-execução)
- [Variáveis de Ambiente](#-variáveis-de-ambiente)
- [Autenticação e Autorização](#-autenticação-e-autorização)
- [API Endpoints](#-api-endpoints)
- [Mensageria e E-mail](#-mensageria-e-e-mail)
- [Logging e Observabilidade](#-logging-e-observabilidade)
- [Testes](#-testes)
- [Docker](#-docker)
- [Estrutura do Projeto](#-estrutura-do-projeto)

---

## 🎯 Visão Geral

O **BiniTech PDV** é uma plataforma SaaS de frente de caixa onde cada cliente (lojista) opera em um **tenant** próprio. As funcionalidades incluem:

### PDV e Vendas
- **Tela de PDV** — Leitura rápida por código de barras ou pesquisa por nome do produto (autocompletar), carrinho de compras e finalização de venda.
- **Múltiplas formas de pagamento** — Dinheiro, Cartão de Crédito, Cartão de Débito, PIX e Crediário (Fiado), com suporte a pagamento misto na mesma venda.
- **Crediário / Fiado** — Vendas no crediário com registro de nome e telefone do cliente. Controle completo de devedores com opção de marcar como pago.
- **Crédito na loja** — Saldo a favor do cliente, com extrato. Entra pela devolução ou por lançamento do administrador e paga compras futuras, sem nunca ficar negativo.
- **Gestão de Devedores** — Tela dedicada para vendas pendentes no crediário, agrupadas por cliente, com indicador de dias em atraso e link direto para WhatsApp.
- **Venda sem estoque** — Ao tentar vender um produto sem estoque suficiente, o sistema oferece atualizar o estoque automaticamente ou vender mesmo assim (`skipStockValidation`).
- **Alerta de estoque baixo** — Após finalizar uma venda, alerta automaticamente quando produtos vendidos ficam com estoque abaixo de 5 unidades.
- **Nota impressa com nome do operador** — O comprovante de venda exibe o nome do usuário logado.
- **Relatório de vendas** — Consulta por data ou período, com cálculo de receita, custo, lucro e valor por método de pagamento.

### Produtos
- **Cadastro de produtos** — CRUD completo com código de barras, descrição, preço, preço de custo, estoque, categoria e status ativo/inativo.
- **Importação e migração** — CSV/XLSX/XLS com mapeamento, validação, revisão, fila e relatório, executado por microserviço com MongoDB próprio ([documentação](docs/product-import-service.md)).
- **Cache de produtos** — Resultados de consultas cacheados no Redis (TTL configurado por operação).
- **Filtro por categoria e busca** — Filtre por categoria ou pesquise por descrição/código de barras, com indicadores de produtos ativos e estoque baixo.

### Plataforma / SaaS
- **Auto-cadastro de lojas (tenants)** — Registro público de loja, com aprovação por um Super Admin.
- **Ciclo de vida do tenant** — solicitações podem ser aprovadas (`ACTIVE`) ou reprovadas (`REJECTED`); tenants ativos ainda podem ser bloqueados/cancelados por inadimplência.
- **Assinaturas e cobrança** — Planos pagos via Asaas (Checkout recorrente + fatura online) e cobrança diária baseada em uso.
- **Gestão de usuários por tenant** — `TENANT_ADMIN` registra operadores da própria loja; `SUPER_ADMIN` administra a plataforma.
- **Recuperação de senha** — Fluxos de "esqueci minha senha" e troca de senha, com envio de e-mail assíncrono.

### Transversal
- **Autenticação** — Auth independente com banco próprio; o PDV valida sessões por HTTP e aplica suas permissões locais.
- **Personalização Visual** — Modo Escuro (Dark Mode) e customização de cores da interface (cor primária e cabeçalho).
- **Logging estruturado** — Logs com sanitização de dados sensíveis (backend com SLF4J + `LogSanitizer`, frontend com console estruturado).
- **Virtual Threads** — Habilitadas via Spring Boot 4 + Java 25 para maior throughput em operações de I/O.

---

## 🏢 Multi-Tenancy

Cada loja é um **tenant**, identificado por um `slug` único. Os dados (produtos, vendas, usuários) são isolados por `tenantId`.

| Conceito | Descrição |
|---|---|
| **Tenant** | A loja. Possui `name`, `slug`, `status`, `planId`, `billingEmail` e datas de trial/bloqueio. |
| **Status do Tenant** | `PENDING_APPROVAL`, `ACTIVE`, `BLOCKED`, `CANCELLED` (enum `TenantStatus`). |
| **Super Admin** | Usuário sem `tenantId` (`role = SUPER_ADMIN`), criado na inicialização. Aprova, bloqueia e ativa tenants. |
| **TenantValidationFilter** | Filtro que bloqueia requisições de tenants com status `BLOCKED`/`CANCELLED`, retornando código `TENANT_BLOCKED`. |

Fluxo típico:

1. Lojista faz auto-cadastro via `POST /api/public/tenants` (status inicial `PENDING_APPROVAL`).
2. Um `SUPER_ADMIN` aprova via `POST /api/admin/tenants/{id}/approve` — dispara e-mail de aprovação (RabbitMQ).
3. O tenant assina um plano (Asaas Checkout) e passa a `ACTIVE`.
4. Inadimplência ou cancelamento move o tenant para `BLOCKED`/`CANCELLED`.

---

## 💳 Billing e Planos

A cobrança é feita via **Asaas** (Checkout com assinatura recorrente + faturas + Webhooks). O valor de cada plano vem do `PlanConfig`. A `Subscription` espelha o estado da assinatura do Asaas, e cada ciclo gera uma `Invoice`.

Também é possível pagar a mensalidade via **Pix**: o Asaas só aceita Pix em cobrança avulsa, então cada pagamento é um Checkout `DETACHED` que libera 30 dias (somados ao período atual se ainda estiver em dia). A conta Asaas precisa ter uma chave Pix cadastrada. O `DailyBillingJob` bloqueia o tenant quando a mensalidade Pix vence há mais de 3 dias.

### Planos (`PlanConfig`)

| Plano | Mensalidade base | Máx. produtos | Máx. vendas/mês | Máx. operadores |
|---|---|---|---|---|
| `starter` | R$ 99,00 | 200 | 300 | 1 |
| `pro` | R$ 199,00 | 500 | 1000 | 3 |
| `enterprise` | R$ 349,00 | 2000 | 5000 | 10 |
| `free` | R$ 0,00 | ilimitado | ilimitado | ilimitado |

> O plano `free` é uma cortesia vitalícia (sem limites). Os demais são cobrados via Asaas. O limite de operadores é validado no backend antes de cada cadastro; o administrador da loja não consome uma vaga de operador.

### Cobrança por excedente

Quando o uso ultrapassa os limites do plano, a fatura soma um valor de excedente:

| Excedente | Valor |
|---|---|
| Por produto acima do limite | R$ 0,10 |
| Por venda acima do limite | R$ 0,05 |
| Por operador acima do limite | R$ 30,00 |

### Estados da assinatura e da fatura

- `SubscriptionStatus`: `PENDING`, `ACTIVE`, `PAST_DUE`, `CANCELLED`
- `InvoiceStatus`: `PENDING`, `PAID`, `OVERDUE`, `CANCELLED`

### Processos

- **Asaas Webhooks** (`POST /webhooks/asaas`) — Sincronizam pagamentos, atrasos e cancelamentos vindos do Asaas (autenticados pelo header `asaas-access-token`).
- **DailyBillingJob** — Job agendado (`@Scheduled`, diário à meia-noite) que avalia o uso, gera faturas e aplica bloqueios por inadimplência.

---

## 🚀 Tecnologias

### Backend

| Tecnologia | Versão |
|---|---|
| Java | 25 |
| Spring Boot | 4.1.2 |
| Spring Security | 7.1.x |
| Spring Data MongoDB | — |
| Spring Data Redis | — |
| Spring AMQP (RabbitMQ) | 3.2.x |
| Spring Boot Mail | — |
| Spring Boot Actuator | — |
| Asaas API | v3 (REST via `RestClient`) |
| SLF4J / Logback | — |
| JWT (jjwt) | 0.12.6 |
| BouncyCastle (Argon2) | 1.84 |
| OWASP Java Encoder | 1.3.1 |
| OpenAPI Generator | 7.27.0 |
| MapStruct | 1.6.3 |
| Lombok | gerenciado pelo Spring Boot |
| SpringDoc OpenAPI (Swagger UI) | 2.8.17 |
| JaCoCo | 0.8.12 |
| Trivy | 0.76.2 |
| Spotify fmt (code formatter) | 2.25 |

### Frontend

| Tecnologia | Versão |
|---|---|
| Angular | 21 |
| Angular Material / CDK | ~21.2.4 |
| TypeScript | ~5.9 |
| RxJS | ~7.8 |

### Infraestrutura

| Tecnologia | Versão |
|---|---|
| MongoDB | 7 |
| RabbitMQ | 3 (management) |
| Redis | — (instância separada, não inclusa no docker-compose) |
| Docker / Docker Compose | — |
| Node.js (build) | 25 |

---

## 🏗 Arquitetura

O projeto segue a **Arquitetura Hexagonal (Ports & Adapters)**, separando claramente as responsabilidades:

```
┌──────────────────────────────────────────────────────────────┐
│              Frontend (Angular 21) — repo/deploy separado      │
│  Login │ POS │ Products │ Sales │ Debtors │ Password Reset     │
└────────────────────────────┬─────────────────────────────────┘
                             │ HTTP (REST API + JWT) — cross-origin + CORS
┌────────────────────────────▼─────────────────────────────────┐
│                       Adapters (Inbound)                      │
│  AuthController │ ProductController │ SaleController           │
│  TenantController │ BillingController │ AsaasWebhookController  │
│  EmailEventConsumer (RabbitMQ)                                 │
│  GlobalExceptionHandler │ WebMapper │ AuthenticatedUserProvider│
├───────────────────────────────────────────────────────────────┤
│                     Application (Use Cases)                   │
│  AuthUseCaseImpl │ ProductUseCaseImpl │ SaleUseCaseImpl        │
│  TenantUseCaseImpl │ BillingUseCaseImpl │ PasswordResetUseCase │
├───────────────────────────────────────────────────────────────┤
│                       Ports (Interfaces)                      │
│  Inbound:  AuthUseCasePort │ ProductUseCasePort │ SaleUseCase  │
│            TenantUseCasePort │ BillingUseCasePort │ ...         │
│  Outbound: UserRepositoryPort │ ProductRepositoryPort │ ...     │
│            TenantRepositoryPort │ SubscriptionRepositoryPort   │
│            InvoiceRepositoryPort │ EmailServicePort            │
├───────────────────────────────────────────────────────────────┤
│                      Adapters (Outbound)                      │
│  *RepositoryAdapter │ Documents │ PersistenceMapper            │
│  ResendEmailServiceAdapter │ RabbitMQEmailPublisher            │
├───────────────────────────────────────────────────────────────┤
│                       Config / Security                      │
│  SecurityConfig │ JwtTokenProvider │ JwtAuthenticationFilter   │
│  TenantValidationFilter │ TokenBlacklistService │ RedisCache   │
│  AsaasGateway │ BillingAsaasConfig │ PlanConfig │ DailyBilling  │
│  RabbitMQConfig │ CorsConfig │ DataInitializer                 │
└──────────┬──────────────────┬──────────────────┬──────────────┘
           │                  │                  │
    ┌──────▼──────┐   ┌────────▼───────┐  ┌───────▼────────┐
    │  MongoDB 7  │   │     Redis       │  │   RabbitMQ      │
    │ (dados/SaaS)│   │(blacklist/cache)│  │ (fila de e-mail)│
    └─────────────┘   └────────────────┘  └────────────────┘
                              │
                       ┌──────▼──────┐
                       │    Asaas    │
                       │  (billing)  │
                       └─────────────┘
```

### Estrutura de pacotes do backend

```
com.binitech.pdv
├── domain/
│   ├── Product, Sale, SaleItem, Payment, User, RefreshToken
│   ├── Tenant, Subscription, Invoice, EmailEvent
│   └── exception/
│       └── BusinessException, ResourceNotFoundException, EmailProcessingException
├── application/
│   ├── ports/
│   │   ├── inbound/   (Auth, Product, Sale, Tenant, Billing, PasswordReset UseCasePort)
│   │   └── outbound/  (User, RefreshToken, Product, Sale, Tenant,
│   │                    Subscription, Invoice RepositoryPort, EmailServicePort)
│   └── usecases/      (Auth, Product, Sale, Tenant, Billing, PasswordReset Impl)
├── adapters/
│   ├── inbound/
│   │   ├── web/       (Auth, Product, Sale, Tenant, Billing,
│   │   │               AsaasWebhook Controllers, AuthenticatedUserProvider,
│   │   │               GlobalExceptionHandler, mapper/WebMapper)
│   │   └── EmailEventConsumer        (consumidor RabbitMQ)
│   └── outbound/
│       ├── persistence/  (*RepositoryAdapter, document/, mapper/, repository/)
│       ├── ResendEmailServiceAdapter, NoOpEmailServiceAdapter
│       └── RabbitMQEmailPublisher
├── config/
│   ├── SecurityConfig, JwtTokenProvider, JwtAuthenticationFilter
│   ├── TenantValidationFilter, TokenBlacklistService, RedisCacheConfig
│   ├── AsaasGateway, AsaasProperties, BillingAsaasConfig, PlanConfig, DailyBillingJob
│   ├── RabbitMQConfig, CorsConfig, BeanConfig, DataInitializer
│   ├── PepperedPasswordEncoder
│   └── DotenvEnvironmentPostProcessor
└── utils/
    ├── LogSanitizer
    └── enums/ (Role, PaymentMethod, TenantStatus, SubscriptionStatus, InvoiceStatus)
```

---

## ✅ Pré-requisitos

- **Java 25+**
- **Docker** e **Docker Compose** (para MongoDB e RabbitMQ)
- **Redis** acessível (instância local ou container separado)
- **Maven** (ou use o wrapper `mvnw` incluído)
- (Opcional) Conta **Asaas** (sandbox) e conta **Resend** para billing e e-mails

---

## ⚙ Configuração e Execução

### 1. Subir a infraestrutura (MongoDB + RabbitMQ)

```bash
docker compose up -d
```

- MongoDB: `localhost:27017`
- RabbitMQ: `localhost:5672` (painel de management em `http://localhost:15672`, usuário/senha `guest`/`guest`)

> **Redis:** O Redis **não** está incluído no `docker-compose.yml`. Configure e inicie uma instância separadamente e informe a URL na variável `REDIS_URL`.

### 2. Backend (Spring Boot)

```bash
./mvnw clean install
./mvnw spring-boot:run
```

> **Windows:** use `mvnw.cmd` no lugar de `./mvnw`.

O backend estará disponível em **http://localhost:8080**.

### 3. Frontend (Angular)

O frontend está em repositório separado: **[niicsz/BiniTech-PDV-frontend](https://github.com/niicsz/BiniTech-PDV-frontend)**. Para rodá-lo localmente, clone-o e siga o README de lá:

```bash
git clone https://github.com/niicsz/BiniTech-PDV-frontend.git
cd BiniTech-PDV-frontend
npm ci
npm start
```

O `npm start` sobe em **http://localhost:4200** e faz proxy das requisições `/api` para o backend na porta `8080` (`proxy.conf.json`).

> **Produção:** front e back são **deploys independentes** em domínios distintos. O frontend chama a URL pública do backend (via `API_BASE`) e o backend libera esse domínio no CORS (`CORS_ALLOWED_ORIGINS`). O backend **não serve mais** os estáticos do Angular.

---

## 🔐 Variáveis de Ambiente

O projeto utiliza variáveis de ambiente para configuração sensível. Você pode defini-las via `.env`, variáveis do sistema ou `docker-compose.yml`:

### Core

| Variável | Descrição | Padrão |
|---|---|---|
| `MONGODB_URI` | URI de conexão com o MongoDB | — (obrigatório) |
| `REDIS_URL` | URL de conexão com o Redis | — (obrigatório) |
| `PORT` | Porta do servidor backend | `8080` |
| `AUTH_SERVICE_KEY` | Credencial de serviço fornecida pelo Auth; nunca enviar ao frontend | — (obrigatório) |
| `AUTH_SERVICE_URL` | URL do serviço de autenticação | `http://localhost:8081` |
| `AUTH_CONNECT_TIMEOUT` | Tempo máximo para conectar ao serviço de autenticação | `2s` |
| `AUTH_READ_TIMEOUT` | Tempo máximo de resposta do serviço de autenticação | `5s` |
| `ADMIN_USERNAME` | Username do **super admin** previamente provisionado | — (obrigatório) |
| `CORS_ALLOWED_ORIGINS` | Origens permitidas pelo CORS — domínio público do frontend (em dev, `http://localhost:4200`) | — (obrigatório) |
| `APP_FRONTEND_URL` | URL pública do frontend (usada em links de e-mail e retorno do Asaas) | `http://localhost:4200` |

### RabbitMQ

| Variável | Descrição | Padrão |
|---|---|---|
| `RABBITMQ_HOST` | Host do RabbitMQ | `localhost` |
| `RABBITMQ_PORT` | Porta do RabbitMQ | `5672` |
| `RABBITMQ_USERNAME` | Usuário do RabbitMQ | `guest` |
| `RABBITMQ_PASSWORD` | Senha do RabbitMQ | `guest` |

### E-mail (Resend)

| Variável | Descrição | Padrão |
|---|---|---|
| `RESEND_API_KEY` | Chave de API do Resend (vazia desabilita o envio real) | — |
| `RESEND_FROM` | Remetente, em um domínio verificado no Resend | `BiniTech PDV <onboarding@resend.dev>` |

### Asaas (billing)

| Variável | Descrição | Padrão |
|---|---|---|
| `ASAAS_API_KEY` | Chave de API do Asaas (`$aact_...`) | — |
| `ASAAS_WEBHOOK_TOKEN` | Token (32–255 caracteres) cadastrado no webhook do Asaas e conferido no header `asaas-access-token` | — |
| `ASAAS_BASE_URL` | URL da API (`https://api-sandbox.asaas.com/v3` no sandbox) | `https://api.asaas.com/v3` |

No painel do Asaas, cadastre o webhook apontando para `POST /webhooks/asaas` com os eventos `CHECKOUT_PAID`, `PAYMENT_CONFIRMED`, `PAYMENT_RECEIVED`, `PAYMENT_OVERDUE`, `PAYMENT_CREDIT_CARD_CAPTURE_REFUSED`, `SUBSCRIPTION_DELETED` e `SUBSCRIPTION_INACTIVATED`.

### Pix integrado (Mercado Pago)

O Pix com QR dinâmico é opcional e fica desligado por padrão. Cada loja informa as próprias credenciais do Mercado Pago na tela **Configurações › Pix**; o PDV guarda o access token e o segredo do webhook criptografados (AES-256-GCM) e nunca os devolve inteiros ao frontend.

| Variável | Descrição | Padrão |
|---|---|---|
| `PIX_ENABLED` | Liga o Pix integrado para toda a plataforma. Com `false`, as rotas `/api/pix/**` respondem 404 e o caixa só mostra o Pix manual | `false` |
| `PIX_CREDENTIALS_KEY` | Chave AES de 32 bytes em Base64 usada para criptografar as credenciais das lojas. Sem ela, nenhuma loja consegue salvar credenciais | — |
| `PIX_NOTIFICATION_BASE_URL` | URL pública do backend, com `https://` e sem barra no fim (ex.: `https://api.binitechpdv.com.br`). Vazia, as cobranças nascem sem webhook e a baixa depende da consulta periódica do caixa | — |
| `PIX_EXPIRATION_MINUTES` | Validade do QR em minutos | `15` |
| `MERCADOPAGO_BASE_URL` | URL da API do Mercado Pago | `https://api.mercadopago.com` |
| `MERCADOPAGO_PAYER_EMAIL` | E-mail genérico do pagador enviado na cobrança (o Mercado Pago exige um) | `consumidor@binitechpdv.com.br` |

Para gerar a `PIX_CREDENTIALS_KEY`:

```bash
openssl rand -base64 32
```

Guarde a chave fora do repositório (variável do serviço no Railway). Se ela for perdida ou trocada, as credenciais já salvas deixam de abrir e cada loja precisa informá-las de novo na tela de configurações.

**Webhook.** O PDV monta a URL de notificação de cada cobrança como `PIX_NOTIFICATION_BASE_URL` + `/webhooks/mercadopago/pix?charge={id}` e a envia ao Mercado Pago na criação. A rota é pública, mas a notificação só é aceita se a assinatura `x-signature` bater com o segredo do webhook da loja (HMAC-SHA256, segundo o manual do Mercado Pago); notificações repetidas da mesma cobrança são ignoradas. No painel do Mercado Pago (**Suas integrações › Webhooks**), o lojista cadastra `https://<PIX_NOTIFICATION_BASE_URL>/webhooks/mercadopago/pix` com o evento **Pagamentos** e copia o segredo gerado para a tela de configurações do PDV.

**Para desligar em produção:** basta `PIX_ENABLED=false` e novo deploy. As cobranças pendentes expiram sozinhas no Mercado Pago, nenhuma venda é registrada sem confirmação e as credenciais salvas continuam no banco para quando o Pix voltar.

---

## 🔑 Autenticação e Autorização

O sistema utiliza **JWT (JSON Web Tokens)** com **Spring Security** para proteger as rotas da API.

Login, emissão/renovação de tokens e logout são executados pelo [serviço de autenticação](https://github.com/niicsz/BiniTech-Auth). As rotas correspondentes do PDV são um cliente HTTP desse serviço. Outras aplicações podem chamar a mesma API e consultar `GET /api/auth/session` para validar uma sessão sem receber `JWT_SECRET`. Cadastro e alteração/recuperação de credenciais usam a API interna autenticada do Auth. Somente vínculos, permissões e regras de lojas/planos permanecem no PDV. O Auth usa `binitech_auth` em MongoDB dedicado; o PDV não armazena hashes nem acessa dados de sessão diretamente.

### Roles

| Role | Permissões |
|---|---|
| `SUPER_ADMIN` | Administração da plataforma: aprova/bloqueia/ativa tenants, acesso a `/api/admin/**` e métricas. Não pertence a nenhum tenant. |
| `ADMIN` | Administrador legado / nível de loja com acesso amplo. |
| `TENANT_ADMIN` | Administra a própria loja: registra operadores, gerencia produtos, vendas, devedores e billing do tenant. |
| `OPERATOR` | Acesso ao PDV, produtos, vendas e devedores da loja. |

### Fluxo de autenticação

1. **Login** (`POST /api/auth/login`) — Retorna `accessToken` e `refreshToken`.
2. O `accessToken` é enviado no header `Authorization: Bearer <token>` em cada requisição.
3. Quando o `accessToken` expira, o frontend usa o `refreshToken` para obter um novo par via `POST /api/auth/refresh`.
4. **Logout** (`POST /api/auth/logout`) — Solicita ao Auth a invalidação do token e dos refresh tokens; o PDV não acessa o armazenamento de sessões.
5. **Registro** (`POST /api/auth/register`) — `SUPER_ADMIN` pode criar qualquer role; `ADMIN` e `TENANT_ADMIN` criam apenas `OPERATOR` no próprio tenant. Para esses administradores de loja, qualquer `tenantId` enviado no corpo é ignorado.

### Recuperação e troca de senha

| Endpoint | Descrição | Acesso |
|---|---|---|
| `POST /api/auth/forgot-password` | Solicita link de redefinição (envia e-mail) | Público |
| `POST /api/auth/reset-password` | Redefine a senha com o token recebido | Público |
| `POST /api/auth/change-password` | Troca a senha do usuário autenticado | Autenticado |

### Inicialização

O `DataInitializer` apenas verifica o vínculo local do administrador de plataforma (`ADMIN_USERNAME`). A identidade precisa existir no Auth e seu vínculo no PDV antes do startup. Nenhuma senha é criada ou sincronizada pelo backend.

### 🔒 Hashing de Passwords — Argon2id + Pepper

As passwords são protegidas com a técnica mais robusta disponível:

1. **Argon2id** — algoritmo vencedor da Password Hashing Competition, resistente a ataques por GPU e side-channel. Implementado via **BouncyCastle 1.84**. Parâmetros OWASP:
   - Salt: 16 bytes (gerado automaticamente)
   - Hash: 32 bytes
   - Parallelism: 1
   - Memória: 19 456 KiB (~19 MB)
   - Iterações: 2

2. **Pepper** — valor secreto (`SECURITY_PEPPER`) concatenado à password **antes** do hash pelo `PepperedPasswordEncoder`. Este valor:
   - Vive **apenas** nas variáveis de ambiente do servidor
   - **Nunca** é guardado na base de dados
   - Garante que mesmo com acesso total à BD, os hashes são **inúteis** sem o pepper

> ⚠️ **IMPORTANTE:** Se o pepper for alterado, todas as passwords existentes ficam inválidas e os usuários terão de redefinir as suas credenciais.

### Revogação de sessões no Auth

O Auth controla revogações e versões de sessão no MongoDB próprio. O `JwtAuthenticationFilter` consulta `/api/auth/session` e verifica o vínculo local ativo e suas permissões. Se o Auth estiver indisponível, a requisição autenticada recebe 503; não há fallback para validação local.

### 📦 Cache de Produtos (Redis)

O `RedisCacheConfig` configura caches Redis para operações de leitura de produtos (`products_by_user`, `product_by_id`, `product_by_barcode`, `products_all`), com TTLs entre 5 e 10 minutos.

---

## 📡 API Endpoints

A API é documentada via **OpenAPI 3.0** (gerado a partir de `swagger.yaml`) e acessível pelo **Swagger UI**:

- 📄 **Swagger UI:** http://localhost:8080/swagger-ui.html
- 📋 **API Docs (JSON):** http://localhost:8080/api-docs

Os dois ficam desligados por padrão, inclusive em produção. Para ligar, suba o serviço com `SPRINGDOC_ENABLED=true`; no ambiente local, basta colocar essa linha no `.env.local`.

### Auth

| Método | Endpoint | Descrição | Acesso |
|---|---|---|---|
| `POST` | `/api/auth/login` | Fazer login | Público |
| `POST` | `/api/auth/refresh` | Renovar access token | Público |
| `POST` | `/api/auth/logout` | Logout e invalidar token | Autenticado |
| `POST` | `/api/auth/register` | Registrar novo usuário | SUPER_ADMIN / ADMIN / TENANT_ADMIN |
| `POST` | `/api/auth/forgot-password` | Solicitar redefinição de senha | Público |
| `POST` | `/api/auth/reset-password` | Redefinir senha com token | Público |
| `POST` | `/api/auth/change-password` | Trocar a própria senha | Autenticado |

### Tenants

| Método | Endpoint | Descrição | Acesso |
|---|---|---|---|
| `POST` | `/api/public/tenants` | Auto-cadastro de loja | Público |
| `GET` | `/api/public/tenants/slug/{slug}` | Buscar tenant por slug | Público |
| `GET` | `/api/admin/tenants` | Listar tenants | SUPER_ADMIN |
| `GET` | `/api/admin/tenants/{id}` | Detalhar tenant | SUPER_ADMIN |
| `GET` | `/api/admin/tenants/{id}/users` | Listar usuários do tenant | SUPER_ADMIN |
| `POST` | `/api/admin/tenants/{id}/approve` | Aprovar tenant | SUPER_ADMIN |
| `POST` | `/api/admin/tenants/{id}/reject` | Reprovar solicitação de tenant com motivo | SUPER_ADMIN |
| `POST` | `/api/admin/tenants/{id}/block` | Bloquear tenant | SUPER_ADMIN |
| `POST` | `/api/admin/tenants/{id}/activate` | Ativar tenant | SUPER_ADMIN |

### Billing

| Método | Endpoint | Descrição | Acesso |
|---|---|---|---|
| `GET` | `/api/billing/subscription` | Assinatura atual do tenant | Autenticado |
| `GET` | `/api/billing/invoices` | Faturas do tenant | Autenticado |
| `GET` | `/api/billing/checkout` | Iniciar checkout do Asaas | Autenticado |
| `GET` | `/api/billing/portal` | Abrir a fatura em aberto no Asaas | Autenticado |
| `POST` | `/webhooks/asaas` | Webhook do Asaas (eventos de pagamento) | Público (token) |

### Pix integrado

Disponível só com `PIX_ENABLED=true`; desligado, todas as rotas respondem 404.

| Método | Endpoint | Descrição | Acesso |
|---|---|---|---|
| `GET` | `/api/pix/settings` | Configuração do Pix da loja (credenciais mascaradas) | ADMIN / TENANT_ADMIN |
| `PUT` | `/api/pix/settings` | Ligar, desligar e informar as credenciais do Mercado Pago | ADMIN / TENANT_ADMIN |
| `POST` | `/api/pix/charges` | Gerar a cobrança Pix de uma venda (a venda só é registrada após o pagamento) | Autenticado |
| `GET` | `/api/pix/charges/{id}` | Situação da cobrança (consulta o Mercado Pago se ainda pendente) | Autenticado |
| `POST` | `/api/pix/charges/{id}/cancel` | Cancelar a cobrança ainda não paga | Autenticado |
| `POST` | `/webhooks/mercadopago/pix?charge={id}` | Notificação de pagamento do Mercado Pago | Público (assinatura `x-signature`) |

### Usuários do tenant

| Método | Endpoint | Descrição | Acesso |
|---|---|---|---|
| `GET` | `/api/users` | Listar usuários da própria empresa | ADMIN / TENANT_ADMIN |
| `GET` | `/api/users/{id}` | Consultar usuário da própria empresa | ADMIN / TENANT_ADMIN |
| `POST` | `/api/users` | Criar usuário na própria empresa | ADMIN / TENANT_ADMIN |
| `PATCH` | `/api/users/{id}/status` | Ativar ou desativar usuário | ADMIN / TENANT_ADMIN |
| `PATCH` | `/api/users/{id}/role` | Alterar role dentro da hierarquia permitida | ADMIN / TENANT_ADMIN |

O `tenantId` não é aceito nesses contratos: o escopo é obtido exclusivamente da sessão autenticada. `TENANT_ADMIN` administra operadores; o `ADMIN` legado pode administrar operadores e administradores de loja. Mudanças de role ou status revogam as sessões do usuário afetado.

### Products

| Método | Endpoint | Descrição | Acesso |
|---|---|---|---|
| `GET` | `/api/products` | Listar todos os produtos | Autenticado |
| `POST` | `/api/products` | Cadastrar um novo produto | Autenticado |
| `GET` | `/api/products/{id}` | Buscar produto por ID | Autenticado |
| `PUT` | `/api/products/{id}` | Atualizar um produto | Autenticado |
| `DELETE` | `/api/products/{id}` | Remover um produto | Autenticado |
| `GET` | `/api/products/barcode/{barcode}` | Buscar produto por código de barras | Autenticado |

#### Campos do Produto

| Campo | Tipo | Obrigatório | Descrição |
|---|---|---|---|
| `barcode` | string | Sim | Código de barras do produto |
| `description` | string | Sim | Descrição do produto |
| `price` | number | Sim | Preço de venda |
| `costPrice` | number | Não | Preço de custo |
| `stockQuantity` | integer | Sim | Quantidade em estoque |
| `category` | string | Não | Categoria do produto (ex: Bebidas, Alimentos, Limpeza) |
| `active` | boolean | Não | Se o produto está ativo (padrão: `true`) |

### Sales

| Método | Endpoint | Descrição | Acesso |
|---|---|---|---|
| `POST` | `/api/sales` | Registrar uma nova venda | Autenticado |
| `GET` | `/api/sales` | Listar vendas (filtro por data/período) | Autenticado |
| `GET` | `/api/sales/{id}` | Buscar venda por ID | Autenticado |
| `GET` | `/api/sales/debtors` | Listar vendas crediário não pagas (devedores) | Autenticado |
| `PATCH` | `/api/sales/{id}/mark-paid` | Marcar venda crediário como paga | Autenticado |

#### Campos da Venda (CreateSaleDTO)

| Campo | Tipo | Obrigatório | Descrição |
|---|---|---|---|
| `items` | array | Sim | Lista de itens da venda (`productId` + `quantity`) |
| `payments` | array | Sim | Lista de pagamentos (`method` + `amount`) |
| `customerName` | string | Não | Nome do cliente (obrigatório para crediário) |
| `customerPhone` | string | Não | Telefone do cliente (obrigatório para crediário) |
| `skipStockValidation` | boolean | Não | Ignorar validação de estoque |

### Formas de Pagamento

- `CASH` — Dinheiro
- `CREDIT_CARD` — Cartão de Crédito
- `DEBIT_CARD` — Cartão de Débito
- `PIX` — PIX
- `CREDIARIO` — Crediário / Fiado

### Actuator

| Endpoint | Acesso |
|---|---|
| `/actuator/health`, `/actuator/info` | Público |
| `/actuator/**` (metrics, etc.) | SUPER_ADMIN / ADMIN |

---

## 📨 Mensageria e E-mail

O envio de e-mails (ex.: aprovação de loja, redefinição de senha) é **assíncrono** via **RabbitMQ**, evitando bloquear o request principal.

| Componente | Responsabilidade |
|---|---|
| `RabbitMQConfig` | Declara o exchange `email.exchange`, a fila durável `email.queue` e o binding com routing key `email.approval`. |
| `RabbitMQEmailPublisher` | Publica `EmailEvent` na fila. |
| `EmailEventConsumer` | Consome a fila e delega o envio ao `EmailServicePort`. |
| `ResendEmailServiceAdapter` | Envia e-mails pela API HTTPS do Resend. |
| `NoOpEmailServiceAdapter` | Implementação no-op usada quando o Resend não está configurado (ambientes de dev/test). |

Falhas de processamento sinalizam `EmailProcessingException`, com suporte a retry (Spring Retry).

---

## 📊 Logging e Observabilidade

O projeto conta com logging estruturado **com sanitização de dados sensíveis** em todas as camadas.

### LogSanitizer

O utilitário `LogSanitizer` mascara automaticamente dados sensíveis antes de qualquer log:

- `maskUsername(username)` — exibe apenas o primeiro e último caractere (ex: `a***n`)
- `maskId(id)` — exibe apenas os primeiros e últimos 4 caracteres (ex: `abc1***ef90`)

### Backend (SLF4J / Logback)

| Camada | Nível |
|---|---|
| **Controllers** | `INFO` — requisições recebidas e respostas de sucesso |
| **Exception Handler** (`GlobalExceptionHandler`) | `WARN` — negócio/validação/not found/acesso negado; `ERROR` — erros internos |
| **Use Cases** | `INFO` — operações; `WARN` — validações/duplicatas; `DEBUG` — consultas |
| **Security** (`JwtAuthenticationFilter`, `JwtTokenProvider`) | `WARN` — tokens inválidos/expirados; `DEBUG` — fluxo de autenticação |
| **Billing / Mensageria** (`DailyBillingJob`, `AsaasWebhookController`, `EmailEventConsumer`) | `INFO` — eventos processados; `WARN`/`ERROR` — falhas |

### Frontend (Console estruturado)

Serviços, interceptors, guards e componentes usam prefixos padronizados (ex.: `[AuthService]`, `[AuthInterceptor]`, `[AuthGuard]`, `[PosScreen]`) com `console.info` / `console.warn` / `console.error`.

---

## 🧪 Testes

O projeto possui cobertura de testes unitários e de integração com relatório gerado pelo **JaCoCo**.

### Executar os testes

```bash
./mvnw test
```

### Gerar relatório de cobertura (JaCoCo)

```bash
./mvnw verify
```

O relatório HTML é gerado em `target/site/jacoco/index.html`.

Os testes da autenticação e das regras de arquitetura são executados no repositório [BiniTech-Auth](https://github.com/niicsz/BiniTech-Auth), com seu próprio `./mvnw verify`.

### Verificar vulnerabilidades (Trivy)

```bash
./mvnw package -DskipTests
docker run --rm -v "$PWD:/work:ro" -w /work aquasec/trivy:0.76.2 rootfs --scanners vuln --severity HIGH,CRITICAL --exit-code 1 target/
```

O CI falha se alguma dependência do JAR tiver CVE HIGH ou CRITICAL.

### Estrutura de testes

```
src/test/java/com/binitech/pdv/
├── adapters/inbound/web/
│   ├── GlobalExceptionHandlerTest
│   └── AsaasWebhookControllerTest
├── application/usecases/
│   ├── AuthUseCaseImplTest, ProductUseCaseImplTest
│   ├── SaleUseCaseImplTest, BillingUseCaseImplTest
├── config/
│   ├── JwtAuthenticationFilterTest, JwtTokenProviderTest
│   ├── PepperedPasswordEncoderTest, PlanConfigTest, AsaasPropertiesTest
├── domain/
│   ├── ProductTest, SaleTest, SaleItemTest, RefreshTokenTest
└── integration/
    ├── AuthControllerIT, ProductControllerIT, SaleControllerIT
```

> `verify` executa os testes `*Test`; os testes legados `*IT` não são incluídos pela configuração atual do Maven. Os `*IT` usam **Flapdoodle Embedded MongoDB** e **Spring Boot Test** com `@ActiveProfiles("test")`; esses testes legados ainda precisam ser adaptados à nova composição de identidades e não são evidência de validação da migração. O repositório Auth executa seus testes reais de persistência com um banco descartável separado (`MongoAdaptersIT`) e testes de arquitetura/HTTP. Os testes HTTP do novo serviço e do cliente usam dependências simuladas e não acessam bancos externos.

---

## 🐳 Docker

O projeto inclui um **Dockerfile multi-stage** (2 estágios) que compila o backend numa imagem otimizada:

1. **backend-build** — Compila o Spring Boot com Eclipse Temurin JDK 25
2. **runtime** — Imagem final mínima com Eclipse Temurin JRE 21, executando com usuário não-root para segurança

A imagem inclui **HEALTHCHECK** integrado via `/actuator/health`.

### Build da imagem

```bash
docker build -t binitech-pdv .
```

### Subir a infraestrutura e o serviço de autenticação

```bash
docker compose -f docker-compose.yml -f docker-compose.auth.yml up -d
```

O Compose obtém o código de autenticação do repositório BiniTech-Auth em um commit fixo, sem manter uma cópia no PDV. A compilação exige acesso ao GitHub. Para desenvolvimento do serviço, clone seu repositório separadamente e configure `AUTH_SERVICE_URL` com sua URL local.

### Executar a aplicação em container

```bash
docker run -d \
  --name binitech-pdv-app \
  -p 8080:8080 \
  -e MONGODB_URI=mongodb://host.docker.internal:27017/binitech_pdv \
  -e REDIS_URL=redis://host.docker.internal:6379 \
  -e RABBITMQ_HOST=host.docker.internal \
  -e AUTH_SERVICE_URL=http://host.docker.internal:8081 \
  -e AUTH_SERVICE_KEY=sua-credencial-interna \
  -e ADMIN_USERNAME=admin \
  -e CORS_ALLOWED_ORIGINS=http://localhost:4200 \
  binitech-pdv
```

> Esta imagem é **API-only**. O frontend é buildado e servido pelo seu próprio repositório/deploy ([niicsz/BiniTech-PDV-frontend](https://github.com/niicsz/BiniTech-PDV-frontend)).

---

## 📂 Estrutura do Projeto

```
pdv/
├── docker-compose.auth.yml     # Serviço de autenticação + Redis
├── docker-compose.yml          # Sobe MongoDB + RabbitMQ (Redis não incluso)
├── Dockerfile                  # Build multi-stage (backend, API-only)
├── pom.xml                     # Configuração Maven
├── mvnw / mvnw.cmd             # Maven Wrapper
├── src/
│   ├── main/
│   │   ├── java/com/binitech/pdv/
│   │   │   ├── domain/         # Entidades de domínio e exceções
│   │   │   ├── application/    # Portas (inbound/outbound) e casos de uso
│   │   │   ├── adapters/       # Controllers, Repositories, Mappers, Mensageria
│   │   │   ├── config/         # Security, JWT, Redis, Asaas, RabbitMQ, Tenant, Beans
│   │   │   └── utils/          # LogSanitizer, Enums
│   │   └── resources/
│   │       ├── application.yaml
│   │       └── openapi/swagger.yaml
│   └── test/
│       └── java/com/binitech/pdv/
│           ├── adapters/, application/, config/, domain/
│           └── integration/    # Testes de integração (AuthControllerIT, etc.)
└── target/                     # Build artifacts
```

> **Frontend:** em repositório separado — [niicsz/BiniTech-PDV-frontend](https://github.com/niicsz/BiniTech-PDV-frontend) (Angular 21 servido via Nginx).

---

## 📝 Autor

Este projeto é desenvolvido por **Nicolas Bezerra Bini**.
