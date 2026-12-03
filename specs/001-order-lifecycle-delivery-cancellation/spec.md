# Especificação de Feature: Ciclo de Vida de Pedidos, Endereço de Entrega e Cancelamento

**Branch da Feature**: `001-order-lifecycle-delivery-cancellation`

**Criado em**: 2026-12-02

**Status**: Implementado e Validado

**Entrada**: Descrição do usuário: "Ciclo de vida completo de pedidos (PENDING, PAID, PACKING, SHIPPED, DELIVERED, CANCELED), endereço de entrega como entidade DeliveryAddress em composição One-to-One imutável com Order, permissões de alteração de status por papel, gerenciamento administrativo paginado/ordenado/filtrado, cancelamento integral com estorno simulado (CANCELED / REFUND_PENDING / REFUNDED) e restauração única de estoque para PENDING, PAID e PACKING, em loja única."

## Cenários de Usuário e Testes *(obrigatório)*

### História de Usuário 1 - Checkout com Endereço de Entrega Imutável (Prioridade: P1)

Um cliente autenticado com itens válidos no carrinho finaliza a compra informando obrigatoriamente um endereço de entrega completo (`DeliveryAddress`), gerando um pedido vinculado ao seu usuário em estado inicial aguardando pagamento (`PENDING`), com composição One-to-One imutável do endereço histórico do pedido e baixa atômica do estoque dos produtos comprados.

**Por que esta prioridade**: Sem a criação atômica do pedido composto pelo registro histórico de endereço de entrega e pela baixa consistente de estoque no checkout, nenhuma etapa posterior de pagamento, gestão administrativa, envio, entrega ou cancelamento pode existir.

**Teste Independente**: Pode ser testada isoladamente autenticando um cliente com itens disponíveis no carrinho, submetendo o checkout com todos os campos obrigatórios de `DeliveryAddress` (nome do destinatário, CEP, logradouro, número, bairro, cidade, estado e país, além de complemento opcional) e verificando que o pedido é criado em `PENDING` com endereço imutável associado, itens registrados e estoque decrementado.

**Cenários de Aceitação**:

1. **Dado** um cliente autenticado com carrinho não vazio de produtos ativos e com estoque suficiente, **Quando** ele realiza o checkout fornecendo `DeliveryAddress` completo (com ou sem complemento opcional), **Então** o sistema cria o pedido em `PENDING`, persiste `DeliveryAddress` em composição One-to-One como registro histórico imutável do pedido, reduz atomicamente o estoque dos produtos e limpa o carrinho.
2. **Dado** um cliente autenticado tentando finalizar o checkout com endereço ausente ou faltando qualquer campo obrigatório (exceto complemento), **Quando** ele submete o checkout, **Então** o sistema rejeita a solicitação e mantém estoque e carrinho inalterados.
3. **Dado** um cliente autenticado com múltiplos pedidos realizados, **Quando** ele solicita a listagem dos seus próprios pedidos, **Então** o sistema retorna todos os pedidos pertencentes a esse cliente sem paginação restritiva ou filtros (`FR-009`), incluindo itens e endereço de entrega.
4. **Dado** um pedido já criado com `DeliveryAddress`, **Quando** ocorre tentativa de alterar posteriormente o endereço registrado no pedido ou cadastrar endereços salvos/frete no perfil nesta etapa, **Então** o sistema impede a modificação do endereço histórico e mantém tais recursos fora do escopo.

---

### História de Usuário 2 - Ciclo de Vida do Pedido e Gerenciamento Administrativo (Prioridade: P2)

Após o front-end acionar a confirmação de pagamento (`PAID`), um administrador utiliza rotas administrativas exclusivas (com listagem paginada, ordenada e filtrável por cliente e status, além de consulta por identificador) para localizar pedidos e avançar o fluxo operacional para separação (`PACKING`) e envio (`SHIPPED`); ao receber o pedido, apenas o cliente titular marca o pedido como entregue (`DELIVERED`).

**Por que esta prioridade**: Assegura a operação ponta a ponta da loja única com visibilidade administrativa completa e segregação estrita de permissões entre cliente e administrador, mantendo intacta a listagem simples do cliente.

**Teste Independente**: Pode ser testada confirmando o pagamento pelo fluxo do front-end (`PENDING` → `PAID`), autenticando um `ADMIN` para listar/filtrar pedidos com paginação e ordenação, consultar um pedido por ID, avançar de `PAID` para `PACKING` e `SHIPPED`, e por fim autenticando o cliente titular para marcar o pedido como `DELIVERED`.

**Cenários de Aceitação**:

