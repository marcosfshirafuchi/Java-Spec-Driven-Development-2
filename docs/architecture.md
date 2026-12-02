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
| `br.com.ecommerce.config` | Segurança HTTP/JWT e tratamento global de exceções | `SecurityConfig`, `ErrorHandler` |
| `br.com.ecommerce.controller` | Exposição de endpoints REST `/api/v1/*`, extração de JWT e delegação | `AuthController`, `CatalogController`, `CartController`, `OrderController`, `PaymentController`, `UserController` |
| `br.com.ecommerce.service` | Regras de negócio, DTOs de entrada (maioria), transações e exceções | `ApiException`, `AuthService`, `CatalogService`, `CartService`, `OrderService`, `PaymentService`, `UserService` |
| `br.com.ecommerce.repository` | Interfaces `JpaRepository` de acesso ao banco H2 | `UserRepository`, `CategoryRepository`, `ProductRepository`, `PurchaseOrderRepository`, `PaymentRepository` |
| `br.com.ecommerce.model` | Entidades JPA mapeadas e enums de domínio | `User`, `Role`, `Category`, `Product`, `ProductStatus`, `PurchaseOrder`, `OrderItem`, `OrderStatus`, `Payment` |
| `src/main/resources` | Configuração de runtime da aplicação | `application.yml` |
| `src/test/java/br/com/ecommerce` | Esqueleto mínimo de testes JUnit 5 | `EcommerceApplicationTests` |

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
- **Enums Persistidos como Texto**: `@Enumerated(EnumType.STRING)` em `User.role`, `Product.status` e `PurchaseOrder.status`.
- **Senhas**: hash `BCryptPasswordEncoder` via interface `PasswordEncoder`; campo `User.password` anotado com `@JsonIgnore`.
- **Campos de Entidades**: atualmente declarados como atributos `public` diretos (sem getters/setters).

---

## 6. Separação de Responsabilidades

- **`config`**: configura beans de segurança (`PasswordEncoder`, `SecretKey`, `JwtDecoder`, `JwtEncoder`, `SecurityFilterChain`), mapeia claim `role` do JWT para `ROLE_<role>` e centraliza o tratamento HTTP de `ApiException`, `MethodArgumentNotValidException` e `DataIntegrityViolationException`.
- **`controller`**: traduz requisições HTTP (path variables, query params, headers, body, `@AuthenticationPrincipal Jwt`) para chamadas de serviço e formata envelopes `Map.of("data", ...)`. Não contém regras de negócio.
- **`service`**: concentra validações de negócio, verificação de ownership, criptografia/emissão de JWT, gestão do carrinho em memória, controle de estoque, criação de pedidos e ciclo de vida de pagamentos.
- **`repository`**: encapsula persistência CRUD e queries derivadas (`findByEmail`, `findByUserId`, `findByOrderId`, `findByNameContainingIgnoreCase`).
- **`model`**: define o esquema relacional JPA (`users`, `categories`, `products`, `orders`, `order_items`, `payments`) e os enums de estado/papel.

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

### 7.3. Carrinho e Checkout (`CartController` / `OrderController` -> `CartService` / `OrderService`)
1. `CartController` lê `jwt.getSubject()` e manipula itens no `ConcurrentHashMap` em `CartService`, consultando `ProductRepository` na adição para validar status `ACTIVE` e estoque suficiente.
2. `POST /api/v1/orders` (`OrderController.checkout`) delega a `OrderService.checkout(userId)` (`@Transactional`):
   - Lê itens do `CartService`;
   - Valida existência do `User` (`UserRepository`) e disponibilidade/estoque de cada `Product` (`ProductRepository`);
   - Decrementa `product.stock` e salva;
   - Monta `PurchaseOrder` + `OrderItem`s, calcula `totalValue`, persiste via `PurchaseOrderRepository.saveAndFlush` e limpa o carrinho no `CartService`.

