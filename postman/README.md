# Testes de Caixa Preta com Postman

Esta pasta contém a suíte de testes de caixa preta para a feature `001-order-lifecycle-delivery-cancellation` (incluindo cancelamento via `DELETE {{baseUrl}}/orders/{{orderId}}`).

## Arquivos
- [`ecommerce-order-lifecycle.postman_collection.json`](ecommerce-order-lifecycle.postman_collection.json): Collection Postman v2.1 com `85` requisições e asserções `pm.test(...)` cobrindo US1, US2, US3 e casos de borda (incluindo `DELETE /api/v1/orders/{id}`, `401` sem autenticação e verificação de desativação do endpoint anterior `/cancel`).
- [`local.postman_environment.json`](local.postman_environment.json): Variáveis de ambiente para execução local em `http://localhost:8080/api/v1`.

## Como Executar

Consulte também o guia global [../docs/AMBIENTE_LOCAL.md](../docs/AMBIENTE_LOCAL.md).

1. Inicie a aplicação localmente (JDK 21 + H2 local, sem Docker):
   ```bash
   cd ecommerce-springboot
   mvn spring-boot:run
   ```
2. **Via Postman Desktop**:
   - Importe os dois arquivos JSON no Postman (`ecommerce-order-lifecycle.postman_collection.json` e `local.postman_environment.json`);
   - Selecione obrigatoriamente o environment **`Ecommerce Spring Boot - Local (H2)`** no seletor de Environment no canto superior direito (ele define `baseUrl = http://localhost:8080/api/v1` e as variáveis usadas entre as requisições; executar com outro environment ou sem `/api/v1` provoca `401` em `/auth/login` e envia chaves `{{...}}` literais para o Tomcat);
   - Execute a collection inteira pelo **Collection Runner** na ordem das pastas (`01` a `04`).
3. **Via Newman CLI** (sem Docker):
   ```bash
   npx newman run postman/ecommerce-order-lifecycle.postman_collection.json -e postman/local.postman_environment.json
   ```
