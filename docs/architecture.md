# Arquitetura do Sistema

> **Documento oficial de referência arquitetural (Spec-Driven Development)**
> Baseado exclusivamente na análise estática do código-fonte, configurações e dependências existentes em `ecommerce-springboot/`.

---

## 1. Visão Arquitetural do Projeto

O sistema **ecommerce-springboot** (`br.com.ecommerce:ecommerce-springboot:1.0.0`) é um **monólito modular em camadas**, construído em **Java 21** com **Spring Boot 3.5.6** e **Maven**, expondo uma **API RESTful stateless** sob o prefixo base `/api/v1`.

De acordo com o histórico registrado nos arquivos `README.md` e `README-SEM-DOCKER.md` do projeto, a base de código atual é uma conversão de um projeto originalmente escrito em Node.js/Express/Prisma, posteriormente adaptada para execução **100% local e sem Docker**, utilizando:

- **Spring Web** (`spring-boot-starter-web`) para camada HTTP/REST e serialização JSON (Jackson);
- **Spring Security + OAuth2 Resource Server** (`spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server`) com tokens JWT assinados via **HMAC-SHA256 (`HS256`)** usando Nimbus JOSE+JWT;
- **Spring Data JPA / Hibernate** com **H2 Database** em modo arquivo (`jdbc:h2:file:./data/ecommerce;DB_CLOSE_ON_EXIT=FALSE`) e `ddl-auto: update`;
- **Jakarta Bean Validation** (`spring-boot-starter-validation`) para validação declarativa de payloads de entrada;
- **Estado volátil em memória** (`ConcurrentHashMap`) no serviço de carrinho (`CartService`).

### Diagrama de Camadas e Dependências Reais

```mermaid
flowchart TD
    Client["Cliente HTTP / API Consumer"] --> Security["config.SecurityConfig (FilterChain / JWT HS256)"]
    Security --> Controllers["controller.* (REST Controllers)"]
    Controllers -->|exceções tratadas por| ErrorHandler["config.ErrorHandler (@RestControllerAdvice)"]
    Controllers --> Services["service.* (Regras de Negócio e Orquestração)"]
    ErrorHandler -.->|depende diretamente de| ApiEx["service.ApiException"]
    Services --> Repositories["repository.* (Spring Data JPA)"]
    Services -->|estado em memória| CartMem["CartService (ConcurrentHashMap)"]
    Repositories --> Models["model.* (Entidades JPA e Enums)"]
    Repositories --> H2["H2 File DB (./data/ecommerce.mv.db)"]
```

---

## 2. Estrutura de Módulos e Pacotes

Todo o código de produção reside sob `src/main/java/br/com/ecommerce`:

| Camada / Pasta | Responsabilidade Real Observada | Artefatos |
|---|---|---|
| `br.com.ecommerce` | Ponto de entrada Spring Boot | `EcommerceApplication` |
| `br.com.ecommerce.config` | Segurança HTTP/JWT, seed local, compatibilidade H2 e tratamento global de erros | `SecurityConfig`, `ErrorHandler`, `AdminSeedConfig`, `SchemaCompatibilityConfig` |
| `br.com.ecommerce.controller` | Exposição de endpoints REST `/api/v1/*`, extração de JWT, RBAC e delegação | `AuthController`, `CatalogController`, `CartController`, `OrderController`, `AdminOrderController`, `PaymentController`, `AdminPaymentController`, `UserController` |
| `br.com.ecommerce.service` | Regras de negócio, DTOs (records), controle transacional, locks e exceções | `ApiException`, `AuthService`, `CatalogService`, `CartService`, `OrderService`, `PaymentService`, `UserService` |
| `br.com.ecommerce.repository` | Interfaces `JpaRepository` / `JpaSpecificationExecutor` e locks pessimistas | `UserRepository`, `CategoryRepository`, `ProductRepository`, `PurchaseOrderRepository`, `PaymentRepository` |
| `br.com.ecommerce.model` | Entidades JPA mapeadas e enums de domínio com regras de estado | `User`, `Role`, `Category`, `Product`, `ProductStatus`, `PurchaseOrder`, `DeliveryAddress`, `OrderItem`, `OrderStatus`, `Payment`, `PaymentStatus` |
| `src/main/resources` | Configuração de runtime da aplicação | `application.yml` |
| `src/test/java/br/com/ecommerce` | Suíte JUnit 5 (unitários, integração `MockMvc` e concorrência) + helpers | `EcommerceApplicationTests`, `unit/*`, `integration/*`, `support/TestDataHelper` |
| `src/test/resources` | Configuração isolada de testes (H2 em memória) | `application.yml` |
| `postman/` | Suíte caixa preta Postman v2.1 + environment local | `ecommerce-order-lifecycle.postman_collection.json`, `local.postman_environment.json`, `README.md` |