1. **Dado** um pedido em estado `PENDING` pertencente ao cliente, **Quando** o front-end aciona a confirmação de pagamento para esse pedido, **Então** o pagamento é confirmado e o pedido transita para `PAID`.
2. **Dado** múltiplos pedidos de diferentes clientes e estados na loja, **Quando** um usuário `ADMIN` consulta os endpoints administrativos filtrando por cliente e/ou status, com parâmetros de paginação e ordenação, ou consulta diretamente por identificador do pedido, **Então** o sistema retorna os pedidos correspondentes com seus dados completos.
3. **Dado** um pedido em estado `PAID`, **Quando** um usuário `ADMIN` atualiza o status para `PACKING` e posteriormente para `SHIPPED`, **Então** o sistema valida e registra cada transição operacional em ordem válida.
4. **Dado** um pedido em estado `SHIPPED` pertencente ao cliente, **Quando** o próprio cliente titular marca o pedido como recebido, **Então** o status do pedido passa para `DELIVERED`.
5. **Dado** um usuário comum (`USER`), **Quando** ele tenta acessar os endpoints administrativos de pedidos, avançar um pedido para `PACKING`/`SHIPPED`, ou quando um `ADMIN` tenta marcar um pedido como `DELIVERED` no lugar do cliente, **Então** o sistema bloqueia a operação por falta de permissão.

---

### História de Usuário 3 - Cancelamento Integral, Estorno Simulado e Restauração Única de Estoque (Prioridade: P3)

Antes do envio (`SHIPPED`), o pedido pode ser cancelado exclusivamente por inteiro — proibindo cancelamentos parciais — respeitando as permissões por estado (`PENDING` por cliente titular ou `ADMIN`; `PAID` e `PACKING` exclusivamente por `ADMIN`), restaurando integralmente o estoque uma única vez e tratando o pagamento conforme já tenha sido confirmado ou não (`CANCELED` para não confirmado; `REFUND_PENDING` e depois `REFUNDED` via estorno simulado para confirmado).

**Por que esta prioridade**: Garante integridade financeira simulada e consistência estrita de estoque contra cancelamentos indevidos, duplicados ou após despacho logístico.

**Teste Independente**: Pode ser testada validando isoladamente: (a) cancelamento de pedido `PENDING` pelo titular ou `ADMIN` (pedido e pagamento não confirmado vão para `CANCELED`, estoque restaurado uma vez); (b) cancelamento de pedido `PAID` ou `PACKING` por `ADMIN` (pedido vai para `CANCELED`, pagamento vai para `REFUND_PENDING`, estoque restaurado uma vez, e confirmação simulada do estorno leva pagamento a `REFUNDED`); e (c) bloqueio de cancelamento por cliente em `PAID`/`PACKING`, bloqueio em `SHIPPED`/`DELIVERED`/`CANCELED`, e bloqueio de cancelamento parcial.

**Cenários de Aceitação**:

1. **Dado** um pedido em estado `PENDING` com pagamento ainda não confirmado, **Quando** o cliente titular ou um `ADMIN` solicita o cancelamento do pedido, **Então** o pedido transita para `CANCELED`, o pagamento associado é atualizado para `CANCELED` e o estoque de todos os itens é restaurado integralmente uma única vez.
2. **Dado** um pedido em estado `PAID` ou `PACKING` com pagamento confirmado, **Quando** um usuário `ADMIN` solicita o cancelamento do pedido, **Então** o pedido transita para `CANCELED`, o pagamento é atualizado para `REFUND_PENDING` e o estoque de todos os itens é restaurado integralmente uma única vez.
3. **Dado** um pagamento em estado `REFUND_PENDING`, **Quando** ocorre a confirmação simulada do estorno sem integração com gateway externo, **Então** o pagamento transita para `REFUNDED` de forma idempotente e sem alterar novamente o estoque.
4. **Dado** um pedido em estado `PAID` ou `PACKING`, **Quando** o cliente titular (`USER`) tenta cancelar o pedido, **Então** o sistema nega a operação por ser exclusiva de `ADMIN`.
5. **Dado** um pedido em estado `SHIPPED`, `DELIVERED` ou `CANCELED`, ou uma solicitação de cancelamento parcial de itens específicos, **Quando** qualquer ator tenta cancelar o pedido ou cancelar apenas parte dos itens, **Então** o sistema proíbe a operação e não altera o estoque.

---

### Casos de Borda

