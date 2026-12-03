# Módulo `br.com.ecommerce.service`

## Objetivo do Módulo
Concentrar as regras de negócio, validações de domínio, controle transacional, emissão de tokens JWT e gestão do estado do carrinho.

## Responsabilidade Principal
Implementar os casos de uso da aplicação entre a camada REST (`controller`) e a camada de persistência (`repository`/`model`), garantindo consistência de estoque, regras de autorização por propriedade (*ownership*) e sinalização padronizada de erros via `ApiException`.

## Funcionalidades Existentes
- **`ApiException`**: exceção `RuntimeException` carregando um `HttpStatus` e mensagem de erro.
- **`AuthService`**:
  - `register(Register)`: valida unicidade do e-mail (`409 Conflict`), cria `User` (`Role.USER`) com senha criptografada (`BCrypt`) e retorna usuário + `accessToken` (900s) + `refreshToken` (604800s).
  - `login(Login)`: autentica por e-mail e senha (`401 Unauthorized` se inválido) e emite novo par de tokens JWT (`HS256`, issuer `"ecommerce-springboot"`).
- **`CatalogService`**:
  - CRUD completo de `Category` (com vínculo opcional `parentId`) e `Product` (preço, estoque, SKU, status `ACTIVE` por padrão, categoria obrigatória).
  - `products(page, limit, search, categoryId)`: busca todos os produtos no banco, filtra em memória por substring case-insensitive no nome e `categoryId`, e pagina (`limit` limitado entre 1 e 100).
- **`CartService`**:
  - Armazena carrinhos em `ConcurrentHashMap<String, String>` serializados em JSON com `ObjectMapper` sob chave `"cart:" + user` (single-tenant).
  - `get`, `add` (valida produto existente, `ProductStatus.ACTIVE` e `stock >= existing + quantity`), `remove` (por `productId`), `clear`.
- **`OrderService`**:
  - Define DTOs explícitos (`DeliveryAddressInput`, `CheckoutRequest`, `AdminOrderStatusUpdate`, `OrderResponse`, `DeliveryAddressResponse`, `OrderItemResponse`, `PaymentSummaryResponse`).
  - `list(userId)` (`@Transactional(readOnly = true)`): lista todos os pedidos do usuário em ordem decrescente de criação sem paginação/filtros (`FR-009`).
  - `listAdminOrders(...)` e `findAdminOrder(id)` (`@Transactional(readOnly = true)`): listagem paginada (`1..100`), ordenada por whitelist e filtrável por `userId` e `status`, além de consulta por ID.
  - `checkout(userId, CheckoutRequest)` (`@Transactional`): exige `DeliveryAddress` válido, trava produtos por `productId` em ordem determinística (`findByIdForUpdate`), valida status `ACTIVE` e estoque, debita estoque, cria `PurchaseOrder` (`PENDING`) + `DeliveryAddress` imutável + `OrderItem`s e limpa o carrinho.
  - `updateAdminStatus(orderId, targetStatus)` (`@Transactional`): restringe avanço administrativo a `PAID → PACKING → SHIPPED`.
  - `markDelivered(orderId, userId, role)` (`@Transactional`): permite exclusivamente ao titular `USER` marcar `SHIPPED → DELIVERED`.
  - `cancelOrder(orderId, requesterId, role, body)` (`@Transactional`): proíbe cancelamento parcial (`body` não vazio), trava `PurchaseOrder`, valida permissão (`PENDING` para titular/`ADMIN`; `PAID`/`PACKING` apenas `ADMIN`), bloqueia `SHIPPED`/`DELIVERED`/`CANCELED`, restaura estoque uma única vez em ordem determinística de `productId`, atualiza pedido para `CANCELED` e pagamento para `CANCELED` (não confirmado) ou `REFUND_PENDING` (confirmado).
- **`PaymentService`**:
  - `create(orderId, userId)` (`@Transactional`): adquire lock em `PurchaseOrder` (`findByIdForUpdate`), valida ownership e status `PENDING`, criando `PaymentStatus.AWAITING_CONFIRMATION` ou retornando o existente.
  - `confirm(id, userId, key)` (`@Transactional`): exige `Idempotency-Key` não vazia, adquire locks na ordem `PurchaseOrder → Payment`, retorna idempotentemente se já `PAID` (e pedido não `CANCELED`), rejeita fora de `PENDING`/`AWAITING_CONFIRMATION`, grava `idempotencyKey` e atualiza pagamento e pedido para `PAID`.
  - `cancel(id, userId, role)` (`@Transactional`): busca `Payment` e delega ao fluxo atômico `OrderService.cancelOrder`.
  - `confirmRefund(id)` (`@Transactional`): trava `Payment` (`findByIdForUpdate`) e transiciona `REFUND_PENDING → REFUNDED` de forma idempotente sem alterar estoque.
