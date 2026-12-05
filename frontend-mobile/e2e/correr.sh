#!/usr/bin/env bash
# Testes de sistema do frontend mobile (I092): corre os testes de `app/src/androidTest/.../sistema`
# num emulador Android, contra a API real do anfitrião de teste (o mesmo dos testes de sistema web).
#
# Uso (na pasta frontend-mobile/):
#   bash e2e/correr.sh                                  # todos os testes de sistema
#   bash e2e/correr.sh -e class pt.ipca.g15.campuscarpool.sistema.F001SessaoTest   # só uma classe
#
# O que faz, por ordem:
#   1. arranca o emulador AVD (Pixel_9 por omissão) sem janela, se não houver nenhum ligado; repõe a
#      rede (sem modo de avião, só dados móveis, rede validada sem Internet) e o fuso de Lisboa, e
#      começa a guardar o logcat em e2e/resultados/logcat-<data>.txt; só na pipeline (CI=true),
#      esconde os avisos «não responde» (ANR) do Android (hide_error_dialogs);
#   2. arranca o anfitrião (frontend-web/e2e/anfitriao): API em localhost:5100, canal em 5199;
#   3. compila e instala a app e os testes com a API em http://10.0.2.2:5100/api/v1/ (o computador
#      visto do emulador), com o Gradle offline (na pipeline, GRADLE_COM_REDE=1);
#   4. corre os testes pelo `am instrument -r` e guarda a saída em e2e/resultados/; sem argumentos,
#      o TSM-054 corre à parte, com a autorização de notificações retirada antes de arrancar (só no
#      Android 13 ou mais recente: antes disso essa autorização não existe e o TSM-054 não se
#      aplica). Se nenhum teste começar nem acabar em LIMITE_SEM_PROGRESSO_S segundos, recolhe o
#      diagnóstico (atividades, CPU e fios da app) em e2e/resultados/bloqueio-<data>-*.txt e para;
#      de 5 em 5 s e no fim, se houver falhas de foco do Espresso novas, guarda uma captura da
#      janela com o foco (uma por verificação, não por falha) em e2e/resultados/foco-<data>.txt;
#      no ecrã, cada teste falhado leva uma linha «  causa: …» em formato controlado (só a classe
#      da exceção e os ficheiro:linha do código do projeto, nunca a mensagem); escreve a memória da
#      máquina (free -m, os processos que mais ocupam e os eventos de falta de memória que se
#      consigam ler) antes do emulador, antes dos testes, de 5 em 5 min durante eles, num bloqueio
#      e à volta das verificações estáticas; na pipeline, termina os daemons do Gradle e do Kotlin
#      depois de instalar; no fim, procura no logcat avisos «não responde» (ANR) da própria app e,
#      se houver (ou se não conseguir ler o logcat), a execução falha (na pipeline, com os diálogos
#      escondidos, o Android já termina a app num ANR: aí a verificação é redundância);
#   5. sem argumentos, confirma que cada teste previsto para esta versão do Android correu e passou
#      (confirmar-testes.py) e, no Android 13 ou mais recente, corre as verificações fora do
#      emulador (verificacoes-estaticas.sh) e gera o registo I098 em CSV (registo-csv.py);
#   6. no fim, mesmo com erro ou interrupção: repõe a rede (também o Wi-Fi e o portal cativo), o fuso,
#      a autorização de notificações e, na pipeline, o hide_error_dialogs anterior,
#      para o logcat e o anfitrião (e o emulador, se foi este script que o arrancou).
#
# Uma execução com argumentos (só uma classe, por exemplo) é parcial: serve para trabalhar num teste,
# mas nunca conta como execução completa; sem nenhum teste executado, falha.
#
# Variáveis opcionais: AVD (nome do emulador), MANTER_EMULADOR=1 (não o parar no fim),
# LIMITE_SEM_PROGRESSO_S (por omissão 300; o teste mais longo, o TSM-063, leva 64 a 80 s),
# JAVA_HOME e ANDROID_HOME (por omissão, as desta máquina em ~/.local/opt e ~/Android/Sdk).
# Usadas pela pipeline (I095, frontend-mobile-ci.yml); sem elas o comportamento local não muda:
#   GPU_EMULADOR (por omissão swangle_indirect, o que arranca nesta máquina);
#   LIMITE_ARRANQUE_S (por omissão 180: prazo único, em segundos, para o emulador aparecer no adb e
#      o Android acabar de arrancar);
#   LIMITE_REDE_S (por omissão 120: prazo, em segundos, para o dispositivo chegar ao anfitrião);
#   GRADLE_COM_REDE=1 (o Gradle pode descarregar o que faltar; por omissão corre --offline);
#   API_ESPERADA (por exemplo 36: falha se o emulador tiver outra versão do Android).
set -euo pipefail

