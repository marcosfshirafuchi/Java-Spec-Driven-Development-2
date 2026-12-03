# Ambiente Local de Execução e Testes (Sem Docker)

> **Documento oficial de configuração e operação local**
> Registra todos os parâmetros necessários para compilar, iniciar, depurar e testar o projeto `ecommerce-springboot` localmente **sem Docker e sem Testcontainers**.

---

## 1. Stack e Versões Configuradas

- **Java**: configurado para **Java 21** em `pom.xml` (`<java.version>21</java.version>`).
  - Ambiente local validado com JDK `21.0.5` configurado no `JAVA_HOME` do Maven (`C:\Program Files\Java\jdk-21`).
- **Spring Boot**: `3.5.6` (`spring-boot-starter-parent`).
- **Maven**: **Apache Maven** instalado localmente (validado com `3.9.9`).
  - O repositório **não possui Maven Wrapper** (`mvnw` / `mvnw.cmd`); utilizar `mvn` diretamente no `PATH`.
- **Docker / Testcontainers**: **proibido / não utilizado**.

---

## 2. Portas e URLs da Aplicação

- **Porta HTTP padrão**: `8080` (sobrescrevível pela variável de ambiente `PORT`).
- **Base da API REST**: `http://localhost:8080/api/v1`
- **Console H2 (apenas desenvolvimento local)**: `http://localhost:8080/h2-console`

---

## 3. Banco de Dados Local (H2)

### 3.1. Execução da Aplicação (`src/main/resources/application.yml`)
- **Engine**: H2 Database embarcado em arquivo.
- **URL JDBC**: `jdbc:h2:file:./data/ecommerce;DB_CLOSE_ON_EXIT=FALSE`
- **Driver**: `org.h2.Driver`
- **Schema Hibernate**: `spring.jpa.hibernate.ddl-auto: update` e `spring.jpa.open-in-view: false`.
- **Console Web H2**: habilitado em `/h2-console`.
- **Regra crítica de diretório de trabalho (`CWD`)**: o caminho `./data/ecommerce` é relativo ao diretório de execução. Inicie a aplicação **sempre** a partir de `ecommerce-springboot/` (ou configure o Working Directory da IDE para `ecommerce-springboot/`) para reutilizar o arquivo `./data/ecommerce.mv.db`.

### 3.2. Execução de Testes JUnit 5 (`src/test/resources/application.yml`)
- **URL JDBC**: `jdbc:h2:mem:ecommerce-test;DB_CLOSE_DELAY=-1` (H2 em memória isolado; não altera `./data/ecommerce.mv.db`).
- **Schema Hibernate**: `ddl-auto: create-drop`, `open-in-view: false`.
- **Console H2 e Seed**: `spring.h2.console.enabled: false` e `app.admin-seed.enabled: false`.

---

## 4. Variáveis de Ambiente

Definidas em `src/main/resources/application.yml` (nunca versionar credenciais reais de produção):

| Variável | Obrigatória localmente | Finalidade |
|---|---|---|
| `PORT` | Não (padrão `8080`) | Porta HTTP do servidor Tomcat embutido |
| `JWT_SECRET` | Não em dev local (possui fallback de desenvolvimento em `application.yml`) | Segredo HMAC-SHA256 (`HS256`, mínimo 32 caracteres) para assinatura/validação de JWT |
| `ADMIN_SEED_ENABLED` | Não (padrão `true` em runtime) | Habilita o bootstrap do usuário administrador local via `AdminSeedConfig` |
| `ADMIN_EMAIL` | Não (possui valor padrão local em `application.yml`) | E-mail da conta `ADMIN` provisionada localmente no startup |
| `ADMIN_PASSWORD` | Não (possui valor padrão local em `application.yml`) | Senha da conta `ADMIN` provisionada localmente; definir via ambiente quando alterada |

> **Observação sobre segurança**: caso sobrescreva `ADMIN_EMAIL` ou `ADMIN_PASSWORD` localmente, atualize as variáveis equivalentes no environment do Postman (`postman/local.postman_environment.json`) apenas em memória local, sem commitar credenciais sensíveis.

---

## 5. Dependências Externas Locais

- **Obrigatórias**:
  - JDK 21 (`JAVA_HOME` apontando para JDK 21)
  - Apache Maven (`mvn` no `PATH`)
