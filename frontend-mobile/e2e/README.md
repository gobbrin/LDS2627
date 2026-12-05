# Testes de sistema automáticos do frontend mobile (I092)

Automatizam os cenários da
[especificação dos testes de sistema mobile](../../docs/frontend-mobile/testes-de-sistema/m4-especificacao-testes-sistema-frontend-mobile-v03.md)
(79 cenários TSM, registo em
[`I098-registo-cenarios-v01.csv`](../../docs/frontend-mobile/testes-de-sistema/I098-registo-cenarios-v01.csv))
num emulador Android, com Compose UI Test, contra a API real do anfitrião de teste dos testes de
sistema web (`frontend-web/e2e/anfitriao`). Cada teste tem no nome o identificador do cenário
(`tsm009…`).

Os lotes 0 a 6 abrangem 75 dos 79 cenários: 74 no emulador, incluindo a execução separada do
TSM-054 com a autorização de notificações retirada, e um apenas por inspeção (TSM-058). Vários
cenários executados só estão cobertos em parte: o registo I098 marca-os «Passou com desvio» (ver
«Desvios»).

## Como correr

Pré-requisitos: JDK 21, Android SDK com um AVD (nesta máquina, `Pixel_9`, Android 17/API 37),
`/dev/kvm`, .NET SDK 10 (para o anfitrião) e `curl`. Na pasta `frontend-mobile/`:

```sh
bash e2e/correr.sh                                                   # todos os testes de sistema
bash e2e/correr.sh -e class pt.ipca.g15.campuscarpool.sistema.F001SessaoTest   # só uma classe
AVD=Outro_AVD MANTER_EMULADOR=1 bash e2e/correr.sh                    # outro emulador; não o parar
```

Um só comando faz tudo e para tudo no fim:

1. arranca o emulador sem janela, se não houver nenhum ligado (`-no-window -no-audio
   -gpu swangle_indirect`, ou o modo dado em `GPU_EMULADOR`, sem câmaras, `-dns-server 127.0.0.1`: o emulador não tem Internet),
   e espera por ele com um prazo único (`LIMITE_ARRANQUE_S`, 180 s por omissão) para aparecer no
   `adb` e acabar de arrancar; se o emulador arrancado pelo script terminar pelo caminho, desiste
   logo. Com `API_ESPERADA`, falha se o emulador tiver outra versão do Android;
   repõe a rede (sem modo de avião, dados móveis ligados) e o fuso de Lisboa, que uma execução
   interrompida pode ter deixado mudados; desliga o Wi-Fi virtual (perde o sinal sob carga, ver
   «Problemas encontrados») e a procura de portal cativo (ver «Desvios»); começa a guardar o
   logcat em `logcat-<data>.txt`;
2. arranca o anfitrião (`dotnet run`, a partir de `backend/`, para usar o SDK do
   `backend/global.json`): a API em `http://localhost:5100` e o canal de teste em
   `http://localhost:5199`. Se já houver algo nessas portas, o script recusa-se a continuar;
3. compila e instala a app e os testes com o Gradle **offline** (na pipeline, com rede:
   `GRADLE_COM_REDE=1`) e
   `-PcampusApiUrl=http://10.0.2.2:5100/api/v1/` (o computador visto do emulador). **Sem esta
   propriedade a app fala com a API publicada no Azure**; por isso os testes recusam-se a correr
   se a app não apontar para `10.0.2.2`, `127.0.0.1` ou `localhost`;
4. corre os testes do pacote `pt.ipca.g15.campuscarpool.sistema` com `adb shell am instrument`,
   vigiado: se nenhum teste começar nem acabar em `LIMITE_SEM_PROGRESSO_S` segundos (300 por
   omissão; o teste mais longo, o TSM-063, leva 64 a 80 s), recolhe o diagnóstico da app presa
   (`bloqueio-<data>-atividades.txt`, `-cpu.txt` e `-fios.txt`, este com a pilha de cada fio pelo
   `jdb`), para a execução e dá-a como falhada. O TSM-054 corre à parte e só no Android 13 ou mais
   recente (antes não existe a autorização de notificações);
5. numa execução completa (sem argumentos), confirma com `confirmar-testes.py` que cada teste
   previsto correu e passou: os 74, ou 73 sem o TSM-054 abaixo do Android 13. O «OK (n tests)» do
   `am instrument` não basta, porque aparece também com testes saltados e com uma seleção
   incompleta. No Android 13 ou mais recente verifica ainda a configuração da aplicação, os APK de
   debug e de release e o logcat guardado e gera o registo I098. Uma execução com argumentos é
   parcial: nunca conta como completa e falha se não correr nenhum teste;
6. no fim, também com erro, Ctrl+C ou `kill`: para a app, repõe a rede (com o Wi-Fi e o portal cativo), o fuso e a autorização de
   notificações, para o logcat e o anfitrião e, se foi o script a arrancá-lo, o emulador.

Antes de cada teste, a regra `PreparacaoDoDispositivo` volta a garantir a rede e o fuso de Lisboa
(só age se estiverem mudados), para um teste interrompido não estragar os seguintes.

Tempo: os 74 testes levam cerca de 24 min (entre 5 e 80 s cada; os mais longos trocam de conta
duas ou três vezes ou, como o TSM-063, rodam o ecrã e cortam a rede), mais cerca de 1 min para arrancar o emulador e compilar e cerca de 1 min para
as verificações estáticas (compilam o APK de release). Números da última corrida em «Resultados».

Porque não `gradlew connectedDebugAndroidTest`: com `--offline` falha, porque o Gradle precisa dos
artefactos do Unified Test Platform (`com.android.tools.utp:android-test-plugin-host-additional-test-output:31.13.2`
e semelhantes), que não estão na cache desta máquina. O `am instrument` não precisa de nada novo.
A pipeline usa também o `correr.sh`, para correr exatamente o mesmo que a execução local.

## Na pipeline (I095)

O job `sistema-mobile` de
[`frontend-mobile-ci.yml`](../../.github/workflows/frontend-mobile-ci.yml) corre depois do job de
compilação, análise e testes unitários (`needs`) e chama este mesmo `correr.sh`:

