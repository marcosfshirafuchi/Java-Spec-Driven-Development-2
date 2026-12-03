# Módulo `br.com.ecommerce.config`

## Objetivo do Módulo
Concentrar as configurações transversais de segurança HTTP/JWT e o tratamento global de exceções da API REST.

## Responsabilidade Principal
- Configurar autenticação stateless baseada em JWT (`HS256`), política de autorização de rotas e codificação de senhas;
- Traduzir exceções de negócio, validação e integridade de dados em respostas JSON padronizadas.

## Funcionalidades Existentes
1. **`SecurityConfig`** (`@Configuration`, `@EnableMethodSecurity`):
   - `passwordEncoder()`: instancia `BCryptPasswordEncoder`.
   - `jwtKey()`: cria `SecretKeySpec` (`HmacSHA256`) a partir da propriedade `app.jwt-secret`.
   - `jwtDecoder(SecretKey)` e `jwtEncoder(SecretKey)`: configuram `NimbusJwtDecoder` (`MacAlgorithm.HS256`) e `NimbusJwtEncoder` (`ImmutableSecret`).
   - `filterChain(HttpSecurity)`:
     - Desabilita CSRF e configura `SessionCreationPolicy.STATELESS`;
     - Habilita `frameOptions().sameOrigin()` (necessário para `/h2-console`);
     - Libera acesso público a `/api/v1/auth/**`, `GET /api/v1/products/**`, `GET /api/v1/categories/**`, `/actuator/health` e `/h2-console/**`;
     - Exige autenticação para qualquer outra requisição;
     - Configura `oauth2ResourceServer` com `jwtAuthConverter()`, que converte a claim `"role"` do JWT em `SimpleGrantedAuthority("ROLE_" + role)`.
2. **`ErrorHandler`** (`@RestControllerAdvice`):
   - Trata `ApiException` retornando o `HttpStatus` da exceção e corpo `{"error": {"message": ..., "code": ...}}`;
   - Trata `MethodArgumentNotValidException` retornando `400 Bad Request` com lista de erros de campo em `"details"`;
   - Trata `HttpMessageNotReadableException` e `MethodArgumentTypeMismatchException` retornando `400 Bad Request`;
   - Trata `AccessDeniedException` retornando `403 Forbidden`;
   - Trata `DataIntegrityViolationException` e `ConcurrencyFailureException` retornando `409 Conflict`.
3. **`AdminSeedConfig`** (`@ConditionalOnProperty(name = "app.admin-seed.enabled", havingValue = "true")`):
   - Provisiona no startup um usuário `Role.ADMIN` local padrão (`admin@ecommerce.local` / `Admin@123`) caso não exista no banco.
4. **`SchemaCompatibilityConfig`**:
   - Executa via `SmartInitializingSingleton` a compatibilização idempotente de bancos H2 locais legados: converte `ORDERS.STATUS` e `PAYMENTS.STATUS` de `ENUM` legado para `VARCHAR(32)` e remove colunas obsoletas `TENANT_ID` em `USERS`, `PRODUCTS` e `ORDERS`.

## Dependências Internas e Externas
- **Internas**:
  - `ErrorHandler` importa `br.com.ecommerce.service.ApiException` *(acoplamento reverso `config` -> `service`)*.
- **Externas**:
  - `org.springframework.security.*` (`BCryptPasswordEncoder`, `SecurityFilterChain`, `@EnableMethodSecurity`, `JwtDecoder`, `JwtEncoder`, `JwtAuthenticationConverter`)
  - `com.nimbusds.jose.jwk.source.ImmutableSecret`
  - `org.springframework.web.bind.annotation.RestControllerAdvice` / `@ExceptionHandler`
  - `org.springframework.dao.DataIntegrityViolationException`

## Módulos Relacionados
- `br.com.ecommerce.service`: `AuthService` consome os beans `PasswordEncoder` e `JwtEncoder`; `UserService` consome `PasswordEncoder`; todos os serviços lançam `ApiException`.
- `br.com.ecommerce.controller`: `CatalogController` utiliza `@PreAuthorize("hasRole('ADMIN')")`, habilitado por `@EnableMethodSecurity` em `SecurityConfig`.
- `src/main/resources`: fornece `app.jwt-secret` via `application.yml`.

## Pontos de Entrada
- Beans `@Configuration` e `@Bean` registrados por `SecurityConfig` no startup.
- Handlers globais `@ExceptionHandler` em `ErrorHandler` acionados pelo `DispatcherServlet`.

## Fluxos Importantes
1. **Interceptação de Requisições**: todas as requisições HTTP passam pelo `SecurityFilterChain` antes de alcançar os controllers. Tokens Bearer são decodificados via `NimbusJwtDecoder` e convertidos em `Jwt` + authorities `ROLE_<role>`.
2. **Padronização de Erros**: falhas de validação `@Valid`, violações de constraint SQL ou `ApiException` são convertidas em JSON uniforme sob a chave `"error"`.

## Arquivos Críticos
- `SecurityConfig.java`
- `ErrorHandler.java`
- `AdminSeedConfig.java`
- `SchemaCompatibilityConfig.java`

## Observações Técnicas e Débitos Identificados
- **Violação de camada (`config` -> `service`)**: `ErrorHandler` depende diretamente de `br.com.ecommerce.service.ApiException`. Idealmente, `ApiException` deveria ficar em um pacote neutro de exceções compartilhadas.
- **Brecha de validação de tipo de token JWT**: `jwtAuthConverter()` e `jwtDecoder()` não verificam a claim `"type"` emitida por `AuthService`. Assim, um `refreshToken` (validade de 7 dias) é aceito como token de acesso nas rotas protegidas.
- **Rota `/actuator/health` órfã**: liberada em `SecurityConfig`, mas `spring-boot-starter-actuator` não está declarado no `pom.xml`.
- **Cobertura ampliada no `ErrorHandler`**: `400` (`HttpMessageNotReadableException`, `MethodArgumentTypeMismatchException`, `MethodArgumentNotValidException`), `403` (`AccessDeniedException`) e `409` (`DataIntegrityViolationException`, `ConcurrencyFailureException`) já são tratados; exceções não mapeadas continuam no handler padrão do Spring Boot.
- **Segredo JWT e H2 Console**: `app.jwt-secret` tem valor padrão de desenvolvimento e `/h2-console/**` está aberto sem autenticação; inadequado para produção.

## Regras Próprias do Módulo (Alinhamento SDD)
- **Autorização por papel (`ROLE_USER` vs `ROLE_ADMIN`)**:
  - Operações administrativas de mudança de status de pedido (`PACKING`, `SHIPPED`), listagem/consulta administrativa de pedidos e confirmação de estorno simulado (`REFUNDED`) são exclusivas de `ROLE_ADMIN`, enquanto o cliente titular (`ROLE_USER`) marca o pedido como recebido (`DELIVERED`);
  - Restrição de exclusão de conta (`DELETE /api/v1/users/{id}`) exclusivamente a `ROLE_ADMIN` permanece pendente de futura spec.
- **Single-tenant**: nenhuma extração ou validação de `tenantId` existe em filtros ou claims JWT.
- **Pendências do módulo**: definir política de CORS para o front-end consumidor, validar claim `type == "access"` no JWT e definir perfilamento de `/h2-console` e `/actuator/health`.