- **Opcional (para testes de caixa preta via CLI)**:
  - Node.js / `npx` com `newman` (`npx newman run ...`) ou **Postman Desktop**

---

## 6. Procedimentos Operacionais

### 6.1. Iniciar e Encerrar a Aplicação (Sem Docker)
No diretório `ecommerce-springboot/`:

```powershell
# Iniciar aplicação localmente
mvn spring-boot:run
```

- Alternativa via IntelliJ IDEA: abrir `ecommerce-springboot` como projeto Maven, selecionar JDK 21, configurar Working Directory para `ecommerce-springboot/` e executar `br.com.ecommerce.EcommerceApplication`.
- Alternativa via JAR empacotado (após `mvn clean verify`):
  ```powershell
  java -jar target/ecommerce-springboot-1.0.0.jar
  ```
- **Encerrar**: pressionar `Ctrl + C` no terminal (ou usar o botão Stop na IDE) para desligar o servidor Tomcat e fechar a conexão com o arquivo H2 com segurança.

### 6.2. Executar Testes Automatizados (Caixa Branca)
No diretório `ecommerce-springboot/`:

```powershell
# Compilar, rodar todos os testes (unitários, integração e concorrência) e empacotar o JAR
mvn clean verify

# Executar apenas a suíte de testes sem limpar/empacotar
mvn test
```

### 6.3. Executar Testes Postman (Caixa Preta)
1. Inicie a aplicação localmente conforme a seção **6.1** e confirme que `http://localhost:8080` está respondendo.
2. **Via Postman Desktop**:
   - Importe `postman/ecommerce-order-lifecycle.postman_collection.json` e `postman/local.postman_environment.json`.
   - Selecione o environment `Ecommerce Spring Boot - Local (H2)`.
   - Execute toda a collection pelo **Collection Runner** na ordem das pastas (`01` a `04`).
3. **Via Newman CLI** (no diretório `ecommerce-springboot/`):
   ```powershell
   npx newman run postman/ecommerce-order-lifecycle.postman_collection.json -e postman/local.postman_environment.json
   ```

---

## 7. Problemas Identificados e Soluções Aplicadas

| Problema Identificado | Causa | Solução Aplicada |
|---|---|---|
| Banco H2 criado no diretório errado ou sem dados esperados | `./data/ecommerce` depende do diretório de trabalho da JVM | Executar `mvn spring-boot:run` e `java -jar` sempre com CWD em `ecommerce-springboot/` |
| Falha SQL `22030` ao atualizar pedido para `PACKING` em banco H2 legado | `ddl-auto: update` não expande colunas `ENUM` antigas do H2 quando novos valores são adicionados ao enum Java | Campos `status` em `PurchaseOrder` e `Payment` mapeados com `@JdbcTypeCode(SqlTypes.VARCHAR)` (`length = 32`) + `SchemaCompatibilityConfig` convertendo colunas `ENUM` legadas para `VARCHAR(32)` e removendo `TENANT_ID` obsoleto no startup |
| Deadlock SQL `40001` na tabela `PAYMENTS` sob concorrência | `OrderService.cancelOrder` travava `PurchaseOrder → Payment` enquanto `PaymentService.confirm` travava `Payment → PurchaseOrder` | Alinhada a ordem de locks em `PaymentService.create` e `PaymentService.confirm` para `PurchaseOrder → Payment` (hierarquia única `PurchaseOrder → Product → Payment`) |
| Ausência de Maven Wrapper (`mvnw` / `mvnw.cmd`) | Projeto distribuído com `pom.xml` padrão sem wrapper | Executar diretamente `mvn clean verify`, `mvn test` e `mvn spring-boot:run` com Maven local |
| No Postman Desktop, `01.1`–`01.4` retornam `401` em `http://localhost:8080/auth/...` e o Tomcat lança `IllegalArgumentException: Invalid character found in the request target [/admin/orders?userId={{userAId}}...]` | O environment `Ecommerce Spring Boot - Local (H2)` (`postman/local.postman_environment.json`) não foi importado ou não foi selecionado no seletor do canto superior direito do Postman (ficando outro environment/global com `baseUrl = http://localhost:8080` sem `/api/v1` e sem as variáveis da suíte) | Importar `postman/local.postman_environment.json`, selecionar `Ecommerce Spring Boot - Local (H2)` no dropdown de Environment do Postman antes de rodar o Runner e garantir que `baseUrl` seja `http://localhost:8080/api/v1` |
