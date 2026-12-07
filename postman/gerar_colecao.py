#!/usr/bin/env python3
"""Gerador deterministico da colecao Postman do MultaJa (QUAL-04).

Declara cada requisicao como dado e escreve dois arquivos (Postman v2.1):
  MultaJa.postman_collection.json   a colecao (pastas na ordem de execucao)
  MultaJa.postman_environment.json  o ambiente "MultaJa local" (baseUrl)

Uso:
  python3 postman/gerar_colecao.py              grava os dois JSON ao lado do script
  python3 postman/gerar_colecao.py --out DIR    grava em DIR (criado se nao existir)
  python3 postman/gerar_colecao.py --check      valida os arquivos versionados (exit 1 se houver violacao)

Somente biblioteca padrao. A saida nao tem ids, datas nem valores aleatorios: o mesmo
gerador produz sempre os mesmos bytes. Tokens nunca entram nos arquivos: os logins os
gravam em variaveis de colecao em tempo de execucao ({{adminToken}} etc.).
"""
import argparse
import json
import os
import re
import sys

SCHEMA = "https://schema.getpostman.com/json/collection/v2.1.0/collection.json"
COLLECTION_FILE = "MultaJa.postman_collection.json"
ENVIRONMENT_FILE = "MultaJa.postman_environment.json"

NOAUTH = "noauth"
INVALID = "token-invalido"
TOKENS = {"admin": "adminToken", "joao": "joaoToken", "maria": "mariaToken"}
BEARER_PLACEHOLDERS = {"{{%s}}" % v for v in TOKENS.values()} | {INVALID}

VARIABLES = ["adminToken", "joaoToken", "mariaToken", "notifN1", "notifN2", "notifN3",
             "disputeN1", "disputeN2", "disputeN3", "ontem"]

FOLDERS = ["Auth", "Admin", "Proprietário", "Admin - análise", "Proprietário - resultado",
           "Erros esperados", "Documentação"]

REQUIRED_ROUTES = [
    ("POST", "/api/auth/login"), ("GET", "/api/auth/me"), ("GET", "/api/unidades"),
    ("GET", "/api/tipos-infracao"), ("POST", "/api/notificacoes"), ("GET", "/api/notificacoes"),
    ("GET", "/api/notificacoes/minhas"), ("GET", "/api/notificacoes/{id}"),
    ("POST", "/api/contestacoes"), ("GET", "/api/contestacoes/notificacao/{id}"),
    ("POST", "/api/contestacoes/{id}/aceitar"), ("POST", "/api/contestacoes/{id}/rejeitar"),
    ("GET", "/v3/api-docs/usuario"), ("GET", "/v3/api-docs/notificacao"),
    ("GET", "/v3/api-docs/contestacao"),
]
REQUIRED_STATUSES = {200, 201, 400, 401, 403, 404, 409, 422}
MIN_REQUESTS = 50

JWT_SHAPE = re.compile(r"eyJ[A-Za-z0-9_-]{10,}\.")

DESCRICAO = (
    "Colecao do MultaJa para replay de todas as rotas pelo gateway (http://localhost:8080).\n\n"
    "Execute de cima para baixo: as pastas seguem o fluxo Admin -> Proprietario -> Admin e "
    "encadeiam ids por variaveis de colecao.\n"
    "Cada execucao cria as proprias notificacoes e contestacoes (cerca de 4 notificacoes e 3 "
    "contestacoes, todas encerradas ao final).\n"
    "Os tokens sao capturados em tempo de execucao pelos logins da pasta Auth; nunca exporte a "
    "colecao depois de uma execucao com valores atuais salvos.\n"
    "Pela linha de comando: bash scripts/run-postman.sh (newman em Docker)."
)


# ---------------------------------------------------------------- construtores

def js_str(text):
    assert "'" not in text and "\\" not in text, text
    return text


def chk(desc, cond):
    """Teste extra: `j` e o JSON da resposta; `cond` e uma expressao JS booleana."""
    return ("pm.test('%s', function () { const j = pm.response.json(); "
            "pm.expect(%s).to.be.true; });" % (js_str(desc), cond))


def var(k):
    return "Number(pm.collectionVariables.get('%s'))" % k


def req(name, method, path, auth, status, body=None, query=None, tests=(), captures=()):
    return {"name": name, "method": method, "path": path, "auth": auth, "status": status,
            "body": body, "query": query or [], "tests": list(tests), "captures": list(captures)}