- O que acontece quando ocorrem duas requisições simultâneas ou repetidas de cancelamento para o mesmo pedido em `PENDING`, `PAID` ou `PACKING`? O cancelamento deve ser atômico e idempotente para impedir dupla restauração de estoque; se o pedido já estiver `CANCELED`, novas tentativas de cancelamento devem ser proibidas sem reverter nem duplicar estoque.
- O que acontece quando ocorre confirmação repetida do estorno simulado de um pagamento já `REFUNDED` ou confirmação de estorno em pagamento que não está em `REFUND_PENDING`? Pagamentos fora de `REFUND_PENDING` não podem ser estornados e confirmações duplicadas não devem produzir efeitos colaterais adicionais.
- O que acontece quando um cliente tenta confirmar pagamento de um pedido já `CANCELED` ou já `PAID`? Pedido cancelado não pode ser pago, e confirmação repetida em pedido já pago não deve duplicar alterações de estado ou estoque.
- O que acontece quando um cliente tenta marcar como `DELIVERED` um pedido que está em `PENDING`, `PAID`, `PACKING` ou `CANCELED`, ou pertencente a outro usuário? O sistema deve rejeitar a transição.
- O que acontece quando um administrador tenta retroceder um pedido (`SHIPPED` → `PACKING`, `PACKING` → `PAID`, `DELIVERED` → qualquer estado) ou pular etapas obrigatórias? Transições inválidas no ciclo de vida devem ser rejeitadas.
- O que acontece quando dois clientes finalizam checkout concorrentemente disputando a última unidade em estoque? O controle transacional e de concorrência deve impedir estoque negativo e falha silenciosa.
- O que acontece quando um cliente informa `complemento` vazio/nulo no `DeliveryAddress` vs. omite `nome do destinatário`, `CEP`, `logradouro`, `número`, `bairro`, `cidade`, `estado` ou `país`? Apenas o complemento é opcional; a ausência dos demais campos deve invalidar o checkout.
- O que acontece quando a listagem administrativa recebe parâmetros de paginação/ordenação fora dos limites ou filtros combinados de cliente e status? O sistema deve aplicar limites seguros de paginação, ordenação determinística e combinar filtros corretamente sem afetar a listagem não filtrada do cliente (`FR-009`).

## Requisitos *(obrigatório)*

### Requisitos Funcionais

- **FR-001**: O sistema DEVE operar como uma loja única (single-tenant), compartilhando todos os clientes, itens de catálogo e pedidos sem segregação de tenant.
- **FR-002**: O sistema DEVE exigir uma entidade `DeliveryAddress` válida composta em todo `Order` no momento do checkout, falhando o checkout atomicamente caso qualquer campo obrigatório de endereço esteja ausente ou inválido.
- **FR-003**: O sistema DEVE suportar todos os estados do ciclo de vida de `Order`: `PENDING`, `PAID`, `PACKING`, `SHIPPED`, `DELIVERED` e `CANCELED`.
- **FR-004**: O sistema DEVE transicionar um `Order` de `PENDING` para `PAID` quando a confirmação de pagamento for solicitada pelo fluxo do cliente front-end, validando a propriedade do pedido e impedindo confirmação de pagamento em pedidos `CANCELED`.
- **FR-005**: O sistema DEVE restringir as transições operacionais de status do `Order` (`PACKING` e `SHIPPED`) exclusivamente a usuários `ADMIN`, impondo apenas transições válidas para frente no ciclo de vida.
- **FR-006**: O sistema DEVE permitir que apenas o cliente autenticado titular do `Order` o marque como `DELIVERED`, e somente após o pedido ter atingido o estado `SHIPPED`.
- **FR-007**: O sistema DEVE proibir o cancelamento parcial de itens individuais de um `Order`; o cancelamento DEVE se aplicar estritamente ao pedido inteiro.
- **FR-008**: O sistema DEVE restaurar integralmente o estoque dos produtos uma única vez no cancelamento do `Order` SOMENTE quando o `Order` estiver nos estados `PENDING`, `PAID` ou `PACKING`, e DEVE proibir a restauração de estoque para pedidos em `SHIPPED`, `DELIVERED` e `CANCELED`.
- **FR-009**: O sistema DEVE preservar a listagem sem filtros e sem paginação de todos os pedidos pertencentes ao cliente autenticado (`USER`).
- **FR-010**: O sistema DEVE aplicar as regras de cancelamento de `Order` e estorno simulado da seguinte forma:
  - Permitir que tanto o cliente titular quanto o `ADMIN` cancelem pedidos em `PENDING`;
  - Permitir exclusivamente ao `ADMIN` cancelar pedidos em `PAID` ou `PACKING`;
  - Proibir cancelamentos para pedidos em `SHIPPED`, `DELIVERED` e `CANCELED`;
  - Proibir cancelamentos parciais de itens;
  - Restaurar integralmente as quantidades dos itens do pedido no estoque de forma atômica e no máximo uma vez;
  - Atualizar pagamentos não confirmados para `CANCELED` no cancelamento;
  - Atualizar pagamentos confirmados para `REFUND_PENDING` no cancelamento e para `REFUNDED` após confirmação simulada do estorno (restrita a `ADMIN`, sem integração com gateways externos).