MOBILE="$(cd "$(dirname "$0")/.." && pwd)"
RAIZ="$(cd "$MOBILE/.." && pwd)"
RESULTADOS="$MOBILE/e2e/resultados"
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/opt/jdk21}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
ADB="$ANDROID_HOME/platform-tools/adb"
AVD="${AVD:-Pixel_9}"
API_DO_EMULADOR="http://10.0.2.2:5100/api/v1/"
PACOTE_APP="pt.ipca.g15.campuscarpool"
PACOTE_TESTES="$PACOTE_APP.test/androidx.test.runner.AndroidJUnitRunner"
LIMITE_SEM_PROGRESSO_S="${LIMITE_SEM_PROGRESSO_S:-300}"
GPU_EMULADOR="${GPU_EMULADOR:-swangle_indirect}"
LIMITE_ARRANQUE_S="${LIMITE_ARRANQUE_S:-180}"
# Opções de rede do Gradle: offline nesta máquina (regra do projeto); com rede só se pedido.
OPCOES_REDE_GRADLE=(--offline)
if [[ "${GRADLE_COM_REDE:-0}" == "1" ]]; then
  OPCOES_REDE_GRADLE=()
fi
DATA="$(date +%Y%m%d-%H%M%S)"
mkdir -p "$RESULTADOS"

PID_ANFITRIAO=""
PID_LOGCAT=""
PID_EMULADOR=""
ARRANCOU_EMULADOR=0
# Valor de hide_error_dialogs antes da execução (só na pipeline; vazio se não foi mudado).
AVISOS_ANTES=""
# Falhas de foco já registadas na execução do am instrument em curso.
FOCOS_REGISTADOS=0
# De quanto em quanto tempo, em segundos, se escreve a memória durante os testes.
INTERVALO_MEMORIA_S=300

# Escreve no ecrã (na pipeline, no registo do job) o estado da memória da máquina; $1 diz em que
# momento. Serve para confirmar ou afastar a falta de memória quando o runner é parado a meio (CI
# 47236117854). Cada parte só aparece se o comando ou o ficheiro existir e se puder ler:
#   - `free -m`: memória total, usada e livre, em MB;
#   - os 6 processos que mais memória ocupam (RSS, em MB), só com o nome do programa, sem os
#     argumentos (que podiam ter caminhos ou chaves);
#   - os contadores de falta de memória do cgroup deste script (`oom` e `oom_kill`, no
#     memory.events do cgroup v2);
#   - as últimas linhas do kernel (dmesg) sobre falta de memória; no runner, pelo `sudo -n`.
registar_memoria() {
  local cgroup eventos
  echo "Memória da máquina ($1):"
  if command -v free >/dev/null 2>&1; then
    free -m || true
  fi
  ps -eo rss=,comm= --sort=-rss 2>/dev/null | head -n 6 |
    awk '{ printf "  %6d MB  %s\n", $1 / 1024, $2 }' || true
  cgroup="$(cut -d: -f3 /proc/self/cgroup 2>/dev/null | head -n 1 || true)"
  eventos="/sys/fs/cgroup$cgroup/memory.events"
  if [[ -n "$cgroup" && -r "$eventos" ]]; then
    echo "  cgroup: $(grep -E '^oom(_kill)? ' "$eventos" | paste -sd ' ' -)"
  fi
  { dmesg 2>/dev/null || sudo -n dmesg 2>/dev/null || true; } |
    grep -iE "out of memory|oom-kill|killed process" | tail -n 5 | sed 's/^/  kernel: /' || true
}