---

## 3. Padrões Utilizados

1. **Arquitetura em Camadas (Layered Architecture)**: separação explícita em `config` -> `controller` -> `service` -> `repository` -> `model`.
2. **Injeção de Dependências via Construtor**: todos os controllers e services recebem suas dependências por construtor único, sem uso de `@Autowired` em atributos.
3. **Stateless REST + Bearer JWT**: gerenciamento de sessão `SessionCreationPolicy.STATELESS` e autenticação via OAuth2 Resource Server com chave simétrica `HS256`.
4. **DTOs com Java `record`**: contratos de entrada tipados por `record` com anotações de Bean Validation (`@NotBlank`, `@Email`, `@Size`, `@NotNull`, `@DecimalMin`, `@Min`).
5. **Envelope JSON padronizado**:
   - Respostas de sucesso nos controllers encapsuladas em `{"data": ...}` (com exceção de `CatalogController.products`, que retorna `{"data": ..., "pagination": ...}` gerado por `CatalogService.products`).
   - Respostas de erro padronizadas em `ErrorHandler` sob a chave `{"error": {"message": ..., ...}}`.
6. **Exceção de Domínio/Aplicação Centralizada**: uso de `ApiException(HttpStatus, String)` lançada pelos services e interceptada por `@RestControllerAdvice` (`ErrorHandler`).
7. **Spring Data JPA Repository Pattern**: acesso a dados via interfaces que estendem `JpaRepository<Entity, String>`.
8. **Identificadores UUID em String**: todas as entidades JPA geram seu `@Id` no construtor/inicializador de campo via `UUID.randomUUID().toString()`.

---

## 4. Regras Arquiteturais

Estas regras refletem as restrições estruturais vigentes no projeto e no workspace:

1. **Respeito estrito às camadas**:
   - `controller` não deve acessar `repository` diretamente; toda orquestração passa por `service`.
   - `repository` e `model` não dependem de `service`, `controller` ou `config`.
2. **Execução 100% local, sem Docker**:
   - Sem containers Docker, PostgreSQL ou Redis.
   - Persistência via H2 em arquivo (`./data/ecommerce.mv.db`), `spring.jpa.open-in-view: false`.
3. **Segurança por padrão (`deny-by-default`)**:
   - Toda rota não listada explicitamente em `SecurityConfig.filterChain` exige JWT válido (`anyRequest().authenticated()`).
   - Operações administrativas em catálogo exigem `@PreAuthorize("hasRole('ADMIN')")` habilitado por `@EnableMethodSecurity`.
4. **Propriedade do recurso (Ownership)**:
   - Carrinho, listagem/checkout de pedidos e operações de pagamento vinculam-se ao `subject` (`userId`) extraído do JWT autenticado.
   - Gestão de usuários (`/api/v1/users/{id}`) permite acesso apenas ao próprio usuário (`id.equals(requester)`) ou à role `ADMIN`.
5. **Controle transacional explícito**:
   - Operações com múltiplas escritas em banco (baixa de estoque + criação de pedido em `OrderService.checkout`; confirmação/cancelamento + estorno de estoque em `PaymentService`) devem ser executadas sob `@Transactional`.

