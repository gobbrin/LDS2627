# Resultados dos testes de sistema do frontend mobile

**Campus Carpool · Grupo G15 · M4 · Sprint 10 · I098 · v01**  
**Base documental e de código:** `develop` em `af17849` (30/11/2026).  
**Execução integral dos testes de sistema:** Por executar.

Este relatório descreve a revisão `af17849`. A fase 2 da I111 e os trabalhos restantes da I112 da S09 continuam por integrar. O relatório e o registo serão revistos depois dessa integração.

## Âmbito e resultado

A [especificação I091](m4-especificacao-testes-sistema-frontend-mobile-v01.md) define 66 cenários, de TSM-001 a TSM-066. O [registo por cenário](I098-registo-cenarios-v01.csv) conserva os IDs, títulos, requisitos da ficha, dados e oráculos. As referências a testes existentes indicam cobertura parcial. Cada linha permanece **Por executar** quanto à execução integral. Os campos do resultado observado, build testado, ambiente efetivo, executor, data, evidência individual e defeito ficam **Por preencher**.

| Estado integral | Cenários |
| --- | ---: |
| Por executar | 66 |
| PASS documentado | 0 |
| FAIL documentado | 0 |
| BLOCKED documentado numa execução | 0 |

O registo ainda não permite apurar falhas de sistema nem emitir uma decisão de aceitação. A matriz E1/E2 e a cobertura dos oráculos de API e de persistência estão por demonstrar.

## Evidência da S09

| Fonte local e revisão | Observação |
| --- | --- |
| Entrega M4, pasta dos testes de sistema mobile, `m4-s09-i092-evidencias-v01.md` e `logs/mobile-testes-20261201.log`, `af17849` | Gradle offline e JDK 21. O registo resume 90/90 testes no core e 145/145 na app, com 439/478 linhas (91,84 %) no core e 2080/2462 (84,48 %) na app. O log confirma a execução dos testes e verificações de cobertura, ktlint, Android Lint e montagem dos APK de depuração e de testes, com saída 0. |
| Mesma pasta, `logs/mobile-instrumentados-20261201.log`, `af17849` | A execução via `adb shell am instrument` num Pixel_9 virtual com Android 17 terminou com `OK (6 tests)`. As classes são `AndroidSessionStoreTest` e `LoginScreenTest`. A instrumentação usa testes de armazenamento da sessão e do formulário de login. |
| [Relatório I092](I092-automacao-android.md) e [evidências I094](../../../frontend-mobile/docs/evidencias_I094/) | Registos históricos com uma execução de seis testes instrumentados em Pixel_10a e relatórios JaCoCo próprios. Para `af17849`, prevalece o registo de 01/12 com SHA identificado. `ComunidadeCasosAdicionaisTest.kt` ficou fora da integração. O wrapper mantém Gradle 8.13. |
| Entrega M4, evidências I095, `logs/execucoes/pipeline-run-46515003387.log` | O registo de 30/11 para `af17849` mostra backend, web, mobile e gate com sucesso. O [workflow mobile](../../../.github/workflows/frontend-mobile-ci.yml) monta o APK de testes. Não tem um passo de instrumentação nem de execução TSM contra a API. |

O código de `af17849` contém 7 testes em `ComunidadeContratoTest` (Retrofit e MockWebServer) e 12 em `ComunidadeEcrasTest` (Compose, Robolectric e API controlada). O CSV identifica métodos presentes nesta revisão. As associações da I092 que carecem de um método correspondente ficam sem atribuição de resultado. Para TSM-066, os registos da I095 incluem provas locais de alguns bloqueios e um run negativo por falha de preparação. A prova de cada tipo de falha no workflow continua por executar.

## Comandos e pré-condições para concluir

**Por executar — repetição das verificações de suporte na revisão que vier a ser testada.** Na pasta `frontend-mobile/`, com JDK 21 e Android SDK 36. Usar `--offline` quando as dependências já estiverem disponíveis em cache.

```bash
bash gradlew --offline --console=plain :core:check :app:ktlintCheck :app:verificarCoberturaApp :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
```

**Por executar — ambiente de sistema.** Disponibilizar SQL Server de teste isolado e fornecer à API, por configuração privada, a ligação à base, JWT e parâmetros dos serviços de teste. Na pasta `backend/`, com `ConnectionStrings__DefaultConnection` já definida para essa base e com as fixtures e substitutos de Email, Mapas e Push implementados segundo AUX-01 a AUX-13:

```bash
dotnet restore CampusCarpool.slnx
dotnet ef database update --project src/CampusCarpool.Infrastructure --startup-project src/CampusCarpool.Api
ASPNETCORE_URLS=http://127.0.0.1:15100 dotnet run --no-launch-profile --project src/CampusCarpool.Api
```

Noutra consola, verificar a resposta da API antes de iniciar os casos:

```bash
curl -fsS http://127.0.0.1:15100/health
```

**Por executar — instalação da suite TSM e execução em dispositivo de teste.** Na pasta `frontend-mobile/`, com um único dispositivo físico autorizado, repetir em API 29 e na versão estável recente prevista na I091:

```bash
adb devices -l
adb shell getprop ro.build.version.sdk
adb reverse tcp:15100 tcp:15100
bash gradlew --offline --console=plain :app:connectedDebugAndroidTest -PcampusApiUrl=http://127.0.0.1:15100/api/v1/
adb reverse --remove tcp:15100
```

Na base atual, o comando de instrumentação corre apenas os testes existentes de sessão e login. Para executar os 66 TSM com este comando, é necessário implementar os casos instrumentados e os auxiliares e associar cada método ao ID da especificação. O comando para preparar/repor fixtures e os filtros de cada TSM ficam **Por preencher**, após implementação. O dispositivo físico é uma alternativa para recolha local. A matriz E1/E2 formal fica **Por executar** segundo a especificação e a configuração de testes que vier a ser aprovada. Para E2, acrescentar o arranque da API e da base de teste, fixtures, execução Android e arquivo de XML no workflow; o passo atual `assembleDebugAndroidTest` só compila.

## Arquivo e conclusão

Guardar o SHA, a versão do backend, a identificação e hash do APK, a data/hora, a versão de Android, o executor e o identificador da execução. Recolher JUnit em `core/build/test-results/test/` e `app/build/test-results/testDebugUnitTest/`, instrumentação em `app/build/outputs/androidTest-results/` e `app/build/reports/androidTests/`, JaCoCo e Lint em `build/reports/` de cada módulo. Associar por TSM os oráculos verificados, logs e capturas sanitizados e o ID e severidade dos defeitos aplicáveis. Registar o motivo de cada bloqueio e confirmar os RF/RNF com a ER/RTM aplicável.

**Conclusão:** as verificações de suporte da S09 têm evidência local para `af17849`. O relatório final da I098 fica **Por preencher** com a execução E1/E2 e a decisão de revisão e auditoria.
