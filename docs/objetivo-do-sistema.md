# Objetivo do Sistema

> **Documento oficial de visão de produto e negócio (Spec-Driven Development)**
> Baseado estritamente nas funcionalidades, fluxos, entidades e regras implementadas em `ecommerce-springboot/`.

---

## 1. Propósito Principal do Sistema

O sistema **ecommerce-springboot** é uma **API REST de backend para comércio eletrônico (e-commerce)** que provê os serviços essenciais de:

1. Cadastro e autenticação de usuários com tokens JWT;
2. Gestão e consulta de catálogo hierárquico de categorias e produtos com estoque;
3. Gerenciamento de carrinho de compras por usuário autenticado;
4. Conversão de carrinho em pedido de compra com baixa de estoque;
5. Ciclo de criação, confirmação idempotente (por estado) e cancelamento de pagamentos com estorno de estoque.

Conforme documentado em `README.md` e `README-SEM-DOCKER.md`, o projeto foi concebido originalmente como **conversão funcional de referência** de uma API Node.js/Express/Prisma para Java 21 + Spring Boot 3 e posteriormente simplificado para execução **100% local, sem Docker** (banco H2 em arquivo e estado de carrinho em memória).

---

## 2. Problemas que o Sistema Resolve

Com base no comportamento implementado no código-fonte, a aplicação resolve os seguintes problemas operacionais de um backend de e-commerce:

- **Controle de identidade e acesso**: registra usuários com hash de senha (`BCrypt`), autentica credenciais e protege operações privadas por JWT (`HS256`) e papéis (`USER` / `ADMIN`).
- **Organização de catálogo e descoberta de produtos**: estrutura produtos vinculados a categorias (com suporte a categoria pai via `Category.parent`), permitindo listagem paginada e filtragem por texto no nome e por categoria.
- **Consistência básica entre carrinho, pedido e estoque**:
  - Impede adição ao carrinho e finalização de compra de produtos inativos (`ProductStatus.INACTIVE`) ou sem estoque suficiente;
  - Garante atomicidade transacional na criação do pedido (`OrderService.checkout`) para decrementar o estoque dos produtos e limpar o carrinho somente em caso de sucesso;
  - Restaura o estoque dos produtos caso o pagamento seja cancelado antes da confirmação (`PaymentService.cancel`).
- **Prevenção contra dupla confirmação de pagamento**: impede que um pagamento já confirmado (`PAID`) altere novamente o pedido ou que um pagamento cancelado (`CANCELED`) seja confirmado posteriormente, exigindo também o header `Idempotency-Key` na chamada de confirmação.
- **Baixa fricção de execução local**: elimina dependências externas de infraestrutura (Docker, PostgreSQL, Redis) para facilitar desenvolvimento, estudo e evolução guiada por especificações (Spec-Driven Development).

---

## 3. Atores Envolvidos

Os atores são definidos pelo enum `br.com.ecommerce.model.Role` (`USER`, `ADMIN`) e pelas regras de `SecurityConfig` e controllers:

| Ator | Forma de Identificação no Sistema | Capacidades Implementadas |
|---|---|---|
| **Visitante (Anônimo)** | Requisição sem token JWT | Registrar conta (`POST /api/v1/auth/register`), autenticar (`POST /api/v1/auth/login`), listar/detalhar categorias (`GET /api/v1/categories/**`) e produtos (`GET /api/v1/products/**`). |
| **Cliente (`Role.USER`)** | JWT válido com `sub` = `user.id` e `role = USER` | Todas as consultas públicas + gerenciar próprio perfil (`GET`/`PUT`/`DELETE /api/v1/users/{id}`), manipular próprio carrinho (`/api/v1/cart/**`), listar próprios pedidos (`GET /api/v1/orders`), finalizar checkout com `DeliveryAddress` (`POST /api/v1/orders`), criar/confirmar pagamentos dos próprios pedidos, cancelar próprios pedidos apenas em `PENDING` e confirmar recebimento (`POST /api/v1/orders/{id}/deliver`) quando `SHIPPED`. |
| **Administrador (`Role.ADMIN`)** | JWT válido com `role = ADMIN` *(provisionado localmente via `AdminSeedConfig`)* | Todas as capacidades autenticadas + criar, editar e excluir categorias (`/api/v1/categories/**`) e produtos (`/api/v1/products/**`), consultar, editar ou excluir qualquer usuário (`/api/v1/users/{id}`), listar/filtrar/paginar pedidos da loja (`GET /api/v1/admin/orders`), consultar pedido por ID, avançar status (`PAID` → `PACKING` → `SHIPPED`), cancelar pedidos em `PENDING`/`PAID`/`PACKING` e confirmar estorno simulado (`POST /api/v1/admin/payments/{id}/refund`). |

*Nota sobre multi-tenancy*: o sistema opera como **loja única (single-tenant)**; o campo `tenantId` e o prefixo `"cart:default:"` foram removidos.

---

## 4. Funcionalidades Centrais Implementadas

