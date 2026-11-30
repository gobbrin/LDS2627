# Resultados dos testes de sistema do frontend web

**Projeto:** Campus Carpool — Grupo G15  
**Milestone / Sprint:** m4 / S10  
**Issue:** [I097](https://github.com/gobbrin/LDS2627/issues/72)  
**Executor:** Joana Francisca Pacheco Rodrigues  
**Revisor:** Vítor Samuel Vieira Lopes  
**Auditor:** Gil Gabriel da Cunha Leão

## 1. Âmbito e versão

Este relatório reúne os resultados comunicados pelo grupo na preparação da S09 e organiza a execução dos **105 cenários** da especificação de sistema para a S10. A origem é o pacote `I087-preparacao-v01.zip`, incluído no ZIP v2 entregue pelo grupo. A cópia da evidência recebida acompanha este relatório.

**Versão executada na máquina do grupo:** cópia de trabalho usada em 18/11/2026; SHA ainda não associado à evidência recebida. **Versão da execução S10:** [commit a preencher]. **Data e hora da execução S10:** [a preencher após execução].

## 2. Resultados disponíveis

| Verificação | Resultado recebido | Limite da evidência |
|---|---|---|
| npm.cmd run check | Concluído: formatação, ESLint, testes e build | Execução local comunicada pelo grupo em 18/11/2026. |
| Angular/Karma com ChromeHeadless | 236 testes aprovados em 236 | O total de testes não equivale a 236 cenários ST executados. |
| Cobertura de linhas | 87,69% (1333/1520) | Cobertura agregada da execução recebida. |
| Build | Concluído | Aviso CommonJS do Leaflet sem bloqueio do build. |

## 3. Correspondência com os cenários

O ficheiro `I097-registo-cenarios-v01.csv` conserva o identificador, o rastreio, as precondições, os dados, os passos e o resultado esperado de cada cenário. O estado inicial «Por executar» refere-se à execução identificada da S10. Os resultados agregados recebidos não permitem atribuir aprovação individual a todos os cenários.

| Grupo de cenários | Quantidade |
|---|---|
| ST-WEB-F001 | 30 |
| ST-WEB-F002 | 12 |
| ST-WEB-F003 | 8 |
| ST-WEB-F004 | 18 |
| ST-WEB-F005 | 9 |
| ST-WEB-F006 | 5 |
| ST-WEB-F007 | 8 |
| ST-WEB-F008 | 5 |
| ST-WEB-F009 | 5 |
| ST-WEB-TR | 5 |

## 4. Procedimento de execução e recolha

Preparar duas contas de teste confirmadas, viagens e serviços conforme a secção 4 da especificação. Fixar o commit, registar o ambiente e verificar que não existem alterações locais por identificar. Os dados são de teste e devem ser recriáveis.

```powershell
cd frontend-web
npm.cmd ci
npm.cmd run check
cd ..
python scripts/s10/recolher-testes-web.py --componente web --repo . --dest evidencias/I097
```

O coletor conserva relatórios JUnit/TRX, cobertura e hashes dos ficheiros encontrados. Não corre testes nem transforma ficheiros antigos em uma nova execução. Antes de o usar, executar os comandos e guardar o respetivo terminal. Preencher no CSV o resultado observado e a evidência correspondente a cada ID. Um resultado diferente do esperado origina um desvio; um serviço indisponível origina «Bloqueado», com a causa.

## 5. Falhas e observações

As suites comunicadas pelo grupo terminaram sem testes falhados. Esta afirmação aplica-se às execuções descritas na secção 2. A cobertura dos cenários da especificação, a versão final integrada e as dependências reais serão concluídas através do registo individual da secção 3.

## 6. Conclusão

Existem resultados automáticos positivos reutilizáveis. Para fechar a I097, associar a versão e o ambiente aos relatórios, completar os 105 resultados individuais, justificar bloqueios ou defeitos e submeter a versão ao Revisor. Os ficheiros deste pacote deixam preparada essa recolha, sem alterar a evidência original.
