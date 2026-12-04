#!/usr/bin/env python3
"""Confirma que uma execução completa dos testes de sistema mobile correu e passou cada teste previsto (I095).

O resumo do `am instrument` («OK (n tests)») não chega para dar a execução como aprovada: aparece também com
testes saltados (códigos -3 e -4) e com uma seleção incompleta (um filtro que só encontrou parte dos testes, ou
nenhum). Por isso compara-se a lista de testes das fontes (`@Test fun tsm…` em app/src/androidTest/.../sistema,
lida pelo mesmo código do registo I098) com o resultado final de cada um na saída do `am instrument -r`.

Uso (na pasta frontend-mobile/; o correr.sh chama-o no fim de uma execução completa):
  python3 e2e/confirmar-testes.py <saída do am instrument> [classe excluída ...]

As classes excluídas não são exigidas (no Android 12 ou anterior, F006SemPermissaoTest: o TSM-054 não se aplica).
Devolve 0 só se cada teste previsto acabou com o código 0 (passou); senão, lista os que faltam ou não passaram.
"""
import importlib
import sys

# O leitor das fontes e da saída do am instrument é o do registo I098 (e2e/registo-csv.py, na mesma pasta). O nome
# tem um hífen, por isso importa-se pelo importlib; sem criar a cache __pycache__ na pasta.
sys.dont_write_bytecode = True
registo = importlib.import_module("registo-csv")


def testes_em_falta(previstos, resultados):
    """Devolve a lista «Classe.método: motivo» dos testes previstos que não correram ou não passaram.

    previstos: os pares (classe, método) que a execução tinha de correr;
    resultados: {(classe, método): (estado, mensagem)}, como devolve registo.ler_instrumentacao.
    """
    em_falta = []
    for classe, metodo in sorted(previstos):
        if (classe, metodo) not in resultados:
            em_falta.append(f"{classe}.{metodo}: não correu")
        elif resultados[(classe, metodo)][0] != "Passou":
            em_falta.append(f"{classe}.{metodo}: {resultados[(classe, metodo)][0].lower()}")
    return em_falta


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    saida, excluidas = sys.argv[1], set(sys.argv[2:])
    previstos = [teste for teste in registo.ler_testes() if teste[0] not in excluidas]
    resultados, _ = registo.ler_instrumentacao(saida)
    em_falta = testes_em_falta(previstos, resultados)
    if not previstos:
        # Nunca acontece com as fontes do projeto; protege contra um caminho errado (0 testes previstos).
        print("Nenhum teste previsto: as fontes dos testes de sistema não foram encontradas.", file=sys.stderr)
        return 1
    if em_falta:
        print(f"Testes previstos que não correram ou não passaram ({len(em_falta)} de {len(previstos)}):",
              file=sys.stderr)
        for linha in em_falta:
            print(f"  {linha}", file=sys.stderr)
        return 1
    print(f"Todos os {len(previstos)} testes previstos correram e passaram"
          + (f" (excluídos: {', '.join(sorted(excluidas))})." if excluidas else "."))
    return 0


if __name__ == "__main__":
    sys.exit(main())