### 7.4. Pagamento (`PaymentController` -> `PaymentService` -> `OrderService` / `PaymentRepository` / `PurchaseOrderRepository`)
1. `POST /api/v1/payments`: `PaymentService.create` busca o pedido via `OrderService.find`, valida ownership (`o.user.id.equals(userId)`) e cria ou retorna o `Payment` existente para aquele `orderId`.
2. `POST /api/v1/payments/{id}/confirm`: exige header `Idempotency-Key`; se `status` ainda não é `PAID` nem `CANCELED`, altera `Payment.status` para `"PAID"` e `OrderStatus` para `PAID`.
3. `POST /api/v1/payments/{id}/cancel`: se ainda não é `PAID` nem `CANCELED`, marca pagamento e pedido como cancelados e estorna `item.product.stock += item.quantity`.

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
- `controller.*` -> `service.*` *(todos os 6 controllers acoplam aos serviços e, em 4 deles, aos `record`s aninhados nos serviços)*
- `service.OrderService` -> `service.CartService`, `repository.PurchaseOrderRepository`, `repository.ProductRepository`, `repository.UserRepository`
- `service.PaymentService` -> `service.OrderService`, `repository.PaymentRepository`, `repository.PurchaseOrderRepository`
- `service.*` -> `model.*`, `repository.*`
- `repository.*` -> `model.*`

---

## 9. Riscos Técnicos, Acoplamentos e Violações Arquiteturais

Os pontos abaixo foram identificados diretamente pela leitura do código-fonte:

### 9.1. Segurança e Autenticação
- **Refresh token aceito como access token**: `AuthService` emite `accessToken` (15 min) e `refreshToken` (7 dias) diferenciados apenas pela claim `"type"`, mas `SecurityConfig` não valida `type == "access"`. Um `refreshToken` pode ser enviado diretamente no header `Authorization: Bearer` de qualquer rota autenticada por 7 dias.
- **Ausência de fluxo de renovação e revogação**: não há endpoint `/api/v1/auth/refresh` nem persistência/blacklist de tokens.
- **Segredo JWT padrão inseguro em fallback**: `application.yml` usa fallback `${JWT_SECRET:change-this-development-only-secret-32-characters-minimum}` (adequado apenas para uso local).
- **Ausência de criação de `ADMIN` pela aplicação**: todo registro recebe `Role.USER`. Promoção para `ADMIN` depende de alteração manual no banco H2. *(Hipótese: decisão intencional para ambiente de desenvolvimento, conforme indicado em `README.md`, mas sem mecanismo de bootstrap/seed).*
- **Rota `/actuator/health` liberada sem Actuator no `pom.xml`**: `SecurityConfig` permite acesso público a `/actuator/health`, mas `spring-boot-starter-actuator` não está nas dependências.

### 9.2. Acoplamentos e Violações de Camada
- **Acoplamento reverso `config` -> `service`**: `ErrorHandler` importa `br.com.ecommerce.service.ApiException` diretamente.
- **Acoplamento de contrato HTTP a serviços e entidades**:
  - `AuthController`, `CartController`, `CatalogController` e `UserController` utilizam `record`s internos das classes de `service` como `@RequestBody`, enquanto `PaymentController` define `CreatePayment` localmente (inconsistência de padrão).
  - Os controllers serializam diretamente entidades JPA (`model.*`), expondo o modelo relacional no contrato HTTP.
- **`PaymentService` acessa `PurchaseOrderRepository` e muta `Product` diretamente**: além de depender de `OrderService`, `PaymentService` injeta `PurchaseOrderRepository` e altera `item.product.stock` diretamente na camada de pagamento durante o cancelamento, contornando um serviço dedicado de estoque ou de pedidos.

### 9.3. Persistência, Serialização e Concorrência
- **Risco de `LazyInitializationException` com `open-in-view: false`**:
  - `application.yml` desabilita OSIV (`open-in-view: false`).
  - `PurchaseOrder.items` é `@OneToMany` (fetch padrão `LAZY`).
  - `OrderService.list(userId)` não tem `@Transactional(readOnly = true)` nem `JOIN FETCH`/`@EntityGraph`. Quando o Jackson serializa a lista de `PurchaseOrder` retornada por `OrderController.list`, o acesso a `order.items` ocorre fora de uma sessão Hibernate ativa.
