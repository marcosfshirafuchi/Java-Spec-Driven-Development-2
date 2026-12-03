# Módulo `br.com.ecommerce.controller`

## Objetivo do Módulo
Expor os contratos HTTP/REST da API sob `/api/v1` e orquestrar a entrada/saída entre clientes HTTP e a camada de serviços.

## Responsabilidade Principal
Receber requisições HTTP, validar payloads (quando anotados com `@Valid`), extrair identidade/papel do `Jwt` autenticado (`@AuthenticationPrincipal Jwt`), delegar o processamento ao respectivo serviço e retornar respostas JSON no formato esperado.

## Funcionalidades Existentes
- **`AuthController`** (`/api/v1/auth`):
  - `POST /register` (`201 Created`) -> `AuthService.register`
  - `POST /login` (`200 OK`) -> `AuthService.login`
- **`CatalogController`** (`/api/v1`):
  - `GET /categories`, `GET /categories/{id}` -> públicos
  - `POST /categories`, `PUT /categories/{id}`, `DELETE /categories/{id}` -> restritos a `ROLE_ADMIN` via `@PreAuthorize("hasRole('ADMIN')")`
  - `GET /products` (params `page=1`, `limit=20`, `search`, `categoryId`), `GET /products/{id}` -> públicos
  - `POST /products`, `PUT /products/{id}`, `DELETE /products/{id}` -> restritos a `ROLE_ADMIN` via `@PreAuthorize("hasRole('ADMIN')")`
- **`CartController`** (`/api/v1/cart`):
  - `GET /` -> `CartService.get(jwt.getSubject())`
  - `POST /items` -> `CartService.add(jwt.getSubject(), r)`
  - `DELETE /items/{itemId}` -> `CartService.remove(jwt.getSubject(), itemId)`
- **`OrderController`** (`/api/v1/orders`):
  - `GET /` -> `OrderService.list(jwt.getSubject())` (sem paginação ou filtros, `FR-009`)
  - `POST /` (`201 Created`, `@Valid`) -> `OrderService.checkout(jwt.getSubject(), request)`
  - `POST /{id}/deliver` -> `OrderService.markDelivered(id, jwt.getSubject(), role)`
  - `DELETE /{id}` -> `OrderService.cancelOrder(id, jwt.getSubject(), role, body)` (`200 OK` com `{"data": OrderResponse}`; rejeita body não vazio como cancelamento parcial proibido)
  - `POST /{id}/items/{itemId}/cancel` -> sempre lança `ApiException(HttpStatus.BAD_REQUEST)` proibindo cancelamento parcial
- **`AdminOrderController`** (`/api/v1/admin/orders`, `@PreAuthorize("hasRole('ADMIN')")`):
  - `GET /` (`page=1`, `limit=20`, `sortBy=createdAt`, `sortDir=desc`, `userId`, `status`) -> `OrderService.listAdminOrders(...)`
  - `GET /{id}` -> `OrderService.findAdminOrder(id)`
  - `PATCH /{id}/status` (`@Valid`) -> `OrderService.updateAdminStatus(id, request.status())`
- **`PaymentController`** (`/api/v1/payments`):
  - `POST /` (`201 Created`, `@Valid`) -> `PaymentService.create(r.orderId(), jwt.getSubject())`
  - `POST /{id}/confirm` (header `Idempotency-Key`) -> `PaymentService.confirm(id, jwt.getSubject(), key)`
  - `POST /{id}/cancel` -> `PaymentService.cancel(id, jwt.getSubject(), role)`
- **`AdminPaymentController`** (`/api/v1/admin/payments`, `@PreAuthorize("hasRole('ADMIN')")`):
  - `POST /{id}/refund` -> `PaymentService.confirmRefund(id)`
