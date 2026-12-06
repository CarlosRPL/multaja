# MultaJá

Sistema web de gestão de notificações de infração condominial (projeto final de Engenharia de Software, UFPI). O **Administrador** (síndico/gestor) registra notificações contra unidades e analisa contestações; o **Proprietário** vê as notificações das suas unidades, contesta dentro do prazo e acompanha o resultado. A arquitetura segue o modelo visto em aula: microsserviços Spring Boot 3 (um banco PostgreSQL por serviço), API Gateway, Eureka, Docker Compose e frontend React servido por nginx.

## Pré-requisitos

- Docker Engine + Docker Compose v2.
- Pelo menos 6 GB livres no disco do Docker (`bash scripts/docker-preflight.sh` verifica).
- JDK 17 e Node >= 22.22 apenas para desenvolvimento local (fora do Docker).

## Como rodar

```bash
docker compose up --build
```

Abra http://localhost:3000 e entre com uma das contas abaixo. O primeiro build leva alguns minutos; o sistema está pronto quando todos os 9 contêineres estão `healthy` (`docker compose ps`).

| O quê | URL |
|-------|-----|
| Aplicação web (React + nginx) | http://localhost:3000 |
| API Gateway | http://localhost:8080 (porta configurável, veja abaixo) |
| Painel do Eureka | http://127.0.0.1:8761 |

Somente essas portas são publicadas; serviços e bancos só são alcançáveis pela rede interna do Compose.

### Porta 8080 ocupada

A porta do gateway no host é configurável. Se a 8080 já estiver em uso, crie um `.env` (copie `.env.example`) com `GATEWAY_PORT=18080` e rode `docker compose up --build` normalmente. A aplicação web em `:3000` não é afetada, pois o nginx fala com o gateway pela rede do Compose.

## Contas de demonstração (seed)

| E-mail | Senha | Perfil | Unidades |
|--------|-------|--------|----------|
| admin@multaja.com | admin123 | Administrador | todas |
| joao@multaja.com | 123456 | Proprietário | Apto 101, Apto 102 |
| maria@multaja.com | 123456 | Proprietário | Apto 201, Apto 202 |
| carlos@multaja.com | 123456 | Proprietário | Apto 301, Apto 302 |

As credenciais não aparecem na tela de login.

## Notificações (Fase 2)

**Administrador** (`admin@multaja.com`):

- Em **Nova notificação** registra uma infração escolhendo a unidade, o tipo de infração, a descrição e a data da ocorrência. O proprietário é descoberto automaticamente pela unidade (consulta ao `usuario-service`); a notificação nasce como **Pendente**.
- Na lista de notificações (`/admin`) filtra por **unidade** e por **status**; os filtros ficam na URL e podem ser combinados.

**Proprietário** (por exemplo `joao@multaja.com`):

- Em **Minhas notificações** vê apenas as notificações das próprias unidades. O servidor garante o isolamento: a notificação de outro proprietário responde 404, igual a um id inexistente.

Notificações do seed (todas **Pendente**):

| Id | Unidade | Proprietário | Tipo de infração |
|----|---------|--------------|------------------|
| 1 | Apto 101 | João | Barulho excessivo |
| 2 | Apto 102 | João | Animais em área comum |
| 3 | Apto 201 | Maria | Descarte irregular de lixo |
| 4 | Apto 301 | Carlos | Estacionamento irregular |
| 5 | Apto 202 | Maria | Obras fora do horário |

As datas do seed são relativas ao **primeiro `docker compose up`** do volume: a notificação 5 (Apto 202) foi registrada 8 dias antes dele (exemplo de prazo expirado) e as demais há 1 a 3 dias. Para voltar a esse estado, rode `docker compose down -v` e suba de novo (veja "Reiniciar os dados de demonstração").

### Demonstração de resiliência

Com o sistema no ar, entre como administrador e abra **Nova notificação**:

1. `docker compose stop usuario-service`
2. No formulário, clique em "Registrar notificação": aparece o alerta "Serviço de usuários indisponível, tente novamente." e nada é salvo (a lista não ganha linha nova).
3. `docker compose start usuario-service`, aguarde cerca de 30 s e registre de novo: dá certo.

O equivalente automatizado, que sempre religa o `usuario-service` ao terminar (mesmo se falhar):

```bash
bash scripts/smoke-phase2.sh --resilience
```

## Reiniciar os dados de demonstração

Os seeds do Flyway rodam uma única vez por volume. Para voltar ao estado inicial:

```bash
docker compose down -v
docker compose up --build
```

Nunca edite migrations já aplicadas; crie uma nova versão.

## Teste de fumaça

Com o sistema no ar:

```bash
bash scripts/smoke-phase1.sh
```

Verifica automaticamente os critérios de sucesso da Fase 1 (saúde dos contêineres, portas publicadas, registro no Eureka, login, rotas do SPA, 401/403 e proteção contra cabeçalhos forjados) e termina com `SMOKE PHASE 1: ALL CHECKS PASSED`. Se usar outra porta para o gateway, exporte `GATEWAY_PORT` também para o script.

```bash
bash scripts/smoke-phase2.sh
```

Verifica os critérios de sucesso da Fase 2 pela origem web (`http://localhost:3000/api`): registro de notificação, lista e filtros do administrador, visão do proprietário e isolamento entre proprietários (404, 403 e cabeçalhos forjados). Cria novas notificações a cada execução e pode ser repetido. Termina com `SMOKE PHASE 2: ALL CHECKS PASSED`. Com `--resilience` também para o `usuario-service`, confirma o 503 sem nada gravado e a recuperação após religá-lo.

## Desenvolvimento local

```bash
npm --prefix frontend run dev
```

O servidor Vite (http://localhost:5173) faz proxy de `/api` para `http://localhost:8080`; use `GATEWAY_URL=http://localhost:18080` para outro destino.

### Overlay de debug (opcional)

```bash
docker compose -f docker-compose.yml -f docker-compose.debug.yml up -d
```

Publica portas dos serviços (8081-8083) e bancos (5433-5435) apenas em `127.0.0.1`. **Atenção:** isso contorna o gateway e é somente para depuração local; não use na demonstração.

## Segredos de desenvolvimento

O segredo JWT padrão e as senhas dos bancos são valores públicos de demonstração. Para qualquer implantação real, sobrescreva-os via `.env` (copie `.env.example`); o arquivo `.env` é ignorado pelo git.