def auth_obj(auth):
    if auth == NOAUTH:
        return {"type": "noauth"}
    value = INVALID if auth == INVALID else "{{%s}}" % TOKENS[auth]
    return {"type": "bearer", "bearer": [{"key": "token", "value": value, "type": "string"}]}


def item(r):
    label = js_str("%s %s" % (r["status"] if isinstance(r["status"], int)
                              else "/".join(str(s) for s in r["status"]), r["name"]))
    if isinstance(r["status"], int):
        first = "pm.test('%s', function () { pm.response.to.have.status(%d); });" % (label, r["status"])
    else:
        first = ("pm.test('%s', function () { pm.expect(pm.response.code).to.be.oneOf([%s]); });"
                 % (label, ", ".join(str(s) for s in r["status"])))
    exec_lines = [first] + r["tests"]
    for variavel, campo in r["captures"]:
        exec_lines.append("pm.collectionVariables.set('%s', pm.response.json().%s);" % (variavel, campo))
    raw = "{{baseUrl}}/" + "/".join(r["path"])
    url = {"raw": raw, "host": ["{{baseUrl}}"], "path": list(r["path"])}
    if r["query"]:
        url["raw"] += "?" + "&".join("%s=%s" % (k, v) for k, v in r["query"])
        url["query"] = [{"key": k, "value": v} for k, v in r["query"]]
    request = {"method": r["method"], "header": [], "auth": auth_obj(r["auth"]), "url": url}
    if r["body"] is not None:
        request["header"].append({"key": "Content-Type", "value": "application/json"})
        request["body"] = {"mode": "raw", "raw": r["body"],
                           "options": {"raw": {"language": "json"}}}
    return {"name": r["name"], "event": [{"listen": "test", "script": {
        "type": "text/javascript", "exec": exec_lines}}], "request": request}


# ---------------------------------------------------------------- dados

A, J, M = "admin", "joao", "maria"
N1, N2, N3 = "{{notifN1}}", "{{notifN2}}", "{{notifN3}}"
D1, D2, D3 = "{{disputeN1}}", "{{disputeN2}}", "{{disputeN3}}"


def registro(descricao):
    return ('{"unidadeId": 1, "tipoInfracaoId": 1, "descricao": "%s", '
            '"dataOcorrencia": "{{ontem}}"}' % descricao)


def contestar(notif, texto="Não fui eu: estava viajando."):
    return '{"notificacaoId": %s, "texto": "%s"}' % (notif, texto)


def login(nome, email, senha, perfil, var_token):
    return req("Login %s" % nome, "POST", ["api", "auth", "login"], NOAUTH, 200,
               body='{"email": "%s", "senha": "%s"}' % (email, senha),
               tests=[chk("perfil %s" % perfil, "j.usuario.perfil === '%s'" % perfil),
                      chk("token presente", "typeof j.token === 'string' && j.token.length > 20")],
               captures=[(var_token, "token")])


def me(nome, quem, email):
    return req("Quem sou eu - %s" % nome, "GET", ["api", "auth", "me"], quem, 200,
               tests=[chk("email %s" % email, "j.email === '%s'" % email)])


def notif_get(nome, quem, notif, status, tests=()):
    return req(nome, "GET", ["api", "notificacoes", notif], quem, status, tests=tests)


def disputa_get(nome, quem, notif, status, tests=()):
    return req(nome, "GET", ["api", "contestacoes", "notificacao", notif], quem, status, tests=tests)


def msg(desc, expr):
    return chk(desc, expr)


