# MultaJá

Sistema web de gestão de notificações de infração condominial, desenvolvido como projeto final de Engenharia de Software (UFPI). Ele cobre um subconjunto funcional da especificação "Tô de Olho" com dois perfis:

- **Administrador** (síndico/gestor): registra notificações contra unidades do condomínio, acompanha a lista com filtros e analisa as contestações (aceita ou rejeita com justificativa).
- **Proprietário**: vê apenas as notificações das próprias unidades, contesta dentro do prazo (uma contestação por notificação) e acompanha o resultado.

O sistema implementa os requisitos RF-A01..RF-A05 (Administrador) e RF-P01..RF-P04 (Proprietário) da especificação simplificada, sobre a arquitetura vista em aula: microsserviços **Spring Boot 3** (Java 17), um banco **PostgreSQL por serviço**, **Spring Cloud Gateway**, **Eureka**, **OpenFeign + Resilience4j**, **Docker Compose** e frontend **React** servido por **nginx**. Basta `docker compose up --build` para subir tudo.

**Sumário**

- [Arquitetura](#arquitetura)
- [Pré-requisitos](#pré-requisitos)
- [Como rodar](#como-rodar)
- [Contas de demonstração](#contas-de-demonstração)
- [Roteiro de avaliação](#roteiro-de-avaliação)
- [Documentação da API (Swagger)](#documentação-da-api-swagger)
- [Postman](#postman)
- [Testes](#testes)
- [Demonstração de resiliência](#demonstração-de-resiliência)
- [Reiniciar os dados de demonstração](#reiniciar-os-dados-de-demonstração)
- [Limitações conhecidas](#limitações-conhecidas)
- [Mapa de requisitos](#mapa-de-requisitos)
- [Desenvolvimento local](#desenvolvimento-local)
- [Segredos de desenvolvimento](#segredos-de-desenvolvimento)

## Arquitetura

```mermaid
flowchart LR
    Browser["Navegador"]
    Tools["Postman / Swagger UI"]
    Web["frontend<br/>React + nginx :3000"]
    GW["gateway :8080<br/>JWT + papeis"]
    EU["eureka-server :8761"]
    US["usuario-service :8081"]
    NS["notificacao-service :8082"]
    CS["contestacao-service :8083"]
    UDB[("usuario-db<br/>PostgreSQL")]
    NDB[("notificacao-db<br/>PostgreSQL")]
    CDB[("contestacao-db<br/>PostgreSQL")]

    Browser --> Web
    Web -->|"/api/*"| GW
    Tools --> GW
    GW -->|"lb://"| US
    GW -->|"lb://"| NS
    GW -->|"lb://"| CS
    US --- UDB
    NS --- NDB
    CS --- CDB
    NS -.->|"Feign + circuit breaker"| US
    CS -.->|"Feign + circuit breaker"| NS
    GW -.->|"registro"| EU
    US -.->|"registro"| EU
    NS -.->|"registro"| EU
    CS -.->|"registro"| EU
```

| Serviço | Porta interna | Banco | Responsabilidade |
|---------|---------------|-------|------------------|
| `frontend` (nginx) | 80 (publicada em 3000) | - | Serve o SPA React e encaminha `/api/*` ao gateway pela rede do Compose |
| `gateway` | 8080 (publicada em `GATEWAY_PORT`) | - | Ponto único de entrada da API: valida o JWT, aplica a tabela de papéis, injeta a identidade e roteia por `lb://` (Eureka) |
| `eureka-server` | 8761 (publicada só em 127.0.0.1) | - | Registro de serviços |
| `usuario-service` | 8081 | `usuario-db` | Login (emite o JWT), usuário logado, unidades e proprietários |
| `notificacao-service` | 8082 | `notificacao-db` | Tipos de infração, registro e consulta de notificações, regra do prazo de contestação; consulta o `usuario-service` por Feign |
| `contestacao-service` | 8083 | `contestacao-db` | Contestações (uma por notificação), aceite e rejeição; consulta e atualiza o `notificacao-service` por Feign |

Cada serviço lê somente o próprio banco (sem chaves estrangeiras entre bancos); os ids de unidade e de proprietário são referenciados por convenção. As chamadas Feign passam por Resilience4j (`@CircuitBreaker`) com timeouts: se o serviço remoto cair, a API responde 503 com mensagem amigável, sem gravar nada pela metade (veja "Demonstração de resiliência").

**Modelo de segurança**

- O JWT (HS256, claims `sub`, `perfil` e `nome`) é emitido pelo `usuario-service` e validado **apenas no gateway**; o gateway repassa o valor de `perfil` aos serviços no cabeçalho `X-User-Role`.
- O gateway remove qualquer `X-User-Id` / `X-User-Role` enviado pelo cliente e injeta os valores do token; os serviços confiam nesses cabeçalhos porque só o gateway os alcança.
- Tabela de papéis com negação por padrão: sem token, 401; perfil sem permissão, 403; rota roteada sem regra, negada para todos os perfis (403); caminho sem rota no gateway (por exemplo `/internal/**`), 404:

| Rota | Papel |
|------|-------|
| `POST /api/auth/login` | pública (sem token) |
| `GET /v3/api-docs/usuario`, `/v3/api-docs/notificacao`, `/v3/api-docs/contestacao` | públicas (sem token; três linhas exatas, sem curinga) |
| `GET /api/auth/me` | ADMIN, PROPRIETARIO |
| `/api/unidades/**`, `/api/tipos-infracao`, `POST /api/notificacoes`, `GET /api/notificacoes` | ADMIN |
| `GET /api/notificacoes/minhas` | PROPRIETARIO |
| `GET /api/notificacoes/{id}` | ADMIN, PROPRIETARIO |
| `POST /api/contestacoes` | PROPRIETARIO |
| `GET /api/contestacoes/notificacao/{id}` | ADMIN, PROPRIETARIO |
| `POST /api/contestacoes/{id}/aceitar` e `/rejeitar` | ADMIN |

- Atendidos pelo próprio gateway, antes do filtro JWT e por desenho do springdoc: `/swagger-ui*`, `/v3/api-docs` (documento do próprio gateway, sem caminhos), `/v3/api-docs/swagger-config`, `/webjars/**` e `/actuator/health`. Nenhum deles expõe dados de negócio.
- Somente as portas 3000, 8080 (`GATEWAY_PORT`) e 127.0.0.1:8761 são publicadas no host; serviços e bancos só existem na rede interna do Compose.
- Os endpoints `/internal/**` (chamadas entre serviços) não têm rota nem regra no gateway e ficam inacessíveis de fora.
- O isolamento entre proprietários é verificado de novo dentro dos serviços: a notificação de outro proprietário responde 404, igual a um id inexistente.

## Pré-requisitos

- Docker Engine + Docker Compose v2, com pelo menos 6 GB livres no disco do Docker (`bash scripts/docker-preflight.sh` verifica).
- Para os scripts de verificação: bash, curl e python3.
- Para `./gradlew test`: JDK 17 (o toolchain do Gradle baixa se não houver) e Docker em execução (Testcontainers).
- Node >= 22.22 somente para desenvolver o frontend fora do Docker.

## Como rodar

```bash
git clone https://github.com/CarlosRPL/multaja.git
cd multaja
docker compose up --build
```

Para recuperar o terminal quando tudo estiver saudável, use `docker compose up --build -d --wait`. O primeiro build leva alguns minutos; o sistema está pronto quando `docker compose ps` mostra **9 contêineres `healthy`** (3 bancos, Eureka, 3 serviços, gateway e frontend).

| O quê | URL |
|-------|-----|
| Aplicação web (React + nginx) | http://localhost:3000 |
| API Gateway | http://localhost:8080 (porta configurável, veja abaixo) |
| Documentação da API (Swagger UI) | http://localhost:8080/swagger-ui.html |
| Painel do Eureka | http://127.0.0.1:8761 |

### Porta 8080 ocupada

Se a 8080 já estiver em uso, copie `.env.example` para `.env`, defina `GATEWAY_PORT=18080` e rode `docker compose up --build` normalmente. A aplicação web em `:3000` não é afetada (o nginx fala com o gateway pela rede do Compose). Antes de rodar os scripts, exporte o mesmo valor:

```bash
export GATEWAY_PORT=18080
```

## Contas de demonstração

| E-mail | Senha | Perfil | Unidades |
|--------|-------|--------|----------|
| admin@multaja.com | admin123 | Administrador | todas |
| joao@multaja.com | 123456 | Proprietário | Apto 101, Apto 102 |
| maria@multaja.com | 123456 | Proprietário | Apto 201, Apto 202 |
| carlos@multaja.com | 123456 | Proprietário | Apto 301, Apto 302 |

As credenciais não aparecem na tela de login. Os seeds estão em `microservices/usuario-service/src/main/resources/db/migration/V2__seed.sql`.

Notificações do seed:

| Id | Unidade | Proprietário | Tipo de infração | Status inicial |
|----|---------|--------------|------------------|----------------|
| 1 | Apto 101 | João | Barulho excessivo | Pendente |
| 2 | Apto 102 | João | Animais em área comum | Pendente |
| 3 | Apto 201 | Maria | Descarte irregular de lixo | Pendente |
| 4 | Apto 301 | Carlos | Estacionamento irregular | Pendente |
| 5 | Apto 202 | Maria | Obras fora do horário | Pendente (prazo expirado) |
| 101 | Apto 302 | Carlos | Uso indevido de área comum | Contestada (aguardando análise) |
| 102 | Apto 101 | João | Barulho excessivo | Encerrada (contestação aceita) |
| 103 | Apto 201 | Maria | Descarte irregular de lixo | Encerrada (contestação rejeitada) |

Fontes: `microservices/notificacao-service/src/main/resources/db/migration/V3__seed.sql` (ids 1-5), `microservices/notificacao-service/src/main/resources/db/migration/V4__seed_disputes.sql` (ids 101-103) e `microservices/contestacao-service/src/main/resources/db/migration/V3__seed.sql` (as contestações correspondentes).

As datas do seed são relativas ao **primeiro `docker compose up`** do volume: a notificação 5 já nasce com o prazo expirado (registrada 8 dias antes), enquanto as notificações 1 a 4 só estão dentro do prazo de contestação nos primeiros dias depois desse primeiro start. Os seeds rodam uma vez por volume; para voltar ao estado inicial veja "Reiniciar os dados de demonstração". Para o roteiro abaixo, o passo 1 cria uma notificação nova, que sempre está dentro do prazo.

## Roteiro de avaliação

O fluxo completo Administrador, Proprietário, Administrador, pela interface em http://localhost:3000:

1. **Administrador registra a notificação.** Entre com `admin@multaja.com`. Na lista de notificações, clique em "Nova notificação", escolha a unidade **Apto 101**, um tipo de infração, a descrição e a data da ocorrência (hoje) e clique em "Registrar notificação". Resultado: a notificação aparece na lista com o status **Pendente**. Teste também os filtros de **Unidade** e **Status** (ficam na URL e podem ser combinados).
2. **Sair.** Clique em "Sair".
3. **João contesta.** Entre com `joao@multaja.com`. A tela "Minhas notificações" mostra somente as notificações das unidades dele (Apto 101 e Apto 102). Abra a notificação nova, leia "Prazo para contestar" (data limite), escreva o texto da contestação e clique em "Enviar contestação". Resultado: a notificação passa a **Contestada** e a contestação aparece como **Aguardando análise**; o formulário é substituído por "Sua contestação" somente leitura, então não há como enviar uma segunda.
4. **Maria vê só o que é dela.** Saia e entre com `maria@multaja.com`: nenhuma notificação de João ou de Carlos aparece. A notificação 5 (Apto 202) mostra o prazo expirado ("Prazo encerrado em dd/MM/yyyy") e o botão "Enviar contestação" fica desabilitado.
5. **Administrador analisa.** Entre com `admin@multaja.com`, abra a notificação **Contestada** (a nova ou a 101), leia o texto da contestação e use "Rejeitar contestação", informe a justificativa e clique em "Confirmar rejeição" (ou use "Aceitar contestação", com justificativa opcional). Resultado: a notificação passa a **Encerrada**.
6. **João acompanha o resultado.** Entre de novo com `joao@multaja.com` e abra a notificação: o status **Encerrada**, a decisão e a justificativa do administrador aparecem na tela.

O equivalente automatizado desse fluxo, pela mesma origem que o navegador usa (`http://localhost:3000/api`), é:

```bash
bash scripts/smoke-phase3.sh
```

Ele termina com `SMOKE PHASE 3: ALL CHECKS PASSED` (veja a seção "Testes" para as demais verificações).

## Documentação da API (Swagger)

Com o sistema no ar, abra http://localhost:8080/swagger-ui.html (a porta é `GATEWAY_PORT`). A página agrega a documentação dos três serviços: use o seletor no topo para alternar entre `usuario-service`, `notificacao-service` e `contestacao-service`; cada um lista os seus endpoints `/api/...` (os endpoints `/internal/**` ficam fora da documentação).

Para testar uma rota protegida:

1. No `usuario-service`, abra `POST /api/auth/login`, clique em "Try it out" e envie `{"email":"admin@multaja.com","senha":"admin123"}`; copie o valor do campo `token`.
2. Clique em "Authorize", cole o token e confirme.
3. Use "Try it out" em qualquer rota (por exemplo `GET /api/auth/me` ou, no `notificacao-service`, `GET /api/notificacoes`): as chamadas passam pelo gateway, com as mesmas regras de papel da aplicação.

O mesmo login por linha de comando:

```bash
curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@multaja.com","senha":"admin123"}'
```

Detalhes:

- Os documentos OpenAPI brutos ficam em `http://localhost:8080/v3/api-docs/usuario`, `http://localhost:8080/v3/api-docs/notificacao` e `http://localhost:8080/v3/api-docs/contestacao` (públicos, sem token).
- A documentação existe somente na porta do gateway (não em `:3000`). Cada serviço também tem o seu Swagger UI na porta interna (8081, 8082, 8083), alcançável apenas de dentro da rede do Compose.
- Com o `notificacao-service` parado, o documento dele responde 503 pelo gateway.
- A configuração do agregador está em `spring-cloud/gateway/src/main/resources/application.yml`.

Verificação automática (somente leitura; não cria dados):

```bash
bash scripts/smoke-phase4.sh
```

Termina com `SMOKE PHASE 4: ALL CHECKS PASSED`.

## Postman

Para replicar todas as rotas no Postman, importe `postman/MultaJa.postman_collection.json` e `postman/MultaJa.postman_environment.json` (a variável `baseUrl` aponta para http://localhost:8080; ajuste se usar outra `GATEWAY_PORT`) e execute a coleção inteira no Runner, na ordem. A coleção tem sete pastas:

| Pasta | O que comprova |
|-------|----------------|
| Auth | Login do administrador, de João e de Maria e `GET /api/auth/me` de cada um |
| Admin | Tipos de infração, unidades, registro de notificações, lista, filtros por unidade e por status e detalhe |
| Proprietário | Minhas notificações, detalhe, envio de contestações (N1 e N2) e a contestação visível ao próprio João |
| Admin - análise | Detalhe da notificação contestada e da contestação, rejeição de N1 com justificativa e aceite de N2 |
| Proprietário - resultado | O resultado e a justificativa de N1 e N2 visíveis para João |
| Erros esperados | 401 (senha errada, sem token, token inválido), 403 (papel errado), 404 (isolamento: Maria não lê nem contesta o que é de João; notificação inexistente; `/internal/**` não exposto), 409 (segunda contestação, resposta repetida), 400 (justificativa em branco ou ausente, cadastro vazio) e 422 (Maria contesta fora do prazo) |
| Documentação | Os três documentos OpenAPI servidos pelo gateway |

Os tokens são capturados automaticamente pelos testes de login (nada fica salvo no arquivo). Cada execução cria as próprias notificações e contestações e as encerra ao final, então a coleção pode ser repetida. Não exporte a coleção do Postman depois de uma execução com valores atuais salvos, para não gravar tokens no arquivo.

Sem instalar nada, um comando executa a coleção com o newman 6.1.3 em Docker (usa `--network host`, que funciona em Linux; em macOS/Windows com Docker Desktop, use o app do Postman):

```bash
bash scripts/run-postman.sh
```

Termina com `POSTMAN: ALL REQUESTS PASSED` (54 requisições e 93 asserções, 0 falhas). Se o sistema acabou de subir, o script aquece a stack antes de rodar.

Os dois arquivos são gerados por `postman/gerar_colecao.py`; para regerar ou validar (formato, rotas obrigatórias, ausência de tokens):

```bash
python3 postman/gerar_colecao.py
python3 postman/gerar_colecao.py --check
```

## Testes

```bash
./gradlew test
```

Roda os testes unitários das regras de negócio (prazo de contestação em D, D+5 e D+6, uma única contestação por notificação, transições de status, justificativa obrigatória na rejeição, regras do gateway) e os testes de integração em PostgreSQL 17 reais via Testcontainers, com o Flyway e `ddl-auto=validate` de verdade. Os testes de integração ficam no `test` normal do Gradle:

| Classe | Testes | O que cobre |
|--------|--------|-------------|
| `microservices/usuario-service/src/test/java/br/ufpi/multaja/usuario/UsuarioApiIT.java` | 6 | Login de administrador e proprietário, senha errada (401), `/api/auth/me`, `/api/unidades` (200 para ADMIN, 403 para PROPRIETARIO) e o documento OpenAPI |
| `microservices/notificacao-service/src/test/java/br/ufpi/multaja/notificacao/NotificacaoApiIT.java` | 5 | Registro (201, Pendente, proprietário da unidade), filtros, isolamento do proprietário (404 igual a id inexistente), 403 de proprietário na lista do administrador e o documento OpenAPI |
| `microservices/contestacao-service/src/test/java/br/ufpi/multaja/contestacao/ContestacaoApiIT.java` | 3 | Contestação (201), duplicada (409), outro proprietário (404), aceite, rejeição com e sem justificativa e o documento OpenAPI sem rotas `/internal` |
| `microservices/contestacao-service/src/test/java/br/ufpi/multaja/contestacao/ContestacaoRollbackIT.java` | 8 | Rollback e concorrência no PostgreSQL real: toda falha remota desfaz a contestação, duas contestações simultâneas dão um sucesso e um 409, queda ao encerrar não deixa a análise pela metade |

Sem Docker em execução, os testes de integração são **ignorados** (não falham), então o `./gradlew test` fica verde, mas esses testes não provam nada; deixe o Docker ligado para executá-los. Os testes do frontend (funções puras de `frontend/src/lib/`) rodam com `node --test frontend/src/lib/api.test.js frontend/src/lib/notificacao.test.js`.

Os scripts de fumaça verificam o sistema em execução (todos terminam com a linha indicada):

| Script | O que verifica | Linha final | Opções |
|--------|----------------|-------------|--------|
| `scripts/smoke-phase1.sh` | Saúde dos contêineres, portas publicadas, registro no Eureka, login, rotas do SPA, 401/403 e proteção contra cabeçalhos forjados | `SMOKE PHASE 1: ALL CHECKS PASSED` | - |
| `scripts/smoke-phase2.sh` | Registro de notificação, lista e filtros do administrador, visão e isolamento do proprietário | `SMOKE PHASE 2: ALL CHECKS PASSED` | `--resilience` (para o `usuario-service`, confirma 503 e recuperação) |
| `scripts/smoke-phase3.sh` | Fluxo completo de contestação: envio, prazo, uma por notificação, aceite, rejeição e isolamento | `SMOKE PHASE 3: ALL CHECKS PASSED` | `--fresh` (asserções estritas do seed, só valem em volume intocado), `--resilience` (para o `notificacao-service`) |
| `scripts/smoke-phase4.sh` | Documentação da API pelo gateway (somente leitura) | `SMOKE PHASE 4: ALL CHECKS PASSED` | - |
| `scripts/verify-fresh-seed.sh` | Que o seed funciona a partir de volumes vazios e que cada serviço lê só o próprio banco | `FRESH SEED: ALL CHECKS PASSED` | - |

Os scripts das fases 2 e 3 chamam a API por `http://localhost:3000/api` (a origem do navegador); o da fase 4 (e a checagem de `/internal/**` da fase 3) fala direto com o gateway e respeita `GATEWAY_PORT`; o da fase 1 chama quase tudo pela origem do navegador (`http://localhost:3000`) e usa `GATEWAY_PORT` só nas checagens do gateway e das portas. Exemplos:

```bash
bash scripts/smoke-phase1.sh
bash scripts/smoke-phase2.sh --resilience
bash scripts/smoke-phase3.sh --fresh --resilience
bash scripts/verify-fresh-seed.sh
```

O `verify-fresh-seed.sh` prova o seed num projeto Compose descartável (`multaja-fresh`, volumes vazios) sem apagar os seus volumes: ele para a stack atual (contêineres parados, volumes mantidos), sobe o projeto descartável, confere os dados, remove somente esse projeto e religa a stack original. Leva alguns minutos e usa a mesma porta do gateway.

### Verificação de entrega

Dois scripts conferem o repositório publicado no GitHub (`https://github.com/CarlosRPL/multaja`):

```bash
bash scripts/pre-push-check.sh                  # portão antes de publicar; termina com PRE-PUSH CHECK: ALL CHECKS PASSED
bash scripts/verify-fresh-clone.sh --rapido     # clone do GitHub: higiene, docker compose config e ./gradlew build -x test
bash scripts/verify-fresh-clone.sh              # modo completo, termina com FRESH CLONE: ALL CHECKS PASSED
bash scripts/verify-fresh-clone.sh [--rapido] [url]   # url opcional (padrão: o repositório acima)
```

- `scripts/pre-push-check.sh` só lê (sem rede): confere que a branch é `master` e a árvore está limpa, que não há segredo (chaves privadas, tokens, JWTs) na árvore nem no histórico, que nenhum PDF, DOCX, `.env` (exceto `.env.example`) ou chave está versionado, inclusive com nomes não ASCII, que `*.pdf`, `*.docx` e `.env` continuam ignorados, que os commits não têm trailers de coautoria, que só os arquivos ocultos da lista permitida estão versionados (e nenhum padrão proibido local, lido de um arquivo não versionado em `.git/info/`, aparece nos commits nem na árvore), que o Postman só usa tokens-modelo e que o `origin` é o repositório esperado. Qualquer linha `FAIL:` significa: não publique. Publicação posterior: `bash scripts/pre-push-check.sh && git push origin master` (somente `master`).
- `scripts/verify-fresh-clone.sh --rapido` clona o GitHub num diretório temporário e confere que o clone é igual à `master` local, que não traz PDF/DOCX/`.env`, que `gradlew` e os scripts são executáveis, que o `docker compose config` é válido e que `./gradlew build -x test` compila. Não toca em nenhum contêiner.
- O modo completo roda também `./gradlew build` com todos os testes (testes de integração incluídos, nenhum ignorado), **para a sua stack atual** (contêineres parados, volumes mantidos), sobe o clone como o projeto descartável `multaja-fresh-clone` com `up --build` e executa os scripts do próprio clone (`smoke-phase1`, `smoke-phase3 --fresh`, `smoke-phase4`, `run-postman`, `demo-resiliencia`). No fim remove somente esse projeto e religa a sua stack, mesmo em caso de falha, e confere que as contagens de linhas dos seus bancos não mudaram. Os volumes da sua stack nunca são apagados. Precisa de espaço em disco para uma segunda build das imagens e leva vários minutos; os logs ficam em `build/fresh-clone-*.log`.

## Demonstração de resiliência

Mostra o circuit breaker (Resilience4j) do `contestacao-service` protegendo a chamada Feign ao `notificacao-service`:

```bash
bash scripts/demo-resiliencia.sh
```

Para uma apresentação ao vivo, adicione `--pausar` (espera Enter antes de cada passo quando há um terminal):

```bash
bash scripts/demo-resiliencia.sh --pausar
```

O script narra os passos em português e termina com `DEMO RESILIENCIA: CONCLUIDA`:

| Passo | O que acontece |
|-------|----------------|
| 0 e 1 | Confere que a stack está pronta e registra uma notificação nova para o Apto 101 (João) |
| 2 | Estado do breaker antes da queda: `CLOSED` |
| 3 | Para o `notificacao-service` |
| 4 | João tenta contestar: a resposta é 503 com a mensagem "Serviço de notificações indisponível, tente novamente." e nada é gravado (falha fechada). A primeira resposta é imediata; as chamadas seguintes insistem para contar falhas |
| 5 | O breaker está `OPEN`: após 4 falhas (janela de 4 chamadas, limite de 50%), as demais chamadas são barradas sem tocar na rede |
| 6 | Religa o `notificacao-service` e espera ele ficar saudável |
| 7 | Repete a contestação até funcionar (o Eureka precisa registrar o serviço e o breaker espera 10 s aberto): recuperação com 201, em geral entre 2 e 7 tentativas com 2 s de intervalo |
| 8 | O administrador aceita a contestação (nova chamada ao `notificacao-service`, que fecha a janela de teste do breaker) |

O estado final impresso do breaker é `CLOSED` ou `HALF_OPEN`, conforme o tempo (o breaker passa por `HALF_OPEN` antes de fechar); o script o mostra, mas não o exige. O script **sempre religa o `notificacao-service`** ao terminar, mesmo se um passo falhar, e cria uma notificação e uma contestação por execução.

Equivalente manual, com a stack no ar:

```bash
docker compose stop notificacao-service
docker compose exec -T contestacao-service curl -s http://127.0.0.1:8083/actuator/circuitbreakers
docker compose start notificacao-service
```

Entre uma e outra, faça uma contestação pela interface como João: aparece "Serviço de notificações indisponível, tente novamente.". O endpoint `/actuator/circuitbreakers` só existe na porta interna dos serviços (o gateway responde 404 e nenhuma porta de serviço é publicada).

Variante da Fase 2, no registro de notificações (breaker `usuario` do `notificacao-service`):

```bash
docker compose stop usuario-service
docker compose exec -T notificacao-service curl -s http://127.0.0.1:8082/actuator/circuitbreakers
docker compose start usuario-service
```

Com o `usuario-service` parado, "Registrar notificação" mostra "Serviço de usuários indisponível, tente novamente." e nada é salvo. Os equivalentes automatizados, que também religam o serviço ao final:

```bash
bash scripts/smoke-phase2.sh --resilience
bash scripts/smoke-phase3.sh --resilience
```

## Reiniciar os dados de demonstração

Os seeds do Flyway rodam uma única vez por volume. Para voltar ao estado inicial (isso apaga os dados criados pelos scripts, pelo Postman e pelo uso manual):

```bash
docker compose down -v
docker compose up --build
```

Nunca edite migrations já aplicadas; crie uma nova versão.

## Limitações conhecidas

- **Prazo D+5 inclusivo, em America/Fortaleza.** "5 dias corridos após o registro" foi lido como: o dia D do registro (no fuso America/Fortaleza, nunca a data UTC) mais 5, com o último dia permitido sendo D+5. É uma interpretação **a confirmar com o professor**; trocar para outra leitura é uma alteração de uma linha em `DIAS` ou na comparação de `PrazoContestacao` (`microservices/notificacao-service/src/main/java/br/ufpi/multaja/notificacao/service/PrazoContestacao.java`). A mensagem de prazo vencido é "O prazo para contestar terminou em dd/MM/yyyy.".
- **Resposta perdida após aplicar.** Se o `notificacao-service` aplicar a contestação (`/internal/notificacoes/{id}/contestar`) mas a resposta ou o commit local do `contestacao-service` se perder, a notificação pode ficar Contestada sem uma contestação correspondente. Se o proprietário repetir o mesmo `POST /api/contestacoes` (pela API ou pelo Postman), a repetição é reconhecida como transição já aplicada e a contestação é gravada; mas, como a notificação já aparece como Contestada, a tela não oferece nova tentativa, e não existe rotina de reconciliação automática (transação distribuída ou saga ficam fora do escopo). Uma falha *antes* de aplicar não deixa nada pela metade: a contestação local é desfeita.
- **Segredos públicos.** O segredo JWT e as senhas dos bancos são valores públicos de demonstração (veja "Segredos de desenvolvimento").
- **Os scripts adicionam dados.** Os scripts de fumaça, o Postman e a demonstração de resiliência criam notificações e contestações no volume; use "Reiniciar os dados de demonstração" para limpar.
- **Datas do seed relativas ao primeiro start.** As notificações 1 a 4 saem do prazo alguns dias depois do primeiro `docker compose up` do volume.
- **Swagger só na porta do gateway.** Não existe em `:3000`; os Swagger UIs dos serviços só são alcançáveis dentro da rede do Compose.
- **newman com `--network host`.** O `bash scripts/run-postman.sh` funciona em Linux; em macOS/Windows use o app do Postman com os arquivos da pasta `postman/`.
- **Overlay de debug fora do gateway.** O `docker-compose.debug.yml` publica portas de serviços e bancos e contorna o gateway; não é para a demonstração nem para a avaliação.
- **Testes de integração sem Docker.** São ignorados, não executados, quando o Docker não está acessível.

## Mapa de requisitos

| Requisito | O que o sistema faz | Endpoint(s) | Backend | Tela | Testes |
|-----------|---------------------|-------------|---------|------|--------|
| RF-A01 | Login do administrador com e-mail e senha; JWT com papel ADMIN; credenciais inválidas retornam 401 | `POST /api/auth/login`, `GET /api/auth/me` | `microservices/usuario-service/src/main/java/br/ufpi/multaja/usuario/controller/AuthController.java`, `microservices/usuario-service/src/main/java/br/ufpi/multaja/usuario/service/AuthService.java`, `microservices/usuario-service/src/main/java/br/ufpi/multaja/usuario/service/JwtService.java`, `spring-cloud/gateway/src/main/java/br/ufpi/multaja/gateway/JwtAuthGlobalFilter.java` | `frontend/src/pages/Login.jsx` | `microservices/usuario-service/src/test/java/br/ufpi/multaja/usuario/service/AuthServiceTest.java`, `microservices/usuario-service/src/test/java/br/ufpi/multaja/usuario/UsuarioApiIT.java`, `spring-cloud/gateway/src/test/java/br/ufpi/multaja/gateway/JwtAuthGlobalFilterTest.java` |
| RF-A02 | Registra notificação (unidade, tipo de infração, descrição, data da ocorrência) com status Pendente, ligada ao proprietário da unidade | `GET /api/unidades`, `GET /api/tipos-infracao`, `POST /api/notificacoes` | `microservices/notificacao-service/src/main/java/br/ufpi/multaja/notificacao/controller/NotificacaoController.java`, `microservices/notificacao-service/src/main/java/br/ufpi/multaja/notificacao/service/NotificacaoService.java`, `microservices/notificacao-service/src/main/java/br/ufpi/multaja/notificacao/client/UsuarioGateway.java`, `microservices/usuario-service/src/main/java/br/ufpi/multaja/usuario/controller/UnidadeController.java` | `frontend/src/pages/NewNotification.jsx` | `microservices/notificacao-service/src/test/java/br/ufpi/multaja/notificacao/service/NotificacaoServiceTest.java`, `microservices/notificacao-service/src/test/java/br/ufpi/multaja/notificacao/controller/NotificacaoWebTest.java`, `microservices/notificacao-service/src/test/java/br/ufpi/multaja/notificacao/NotificacaoApiIT.java` |
| RF-A03 | Lista todas as notificações com filtro por unidade e por status, mostrando unidade, tipo, data, status e indicador de contestação em aberto | `GET /api/notificacoes` | `microservices/notificacao-service/src/main/java/br/ufpi/multaja/notificacao/controller/NotificacaoController.java`, `microservices/notificacao-service/src/main/java/br/ufpi/multaja/notificacao/repository/NotificacaoRepository.java` | `frontend/src/pages/AdminNotifications.jsx` | `microservices/notificacao-service/src/test/java/br/ufpi/multaja/notificacao/service/NotificacaoServiceTest.java`, `microservices/notificacao-service/src/test/java/br/ufpi/multaja/notificacao/NotificacaoApiIT.java` |
| RF-A04 | Abre uma notificação e vê todos os dados e a contestação associada (texto, data de envio, status) | `GET /api/notificacoes/{id}`, `GET /api/contestacoes/notificacao/{id}` | `microservices/notificacao-service/src/main/java/br/ufpi/multaja/notificacao/controller/NotificacaoController.java`, `microservices/contestacao-service/src/main/java/br/ufpi/multaja/contestacao/controller/ContestacaoController.java`, `microservices/contestacao-service/src/main/java/br/ufpi/multaja/contestacao/service/ContestacaoService.java` | `frontend/src/pages/AdminNotificationDetail.jsx` | `microservices/contestacao-service/src/test/java/br/ufpi/multaja/contestacao/controller/ContestacaoWebTest.java`, `microservices/notificacao-service/src/test/java/br/ufpi/multaja/notificacao/controller/NotificacaoWebTest.java` |
| RF-A05 | Aceita a contestação (justificativa opcional) ou a rejeita (justificativa obrigatória); a notificação passa a Encerrada; responder duas vezes retorna 409 | `POST /api/contestacoes/{id}/aceitar`, `POST /api/contestacoes/{id}/rejeitar` | `microservices/contestacao-service/src/main/java/br/ufpi/multaja/contestacao/controller/ContestacaoController.java`, `microservices/contestacao-service/src/main/java/br/ufpi/multaja/contestacao/service/ContestacaoService.java`, `microservices/notificacao-service/src/main/java/br/ufpi/multaja/notificacao/controller/InternalNotificacaoController.java` | `frontend/src/pages/AdminNotificationDetail.jsx` | `microservices/contestacao-service/src/test/java/br/ufpi/multaja/contestacao/service/ContestacaoServiceTest.java`, `microservices/contestacao-service/src/test/java/br/ufpi/multaja/contestacao/ContestacaoApiIT.java` |
| RF-P01 | Login do proprietário; o JWT carrega a identidade (`sub`) que o gateway repassa em `X-User-Id` e que restringe o acesso às próprias unidades | `POST /api/auth/login`, `GET /api/auth/me` | `microservices/usuario-service/src/main/java/br/ufpi/multaja/usuario/controller/AuthController.java`, `spring-cloud/gateway/src/main/java/br/ufpi/multaja/gateway/AccessRules.java`, `spring-cloud/gateway/src/main/java/br/ufpi/multaja/gateway/JwtAuthGlobalFilter.java`, `util/src/main/java/br/ufpi/multaja/util/UserContext.java` | `frontend/src/pages/Login.jsx` | `spring-cloud/gateway/src/test/java/br/ufpi/multaja/gateway/AccessRulesTest.java`, `microservices/usuario-service/src/test/java/br/ufpi/multaja/usuario/UsuarioApiIT.java` |
| RF-P02 | Lista as notificações das próprias unidades (unidade, tipo, data, descrição, status); a notificação de outro proprietário responde 404 | `GET /api/notificacoes/minhas`, `GET /api/notificacoes/{id}` | `microservices/notificacao-service/src/main/java/br/ufpi/multaja/notificacao/controller/NotificacaoController.java`, `microservices/notificacao-service/src/main/java/br/ufpi/multaja/notificacao/service/NotificacaoService.java` | `frontend/src/pages/OwnerHome.jsx`, `frontend/src/pages/OwnerNotificationDetail.jsx` | `microservices/notificacao-service/src/test/java/br/ufpi/multaja/notificacao/service/NotificacaoServiceTest.java`, `microservices/notificacao-service/src/test/java/br/ufpi/multaja/notificacao/NotificacaoApiIT.java` |
| RF-P03 | Contesta uma notificação Pendente dentro de 5 dias corridos do registro, com texto livre e no máximo uma contestação por notificação; a notificação passa a Contestada e a contestação a Aguardando análise | `POST /api/contestacoes` | `microservices/contestacao-service/src/main/java/br/ufpi/multaja/contestacao/service/ContestacaoService.java`, `microservices/contestacao-service/src/main/java/br/ufpi/multaja/contestacao/client/NotificacaoGateway.java`, `microservices/notificacao-service/src/main/java/br/ufpi/multaja/notificacao/service/PrazoContestacao.java` | `frontend/src/pages/OwnerNotificationDetail.jsx` | `microservices/notificacao-service/src/test/java/br/ufpi/multaja/notificacao/service/PrazoContestacaoTest.java`, `microservices/contestacao-service/src/test/java/br/ufpi/multaja/contestacao/service/ContestacaoServiceTest.java`, `microservices/contestacao-service/src/test/java/br/ufpi/multaja/contestacao/ContestacaoRollbackIT.java` |
| RF-P04 | Vê na notificação o status da contestação e, depois da análise, o resultado (Aceita ou Rejeitada) e a justificativa do administrador | `GET /api/contestacoes/notificacao/{id}` | `microservices/contestacao-service/src/main/java/br/ufpi/multaja/contestacao/controller/ContestacaoController.java`, `microservices/contestacao-service/src/main/java/br/ufpi/multaja/contestacao/service/ContestacaoService.java` | `frontend/src/pages/OwnerNotificationDetail.jsx`, `frontend/src/components/ContestacaoBlock.jsx` | `microservices/contestacao-service/src/test/java/br/ufpi/multaja/contestacao/controller/ContestacaoWebTest.java`, `microservices/contestacao-service/src/test/java/br/ufpi/multaja/contestacao/ContestacaoApiIT.java` |

## Desenvolvimento local

```bash
npm --prefix frontend run dev
```

O servidor Vite (http://localhost:5173) faz proxy de `/api` para `http://localhost:8080`; use `GATEWAY_URL=http://localhost:18080` para outro destino.

### Overlay de debug (opcional)

```bash
docker compose -f docker-compose.yml -f docker-compose.debug.yml up -d
```

Publica portas dos serviços (8081-8083) e bancos (5433-5435) apenas em `127.0.0.1`. **Atenção:** isso contorna o gateway (qualquer processo local pode forjar os cabeçalhos de identidade) e é somente para depuração local; não use na demonstração nem na avaliação.

## Segredos de desenvolvimento

O segredo JWT padrão (em `docker-compose.yml` e `.env.example`) e as senhas dos bancos são valores públicos de demonstração. Para qualquer implantação real, sobrescreva-os via `.env` (copie `.env.example`); o arquivo `.env` é ignorado pelo git.
