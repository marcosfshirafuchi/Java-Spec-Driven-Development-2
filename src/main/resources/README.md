# Módulo `src/main/resources`

## Objetivo do Módulo
Fornecer as configurações externas e propriedades de runtime consumidas pelo Spring Boot durante a inicialização da aplicação.

## Responsabilidade Principal
Definir porta HTTP, conexão com banco H2 local em arquivo, comportamento do Hibernate/JPA, console H2 e segredo de assinatura JWT.

## Funcionalidades Existentes
- **`application.yml`**:
  - `server.port`: `${PORT:8080}`
  - `spring.datasource`: URL `jdbc:h2:file:./data/ecommerce;DB_CLOSE_ON_EXIT=FALSE`, driver `org.h2.Driver`, usuário `sa`, senha `""`
  - `spring.jpa.hibernate.ddl-auto`: `update`
  - `spring.jpa.open-in-view`: `false`
  - `spring.h2.console`: `enabled: true`, `path: /h2-console`
  - `app.jwt-secret`: `${JWT_SECRET:change-this-development-only-secret-32-characters-minimum}`
  - `app.admin-seed`: `enabled: ${ADMIN_SEED_ENABLED:true}`, `name: Administrador`, `email: ${ADMIN_EMAIL:admin@ecommerce.local}`, `password: ${ADMIN_PASSWORD:Admin@123}`

## Dependências Internas e Externas
- **Consumidores internos**:
  - `SecurityConfig` lê `@Value("${app.jwt-secret}")`.
  - Spring Data JPA / H2 consomem `spring.datasource.*`, `spring.jpa.*` e `spring.h2.console.*`.
- **Externas**: variáveis de ambiente opcionais `PORT` e `JWT_SECRET`; sistema de arquivos local para `./data/ecommerce.mv.db`.

## Módulos Relacionados
- `br.com.ecommerce.config` (`SecurityConfig`)
- `br.com.ecommerce.repository` / `br.com.ecommerce.model` (via Hibernate/H2)
- `ecommerce-springboot/data/` (diretório onde o arquivo `ecommerce.mv.db` é criado/lido)

## Pontos de Entrada
Carregado automaticamente pelo `SpringApplication` no startup (`EcommerceApplication`).

## Fluxos Importantes
1. Resolução de caminho relativo `./data/ecommerce`: depende do diretório de trabalho (`CWD`) no momento da execução (`ecommerce-springboot/`).
2. `open-in-view: false`: fecha o `EntityManager` ao fim dos métodos `@Transactional`/repositório, antes da serialização JSON nos controllers.

## Arquivos Críticos
- `application.yml`

## Observações Técnicas e Débitos Identificados
- **Sem perfis (`dev`, `test`, `prod`)**: há apenas um `application.yml` único configurado para desenvolvimento local.
- **Segredo JWT padrão em texto claro**: o fallback de `app.jwt-secret` deve ser substituído via variável de ambiente `JWT_SECRET` fora do ambiente local.
- **`ddl-auto: update` e console H2 habilitado**: não há ferramenta de migração versionada (Flyway/Liquibase), e o console H2 fica acessível em `/h2-console`.
- **Sensibilidade ao diretório de execução**: executar o JAR fora de `ecommerce-springboot/` cria outro arquivo `./data/ecommerce.mv.db` relativo ao novo CWD.

## Regras Próprias do Módulo (Alinhamento SDD)
- **Execução local sem Docker**: manter configuração padrão apontando para H2 em arquivo (`./data/ecommerce.mv.db`) e `spring.jpa.open-in-view: false`.
- **Pendências do módulo**: definir configuração de origens CORS para o front-end consumidor, criação de perfis (`dev`, `test`, `prod`) e adoção ou não de scripts Flyway/Liquibase no lugar de `ddl-auto: update` + `SchemaCompatibilityConfig`.