# Procura no logcat guardado ($1) avisos «não responde» (ANR) da própria app. O Android escreve
# «ANR in <processo>»; conta só o processo da app (onde correm também os testes) e não os do
# sistema, como o com.android.systemui. Escreve quantos houve e a data e hora do primeiro (só
# esses dois campos do logcat). Devolve 1 se houver algum ou, com um aviso, se o logcat não
# existir, estiver vazio ou não se conseguir ler (não se pode dizer que não houve ANR).
verificar_anr_da_app() {
  local linhas estado=0
  if [[ ! -s "$1" ]]; then
    echo "AVISO: logcat em falta ou vazio; os ANR da app ficam por verificar." >&2
    return 1
  fi
  linhas="$(grep -aE "ANR in ${PACOTE_APP//./\\.}( |\(|$)" "$1")" || estado=$?
  # O grep devolve 1 quando não encontra nada; 2 ou mais quer dizer que não leu o ficheiro.
  if (( estado > 1 )); then
    echo "AVISO: não foi possível ler o logcat; os ANR da app ficam por verificar." >&2
    return 1
  fi
  if [[ -z "$linhas" ]]; then
    echo "Sem avisos «não responde» (ANR) da app no logcat."
    return 0
  fi
  echo "ANR da app no logcat: $(wc -l <<< "$linhas") (o primeiro em $(head -n 1 <<< "$linhas" |
    awk '{ print $1, $2 }'))." >&2
  return 1
}

# Repõe o que os testes mudam no emulador: rede (TSM-063), fuso (TSM-064) e a autorização de
# notificações (TSM-054). Cada comando tem limite de tempo, para nunca prender o script.
repor_dispositivo() {
  timeout 30 "$ADB" shell "cmd connectivity airplane-mode disable; svc data enable" \
    >/dev/null 2>&1 || true
  timeout 30 "$ADB" shell cmd alarm set-timezone Europe/Lisbon >/dev/null 2>&1 || true
  timeout 30 "$ADB" shell pm grant "$PACOTE_APP" android.permission.POST_NOTIFICATIONS \
    >/dev/null 2>&1 || true
}

# Repõe o hide_error_dialogs guardado no arranque (só se a pipeline o mudou). «null» quer dizer que
# não estava definido: apaga-se, para ficar como estava. Volta a ler o valor para confirmar; se não
# ficou como estava (ou o adb não respondeu), avisa e devolve 1.
repor_avisos_de_erro() {
  local depois
  if [[ -z "$AVISOS_ANTES" ]]; then
    return 0
  fi
  if [[ "$AVISOS_ANTES" == "null" ]]; then
    timeout 30 "$ADB" shell settings delete global hide_error_dialogs >/dev/null 2>&1 || true
  else
    timeout 30 "$ADB" shell settings put global hide_error_dialogs "$AVISOS_ANTES" \
      >/dev/null 2>&1 || true
  fi
  depois="$(timeout 10 "$ADB" shell settings get global hide_error_dialogs 2>/dev/null |
    tr -d '\r' || true)"
  if [[ "$depois" != "$AVISOS_ANTES" ]]; then
    echo "AVISO: o hide_error_dialogs não foi reposto (está «$depois», devia ser «$AVISOS_ANTES»)." >&2
    return 1
  fi
}

# No fim (com ou sem erro ou interrupção): para a app e os testes que ainda estejam a correr no
# emulador (para nenhum voltar a cortar a rede), repõe o emulador, para o logcat, o anfitrião e, se
# foi arrancado aqui, o emulador.
parar_tudo() {
  # Estado com que o script ia sair (0 = sucesso); guardado antes de qualquer outro comando.
  local estado=$?
  local avisos_repostos=1
  if timeout 10 "$ADB" get-state >/dev/null 2>&1; then
    timeout 30 "$ADB" shell am force-stop "$PACOTE_APP" >/dev/null 2>&1 || true
    repor_dispositivo
    repor_avisos_de_erro || avisos_repostos=0
    # Volta a ligar o Wi-Fi e a procura de portal cativo, desligados no arranque só para a suite.
    timeout 30 "$ADB" shell "svc wifi enable; settings delete global captive_portal_mode" \
      >/dev/null 2>&1 || true
  elif [[ -n "$AVISOS_ANTES" ]]; then
    echo "AVISO: o adb não responde; o hide_error_dialogs não foi reposto (era «$AVISOS_ANTES»)." >&2
    avisos_repostos=0
  fi
  if [[ -n "$PID_LOGCAT" ]]; then
    kill "$PID_LOGCAT" 2>/dev/null || true
  fi
  if [[ -n "$PID_ANFITRIAO" ]]; then
    # O `dotnet run` cria um processo filho; para-se o grupo inteiro (arrancado com setsid).
    kill -- "-$PID_ANFITRIAO" 2>/dev/null || true
  fi
  if [[ "$ARRANCOU_EMULADOR" == "1" && "${MANTER_EMULADOR:-}" != "1" ]]; then
    "$ADB" emu kill >/dev/null 2>&1 || true
  fi
  # Uma execução que ia acabar com sucesso falha se o emulador ficou com os avisos escondidos.
  if [[ "$avisos_repostos" == "0" && "$estado" == "0" ]]; then
    exit 1
  fi
}
trap parar_tudo EXIT
# Ctrl+C ou kill: sai pelo caminho normal, para o parar_tudo correr.
trap 'exit 130' INT TERM HUP

