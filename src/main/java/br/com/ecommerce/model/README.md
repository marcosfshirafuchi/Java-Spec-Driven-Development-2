# Módulo `br.com.ecommerce.model`

## Objetivo do Módulo
Definir as entidades de domínio persistidas via JPA/Hibernate no banco H2 e os tipos enumerados que representam papéis e estados de negócio.

## Responsabilidade Principal
Modelar o esquema relacional (`users`, `categories`, `products`, `orders`, `delivery_addresses`, `order_items`, `payments`), relacionamentos entre tabelas, controle de versão otimista (`@Version`) e regras de transição de estados.

## Funcionalidades Existentes
### Entidades JPA
- **`User`** (`@Table(name = "users")`): `id` (UUID String), `name`, `email` (`unique`, `nullable = false`), `password` (`@JsonIgnore`), `role` (`Role.USER`), `createdAt`, `updatedAt`.
- **`Category`** (`@Table(name = "categories")`): `id`, `name`, `parent` (`@ManyToOne(fetch = LAZY)`, `@JsonIgnore`, auto-relacionamento `parent_id`), `createdAt`, `updatedAt`.
- **`Product`** (`@Table(name = "products", indexes = @Index(columnList = "name"))`): `id`, `name`, `description` (até 4000 chars), `sku` (`unique`, `nullable = false`), `price` (`BigDecimal(10,2)`), `stock` (`int = 0`), `status` (`ProductStatus.ACTIVE`), `category` (`@ManyToOne(optional = false)`), `version` (`@Version`), `createdAt`, `updatedAt`.
- **`PurchaseOrder`** (`@Table(name = "orders")`): `id`, `user` (`@ManyToOne(optional = false)`), `status` (`OrderStatus.PENDING`, `@JdbcTypeCode(SqlTypes.VARCHAR)`, `length = 32`), `totalValue` (`BigDecimal(10,2) = 0`), `deliveryAddress` (`@OneToOne(optional = false, cascade = ALL, orphanRemoval = true)`), `items` (`@OneToMany(mappedBy = "order", cascade = ALL, orphanRemoval = true)`), `version` (`@Version`), `createdAt`, `updatedAt`.
- **`DeliveryAddress`** (`@Table(name = "delivery_addresses")`): registro histórico imutável do pedido (`id`, `recipientName`, `zipCode`, `street`, `number`, `complement` opcional, `neighborhood`, `city`, `state`, `country`, `createdAt`).
- **`OrderItem`** (`@Table(name = "order_items")`): `id`, `order` (`@ManyToOne(fetch = LAZY)`, `@JsonIgnore`), `product` (`@ManyToOne(optional = false)`), `quantity`, `price` (`BigDecimal(10,2)`).
- **`Payment`** (`@Table(name = "payments")`): `id`, `order` (`@OneToOne(optional = false)`, `order_id` `unique = true`), `status` (`PaymentStatus.AWAITING_CONFIRMATION`, `@JdbcTypeCode(SqlTypes.VARCHAR)`, `length = 32`), `externalId`, `idempotencyKey`, `version` (`@Version`), `createdAt`, `updatedAt`.

### Enums
- **`Role`**: `USER`, `ADMIN`
- **`ProductStatus`**: `ACTIVE`, `INACTIVE`
- **`OrderStatus`**: `PENDING`, `PAID`, `PACKING`, `SHIPPED`, `DELIVERED`, `CANCELED` (com métodos `canTransitionToAdmin`, `canDeliver`, `isCancelableBy`, `restoresStockOnCancel`)
- **`PaymentStatus`**: `AWAITING_CONFIRMATION`, `PAID`, `CANCELED`, `REFUND_PENDING`, `REFUNDED` (com métodos `statusOnOrderCancellation`, `canConfirmRefund`, `isAlreadyRefunded`)

## Dependências Internas e Externas
- **Internas**: nenhuma (camada base do projeto; não depende de `repository`, `service`, `controller` ou `config`).
- **Externas**: `jakarta.persistence.*`, `org.hibernate.annotations.JdbcTypeCode`, `org.hibernate.type.SqlTypes`, `com.fasterxml.jackson.annotation.JsonIgnore`, `java.math.BigDecimal`, `java.time.Instant`, `java.util.UUID`.

## Módulos Relacionados
- `br.com.ecommerce.repository`: parametriza os repositórios `JpaRepository`.
- `br.com.ecommerce.service`: instancia e manipula diretamente os atributos públicos das entidades.
- `br.com.ecommerce.controller`: serializa entidades nos módulos legados (`CatalogController`, `UserController`).

## Pontos de Entrada
Classes anotadas com `@Entity` descobertas pelo Hibernate/JPA na inicialização.

## Fluxos Importantes
- Geração de chaves primárias na aplicação (`UUID.randomUUID().toString()`);
- Composição 1:1 obrigatória e imutável entre `PurchaseOrder` e `DeliveryAddress`;
- Cascata de criação/remoção de `OrderItem` a partir de `PurchaseOrder.items` (`CascadeType.ALL`, `orphanRemoval = true`);
- Relação `1:1` única entre `Payment` e `PurchaseOrder` garantida por constraint `unique = true` em `order_id`.

## Arquivos Críticos
- `User.java`, `Product.java`, `Category.java`, `PurchaseOrder.java`, `DeliveryAddress.java`, `OrderItem.java`, `Payment.java`
- `Role.java`, `ProductStatus.java`, `OrderStatus.java`, `PaymentStatus.java`

## Observações Técnicas e Débitos Identificados
- **Atributos `public` sem encapsulamento**: todas as entidades expõem campos diretamente.
- **Campo não utilizado**: `Payment.externalId` nunca é preenchido ou consultado (sem gateway externo nesta etapa).
- **Acoplamento com Jackson**: `@JsonIgnore` permanece nas entidades usadas por controllers legados.

## Regras Próprias do Módulo (Alinhamento SDD)
- **Já implementado via Spec 001**:
  - Single-tenant (`tenantId` removido de `User`, `Product` e `PurchaseOrder`);
  - `DeliveryAddress` compondo `PurchaseOrder`, `OrderStatus` expandido (`PENDING`..`DELIVERED` + `CANCELED`), `PaymentStatus` tipado como enum (incluindo `REFUND_PENDING` e `REFUNDED`) e `@Version` em `Product`, `PurchaseOrder` e `Payment`.
- **Pendente de futuras specs (`Category` e `Product`)**:
  - Evoluir relação `Product` ↔ `Category` de `@ManyToOne` para **N:N** e definir atributos de *soft delete* ou frete caso especificados.
