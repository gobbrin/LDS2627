# Notas de release do sistema completo

**Campus Carpool · Grupo G15 · M4 · Sprint 10 · I105 · v02**  
**Data desta versão documental:** 02/12/2026.  
**Referência de código:** `develop` em `af178493e12a3cff36d82cfb381d2fe169fc9d7b`, de 30/11/2026.  
**Versão e data da publicação (I102):** Por preencher após publicação confirmada.

A referência corresponde à versão técnica `m4-v01` usada na agregação. A numeração v02 identifica este documento. A fase 2 da I111 e os trabalhos restantes da I112 da S09 continuam por integrar. Estas notas serão revistas depois dessa integração e reconciliadas com a revisão efetivamente publicada na I102.

## Funcionalidades disponíveis no código

| Fluxo | Web | Android |
| --- | --- | --- |
| F001 e F002 — Conta e viagens próprias | Registo, confirmação, sessão e perfis. Listagem, criação, alteração e indisponibilização de viagens. | Registo, sessão, perfis e gestão de viagens próprias. A confirmação pode regressar à aplicação pelo esquema de ligação suportado. |
| F003 e F008 — Pesquisa, mapas e custo | Filtros, detalhe, percurso e indicação de custo. I072, `c9bd7dd`. | Pesquisa paginada, detalhe, mapa, rota e custo indicativo. I080, `0707240`. |
| F004 — Participação | Pedido e gestão pelo condutor, com simulação de impacto antes da aceitação. I073, `55ffa3e`. | Pedido, cancelamento e decisões do condutor com simulação. I081, `29a17a7`, e ajustes em `af17849`. |
| F005 — Mensagens e avisos | Conversas, mensagens e avisos de viagem. I074, `df9120b`. | Conversas e avisos em ecrãs da comunidade. I082, `78419e4`, e ajustes em `af17849`. |
| F006 — Notificações | Caixa de notificações e atualização de pedidos via cliente SignalR. I075, `0c90cdd`. | Caixa de notificações, cliente SignalR e suporte parcial a push FCM. I083, `e260ff7`. |
| F007 e F009 — Avaliações e histórico | Histórico pessoal e avaliação de participantes. I076, `ef2c981`. | Histórico como condutor e passageiro e criação/alteração de avaliação a partir do histórico. `HistoricoScreen.kt`, integrado em `af17849`. |

Os fluxos F001/F002 assentam nas integrações I070/I071 e I078/I079. O web expõe as páginas em [`app.routes.ts`](../../frontend-web/src/app/app.routes.ts), o Android acrescenta os fluxos de comunidade em [`ComunidadeScreen.kt`](../../frontend-mobile/app/src/main/kotlin/pt/ipca/g15/campuscarpool/ui/comunidade/ComunidadeScreen.kt) e a API expõe os contratos em [`Controllers/`](../../backend/src/CampusCarpool.Api/Controllers/).

## Correções incluídas e efeitos na atualização

- `af17849` integrou documentação e testes da S09, repôs ficheiros comuns nos dois frontends e acrescentou [`pedido-estado.ts`](../../frontend-web/src/app/shared/pedido-estado.ts) no web. A CI do sistema passou a chamar os três workflows de componente e a exigir o sucesso dos três no gate final.
- A base contém alterações já incorporadas do backend em `b3a3486` e `0d5021e` (merge `9ee28bf`), incluindo bilhetes de uso único no hub, remetente de notificações e ajustes aos contratos de mensagens e mapas. A migração `20261118113310_I112_NotificacaoRemetente` está em [`Migrations/`](../../backend/src/CampusCarpool.Infrastructure/Migrations/). Atualizar o esquema em separado antes de arrancar o novo backend.
- A API usa `/api/v1` e o hub usa `/hubs/pedidos`. A API aceita autenticação por cabeçalho ou pelo parâmetro `bilhete` no hub. O cliente web ainda usa o token da sessão por `accessTokenFactory`, enquanto o Android usa `withAccessTokenProvider`. Validar separadamente o transporte, a autenticação e a reconexão dos dois clientes antes de considerar concluída a atualização em tempo real. A caixa HTTP pode ser atualizada manualmente.

## Compatibilidade e configuração

| Componente | Referência em `af17849` e instruções |
| --- | --- |
| Backend | `net10.0`, SDK `10.0.100` com `latestFeature` e SQL Server/Azure SQL. Definir `ConnectionStrings__DefaultConnection`, parâmetros JWT, origens CORS e URL de confirmação no ambiente de destino. Consultar o [manual I064](../backend/operacao/I064-MANUAL-INSTALACAO-BACKEND.md). |
| Web | Pacote `0.1.0`, Angular Core 22.2.5 e CLI 22.2.6 no lockfile. Node.js ≥24.15.0 e <25, npm ≥11 e <13. Servir o build estático com fallback para `index.html`. Definir `apiBaseUrl` HTTPS em `config.json`, terminado em `/api/v1`. |
| Android | `0.1.0`, `versionCode` 1. Android 10/API 29 mínimo, `compileSdk`/`targetSdk` 36, JDK 21, AGP 8.13.2, Kotlin 2.2.21 e wrapper Gradle 8.13. `-PcampusApiUrl` define o endereço no build e a release exige HTTPS e caminho `/api/v1/`. A assinatura e distribuição ficam **Por executar** na I102. |

## Limitações e estado de validação

- O registo pode devolver 202 antes da entrega de email. Confirmar envio e confirmação de conta com Brevo configurado. A geocodificação e o cálculo dependem do OpenRouteService. A geometria pode ser aproximada quando o fornecedor HERE está indisponível. O custo é indicativo.
- O push Android depende de configuração FCM coerente nos dois extremos, permissão em Android 13+ e validação num dispositivo. A receção em segundo plano, revogação e abertura do destino ficam **Por executar** em ambiente de publicação. Consultar a [configuração I083](../../frontend-mobile/docs/I083-configuracao-push.md).
- O registo local da I095, run 46515003387 de 30/11/2026, documenta sucesso dos três componentes e do gate em `af17849`. A instrumentação disponível no Android cobre sessão e login. A execução integral dos cenários de sistema da I098 e a validação de produção ficam **Por executar**. O workflow gera artefactos para CI. Publicação da API e web, distribuição Android e validação posterior pertencem à I102.

## Identificação da entrega publicada

**Por preencher:** tag ou versão final, SHA publicado, data/hora, locais oficiais da API, web e distribuição Android, referência da execução da I102, hashes dos artefactos e resultados das verificações pós-publicação.
