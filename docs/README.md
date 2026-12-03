# Documentação Técnica — `docs/`

Este diretório concentra a documentação oficial de arquitetura e negócio do projeto **ecommerce-springboot**, utilizada como base para o desenvolvimento orientado a especificações (**Spec-Driven Development**).

## Documentos Globais

- [Arquitetura do Sistema](./architecture.md): visão arquitetural, camadas, padrões, regras arquiteturais, convenções técnicas, fluxos entre módulos, dependências críticas, riscos/débitos técnicos, diretrizes evolutivas e alinhamentos/pendências técnicas levantados em entrevista.
- [Objetivo do Sistema](./objetivo-do-sistema.md): propósito, problemas resolvidos, atores, funcionalidades centrais, fluxos de negócio, visão de produto, decisões de produto definidas em entrevista, lacunas em aberto e contexto operacional.
- [Ambiente Local de Execução e Testes](./AMBIENTE_LOCAL.md): guia global com versões de Java/Spring Boot, comandos Maven sem wrapper, configuração do H2 local/testes, variáveis de ambiente, portas, execução de JUnit 5/Postman sem Docker e soluções de problemas identificados.

## Documentação Local por Módulo

- [Raiz do Projeto (`ecommerce-springboot`)](../README.md)
- [Pacote Raiz (`br.com.ecommerce`)](../src/main/java/br/com/ecommerce/README.md)
- [Módulo `config`](../src/main/java/br/com/ecommerce/config/README.md)
- [Módulo `controller`](../src/main/java/br/com/ecommerce/controller/README.md)
- [Módulo `service`](../src/main/java/br/com/ecommerce/service/README.md)
- [Módulo `repository`](../src/main/java/br/com/ecommerce/repository/README.md)
- [Módulo `model`](../src/main/java/br/com/ecommerce/model/README.md)
- [Recursos (`src/main/resources`)](../src/main/resources/README.md)
- [Testes (`src/test/java/br/com/ecommerce`)](../src/test/java/br/com/ecommerce/README.md)