# 1. Emulador. Sem janela usa-se -gpu swangle_indirect: nesta máquina, com swiftshader_indirect o
#    emulador sem janela termina com falha de segmentação (a pipeline escolhe o seu em
#    GPU_EMULADOR). -dns-server 127.0.0.1: sem Internet; a API chega-se pelo IP 10.0.2.2, sem nomes.
registar_memoria "antes do emulador"
if ! "$ADB" devices | grep -q "emulator-"; then
  echo "A arrancar o emulador $AVD sem janela..."
  setsid nohup "$ANDROID_HOME/emulator/emulator" -avd "$AVD" -no-window -no-audio \
    -gpu "$GPU_EMULADOR" -no-snapshot -no-boot-anim -camera-back none -camera-front none \
    -dns-server 127.0.0.1 > "$RESULTADOS/emulador.log" 2>&1 < /dev/null &
  PID_EMULADOR=$!
  ARRANCOU_EMULADOR=1
fi
# Espera pelo arranque com um prazo único (LIMITE_ARRANQUE_S) para as duas fases: o emulador aparecer
# no adb e o Android acabar de arrancar (sys.boot_completed=1). Verifica de 2 em 2 s; cada leitura tem
# limite de tempo, e um emulador arrancado aqui que termine pelo caminho faz desistir logo.
PRAZO_ARRANQUE=$(( $(date +%s) + LIMITE_ARRANQUE_S ))
until [[ "$(timeout 10 "$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == "1" ]]; do
  if [[ -n "$PID_EMULADOR" ]] && ! kill -0 "$PID_EMULADOR" 2>/dev/null; then
    echo "O emulador terminou durante o arranque (ver $RESULTADOS/emulador.log)." >&2
    exit 1
  fi
  if (( $(date +%s) >= PRAZO_ARRANQUE )); then
    echo "O emulador não arrancou em $LIMITE_ARRANQUE_S s (ver $RESULTADOS/emulador.log)." >&2
    exit 1
  fi
  sleep 2
done
# Versão do Android do emulador (API): decide se o TSM-054 se aplica (só a partir da API 33).
SDK="$("$ADB" shell getprop ro.build.version.sdk | tr -d '\r')"
if [[ -n "${API_ESPERADA:-}" && "$SDK" != "$API_ESPERADA" ]]; then
  echo "O emulador tem a API $SDK, mas esta execução é para a API $API_ESPERADA." >&2
  exit 1
fi
# Uma execução anterior interrompida pode ter deixado a rede cortada ou outro fuso.
repor_dispositivo
# Só na pipeline (o GitHub Actions define CI=true): esconde os avisos «não responde» (ANR) do
# Android. No emulador lento do runner, os avisos do próprio sistema (SystemUI) apareceram antes do
# primeiro teste e a app ficou sem o foco da janela (CI 47008953063: TSM-075 e TSM-010). Guarda o
# valor anterior, que o parar_tudo repõe no fim, também com erro. Localmente nada muda. Se o adb
# não conseguir ler o valor, não se muda nada (não se saberia repor) e a execução continua.
if [[ "${CI:-}" == "true" ]]; then
  if AVISOS_LIDOS="$(timeout 10 "$ADB" shell settings get global hide_error_dialogs | tr -d '\r')" \
    && [[ -n "$AVISOS_LIDOS" ]]; then
    AVISOS_ANTES="$AVISOS_LIDOS"
    timeout 30 "$ADB" shell settings put global hide_error_dialogs 1 ||
      echo "AVISO: não foi possível esconder os avisos «não responde» (adb)." >&2
  else
    echo "AVISO: o adb não leu o hide_error_dialogs; os avisos «não responde» ficam como estão." >&2
  fi
