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
  - Armazena carrinhos em `ConcurrentHashMap<String, String>` serializados em JSON com `ObjectMapper` sob chave `"cart:default:" + user`.
  - `get`, `add` (valida produto existente, `ProductStatus.ACTIVE` e `stock >= existing + quantity`), `remove` (por `productId`), `clear`.
- **`OrderService`**:
  - `list(user)`: lista pedidos do usuário via `PurchaseOrderRepository.findByUserId`.
  - `find(id)`: busca pedido ou lança `404`.
  - `checkout(userId)` (`@Transactional`): lê itens do `CartService`, verifica usuário e cada produto (status `ACTIVE` e estoque suficiente), debita `p.stock`, cria `PurchaseOrder` + `OrderItem`s, calcula `totalValue`, executa `orders.saveAndFlush(order)` e limpa o carrinho.
- **`PaymentService`**:
  - `create(orderId, userId)`: verifica ownership do pedido e retorna pagamento existente para `orderId` ou cria novo (`"AWAITING_CONFIRMATION"`).
  - `confirm(id, userId, key)` (`@Transactional`): exige `Idempotency-Key` não vazia, retorna imediatamente se já `"PAID"`, rejeita se `"CANCELED"`, e atualiza pagamento e pedido para `PAID`.
  - `cancel(id, userId)` (`@Transactional`): rejeita se já `"PAID"`; caso contrário marca pagamento e pedido como cancelados e estorna `item.product.stock += item.quantity`.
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
1. **Checkout Transacional** (`OrderService.checkout`): único fluxo com múltiplas gravações coordenadas entre `ProductRepository`, `PurchaseOrderRepository` e limpeza de estado em `CartService`.
2. **Estorno de Estoque** (`PaymentService.cancel`): percorre `p.order.items`, incrementa `item.product.stock` e persiste via `PurchaseOrderRepository` / `PaymentRepository` dentro de `@Transactional`.

## Arquivos Críticos
- `OrderService.java` (checkout e baixa de estoque)
- `PaymentService.java` (confirmação e estorno de estoque)
- `AuthService.java` (autenticação e emissão JWT)
- `CartService.java` (estado volátil do carrinho)
- `CatalogService.java`, `UserService.java`, `ApiException.java`

## Observações Técnicas e Débitos Identificados
- **Filtragem em memória no catálogo**: `CatalogService.products` executa `products.findAll()` e filtra/pagina em memória, ignorando o método paginado `ProductRepository.findByNameContainingIgnoreCase`.
- **Estado em memória no carrinho**: `CartService` usa `ConcurrentHashMap`, perdendo todos os carrinhos a cada reinicialização. Além disso, `CartService.remove(user, id)` remove por `productId`, apesar da rota chamar o parâmetro de `itemId`.
- **Risco de `LazyInitializationException`**: `OrderService.list(user)` não possui `@Transactional` nem fetch join, enquanto `PurchaseOrder.items` é `LAZY` e `open-in-view` é `false`.
- **Acoplamento em `PaymentService`**: injeta tanto `OrderService` quanto `PurchaseOrderRepository` e modifica `item.product.stock` diretamente em vez de delegar a um serviço de catálogo/estoque.
- **Ausência de controle de concorrência**: não há lock otimista (`@Version`) ou pessimista ao decrementar/estornar `Product.stock`.
- **Idempotência superficial**: `PaymentService.confirm` valida apenas que `Idempotency-Key` não é vazia, sem armazenar ou comparar a chave recebida; a idempotência efetiva depende apenas do estado `"PAID"`.
- **Refresh token sem uso e sem bloqueio**: `AuthService` emite `refreshToken`, mas não o persiste nem há serviço de renovação.
- **Validação incompleta**: `UserService.UpdateUser` não tem `@Email` nem `@Size` em `password`; `CatalogService.saveProduct` não verifica previamente unicidade de `sku` (depende de erro SQL 409).
- **Acoplamento com `config`**: `ApiException` está neste pacote e é importada por `config.ErrorHandler`.

## Regras Próprias do Módulo (Alinhamento SDD)
- **Single-tenant (`CartService` e demais serviços)**: remover o prefixo `"cart:default:"` e qualquer lógica ligada a `tenantId`.
- **`CatalogService`**:
  - Suportar hierarquia de categorias sem limite de profundidade (`parent`);
  - Permitir que um produto pertença a múltiplas categorias (N:N);
  - Garantir que produtos `INACTIVE` sejam removidos imediatamente das listagens/buscas públicas do catálogo.
- **`UserService`**:
  - Restringir `delete` exclusivamente ao papel `ADMIN` (usuário não pode deletar a própria conta);
  - Permitir que o usuário logado altere a própria senha *(pendente definir se exige senha atual)*.
- **`OrderService` e `PaymentService`**:
  - Suportar o fluxo de status `PENDING` → `PAID` → `PACKING` → `SHIPPED` → `DELIVERED` (+ `CANCELED`), restringindo `DELIVERED` ao cliente titular e `PACKING`/`SHIPPED` ao `ADMIN`;
  - Associar a entidade de endereço de entrega ao `PurchaseOrder` no checkout;
  - Proibir cancelamento parcial de itens (apenas cancelamento total do pedido);
  - Restaurar estoque **somente** se o pedido ainda não tiver sido marcado como `SHIPPED` e estiver em `PACKING` ou `PENDING`;
  - Manter confirmação de pagamento acionada diretamente pela rota chamada pelo front-end.
- **Pendências do módulo**: definir regra de cancelamento/reembolso de pedido já pago (`REFUNDED` vs `CANCELED`), persistência do carrinho no H2 vs memória, estratégia de concorrência em estoque, persistência de `Idempotency-Key`, expiração de pedidos `PENDING` e *soft delete* de produtos/usuários com pedidos.