---

## 5. Convenções Técnicas

- **Linguagem e Versão**: Java 21 (`pom.xml`), uso de `record`, `var`, `List.of`, `Map.of`.
- **Nomenclatura de Pacotes**: `br.com.ecommerce.<camada>`.
- **Versionamento de API**: prefixo `/api/v1` em todos os controllers.
- **Identificadores**: `String` contendo UUID v4 gerado na aplicação (`UUID.randomUUID().toString()`).
- **Valores Monetários**: `BigDecimal` com `@Column(precision = 10, scale = 2)` em `Product.price`, `OrderItem.price` e `PurchaseOrder.totalValue`.
- **Datas/Timestamps**: `java.time.Instant` (`createdAt`, `updatedAt`) inicializados com `Instant.now()`.
- **Enums Persistidos como Texto**: `@Enumerated(EnumType.STRING)` em `User.role`, `Product.status`, `PurchaseOrder.status` (com `@JdbcTypeCode(SqlTypes.VARCHAR)` e `length = 32`) e `Payment.status` (`@JdbcTypeCode(SqlTypes.VARCHAR)`, `length = 32`).
- **Controle de Concorrência**: `@Version` em `Product`, `PurchaseOrder` e `Payment`, somado a locks pessimistas (`PESSIMISTIC_WRITE`) adquiridos em ordem topológica fixa (`PurchaseOrder` → `Product` ordenado por `id` → `Payment`) para evitar deadlocks.
- **Senhas**: hash `BCryptPasswordEncoder` via interface `PasswordEncoder`; campo `User.password` anotado com `@JsonIgnore`.
- **Campos de Entidades**: declarados como atributos `public` diretos (sem getters/setters).

---

## 6. Separação de Responsabilidades

- **`config`**: configura beans de segurança (`PasswordEncoder`, `SecretKey`, `JwtDecoder`, `JwtEncoder`, `SecurityFilterChain`), mapeia claim `role` do JWT para `ROLE_<role>`, executa bootstrap condicional de administrador local (`AdminSeedConfig`) e compatibilidade de colunas H2 (`SchemaCompatibilityConfig`), além de centralizar o tratamento HTTP de `ApiException`, `MethodArgumentNotValidException`, `HttpMessageNotReadableException`, `MethodArgumentTypeMismatchException`, `AccessDeniedException`, `DataIntegrityViolationException` e `ConcurrencyFailureException` em `ErrorHandler`.
- **`controller`**: traduz requisições HTTP (path variables, query params, headers, body, `@AuthenticationPrincipal Jwt`) para chamadas de serviço e formata envelopes `Map.of("data", ...)` ou mapas paginados (`CatalogController.products`, `AdminOrderController.list`). Não contém regras de negócio.
- **`service`**: concentra validações de negócio, verificação de ownership/papéis, criptografia/emissão de JWT, gestão do carrinho em memória (single-tenant), controle de estoque, composição de `DeliveryAddress`, ciclo de vida completo e cancelamento de pedidos e pagamentos simulados com estorno.
- **`repository`**: encapsula persistência CRUD, `JpaSpecificationExecutor`, carregamentos com `@EntityGraph` compatíveis com `open-in-view: false` e queries com `@Lock(LockModeType.PESSIMISTIC_WRITE)`.
- **`model`**: define o esquema relacional JPA (`users`, `categories`, `products`, `orders`, `delivery_addresses`, `order_items`, `payments`) e os enums de estado/papel.

---

## 7. Fluxo de Comunicação Entre Módulos

### 7.1. Autenticação (`AuthController` -> `AuthService` -> `UserRepository`)
1. `POST /api/v1/auth/register` ou `/login` (rotas públicas).
2. `AuthService` consulta/persiste `User` via `UserRepository` e valida/codifica senha via `PasswordEncoder` (BCrypt).
3. Emite `accessToken` (900s) e `refreshToken` (604800s) via `JwtEncoder` (`HS256`) com claims `iss`, `sub` (`user.id`), `iat`, `exp`, `role` e `type`.