fi
# O emulador não tem Internet: sem procurar portal cativo, o Android dá a rede como validada depois
# de cada ligação. Sem isto, depois de um modo de avião a rede nunca mais ficava validada e a app
# mostrava «Sem ligação» até ao fim da execução (TSM-063 e todos os testes seguintes).
"$ADB" shell settings put global captive_portal_mode 0
# Só os dados móveis: o Wi-Fi virtual do emulador perde o sinal sob carga (CTRL-EVENT-BEACON-LOSS)
# e desliga-se de vez em quando; um pedido feito na troca de rede falhava ou era repetido.
"$ADB" shell svc wifi disable
# Logcat de toda a execução num ficheiro (TSM-058 procura nele; o buffer do emulador roda). O
# buffer maior só reduz o risco de perder linhas enquanto o ficheiro arranca.
LOGCAT="$RESULTADOS/logcat-$DATA.txt"
"$ADB" logcat -G 16M >/dev/null 2>&1 || true
# Limpar o buffer antigo é só higiene: se o emulador recusar, a execução continua.
"$ADB" logcat -c || true
"$ADB" logcat -v threadtime > "$LOGCAT" 2>&1 < /dev/null &
PID_LOGCAT=$!

# 2. Anfitrião de teste. Recusa portas ocupadas: os testes correm sempre sobre o código atual.
if curl -s -o /dev/null "http://localhost:5199/estado" || curl -s -o /dev/null "http://localhost:5100"; then
  echo "Já há algo a responder em 5100 ou 5199; parar esse processo primeiro." >&2
  exit 1
fi
echo "A arrancar o anfitrião de teste..."
# Corre a partir de backend/, para o dotnet escolher o SDK do backend/global.json (fora dessa pasta
# podia escolher outro SDK instalado, como aconteceu na pipeline com o .NET 11). O `exec` mantém o
# PID: o dotnet fica a chefiar o grupo de processos que o parar_tudo termina.
(cd "$RAIZ/backend" && exec setsid dotnet run \
  --project "$RAIZ/frontend-web/e2e/anfitriao/AnfitriaoTestes.csproj") \
  > "$RESULTADOS/anfitriao.log" 2>&1 < /dev/null &
PID_ANFITRIAO=$!
for _ in $(seq 1 120); do
  curl -s -o /dev/null "http://localhost:5199/estado" && break
  if ! kill -0 "$PID_ANFITRIAO" 2>/dev/null; then
    echo "O anfitrião terminou antes de responder (ver $RESULTADOS/anfitriao.log)." >&2
    exit 1
  fi
  sleep 1
done
curl -s -o /dev/null "http://localhost:5199/estado" || {
  echo "O anfitrião não respondeu (ver $RESULTADOS/anfitriao.log)." >&2
  exit 1
}
# Com o Wi-Fi desligado, a rede móvel do emulador pode demorar a ligar numa máquina lenta (na
# pipeline, os testes corriam antes de haver rede e falhavam todos). Espera, com prazo
# (LIMITE_REDE_S), até o dispositivo conseguir abrir uma ligação ao canal do anfitrião.
PRAZO_REDE=$(( $(date +%s) + ${LIMITE_REDE_S:-120} ))
until timeout 15 "$ADB" shell "toybox nc -w 3 10.0.2.2 5199 </dev/null" >/dev/null 2>&1; do
  if (( $(date +%s) >= PRAZO_REDE )); then
    echo "O emulador não chegou ao anfitrião (10.0.2.2:5199) em ${LIMITE_REDE_S:-120} s." >&2
    exit 1
  fi
  sleep 2
done

# 3. App e testes apontados para o anfitrião. Sem -PcampusApiUrl a app falaria com o Azure.
cd "$MOBILE"
bash gradlew "${OPCOES_REDE_GRADLE[@]}" -q :app:installDebug :app:installDebugAndroidTest \
  -PcampusApiUrl="$API_DO_EMULADOR" < /dev/null
# Só na pipeline: termina o daemon do Gradle que a instalação voltou a arrancar e o do Kotlin, se
# houver (o --stop só para os do Gradle), para não ocuparem memória ao lado do emulador durante os
# testes (CI 47236117854). Localmente ficam, para a compilação seguinte ser mais rápida.
if [[ "${CI:-}" == "true" ]]; then
  bash gradlew --stop < /dev/null || true
  pkill -f '[K]otlinCompileDaemon' || true