def dados():
    auth = [
        login("administrador", "admin@multaja.com", "admin123", "ADMIN", "adminToken"),
        login("João", "joao@multaja.com", "123456", "PROPRIETARIO", "joaoToken"),
        login("Maria", "maria@multaja.com", "123456", "PROPRIETARIO", "mariaToken"),
        me("administrador", A, "admin@multaja.com"),
        me("João", J, "joao@multaja.com"),
        me("Maria", M, "maria@multaja.com"),
    ]
    admin = [
        req("Listar tipos de infração", "GET", ["api", "tipos-infracao"], A, 200,
            tests=[chk("lista não vazia", "Array.isArray(j) && j.length > 0")]),
        req("Listar unidades", "GET", ["api", "unidades"], A, 200,
            tests=[chk("Apto 101 pertence ao proprietário 2",
                       "j.some(u => u.codigo === 'Apto 101' && u.proprietarioId === 2)")]),
        req("Registrar notificação N1", "POST", ["api", "notificacoes"], A, 201,
            body=registro("Colecao Postman: barulho apos as 22h (N1)"),
            tests=[chk("PENDENTE do proprietário 2", "j.status === 'PENDENTE' && j.proprietarioId === 2")],
            captures=[("notifN1", "id")]),
        req("Registrar notificação N2", "POST", ["api", "notificacoes"], A, 201,
            body=registro("Colecao Postman: animal solto no corredor (N2)"),
            tests=[chk("PENDENTE", "j.status === 'PENDENTE'")],
            captures=[("notifN2", "id")]),
        req("Listar notificações", "GET", ["api", "notificacoes"], A, 200,
            tests=[chk("contém N1 e N2", "j.some(n => n.id === %s) && j.some(n => n.id === %s)"
                       % (var("notifN1"), var("notifN2")))]),
        req("Filtrar por unidade", "GET", ["api", "notificacoes"], A, 200, query=[("unidadeId", "1")],
            tests=[chk("todas da unidade 1 e contém N1",
                       "j.every(n => n.unidadeId === 1) && j.some(n => n.id === %s)" % var("notifN1"))]),
        req("Filtrar por status", "GET", ["api", "notificacoes"], A, 200, query=[("status", "PENDENTE")],
            tests=[chk("todas PENDENTE e contém N1",
                       "j.every(n => n.status === 'PENDENTE') && j.some(n => n.id === %s)" % var("notifN1"))]),
        notif_get("Detalhar notificação N1", A, N1, 200,
                  tests=[chk("PENDENTE, com prazo e contestável",
                             "j.status === 'PENDENTE' && !!j.prazoLimite && j.podeContestar === true")]),
    ]
    proprietario = [
        req("Minhas notificações (João)", "GET", ["api", "notificacoes", "minhas"], J, 200,
            tests=[chk("todas do proprietário 2 e contém N1",
                       "j.every(n => n.proprietarioId === 2) && j.some(n => n.id === %s)" % var("notifN1"))]),
        notif_get("Detalhar N1 (João)", J, N1, 200,
                  tests=[chk("pode contestar", "j.podeContestar === true")]),
        req("Contestar N1", "POST", ["api", "contestacoes"], J, 201, body=contestar(N1),
            tests=[chk("AGUARDANDO_ANALISE", "j.status === 'AGUARDANDO_ANALISE'")],
            captures=[("disputeN1", "id")]),
        disputa_get("Ver contestação de N1 (João)", J, N1, 200,
                    tests=[chk("AGUARDANDO_ANALISE", "j.status === 'AGUARDANDO_ANALISE'")]),
        notif_get("Detalhar N1 depois de contestar (João)", J, N1, 200,
                  tests=[chk("CONTESTADA e não contestável",
                             "j.status === 'CONTESTADA' && j.podeContestar === false")]),
        req("Contestar N2", "POST", ["api", "contestacoes"], J, 201, body=contestar(N2),
            captures=[("disputeN2", "id")]),
    ]
    analise = [
        notif_get("Detalhar N1 contestada (admin)", A, N1, 200,
                  tests=[chk("CONTESTADA com contestação em aberto",
                             "j.status === 'CONTESTADA' && j.contestacaoEmAberto === true")]),
        disputa_get("Ver contestação de N1 (admin)", A, N1, 200,
                    tests=[chk("texto preenchido", "typeof j.texto === 'string' && j.texto.length > 0")]),
        req("Rejeitar contestação de N1", "POST", ["api", "contestacoes", D1, "rejeitar"], A, 200,
            body='{"justificativa": "Câmeras confirmam a infração."}',
            tests=[chk("REJEITADA com a justificativa",
                       "j.status === 'REJEITADA' && j.justificativa === 'Câmeras confirmam a infração.'")]),
        req("Aceitar contestação de N2", "POST", ["api", "contestacoes", D2, "aceitar"], A, 200,
            tests=[chk("ACEITA sem justificativa", "j.status === 'ACEITA' && j.justificativa === null")]),
        notif_get("Detalhar N1 depois da análise (admin)", A, N1, 200,
                  tests=[chk("ENCERRADA", "j.status === 'ENCERRADA'")]),
    ]
    resultado = [
        disputa_get("Resultado de N1 (João)", J, N1, 200,
                    tests=[chk("REJEITADA com a justificativa",
                               "j.status === 'REJEITADA' && j.justificativa === 'Câmeras confirmam a infração.'")]),
        disputa_get("Resultado de N2 (João)", J, N2, 200,
                    tests=[chk("ACEITA", "j.status === 'ACEITA'")]),
    ]
    erros = [
        req("Login com senha errada", "POST", ["api", "auth", "login"], NOAUTH, 401,
            body='{"email": "joao@multaja.com", "senha": "senha-errada"}'),
        req("Sem token", "GET", ["api", "notificacoes", N1], NOAUTH, 401,
            tests=[msg("mensagem de token ausente", "j.message === 'Token de autenticação ausente.'")]),
        req("Token inválido", "GET", ["api", "auth", "me"], INVALID, 401),
        req("Proprietário lista todas as notificações", "GET", ["api", "notificacoes"], J, 403),
        req("Proprietário registra notificação", "POST", ["api", "notificacoes"], J, 403,
            body=registro("Tentativa indevida")),
        req("Proprietário lista unidades", "GET", ["api", "unidades"], J, 403),
        req("Admin tenta contestar", "POST", ["api", "contestacoes"], A, 403, body=contestar(N1)),
        req("Proprietário tenta aceitar contestação", "POST", ["api", "contestacoes", D1, "aceitar"], J, 403),
        notif_get("Maria lê notificação de João", M, N1, 404),
        disputa_get("Maria lê contestação de João", M, N1, 404),
        req("Maria contesta notificação de João", "POST", ["api", "contestacoes"], M, 404, body=contestar(N1)),
        notif_get("Notificação inexistente", A, "999999", 404),
        req("João contesta N1 de novo", "POST", ["api", "contestacoes"], J, 409, body=contestar(N1)),
        req("Aceitar contestação já analisada", "POST", ["api", "contestacoes", D1, "aceitar"], A, 409),
        req("Rejeitar contestação já analisada", "POST", ["api", "contestacoes", D1, "rejeitar"], A, 409,
            body='{"justificativa": "Segunda tentativa"}',
            tests=[msg("mensagem de já analisada", "j.message === 'Esta contestação já foi analisada.'")]),
        req("Maria contesta fora do prazo", "POST", ["api", "contestacoes"], M, 422,
            body=contestar("5", "Fora do prazo"),
            tests=[msg("mensagem do prazo", r"/^O prazo para contestar terminou em \d{2}\/\d{2}\/\d{4}\.$/.test(j.message)")]),
        req("Preparar N3", "POST", ["api", "notificacoes"], A, 201,
            body=registro("Colecao Postman: lixo fora do horario (N3)"),
            captures=[("notifN3", "id")]),
        req("Contestar N3", "POST", ["api", "contestacoes"], J, 201, body=contestar(N3),
            captures=[("disputeN3", "id")]),
        req("Rejeitar com justificativa em branco", "POST", ["api", "contestacoes", D3, "rejeitar"], A, 400,
            body='{"justificativa": "   "}'),
        req("Rejeitar sem justificativa", "POST", ["api", "contestacoes", D3, "rejeitar"], A, 400, body="{}"),
        disputa_get("Contestação de N3 continua aguardando", A, N3, 200,
                    tests=[chk("AGUARDANDO_ANALISE", "j.status === 'AGUARDANDO_ANALISE'")]),
        req("Registrar notificação sem dados", "POST", ["api", "notificacoes"], A, 400, body="{}"),
        req("Rota interna não é exposta", "GET", ["internal", "unidades", "1"], A, [401, 403, 404]),
        req("Encerrar contestação de N3", "POST", ["api", "contestacoes", D3, "aceitar"], A, 200),
    ]
    docs = []
    for svc in ("usuario", "notificacao", "contestacao"):
        docs.append(req("Documentação OpenAPI - %s" % svc, "GET", ["v3", "api-docs", svc], NOAUTH, 200,
                        tests=[chk("servidor relativo", "j.servers[0].url === '/'"),
                               chk("sem caminhos /internal",
                                   "Object.keys(j.paths).every(p => !p.startsWith('/internal'))")]))
    return [("Auth", auth), ("Admin", admin), ("Proprietário", proprietario),
            ("Admin - análise", analise), ("Proprietário - resultado", resultado),
            ("Erros esperados", erros), ("Documentação", docs)]


