#!/usr/bin/env bash
# Verificações dos testes de sistema mobile (I092) que correm fora do emulador:
#   TSM-057 (parte estática): a variante de release só aceita HTTPS, o endereço por omissão é HTTPS e /api/v1/, e a
#            compilação recusa HTTP fora dos endereços locais e HTTP na release (a regra é posta à prova, não lida);
#   TSM-058: nenhum segredo real nos ficheiros do frontend mobile guardados no git, nos APK de debug e de release
#            nem no registo da app guardado durante a execução.
#
# Uso (na pasta frontend-mobile/, depois de compilar o APK de debug; o correr.sh chama-o no fim):
#   bash e2e/verificacoes-estaticas.sh [ficheiro-de-saída] [logcat-guardado]
# Escreve uma linha por verificação no ficheiro de saída (por omissão e2e/resultados/verificacoes-estaticas.txt), no
# formato «TSM-0xx;Passou|Falhou;observação», que o gerador do registo I098 (e2e/registo-csv.py) lê.
# O logcat guardado é o ficheiro que o correr.sh grava durante toda a execução (e2e/resultados/logcat-<data>.txt).
# Termina com código 1 se alguma verificação falhar.
# Na pipeline, APK_RELEASE_SHA256 (sha256 do APK de release já compilado) faz verificar esse APK sem o recompilar.
set -uo pipefail

MOBILE="$(cd "$(dirname "$0")/.." && pwd)"
RAIZ="$(cd "$MOBILE/.." && pwd)"
SAIDA="${1:-$MOBILE/e2e/resultados/verificacoes-estaticas.txt}"
LOGCAT="${2:-}"
APK_DEBUG="$MOBILE/app/build/outputs/apk/debug/app-debug.apk"
APK_RELEASE="$MOBILE/app/build/outputs/apk/release/app-release-unsigned.apk"
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/opt/jdk21}"
# Gradle offline nesta máquina (regra do projeto); na pipeline, GRADLE_COM_REDE=1 deixa-o usar a rede.
OPCOES_REDE_GRADLE=(--offline)
if [[ "${GRADLE_COM_REDE:-0}" == "1" ]]; then
  OPCOES_REDE_GRADLE=()
fi
mkdir -p "$(dirname "$SAIDA")"
: > "$SAIDA"
FALHAS=0

# Escreve o resultado de uma verificação no ficheiro e no ecrã.
#   $1 cenário (TSM-0xx); $2 Passou ou Falhou; $3 observação.
registar() {
  echo "$1;$2;$3" >> "$SAIDA"
  echo "$1 $2: $3"
  [[ "$2" == "Passou" ]] || FALHAS=$((FALHAS + 1))
}

# Corre uma tarefa do Gradle (offline, salvo GRADLE_COM_REDE=1) e devolve o código de saída.
gradle() {
  (cd "$MOBILE" && bash gradlew "${OPCOES_REDE_GRADLE[@]}" -q "$@" < /dev/null > /dev/null 2>&1)
}

# Corre uma tarefa do Gradle que tem de ser recusada; $1 é o texto da regra (build.gradle.kts) e o resto os
# argumentos. Devolve 0 só se o Gradle falhou com esse texto: outra falha qualquer (rede, compilação) não conta
# como recusa. A saída do Gradle não se mostra.
gradle_recusa() {
  local texto="$1"
  shift
  local saida
  if saida=$(cd "$MOBILE" && bash gradlew "${OPCOES_REDE_GRADLE[@]}" -q "$@" < /dev/null 2>&1); then
    return 1
  fi
  grep -qF "$texto" <<< "$saida"
}

# Padrões de segredos reais (TSM-058), um por linha:
PADROES_LISTA=(
  'AIza[0-9A-Za-z_-]{35}'                                         # chave Google/Firebase
  '-----BEGIN [A-Z ]*PRIVATE KEY-----'                            # chave privada PEM
  '"private_key" *:'                                              # conta de serviço do Firebase
  'xkeysib-[0-9a-f]{20,}'                                         # chave da Brevo
  'ghp_[0-9A-Za-z]{36}'                                           # token do GitHub
  'eyJhbGciOi[0-9A-Za-z_-]{20,}\.[0-9A-Za-z_-]{20,}'              # JWT assinado (token de sessão)
  '5b3ce3597851110001cf6248[0-9a-f]{32}'                          # chave do OpenRouteService (antiga)
  'eyJvcmciOi[0-9A-Za-z_=-]{20,}'                                 # chave do OpenRouteService (nova)
  '[Aa]pi_?[Kk]ey[^0-9A-Za-z_-]{1,4}[0-9A-Za-z_-]{43}([^0-9A-Za-z_-]|$)' # chave da HERE (43 caracteres)
  # Limite: a chave da HERE não tem prefixo próprio; só se reconhece junto de um nome «apiKey»/«api_key».
  # Uma chave de 43 caracteres solta, sem esse nome, não se distingue de outro texto e passa.
)
PADROES="$(IFS='|'; echo "${PADROES_LISTA[*]}")"

# Procura os padrões num APK (código e recursos), sem o instalar; $1 rótulo, $2 caminho do APK.
verificar_apk() {
  if [[ ! -f "$2" ]]; then
    registar TSM-058 Falhou "APK de $1 em falta ($2)."
    return
  fi
  # Lê até ao fim para distinguir ausência de correspondências de um erro da leitura do APK.
  unzip -p "$2" | grep -a -E "$PADROES" >/dev/null
  local estados=("${PIPESTATUS[@]}")
  if [[ "${estados[0]}" != "0" || "${estados[1]}" == "2" ]]; then
    registar TSM-058 Falhou "Não foi possível verificar o APK de $1."
  elif [[ "${estados[1]}" == "0" ]]; then
    registar TSM-058 Falhou "Possível segredo dentro do APK de $1."
  else
    registar TSM-058 Passou "Nenhum segredo no APK de $1."
  fi
}

