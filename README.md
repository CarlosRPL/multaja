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

- O JWT (HS256, claims `sub` e `role`) é emitido pelo `usuario-service` e validado **apenas no gateway**.
- O gateway remove qualquer `X-User-Id` / `X-User-Role` enviado pelo cliente e injeta os valores do token; os serviços confiam nesses cabeçalhos porque só o gateway os alcança.
- Tabela de papéis com negação por padrão (qualquer rota sem regra responde 403):

| Rota | Papel |
|------|-------|
| `POST /api/auth/login` | pública (sem token) |
| `GET /api/auth/me` | ADMIN, PROPRIETARIO |
| `/api/unidades/**`, `/api/tipos-infracao`, `POST /api/notificacoes`, `GET /api/notificacoes` | ADMIN |
| `GET /api/notificacoes/minhas` | PROPRIETARIO |
| `GET /api/notificacoes/{id}` | ADMIN, PROPRIETARIO |
| `POST /api/contestacoes` | PROPRIETARIO |
| `GET /api/contestacoes/notificacao/{id}` | ADMIN, PROPRIETARIO |
| `POST /api/contestacoes/{id}/aceitar` e `/rejeitar` | ADMIN |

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
