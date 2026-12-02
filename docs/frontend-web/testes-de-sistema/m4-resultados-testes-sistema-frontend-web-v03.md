# G15 — Campus Carpool
## Resultados dos testes de sistema do frontend web

| Campo | Informação |
|---|---|
| Milestone / sprint | m4 / S10 |
| Issue | I097 |
| Data do relatório | 02/12/2026 |
| Executora | Joana Francisca Pacheco Rodrigues |
| Revisor | Vítor Samuel Vieira Lopes |
| Auditor | Gil Gabriel da Cunha Leão |
| Issue / PR | [Issue #72](https://github.com/gobbrin/LDS2627/issues/72) / [PR #106](https://github.com/gobbrin/LDS2627/pull/106) |

### 1. Objetivo

Nesta issue organizei os resultados dos testes do frontend web e conferi a correspondência dos cenários de sistema com a especificação da I087. Mantive a identificação e os passos dos 105 casos previstos, para facilitar a consulta e a sua rastreabilidade.

### 2. Trabalho realizado

- Conferi os 105 identificadores ST-WEB com a especificação I087 e confirmei que não existem IDs repetidos nem em falta.
- Completei os dados de entrada dos quatro cenários negativos ST-WEB-F001-03, ST-WEB-F001-23, ST-WEB-F001-25 e ST-WEB-F002-02.
- Organizei o CSV de registo, o relatório e o script de recolha dos resultados no diretório de testes de sistema.

### 3. Resultados de referência

Usei como referência a execução automatizada de 18/11/2026, registada na documentação técnica de testes web.

| Verificação | Resultado |
|---|---|
| Testes Angular/Karma | 236 de 236 aprovados |
| Falhas na bateria automatizada | 0 |
| Cobertura de linhas | 87,69% (1 333 / 1 520) |
| Verificações de código e compilação | Concluídas na execução de referência |

Esta bateria é composta por testes unitários e de componentes. Os 105 cenários ST-WEB estão organizados na matriz, mas não têm resultados de execução individual registados nesse ficheiro.

### 4. Organização dos cenários

| Grupo | N.º de cenários |
|---|---:|
| ST-WEB-F001 | 30 |
| ST-WEB-F002 | 12 |
| ST-WEB-F003 | 8 |
| ST-WEB-F004 | 18 |
| ST-WEB-F005 | 9 |
| ST-WEB-F006 | 5 |
| ST-WEB-F007 | 8 |
| ST-WEB-F008 | 5 |
| ST-WEB-F009 | 5 |
| Transversais | 5 |
| **Total** | **105** |

O registo detalhado está no ficheiro `I097-registo-cenarios-v02.csv`. A correspondência foi conferida com `m4-especificacao-testes-sistema-frontend-web-v01.md`.

### 5. Conclusão

A execução automatizada de referência terminou sem falhas: 236 testes aprovados e 87,69% de cobertura de linhas. Nesta issue deixei os 105 cenários de sistema organizados e corrigi os dados que faltavam em quatro casos negativos. O registo separa os resultados da bateria Angular dos cenários de sistema, para não misturar verificações diferentes.

### 6. Documentos e referências

O relatório e a matriz encontram-se em `docs/frontend-web/testes-de-sistema/`. A especificação I087 e o script `scripts/s10/recolher-testes-web.py` servem de apoio à consulta.

- **Issue:** https://github.com/gobbrin/LDS2627/issues/72
- **Pull Request:** https://github.com/gobbrin/LDS2627/pull/106
- **Branch:** `test/i097-resultados-testes-sistema-web`
- **Commit documental de referência:** `6b7f3c7`

**Histórico:** as versões v01 e v02 mantêm-se como versões anteriores. A v03 atualiza apenas a redação e apresentação do relatório.
