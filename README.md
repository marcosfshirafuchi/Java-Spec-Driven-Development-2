# API E-commerce — Java 21 + Spring Boot 3 (Execução Local)

API RESTful de e-commerce em **Java 21** e **Spring Boot 3.5.6**, organizada em camadas (`config`, `controller`, `service`, `repository`, `model`) sob o pacote `br.com.ecommerce`.

> **Documentação Oficial (Spec-Driven Development)**
> - [Arquitetura do Sistema](./docs/architecture.md)
> - [Objetivo do Sistema](./docs/objetivo-do-sistema.md)
> - [Guia rápido sem Docker](./README-SEM-DOCKER.md)

---

## Objetivo do Módulo Raiz

Orquestrar o ciclo de build Maven (`pom.xml`), a execução local sem Docker com banco H2 em arquivo (`./data/ecommerce.mv.db`) e a documentação central dos módulos da aplicação.

## Pré-requisitos e Execução Local (Sem Docker)

- **JDK 21** (configurado em `pom.xml`)
- **Maven** (`mvn`)

No diretório `ecommerce-springboot/`:

```bash
# Executar testes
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
| `src/test/java/br/com/ecommerce/` | Suíte de testes JUnit 5 | [README.md](./src/test/java/br/com/ecommerce/README.md) |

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
| `POST` | `/api/v1/payments`, `/api/v1/payments/{id}/confirm`, `/api/v1/payments/{id}/cancel` | Autenticado |
| `GET`, `PUT`, `DELETE` | `/api/v1/users/{id}` | Próprio usuário ou `ADMIN` |

## Observações, Regras Definidas e Débitos Conhecidos

- **Histórico**: este projeto é uma conversão de referência de Node.js/Express/Prisma adaptada para rodar 100% localmente sem Docker (PostgreSQL e Redis foram substituídos por H2 em arquivo e `ConcurrentHashMap` em memória).
- **Regras de negócio e produto definidas para evolução (SDD)**:
  - **Loja única (single-tenant)**: sem multi-tenancy (`tenantId` e `"cart:default:"` serão removidos);
  - **Consumidor front-end**: o front-end acionará diretamente a rota de confirmação de pagamento (`POST /api/v1/payments/{id}/confirm`);
  - **Catálogo**: categorias sem limite de profundidade, produtos vinculados a múltiplas categorias (N:N) e produtos `INACTIVE` ocultos imediatamente do catálogo público;
  - **Usuários**: usuário comum **não** pode deletar a própria conta (apenas `ADMIN`), mas pode alterar a própria senha logado;
  - **Pedidos e estoque**: estados `PENDING` → `PAID` → `PACKING` → `SHIPPED` → `DELIVERED` (+ `CANCELED`), endereço de entrega como entidade compondo `Order`, cliente marca `DELIVERED` e `ADMIN` altera os demais status operacionais; cancelamento parcial de itens é proibido e estoque só é restaurado antes de `SHIPPED` (aguardando pagamento ou em separação).
- **Carrinhos voláteis**: os carrinhos ficam em memória (`CartService`) e são perdidos ao reiniciar a aplicação.
- **Autenticação**: `register` cria apenas usuários com `Role.USER`; `refreshToken` é emitido no login/registro, porém não existe endpoint de renovação nem validação da claim `type` no filtro JWT.
- **Pagamentos**: fluxo simulado sem gateway real; `Idempotency-Key` é exigida no header da confirmação, mas não é persistida.
- **Testes**: atualmente há apenas um teste esqueleto (`EcommerceApplicationTests.projectSkeleton`), sem cobertura de integração ou unitária real.
- Mais detalhes em [Arquitetura do Sistema](./docs/architecture.md) e [Objetivo do Sistema](./docs/objetivo-do-sistema.md).