fi
registar_memoria "antes dos testes"

# 4. Testes, pelo `am instrument -r` (uma linha por campo, com o resultado de cada teste), guardados
#    em SAIDA; no ecrã aparece uma linha por teste. Os argumentos passam ao `am instrument` (por
#    exemplo, -e class ...). O Gradle (connectedDebugAndroidTest) não se usa aqui porque precisa de
#    artefactos do Unified Test Platform que não estão na cache offline.
SEM_NOTIFICACOES="$PACOTE_APP.sistema.F006SemPermissaoTest"
SAIDA="$RESULTADOS/instrumentacao-$DATA.txt"
: > "$SAIDA"
EXECUCOES=0

# Recolhe o estado da app presa: atividades, CPU por fio e a pilha de cada fio (pelo jdb, porque a
# app de debug aceita um depurador). Tudo com limite de tempo.
recolher_bloqueio() {
  local base pid
  base="$RESULTADOS/bloqueio-$(date +%Y%m%d-%H%M%S)"
  registar_memoria "no bloqueio"
  timeout 30 "$ADB" shell am stack list > "$base-atividades.txt" 2>&1 || true
  pid="$(timeout 10 "$ADB" shell pidof "$PACOTE_APP" | tr -d '\r' || true)"
  if [[ -n "$pid" ]]; then
    timeout 30 "$ADB" shell top -b -n 1 -H -p "$pid" > "$base-cpu.txt" 2>&1 || true
    "$ADB" forward tcp:8700 "jdwp:$pid" >/dev/null 2>&1 || true
    printf 'suspend\nwhere all\nresume\nexit\n' |
      timeout 60 "$JAVA_HOME/bin/jdb" -attach localhost:8700 > "$base-fios.txt" 2>&1 || true
    "$ADB" forward --remove tcp:8700 >/dev/null 2>&1 || true
  fi
  echo "Diagnóstico do bloqueio em $base-*.txt." >&2
}

# Regista que janela do Android tem o foco agora (a app, um aviso do sistema, o teclado...), para
# perceber uma falha de foco do Espresso (RootViewWithoutFocusException). Guarda só as linhas do
# foco (mCurrentFocus e mFocusedApp) e o número de falhas de foco até agora ($1). Com limite de
# tempo; se o adb não responder, o ficheiro di-lo.
registar_foco() {
  local ficheiro linhas
  ficheiro="$RESULTADOS/foco-$(date +%Y%m%d-%H%M%S).txt"
  linhas="$(timeout 30 "$ADB" shell dumpsys window 2>/dev/null |
    grep -E "^ *(mCurrentFocus|mFocusedApp)=" || true)"
  if [[ -z "$linhas" ]]; then
    linhas="Sem resposta do adb: a janela com o foco não foi lida."
  fi
  printf 'Falhas de foco nesta execução: %s\n%s\n' "$1" "$linhas" > "$ficheiro"
  echo "Falha de foco ($1 nesta execução): ver $ficheiro." >&2
}

# Se a saída do am instrument ($1) tem falhas de foco novas desde a última captura, regista a
# janela com o foco (uma captura por verificação, com o número de falhas).
verificar_falhas_de_foco() {
  local falhas
  falhas="$(grep -c "^INSTRUMENTATION_STATUS: stack=.*RootViewWithoutFocusException" "$1" || true)"
  if (( falhas > FOCOS_REGISTADOS )); then
    registar_foco "$falhas"
    FOCOS_REGISTADOS=$falhas
  fi
}

