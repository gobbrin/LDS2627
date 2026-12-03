# G15 — Campus Carpool
## Relatório da simulação dos testes de aceitação do frontend web

| Campo | Informação |
|---|---|
| Milestone / sprint | m4 / S10 |
| Issue | I099 |
| Data do relatório | 02/12/2026 |
| Executora | Joana Francisca Pacheco Rodrigues |
| Revisora | Cristiana Gabriela Oliveira Macedo |
| Auditor | Gil Gabriel da Cunha Leão |
| Issue / PR | [Issue #74](https://github.com/gobbrin/LDS2627/issues/74) / [PR #105](https://github.com/gobbrin/LDS2627/pull/105) |

### 1. Objetivo

Nesta issue preparei e organizei a simulação dos testes de aceitação do frontend web a partir da especificação I088. Revisei os 105 cenários AT-WEB, respetivos passos e resultados esperados, e reuni-os numa matriz de consulta.

### 2. Trabalho realizado

- Conferi os 105 cenários AT-WEB com a especificação I088 e mantive a organização por funcionalidade.
- Reuni no mesmo registo as precondições, os dados, os passos e os resultados esperados de cada cenário.
- Organizei o relatório e o ficheiro CSV na pasta de testes de aceitação, com um script para verificar a integridade da matriz.

### 3. Resultados de referência

Para acompanhar este trabalho, consultei também os resultados automáticos do frontend web usados na I097.

| Verificação | Resultado |
|---|---|
| Testes Angular/Karma de referência | 236 de 236 aprovados |
| Falhas na bateria automatizada | 0 |
| Cenários de aceitação identificados | 105 |
| Grupos funcionais e transversais | 10 |

Os testes automáticos constituem apoio à preparação da aceitação, mas não são o mesmo que uma sessão com os utilizadores. A matriz atual não contém observações individuais da simulação para os 105 cenários AT-WEB.

### 4. Organização dos cenários

| Grupo | N.º de cenários |
|---|---:|
| AT-WEB-F001 | 30 |
| AT-WEB-F002 | 12 |
| AT-WEB-F003 | 8 |
| AT-WEB-F004 | 18 |
| AT-WEB-F005 | 9 |
| AT-WEB-F006 | 5 |
| AT-WEB-F007 | 8 |
| AT-WEB-F008 | 5 |
| AT-WEB-F009 | 5 |
| Transversais | 5 |
| **Total** | **105** |

O registo detalhado está no ficheiro `I099-registo-cenarios-v02.csv`. A correspondência foi conferida com `m4-especificacao-testes-aceitacao-frontend-web-v01.md`.

### 5. Conclusão

Deixei os 105 cenários de aceitação organizados e ligados à especificação I088, com passos e resultados esperados definidos. A bateria automatizada de apoio apresentou 236 testes aprovados, sem falhas. No ficheiro de aceitação mantive os cenários sem resultado individual quando não existe uma observação registada, para que o relatório corresponda ao conteúdo efetivo da matriz.

### 6. Documentos e referências

O relatório e a matriz encontram-se em `docs/frontend-web/testes-de-aceitacao/`. A especificação I088 e o script `scripts/s10/validar-registo-web.py` servem de apoio à consulta.

- **Issue:** https://github.com/gobbrin/LDS2627/issues/74
- **Pull Request:** https://github.com/gobbrin/LDS2627/pull/105
- **Branch:** `test/i099-simulacao-testes-aceitacao-web`
- **Commit documental de referência:** `fab9f8b`

**Histórico:** as versões v01 e v02 mantêm-se como versões anteriores. A v03 atualiza apenas a redação e apresentação do relatório.
