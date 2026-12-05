# Relatório da simulação dos testes de aceitação do frontend web

**Projeto:** Campus Carpool — Grupo G15  
**Milestone / Sprint:** m4 / S10  
**Issue:** [I099](https://github.com/gobbrin/LDS2627/issues/74)  
**Executor:** Joana Francisca Pacheco Rodrigues  
**Revisor:** Cristiana Gabriela Oliveira Macedo  
**Auditor:** Gil Gabriel da Cunha Leão

## 1. Objetivo e natureza da sessão

Simular, com participantes, os **105 cenários** definidos na especificação de aceitação do frontend web. Esta atividade é uma simulação académica. A conclusão da sessão depende dos resultados observados e registados pelos participantes.

**Versão da aplicação:** [commit / pacote]. **Ambiente:** [URL / dispositivo / versão]. **Data e hora:** [a preencher na sessão].

## 2. Participantes e distribuição da sessão

| Função na simulação | Responsabilidade | Participante |
|---|---|---|
| Facilitador | Apresentar os objetivos e preparar as condições de cada cenário. | Joana Francisca Pacheco Rodrigues |
| Condutor | Criar e gerir viagens; apreciar pedidos; consultar o histórico. | [participante a identificar] |
| Passageiro | Pesquisar, pedir participação, comunicar e avaliar. | [participante a identificar] |
| Observador | Registar resultados e evidências sem orientar a resposta do participante. | [participante a identificar] |

O facilitador é o Executor designado. A presença dos restantes participantes e a data são registadas na sessão, sem confundir estes papéis com Revisor e Auditor da Issue.

## 3. Preparação dos cenários

Usar as contas e dados da secção de preparação da especificação incluída. Confirmar conectividade e disponibilidade dos serviços exigidos, isolar dados de demonstração e registar o estado inicial. Os cenários de erro devem usar as precondições descritas, sem afetar o ambiente público ou utilizadores reais.

Cada linha de `I099-registo-cenarios-v01.csv` contém os passos e o resultado esperado da especificação. Executar por ordem funcional: F001, F002, F003, F004, F005, F006, F007, F008, F009 e cenários transversais. Repor dados entre cenários incompatíveis e conservar IDs de viagens/pedidos usados na sessão.

## 4. Critérios de apreciação e registo

| Estado | Regra |
|---|---|
| Aprovado | O participante concluiu os passos e o resultado observado coincide com o esperado; evidência identificada. |
| Falhado | Existe diferença observável; descrever a diferença e associar defeito ou correção. |
| Bloqueado | Uma precondição ou dependência impediu a execução; identificar a causa. |
| Por executar | O cenário ainda não possui observação registada nesta sessão. |


Para cada cenário, conservar a captura ou registo relevante, o resultado observado, o participante, a versão e o desvio, quando exista. Registar igualmente dificuldades de utilização e pedidos de ajuda. O relatório de resultados automáticos é evidência complementar e não substitui a sessão com participantes.

## 5. Resultados e desvios

O registo de execução está preparado para os 105 cenários, sem atribuição de resultados ainda não observados. O resumo por grupo é:

| Grupo | Cenários preparados |
|---|---|
| AT-WEB-F001 | 30 |
| AT-WEB-F002 | 12 |
| AT-WEB-F003 | 8 |
| AT-WEB-F004 | 18 |
| AT-WEB-F005 | 9 |
| AT-WEB-F006 | 5 |
| AT-WEB-F007 | 8 |
| AT-WEB-F008 | 5 |
| AT-WEB-F009 | 5 |
| AT-WEB-TR | 5 |


Após a sessão, executar `python scripts/s10/validar-registo-web.py --csv docs/frontend-web/testes-de-aceitacao/I099-registo-cenarios-v01.csv --dest evidencias/I099/resumo.json`. O validador identifica campos em falta e recusa fecho com cenários pendentes, falhados ou bloqueados.

## 6. Conclusão da simulação

**Resultado da sessão:** [a preencher após execução]. **Aprovados / falhados / bloqueados:** [a obter do CSV validado]. **Desvios por resolver:** [referenciar]. **Apreciação dos participantes:** [registar].

O guião e o registo estão completos para realizar a sessão. O relatório final será concluído com os resultados efetivos, as evidências e a apreciação dos participantes, conservando a identificação de simulação académica.
