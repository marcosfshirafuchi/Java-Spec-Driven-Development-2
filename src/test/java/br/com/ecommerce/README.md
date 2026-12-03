# Módulo `src/test/java/br/com/ecommerce`

## Objetivo do Módulo
Abrigar a suíte de testes automatizados (unitários e de integração) da aplicação `ecommerce-springboot`.

## Responsabilidade Principal
Validar o comportamento funcional, regras de negócio, contratos REST, segurança JWT/RBAC e persistência JPA do sistema.

## Funcionalidades Existentes
- **`EcommerceApplicationTests`**:
  - `projectSkeleton()`: teste unitário básico (`assertTrue(true)`).
- **Testes Unitários (`unit/`)**:
  - `DeliveryAddressValidationUnitTest` (`10` testes): Bean Validation de `CheckoutRequest` e `DeliveryAddressInput`.
  - `OrderLifecycleUnitTest` (`21` testes): matriz completa de transições administrativas (`OrderStatus.canTransitionToAdmin`), confirmação de entrega (`canDeliver`) e permissões de cancelamento (`isCancelableBy`).
  - `OrderCancellationUnitTest` (`3` testes): restauração de estoque (`restoresStockOnCancel`) e transições de `PaymentStatus` no cancelamento/estorno.
- **Testes de Integração e Concorrência (`integration/`)**:
  - `CheckoutAndAddressIntegrationTest` (`6` testes): checkout com/sem complemento, normalização, falhas atômicas de validação, ausência de `tenantId`, listagem própria sem paginação (`FR-009`) e imutabilidade do `DeliveryAddress`.
  - `OrderLifecycleAndAdminIntegrationTest` (`3` testes): pagamento, RBAC admin, listagem filtrada/paginada/ordenada com fallback de limites, consulta por ID, avanço `PAID → PACKING → SHIPPED`, entrega exclusiva pelo titular (`DELIVERED`) e bloqueio de transições inválidas.
  - `OrderCancellationAndRefundIntegrationTest` (`7` testes): cancelamento via `DELETE /api/v1/orders/{id}` em `PENDING`/`PAID`/`PACKING`, bloqueio em `SHIPPED`/`DELIVERED`/`CANCELED`, `401` sem autenticação, verificação de remoção da rota anterior `POST /api/v1/orders/{id}/cancel`, proibição de cancelamento parcial, estorno simulado idempotente por `ADMIN` e casos `404`/`409`.
  - `OrderConcurrencyIntegrationTest` (`4` testes): corrida de checkout na última unidade, cancelamento duplo simultâneo via `DELETE /api/v1/orders/{id}`, corrida `confirm` vs. `cancel` e `create payment` vs. `cancel`.
- **Suporte (`support/TestDataHelper`) e Config (`src/test/resources/application.yml`)**:
  - Banco H2 em memória (`jdbc:h2:mem:ecommerce-test`), `ddl-auto: create-drop`, `open-in-view: false`, `app.admin-seed.enabled: false` (zero containers/Docker).

## Dependências Internas e Externas
- **Internas**: `br.com.ecommerce.{model,repository,service,controller,config}`.
- **Externas** (declaradas no `pom.xml` com escopo `test`):
  - `org.springframework.boot:spring-boot-starter-test` (JUnit 5, Mockito, AssertJ, MockMvc)
  - `org.springframework.security:spring-security-test`

## Módulos Relacionados
- Todos os pacotes sob `src/main/java/br/com/ecommerce`.
- `pom.xml` (execução via `mvn clean verify` ou `mvn test`).
- `postman/` (suíte de caixa preta ponta a ponta contra o servidor local).
- `docs/AMBIENTE_LOCAL.md` (procedimentos consolidados de execução local sem Docker).

## Pontos de Entrada
- Execução via Maven Surefire (`mvn clean verify` ou `mvn test` dentro de `ecommerce-springboot/`).

## Fluxos Importantes
- Execução verificada em ambiente local: `mvn clean verify` executa `55` testes (`0` falhas, `0` erros, `0` ignorados).

## Arquivos Críticos
- `support/TestDataHelper.java`
- `unit/DeliveryAddressValidationUnitTest.java`, `unit/OrderLifecycleUnitTest.java`, `unit/OrderCancellationUnitTest.java`
- `integration/CheckoutAndAddressIntegrationTest.java`, `integration/OrderLifecycleAndAdminIntegrationTest.java`, `integration/OrderCancellationAndRefundIntegrationTest.java`, `integration/OrderConcurrencyIntegrationTest.java`
- `src/test/resources/application.yml`

## Observações Técnicas e Débitos Identificados
- A cobertura atual foca a spec `001-order-lifecycle-delivery-cancellation`; módulos legados de catálogo, autenticação, carrinho e usuários ainda aguardam suítes dedicadas em futuras especificações.

## Regras Próprias do Módulo (Alinhamento SDD)
- **Execução sem container**: manter testes integrados em H2 em memória isolado (`src/test/resources/application.yml`) sem poluir `./data/ecommerce.mv.db`.
- **Cobertura obrigatória da Spec 001**: validada integralmente tanto em caixa branca (`55` testes JUnit 5) quanto em caixa preta (`postman/`).
- **Pendência para futuras specs**: cobrir evoluções futuras de catálogo (N:N, `INACTIVE`), exclusão restrita de usuários e eventual `/auth/refresh`.
