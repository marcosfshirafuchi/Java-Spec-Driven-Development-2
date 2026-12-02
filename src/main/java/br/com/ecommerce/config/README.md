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
   - Trata `DataIntegrityViolationException` retornando `409 Conflict` com mensagem `"Conflito de integridade no banco de dados"`.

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

## Observações Técnicas e Débitos Identificados
- **Violação de camada (`config` -> `service`)**: `ErrorHandler` depende diretamente de `br.com.ecommerce.service.ApiException`. Idealmente, `ApiException` deveria ficar em um pacote neutro de exceções compartilhadas.
- **Brecha de validação de tipo de token JWT**: `jwtAuthConverter()` e `jwtDecoder()` não verificam a claim `"type"` emitida por `AuthService`. Assim, um `refreshToken` (validade de 7 dias) é aceito como token de acesso nas rotas protegidas.
- **Rota `/actuator/health` órfã**: liberada em `SecurityConfig`, mas `spring-boot-starter-actuator` não está declarado no `pom.xml`.
- **Cobertura parcial no `ErrorHandler`**: exceções como `AccessDeniedException` (de `@PreAuthorize`), `HttpMessageNotReadableException`, `InvalidDataAccessApiUsageException` (ex.: `orderId` nulo em `PaymentController.create`) e `IllegalStateException` não são capturadas pelo `ErrorHandler`, caindo no handler padrão do Spring Boot.
- **Segredo JWT e H2 Console**: `app.jwt-secret` tem valor padrão de desenvolvimento e `/h2-console/**` está aberto sem autenticação; inadequado para produção.

## Regras Próprias do Módulo (Alinhamento SDD)
- **Autorização por papel (`ROLE_USER` vs `ROLE_ADMIN`)**:
  - A exclusão de conta (`DELETE /api/v1/users/{id}`) deve ser restrita exclusivamente a `ROLE_ADMIN` (usuário comum não pode deletar a própria conta);
  - Operações administrativas de mudança de status de pedido (`PACKING`, `SHIPPED`) são exclusivas de `ROLE_ADMIN`, enquanto o cliente (`ROLE_USER`) marca o pedido como recebido (`DELIVERED`).
- **Single-tenant**: não haverá extração ou validação de `tenantId` em filtros ou claims JWT.
- **Pendências do módulo**: definir política de CORS para o front-end consumidor, validar claim `type == "access"` no JWT, completar mapeamentos de erro (`403`/`400`/`500`) no `ErrorHandler` e definir perfilamento de `/h2-console` e `/actuator/health`.
