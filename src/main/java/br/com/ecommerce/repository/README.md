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
  - `Page<Product> findByNameContainingIgnoreCase(String search, Pageable pageable)` *(atualmente não utilizada)*.
- **`PurchaseOrderRepository`** (`JpaRepository<PurchaseOrder, String>`):
  - `List<PurchaseOrder> findByUserId(String userId)`
- **`PaymentRepository`** (`JpaRepository<Payment, String>`):
  - `Optional<Payment> findByOrderId(String orderId)`

## Dependências Internas e Externas
- **Internas**: `br.com.ecommerce.model.*` (`User`, `Category`, `Product`, `PurchaseOrder`, `Payment`).
- **Externas**: `org.springframework.data.jpa.repository.JpaRepository`, `org.springframework.data.domain.Page`, `org.springframework.data.domain.Pageable`.

## Módulos Relacionados
- `br.com.ecommerce.service`: único consumidor dos repositórios.
- `br.com.ecommerce.model`: entidades gerenciadas pelos repositórios.

## Pontos de Entrada
Proxies gerados em tempo de execução pelo Spring Data JPA para as 5 interfaces do pacote.

## Fluxos Importantes
- Autenticação e cadastro (`UserRepository.findByEmail`);
- Baixa e consulta de estoque (`ProductRepository.findById` / `save`);
- Persistência e listagem de pedidos (`PurchaseOrderRepository.saveAndFlush` / `findByUserId`);
- Garantia de pagamento único por pedido (`PaymentRepository.findByOrderId`).

## Arquivos Críticos
- `UserRepository.java`
- `ProductRepository.java`
- `PurchaseOrderRepository.java`
- `PaymentRepository.java`
- `CategoryRepository.java`

## Observações Técnicas e Débitos Identificados
- **Método órfão**: `ProductRepository.findByNameContainingIgnoreCase(String, Pageable)` não é chamado por nenhum serviço (`CatalogService.products` usa `findAll()` e filtra em memória).
- **Falta de `@EntityGraph` / `JOIN FETCH` em `PurchaseOrderRepository.findByUserId`**: com `spring.jpa.open-in-view: false`, retornar `PurchaseOrder` com `items` (`@OneToMany` lazy) sem carregamento explícito pode gerar `LazyInitializationException` durante serialização JSON.
- **Ausência de filtro por `tenantId`**: embora `User`, `Product` e `PurchaseOrder` possuam `tenantId`, nenhuma query filtra por esse campo *(multi-tenancy foi descartado do projeto)*.
- **Sem queries atômicas ou locks para estoque**: não há `@Lock` nem `@Modifying` query para decremento seguro de estoque em concorrência.

## Regras Próprias do Módulo (Alinhamento SDD)
- **Single-tenant**: nenhuma query ou repositório deve filtrar por `tenantId`.
- **`ProductRepository` e `CategoryRepository`**:
  - Consultas públicas de catálogo devem filtrar obrigatoriamente por `ProductStatus.ACTIVE`;
  - Devem suportar busca/filtragem considerando relação N:N entre `Product` e `Category` e hierarquia de categorias sem limite de profundidade.
- **`PurchaseOrderRepository`**:
  - Garantir carregamento seguro de `items` e da futura entidade de endereço de entrega (`@EntityGraph` / `JOIN FETCH`) compatível com `open-in-view: false`.
- **Pendências do módulo**: definir queries de listagem administrativa de pedidos (se aplicável), estratégia de lock/update atômico de estoque e eventuais repositórios para carrinho ou `Idempotency-Key` persistidos.
