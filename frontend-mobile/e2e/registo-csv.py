#!/usr/bin/env python3
"""Registo dos cenários dos testes de sistema mobile (I098) a partir de uma execução automática (I092).

Parte do modelo docs/frontend-mobile/testes-de-sistema/I098-registo-cenarios-v02.csv (as mesmas colunas e linhas,
separadas por «;») e preenche, para cada cenário, «Resultado observado», «Estado», «Data e hora», «Executor da
sessão», «Versão / commit», «Evidência» e «Desvio / defeito». O modelo nunca é alterado.

Entradas:
  - a saída do `am instrument -r` (formato com uma linha por campo), que diz o resultado de cada teste;
  - o ficheiro das verificações fora do emulador (e2e/verificacoes-estaticas.sh): «TSM-0xx;Passou|Falhou;texto»;
  - os desvios por cenário, em e2e/desvios.csv (fonte única; o README e os relatórios remetem para lá).

Cada teste tem o número do cenário no nome (`tsm025…` é o TSM-025). Um cenário com vários testes ou verificações
fica com o pior resultado: Falhou, depois Saltado, depois Passou. Estados finais:
  - «Passou»: todos os resultados previstos chegaram e passaram;
  - «Passou com desvio»: passou, mas o cenário só está coberto em parte (tipo «Em parte» em desvios.csv);
  - «Falhou» ou «Saltado»: o pior resultado;
  - «Não executado»: cenário sem teste nesta suite (tipo «Não executado» em desvios.csv), com o motivo;
  - «Por executar»: faltam resultados previstos (por exemplo, numa execução de uma só classe).

A execução só conta como completa se todas as execuções do `am instrument` chegaram ao resumo final e nenhum
cenário ficou «Por executar». Senão o resultado vai para registo-cenarios-parcial.csv, para não se confundir com o
de uma execução completa.

Uso (na pasta frontend-mobile/; o correr.sh chama-o no fim):
  python3 e2e/registo-csv.py <saída do am instrument> <verificações estáticas> "<dispositivo>" <n.º de execuções>
      [--completa]

Com --completa, escreve o registo na mesma, mas devolve erro se a execução não estiver completa.
"""
import csv
import re
import subprocess
import sys
from datetime import datetime
from pathlib import Path

MOBILE = Path(__file__).resolve().parent.parent
RAIZ = MOBILE.parent
MODELO = RAIZ / "docs/frontend-mobile/testes-de-sistema/I098-registo-cenarios-v02.csv"
DESVIOS = MOBILE / "e2e/desvios.csv"
TESTES = MOBILE / "app/src/androidTest/kotlin/pt/ipca/g15/campuscarpool/sistema"
RESULTADOS = MOBILE / "e2e/resultados"

# Gravidade de cada estado, para o pior resultado ganhar.
GRAVIDADE = {"Passou": 0, "Saltado": 1, "Falhou": 2}

# Códigos do `am instrument -r` no fim de cada teste: 0 passou; -1 erro; -2 falha; -3 e -4 ignorado.
ESTADO_DO_CODIGO = {"0": "Passou", "-1": "Falhou", "-2": "Falhou", "-3": "Saltado", "-4": "Saltado"}

# Número de verificações fora do emulador por cenário: tem de ser igual ao número de chamadas a `registar` de
# cada cenário em verificacoes-estaticas.sh (TSM-057: 4; TSM-058: git, Firebase, 2 APK e logcat).
ESTATICAS_PREVISTAS = {"TSM-057": 4, "TSM-058": 5}


def ler_desvios():
    """Devolve {cenário: (tipo, texto)} de e2e/desvios.csv; tipo é «Não executado», «Em parte» ou «Forma».

    O texto do desvio pode ter «;» sem aspas: o leitor de CSV parte-o em campos a mais (guardados na
    chave None), que se voltam a juntar aqui para o texto chegar inteiro ao registo.
    """
    with DESVIOS.open(encoding="utf-8", newline="") as entrada:
        linhas = list(csv.DictReader(entrada, delimiter=";"))
    desvios = {}
    for linha in linhas:
        texto = ";".join([linha["Desvio"], *linha.get(None, [])])
        desvios[linha["Cenário"]] = (linha["Tipo"], texto)
    return desvios


def ler_testes():
    """Devolve {(classe, método): cenário} dos testes de sistema, lidos das fontes (`@Test fun tsm025…`)."""
    testes = {}
    for ficheiro in sorted(TESTES.glob("*Test.kt")):
        texto = ficheiro.read_text(encoding="utf-8")
        classe = re.search(r"^class (\w+)", texto, re.MULTILINE).group(1)
        for metodo in re.findall(r"@Test\s+fun (tsm\d{3}\w*)", texto):
            testes[(classe, metodo)] = "TSM-" + metodo[3:6]
    return testes


