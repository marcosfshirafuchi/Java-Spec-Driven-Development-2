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
| **Cliente (`Role.USER`)** | JWT válido com `sub` = `user.id` e `role = USER` | Todas as consultas públicas + gerenciar próprio perfil (`GET`/`PUT`/`DELETE /api/v1/users/{id}`), manipular próprio carrinho (`/api/v1/cart/**`), listar pedidos e realizar checkout (`/api/v1/orders`), criar, confirmar e cancelar pagamentos dos próprios pedidos (`/api/v1/payments/**`). |
| **Administrador (`Role.ADMIN`)** | JWT válido com `role = ADMIN` *(atribuição apenas manual no banco H2 na versão atual)* | Todas as capacidades autenticadas + criar, editar e excluir categorias (`/api/v1/categories/**`) e produtos (`/api/v1/products/**`), além de consultar, editar ou excluir qualquer usuário (`/api/v1/users/{id}`). |

*Nota sobre multi-tenancy*: as entidades `User`, `Product` e `PurchaseOrder` possuem o campo `tenantId = "default"`, mas **não existe ator ou fluxo multi-tenant ativo** no código atual.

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
   - Consulta do carrinho do usuário com cálculo automático do total.
   - Adição de produto ativo validando quantidade solicitada + quantidade já existente no carrinho contra `product.stock`.
   - Remoção de item do carrinho pelo `productId` (recebido no parâmetro de rota `{itemId}`).
5. **Pedidos e Checkout (`OrderController`, `OrderService`)**
   - Listagem de pedidos pertencentes ao usuário autenticado.
   - Checkout transacional a partir do carrinho atual: valida estoque e status `ACTIVE`, deduz estoque, cria `PurchaseOrder` (`PENDING`) com `OrderItem`s usando o preço atual do produto e limpa o carrinho.
6. **Pagamentos Simulados (`PaymentController`, `PaymentService`)**
   - Criação idempotente (por `orderId`) de registro de pagamento (`AWAITING_CONFIRMATION`) para um pedido do próprio usuário.
   - Confirmação de pagamento exigindo header `Idempotency-Key`, atualizando `Payment.status` para `"PAID"` e `PurchaseOrder.status` para `PAID`.
   - Cancelamento de pagamento não confirmado, atualizando `Payment.status` para `"CANCELED"`, `PurchaseOrder.status` para `CANCELED` e devolvendo as quantidades ao estoque dos produtos.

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

- **Estado atual comprovado no código**: o sistema é um **MVP/base funcional de API de e-commerce** sem interface gráfica, sem integração real com gateway de pagamento (fluxo simulado), sem persistência distribuída de carrinho/sessão e sem suíte de testes funcionais/integração.
- **Papel no ecossistema do repositório**: conforme indicado pelas diretrizes do workspace (`AGENTS.md` na raiz) e pelo modelo Spec-Driven Development, este sistema funciona como **núcleo de domínio e API** sobre o qual novas especificações serão redigidas, validadas e implementadas incrementalmente.
- **Consumidor previsto**: a API será consumida por um **front-end**, que entre outras ações chamará diretamente a rota de confirmação de pagamento.
- **Nota sobre evoluções futuras**: a presença estrutural no código atual de campos como `Payment.externalId`, emissão de `refreshToken`, exigência do header `Idempotency-Key` na confirmação de pagamento e `ProductRepository.findByNameContainingIgnoreCase` indica pontos preparados para evolução incremental, enquanto o campo `tenantId` será descontinuado conforme decisão de produto abaixo.

---

## 7. Decisões de Produto Definidas (Requisitos-Alvo)

As definições abaixo foram alinhadas em entrevista de levantamento funcional e representam o **comportamento esperado do sistema** nas próximas especificações (ainda **não** totalmente refletidas no código atual):

### 7.1. Modelo de Loja (Single-Tenant)
- O sistema operará exclusivamente como **uma única loja** compartilhando todos os produtos e clientes.
- **Multi-tenancy está fora do escopo**: os resquícios estruturais (`tenantId` e prefixo `"cart:default:"`) devem ser removidos.

