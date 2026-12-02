# Relatório de evidências da pipeline CI/CD do sistema completo

**Projeto:** Campus Carpool — Grupo G15  
**Milestone / Sprint:** m4 / S10  
**Issue:** [I101](https://github.com/gobbrin/LDS2627/issues/76)  
**Executor:** Cristiana Gabriela Oliveira Macedo  
**Revisor:** Joana Francisca Pacheco Rodrigues  
**Auditor:** Vítor Samuel Vieira Lopes  
**Versão:** `v02`  


## 1. Objetivo e âmbito

A I101 tem como objetivo demonstrar o funcionamento integral da pipeline CI/CD do sistema Campus Carpool, abrangendo os seguintes componentes:

- Backend;
- Frontend web;
- Frontend mobile.

A validação contempla uma execução válida da pipeline integrada e cenários de bloqueio provocados por:

- Erros de compilação;
- Falhas de testes;
- Violações de análise estática;
- Falhas dos quality gates.

Para cada execução devem ser conservados os identificadores, versões, logs, relatórios e capturas necessários à verificação dos resultados.

A I101 depende das issues I095, I096, I097 e I098. A publicação ou deployment do sistema completo não faz parte desta demonstração, sendo tratada na I102.


## 2. Configuração da pipeline

A configuração foi analisada na versão do projeto disponibilizada na branch develop: `af178493e12a3cff36d82cfb381d2fe169fc9d7b`

Foram inspecionados os seguintes ficheiros:

- `.github/workflows/sistema-ci.yml`
- `.github/workflows/backend-ci.yml`
- `.github/workflows/frontend-web-ci.yml`
- `.github/workflows/frontend-mobile-ci.yml`

### 2.1 Pipeline integrada

O workflow `sistema-ci.yml`, denominado CampusCarpool Sistema Completo, possui os seguintes gatilhos:

| Gatilho | Configuração |
| ------- | ------------ |
| Push | Branches `develop` e `main` |
| Pull request | Todos os pull requests |
| Execução manual | `workflow_dispatch` |

A pipeline executa os três workflows reutilizáveis:

- `backend-ci.yml`;
- `frontend-web-ci.yml`;
- `frontend-mobile-ci.yml`.

O job `gate-sistema` depende dos três componentes e utiliza `if: always()`.

No final, verifica os resultados dos jobs backend, web e mobile, exigindo que todos tenham o resultado `success`.

Consequentemente, se algum componente falhar, for cancelado ou apresentar um resultado diferente de `success`, o gate global não aprova a execução.

A existência desta verificação está confirmada na configuração analisada. Não foi verificado se as regras de proteção das branches no GitHub exigem obrigatoriamente o resultado deste job para permitir merges.

### 2.2 Backend

O workflow `backend-ci.yml` executa as seguintes etapas:

| Ordem | Etapa | Finalidade |
| ----- | ----- | ---------- |
| 1 | Checkout repository | Obter o código do repositório |
| 2 | Setup .NET 10 | Preparar o ambiente .NET |
| 3 | Restore | Restaurar as dependências da solução |
| 4 | Build | Compilar a solução em Release |
| 5 | Static Analysis | Verificar formatação e estilo através de dotnet format | 
| 6 | Vulnerable Packages | Detetar pacotes NuGet vulneráveis |
| 7 | Start SQL Server | Preparar SQL Server para os testes |
| 8 | Test with Coverage | Executar testes e recolher cobertura |
| 9 | Test on SQL Server | Executar novamente os testes com SQL Server |
| 10 | Quality Gate | Verificar o limiar mínimo de cobertura |
| 11 | Publish | Publicar a API | 
| 12 | Upload artifacts | Carregar o artefacto `campuscarpool-backend` |
| 13 | Upload test evidence | Carregar evidências dos testes |

O workflow define **MIN_COVERAGE** com o valor 80, exigindo uma **cobertura mínima de 80%** no quality gate.

A análise estática é realizada com:

- `dotnet format whitespace`;
- `dotnet format style`.

Ambos os comandos utilizam `--verify-no-changes`, pelo que a pipeline falha quando são detetadas alterações de formatação ou estilo necessárias.

Existe ainda uma verificação de pacotes NuGet vulneráveis.

A execução dos testes ocorre em duas etapas: uma com recolha de cobertura e outra com SQL Server real.

### 2.3 Frontend web

O workflow `frontend-web-ci.yml` executa:

| Ordem | Etapa | Finalidade |
| ----- | ----- | ---------- |
| 1 | Checkout | Obter o código |
| 2 | Setup Node.js 24 | Preparar o ambiente |
| 3 | npm ci | Instalar dependências |
| 4 | npm run format:check | Verificar formatação |
| 5 | npm run lint | Executar análise estática | 
| 6 | npm test | Executar testes automatizados |
| 7 | npm run build | Compilar o frontend web |
| 8 | Upload artifact | Guardar cobertura e ficheiros de distribuição |  

A verificação de formatação utiliza **Prettier** e a análise estática utiliza **ESLint**.

Os testes são executados com **Karma**. A configuração `karma.conf.cjs` estabelece uma **cobertura mínima de 80%** de linhas através de:

```
coverageReporter.check.global.lines: 80
```

O workflow carrega os diretórios de cobertura e distribuição mesmo quando uma etapa anterior falha, através da condição `if: always()`.

### 2.4 Frontend mobile

O workflow `frontend-mobile-ci.yml` utiliza **Java 21** e o **Gradle**.

As etapas relevantes são:

| Ordem | Etapa | Finalidade |
| ----- | ----- | ---------- |
| 1 | Checkout | Obter o código |
| 2 | Setup Java 21 | Preparar o ambiente Java |
| 3 | Setup Gradle | Preparar o ambiente Gradle |
| 4 | Instalar Android SDK | Instalar plataformas e ferramentas Android |
| 5 | Gradle checks | Executar verificações, testes e quality gates | 
| 6 | Upload artifact | Guardar relatórios e APK de debug |

O comando executado é:

```
./gradlew --console=plain :core:check :app:ktlintCheck :app:verificarCoberturaApp :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
``` 

Os controlos incluem:

- Testes e quality gate do módulo core;
- Análise estática através de ktlint;
- Verificação de cobertura JaCoCo na aplicação;
- Android Lint;
- Compilação do APK de debug;
- Compilação do APK dos testes instrumentados.

A **cobertura mínima configurada é de 80%** de linhas no core e na aplicação.

> **Limitação:** a tarefa `:app:assembleDebugAndroidTest` compila o APK dos testes instrumentados. O workflow analisado não executa esse APK num emulador ou dispositivo. Por isso, não deve ser apresentada como execução dos testes instrumentados.


## 3. Interpretação dos artefactos e resultados

A existência de um artefacto carregado pelo GitHub Actions não significa, por si só, que a pipeline tenha sido aprovada.

Os workflows web e mobile utilizam uploads com `if: always()`. O backend também possui uma etapa de recolha de evidências de testes com essa condição.

Estes mecanismos permitem conservar relatórios mesmo quando existem falhas.

No backend, as etapas **Publish** e **Upload artifacts** acontecem antes da avaliação do **gate-sistema**. Assim, pode existir um artefacto do backend mesmo quando o frontend web ou mobile falha.

Esse artefacto não deve ser interpretado como uma versão integrada aprovada.

A aprovação da pipeline completa depende sempre do resultado do **gate-sistema**.

A configuração analisada não demonstra um deployment externo do sistema completo. Essa atividade pertence à I102.


## 4. Execuções históricas identificadas

Foram preservados dois registos históricos no ficheiro:

`docs/ci/evidencias/I101-execucoes-observadas-20261202.json`

Ambos correspondem ao workflow **CampusCarpool Backend CI**, executado na branch `fix/i112-corrigir-melhorar-backend`.

| Run | SHA | Conclusão | Interpretação |
| --- | --- | --------- | ------------- |
| 44074194976 | f465b8ce312d57ead11af2954a4f32e2f1b79332 | failure | Execução histórica com falha no backend |
| 44181777615 | b3a3486a32983abe7c9b62a59cc5332d69e99bad | success | Execução histórica com sucesso no backend |

Estas execuções são úteis como registos históricos do componente backend, mas não demonstram o funcionamento integrado dos três componentes nem a aprovação do **gate-sistema**.

Também não devem ser apresentadas como execuções da revisão **af178493e12a3cff36d82cfb381d2fe169fc9d7b**, uma vez que correspondem a outros SHA.

Os motivos específicos da falha histórica devem ser confirmados através dos logs originais do run antes de serem associados a um cenário particular de bloqueio.


## 5. Matriz de cenários de validação

A matriz seguinte apresenta os cenários de validação funcional definidos para a pipeline, abrangendo os três componentes do sistema e os diferentes mecanismos de controlo. Para cada cenário é identificado o comportamento esperado quando ocorre uma falha ou quando a execução decorre sem erros.

| Identificador | Componente | Cenário | Comportamento esperado |
|---|---|---|---|
| CI-OK | Sistema completo | Execução sem alterações de ensaio | Backend, web, mobile e `gate-sistema` com sucesso |
| CI-COMP-BE | Backend | Introdução temporária de erro de compilação | Build falha e gate global falha |
| CI-COMP-WEB | Web | Introdução temporária de erro de compilação | Build web falha e gate global falha |
| CI-COMP-MOB | Mobile | Introdução temporária de erro de compilação Kotlin/Gradle | Compilação mobile falha e gate global falha |
| CI-TEST-BE | Backend | Introdução temporária de falha num teste determinístico | Testes backend falham e gate global falha |
| CI-TEST-WEB | Web | Introdução temporária de falha num teste | `npm test` falha e gate global falha |
| CI-TEST-MOB | Mobile | Introdução temporária de falha num teste unitário | Tarefa de testes mobile falha e gate global falha |
| CI-STATIC-BE | Backend | Introdução de violação detetável por `dotnet format` | Análise estática falha e gate global falha |
| CI-STATIC-WEB | Web | Introdução de violação detetável por Prettier ou ESLint | Formatação ou lint falha e gate global falha |
| CI-STATIC-MOB | Mobile | Introdução de violação detetável por ktlint ou Android Lint | Análise estática falha e gate global falha |
| CI-QG-BE | Backend | Aumento temporário do limiar `MIN_COVERAGE` acima de 100% | Quality Gate falha e gate global falha |
| CI-QG-WEB | Web | Aumento temporário do limiar de linhas do Karma acima de 100% | Verificação de cobertura falha e gate global falha |
| CI-QG-MOB | Mobile | Aumento temporário do limiar JaCoCo da aplicação acima de 100% | Verificação de cobertura falha e gate global falha |

### 5.1 Interpretação dos cenários

Os cenários apresentados permitem identificar os comportamentos que a pipeline deve assegurar durante a validação funcional.

Na execução válida, os três componentes devem concluir com sucesso, permitindo a aprovação do `gate-sistema`.

Nos cenários negativos, a falha do componente correspondente deve impedir a aprovação global, assegurando que uma execução com erros não seja considerada válida.

A matriz abrange os quatro tipos de controlo definidos na I101 nos três componentes do sistema.


## 6. Recolha de evidências

O script `scripts/ci/recolher-ci.py` permite recolher metadados de uma execução do GitHub Actions, incluindo:

- Dados gerais do run;
- Jobs executados;
- Artefactos associados;
- Estado e conclusão;
- Identificação da revisão executada.

Exemplo de utilização em CMD:

```cmd
python scripts/ci/recolher-ci.py --repo gobbrin/LDS2627 --run 44181777615 --dest docs/ci/evidencias/CI-OK
```

O destino tem de ser uma pasta nova.

O script não inicia workflows nem descarrega logs. A recolha dos metadados deve ser complementada com a conservação manual dos logs, relatórios e capturas relevantes.

Sempre que sejam realizadas execuções de validação, devem ser conservados os seguintes elementos:

- Identificador e URL da execução;
- SHA e branch;
- Resultado de cada componente;
- Resultado do `gate-sistema`;
- Logs da etapa relevante;
- Relatórios de testes e cobertura;
- Capturas do resumo da execução;
- Diff ou commit da alteração temporária, nos cenários negativos.

Os artefactos do GitHub Actions têm retenção limitada, pelo que devem ser descarregados e arquivados antes de expirarem.

Não devem ser incluídos tokens, passwords, secrets, ficheiros `.env` ou outras credenciais nas evidências.


## 7. Critérios de conclusão

A configuração da pipeline contempla os seguintes mecanismos de controlo:

- A pipeline integrada contempla backend, frontend web e frontend mobile;
- O gate global verifica o resultado dos três componentes;
- A configuração prevê que os erros de compilação impeçam a aprovação global;
- A configuração prevê que as falhas de testes impeçam a aprovação global;
- A configuração prevê que as violações de análise estática impeçam a aprovação global;
- A configuração prevê que os quality gates impeçam a aprovação global quando os critérios de cobertura não são cumpridos;
- Os mecanismos de recolha permitem conservar metadados e artefactos das execuções.

A entrega deve ainda conservar os registos e documentos necessários à rastreabilidade, incluindo a versão v01 do relatório, o relatório de revisão e a checklist de auditoria.


## 8. Conclusão

A configuração da pipeline integrada foi analisada com base nos workflows existentes na revisão `af178493e12a3cff36d82cfb381d2fe169fc9d7b`.

Foram identificados os mecanismos de execução do backend, frontend web e frontend mobile, bem como o funcionamento do gate global e dos respetivos controlos de qualidade.

Os dois registos históricos do backend foram preservados, permitindo consultar uma execução com conclusão `success` e outra com conclusão `failure`.

A configuração analisada contempla mecanismos destinados a impedir a aprovação global perante falhas de compilação, testes, análise estática ou quality gates. Os cenários apresentados na matriz identificam os comportamentos esperados para a validação destes mecanismos.

A conclusão documental da I101 depende da integração deste relatório na estrutura de entrega, da conservação da versão v01 e dos restantes elementos de revisão e auditoria exigidos pelo processo do grupo.