1. **Autenticação e Conta (`AuthController`, `AuthService`)**
   - Registro de usuário com nome, e-mail único e senha mínima de 6 caracteres (sempre criado como `Role.USER`).
   - Login por e-mail e senha com retorno dos dados básicos do usuário + `accessToken` (15 min) e `refreshToken` (7 dias).
   - *(Limitação existente: não há endpoint para renovar token usando `refreshToken`).*
2. **Gestão de Usuários (`UserController`, `UserService`)**
   - Consulta, atualização parcial (nome, e-mail, senha) e exclusão de conta restritas ao próprio titular ou a um `ADMIN`.
3. **Catálogo de Categorias e Produtos (`CatalogController`, `CatalogService`)**
   - Listagem e consulta individual de categorias (suporte a `parentId` opcional para hierarquia).
   - Listagem paginada de produtos com filtro opcional por `search` (substring case-insensitive no nome) e `categoryId`.
   - CRUD administrativo de categorias e produtos (SKU único, preço `>= 0.0`, estoque `>= 0`, status `ACTIVE`/`INACTIVE`).
4. **Carrinho de Compras (`CartController`, `CartService`)**
   - Consulta do carrinho do usuário com cálculo automático do total (chave single-tenant `"cart:" + userId`).
   - Adição de produto ativo validando quantidade solicitada + quantidade já existente no carrinho contra `product.stock`.
   - Remoção de item do carrinho pelo `productId` (recebido no parâmetro de rota `{itemId}`).
5. **Pedidos, Endereço de Entrega e Gestão Administrativa (`OrderController`, `AdminOrderController`, `OrderService`)**
   - Listagem própria do cliente (`GET /api/v1/orders`) sem paginação ou filtros (`FR-009`), incluindo itens, pagamento e `DeliveryAddress`.
   - Checkout transacional com `DeliveryAddress` obrigatório (entidade One-to-One histórica imutável): valida estoque e status `ACTIVE` sob lock pessimista, debita estoque, cria `PurchaseOrder` (`PENDING`) com `OrderItem`s e limpa o carrinho.
   - Rotas administrativas (`ADMIN`) para listagem paginada/ordenada/filtrável por `userId` e `status`, consulta por ID e transição `PAID` → `PACKING` → `SHIPPED`.
   - Confirmação de recebimento (`SHIPPED` → `DELIVERED`) exclusiva do cliente titular.
   - Cancelamento integral via `DELETE /api/v1/orders/{id}` (`PENDING` por titular ou `ADMIN`; `PAID`/`PACKING` apenas `ADMIN`; proibido em `SHIPPED`/`DELIVERED`/`CANCELED`; cancelamento parcial bloqueado) com restauração única e atômica de estoque.
6. **Pagamentos Simulados e Estorno (`PaymentController`, `AdminPaymentController`, `PaymentService`)**
   - Criação idempotente (por `orderId`) de pagamento (`PaymentStatus.AWAITING_CONFIRMATION`) para pedido `PENDING` do próprio usuário.
   - Confirmação de pagamento exigindo header `Idempotency-Key`, atualizando `Payment.status` e `PurchaseOrder.status` para `PAID` com lock ordenado (`PurchaseOrder` → `Payment`).
   - Cancelamento de pagamento (`POST /api/v1/payments/{id}/cancel`) delegado ao fluxo atômico de cancelamento de pedido: pagamentos não confirmados vão para `CANCELED`; pagamentos confirmados vão para `REFUND_PENDING` e evoluem para `REFUNDED` via estorno simulado idempotente por `ADMIN` (`POST /api/v1/admin/payments/{id}/refund`).

---

## 5. Principais Fluxos de Negócio

### 5.1. Fluxo Completo de Compra (End-to-End)

```mermaid
sequenceDiagram
    actor U as Usuário (USER)
    participant Auth as AuthController/Service
    participant Cat as CatalogController/Service
    participant Cart as CartController/Service
    participant Order as OrderController/Service
    participant Pay as PaymentController/Service

    U->>Auth: POST /api/v1/auth/register ou /login
    Auth-->>U: accessToken + refreshToken (JWT)
    U->>Cat: GET /api/v1/products?search=...&categoryId=...
    Cat-->>U: Lista paginada de produtos
    U->>Cart: POST /api/v1/cart/items {productId, quantity}
    Cart-->>U: Carrinho atualizado e total
    U->>Order: POST /api/v1/orders (Checkout)
    Order->>Cart: Lê itens e limpa após sucesso
    Order-->>U: PurchaseOrder (status PENDING, estoque reduzido)
    U->>Pay: POST /api/v1/payments {orderId}
    Pay-->>U: Payment (status AWAITING_CONFIRMATION)
    alt Confirmação
        U->>Pay: POST /api/v1/payments/{id}/confirm (Idempotency-Key)
        Pay-->>U: Payment PAID / Order PAID
    else Cancelamento
        U->>Pay: POST /api/v1/payments/{id}/cancel
        Pay-->>U: Payment CANCELED / Order CANCELED (estoque estornado)
    end
```

### 5.2. Fluxo Administrativo de Catálogo
1. Administrador autentica-se com JWT contendo `role = ADMIN`.
2. Cria categorias (`POST /api/v1/categories`), opcionalmente referenciando `parentId`.
3. Cadastra produtos (`POST /api/v1/products`) associados a uma `categoryId` existente, com `sku` único, `price` e `stock`.
4. Atualiza ou remove produtos/categorias conforme necessidade (`PUT`/`DELETE`).