def ler_instrumentacao(caminho):
    """Devolve os resultados Android {(classe, método): (estado, mensagem)} e quantas execuções chegaram ao fim."""
    resultados = {}
    terminadas = 0
    campos, chave = {}, None
    for linha in Path(caminho).read_text(encoding="utf-8", errors="replace").splitlines():
        if linha.startswith("INSTRUMENTATION_STATUS: "):
            chave, _, valor = linha[len("INSTRUMENTATION_STATUS: "):].partition("=")
            campos[chave] = valor
        elif linha.startswith("INSTRUMENTATION_STATUS_CODE: "):
            codigo = linha.split(": ", 1)[1].strip()
            classe = campos.get("class", "").rsplit(".", 1)[-1]
            teste = (classe, campos.get("test", ""))
            if codigo == "1":
                # Começou: se não aparecer o fim, a execução foi interrompida a meio deste teste.
                resultados[teste] = ("Falhou", "Execução interrompida durante o teste.")
            else:
                pilha = campos.get("stack", "").strip().splitlines()
                # O texto de uma asserção pode incluir dados de sessão. O CSV aponta para o log local.
                mensagem = pilha[0].partition(":")[0] if pilha else ""
                resultados[teste] = (ESTADO_DO_CODIGO.get(codigo, "Falhou"), mensagem)
            campos, chave = {}, None
        elif linha.startswith("INSTRUMENTATION_"):
            chave = None
        elif linha.startswith(("OK (", "Tests run: ")):
            terminadas += 1
        elif chave is not None:
            # Continuação de um campo com várias linhas (a pilha da falha, o texto).
            campos[chave] += "\n" + linha
    return resultados, terminadas


def ler_estaticas(caminho):
    """Lê as verificações fora do emulador: lista de (cenário, estado, observação)."""
    if not caminho or not Path(caminho).exists():
        return []
    linhas = Path(caminho).read_text(encoding="utf-8").splitlines()
    return [tuple(linha.split(";", 2)) for linha in linhas if linha.count(";") >= 2]


def versao_do_codigo():
    """Commit atual (curto), com «+alterações» se houver ficheiros por guardar."""
    def git(*argumentos):
        return subprocess.run(["git", *argumentos], cwd=RAIZ, capture_output=True, text=True).stdout.strip()
    commit = git("rev-parse", "--short", "HEAD")
    return commit + ("+alterações" if git("status", "--porcelain") else "")


def juntar(cenarios, cenario, estado, observacao):
    """Junta um resultado ao cenário, ficando com o pior estado e todas as observações."""
    atual = cenarios.setdefault(cenario, {"estado": "Passou", "observacoes": [], "recebidos": 0})
    if GRAVIDADE[estado] > GRAVIDADE[atual["estado"]]:
        atual["estado"] = estado
    atual["observacoes"].append(observacao)
    atual["recebidos"] += 1


def resultados_por_cenario(testes, resultados, estaticas):
    """Junta os testes Android e as verificações estáticas por cenário; devolve (cenários, previstos por cenário)."""
    previstos = dict(ESTATICAS_PREVISTAS)
    cenarios = {}
    for (classe, metodo), cenario in testes.items():
        previstos[cenario] = previstos.get(cenario, 0) + 1
        if (classe, metodo) in resultados:
            estado, mensagem = resultados[(classe, metodo)]
            texto = f"{classe}.{metodo}: {estado.lower()}" + (f" ({mensagem})" if mensagem else "")
            juntar(cenarios, cenario, estado, texto)
    for cenario, estado, observacao in estaticas:
        juntar(cenarios, cenario, estado if estado in GRAVIDADE else "Falhou", observacao)
    return cenarios, previstos


def estado_e_desvio(cenario, resultado, previstos, desvios):
    """Estado final e texto do desvio de um cenário com resultados (ver os estados na descrição do módulo)."""
    tipo, desvio = desvios.get(cenario, ("", ""))
    # Uma falha conta sempre, mesmo que faltem outros resultados do mesmo cenário.
    if resultado["estado"] == "Falhou":
        return "Falhou", (desvio + " Por analisar.").strip()
    if resultado["recebidos"] != previstos.get(cenario, 0):
        return "Por executar", (desvio + " Evidência incompleta nesta execução.").strip()
    if resultado["estado"] != "Passou":
        return resultado["estado"], (desvio + " Por analisar.").strip()
    if tipo == "Em parte":
        return "Passou com desvio", desvio
    return "Passou", desvio