# Corre o `am instrument` com os argumentos dados, junta a saída a SAIDA e mostra um resumo. Vigia
# a saída: o `am instrument -r` escreve ao começar e ao acabar cada teste; se ficar calado mais de
# LIMITE_SEM_PROGRESSO_S segundos, um teste está preso: recolhe o diagnóstico e para a execução
# (que fica sem «OK (n tests)», portanto com falha). No resumo, cada teste que falha leva por baixo
# a causa em formato controlado: «  causa: <classe da exceção> em <Ficheiro.kt:linha> ...» (a
# primeira linha da pilha que é do projeto e a primeira que é de um ficheiro *Test.kt). A mensagem
# da exceção nunca se escreve: pode trazer o corpo de uma resposta da API, com tokens ou emails
# (o repositório é público). Assim, a causa fica no registo do job mesmo que o artefacto se perca.
# De INTERVALO_MEMORIA_S em INTERVALO_MEMORIA_S segundos escreve também a memória da máquina.
correr_instrumentacao() {
  local parte pid_instrumentacao pid_resumo ultima_memoria
  EXECUCOES=$((EXECUCOES + 1))
  FOCOS_REGISTADOS=0
  parte="$RESULTADOS/.instrumentacao-em-curso.txt"
  : > "$parte"
  "$ADB" shell am instrument -w -r "$@" "$PACOTE_TESTES" > "$parte" 2>&1 < /dev/null &
  pid_instrumentacao=$!
  # A pilha (stack=) chega antes do código final do teste e ocupa várias linhas. O awk guarda dela
  # só três coisas de formato fixo: a classe da exceção (nome com pacote, como
  # java.lang.AssertionError; se não tiver essa forma, diz só isso), a primeira linha «at pt.ipca.g15.campuscarpool…(Ficheiro.kt:linha)» (o) e a
  # primeira dessas que é de um *Test.kt (f). Esquece tudo quando o teste acaba, para nunca passar
  # ao teste seguinte.
  tail -n +1 -f --pid="$pid_instrumentacao" "$parte" | awk '
    /^INSTRUMENTATION_/ { na_pilha = 0 }
    /^INSTRUMENTATION_STATUS: stack=/ {
      e = substr($0, index($0, "=") + 1); sub(/[: \r].*$/, "", e)
      if (e !~ /^([a-z][a-z0-9_]*\.)+[A-Z][A-Za-z0-9_$]*$/) e = "exceção sem nome de classe válido"
      na_pilha = 1; o = ""; f = ""; next
    }
    na_pilha && /^[ \t]+at pt\.ipca\.g15\.campuscarpool\./ && match($0, /\([A-Za-z0-9_]+\.kt:[0-9]+\)/) {
      l = substr($0, RSTART + 1, RLENGTH - 2)
      if (o == "") o = l
      if (f == "" && l ~ /Test\.kt:/) f = l
    }
    /^INSTRUMENTATION_STATUS: class=/ { n = split(substr($0, index($0, "=") + 1), p, "."); c = p[n] }
    /^INSTRUMENTATION_STATUS: test=/ { t = substr($0, index($0, "=") + 1) }
    /^INSTRUMENTATION_STATUS_CODE: / && $2 != "1" {
      r = ($2 == "0") ? "passou" : (($2 == "-3" || $2 == "-4") ? "saltado" : "FALHOU")
      print c "." t ": " r
      if (r == "FALHOU" && e != "") {
        x = "  causa: " e
        if (o != "") x = x " em " o
        if (f != "" && f != o) x = x " (no teste: " f ")"
        print x
      }
      e = ""; o = ""; f = ""; fflush()
    }
    /^OK \(|^Tests run|^FAILURES|shortMsg=/ { print; fflush() }' &
  pid_resumo=$!
  ultima_memoria=$SECONDS
  while kill -0 "$pid_instrumentacao" 2>/dev/null; do
    if (( SECONDS - ultima_memoria >= INTERVALO_MEMORIA_S )); then
      registar_memoria "durante os testes"
      ultima_memoria=$SECONDS
    fi
    # Falha de foco nova (a pilha do teste chega quando ele acaba): regista a janela com o foco
    # nesse momento, no máximo 5 s depois da falha.
    verificar_falhas_de_foco "$parte"
    if (( $(date +%s) - $(stat -c %Y "$parte") > LIMITE_SEM_PROGRESSO_S )); then
      echo "Sem progresso há mais de $LIMITE_SEM_PROGRESSO_S s: a recolher o diagnóstico e a parar." >&2
      recolher_bloqueio
      kill "$pid_instrumentacao" 2>/dev/null || true
      timeout 30 "$ADB" shell am force-stop "$PACOTE_APP" >/dev/null 2>&1 || true
      echo "BLOQUEIO: nenhum teste começou nem acabou em $LIMITE_SEM_PROGRESSO_S s." >> "$parte"
      break
    fi
    sleep 5
  done
  wait "$pid_instrumentacao" 2>/dev/null || true
  wait "$pid_resumo" 2>/dev/null || true
  # Uma falha de foco no último teste pode ter chegado depois da última volta do ciclo.
  verificar_falhas_de_foco "$parte"
  cat "$parte" >> "$SAIDA"
  rm -f "$parte"
}

if [[ $# -gt 0 ]]; then
  correr_instrumentacao "$@"
else
  # 4a. Todos os testes de sistema, menos o que precisa da app sem a autorização de notificações.
  correr_instrumentacao -e package "$PACOTE_APP.sistema" -e notClass "$SEM_NOTIFICACOES"
  if (( SDK >= 33 )); then
    # 4b. TSM-054: a autorização retira-se com a app parada (com ela aberta, o Android termina o
    #     processo, que é também o dos testes) e volta a dar-se no fim (aqui e no parar_tudo).
    "$ADB" shell am force-stop "$PACOTE_APP"
    "$ADB" shell pm revoke "$PACOTE_APP" android.permission.POST_NOTIFICATIONS
    "$ADB" shell pm clear-permission-flags "$PACOTE_APP" android.permission.POST_NOTIFICATIONS user-set user-fixed
    correr_instrumentacao -e class "$SEM_NOTIFICACOES" -e semNotificacoes true
    "$ADB" shell pm grant "$PACOTE_APP" android.permission.POST_NOTIFICATIONS
  else
    echo "Android com a API $SDK: sem o TSM-054 (a autorização de notificações só existe a partir da API 33)."
  fi
fi

# O `am instrument` termina com 0 mesmo com testes a falhar: cada execução tem de acabar em
# «OK (n tests)», sem o processo ter caído nem ter ficado preso.
TUDO_BEM=0
if [[ "$(grep -c "^OK (" "$SAIDA")" == "$EXECUCOES" ]] && ! grep -q "shortMsg=\|^BLOQUEIO" "$SAIDA"; then
  TUDO_BEM=1
fi
# Um ANR da app, ou um logcat que não se lê, falha a execução mesmo com todos os testes verdes.
# Na pipeline, com os diálogos escondidos (hide_error_dialogs), o Android termina a app num ANR e a
# instrumentação já acaba com «Process crashed»: a verificação é redundância e diz a causa.
verificar_anr_da_app "$LOGCAT" || TUDO_BEM=0

if [[ $# -gt 0 ]]; then
  # Execução parcial: o «OK» também aparece com 0 testes (um filtro que não encontrou nada).
  if grep -q "^OK (0 tests)" "$SAIDA"; then
    echo "Nenhum teste correu com estes argumentos." >&2
    TUDO_BEM=0
  fi
  echo "Execução parcial (com argumentos): não conta como execução completa."
else
  # 5a. Execução completa: o «OK» não basta (aceita testes saltados e seleções incompletas). Cada
  #     teste previsto tem de ter corrido e passado; no Android 12 ou anterior, todos menos o TSM-054.
  EXCLUIDOS=()
  if (( SDK < 33 )); then
    EXCLUIDOS=(F006SemPermissaoTest)
  fi
  python3 "$MOBILE/e2e/confirmar-testes.py" "$SAIDA" "${EXCLUIDOS[@]}" || TUDO_BEM=0
fi

# 5b. Execução completa no Android 13 ou mais recente: verificações fora do emulador (TSM-057 e
#     TSM-058, este sobre o logcat guardado) e o registo dos cenários I098 em CSV
#     (e2e/resultados/registo-cenarios-automatico.csv). No Android 10 a 12 o registo ficaria sem o
#     TSM-054; as duas coisas fazem-se na execução com a versão mais recente.
if [[ $# -eq 0 ]] && (( SDK >= 33 )); then
  ESTATICAS="${SAIDA/instrumentacao-/verificacoes-estaticas-}"
  registar_memoria "antes das verificações estáticas"
  bash "$MOBILE/e2e/verificacoes-estaticas.sh" "$ESTATICAS" "$LOGCAT" || TUDO_BEM=0
  registar_memoria "depois das verificações estáticas"
  MODELO="$("$ADB" shell getprop ro.product.model | tr -d '\r')"
  python3 "$MOBILE/e2e/registo-csv.py" "$SAIDA" "$ESTATICAS" "$AVD ($MODELO, API $SDK)" "$EXECUCOES" \
    --completa || TUDO_BEM=0
fi

if [[ "$TUDO_BEM" == "1" ]]; then
  echo "Testes de sistema mobile: todos passaram ($SAIDA)."
else
  echo "Testes de sistema mobile: há falhas (ver $SAIDA)." >&2
  exit 1
fi
