# I087 — Registo suplementar de validação local — v01

**Data dos resultados comunicados:** 18/11/2026  
**Origem:** saídas PowerShell enviadas pelo grupo nesta conversa.  
**Natureza:** atualização documental; não substitui logs/relatórios anexados nem revisão ou auditoria formal.

## Testes web observados
- `npm.cmd run check`: sequência terminada após Prettier, ESLint, Angular/Karma e compilação.
- Angular/Karma (ChromeHeadless): **236/236 testes aprovados**.
- Cobertura de linhas web: **87,69% (1333/1520)**.
- Compilação Angular concluída; permaneceu apenas um aviso não bloqueante relativo ao pacote CommonJS `leaflet`.

**Limite da evidência:** os testes automatizados locais não são, por si só, uma execução fim-a-fim de todos os fluxos com serviços externos.

## Rastreabilidade e limitações
- Estes resultados referem-se à cópia de trabalho local do utilizador, não necessariamente ao commit ou patch original incluído neste ZIP.
- Esta atualização não modifica `alteracoes.patch` nem outros ficheiros técnicos. As modificações feitas pelo `ktlintFormat` na máquina do utilizador não estavam disponíveis para exportação nesta conversa.
- Para formalização, associar os logs, o commit SHA, a branch, a referência da PR e a validação dos responsáveis.
- **Versão documental:** `v01`. **Merge Request:** [referência do MR a inserir].
