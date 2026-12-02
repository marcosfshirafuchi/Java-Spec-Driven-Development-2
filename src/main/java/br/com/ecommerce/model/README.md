# Módulo `br.com.ecommerce.model`

## Objetivo do Módulo
Definir as entidades de domínio persistidas via JPA/Hibernate no banco H2 e os tipos enumerados que representam papéis e estados de negócio.

## Responsabilidade Principal
Modelar o esquema relacional (`users`, `categories`, `products`, `orders`, `order_items`, `payments`), relacionamentos entre tabelas, restrições básicas de coluna e valores padrão.

## Funcionalidades Existentes
### Entidades JPA
- **`User`** (`@Table(name = "users")`): `id` (UUID String), `name`, `email` (`unique`, `nullable = false`), `password` (`@JsonIgnore`), `role` (`Role.USER`), `tenantId` (`"default"`), `createdAt`, `updatedAt`.
- **`Category`** (`@Table(name = "categories")`): `id`, `name`, `parent` (`@ManyToOne(fetch = LAZY)`, `@JsonIgnore`, auto-relacionamento `parent_id`), `createdAt`, `updatedAt`.
- **`Product`** (`@Table(name = "products", indexes = @Index(columnList = "name"))`): `id`, `name`, `description` (até 4000 chars), `sku` (`unique`, `nullable = false`), `price` (`BigDecimal(10,2)`), `stock` (`int = 0`), `status` (`ProductStatus.ACTIVE`), `tenantId` (`"default"`), `category` (`@ManyToOne(optional = false)`), `createdAt`, `updatedAt`.
- **`PurchaseOrder`** (`@Table(name = "orders")`): `id`, `user` (`@ManyToOne(optional = false)`), `status` (`OrderStatus.PENDING`), `totalValue` (`BigDecimal(10,2) = 0`), `tenantId` (`"default"`), `items` (`@OneToMany(mappedBy = "order", cascade = ALL, orphanRemoval = true)`), `createdAt`, `updatedAt`.
- **`OrderItem`** (`@Table(name = "order_items")`): `id`, `order` (`@ManyToOne(fetch = LAZY)`, `@JsonIgnore`), `product` (`@ManyToOne(optional = false)`), `quantity`, `price` (`BigDecimal(10,2)`).
- **`Payment`** (`@Table(name = "payments")`): `id`, `order` (`@OneToOne(optional = false)`, `order_id` `unique = true`), `status` (`String = "AWAITING_CONFIRMATION"`), `externalId`, `createdAt`, `updatedAt`.

### Enums
- **`Role`**: `USER`, `ADMIN`
- **`ProductStatus`**: `ACTIVE`, `INACTIVE`
- **`OrderStatus`**: `PENDING`, `PAID`, `CANCELED`

## Dependências Internas e Externas
- **Internas**: nenhuma (camada base do projeto; não depende de `repository`, `service`, `controller` ou `config`).
- **Externas**: `jakarta.persistence.*`, `com.fasterxml.jackson.annotation.JsonIgnore`, `java.math.BigDecimal`, `java.time.Instant`, `java.util.UUID`.

## Módulos Relacionados
- `br.com.ecommerce.repository`: parametriza os repositórios `JpaRepository`.
- `br.com.ecommerce.service`: instancia e manipula diretamente os atributos públicos das entidades.
- `br.com.ecommerce.controller`: serializa indiretamente estas entidades em respostas JSON.

## Pontos de Entrada
Classes anotadas com `@Entity` descobertas pelo Hibernate/JPA na inicialização.

## Fluxos Importantes
- Geração de chaves primárias na aplicação (`UUID.randomUUID().toString()`);
- Cascata de criação/remoção de `OrderItem` a partir de `PurchaseOrder.items` (`CascadeType.ALL`, `orphanRemoval = true`);
- Relação `1:1` única entre `Payment` e `PurchaseOrder` garantida por constraint `unique = true` em `order_id`.

## Arquivos Críticos
- `User.java`, `Product.java`, `Category.java`, `PurchaseOrder.java`, `OrderItem.java`, `Payment.java`
- `Role.java`, `ProductStatus.java`, `OrderStatus.java`

## Observações Técnicas e Débitos Identificados
- **Atributos `public` sem encapsulamento**: todas as entidades expõem campos diretamente, permitindo mutações arbitrárias fora da camada de domínio e dificultando invariantes.
- **Campos órfãos / não utilizados**:
  - `tenantId` em `User`, `Product` e `PurchaseOrder` nunca é lido ou filtrado *(será removido por decisão single-tenant)*.
  - `Payment.externalId` nunca é preenchido ou consultado.
- **Inconsistência de tipagem em `Payment.status`**: definido como `String` (`"AWAITING_CONFIRMATION"`, `"PAID"`, `"CANCELED"`) em vez de um enum dedicado, ao contrário de `Role`, `ProductStatus` e `OrderStatus`.
- **Acoplamento com Jackson**: `@JsonIgnore` nas entidades existe porque os controllers serializam entidades JPA diretamente em vez de DTOs.
- **Falta de `@Version`**: nenhuma entidade possui controle de concorrência otimista (crítico especialmente em `Product.stock`).
- **`updatedAt` não atualizado em todos os fluxos**: embora `Payment`, `PurchaseOrder` e `Product` tenham `updatedAt`, `OrderService.checkout` e `PaymentService.confirm`/`cancel` não atualizam `updatedAt` ao modificar `Product.stock`, `PurchaseOrder.status` ou `Payment.status`.

## Regras Próprias do Módulo (Alinhamento SDD)
- **Single-tenant**: remover o campo `tenantId` de `User`, `Product` e `PurchaseOrder`.
- **`Category` e `Product`**:
  - `Category.parent` suporta árvore de categorias sem limite de profundidade;
  - Relacionamento entre `Product` e `Category` deve evoluir de `@ManyToOne` (categoria única) para **N:N** (múltiplas categorias por produto).
- **`PurchaseOrder`, `OrderStatus` e Endereço de Entrega**:
  - Criar entidade de **Endereço de Entrega** compondo `PurchaseOrder`;
  - Expandir `OrderStatus` para suportar `PENDING`, `PAID`, `PACKING`, `SHIPPED`, `DELIVERED` e `CANCELED`.
- **Pendências do módulo**: definir uso de `@Version` em `Product`, enum dedicado para `Payment.status` (incluindo eventual `REFUNDED`), eventuais entidades de carrinho/`Idempotency-Key` e atributos de *soft delete* ou frete.
