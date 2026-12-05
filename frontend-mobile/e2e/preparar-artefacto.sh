#!/usr/bin/env bash
# Prepara o artefacto público dos testes de sistema mobile na pipeline (I095), sem tokens nem chaves: o
# repositório é público e os registos da execução podem ter tokens de sessão (JWT), de confirmação de conta ou
# bilhetes do hub (no logcat, no registo do anfitrião, na pilha de uma falha).
#
# Uso (na pasta frontend-mobile/, depois do correr.sh, também quando ele falha):
#   bash e2e/preparar-artefacto.sh
# Lê e2e/resultados/ e escreve e2e/artefacto/, a única pasta que a pipeline publica:
#   1. o registo I098 (registo-cenarios-*.csv) e as verificações estáticas copiam-se como estão: só têm campos
#      escritos pelos scripts (cenário, estado, classe e método do teste, classe da exceção, caminhos);
#   2. os registos livres (saída do am instrument, logcat, anfitrião, emulador, diagnóstico de bloqueio) passam
#      por uma máscara: qualquer sequência de 32 ou mais letras, algarismos e «+/_=-» (o tamanho de um JWT, de um
#      token de confirmação, de um bilhete ou de uma chave), qualquer bocado de JWT (começa por «eyJ») e o valor
#      de token=, bilhete= e Bearer passam a [MASCARADO]. Um nome comprido de classe ou de método também fica
#      mascarado: é o preço da garantia (os nomes dos testes e o resultado de cada um ficam no registo do job);
#   3. verifica o resultado: se algum ficheiro ainda tiver uma dessas sequências (ou, nos do ponto 1, um padrão
#      de token), apaga-o, lista-o em e2e/artefacto/retirados.txt e termina com erro;
#   4. comprime o logcat (dezenas de MB; comprimido, cerca de 5 MB).
set -uo pipefail

MOBILE="$(cd "$(dirname "$0")/.." && pwd)"
ORIGEM="$MOBILE/e2e/resultados"
DESTINO="$MOBILE/e2e/artefacto"
MASCARA='[MASCARADO]'
# Sequência comprida que pode ser um segredo (ver o ponto 2 do cabeçalho).
SEQUENCIA_LONGA='[A-Za-z0-9+/_=-]{32,}'
# Padrões de tokens e chaves que nunca podem aparecer nos ficheiros copiados sem máscara (ponto 1).
TOKENS='eyJ[A-Za-z0-9_-]{8,}|[0-9A-Fa-f]{64}|AIza[0-9A-Za-z_-]{35}|BEGIN [A-Z ]*PRIVATE KEY|xkeysib-|ghp_[0-9A-Za-z]{36}|Bearer [^ []'

rm -rf "$DESTINO"
mkdir -p "$DESTINO"
if [[ ! -d "$ORIGEM" ]]; then
  echo "Sem resultados em $ORIGEM: artefacto vazio."
  exit 0
fi

# Aplica a máscara do ponto 2 a um ficheiro; $1 origem, $2 destino.
mascarar() {
  sed -E \
    -e 's/-----BEGIN [A-Z ]*PRIVATE KEY-----/[MASCARADO]/g' \
    -e 's/(token=|bilhete=|Bearer )[^&[:space:]"]+/\1[MASCARADO]/g' \
    -e 's/eyJ[A-Za-z0-9_-]{8,}/[MASCARADO]/g' \
    -e "s#$SEQUENCIA_LONGA#$MASCARA#g" \
    "$1" > "$2"
}

# 1. e 2. Copiar ou mascarar cada ficheiro (os escondidos, como uma execução a meio, ficam de fora).
for ficheiro in "$ORIGEM"/*; do
  [[ -f "$ficheiro" ]] || continue
  nome="$(basename "$ficheiro")"
  case "$nome" in
    registo-cenarios-*.csv | verificacoes-estaticas-*.txt) cp "$ficheiro" "$DESTINO/$nome" ;;
    *) mascarar "$ficheiro" "$DESTINO/$nome" ;;
  esac
done

# 3. Verificar: cada ficheiro com o critério que lhe corresponde.
RETIRADOS=0
for ficheiro in "$DESTINO"/*; do
  [[ -f "$ficheiro" ]] || continue
  nome="$(basename "$ficheiro")"
  case "$nome" in
    registo-cenarios-*.csv | verificacoes-estaticas-*.txt) padrao="$TOKENS" ;;
    *) padrao="$SEQUENCIA_LONGA|$TOKENS" ;;
  esac
  # grep: 1 sem correspondências (o esperado); 0 com correspondências ou 2 erro de leitura retiram o ficheiro.
  grep -a -q -E "$padrao" "$ficheiro"
  if [[ $? -ne 1 ]]; then
    rm -f "$ficheiro"
    echo "$nome: possível token ou erro de leitura; retirado do artefacto." >> "$DESTINO/retirados.txt"
    RETIRADOS=$((RETIRADOS + 1))
  fi
done

# 4. Comprimir o logcat.
gzip -9 -f "$DESTINO"/logcat-*.txt 2>/dev/null || true

if (( RETIRADOS > 0 )); then
  echo "Artefacto: $RETIRADOS ficheiro(s) retirado(s) por possível token (ver $DESTINO/retirados.txt)." >&2
  exit 1
fi
echo "Artefacto sem tokens em $DESTINO ($(find "$DESTINO" -type f | wc -l) ficheiros)."