- **FR-011**: O sistema DEVE prover endpoints administrativos dedicados exclusivamente a usuários `ADMIN` que:
  - Listem todos os pedidos da loja;
  - Permitam consultar qualquer pedido específico pelo seu identificador;
  - Permitam filtrar a listagem administrativa por cliente e por status do pedido;
  - Suportem paginação e ordenação na listagem administrativa;
  - Preservem a listagem própria do cliente definida em `FR-009`;
  - Respeitem todas as permissões por papel e transições válidas do ciclo de vida.
- **FR-012**: O sistema DEVE gerenciar o endereço de entrega (`DeliveryAddress`) no checkout da seguinte forma:
  - Exigir endereço válido durante o checkout;
  - Modelar a entidade `DeliveryAddress` em relacionamento de composição One-to-One com `Order`;
  - Armazenar nome do destinatário, CEP, logradouro, número, complemento opcional, bairro, cidade, estado e país;
  - Preservar `DeliveryAddress` como registro histórico imutável do pedido;
  - Não implementar endereços salvos no perfil, cálculo de frete ou integração com Correios nesta etapa.
- **FR-013**: O sistema DEVE garantir atomicidade, segurança contra concorrência e idempotência na baixa de estoque do checkout, nas transições de status do pedido, na restauração de estoque do cancelamento, na confirmação de pagamento e na confirmação simulada de estorno, impedindo estoque negativo, restauração duplicada ou inconsistência entre `Order` e `Payment`.

### Entidades-Chave *(incluir se a feature envolver dados)*

- **Order**: Representa a compra realizada por um cliente na loja única; mantém status (`PENDING`, `PAID`, `PACKING`, `SHIPPED`, `DELIVERED`, `CANCELED`), valor total, timestamps de criação/atualização, coleção de itens comprados e composição obrigatória One-to-One com `DeliveryAddress`.
- **Order Item**: Representa cada produto incluído no pedido com quantidade adquirida e preço unitário registrado no momento do checkout.
- **DeliveryAddress**: Entidade em composição One-to-One imutável com `Order` que armazena o registro histórico de entrega contendo nome do destinatário, CEP, logradouro, número, complemento opcional, bairro, cidade, estado e país.
- **Payment**: Registro único (1:1) vinculado ao `Order` que representa o ciclo de pagamento e estorno simulado (`AWAITING_CONFIRMATION`, `PAID`, `CANCELED`, `REFUND_PENDING`, `REFUNDED`), sem integração com gateway externo nesta etapa.

## Critérios de Sucesso *(obrigatório)*

### Resultados Mensuráveis

- **SC-001**: 100% dos pedidos criados via checkout possuem uma entidade `DeliveryAddress` imutável associada em composição One-to-One com todos os campos obrigatórios validados e status inicial `PENDING`.
- **SC-002**: 100% dos endpoints administrativos de pedidos bloqueiam usuários não `ADMIN`, enquanto suportam consulta por ID, paginação, ordenação e filtros por cliente e status sem alterar a listagem própria do cliente (`FR-009`).
- **SC-003**: 100% das transições de status `PACKING`, `SHIPPED` e cancelamentos de pedidos em `PAID`/`PACKING` são bloqueadas para usuários sem papel `ADMIN`, e 100% das confirmações de recebimento (`DELIVERED`) são aceitas exclusivamente para o cliente titular quando o pedido estiver em `SHIPPED`.
- **SC-004**: 100% das tentativas de cancelamento parcial ou de cancelamento em `SHIPPED`, `DELIVERED` e `CANCELED` são rejeitadas sem alterar pedido, pagamento ou estoque.
- **SC-005**: 100% dos cancelamentos válidos em `PENDING`, `PAID` ou `PACKING` restauram integralmente o estoque uma única vez de forma atômica, atualizando pagamentos não confirmados para `CANCELED` e pagamentos confirmados para `REFUND_PENDING` (evoluindo para `REFUNDED` após confirmação simulada de estorno).

## Premissas

- O sistema opera em execução 100% local sem Docker, utilizando a arquitetura em camadas Java 21 + Spring Boot 3 e banco H2 em arquivo definida para o projeto.
- A autenticação stateless com papéis `USER` e `ADMIN` e o gerenciamento de carrinho por usuário já existem como base do fluxo.
- A confirmação de pagamento continua sendo acionada pelo front-end e o estorno (`REFUND_PENDING` → `REFUNDED`) é simulado pelo `ADMIN` sem integração com gateways externos nesta etapa.
- A baixa de estoque ocorre no momento do checkout (e não na adição ao carrinho).
- Endereços salvos no perfil do usuário, cálculo de frete, integração com Correios e expiração automática de pedidos `PENDING` permanecem fora do escopo desta especificação.