- **Ausência de controle de concorrência no estoque**: `Product` não possui `@Version` (optimistic locking) nem lock pessimista em `OrderService.checkout` ou `PaymentService.cancel`, permitindo condições de corrida em checkouts simultâneos.
- **Idempotência incompleta em pagamentos**: `PaymentService.confirm` exige a presença do header `Idempotency-Key`, mas não armazena nem verifica o valor da chave; apenas checa `p.status.equals("PAID")`.
- **Estado volátil do carrinho**: `CartService` mantém carrinhos em `ConcurrentHashMap` em memória; qualquer reinício da JVM descarta todos os carrinhos.
- **Divergência semântica na remoção de item do carrinho**: `CartController.remove` recebe `@PathVariable String itemId` na rota `DELETE /api/v1/cart/items/{itemId}`, porém `CartService.remove` compara e remove pelo `productId`.

### 9.4. Módulos/Código Órfão ou Incompleto
- **`ProductRepository.findByNameContainingIgnoreCase`**: método declarado no repositório, porém nunca chamado (`CatalogService.products` faz `findAll()` e filtra/pagina em memória).
- **`tenantId` nas entidades (`User`, `Product`, `PurchaseOrder`) e prefixo `"cart:default:"`**: presentes no modelo e na chave do carrinho, mas sem qualquer filtro, validação ou extração de tenant no restante da aplicação *(confirmado em definição de produto que não haverá multi-tenancy e esses elementos devem ser removidos)*.
- **`Payment.externalId`**: campo persistido em `payments`, nunca lido ou preenchido.
- **Validações ausentes em endpoints específicos**: `PaymentController.create` não usa `@Valid` (se `orderId` for `null`, provoca `InvalidDataAccessApiUsageException` -> HTTP 500 não tratado no `ErrorHandler`); `UserController.update` não usa `@Valid` nem valida formato de e-mail em `UserService.UpdateUser`.
- **`ErrorHandler` incompleto**: não trata `AccessDeniedException` (403 do `@PreAuthorize`), `HttpMessageNotReadableException` (400 JSON inválido) ou exceções genéricas (500).
- **Cobertura de testes inexistente**: `EcommerceApplicationTests` executa apenas `assertTrue(true)` (verificado via `mvn test`), sem carregar contexto Spring nem validar segurança, persistência ou regras de negócio.
- **Inconsistência de `Payment.status`**: modelado como `String` literal (`"AWAITING_CONFIRMATION"`, `"PAID"`, `"CANCELED"`), diferentemente dos demais estados que usam `enum`.

---

## 10. Diretrizes para Futuras Implementações (Spec-Driven Development)

Para evoluções futuras sobre esta base de código:

1. **Preservar a estrutura de camadas e execução local**: manter pacotes em `br.com.ecommerce.{config,controller,service,repository,model}` e execução via JDK 21 + Maven + H2 local, salvo especificação explícita em contrário.
2. **Isolar contratos de API (DTOs)**: ao criar ou evoluir endpoints, definir DTOs explícitos de entrada e saída para evitar vazar entidades JPA e eliminar dependência de `open-in-view` na serialização.
3. **Extrair `ApiException` de `service` se refatorar exceções**: mover exceções transversais para pacote neutro (ex.: `br.com.ecommerce.exception`) quando aprovado por especificação, eliminando o ciclo conceitual `config` -> `service`.
4. **Corrigir queries antes de escalar**: substituir filtragem em memória em `CatalogService.products` por consultas paginadas no `ProductRepository` (aproveitando ou evoluindo `findByNameContainingIgnoreCase`) e garantir carregamento seguro de `PurchaseOrder.items` (`@EntityGraph` / `JOIN FETCH` ou DTO transacional).
5. **Proteger fronteiras críticas**:
   - Validar claim `type == "access"` no `JwtDecoder`/conversor de segurança antes de expor novos recursos autenticados;
   - Adicionar `@Valid` e constraints em `CreatePayment` e `UpdateUser`;
   - Planejar controle de concorrência (`@Version` ou query atômica de baixa de estoque) ao especificar fluxos de checkout de alta concorrência;
   - Persistir `Idempotency-Key` se idempotência forte por chave for especificada.