### 7.2. Catálogo (`CatalogController` -> `CatalogService` -> `CategoryRepository` / `ProductRepository`)
1. Leituras (`GET /categories/**`, `GET /products/**`) são públicas.
2. Escritas (`POST`, `PUT`, `DELETE`) exigem `ROLE_ADMIN` via `@PreAuthorize`.
3. `CatalogService.products` busca todos os produtos (`products.findAll()`), filtra por `search` e `categoryId` em memória e fatia em páginas.

### 7.3. Carrinho, Checkout e Ciclo de Vida de Pedidos (`CartController` / `OrderController` / `AdminOrderController` -> `CartService` / `OrderService`)
1. `CartController` lê `jwt.getSubject()` e manipula itens no `ConcurrentHashMap` em `CartService` sob chave `"cart:" + userId` (single-tenant), consultando `ProductRepository` na adição para validar status `ACTIVE` e estoque suficiente.
2. `POST /api/v1/orders` (`OrderController.checkout`) valida `@Valid CheckoutRequest` (com `DeliveryAddressInput` obrigatório; apenas `complement` opcional) e delega a `OrderService.checkout` (`@Transactional`):
   - Lê itens do `CartService` e valida existência do `User`;
   - Ordena os itens por `productId`, adquire lock pessimista (`ProductRepository.findByIdForUpdate`), valida status `ACTIVE` e estoque suficiente e decrementa `product.stock`;
   - Cria `PurchaseOrder` (`PENDING`) composto em One-to-One com `DeliveryAddress` histórico imutável + `OrderItem`s, persiste via `PurchaseOrderRepository.saveAndFlush`, limpa o carrinho e retorna `OrderResponse`.
3. `GET /api/v1/orders` (`OrderService.list`) retorna todos os pedidos do cliente autenticado sem paginação/filtros via `@EntityGraph` (`FR-009`).
4. `AdminOrderController` (`ROLE_ADMIN`): `GET /api/v1/admin/orders` (paginação clamped `1..100`, ordenação por whitelist `createdAt`/`updatedAt`/`totalValue`/`status`, filtros `userId` e `status` via `Specification`), `GET /api/v1/admin/orders/{id}` e `PATCH /api/v1/admin/orders/{id}/status` (`PAID` → `PACKING` → `SHIPPED`).
5. `POST /api/v1/orders/{id}/deliver`: exclusivo ao cliente titular (`Role.USER`) quando o pedido está em `SHIPPED` → `DELIVERED`.
6. `DELETE /api/v1/orders/{id}` (`OrderService.cancelOrder`, retornando `200 OK` com `{"data": OrderResponse}`) e `POST /api/v1/orders/{id}/items/{itemId}/cancel` (sempre `400`): proíbe cancelamento parcial (rejeitando body não vazio e rota de item), valida titularidade/papel (`PENDING` por titular ou `ADMIN`; `PAID`/`PACKING` apenas `ADMIN`; bloqueado em `SHIPPED`/`DELIVERED`/`CANCELED`), restaura estoque em ordem determinística de `productId` (lock `PurchaseOrder` → `Product` → `Payment`), atualiza pedido para `CANCELED` e ajusta `Payment` (`AWAITING_CONFIRMATION` → `CANCELED`; `PAID` → `REFUND_PENDING`).