### 7.2. Catálogo e Categorias
- **Hierarquia ilimitada**: categorias (`Category.parent`) podem ter profundidade ilimitada de subcategorias.
- **Múltiplas categorias por produto**: um produto pode estar associado a **mais de uma categoria** (relação N:N, substituindo a restrição atual de uma única categoria).
- **Visibilidade imediata**: ao ser desativado (`INACTIVE`), o produto deve sair **imediatamente do catálogo público**.

### 7.3. Conta de Usuário e Permissões
- **Exclusão de conta restrita a `ADMIN`**: o próprio usuário **não** pode deletar a sua conta; apenas um `ADMIN` pode executar essa exclusão.
- **Alteração de senha**: o usuário autenticado pode alterar a própria senha estando logado.

### 7.4. Ciclo de Vida de Pedidos, Endereço e Cancelamento
- **Estados do pedido**: `PENDING` (aguardando pagamento) → `PAID` (pago) → `PACKING` (em separação) → `SHIPPED` (enviado) → `DELIVERED` (entregue), além de estado de cancelamento (`CANCELED`).
- **Responsabilidade pelas transições de status**:
  - O **usuário (cliente)** marca o pedido como recebido (`DELIVERED`).
  - Os demais status operacionais do fluxo (como `PACKING` e `SHIPPED`) devem ser alterados exclusivamente pelo **`ADMIN`**.
- **Visibilidade de pedidos**: a listagem atual retorna todos os pedidos do usuário sem filtro, e o `ADMIN` atualmente não possui rota para visualizar pedidos de um usuário específico.
- **Endereço de entrega**: deve existir como uma **entidade** que compõe `Order` (`PurchaseOrder`).
- **Cancelamento e restauração de estoque**:
  - **Cancelamento parcial de itens é proibido**: apenas o pedido inteiro pode ser cancelado.
  - A **restauração de estoque** só é permitida se o pedido **ainda não tiver sido marcado como enviado (`SHIPPED`)** e estiver em separação (`PACKING`) ou aguardando pagamento (`PENDING`).

### 7.5. Pagamentos
- O **front-end** deve chamar diretamente a rota de confirmação de pagamento (`POST /api/v1/payments/{id}/confirm`), mantendo o fluxo sem dependência de webhook de gateway externo neste momento.

---

## 8. Lacunas e Pontos em Aberto (Pendentes de Definição)

Os pontos abaixo foram identificados durante a análise e ainda precisam ser respondidos em futuras especificações de produto:

- **Cancelamento de pedido já pago (`PAID` / `PACKING`)**: definir se apenas `ADMIN` ou também o cliente pode cancelar após pagamento, e se o pagamento passa para status `REFUNDED` (reembolsado) ou `CANCELED`.
- **Operação administrativa de pedidos**: definir como o `ADMIN` consultará/listará pedidos (todos, por status ou por usuário) para conseguir avançá-los para `PACKING` e `SHIPPED`.
- **Endereço de entrega e frete**: definir se o endereço fica salvo também no perfil do usuário ou apenas como registro vinculado ao `Order`, e se haverá cálculo/campo de valor de frete.
- **Expiração e reserva de estoque**: definir se pedidos `PENDING` expiram automaticamente após um prazo e se há reserva de estoque no carrinho ou apenas no checkout.
- **Operações complementares no carrinho**: definir necessidade de atualização direta de quantidade e limpeza total do carrinho.
- **Troca de senha e exclusão de registros com histórico**: definir se a alteração de senha exige a senha atual e se a exclusão administrativa de produtos/usuários com pedidos históricos deve usar *soft delete* (inativação/anonimização) ou bloqueio.
- **Bootstrap de `ADMIN`**: definir mecanismo oficial de criação do primeiro administrador (seed inicial, variável de ambiente ou CLI) sem edição manual no H2.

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