def preencher_linhas(linhas, cenarios, previstos, desvios, evidencia):
    """Preenche as linhas do modelo (sem o cabeçalho) e devolve os cenários que ficaram «Por executar»."""
    obrigatorias = {"ID", "Resultado observado", "Estado", "Data e hora", "Executor da sessão",
                    "Versão / commit", "Evidência", "Desvio / defeito"}
    if not linhas:
        raise ValueError(f"Modelo CSV vazio: {MODELO}")
    coluna = {nome.strip(): i for i, nome in enumerate(linhas[0])}
    em_falta = obrigatorias - coluna.keys()
    if em_falta:
        raise ValueError(f"Modelo CSV incompatível: {MODELO}; colunas em falta: {', '.join(sorted(em_falta))}")
    if len(coluna) != len(linhas[0]) or coluna["ID"] != 0:
        raise ValueError(f"Cabeçalho CSV inválido: {MODELO}")
    ids = [linha[0] for linha in linhas[1:] if linha]
    if len(ids) != len(linhas) - 1 or len(ids) != len(set(ids)):
        raise ValueError(f"Linhas vazias ou IDs duplicados no modelo: {MODELO}")
    ausentes = (previstos.keys() | desvios.keys() | cenarios.keys()) - set(ids)
    if ausentes:
        raise ValueError(f"Cenários em falta no modelo: {', '.join(sorted(ausentes))}")
    if any(len(linha) != len(linhas[0]) for linha in linhas[1:]):
        raise ValueError(f"Número de colunas inválido numa linha do modelo: {MODELO}")
    por_executar = []
    for linha in linhas[1:]:
        cenario = linha[0]
        if cenario in cenarios:
            resultado = cenarios[cenario]
            estado, desvio = estado_e_desvio(cenario, resultado, previstos, desvios)
            linha[coluna["Resultado observado"]] = " | ".join(resultado["observacoes"])
            linha[coluna["Estado"]] = estado
            linha[coluna["Data e hora"]] = evidencia["data"]
            linha[coluna["Executor da sessão"]] = evidencia["executor"]
            linha[coluna["Versão / commit"]] = evidencia["versao"]
            ficheiros = []
            if cenario in evidencia["cenarios_android"]:
                ficheiros.append(evidencia["android"])
            if cenario in ESTATICAS_PREVISTAS and evidencia["estatica"]:
                ficheiros.append(evidencia["estatica"])
            linha[coluna["Evidência"]] = " | ".join(ficheiros)
            linha[coluna["Desvio / defeito"]] = desvio
        elif desvios.get(cenario, ("",))[0] == "Não executado":
            linha[coluna["Estado"]] = "Não executado"
            linha[coluna["Desvio / defeito"]] = desvios[cenario][1]
        else:
            # Cenário sem nenhum resultado e sem desvio que o justifique.
            linha[coluna["Estado"]] = "Por executar"
        if linha[coluna["Estado"]] == "Por executar":
            por_executar.append(cenario)
    return por_executar


def escrever(destino, linhas):
    """Escreve o registo em CSV (UTF-8 com BOM e «;», como o modelo)."""
    destino.parent.mkdir(parents=True, exist_ok=True)
    with destino.open("w", encoding="utf-8-sig", newline="") as saida:
        csv.writer(saida, delimiter=";", lineterminator="\n").writerows(linhas)


def contar_estados(linhas):
    """Texto com o número de cenários por estado, por exemplo «Passou: 50, Passou com desvio: 21»."""
    indice = [nome.strip() for nome in linhas[0]].index("Estado")
    contagem = {}
    for linha in linhas[1:]:
        contagem[linha[indice]] = contagem.get(linha[indice], 0) + 1
    return ", ".join(f"{estado}: {n}" for estado, n in sorted(contagem.items()))


def main():
    if len(sys.argv) < 5:
        sys.exit(__doc__)
    instrumentacao, estaticas, dispositivo = sys.argv[1], sys.argv[2], sys.argv[3]
    execucoes = int(sys.argv[4])

    desvios = ler_desvios()
    testes = ler_testes()
    resultados, terminadas = ler_instrumentacao(instrumentacao)
    cenarios, previstos = resultados_por_cenario(testes, resultados, ler_estaticas(estaticas))
    evidencia = {
        "data": datetime.fromtimestamp(Path(instrumentacao).stat().st_mtime).strftime("%d/%m/%Y %H:%M"),
        "executor": f"Automático: am instrument, {dispositivo}",
        "versao": versao_do_codigo(),
        "android": str(Path(instrumentacao).resolve().relative_to(RAIZ)),
        "estatica": str(Path(estaticas).resolve().relative_to(RAIZ)) if estaticas else "",
        "cenarios_android": set(testes.values()),
    }

    with MODELO.open(encoding="utf-8-sig", newline="") as entrada:
        linhas = list(csv.reader(entrada, delimiter=";"))
    por_executar = preencher_linhas(linhas, cenarios, previstos, desvios, evidencia)

    completa = terminadas == execucoes and not por_executar
    destino = RESULTADOS / ("registo-cenarios-automatico.csv" if completa else "registo-cenarios-parcial.csv")
    escrever(destino, linhas)

    tipo = "execução completa" if completa else "execução parcial"
    print(f"Registo I098 ({tipo}): {destino.relative_to(MOBILE)} — {contar_estados(linhas)}")
    if terminadas != execucoes:
        print(f"Execuções do am instrument terminadas: {terminadas} de {execucoes}.")
    if por_executar:
        print(f"Por executar: {', '.join(por_executar)}")
    return 1 if "--completa" in sys.argv[5:] and not completa else 0


if __name__ == "__main__":
    sys.exit(main())