---

## 6. Visão de Produto

*Observação explícita: os itens de visão evolutiva abaixo que extrapolam o estado atual do código são marcados como **Hipótese**.*

- **Estado atual comprovado no código**: o núcleo de pedidos, entrega e cancelamento da spec `001-order-lifecycle-delivery-cancellation` está implementado e validado por testes automatizados (`55` JUnit 5 + suíte Postman), mantendo operação local sem gateway real e carrinho volátil em memória.
- **Papel no ecossistema do repositório**: conforme indicado pelas diretrizes do workspace (`AGENTS.md` na raiz) e pelo modelo Spec-Driven Development, este sistema funciona como **núcleo de domínio e API** sobre o qual novas especificações são redigidas, validadas e implementadas incrementalmente.
- **Nota sobre evoluções futuras**: a presença estrutural no código atual de campos como `Payment.externalId` e emissão de `refreshToken` indica pontos preparados para futura evolução incremental.

---

## 7. Decisões de Produto Definidas (Implementadas vs. Pendentes)

### 7.1. Já Implementado na Spec `001-order-lifecycle-delivery-cancellation`
- **Modelo de Loja (Single-Tenant)**: `tenantId` e prefixo `"cart:default:"` removidos; operação exclusiva como loja única.
- **Ciclo de Vida de Pedidos, Endereço e Cancelamento**: estados `PENDING` → `PAID` → `PACKING` → `SHIPPED` → `DELIVERED` (+ `CANCELED`); `DeliveryAddress` como entidade histórica imutável em composição One-to-One com `PurchaseOrder`; `USER` confirma recebimento (`DELIVERED`) e `ADMIN` gerencia `PACKING`/`SHIPPED` e listagens administrativas paginadas/filtráveis; cancelamento parcial proibido; restauração única de estoque para `PENDING`/`PAID`/`PACKING`; pagamentos não confirmados vão para `CANCELED` e confirmados para `REFUND_PENDING` → `REFUNDED` via estorno simulado por `ADMIN`.
- **Pagamentos e Seed Local**: confirmação de pagamento acionada diretamente pelo front-end e bootstrap local de `ADMIN` via `AdminSeedConfig`.

### 7.2. Requisitos-Alvo Ainda Pendentes de Futuras Specs
- **Catálogo e Categorias**: hierarquia ilimitada em consultas, vínculo N:N entre `Product` e `Category` e remoção imediata de produtos `INACTIVE` das listagens públicas.
- **Conta de Usuário e Permissões**: restrição de `DELETE /api/v1/users/{id}` exclusivamente a `ADMIN` (usuário comum não pode deletar a própria conta), mantendo alteração de senha pelo usuário logado.

---

## 8. Lacunas e Pontos em Aberto (Pendentes de Definição)

Os pontos abaixo permanecem em aberto para futuras especificações de produto:

- **Endereço salvo no perfil e frete**: definir se haverá endereços salvos no perfil do usuário e cálculo/campo de valor de frete.
- **Expiração e reserva de estoque**: definir se pedidos `PENDING` expiram automaticamente após um prazo e se há reserva de estoque no carrinho ou apenas no checkout.
- **Operações complementares no carrinho**: definir necessidade de atualização direta de quantidade, limpeza total do carrinho e persistência no H2.
- **Troca de senha e exclusão de registros com histórico**: definir se a alteração de senha exige a senha atual e se a exclusão administrativa de produtos/usuários com pedidos históricos deve usar *soft delete* (inativação/anonimização) ou bloqueio.
- **Renovação de sessão JWT**: definir endpoint `/auth/refresh` e bloqueio do uso de `refreshToken` como token de acesso.

---

## 9. Contexto Operacional do Sistema

- **Ambiente alvo atual**: execução **exclusivamente local** em máquina de desenvolvimento (JDK 21, Maven, IDE ou terminal), sem Docker.
- **Persistência**:
  - Dados relacionais persistidos em arquivo H2 local (`./data/ecommerce.mv.db` relativo ao diretório de execução `ecommerce-springboot/`).
  - Console H2 exposto em `http://localhost:8080/h2-console` (sem autenticação na camada Security, uso exclusivo para desenvolvimento local).
  - Schema gerenciado automaticamente pelo Hibernate (`ddl-auto: update`), sem scripts de migration (Flyway/Liquibase).
- **Estado em memória**: carrinhos residem na memória heap da instância JVM (`ConcurrentHashMap` em `CartService`) e são perdidos a cada reinício.
- **Porta e URL base**: `http://localhost:8080/api/v1` (configurável via variável de ambiente `PORT`).
- **Segurança operacional**:
  - O segredo JWT possui valor padrão de desenvolvimento em `application.yml` (`JWT_SECRET`).
  - As configurações atuais (`ddl-auto: update`, console H2 aberto, pagamento simulado, carrinho em memória, ausência de HTTPS/rate limiting/observabilidade) **não são adequadas para produção**.