# ---------------------------------------------------------------- documentos

def colecao():
    return {
        "info": {"name": "MultaJá", "description": DESCRICAO, "schema": SCHEMA},
        "auth": {"type": "noauth"},
        "event": [{"listen": "prerequest", "script": {"type": "text/javascript", "exec": [
            "pm.collectionVariables.set('ontem', "
            "new Date(Date.now() - 86400000).toISOString().slice(0, 10));"]}}],
        "variable": [{"key": "baseUrl", "value": "http://localhost:8080"}]
                    + [{"key": k, "value": ""} for k in VARIABLES],
        "item": [{"name": nome, "item": [item(r) for r in reqs]} for nome, reqs in dados()],
    }


def ambiente():
    return {
        "id": "multaja-local",
        "name": "MultaJá local",
        "values": [{"key": "baseUrl", "value": "http://localhost:8080", "type": "default", "enabled": True}],
        "_postman_variable_scope": "environment",
    }


def dump(doc):
    return json.dumps(doc, indent=2, ensure_ascii=False) + "\n"


def gerar(destino):
    os.makedirs(destino, exist_ok=True)
    for arquivo, doc in ((COLLECTION_FILE, colecao()), (ENVIRONMENT_FILE, ambiente())):
        with open(os.path.join(destino, arquivo), "w", encoding="utf-8") as f:
            f.write(dump(doc))