### 7.4. Pagamento e Estorno Simulado (`PaymentController` / `AdminPaymentController` -> `PaymentService` -> `OrderService` / `PaymentRepository` / `PurchaseOrderRepository`)
1. `POST /api/v1/payments`: `PaymentService.create` adquire lock em `PurchaseOrder` (`findByIdForUpdate`), valida ownership e status `PENDING` ao criar novo `Payment` (`PaymentStatus.AWAITING_CONFIRMATION`), ou retorna o existente para aquele `orderId`.
2. `POST /api/v1/payments/{id}/confirm`: exige header `Idempotency-Key`, adquire locks na ordem `PurchaseOrder` → `Payment`, garante idempotência se já `PAID` (com pedido não `CANCELED`), valida `OrderStatus.PENDING` + `AWAITING_CONFIRMATION`, grava `idempotencyKey` e transiciona ambos para `PAID`.
3. `POST /api/v1/payments/{id}/cancel`: delega diretamente a `OrderService.cancelOrder`, aplicando as mesmas regras de papel, estado, restauração única de estoque e transição de pagamento.
4. `POST /api/v1/admin/payments/{id}/refund` (`AdminPaymentController`, `ROLE_ADMIN`): `PaymentService.confirmRefund` adquire lock no `Payment` e transiciona `REFUND_PENDING` → `REFUNDED` de forma idempotente sem alterar o estoque.

---

## 8. Dependências Críticas

### Dependências Externas (Maven / Runtime)
- `spring-boot-starter-parent:3.5.6` / Java 21
- `spring-boot-starter-web` (Servlet Tomcat embutido, Spring MVC, Jackson)
- `spring-boot-starter-data-jpa` (Hibernate ORM, Jakarta Persistence)
- `spring-boot-starter-security` + `spring-boot-starter-oauth2-resource-server` (Nimbus JOSE+JWT, BCrypt)
- `spring-boot-starter-validation` (Hibernate Validator)
- `com.h2database:h2` (persistência local em `./data/ecommerce.mv.db`)

### Dependências Internas entre Pacotes
- `config.ErrorHandler` -> `service.ApiException` *(dependência reversa de infraestrutura para serviço)*
- `config.AdminSeedConfig` -> `repository.UserRepository`, `model.User`, `model.Role`
- `controller.*` -> `service.*` *(todos os 8 controllers acoplam aos serviços e, em 4 deles, aos `record`s aninhados nos serviços)*
- `service.OrderService` -> `service.CartService`, `repository.PurchaseOrderRepository`, `repository.ProductRepository`, `repository.UserRepository`, `repository.PaymentRepository`
- `service.PaymentService` -> `service.OrderService`, `repository.PaymentRepository`, `repository.PurchaseOrderRepository`
- `service.*` -> `model.*`, `repository.*`
- `repository.*` -> `model.*`

---

## 9. Riscos Técnicos, Acoplamentos e Violações Arquiteturais

Os pontos abaixo foram identificados diretamente pela leitura do código-fonte:

### 9.1. Segurança e Autenticação
- **Refresh token aceito como access token**: `AuthService` emite `accessToken` (15 min) e `refreshToken` (7 dias) diferenciados apenas pela claim `"type"`, mas `SecurityConfig` ainda não valida `type == "access"`. Um `refreshToken` pode ser enviado diretamente no header `Authorization: Bearer` de qualquer rota autenticada por 7 dias.
- **Ausência de fluxo de renovação e revogação**: não há endpoint `/api/v1/auth/refresh` nem persistência/blacklist de tokens.
- **Segredo JWT padrão inseguro em fallback**: `application.yml` usa fallback `${JWT_SECRET:change-this-development-only-secret-32-characters-minimum}` (adequado apenas para uso local).
- **Seed local de `ADMIN` para desenvolvimento**: `AdminSeedConfig` cria um `ADMIN` padrão em ambiente local quando `app.admin-seed.enabled=true` (desabilitado nos testes de integração em `src/test/resources/application.yml`).
- **Rota `/actuator/health` liberada sem Actuator no `pom.xml`**: `SecurityConfig` permite acesso público a `/actuator/health`, mas `spring-boot-starter-actuator` não está nas dependências.

