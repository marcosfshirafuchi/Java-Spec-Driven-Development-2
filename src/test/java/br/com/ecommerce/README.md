# Módulo `src/test/java/br/com/ecommerce`

## Objetivo do Módulo
Abrigar a suíte de testes automatizados (unitários e de integração) da aplicação `ecommerce-springboot`.

## Responsabilidade Principal
Validar o comportamento funcional, regras de negócio, contratos REST, segurança JWT/RBAC e persistência JPA do sistema.

## Funcionalidades Existentes
- **`EcommerceApplicationTests`**:
  - `projectSkeleton()`: único método `@Test`, executa `assertTrue(true)`.

## Dependências Internas e Externas
- **Internas**: nenhuma classe de produção é importada ou exercitada atualmente.
- **Externas** (declaradas no `pom.xml` com escopo `test`):
  - `org.springframework.boot:spring-boot-starter-test` (JUnit 5, Mockito, AssertJ, MockMvc)
  - `org.springframework.security:spring-security-test`

## Módulos Relacionados
- Todos os pacotes sob `src/main/java/br/com/ecommerce` (alvos futuros de teste).
- `pom.xml` (execução via `mvn test`).

## Pontos de Entrada
- `EcommerceApplicationTests` executado pelo Maven Surefire (`mvn test`).

## Fluxos Importantes
- Execução verificada em ambiente local: `mvn test` executa 1 teste (`EcommerceApplicationTests`), com 0 falhas, 0 erros e 0 ignorados.

## Arquivos Críticos
- `EcommerceApplicationTests.java`

## Observações Técnicas e Débitos Identificados
- **Cobertura funcional nula**: o único teste existente não carrega o contexto Spring (`@SpringBootTest`) nem valida controllers, serviços, segurança ou repositórios.
- **Dependência de teste não utilizada**: `spring-security-test` está declarada no `pom.xml`, mas nenhum teste utiliza `MockMvc` com suporte de segurança.
- **Ausência de `src/test/resources/application.yml`**: futuros testes de integração devem evitar poluir o banco H2 local `./data/ecommerce.mv.db`, usando perfil de teste ou H2 em memória.

## Regras Próprias do Módulo (Alinhamento SDD)
- **Cenários obrigatórios a cobrir conforme definições levantadas**:
  - Restrição de exclusão de usuário (`DELETE /api/v1/users/{id}`) exclusivamente a `ADMIN` e alteração de senha pelo próprio usuário logado;
  - Ocultação imediata de produtos `INACTIVE` do catálogo público, associação de produto a múltiplas categorias (N:N) e categorias sem limite de profundidade;
  - Máquina de estados de pedido (`PENDING` → `PAID` → `PACKING` → `SHIPPED` → `DELIVERED` + `CANCELED`), endereço de entrega compondo `Order`, autorização por papel (`USER` marca `DELIVERED`; `ADMIN` altera demais status), proibição de cancelamento parcial e estorno de estoque apenas antes de `SHIPPED`;
  - Confirmação de pagamento acionada via endpoint de confirmação.
- **Pendência do módulo**: definir a pirâmide de testes e cobertura mínima exigida por especificação, além da configuração isolada de banco de testes.