- **`UserService`**:
  - `get`, `update` (atualiza `name`, `email`, `password` com re-hash se não branco), `delete`, todos protegidos por `check(id, requester, role)` permitindo apenas o próprio usuário ou `"ADMIN"`.

## Dependências Internas e Externas
- **Internas**:
  - `br.com.ecommerce.model.*`
  - `br.com.ecommerce.repository.*`
  - Dependências intra-camada: `OrderService` -> `CartService`; `PaymentService` -> `OrderService`.
- **Externas**:
  - `org.springframework.stereotype.Service`, `org.springframework.transaction.annotation.Transactional`, `org.springframework.http.HttpStatus`
  - `org.springframework.security.crypto.password.PasswordEncoder`, `org.springframework.security.oauth2.jwt.*`, `org.springframework.security.oauth2.jose.jws.MacAlgorithm`
  - `com.fasterxml.jackson.databind.ObjectMapper` (`CartService`)
  - `jakarta.validation.constraints.*`

## Módulos Relacionados
- `br.com.ecommerce.controller`: invoca os serviços e referencia seus `record`s de entrada.
- `br.com.ecommerce.config`: `ErrorHandler` captura `ApiException`; `SecurityConfig` provê `PasswordEncoder` e `JwtEncoder`.
- `br.com.ecommerce.repository` e `br.com.ecommerce.model`: persistência e entidades manipuladas pelos serviços.

## Pontos de Entrada
Métodos públicos das classes `@Service`: `AuthService`, `CatalogService`, `CartService`, `OrderService`, `PaymentService` e `UserService`.

## Fluxos Importantes
1. **Checkout Transacional** (`OrderService.checkout`): trava produtos em ordem determinística de `productId`, deduz estoque, cria `PurchaseOrder` + `DeliveryAddress` imutável e limpa estado em `CartService`.
2. **Cancelamento Integral e Restauração de Estoque** (`OrderService.cancelOrder`): adquire locks na ordem `PurchaseOrder → Product (por id) → Payment`, restaura estoque 1x para `PENDING`/`PAID`/`PACKING` e ajusta `PaymentStatus`.
3. **Confirmação e Estorno de Pagamento** (`PaymentService.confirm` / `confirmRefund`): `confirm` segue a mesma hierarquia `PurchaseOrder → Payment` para evitar deadlocks com `cancelOrder`; `confirmRefund` conclui `REFUND_PENDING → REFUNDED`.

## Arquivos Críticos
- `OrderService.java` (checkout, ciclo de vida, listagem admin e cancelamento)
- `PaymentService.java` (criação, confirmação, delegação de cancelamento e estorno simulado)
- `AuthService.java` (autenticação e emissão JWT)
- `CartService.java` (estado volátil do carrinho)
- `CatalogService.java`, `UserService.java`, `ApiException.java`

## Observações Técnicas e Débitos Identificados
- **Filtragem em memória no catálogo**: `CatalogService.products` executa `products.findAll()` e filtra/pagina em memória, ignorando o método paginado `ProductRepository.findByNameContainingIgnoreCase`.
- **Estado em memória no carrinho**: `CartService` usa `ConcurrentHashMap`, perdendo todos os carrinhos a cada reinicialização. Além disso, `CartService.remove(user, id)` remove por `productId`, apesar da rota chamar o parâmetro de `itemId`.
- **Idempotência por estado em `PaymentService.confirm`**: grava `Payment.idempotencyKey`, mas não rejeita quando uma chamada repetida em pagamento já `PAID` envia outra `Idempotency-Key`.
- **Refresh token sem uso e sem bloqueio**: `AuthService` emite `refreshToken`, mas não o persiste nem há serviço de renovação.
- **Validação incompleta**: `UserService.UpdateUser` não tem `@Email` nem `@Size` em `password`; `CatalogService.saveProduct` não verifica previamente unicidade de `sku` (depende de erro SQL 409).
- **Acoplamento com `config`**: `ApiException` está neste pacote e é importada por `config.ErrorHandler`.

## Regras Próprias do Módulo (Alinhamento SDD)
- **Já implementado via Spec 001**:
  - Single-tenant em `CartService` (`"cart:"`) e remoção de `tenantId`;
  - Ciclo completo de `OrderService` (`PENDING` → `PAID` → `PACKING` → `SHIPPED` → `DELIVERED` + `CANCELED`), `DeliveryAddress` imutável, listagem admin paginada/filtrável, proibição de cancelamento parcial, restauração única de estoque para `PENDING`/`PAID`/`PACKING`, e estorno simulado (`REFUND_PENDING` → `REFUNDED`) em `PaymentService`.
- **Pendente de futuras specs**:
  - **`CatalogService`**: hierarquia ilimitada em consultas, relação N:N `Product`/`Category` e ocultação imediata de produtos `INACTIVE`;
  - **`UserService`**: restringir `delete` exclusivamente a `ADMIN`;
  - Persistência do carrinho no H2, expiração de pedidos `PENDING`, *soft delete* e validação estrita de `Idempotency-Key`.
