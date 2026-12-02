# Módulo `br.com.ecommerce` (Pacote Raiz da Aplicação)

## Objetivo do Módulo
Fornecer o ponto de entrada principal da aplicação Spring Boot e servir como pacote raiz para o *component scan* automático das camadas do sistema.

## Responsabilidade Principal
Inicializar o contexto Spring Boot (`@SpringBootApplication`), habilitando autoconfiguração, varredura de componentes nos subpacotes (`config`, `controller`, `service`, `repository`, `model`) e servidor web embutido.

## Funcionalidades Existentes
- `EcommerceApplication.main(String[] args)`: inicializa a aplicação via `SpringApplication.run(EcommerceApplication.class, args)`.

## Dependências Internas e Externas
- **Externas**: `org.springframework.boot.SpringApplication`, `org.springframework.boot.autoconfigure.SpringBootApplication`.
- **Internas (implícitas via component scan)**: descobre beans, entidades JPA e repositórios em todos os subpacotes abaixo de `br.com.ecommerce`.

## Módulos Relacionados
- `br.com.ecommerce.config` (carregado na inicialização do contexto)
- `br.com.ecommerce.controller`
- `br.com.ecommerce.service`
- `br.com.ecommerce.repository`
- `br.com.ecommerce.model`
- `src/main/resources` (`application.yml` lido no startup)

## Pontos de Entrada
- `EcommerceApplication.main(String[] args)` (também referenciado pelo `spring-boot-maven-plugin` em `pom.xml`).

## Fluxos Importantes
1. Inicialização da JVM e execução de `EcommerceApplication.main`.
2. Carga de `src/main/resources/application.yml`.
3. Subida do datasource H2 (`./data/ecommerce.mv.db`), Hibernate (`ddl-auto: update`), filtro de segurança (`SecurityConfig`) e controladores REST.

## Arquivos Críticos
- `EcommerceApplication.java`

## Observações Técnicas e Débitos Identificados
- Nenhuma anotação adicional de infraestrutura (`@EnableScheduling`, `@EnableJpaAuditing`, etc.) está configurada neste pacote.
- Os timestamps `createdAt` e `updatedAt` das entidades são atualizados manualmente nas entidades/serviços em vez de usarem auditoria automática JPA.

## Regras Próprias do Módulo (Alinhamento SDD)
- **Execução local e arquitetura em camadas**: preservar o *component scan* restrito às camadas `config`, `controller`, `service`, `repository` e `model` em modo single-tenant, sem dependências de Docker.
- **Pendência para futuras specs**: definir se o bootstrap do primeiro usuário `ADMIN` será feito no startup da aplicação (ex.: runner/seed) ou por outro mecanismo.