### 9.2. Acoplamentos e Violações de Camada
- **Acoplamento reverso `config` -> `service`**: `ErrorHandler` importa `br.com.ecommerce.service.ApiException` diretamente.
- **Acoplamento parcial de contratos HTTP a serviços e entidades**:
  - `OrderService` passou a expor DTOs `record` explícitos de entrada e saída (`OrderResponse`, `DeliveryAddressResponse`, `OrderItemResponse`, `PaymentSummaryResponse`), assim como `PaymentService.PaymentResponse`.
  - Já `AuthController`, `CartController`, `CatalogController` e `UserController` ainda utilizam `record`s internos dos serviços como `@RequestBody`, e `CatalogController` / `UserController` ainda serializam entidades JPA diretamente.
- **`PaymentService` e `OrderService` compartilham responsabilidades via repositório**: `OrderService` acessa `PaymentRepository` durante o cancelamento/listagem e `PaymentService` acessa `PurchaseOrderRepository` e `OrderService`, mantendo consistência transacional pela hierarquia única de locks (`PurchaseOrder` → `Product` → `Payment`).

### 9.3. Persistência, Serialização e Concorrência
- **Carregamento seguro em pedidos, mas atenção em outros fluxos**: `PurchaseOrderRepository` usa `@EntityGraph` e `OrderService` retorna DTOs sob `@Transactional(readOnly = true)`, evitando `LazyInitializationException` em pedidos; porém `CatalogService.products` ainda filtra em memória.
- **Controle de concorrência implementado em pedidos/pagamentos/estoque**: `Product`, `PurchaseOrder` e `Payment` usam `@Version` + locks pessimistas ordenados (`PurchaseOrder` → `Product` ordenado por `id` → `Payment`) em `checkout`, `cancelOrder`, `create` e `confirm`.
- **Idempotência de `Idempotency-Key` em pagamentos**: `PaymentService.confirm` exige header `Idempotency-Key` não vazio e persiste `Payment.idempotencyKey`, mas a reconfirmação de pagamento já `PAID` é idempotente por estado (não rejeita caso uma chamada repetida envie outra `Idempotency-Key`).
- **Estado volátil do carrinho**: `CartService` mantém carrinhos em `ConcurrentHashMap` em memória; qualquer reinício da JVM descarta todos os carrinhos.
- **Divergência semântica na remoção de item do carrinho**: `CartController.remove` recebe `@PathVariable String itemId` na rota `DELETE /api/v1/cart/items/{itemId}`, porém `CartService.remove` compara e remove pelo `productId`.

### 9.4. Módulos/Código Órfão ou Incompleto
- **`ProductRepository.findByNameContainingIgnoreCase`**: método declarado no repositório, porém nunca chamado (`CatalogService.products` faz `findAll()` e filtra/pagina em memória).
- **`Payment.externalId`**: campo persistido em `payments`, nunca lido ou preenchido (sem integração com gateway externo na spec 001).
- **Validação ausente em `UserController.update`**: não usa `@Valid` nem valida formato de e-mail em `UserService.UpdateUser` (`PaymentController.create` já foi corrigido com `@Valid` + `@NotBlank`).
- **Cobertura de testes consolidada na spec 001, pendente nos demais módulos**: pedidos, endereço de entrega, ciclo administrativo, cancelamento/estorno e concorrência contam com `55` testes JUnit 5 (unitários + `MockMvc`/H2 em memória) e suíte Postman em `postman/`; catálogo, autenticação, carrinho e usuários ainda não possuem suíte dedicada equivalente.

---

## 10. Diretrizes para Futuras Implementações (Spec-Driven Development)

Para evoluções futuras sobre esta base de código:

