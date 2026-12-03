# Testes de Caixa Preta com Postman

Esta pasta contém a suíte de testes de caixa preta para a feature `001-order-lifecycle-delivery-cancellation`.

## Arquivos
- [`ecommerce-order-lifecycle.postman_collection.json`](ecommerce-order-lifecycle.postman_collection.json): Collection Postman v2.1 com cenários ponta a ponta (US1, US2, US3 e Casos de Borda) e asserções `pm.test(...)`.
- [`local.postman_environment.json`](local.postman_environment.json): Variáveis de ambiente para execução local em `http://localhost:8080/api/v1`.

## Como Executar

1. Inicie a aplicação localmente (JDK 21 + H2 local, sem Docker):
   ```bash
   cd ecommerce-springboot
   mvn spring-boot:run
   ```
2. **Via Postman Desktop**:
   - Importe os dois arquivos JSON no Postman;
   - Selecione o environment `Ecommerce Spring Boot - Local (H2)`;
   - Execute a collection inteira pelo **Collection Runner** na ordem das pastas (`01` a `04`).
3. **Via Newman CLI** (opcional, caso possua Node/Newman instalado):
   ```bash
   npx newman run postman/ecommerce-order-lifecycle.postman_collection.json -e postman/local.postman_environment.json
   ```
