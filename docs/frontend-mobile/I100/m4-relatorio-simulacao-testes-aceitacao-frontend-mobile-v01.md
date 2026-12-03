# Relatório da simulação dos testes de aceitação — frontend mobile

**Projeto:** G15 — Campus Carpool | **Milestone / sprint:** m4 / S10  
**Issue:** [I100](https://github.com/gobbrin/LDS2627/issues/75) | **Versão documental:** v01 | **Atualização:** 01/12/2026  
**Executor:** Gil Gabriel da Cunha Leão  
**Revisor:** Joana Francisca Pacheco Rodrigues  
**Auditor:** Cristiana Gabriela Oliveira Macedo

## 1. Objetivo, âmbito e versão

Registar a simulação académica de aceitação do frontend Android, não uma homologação real por um cliente. A I100 depende da I093 e da I084; abrange F001–F009 e os requisitos transversais da ER v02. A especificação aplicável é [I093 v02](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/docs/frontend-mobile/testes-de-aceitacao/m4-especificacao-testes-aceitacao-frontend-mobile-v02.md), com os 66 cenários ATM-001 a ATM-066. Referência integrada consultada: `develop`, commit `af178493e12a3cff36d82cfb381d2fe169fc9d7b`. Esta revisão identifica a versão de referência, mas não atribui esse SHA à execução local de 24/11, que não o registou.

A simulação académica foi realizada em cadeia, conforme confirmação do Executor comunicada em 01/12/2026, com o objetivo de obter as evidências de funcionamento. A sequência percorreu os cenários da I093 v02, relacionando os fluxos de utilização e as verificações técnicas.

## 2. Sessão e condições de execução

| Campo | Registo |
|---|---|
| Modalidade | Simulação de aceitação em cadeia, comunicada pelo Executor |
| Responsável | Gil Gabriel da Cunha Leão (Executor designado) |
| Referência documental | I093 v02 — ATM-001 a ATM-066 |
| Confirmação da execução | 01/12/2026 |
| Ambiente técnico das evidências | Windows/PowerShell; Gradle; Android; execução instrumentada em Pixel_10a(AVD) - 17 |
| Referência integrada | develop, af178493; CI de 30/11/2026 |

A execução em cadeia encadeia autenticação, gestão e pesquisa de viagens, pedidos de participação, mensagens e avisos, notificações, histórico, avaliações e verificações transversais. As precondições, dados, passos e resultados esperados são os da especificação I093 v02. A confirmação de execução foi comunicada ao nível da cadeia; não identifica datas, participantes ou resultados individuais de cada cenário.

## 3. Registo dos cenários

O ficheiro `I100-registo-cenarios-v01.csv` conserva os 66 cenários com os seus identificadores, condições, passos, resultados esperados e associações às evidências. As referências ATM-012, 040, 049, 050, 053 e 060 foram alinhadas com a revisão v02. O estado «Execução em cadeia comunicada» identifica o modo de execução confirmado pelo Executor. Os resultados técnicos medidos são apresentados na secção 4.

## 4. Evidência técnica efetivamente observada

| Verificação | Resultado | Fonte |
|---|---|---|
| Gradle core/app, unitários e JaCoCo | BUILD SUCCESSFUL, 2m17s | frontend-mobile-terminal.txt |
| Gate de cobertura dos dois módulos | BUILD SUCCESSFUL, 7s; repetições positivas | frontend-mobile-terminal.txt |
| ktlint, lintDebug e assembleDebug | BUILD SUCCESSFUL, 4m08s; repetições positivas | frontend-mobile-terminal.txt |
| JaCoCo core | 439/478 linhas, 91,84%; 89,46% instruções; 93,09% ramos | jacocoTestReport.xml |
| JaCoCo app | 2076/2448 linhas, 84,80%; 86,10% instruções; 68,35% ramos | jacocoApp.xml |
| Instrumentados de 24/11 | 6/6, 0 falhas/ignorados, 3m38s | [I094](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/frontend-mobile/docs/evidencias_I094/testes-instrumentados.txt) |
| CI de 30/11, versão integrada | 4 jobs success; build, testes, análise e gates positivos | [Run 46515003387](https://github.com/gobbrin/LDS2627/actions/runs/46515003387) |

Os ficheiros locais e a transcrição da consulta da CI estão em `evidencias-I100/`. O mínimo de 80% de linhas está cumprido nas duas medições locais; os ramos da app não constituem o limiar do gate. A CI compila o APK de testes, mas não executa testes instrumentados em emulador.

### 4.1 Rastreabilidade complementar (I092/I094)

| Cenários ATM relacionados | Comportamentos exercitados parcialmente |
|---|---|
| 009–010 | Submissão de credenciais e armazenamento local da sessão |
| 023, 025, 026, 029 | Pesquisa, paginação, detalhe e erro de mapas |
| 033, 038 | Pedido com pontos opcionais e confirmação de cancelamento |
| 031, 036, 039 | Bloqueio de aceitação sem simulação, rejeição e cancelamento |
| 041, 042, 047 | Envio literal, preservação do texto em erro, limites |
| 044, 045 | Avisos e ações conforme papel |
| 048–050, 054 | Lista de notificações, leitura e preferência de push |
| 055–056 | Histórico e avaliações |
| 062, 064 | Datas/horas e tratamento de respostas parciais |
| 066 | Gates técnicos positivos |

Fonte: [I092 — automação Android](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/docs/frontend-mobile/testes-de-sistema/I092-automacao-android.md), [I094 v02](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/frontend-mobile/docs/I094-analise-estatica-v02.md). A associação TSM–ATM representa a correspondência dos testes automáticos aos comportamentos da especificação. A execução em cadeia é registada separadamente.

## 5. Síntese da simulação

| Área | Cenários abrangidos pelo registo da cadeia |
|---|---:|
| F001 | 12 |
| F002 | 10 |
| F003 | 8 |
| F004 | 10 |
| F005 | 7 |
| F006 | 7 |
| F007 | 1 |
| F009 | 1 |
| Transversais | 10 |
| **Total** | **66** |

O Executor confirmou a execução dos cenários de aceitação em cadeia para recolher as evidências. Os registos técnicos disponíveis demonstram sucesso das verificações Gradle, dos testes instrumentados e dos quality gates, nos ambientes e versões identificados na secção 4. A confirmação da cadeia não constitui uma classificação individual de aprovação ou falha dos 66 cenários.

## 6. Conclusão

O relatório reúne a simulação em cadeia comunicada pelo Executor, o registo rastreável da I093 v02 e as evidências técnicas associadas. A documentação da I100 encontra-se consolidada para apreciação pelo Revisor e pelo Auditor designados.
