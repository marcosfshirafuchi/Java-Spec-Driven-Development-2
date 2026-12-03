# Módulo `br.com.ecommerce.repository`

## Objetivo do Módulo
Fornecer a camada de acesso a dados (DAO/Repository) sobre as entidades JPA no banco relacional H2.

## Responsabilidade Principal
Expor operações CRUD padrão e consultas derivadas por convenção de nomes do Spring Data JPA, isolando queries de persistência da camada de negócios.

## Funcionalidades Existentes
- **`UserRepository`** (`JpaRepository<User, String>`):
  - `Optional<User> findByEmail(String email)`
- **`CategoryRepository`** (`JpaRepository<Category, String>`):
  - Apenas operações herdadas de `JpaRepository`.
- **`ProductRepository`** (`JpaRepository<Product, String>`):
  - `Page<Product> findByNameContainingIgnoreCase(String search, Pageable pageable)` *(atualmente não utilizada)*
  - `Optional<Product> findByIdForUpdate(String id)` com `@Lock(LockModeType.PESSIMISTIC_WRITE)` para baixa e restauração atômica de estoque.
- **`PurchaseOrderRepository`** (`JpaRepository<PurchaseOrder, String>`, `JpaSpecificationExecutor<PurchaseOrder>`):
  - `List<PurchaseOrder> findByUserIdOrderByCreatedAtDesc(String userId)` (`@EntityGraph` com `items`, `items.product`, `deliveryAddress`, `user`)
  - `List<PurchaseOrder> findByUserId(String userId)` (`@EntityGraph`)
  - `Optional<PurchaseOrder> findWithDetailsById(String id)` (`@EntityGraph`)
  - `Optional<PurchaseOrder> findByIdForUpdate(String id)` com `@Lock(LockModeType.PESSIMISTIC_WRITE)`.
- **`PaymentRepository`** (`JpaRepository<Payment, String>`):
  - `Optional<String> findOrderIdById(String id)`
  - `Optional<Payment> findByOrderId(String orderId)`
  - `List<Payment> findByOrderIdIn(Collection<String> orderIds)`
  - `Optional<Payment> findByIdForUpdate(String id)` e `Optional<Payment> findByOrderIdForUpdate(String orderId)` com `@Lock(LockModeType.PESSIMISTIC_WRITE)`.

## Dependências Internas e Externas
- **Internas**: `br.com.ecommerce.model.*` (`User`, `Category`, `Product`, `PurchaseOrder`, `Payment`).
- **Externas**: `org.springframework.data.jpa.repository.*`, `jakarta.persistence.LockModeType`, `org.springframework.data.domain.Page`, `org.springframework.data.domain.Pageable`.

## Módulos Relacionados
- `br.com.ecommerce.service`: único consumidor dos repositórios.
- `br.com.ecommerce.model`: entidades gerenciadas pelos repositórios.

## Pontos de Entrada
Proxies gerados em tempo de execução pelo Spring Data JPA para as 5 interfaces do pacote.

## Fluxos Importantes
- Autenticação e cadastro (`UserRepository.findByEmail`);
- Baixa e restauração segura de estoque (`ProductRepository.findByIdForUpdate` / `save`);
- Persistência, listagem segura (`@EntityGraph` compatível com `open-in-view: false`), listagem administrativa dinâmica (`JpaSpecificationExecutor`) e travamento de pedidos (`PurchaseOrderRepository.findByIdForUpdate`);
- Consulta e travamento de pagamento único por pedido (`PaymentRepository.findByOrderId`, `findOrderIdById`, `findByIdForUpdate`, `findByOrderIdForUpdate`).

## Arquivos Críticos
- `UserRepository.java`
- `ProductRepository.java`
- `PurchaseOrderRepository.java`
- `PaymentRepository.java`
- `CategoryRepository.java`

## Observações Técnicas e Débitos Identificados
- **Método órfão**: `ProductRepository.findByNameContainingIgnoreCase(String, Pageable)` continua sem uso por `CatalogService.products`.
- **Carregamento seguro e locks implementados em pedidos/pagamentos/estoque**: `@EntityGraph`, `JpaSpecificationExecutor` e `@Lock(PESSIMISTIC_WRITE)` implementados conforme spec 001.

## Regras Próprias do Módulo (Alinhamento SDD)
- **Single-tenant**: nenhuma query ou repositório filtra por `tenantId`.
- **`PurchaseOrderRepository`, `ProductRepository` e `PaymentRepository` (Spec 001 implementada)**: carregamentos com `@EntityGraph` compatíveis com `open-in-view: false`, listagem administrativa via `Specification` e locks pessimistas em ordem única.
- **Pendente para futuras specs (`ProductRepository` / `CategoryRepository`)**: consultas públicas filtrando por `ProductStatus.ACTIVE`, relação N:N `Product`/`Category` e hierarquia de categorias sem limite de profundidade.