- **`UserController`** (`/api/v1/users`):
  - `GET /{id}` -> `UserService.get(id, jwt.getSubject(), jwt.getClaimAsString("role"))`
  - `PUT /{id}` -> `UserService.update(id, r, jwt.getSubject(), jwt.getClaimAsString("role"))`
  - `DELETE /{id}` (`204 No Content`) -> `UserService.delete(id, jwt.getSubject(), jwt.getClaimAsString("role"))`

## Dependências Internas e Externas
- **Internas**: depende exclusivamente de `br.com.ecommerce.service.*` (e `OrderStatus` no query param tipado de `AdminOrderController.list`).
- **Externas**: `org.springframework.web.bind.annotation.*`, `org.springframework.http.HttpStatus`, `org.springframework.security.core.annotation.AuthenticationPrincipal`, `org.springframework.security.oauth2.jwt.Jwt`, `org.springframework.security.access.prepost.PreAuthorize`, `jakarta.validation.Valid`.

## Módulos Relacionados
- `br.com.ecommerce.service`: destino de todas as chamadas dos controllers.
- `br.com.ecommerce.config`: `SecurityConfig` protege as rotas e injeta o `Jwt`; `ErrorHandler` intercepta exceções lançadas durante o fluxo.
- `br.com.ecommerce.model`: `OrderStatus` usado como query param em `AdminOrderController.list`; demais controllers legados (`CatalogController`, `UserController`) ainda serializam entidades JPA.

## Pontos de Entrada
Todos os métodos anotados com `@GetMapping`, `@PostMapping`, `@PutMapping`, `@PatchMapping` e `@DeleteMapping` nos 8 `@RestController`s.

## Fluxos Importantes
1. Extração de identidade via `@AuthenticationPrincipal Jwt`: o `subject` do token representa o `userId` e a claim `"role"` representa o papel (`USER`/`ADMIN`).
2. Padronização de resposta: endpoints de detalhe/ação retornam `Map.of("data", ...)`; listagens paginadas (`CatalogController.products`, `AdminOrderController.list`) retornam mapa `{"data", "pagination"}`; `GET /api/v1/orders` retorna `{"data": [...]}` sem paginação; endpoints `DELETE` retornam `204 No Content`.

## Arquivos Críticos
- `AuthController.java`
- `CatalogController.java`
- `CartController.java`
- `OrderController.java`
- `AdminOrderController.java`
- `PaymentController.java`
- `AdminPaymentController.java`
- `UserController.java`

## Observações Técnicas e Débitos Identificados
- **Falta de `@Valid` em `UserController.update`**: `PaymentController.create` e `OrderController.checkout` já validam payloads com `@Valid`, mas `UserController.update` ainda não usa `@Valid`.
- **Inconsistência de localização de DTOs**: `OrderService` e `PaymentService` já expõem DTOs `record` de saída (`OrderResponse`, `PaymentResponse`), enquanto `CatalogController` e `UserController` ainda serializam entidades JPA diretamente e `PaymentController` define `CreatePayment` localmente.
- **Divergência de nome de parâmetro no carrinho**: `CartController.remove` declara `{itemId}`, mas `CartService.remove` trata esse identificador como `productId`.

## Regras Próprias do Módulo (Alinhamento SDD)
- **`OrderController`, `AdminOrderController`, `PaymentController` e `AdminPaymentController` (Spec 001 implementada)**:
  - Checkout exige `DeliveryAddress`, cliente lista seus pedidos sem filtros/paginação (`GET /api/v1/orders`), `ADMIN` lista/filtra/pagina/detalha pedidos e avança `PACKING`/`SHIPPED`, cliente titular confirma recebimento (`DELIVERED`), cancelamento parcial é bloqueado e estorno simulado (`REFUNDED`) é exclusivo de `ADMIN`.
- **Pendências para futuras specs**:
  - `CatalogController`: ocultar produtos `INACTIVE` nas rotas públicas e suportar N:N / hierarquia de categorias;
  - `UserController`: restringir `DELETE /api/v1/users/{id}` a `ADMIN`;
  - Padronização de DTOs nos controllers legados, OpenAPI/Swagger e rota `/auth/refresh`.
