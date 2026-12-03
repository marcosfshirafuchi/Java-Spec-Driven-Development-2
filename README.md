# API E-commerce — Java 21 + Spring Boot 3 (Execução Local)

API RESTful de e-commerce em **Java 21** e **Spring Boot 3.5.6**, organizada em camadas (`config`, `controller`, `service`, `repository`, `model`) sob o pacote `br.com.ecommerce`.

> **Documentação Oficial (Spec-Driven Development)**
> - [Arquitetura do Sistema](./docs/architecture.md)
> - [Objetivo do Sistema](./docs/objetivo-do-sistema.md)
> - [Ambiente Local de Execução e Testes (Sem Docker)](./docs/AMBIENTE_LOCAL.md)
> - [Guia rápido sem Docker](./README-SEM-DOCKER.md)

---

## Objetivo do Módulo Raiz

Orquestrar o ciclo de build Maven (`pom.xml`), a execução local sem Docker com banco H2 em arquivo (`./data/ecommerce.mv.db`) e a documentação central dos módulos da aplicação.

## Pré-requisitos e Execução Local (Sem Docker)

- **JDK 21** (configurado em `pom.xml`)
- **Maven** (`mvn` instalado; o projeto não utiliza Maven Wrapper)

No diretório `ecommerce-springboot/`:

```bash
# Compilar, executar testes e empacotar (sem Docker)
mvn clean verify

# Executar apenas os testes
mvn test

# Iniciar a aplicação localmente
mvn spring-boot:run
```

- **API base**: `http://localhost:8080/api/v1` (porta configurável via `PORT`)
- **Console H2**: `http://localhost:8080/h2-console` (JDBC URL `jdbc:h2:file:./data/ecommerce`, usuário `sa`, senha vazia)

## Estrutura de Módulos

| Pasta / Módulo | Descrição | Documentação |
|---|---|---|
| `docs/` | Documentação oficial de arquitetura e negócio | [docs/README.md](./docs/README.md) |
| `src/main/java/br/com/ecommerce/` | Bootstrap Spring Boot (`EcommerceApplication`) | [README.md](./src/main/java/br/com/ecommerce/README.md) |
| `src/main/java/br/com/ecommerce/config/` | Segurança JWT/OAuth2 e tratamento global de erros | [README.md](./src/main/java/br/com/ecommerce/config/README.md) |
| `src/main/java/br/com/ecommerce/controller/` | Endpoints REST `/api/v1/*` | [README.md](./src/main/java/br/com/ecommerce/controller/README.md) |
| `src/main/java/br/com/ecommerce/service/` | Regras de negócio, DTOs, transações e `ApiException` | [README.md](./src/main/java/br/com/ecommerce/service/README.md) |
| `src/main/java/br/com/ecommerce/repository/` | Interfaces Spring Data JPA | [README.md](./src/main/java/br/com/ecommerce/repository/README.md) |
| `src/main/java/br/com/ecommerce/model/` | Entidades JPA e enums de domínio | [README.md](./src/main/java/br/com/ecommerce/model/README.md) |
| `src/main/resources/` | Configurações de runtime (`application.yml`) | [README.md](./src/main/resources/README.md) |
| `src/test/java/br/com/ecommerce/` | Suíte de testes JUnit 5 (unitários, integração e concorrência) | [README.md](./src/test/java/br/com/ecommerce/README.md) |
| `postman/` | Suíte caixa preta Postman v2.1 e environment local | [postman/README.md](./postman/README.md) |

## Endpoints Expostos