6. **Exigir testes automatizados por especificação**: toda nova feature ou correção especificada deve incluir testes de integração/unidade (`MockMvc` + `spring-security-test` + JPA/H2), substituindo o estado atual de cobertura nula.
7. **Atualizar documentação sincronizadamente**: qualquer mudança de módulo, endpoint, entidade ou regra arquitetural deve atualizar este arquivo, `objetivo-do-sistema.md` e o `README.md` do(s) módulo(s) afetado(s).

### 10.1. Alinhamentos Arquiteturais Definidos em Levantamento (A Implementar via Specs)

Os itens abaixo representam decisões arquiteturais e de domínio já confirmadas para orientar as próximas especificações (ainda não implementadas no código atual):

- **Modelo Single-Tenant**: remover `tenantId` das entidades (`User`, `Product`, `PurchaseOrder`) e o prefixo `"cart:default:"` em `CartService`.
- **Evolução do Catálogo (`CatalogService` / `model`)**:
  - Suportar hierarquia de `Category.parent` sem limite de profundidade;
  - Alterar a relação entre `Product` e `Category` para **muitos-para-muitos (N:N)**;
  - Garantir que produtos com `ProductStatus.INACTIVE` sejam excluídos imediatamente das consultas públicas de catálogo.
- **Evolução de Pedidos (`PurchaseOrder`, `OrderStatus`, `OrderService`)**:
  - Modelar **Endereço de Entrega** como entidade componente de `PurchaseOrder`;
  - Expandir `OrderStatus` para contemplar `PENDING`, `PAID`, `PACKING`, `SHIPPED`, `DELIVERED` (além de `CANCELED`);
  - Restringir transições de status: cliente (`USER`) apenas confirma recebimento (`DELIVERED`); `ADMIN` gerencia os demais status operacionais (`PACKING`, `SHIPPED`);
  - Proibir cancelamento parcial de itens e permitir restauração de estoque apenas quando o pedido não foi `SHIPPED` (ou seja, aguardando pagamento ou em separação);
  - Nota sobre estado atual: a listagem de pedidos em `OrderController` retorna todos os pedidos sem filtros e não existe endpoint administrativo para listar pedidos por usuário.
- **Controle de Conta (`UserController` / `UserService`)**:
  - Restringir `DELETE /api/v1/users/{id}` exclusivamente a `ROLE_ADMIN` (usuário comum não pode deletar a própria conta);
  - Manter capacidade de alteração da própria senha pelo usuário autenticado.
- **Integração com Front-end**: o fluxo de pagamento mantém a rota de confirmação acionada diretamente pelo front-end.

### 10.2. Decisões Técnicas Pendentes de Definição

Antes ou durante a redação das próximas especificações técnicas, ainda precisam ser decididos:

- **Persistência do carrinho**: manter `ConcurrentHashMap` em memória ou persistir carrinho no banco H2;
- **Estratégia de concorrência em estoque**: escolha entre *optimistic locking* (`@Version`), lock pessimista ou atualização atômica em banco;
- **Idempotência e JWT**: persistência real de `Idempotency-Key` no H2, implementação de `/auth/refresh` e bloqueio de uso de `refreshToken` como `accessToken`;
- **Evolução de schema e runtime**: adoção de migrations (Flyway/Liquibase) vs. `ddl-auto: update`, restrição de `/h2-console` por perfil e inclusão de `spring-boot-starter-actuator` no `pom.xml`;
- **Contratos HTTP e CORS**: padronização de DTOs de entrada/saída, OpenAPI/Swagger, política de CORS para o front-end e tratamento de `403`/`400`/`500` no `ErrorHandler`;
- **Estratégia de testes**: definição da pirâmide de testes e cobertura mínima obrigatória por especificação.