1. **Preservar a estrutura de camadas e execução local**: manter pacotes em `br.com.ecommerce.{config,controller,service,repository,model}` e execução via JDK 21 + Maven + H2 local, salvo especificação explícita em contrário.
2. **Isolar contratos de API (DTOs)**: manter o padrão adotado em `OrderService` e `PaymentService` com DTOs explícitos de entrada e saída nos próximos módulos (`Catalog`, `User`) para evitar vazar entidades JPA.
3. **Extrair `ApiException` de `service` se refatorar exceções**: mover exceções transversais para pacote neutro (ex.: `br.com.ecommerce.exception`) quando aprovado por especificação, eliminando o ciclo conceitual `config` -> `service`.
4. **Corrigir queries antes de escalar**: substituir filtragem em memória em `CatalogService.products` por consultas paginadas no `ProductRepository` (aproveitando ou evoluindo `findByNameContainingIgnoreCase`).
5. **Proteger fronteiras críticas**:
   - Validar claim `type == "access"` no `JwtDecoder`/conversor de segurança antes de expor novos recursos autenticados;
   - Adicionar `@Valid` e constraints em `UpdateUser`;
   - Preservar a ordem fixa de locks (`PurchaseOrder` → `Product` por `id` → `Payment`) em novas operações transacionais.
6. **Exigir testes automatizados por especificação**: toda nova feature ou correção especificada deve incluir testes de caixa branca (`MockMvc` + `spring-security-test` + JPA/H2) e caixa preta (Postman).
7. **Atualizar documentação sincronizadamente**: qualquer mudança de módulo, endpoint, entidade ou regra arquitetural deve atualizar este arquivo, `objetivo-do-sistema.md` e o `README.md` do(s) módulo(s) afetado(s).

### 10.1. Alinhamentos Arquiteturais (Implementados vs. A Implementar via Specs)

- **Já implementado via spec `001-order-lifecycle-delivery-cancellation`**:
  - **Modelo Single-Tenant**: `tenantId` removido das entidades (`User`, `Product`, `PurchaseOrder`) e prefixo `"cart:default:"` removido de `CartService` (com migração automática via `SchemaCompatibilityConfig`);
  - **Ciclo de Vida de Pedidos, Endereço e Cancelamento**: `DeliveryAddress` em composição One-to-One imutável com `PurchaseOrder`; `OrderStatus` completo (`PENDING`, `PAID`, `PACKING`, `SHIPPED`, `DELIVERED`, `CANCELED`) e `PaymentStatus` enum (`AWAITING_CONFIRMATION`, `PAID`, `CANCELED`, `REFUND_PENDING`, `REFUNDED`); endpoints administrativos paginados/filtráveis (`/api/v1/admin/orders/**`); entrega exclusiva pelo titular; proibição de cancelamento parcial; restauração única de estoque para `PENDING`/`PAID`/`PACKING` e estorno simulado por `ADMIN` (`/api/v1/admin/payments/{id}/refund`).
- **Ainda pendente de futuras especificações**:
  - **Evolução do Catálogo (`CatalogService` / `model`)**: hierarquia de `Category.parent` sem limite de profundidade, relação N:N entre `Product` e `Category`, e exclusão imediata de `ProductStatus.INACTIVE` das consultas públicas de catálogo;
  - **Controle de Conta (`UserController` / `UserService`)**: restringir `DELETE /api/v1/users/{id}` exclusivamente a `ROLE_ADMIN`.

### 10.2. Decisões Técnicas Pendentes de Definição

Antes ou durante a redação das próximas especificações técnicas, ainda precisam ser decididos:

- **Persistência do carrinho**: manter `ConcurrentHashMap` em memória ou persistir carrinho no banco H2;
- **Idempotência estrita e JWT**: rejeição ou aceitação de `Idempotency-Key` divergente em reconfirmação de pagamento já `PAID`, implementação de `/auth/refresh` e bloqueio de uso de `refreshToken` como `accessToken`;
- **Evolução de schema e runtime**: adoção de migrations (Flyway/Liquibase) vs. `ddl-auto: update` + `SchemaCompatibilityConfig`, restrição de `/h2-console` por perfil e inclusão de `spring-boot-starter-actuator` no `pom.xml`;
- **Contratos HTTP e CORS**: padronização de DTOs de entrada/saída nos controllers legados, OpenAPI/Swagger e política de CORS para o front-end;
- **Estratégia de testes**: expansão da pirâmide de testes para os módulos de catálogo, carrinho, autenticação e usuários.