| Método | Endpoint | Acesso |
|---|---|---|
| `POST` | `/api/v1/auth/register` | Público |
| `POST` | `/api/v1/auth/login` | Público |
| `GET` | `/api/v1/categories` e `/api/v1/categories/{id}` | Público |
| `POST`, `PUT`, `DELETE` | `/api/v1/categories[/{id}]` | `ADMIN` |
| `GET` | `/api/v1/products` e `/api/v1/products/{id}` | Público |
| `POST`, `PUT`, `DELETE` | `/api/v1/products[/{id}]` | `ADMIN` |
| `GET`, `POST`, `DELETE` | `/api/v1/cart`, `/api/v1/cart/items`, `/api/v1/cart/items/{itemId}` | Autenticado |
| `GET`, `POST` | `/api/v1/orders` | Autenticado |
| `POST` | `/api/v1/orders/{id}/deliver` | Titular (`USER`) |
| `DELETE` | `/api/v1/orders/{id}` | Titular (`PENDING`) ou `ADMIN` (`PENDING`/`PAID`/`PACKING`) |
| `POST` | `/api/v1/orders/{id}/items/{itemId}/cancel` | Autenticado (sempre rejeitado com `400`: cancelamento parcial proibido) |
| `GET` | `/api/v1/admin/orders` e `/api/v1/admin/orders/{id}` | `ADMIN` |
| `PATCH` | `/api/v1/admin/orders/{id}/status` | `ADMIN` (`PACKING`, `SHIPPED`) |
| `POST` | `/api/v1/payments`, `/api/v1/payments/{id}/confirm`, `/api/v1/payments/{id}/cancel` | Autenticado (cancelamento pós-pagamento exige `ADMIN`) |
| `POST` | `/api/v1/admin/payments/{id}/refund` | `ADMIN` (`REFUND_PENDING` → `REFUNDED`) |
| `GET`, `PUT`, `DELETE` | `/api/v1/users/{id}` | Próprio usuário ou `ADMIN` |

## Observações, Regras Implementadas e Débitos Conhecidos

- **Histórico**: este projeto é uma conversão de referência de Node.js/Express/Prisma adaptada para rodar 100% localmente sem Docker (PostgreSQL e Redis foram substituídos por H2 em arquivo e `ConcurrentHashMap` em memória).
- **Spec `001-order-lifecycle-delivery-cancellation` implementada**:
  - **Loja única (single-tenant)**: `tenantId` removido das entidades e prefixo `"cart:default:"` substituído por `"cart:"` em `CartService`;
  - **Pedidos, endereço e entrega**: estados `PENDING` → `PAID` → `PACKING` → `SHIPPED` → `DELIVERED` (+ `CANCELED`), `DeliveryAddress` como entidade 1:1 imutável composta ao pedido no checkout, cliente titular marca `DELIVERED`, `ADMIN` gerencia `PACKING`/`SHIPPED` e consulta/filtra pedidos paginados em `/api/v1/admin/orders`, mantendo `GET /api/v1/orders` do cliente sem filtros/paginação;
  - **Cancelamento e estorno simulado**: cancelamento parcial proibido, restauração única de estoque para `PENDING`/`PAID`/`PACKING` (bloqueada em `SHIPPED`/`DELIVERED`/`CANCELED`), `PaymentStatus` enum (`AWAITING_CONFIRMATION`, `PAID`, `CANCELED`, `REFUND_PENDING`, `REFUNDED`) com estorno simulado idempotente por `ADMIN`;
  - **Compatibilidade H2 e seed local**: `AdminSeedConfig` provê administrador local (`admin@ecommerce.local` / `Admin@123`) e `SchemaCompatibilityConfig` atualiza colunas `ENUM` legadas de pedidos/pagamentos para `VARCHAR(32)` em bancos H2 já existentes.
- **Evoluções ainda pendentes de futuras specs**: catálogo (hierarquia/N:N e ocultação de `INACTIVE`), restrição de `DELETE /api/v1/users/{id}` a `ADMIN`, validação da claim `type == "access"` + `/auth/refresh`, persistência de carrinho e validação estrita de divergência de `Idempotency-Key`.
- **Testes**: suíte JUnit 5 com `55` testes automatizados (unitários, integração `MockMvc` e concorrência sobre H2 em memória) além da suíte caixa preta em [postman/](./postman/README.md).
- Mais detalhes em [Arquitetura do Sistema](./docs/architecture.md) e [Objetivo do Sistema](./docs/objetivo-do-sistema.md).