# ---------------------------------------------------------------- validacao

def requests_of(doc):
    for pasta in doc["item"]:
        for it in pasta.get("item", []):
            yield pasta["name"], it


def normaliza(path_segments):
    out = []
    for seg in path_segments:
        out.append("{id}" if (seg.startswith("{{") or seg.isdigit()) else seg)
    return "/" + "/".join(out)


def check(base):
    erros = []
    textos = {}
    for arquivo in (COLLECTION_FILE, ENVIRONMENT_FILE):
        with open(os.path.join(base, arquivo), encoding="utf-8") as f:
            textos[arquivo] = f.read()
        if JWT_SHAPE.search(textos[arquivo]):
            erros.append("%s: string em formato de JWT encontrada" % arquivo)
    doc = json.loads(textos[COLLECTION_FILE])
    if doc["info"].get("schema") != SCHEMA:
        erros.append("schema da colecao diferente de v2.1")
    nomes = [p["name"] for p in doc["item"]]
    if nomes != FOLDERS:
        erros.append("pastas fora do esperado: %s" % nomes)
    rotas, statuses, total = set(), set(), 0
    for pasta, it in requests_of(doc):
        total += 1
        rq, nome = it["request"], "%s / %s" % (pasta, it["name"])
        a = rq.get("auth")
        if not a:
            erros.append("%s: requisicao sem auth explicita" % nome)
        elif a["type"] == "bearer":
            valor = a["bearer"][0]["value"]
            if valor not in BEARER_PLACEHOLDERS:
                erros.append("%s: bearer com valor fora dos placeholders: %s" % (nome, valor))
        elif a["type"] != "noauth":
            erros.append("%s: tipo de auth inesperado: %s" % (nome, a["type"]))
        scripts = "\n".join("\n".join(e["script"]["exec"]) for e in it.get("event", []) if e["listen"] == "test")
        if "pm.response.to.have.status(" not in scripts and "pm.response.code" not in scripts:
            erros.append("%s: sem asserção de status" % nome)
        for m in re.finditer(r"have\.status\((\d+)\)", scripts):
            statuses.add(int(m.group(1)))
        for m in re.finditer(r"oneOf\(\[([\d, ]+)\]\)", scripts):
            statuses.update(int(x) for x in m.group(1).split(","))
        rotas.add((rq["method"], normaliza(rq["url"]["path"])))
    for r in REQUIRED_ROUTES:
        if r not in rotas:
            erros.append("rota sem requisicao: %s %s" % r)
    for s in sorted(REQUIRED_STATUSES - statuses):
        erros.append("status sem cobertura: %d" % s)
    if total < MIN_REQUESTS:
        erros.append("apenas %d requisicoes (minimo %d)" % (total, MIN_REQUESTS))
    return erros, total


def main():
    aqui = os.path.dirname(os.path.abspath(__file__))
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--out", metavar="DIR", help="grava os JSON em DIR")
    ap.add_argument("--check", action="store_true", help="valida os arquivos versionados")
    args = ap.parse_args()
    if args.check:
        erros, total = check(aqui)
        for e in erros:
            print("VIOLACAO: " + e)
        if erros:
            sys.exit(1)
        print("OK: %d requisicoes, rotas e status cobertos, auth explicita, sem tokens" % total)
        return
    destino = args.out or aqui
    gerar(destino)
    print("Gerado em %s" % destino)


if __name__ == "__main__":
    main()