- **Máquina:** `ubuntu-latest` com acesso ao KVM (regra do udev no primeiro passo). O emulador e a
  imagem `system-images;android-<API>;google_apis;x86_64` instalam-se pelo `sdkmanager` do runner e
  o AVD `ci` pelo `avdmanager` (perfil `pixel_6` com o ecrã do Pixel 9 local: 1080 x 2424, 420 dpi,
  teclado físico, 2 GB). Sem actions novas de terceiros: só as que o workflow já usava.
- **Anfitrião:** .NET pelo `backend/global.json`; o anfitrião e a app compilam-se em passos
  próprios antes do script (um erro de compilação aparece nesse passo). O anfitrião compila e
  arranca a partir de `backend/`: fora dessa pasta o `dotnet` pode escolher outro SDK instalado no
  runner (aconteceu com o .NET 11 no PR #62 da web).
- **Variáveis do script** (sem elas, o comportamento local não muda): `AVD=ci`,
  `GPU_EMULADOR=swiftshader_indirect` (o modo por software habitual nos runners; nesta máquina
  falha, ver «Problemas encontrados»), `LIMITE_ARRANQUE_S=600` (prazo único para o emulador
  aparecer e o Android arrancar; por omissão 180), `GRADLE_COM_REDE=1` (o Gradle pode descarregar
  o que falte; localmente continua `--offline`, também nas verificações estáticas) e
  `API_ESPERADA` (a API da matriz: o script falha se o emulador tiver outra).
- **As duas versões correm o mesmo comando, `bash e2e/correr.sh`, sem argumentos** (execução
  completa; uma corrida filtrada nunca conta). O script decide pela API do emulador:
  - **API 36** (Android 16, o `targetSdk`): em todos os PR e pushes para `develop` e `main` (pelo
    `sistema-ci.yml`) e à mão. Os 74 testes (o TSM-054 à parte), verificações estáticas e registo
    I098.
  - **API 29** (Android 10, o `minSdk`; TSM-065): só num lançamento manual (`workflow_dispatch`
    deste workflow ou do `sistema-ci.yml`). Os 73 testes do emulador menos o TSM-054 (a
    autorização de notificações só existe a partir do Android 13), sem verificações estáticas nem
    registo I098 (feitos na API 36). Uma falha reprova esse lançamento, nunca um PR.
- **Resultados:** o repositório é público, por isso não se publica `e2e/resultados/` diretamente.
  O `preparar-artefacto.sh` (também com falha, `if: always()`) copia para `e2e/artefacto/` o
  registo I098 e as verificações estáticas tal como estão (só têm campos escritos pelos scripts) e
  os registos livres (saída do `am instrument`, logcat comprimido, registos do emulador e do
  anfitrião, diagnóstico de bloqueio) com uma máscara: qualquer sequência de 32 ou mais letras,
  algarismos e `+/_=-` (JWT, token de confirmação, bilhete do hub, chave), qualquer bocado de JWT
  e o valor de `token=`, `bilhete=` e `Bearer` passam a `[MASCARADO]`. Depois verifica cada
  ficheiro; um que ainda tenha um possível token fica de fora (listado em `retirados.txt`) e o
  passo falha. Nomes compridos de classes e de testes também ficam mascarados nos registos; o
  resultado de cada teste está no registo do job. Artefacto
  `m4-frontend-mobile-sistema-api<API>-<commit>`. Limite do job: 90 min.
- **Gate:** cada versão escreve a sua marca (`api36`, `api29`) no mesmo passo que correu o
  `correr.sh`, só se ele acabou com sucesso. A saída `testes_sistema` do workflow mobile só é
  `sim` com a marca da API 36 e, num lançamento manual, também com a da API 29; o `gate-sistema`
  do `sistema-ci.yml` exige-a. Falha, cancelamento ou salto dos testes de sistema reprovam o gate
  (como na web).

Ainda sem execução no GitHub: a duração, o arranque do emulador com `swiftshader_indirect` e o
comportamento no Android 10 estão por confirmar. No Android 10 não existe
`cmd connectivity airplane-mode` (chegou no Android 11): aí o TSM-063 corta a rede com
`svc data disable` (o Wi-Fi já está desligado pelo script) e, nas duas versões, espera até o
Android dar a rede como cortada antes de procurar o aviso «Sem ligação», falhando com esse motivo
se o comando não tiver efeito. Por provar no Android 10: esse corte, `cmd alarm set-timezone` (na
preparação e no TSM-064) e o resto da suite; uma falha aí é um resultado do TSM-065 a analisar.

## Resultados

Em `e2e/resultados/` (ignorada pelo git): `instrumentacao-<data>.txt` (saída de `am instrument`),
`logcat-<data>.txt` (logcat de toda a execução), `anfitriao.log`, `emulador.log`, os
`bloqueio-<data>-*.txt` se algum teste ficou preso e, numa execução completa,
`verificacoes-estaticas-<data>.txt` e `registo-cenarios-automatico.csv`. A evidência que fica no
git (sem dados sensíveis) copia-se para
[`docs/frontend-mobile/testes-de-sistema/evidencias/I092/`](../../docs/frontend-mobile/testes-de-sistema/evidencias/I092/).
O logcat das corridas de referência vai junto, comprimido (`logcat-<data>.txt.gz`, cerca de 5 MB
cada; lê-se com `zcat` ou `zgrep`), por ser o ficheiro onde o TSM-058 procura tokens e chaves.
Antes de copiar um logcat novo, confirmar que o TSM-058 passou sobre ele.

O gerador (`registo-csv.py`) usa o modelo I098, lê os desvios de `desvios.csv` e só aprova um
cenário quando recolhe todos os resultados previstos para ele. Estados: «Passou», «Passou com
desvio» (coberto em parte), «Falhou», «Saltado», «Não executado» (desvio sem teste) e «Por
executar» (faltam resultados). A execução só conta como completa se todas as execuções do
`am instrument` chegarem ao fim e nenhum cenário ficar «Por executar»; senão o registo vai para
`registo-cenarios-parcial.csv` e o script falha.

Corridas de 01/12 (lotes 0 a 3): `OK (35 tests)` em 600,7 s e 614,1 s. Corridas completas depois
da revisão da E3: ver «Corridas da revisão da E3» no fim.

## Onde está o código

`app/src/androidTest/kotlin/pt/ipca/g15/campuscarpool/sistema/`:

| Ficheiro | O que faz |
|---|---|
| `AnfitriaoDeTeste.kt` | Endereços da API e do canal; pedidos HTTP simples (`HttpURLConnection`); recusa correr contra um servidor que não seja local; as operações AUX do canal (tabela abaixo) |
| `Contas.kt` | Contas de teste únicas: confirmada (AUX-02) ou por confirmar (AUX-03), confirmação e início de sessão pela API |
| `Viagens.kt` | Viagens e participações preparadas pela API (AUX-07 a AUX-11) e leituras para os oráculos (detalhe, rota, viagens ativas, histórico) |
| `Ligacoes.kt` | Ligações `campuscarpool://` abertas como o sistema as abre (`Intent` `ACTION_VIEW` para o pacote) |
| `PreparacaoDoDispositivo.kt` | Regra JUnit antes de cada teste: rede e fuso de Lisboa repostos (se mudados), anfitrião pronto, autorização de notificações concedida (o diálogo do Android taparia o ecrã), sessão da app terminada. Também os comandos da shell com limite de tempo, o modo de avião e a espera pela rede estável |
| `Ecra.kt` | Esperas por condição no ecrã (`waitUntil`, até 15 s, nunca tempos fixos); tocar, escrever, iniciar sessão pelo ecrã; `deslocarAte` só desloca quando o elemento está num contentor com deslocamento (não esconde erros) |
| `Comunidade.kt` | Pesquisa e detalhe pela app, troca de conta, leitura do mapa desenhado (linha e marcadores da `MapView`) |
| `F001RegistoTest.kt` | TSM-001 a 008 |
| `F001SessaoTest.kt` | TSM-009 e 010 |
| `F001PerfilTest.kt` | TSM-011, 012 e 075 |
| `F002ViagensTest.kt` | TSM-013 a 018 |
| `F002GerirViagemTest.kt` | TSM-019 a 022, 069, 070 e 076 |
| `F003PesquisaTest.kt` | TSM-023 a 026 e 030 |
| `F008MapaTest.kt` | TSM-027 a 029 e 073 |
| `F004PedidosTest.kt`, `F004DecisoesTest.kt` | Pedidos, decisões e concorrência |
| `F005ComunicacaoTest.kt` | Conversas, mensagens e avisos |
| `F006NotificacoesTest.kt`, `F006SemPermissaoTest.kt` | Notificações, SignalR e permissão do Android |
| `F007F009AvaliacoesHistoricoTest.kt` | Avaliações e histórico |
| `TransversaisTest.kt` | Segurança, privacidade, erros, recuperação, fuso e acessibilidade |

Fora do emulador: `correr.sh` (tudo), `verificacoes-estaticas.sh` (TSM-057 e TSM-058),
`registo-csv.py` (registo I098), `confirmar-testes.py` (cada teste previsto correu e passou),
`preparar-artefacto.sh` (artefacto da pipeline sem tokens), `teste_scripts.py` (testes dos dois
scripts Python, sem emulador: `python3 e2e/teste_scripts.py`) e `desvios.csv` (desvios por cenário,
fonte única).

Os testes de componentes antigos (`AndroidSessionStoreTest`, `LoginScreenTest`) continuam no pacote
de cima e não precisam do anfitrião; o script não os corre (com `adb shell am instrument -w
pt.ipca.g15.campuscarpool.test/androidx.test.runner.AndroidJUnitRunner` correm todos).

## O que é falso

O mesmo que nos testes de sistema web (ver [`frontend-web/e2e/README.md`](../../frontend-web/e2e/README.md),
«O que é falso»): base de dados SQLite em memória, nova em cada arranque; email, mapas, linha da rota
e push falsos; **nenhuma chave real** (HERE, OpenRouteService, Brevo, Firebase), mesmo que exista na
máquina; **limitador de pedidos desligado**. Sem Firebase nem FCM reais: a app não recebe token de
push no emulador.

## Operações auxiliares (AUX)

A especificação mobile (§4) numera os AUX de outra forma que a web. Correspondência com o anfitrião:

| AUX mobile | Para quê | Como (anfitrião ou API) | Estado |
|---|---|---|---|
| AUX-01 | Dados isolados | Base nova em cada arranque; contas e viagens com nomes únicos | feito (lote 0) |
| AUX-02 | Conta confirmada | API: registo, confirmação, login (`Contas.criarContaConfirmada`) | feito (lote 0) |
| AUX-03 | Conta por confirmar e token | Canal `GET /tokens?email=` (AUX-02 da web) | feito (lote 0) |
| AUX-04 | Expirar o token | Canal `POST /ligacoes/expirar` (AUX-03 da web) | feito (lote 1) |
| AUX-05 | Token consumido ou inválido | API: confirmar duas vezes; token inventado | feito (lote 1) |
| AUX-06 | Reenvio no intervalo | Canal `POST /ligacoes/recuar-reenvio` (AUX-04 da web); limitador desligado | feito (lote 1) |
| AUX-07 | Viagem futura válida | API `POST /viagens` (mapas falsos) | feito (lote 2) |
| AUX-08 | Partida no passado | Canal `POST /viagens/{id}/recuar-partida` (AUX-06 da web) | feito (lote 2) |
| AUX-09 | Concluir ou indisponibilizar | API (depois do AUX-08) | feito (lote 2) |
| AUX-10 | Pedido pendente | API `POST /pedidos` | feito (lotes 2 a 4) |
| AUX-11 | Aceitar participações | API `POST /participacoes/{id}/aceitar` | feito (lotes 2 a 4) |
| AUX-12 | Viagem lotada e decisão em conflito | API: viagem cheia (TSM-024, 039); decisão pela API com o pedido ainda no ecrã (TSM-040) | feito (lotes 3 e 4); a concorrência real com SQL Server fica como desvio declarado (TSM-040, decisão de 02/12) |
| AUX-13 | Falhas, dados semeados e tempo real | Canal `POST /mapas/falha`, `POST /api/falha` por conta (modos `Erro`, `SemCorpo` e `Ligacao`), `POST /email/falha`, `GET /hub/registo`, `POST /hub/registo/limpar` e `GET /hub/ligou`; mensagens, avisos e notificações pela API; modo de avião do emulador (TSM-063) | feito (lotes 2 a 6) |
| — | Conta pelo email | Canal `GET /contas/id?email=` (AUX-14 da web): oráculo «a conta foi criada?» (TSM-001 a 004) | feito (lote 1) |

**Operação nova no anfitrião (lote 3; modos a 02/12).** A falha da API por conta
(`FalhaDaApi.cs`, ligada em `Program.cs`) segue o modelo da falha dos mapas: um passo no início da
API lê o `sub` do token e, se a conta estiver marcada, falha sem chegar aos controllers. Três modos
(`POST /api/falha?utilizador=&ativa=&modo=`): `Erro` (por omissão) responde 503 com `{ erro }`, e a
app mostra esse texto (TSM-025, 046, 062, 078); `SemCorpo` responde 503 sem corpo, e a app tem de
mostrar o seu próprio texto, «O serviço está temporariamente indisponível. Tenta novamente mais
tarde.» (TSM-062); `Ligacao` corta a ligação sem resposta, que a app trata como falta de rede,
«Não foi possível contactar o servidor…» (TSM-063). Só vale para a conta indicada, por isso não
afeta outros testes; o teste repõe-na sempre num `finally`. A API entregue não muda; os testes web
não a usam.

## Lotes

Como na E2: primeiro a base, depois um lote por grupo de funcionalidades, cada um com revisão e
corrida própria. Total: 79 cenários, com 74 no emulador (alguns em parte), um só estático e quatro
fora da execução local.

| Lote | Cenários | N.º | Notas |
|---|---|---|---|
| 0 (base) | TSM-009 | 1 | **Feito.** Anfitrião, APK de teste, regra, contas, um cenário de ponta a ponta |
| 1 — F001 | TSM-001 a 008, 010 a 012, 075 | 12 | **Feito.** Confirmação pela ligação `campuscarpool://confirmar-conta?token=` (Intent); perfil público por `campuscarpool://utilizadores/<id>`; TSM-010 recria a atividade |
| 2 — F002 | TSM-013 a 022, 076, 069, 070 | 13 | **Feito.** Datas em UTC com `Z`; TSM-070 com os mapas em falha só para a conta (AUX-13) |
| 3 — F003 e F008 | TSM-023 a 030, 073 | 9 | **Feito.** TSM-027 e 073 leem a linha e os marcadores desenhados na `MapView` e comparam-nos com a geometria da API (ver desvios) |
| 4 — F004 | TSM-031 a 040, 067, 068 | 12 | **Feito.** Duas contas no mesmo teste: a segunda age pela API |
| 5 — F005 e F006 | TSM-041 a 051, 053, 054, 071, 072, 074, 077 | 17 | **Feito.** Tempo real (SignalR com bilhete) pelo hub do anfitrião. TSM-053 e 054 em parte (ver «Desvios») |
| 6 — F007, F009 e transversais | TSM-055, 056, 079, 057 a 059, 061 a 064, 078 | 11 | **Feito.** TSM-058 só fora do emulador (código, APK de debug e de release, logcat); TSM-064 muda o fuso com `AlarmManager.setTimeZone` (permissão da shell); TSM-078 pela semântica. Gera também o CSV I098 |
| Desvio | TSM-052, 060, 065, 066 | 4 | «Não executado» (ver «Desvios») |

### Como cada cenário dos lotes 1 a 3 foi automatizado

Passos e oráculos da especificação; o ecrã é o primeiro oráculo e a API o segundo, sempre que a
especificação o pede (estado da conta, viagem gravada, rota, histórico, notificações).

| Cenário | Oráculo no ecrã | Oráculo na API ou no anfitrião |
|---|---|---|
| TSM-001 | «Verifica o teu email»; sem sessão nem viagens | conta existe (canal), login dá 403, um email enviado |
| TSM-002 | «É necessário um email académico permitido.», continua em «Cria a tua conta» | conta não existe |
| TSM-003 | sete variantes com o texto exato por baixo do campo, em região viva; depois o registo segue | nenhuma variante cria a conta |
| TSM-004 | «Email já registado.», «Entrar» e «Pedir nova ligação de confirmação» | mesmo id; palavra-passe antiga 200, a nova 401 |
| TSM-005 | «Conta por confirmar.» e a explicação; sem sessão | — |
| TSM-006 | resposta neutra nos três pedidos (permitido, dentro do intervalo, email inexistente) | 2 emails, depois ainda 2, nenhum para o inexistente; a ligação reenviada confirma |
| TSM-007 | ligação aberta por `Intent`: «A tua conta está confirmada…», entrada com sucesso | a mesma ligação dá 400 «já foi usada» |
| TSM-008 | os três textos da API (inválida, expirada, já usada); o primeiro pela ligação, os outros colados | contas continuam por confirmar (403); sem sessão |
| TSM-009 | (lote 0) | `GET /autenticacao/me` |
| TSM-010 | recriação da atividade mantém a sessão; «Sessão terminada.»; Voltar não reabre a zona privada | sessão guardada cifrada; `SessaoManager` novo recupera-a; depois do logout, o token antigo dá 401 |
| TSM-011 | dados guardados; `javascript:` recusado; aviso do máximo com 5; remoção com confirmação | dados e 4 ligações relidos; a sexta pela API dá 400 |
| TSM-012 | perfil público pela ligação, sem email; id inexistente dá «Este perfil não foi encontrado.» | a resposta da API não tem o email |
| TSM-075 | título como cabeçalho, textos e botões; cada botão abre o seu ecrã | — |
| TSM-013 | «Ainda não tens viagens ativas.» e «Criar viagem»; viagem de outro condutor ausente | 0 viagens |
| TSM-014 | aviso com a rota, lista e gestão com os dados e a hora de Portugal | uma viagem, campos, partida, rota |
| TSM-015 | quatro variantes com os textos dos campos; campos válidos mantidos | 0 viagens |
| TSM-016 | ontem, agora, 31/02 e 25:00 recusados | a partida gravada é o instante pedido, com `Z` |
| TSM-017 | 0 e 9 recusados; 1 e 8 criados | duas viagens, com 1 e 8 lugares |
| TSM-018 | lista só com a ativa e «2 de 3»; histórico com «Indisponibilizada» e «Concluída» | lugares disponíveis |
| TSM-019 | aviso, locais, partida, «4 de 4», rota recalculada | campos e pontos da rota novos |
| TSM-020 | «Já tens 2 lugares ocupados…» | a mesma alteração pela API dá 409; viagem e 2 passageiros intactos |
| TSM-021 | sem ações de gestão no detalhe da viagem de B nem no da concluída de A | 403 e 409; nada muda |
| TSM-022 | «Não» não muda nada; «Sim, indisponibilizar»; sem «Eliminar» | estado, fora das ativas, no histórico |
| TSM-076 | futura sem «Concluir viagem»; pergunta exata; «Não»; «Viagem concluída.», estado e aviso | estado `Concluida`; pedido de B `Cancelada` |
| TSM-069 | pré-visualização com os valores da simulação e a recolha de B; sair sem guardar | destino igual e B sem notificações novas; depois de guardar, a rota tem os valores simulados |
| TSM-070 | com os mapas em falha: aviso, nova partida, «4 de 4», a mesma rota | partida, lugares, distância e duração |
| TSM-023 | só a viagem filtrada; duas para o Porto pela partida; separador «selecionado» e rota lida «para» | — (viagens semeadas pela API) |
| TSM-024 | só a viagem com vaga das quatro | — |
| TSM-025 | estado vazio; em caso de 503 só aparece o erro, sem o estado vazio ou os resultados anteriores; a pesquisa recupera | — |
| TSM-026 | externo sem passageiros nem pontos; aceite com «Passageiros aceites» e a recolha; condutor em «Pedir ou gerir participação» | — |
| TSM-027 | linha desenhada = `geometria` da API para cada conta; marcadores = pontos; legenda do traçado rodoviário; terceiro sem a recolha nem a saída | `geometriaAproximada` falso; 4 pontos (condutor, aceite) e 2 (terceiro) |
| TSM-073 | a mesma linha desenhada para o condutor e o terceiro, com mais de dois pontos | idem |
| TSM-028 | custo por participante e total da API, com vírgula e a nota; sem ação de pagamento; outro aceite muda o valor | valores da API |
| TSM-029 | criar com os mapas em falha: erro, dados mantidos, depois cria; rota por recalcular: «A rota está indisponível», custo sem valor | 0 viagens durante a falha |
| TSM-030 | pesquisa e mapa sem localização; a atividade continua à frente | o manifesto não pede localização e nenhuma está concedida |

### Como cada cenário dos lotes 4 a 6 foi automatizado

| Cenário | Oráculo no ecrã | Oráculo na API ou no anfitrião |
|---|---|---|
| TSM-031 | simulação com os valores originais, simulados e o desvio da API e o mapa, sem custo | pedido continua pendente; lugares iguais |
| TSM-032 | terceiro sem a ação nem os pedidos alheios; com os mapas em falha, o erro e «Não foi possível simular; podes decidir na mesma.» | API recusa ao terceiro; nada aceite |
| TSM-033 | pedido enviado sem confirmação; o condutor vê o pedido | estado `Pendente`, lugares iguais, notificação do condutor |
| TSM-034 | pontos inválidos com a causa; sem segundo formulário com um pendente; motivo nas viagens cheia, já partida e não ativa | duplicado dá 409 |
| TSM-035 | o condutor não tem o formulário do pedido na própria viagem | API recusa o pedido |
| TSM-036 | data e perfil de quem pediu; «Aceitar» só depois de simular; a confirmação diz de quem é | sai dos pendentes, ocupa um lugar, entra na rota |
| TSM-037 | «Rejeitada» depois da confirmação | lugares iguais; outro utilizador não rejeita |
| TSM-038 | cancelar o pendente e o aceite; depois da partida o aceite já não mostra «Cancelar» | lugar libertado; API recusa depois da partida |
| TSM-039 | «Aceitar» recusado com o motivo quando a viagem ficou cheia noutro dispositivo | PA continua pendente |
| TSM-040 | com o pedido pendente no ecrã, aceite noutra sessão: «Rejeitar» mostra a mensagem do 409 e a lista passa a mostrar o aceite | um só estado (`Aceite`), um aceite, lugares menos um |
| TSM-041 | mensagem com remetente e conteúdo; perfil aberto por três caminhos; contador «n/1000» | mensagem gravada; B vê-a |
| TSM-042 | «Enviar» inativo vazio ou só com espaços; texto cortado em «1000/1000»; sem «Enviar mensagem» no próprio perfil | nada inválido enviado |
| TSM-043 | conversas de A, a mais recente primeiro, «nome · data» e texto cortado; mensagens pela ordem | D não vê nada de A |
| TSM-044 | «Aviso enviado aos passageiros aceites.»; contador «n/100» | aviso gravado e lido pelo aceite |
| TSM-045 | aceite lê sem publicar; viagem não ativa: «Só se publicam avisos em viagens ativas.» | terceiro recebe 403 |
| TSM-046 | conversa vazia sem erro; com a API em falha, a mensagem da falha; restaurada, cada mensagem uma vez | — |
| TSM-047 | X1 a X4 tal e qual, sem `WebView` | — |
| TSM-048 | só as de A, a mais recente primeiro, «Nova:» nas por ler; caixa vazia | — |
| TSM-049 | botão com a notificação a que se refere | leitura gravada; a outra por ler; outro utilizador não marca |
| TSM-050 | todas lidas | a de B continua por ler |
| TSM-051 | pedido novo aparece sem «Atualizar», uma só vez, na gestão e nas notificações | ligação ao hub registada no anfitrião |
| TSM-053 | (em parte) o `Intent` do push abre o detalhe; canal «Pedidos de participação» | notificação marcada como lida |
| TSM-054 | (em parte, execução à parte) botão de recusa do Android; pesquisa e caixa funcionam; «Ativar push de pedidos» volta a pedir | — |
| TSM-055 | botões 1 a 5 «Dar N de 5 a <nome>»; criar 1 e alterar para 5; repetição noutro dispositivo | média e número no perfil, sem autores |
| TSM-056 | registos de A com os estados, por ordem; lista vazia | B não vê nada de A; aviso fica depois de cancelar |
| TSM-057 | (parte no emulador) API v1 do anfitrião; texto claro só para os três endereços locais | estático: release sem texto claro, endereço por omissão HTTPS, regra posta à prova na compilação |
| TSM-058 | — (só fora do emulador) | código, `google-services.json`, APK de debug e de release, logcat guardado |
| TSM-059 | X1 a X4 no perfil, numa viagem e numa mensagem, sem `WebView` | `javascript:` recusado (400) |
| TSM-061 | pesquisa e mapa sem localização; em segundo plano sem serviços de localização | manifesto sem localização; autorizações negadas |
| TSM-062 | 400, 401, 403, 409 e estado vazio em português; 503 com `{ erro }` mostra o texto da API e 503 sem corpo o texto da app; navegação continua | — |
| TSM-063 | lista sem ligação e «Tentar novamente»; campos depois da rotação; aviso «Sem ligação» com modo de avião; guardar sem ligação dá a falha de ligação, sem erros de validação, e mantém os campos | nenhuma viagem durante a falha; depois, uma só, com a hora pedida |
| TSM-064 | em Berlim e em Lisboa, as duas viagens «dd/MM/aaaa às 14:00» (texto escrito à mão no teste) | `partidaEm` termina em `Z`: 14:00Z no inverno e 13:00Z no verão |
| TSM-067 | distâncias e durações atuais e resultantes, mapa com os pontos do próprio | nada gravado |
| TSM-068 | sem simulação com um pendente; viagem cheia sem a ação; mapas em falha com a mensagem e dados mantidos | 409 com um pendente |
| TSM-071 | a notificação de B abre a conversa com B (`remetenteId`) | notificação lida |
| TSM-072 | aviso nas notificações e no histórico antes e depois de cancelar | avisos da viagem deixam de lhe ser mostrados |
| TSM-074 | pedido aparece sem atualizar | bilhete antes de cada ligação; endereço com `bilhete=` e sem token |
| TSM-077 | em 5 s, sem «Atualizar detalhe», aceite e «Passageiros aceites»; rejeitado outro, o formulário volta | — |
| TSM-078 | cabeçalhos; erro em região viva assertiva; aviso em região educada; «para» e «Dar N de 5 a <nome>» | — |
| TSM-079 | criar e alterar a avaliação no perfil; valor, média e número mudam; C sem botões | o número não aumenta ao alterar |

## Desvios

**Fonte única:** [`desvios.csv`](desvios.csv), uma linha por cenário com o tipo e o texto. O
gerador do registo I098 lê-o; este guia, a nota de automação e o relatório remetem para lá, para o
texto não divergir. Tipos: «Não executado» (sem teste nesta suite: TSM-052, 060, 065 e 066),
«Em parte» (executado, mas com passos ou oráculos da especificação de fora; no registo fica
«Passou com desvio») e «Forma» (coberto por outro caminho, sem perder o oráculo). O texto pode
ter «;»: o gerador volta a juntar os campos a mais. Até 02/12 cortava o texto no primeiro «;»; os
registos já guardados em `evidencias/I092/` têm por isso 12 desvios incompletos (o texto inteiro
está neste ficheiro).

Condições gerais da suite local, que valem para todos os cenários:

- **Limitador desligado no anfitrião** (decisão do Vítor, como na web): a especificação (§3) pede
  os limitadores reais; por isso o TSM-060 não corre e o 429 do TSM-062 não se provoca.
- **Sem Firebase nem FCM reais**: a app não recebe token de push no emulador (TSM-052, 053, 054).
- **Uma versão do Android por execução**: localmente o Pixel_9 com Android 17 (API 37), na
  pipeline a API 36; o Android 10 (API 29) só num lançamento manual da pipeline, ainda sem
  execução registada. Nenhum dispositivo físico (TSM-065).
- **Sem concorrência real** (TSM-040): o anfitrião usa SQLite em memória, também na pipeline; o
  409 provoca-se de forma determinística. A variante concorrente com SQL Server fica como desvio
  declarado (decisão do Vítor, 02/12).
- **Emulador sem Internet** (`-dns-server 127.0.0.1`): os mosaicos do mapa não carregam (TSM-027 e
  073 leem a linha e os marcadores da `MapView`). Para o Android dar a rede como validada sem
  Internet, o `correr.sh` desliga a procura de portal cativo no emulador
  (`settings put global captive_portal_mode 0`); sem isso, depois do modo de avião do TSM-063 a
  rede nunca mais ficava validada e a app mostrava «Sem ligação» até ao fim da execução (a app só
  tira o aviso com a rede validada, o que num telemóvel com Internet acontece sozinho).
- **Pipeline**: os testes de sistema correm no job `sistema-mobile` (ver «Na pipeline»); os
  *quality gates* e o bloqueio da integração (TSM-066) demonstram-se no GitHub e ainda não têm
  execução registada.

## Observações

- **TSM-025, corrigido (01/12):** perante um 503, a aplicação limpa o resultado anterior e mantém os
  filtros preenchidos. A falha em «Seguinte» segue a mesma regra (decisão de 02/12, B8 da revisão).
- **Mapas falsos do anfitrião:** a criação dá 1 km e 2 h, mas depois de mudar os locais a rota
  recalculada não mostra «1,0 km · cerca de 2 h 0 min» (os mapas falsos dão valores diferentes
  conforme o pedido, por exemplo a matriz tem 2 min por troço); por isso o TSM-019 compara com os
  valores que a API devolve e não com um valor fixo. Não é um defeito da app.
- **Achado de produto (02/12, M1 da revisão):** `HubTempoReal.manterLigado` corre no fio principal
  (`LaunchedEffect`) e fechava a ligação caída nesse fio, com `stop().blockingAwait()` sem limite.
  Corrigido: o fecho corre no despachante `io` e abrir e fechar esperam no máximo 10 s
  (`HubTempoRealTest.fecharUmaLigacaoCaidaNaoPrendeOFioPrincipal`, vermelho antes da correção).
  Ver «Bloqueio do TSM-063» em «Problemas encontrados».

## Rede do emulador: o que se muda e porquê

**De onde vêm o Wi-Fi e os «dados móveis».** O emulador não tem antena, cartão SIM nem plano de
dados. O Android que corre lá dentro vê duas redes simuladas: um Wi-Fi virtual (`AndroidWifi`) e
uma rede móvel de um modem simulado. As duas saem pela rede do próprio computador, e em ambas o
endereço `10.0.2.2` é o computador, onde está o anfitrião de testes. «Só dados móveis» quer dizer
apenas desligar a rede simulada de Wi-Fi (`adb shell svc wifi disable`) e usar a outra.

**Porque se desliga o Wi-Fi virtual.** Com o emulador sob carga, o registo do Android mostrava
`CTRL-EVENT-BEACON-LOSS`: o Android deixava de receber o sinal do ponto de acesso simulado,
desligava o Wi-Fi e passava para a rede móvel (a causa provável é a carga do computador; não ficou
provada). Os pedidos feitos durante a troca falhavam, e um registo de conta foi enviado duas vezes
pela biblioteca de HTTP dos testes: o segundo envio recebeu 409 «Email já registado.» (TSM-039).
Com uma só rede não há trocas.

**Porque se desliga a verificação de Internet (`captive_portal_mode 0`).** Depois de ligar a uma
rede, o Android tenta contactar um servidor na Internet para a dar como «validada» (é o que deteta
as páginas de entrada de um Wi-Fi público). Este emulador arranca sem Internet de propósito
(`-dns-server 127.0.0.1`), para os testes não dependerem de serviços externos, por isso a
verificação falhava sempre. A app só tira o aviso «Sem ligação» com a rede validada
(`ConnectivityMonitor.kt`, `NET_CAPABILITY_VALIDATED`). Desligada a verificação, o Android dá a
rede como validada.

**Numa demonstração.** Estes ajustes são só da suite: o `correr.sh` repõe o Wi-Fi e a verificação
no fim. A app não depende deles. Num telemóvel ou num emulador com Internet não é preciso mudar
nada. Para confirmar o estado do emulador:
`adb shell settings get global captive_portal_mode` (reposto: `null`).

## Regras dos testes

- Cada teste prepara o seu estado (contas `<papel>-<uuid>@estg.ipp.pt`, palavra-passe gerada) e não
  depende da ordem; a regra `PreparacaoDoDispositivo` termina a sessão local antes de cada teste.
- Oráculos no ecrã **e** na API: por exemplo, o TSM-009 confirma pela API (`GET /autenticacao/me`)
  que a sessão guardada pela app é da conta certa.
- Esperas por condição (`waitUntil`, 15 s), nunca tempos fixos. Numa tentativa de entrada falhada,
  o sinal de que a resposta chegou é a app apagar a palavra-passe.
- Nada de chaves reais, contas reais ou o servidor publicado.

## Problemas encontrados

- `boundsInRoot` vem recortado pela parte visível da coluna com deslocamento: para comparar a
  ordem de resultados fora do ecrã usa-se `positionInRoot` (TSM-023).
- Depois de Voltar no destino inicial, a atividade pode estar a parar (`STARTED`) já sem a árvore
  do Compose; o TSM-010 espera que saia desse estado e exige `RESUMED` (no ecrã do visitante) ou
  `CREATED`/`DESTROYED` (a app saiu).
- **Bloqueio do TSM-063 (01/12, 23:51):** na corrida completa do verificador, a app ficou presa
  depois de o teste cortar a rede (modo de avião, Wi-Fi e dados): fio principal no ciclo de espera
  do Espresso/Compose (o Compose nunca ficou inativo), CPU alta e uma recolha de lixo a cada
  ~0,5 s; o `am instrument` não tinha limite e a rede só voltava no `finally` do teste. O logcat
  mostra que a rotação para retrato (pedida pelo teste, que não esperava pela recriação) aconteceu
  60 ms depois do modo de avião: a recriação da atividade e o corte da rede sobrepuseram-se. Não se
  reproduziu isolado (1 corrida do teste original, 5 voltas forçadas da sobreposição num teste de
  diagnóstico temporário e as 10 corridas da prova, todas sem bloqueio), por isso a causa exata
  dentro do Compose não ficou provada. Tratado em quatro frentes: (1) produto: o fecho da ligação
  do hub deixou de correr no fio principal (M1, acima); (2) o teste espera pela recriação real da
  atividade depois de rodar e nunca toca no ecrã com o emulador sem rede (a rede real só se corta
  para o aviso; guardar e carregar a lista sem ligação usam o modo `Ligacao` do anfitrião);
  (3) o `correr.sh` vigia a execução (limite sem progresso, diagnóstico com as pilhas dos fios),
  guarda o logcat e repõe rede e fuso no arranque e no fim; (4) a regra repõe rede e fuso antes de
  cada teste. Evidência do bloqueio: `resultados/logcat-tsm063-bloqueio-20261202.txt` e
  `tsm063-diagnostico-threads.txt` (locais).
- Ao sair do modo de avião, o emulador liga os dados móveis e, cerca de 2 s depois, o Wi-Fi, que
  passa a rede principal: um pedido nessa troca falha («Failed to connect to /10.0.2.2:5199»). Por
  isso `esperarPeloAnfitriao` só devolve quando o anfitrião responde sem falhas durante 5 s.
- **CI 47008953063 (03/12, API 36):** 5 falhas em 74 no emulador lento do runner. Correções, sem
  esperas fixas novas nem limites maiores: (1) TSM-075 e TSM-010, sem foco da janela (o Android
  mostrou avisos «não responde» do próprio sistema antes do primeiro teste): só na pipeline
  (`CI=true`), o `correr.sh` liga `hide_error_dialogs` e repõe o valor anterior no fim, também com
  erro (se o adb não ler o valor, não muda nada e continua; se no fim não o conseguir repor, avisa
  e uma execução com sucesso passa a falhar); de 5 em 5 s e no fim de cada execução, se houver
  falhas de foco novas, guarda uma captura (as linhas `mCurrentFocus` e `mFocusedApp` e o número
  de falhas até aí) em `resultados/foco-<data>.txt`: uma captura por verificação, não por falha;
  (2) TSM-063: `esperarPeloAnfitriao` tenta `/estado` noutro fio, com `get` de prazo 3 s por
  tentativa (cortado ao que falta dos 30 s), e fecha a ligação no fim do prazo; uma resposta depois
  do prazo total não conta e, se falhar, diz a causa da última tentativa (código HTTP, prazo ou
  exceção) em vez de mandar arrancar o anfitrião; (3) TSM-057: a decisão usa só o que se viu na
  sondagem que terminou a espera de 15 s: sessão passa, erro visível falha com o texto, nada falha
  e diz se o pedido ficou pendente («A entrar…»); (4) TSM-054: só se toca na recusa de uma janela
  dos dois pacotes do controlador de permissões que tenha o nome da app (o pedido é o dela), com o
  prefixo AOSP ou o do pacote da janela; depois do toque, o diálogo tem de fechar e a app voltar à
  frente. Corrida local parcial depois das correções (Pixel_9, API 37, com `CI=true`): TSM-075,
  010, 063 e 057 **4/4** em 62,7 s, `hide_error_dialogs` reposto; TSM-054 à parte **1/1** em
  28,8 s. Na pipeline, ainda por confirmar.
- **CI 47236117854 (04/12, API 36):** 73 de 74 (falhou só o TSM-063) e o runner foi parado a meio
  do `assembleRelease` das verificações estáticas, por isso não houve artefacto nem pilha da falha.
  Causa provável da paragem, por confirmar (falta de memória ou interrupção da infraestrutura).
  Mudanças, sem tocar nos testes nem na app:
  (1) o passo «Compilar a app e os testes para o emulador» compila também o APK de release, antes
  do emulador (chamada própria, sem `-PcampusApiUrl`), passa o sha256 dele em
  `APK_RELEASE_SHA256` e acaba com `gradlew --stop` e o fim do daemon do Kotlin (o `--stop` só
  para os do Gradle); com essa variável, o `verificacoes-estaticas.sh` não recompila a release e
  falha se o APK verificado não for esse mesmo (localmente, sem a variável, compila como antes);
  as outras verificações não mudam;
  (2) na pipeline, o `correr.sh` volta a parar os dois daemons depois do `installDebug` (que
  volta a chamar o Gradle);
  (3) no resumo do registo do job, cada teste que falha leva por baixo uma causa em formato
  controlado, escrita durante a instrumentação (antes das verificações estáticas):
  `  causa: java.lang.AssertionError em PreparacaoDoDispositivo.kt:189 (no teste: TransversaisTest.kt:280)`.
  Só a classe da exceção (nome com pacote) e os `Ficheiro.kt:linha` do código do projeto; a
  mensagem da exceção nunca se escreve, porque pode trazer o corpo de uma resposta da API;
  (4) o `correr.sh` escreve o estado da memória antes do emulador, antes dos testes, de 5 em 5 min
  durante eles, num bloqueio e antes e depois das verificações estáticas: `free -m`, os 6
  processos com mais RSS (só o nome do programa, sem argumentos) e, quando se conseguem ler, os
  contadores `oom` e `oom_kill` do cgroup (v2) e as linhas de falta de memória do `dmesg` (no
  runner, por `sudo -n`);
  (5) o `correr.sh` procura no logcat «ANR in pt.ipca.g15.campuscarpool» (só o processo da app;
  os do sistema, como o `com.android.systemui`, não contam) e, se houver, escreve quantos e a hora
  do primeiro e a execução falha, mesmo com os testes verdes (também localmente); também falha,
  com um aviso, se o logcat não existir, estiver vazio ou não se ler. Na pipeline, com os diálogos
  escondidos (`hide_error_dialogs`), o Android termina a app num ANR e a instrumentação já acaba
  com «Process crashed»: aí a verificação é redundância e serve para dizer a causa (comportamento
  lido no código do AOSP `main`, não confirmado na imagem da API 36).
  Ainda sem execução no emulador nem na pipeline.
- **Wi-Fi virtual instável (02/12):** com o emulador ligado há horas e sob carga, o `wpa_supplicant`
  regista `CTRL-EVENT-BEACON-LOSS` a cada 8 s e o Wi-Fi desliga-se de vez em quando. Na troca para os
  dados móveis, o `HttpURLConnection` dos testes repetiu sozinho um `POST /autenticacao/registo`
  (TSM-039 falhou com 409 «Email já registado.») e uma lista não carregou a tempo (TSM-029). Desde
  então: a suite corre só com os dados móveis (`svc wifi disable` no `correr.sh`); os pedidos dos
  testes com corpo usam tamanho fixo, para o Android nunca os repetir sozinho; e `tocar`,
  `tocarNaEtiqueta` e `tocarPelaDescricao` esperam que o elemento apareça (um ecrã pode depender de
  uma resposta da API ainda a caminho, que a espera do Compose não conta).

- Com `-gpu swiftshader_indirect`, o emulador sem janela (`qemu-system-x86_64-headless`) termina com
  falha de segmentação logo no arranque (visto também a 26/11). Com `-gpu swangle_indirect` arranca
  em cerca de 30 s. O script usa este por omissão (a pipeline escolhe outro em `GPU_EMULADOR`).
- `connectedDebugAndroidTest` não corre offline (artefactos UTP em falta; ver acima).

## Corridas da revisão da E3 (02/12)

| Corrida | Emulador | Execução principal | TSM-054 | Estáticas | Registo I098 |
|---|---|---|---|---|---|
| 1 (01:41) | ligado desde a véspera | 73/73 | falhou (prefixo do botão de recusa; corrigido e aprovado isolado) | 9/9 | — |
| 2 (02:11) | o mesmo | 71/73: TSM-039 e TSM-029 falharam pelo Wi-Fi virtual instável (ver «Problemas encontrados») | aprovado | 9/9 | — |
| 3 (02:39) | arrancado do zero pelo script, só dados móveis | **73/73** em 1 327,6 s | **1/1** em 31,1 s | **9/9** | Passou 62, Passou com desvio 13, Não executado 4 (completa) |

A corrida 3 durou 23 min 52 s no total (arranque, compilação, testes, estáticas e registo); evidência
em [`docs/frontend-mobile/testes-de-sistema/evidencias/I092/`](../../docs/frontend-mobile/testes-de-sistema/evidencias/I092/).
Prova do TSM-063 depois das correções: 10 corridas seguidas sozinho, 10 aprovadas (64 a 80 s cada);
`correr.sh` morto a meio com a rede cortada repôs a rede; rede cortada e fuso de Berlim antes de um
teste foram repostos pela regra e o teste passou. Faltam duas corridas completas iguais, pelo Vítor
ou pelo verificador.