# --- TSM-057: HTTPS --------------------------------------------------------------------------------------------
# 1. A configuração de rede da release não permite texto claro nem tem exceções por domínio.
CONFIG_RELEASE="$MOBILE/app/src/main/res/xml/network_security_config.xml"
if grep -q 'cleartextTrafficPermitted="false"' "$CONFIG_RELEASE" && ! grep -q '<domain-config' "$CONFIG_RELEASE"; then
  registar TSM-057 Passou "Release: network_security_config sem texto claro e sem exceções de domínio."
else
  registar TSM-057 Falhou "Release: network_security_config permite texto claro ($CONFIG_RELEASE)."
fi
# 2. O endereço por omissão (sem -PcampusApiUrl) é HTTPS e termina em /api/v1/.
if grep -Eq '"https://[^"]+/api/v1/"' "$MOBILE/app/build.gradle.kts"; then
  registar TSM-057 Passou "Endereço por omissão em HTTPS e /api/v1/."
else
  registar TSM-057 Falhou "build.gradle.kts: endereço por omissão sem HTTPS ou sem /api/v1/."
fi
# 3. A regra posta à prova: HTTP para um servidor público é recusado; HTTP para o emulador (10.0.2.2) é aceite.
if gradle_recusa "só pode usar HTTP com 10.0.2.2" help -PcampusApiUrl=http://exemplo.pt/api/v1/ \
  && gradle help -PcampusApiUrl=http://10.0.2.2:5100/api/v1/; then
  registar TSM-057 Passou "Compilação: HTTP recusado para um servidor público e aceite para 10.0.2.2."
else
  registar TSM-057 Falhou "Compilação: a regra do HTTP local não se comporta como previsto."
fi
# 4. A release recusa HTTP, mesmo local.
if gradle_recusa "A compilação release exige HTTPS." :app:verificarHttpsRelease \
  -PcampusApiUrl=http://10.0.2.2:5100/api/v1/; then
  registar TSM-057 Passou "Release: compilação com HTTP recusada."
else
  registar TSM-057 Falhou "Release: a compilação aceitou HTTP."
fi

# --- TSM-058: segredos -------------------------------------------------------------------------------------------
# 1. Ficheiros do frontend mobile no git, também os novos ainda por guardar (fora este script, que tem os padrões).
cd "$RAIZ"
# Regista só os caminhos: o texto que corresponde ao padrão pode ser uma credencial.
ACHADOS=$(git grep --untracked -I -l -E "$PADROES" -- frontend-mobile \
  ':!frontend-mobile/e2e/verificacoes-estaticas.sh')
ESTADO_PESQUISA=$?
if [[ "$ESTADO_PESQUISA" == "1" && -z "$ACHADOS" ]]; then
  registar TSM-058 Passou "Nenhum segredo nos ficheiros do frontend mobile guardados no git."
elif [[ -n "$ACHADOS" ]]; then
  registar TSM-058 Falhou "Possível segredo no código: $(printf '%s\n' "$ACHADOS" | paste -sd ' ' -)"
else
  registar TSM-058 Falhou "Não foi possível verificar os ficheiros do frontend mobile."
fi
# 2. Nenhum google-services.json (configuração do Firebase com chaves) guardado no git.
if [[ -z "$(git ls-files | grep 'google-services\.json$')" ]]; then
  registar TSM-058 Passou "Sem google-services.json no repositório."
else
  registar TSM-058 Falhou "google-services.json guardado no repositório."
fi
# 3. e 4. Os APK de debug (o que os testes instalaram) e de release (com o endereço por omissão). Localmente a release
#    compila-se aqui. Na pipeline compila-se antes do emulador, para não juntar uma compilação ao emulador ligado
#    (CI 47236117854), e o workflow passa o sha256 do APK em APK_RELEASE_SHA256: aqui não se recompila, só se
#    confirma que o APK verificado é esse mesmo. Um APK em falta ou diferente acrescenta uma falha (com sucesso, a
#    linha é só a do verificar_apk, para o registo I098 receber o número previsto de linhas).
verificar_apk debug "$APK_DEBUG"
if [[ -z "${APK_RELEASE_SHA256:-}" ]]; then
  gradle :app:assembleRelease || registar TSM-058 Falhou "Não foi possível compilar o APK de release."
elif [[ ! -f "$APK_RELEASE" || "$(sha256sum "$APK_RELEASE" | cut -d ' ' -f 1)" != "$APK_RELEASE_SHA256" ]]; then
  registar TSM-058 Falhou "APK de release em falta ou diferente do compilado antes do emulador."
fi
verificar_apk release "$APK_RELEASE"
# 5. O logcat de toda a execução, guardado em ficheiro pelo correr.sh: nenhum token de sessão nem chave escritos.
if [[ -z "$LOGCAT" || ! -s "$LOGCAT" ]]; then
  registar TSM-058 Falhou "Logcat da execução em falta (${LOGCAT:-sem ficheiro})."
else
  grep -a -E "$PADROES" "$LOGCAT" >/dev/null
  case $? in
    0) registar TSM-058 Falhou "Token ou chave no logcat da execução." ;;
    1) registar TSM-058 Passou "Nenhum token nem chave no logcat da execução ($(wc -l < "$LOGCAT") linhas)." ;;
    *) registar TSM-058 Falhou "Não foi possível ler o logcat da execução." ;;
  esac
fi

exit $(( FALHAS > 0 ? 1 : 0 ))
