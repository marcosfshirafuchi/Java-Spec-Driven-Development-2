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
  - `GET /` -> `OrderService.list(jwt.getSubject())`
  - `POST /` (`201 Created`) -> `OrderService.checkout(jwt.getSubject())`
- **`PaymentController`** (`/api/v1/payments`):
  - `POST /` (`201 Created`) -> `PaymentService.create(r.orderId(), jwt.getSubject())`
  - `POST /{id}/confirm` (header opcional `Idempotency-Key`) -> `PaymentService.confirm(id, jwt.getSubject(), key)`
  - `POST /{id}/cancel` -> `PaymentService.cancel(id, jwt.getSubject())`
- **`UserController`** (`/api/v1/users`):
  - `GET /{id}` -> `UserService.get(id, jwt.getSubject(), jwt.getClaimAsString("role"))`
  - `PUT /{id}` -> `UserService.update(id, r, jwt.getSubject(), jwt.getClaimAsString("role"))`
  - `DELETE /{id}` (`204 No Content`) -> `UserService.delete(id, jwt.getSubject(), jwt.getClaimAsString("role"))`

## Dependências Internas e Externas
- **Internas**: depende exclusivamente de `br.com.ecommerce.service.*` (injeção por construtor e uso direto dos `record`s públicos aninhados nos serviços, exceto `PaymentController.CreatePayment`).
- **Externas**: `org.springframework.web.bind.annotation.*`, `org.springframework.http.HttpStatus`, `org.springframework.security.core.annotation.AuthenticationPrincipal`, `org.springframework.security.oauth2.jwt.Jwt`, `org.springframework.security.access.prepost.PreAuthorize`, `jakarta.validation.Valid`.

## Módulos Relacionados
- `br.com.ecommerce.service`: destino de todas as chamadas dos controllers.
- `br.com.ecommerce.config`: `SecurityConfig` protege as rotas e injeta o `Jwt`; `ErrorHandler` intercepta exceções lançadas durante o fluxo.
- `br.com.ecommerce.model`: entidades retornadas pelos serviços são serializadas diretamente pelo Jackson nos controllers.

## Pontos de Entrada
Todos os métodos anotados com `@GetMapping`, `@PostMapping`, `@PutMapping` e `@DeleteMapping` nos 6 `@RestController`s.

## Fluxos Importantes
1. Extração de identidade via `@AuthenticationPrincipal Jwt`: o `subject` do token representa o `userId` e a claim `"role"` representa o papel (`USER`/`ADMIN`).
2. Padronização de resposta: quase todos os endpoints retornam `Map.of("data", ...)`, exceto `CatalogController.products` (retorna diretamente o mapa `{"data", "pagination"}` montado por `CatalogService`) e endpoints `DELETE` (`204 No Content` sem corpo).

## Arquivos Críticos
- `AuthController.java`
- `CatalogController.java`
- `CartController.java`
- `OrderController.java`
- `PaymentController.java`
- `UserController.java`

## Observações Técnicas e Débitos Identificados
- **Falta de `@Valid` em endpoints de escrita**:
  - `PaymentController.create` não anota `@RequestBody CreatePayment` com `@Valid` (nem há `@NotBlank` em `orderId`), permitindo `orderId` nulo chegar até `OrderRepository.findById(null)` (erro 500).
  - `UserController.update` não usa `@Valid`.
- **Inconsistência de localização de DTOs**: `PaymentController` define `record CreatePayment` dentro do controller, enquanto `AuthController`, `CartController`, `CatalogController` e `UserController` usam records definidos dentro dos serviços.
- **Vazamento do modelo JPA na API**: os controllers retornam `Object` contendo diretamente entidades JPA (`Product`, `Category`, `PurchaseOrder`, `Payment`, `User`), acoplando a API pública ao modelo de persistência.
- **Divergência de nome de parâmetro no carrinho**: `CartController.remove` declara `{itemId}`, mas o `CartService.remove` trata esse identificador como `productId`.
- **Risco de `LazyInitializationException`**: `OrderController.list` retorna entidades `PurchaseOrder` cujos `items` são `LAZY` enquanto `spring.jpa.open-in-view` está `false`.

## Regras Próprias do Módulo (Alinhamento SDD)
- **`CatalogController`**:
  - Consultas públicas (`GET /products/**`) devem ocultar imediatamente produtos com status `INACTIVE`;
  - Contratos de produto devem suportar vínculo com múltiplas categorias (N:N) e categorias com profundidade ilimitada.
- **`UserController`**:
  - `DELETE /api/v1/users/{id}` deve ser permitido apenas a `ADMIN` (usuário não pode deletar a própria conta);
  - Usuário autenticado pode alterar a própria senha logado.
- **`OrderController`**:
  - Atualmente `GET /api/v1/orders` lista todos os pedidos do usuário sem filtro e não existe rota de `ADMIN` para listar pedidos de um usuário;
  - Evoluir endpoints para receber endereço de entrega no checkout, permitir ao cliente marcar recebimento (`DELIVERED`) e ao `ADMIN` avançar os demais status operacionais (`PACKING`, `SHIPPED`), sem permitir cancelamento parcial de itens.
- **`PaymentController`**:
  - O front-end chamará diretamente a rota de confirmação (`POST /api/v1/payments/{id}/confirm`).
- **Pendências do módulo**: padronização de DTOs de entrada/saída (com OpenAPI/Swagger), definição de rota administrativa de listagem de pedidos, eventuais rotas de alteração de quantidade/limpeza do carrinho e `/auth/refresh`.
