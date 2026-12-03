# Notas de release do sistema completo

**Campus Carpool · Grupo G15 · M4 · Sprint 10 · I105 · v02**  
**Executor:** Vítor Samuel Vieira Lopes · **Revisor:** Gil Gabriel da Cunha Leão · **Auditor:** Cristiana Gabriela Oliveira Macedo  
**Data desta versão documental:** 02/12/2026  
**Issue:** [I105 — #80](https://github.com/gobbrin/LDS2627/issues/80) · **Merge Request:** [#112](https://github.com/gobbrin/LDS2627/pull/112)

## 1. Identificação da versão

| Campo | Identificação |
| --- | --- |
| Sistema | Campus Carpool — versão técnica m4-v01 |
| Referência de código | [`af178493e12a3cff36d82cfb381d2fe169fc9d7b`](https://github.com/gobbrin/LDS2627/commit/af178493e12a3cff36d82cfb381d2fe169fc9d7b), branch `develop` |
| Data da referência técnica | 30/11/2026 |
| Backend | API v1, .NET 10; identificação da revisão pelo SHA do sistema |
| Frontend web | 0.1.0 |
| Frontend mobile | 0.1.0, versionCode 1 |
| Evidência da integração | [CampusCarpool Sistema Completo — run 46515003387](https://github.com/gobbrin/LDS2627/actions/runs/46515003387), 30/11/2026, sucesso dos três componentes e do gate global |
| Publicação — I102 | A referência desta nota é a versão técnica integrada e validada pela CI. A consulta ao repositório em 02/12/2026 não identificou uma release publicada associada à I102. |

A versão v02 identifica o documento, não uma nova versão dos executáveis. A nota [v01 de m3](m3-notas-release-v01.md) é conservada integralmente. A referência técnica descrita corresponde ao código integrado em `develop` e não certifica, por si só, a publicação externa.

A fase 2 da I111 ([#51](https://github.com/gobbrin/LDS2627/issues/51)) e os trabalhos restantes da I112 ([#53](https://github.com/gobbrin/LDS2627/issues/53)) continuam por integrar. Estas notas serão atualizadas com a versão final do código, depois dessa integração e da publicação prevista na I102.

## 2. Funcionalidades disponíveis no código

| Fluxo | Web | Android |
| --- | --- | --- |
| F001 e F002 — Conta e viagens próprias | Registo, confirmação, sessão e perfis. Listagem, criação, alteração e indisponibilização de viagens. | Registo, sessão, perfis e gestão de viagens próprias; confirmação por ligação suportada. |
| F003 e F008 — Pesquisa, mapas e custo | Filtros, detalhe, percurso e indicação de custo (I072). | Pesquisa paginada, detalhe, mapa, rota e custo indicativo (I080). |
| F004 — Participação | Pedido e gestão pelo condutor, com simulação de impacto antes da aceitação (I073). | Pedido, cancelamento e decisões do condutor com simulação (I081). |
| F005 — Mensagens e avisos | Conversas, mensagens e avisos de viagem (I074). | Conversas e avisos nos ecrãs de comunidade (I082). |
| F006 — Notificações | Caixa de notificações e cliente SignalR para atualização de pedidos (I075). | Caixa de notificações, cliente SignalR e suporte parcial a push FCM (I083). |
| F007 e F009 — Avaliações e histórico | Histórico pessoal e avaliação de participantes (I076). | Histórico como condutor e passageiro e criação/alteração de avaliação a partir do histórico (I084). |

Os fluxos F001/F002 assentam nas integrações I070/I071 e I078/I079. O web expõe as páginas em [`app.routes.ts`](../../frontend-web/src/app/app.routes.ts), o Android em [`ComunidadeScreen.kt`](../../frontend-mobile/app/src/main/kotlin/pt/ipca/g15/campuscarpool/ui/comunidade/ComunidadeScreen.kt) e a API expõe os contratos em [`Controllers/`](../../backend/src/CampusCarpool.Api/Controllers/).

## 3. Correções incluídas e efeitos na atualização

- O [MR #107](https://github.com/gobbrin/LDS2627/pull/107) integrou documentação e testes da S09, repôs ficheiros comuns nos dois frontends e acrescentou `pedido-estado.ts` no web. A CI do sistema passou a reutilizar os workflows dos três componentes e a exigir o sucesso dos três no gate final.
- As alterações do backend da I112 já integradas incluem bilhetes de uso único no hub, remetente das notificações e ajustes aos contratos de mensagens e mapas. A migração `20261118113310_I112_NotificacaoRemetente` encontra-se em [`Migrations/`](../../backend/src/CampusCarpool.Infrastructure/Migrations/). Aplicar as migrations antes do arranque da versão atualizada.
- O serviço de mapas usa **HERE como fornecedor principal e OpenRouteService como reserva**, conforme [`ServicoMapasComReserva.cs`](../../backend/src/CampusCarpool.Infrastructure/Integrations/ServicoMapasComReserva.cs). Quando HERE não está configurada, utiliza OpenRouteService. Quando HERE está configurada e falha, recorre à reserva se esta estiver configurada e houver tempo disponível no limite da operação; um resultado válido sem rota/localização não constitui falha. A geometria pode ser aproximada quando o fornecedor principal não está disponível. O custo é indicativo.
- A API usa `/api/v1` e o hub usa `/hubs/pedidos`. O backend aceita autenticação Bearer no cabeçalho ou bilhete de uso único (`?bilhete=`) no hub; não aceita `?access_token=`. Na referência técnica, o web usa `accessTokenFactory` e o Android `withAccessTokenProvider`. A autenticação do transporte, reconexão e revogação devem ser consideradas separadamente da consulta HTTP; a caixa HTTP permite atualização manual.

## 4. Compatibilidade e configuração

| Componente | Referência técnica e instruções |
| --- | --- |
| Backend | `net10.0`, SDK 10.0.100 com `latestFeature`, SQL Server/Azure SQL. Configurar `ConnectionStrings__DefaultConnection`, JWT, origens CORS e URL de confirmação. Consultar o [manual I064](../backend/operacao/I064-MANUAL-INSTALACAO-BACKEND.md). |
| Web | Pacote 0.1.0, Angular Core 22.2.5 e CLI 22.2.6 no lockfile. Node.js ≥24.15.0 e <25, npm ≥11 e <13. Servir o build estático com fallback para `index.html`; configurar `apiBaseUrl` HTTPS terminado em `/api/v1` no `config.json`. |
| Android | 0.1.0, versionCode 1, Android 10/API 29 mínimo, compileSdk/targetSdk 36, JDK 21, AGP 8.13.2, Kotlin 2.2.21 e Gradle Wrapper 8.13. Configurar `-PcampusApiUrl`; a release exige HTTPS e caminho `/api/v1/`. A distribuição externa requer assinatura apropriada. |
| Mapas | `Here:ApiKey` (principal) e `Maps:ApiKey` (reserva), configuradas no backend. Conservar os segredos fora do repositório. |
| Email e push | Serviço Brevo, configuração Firebase coerente entre backend e Android, permissão de notificações em Android 13+. |

## 5. Qualidade e limitações conhecidas

A execução integrada de 30/11/2026 está associada ao SHA indicado na secção 1. Os resultados da CI são distintos de uma simulação de aceitação com participantes ou de um teste pós-deployment.

| Verificação | Resultado da CI — run 46515003387 |
| --- | --- |
| Backend | 872 testes aprovados, zero falhas na execução com cobertura; 871 aprovados, um ignorado e zero falhas na repetição SQL Server; 98,28% de cobertura de linhas |
| Web | 233 testes aprovados, zero falhas; 97,89% de cobertura de linhas; formatação, lint e build concluídos |
| Mobile | Verificações Gradle, ktlint, Android Lint, cobertura e compilação de APK/testes instrumentados concluídas |
| Gate global | Sucesso dos três componentes |

O registo pode devolver HTTP 202 antes da entrega do email. A efetiva confirmação de conta depende do serviço de email. Mapas e rotas dependem dos fornecedores configurados. O push Android depende de FCM, permissão, sessão e estado da aplicação; a instrumentação disponível documentada na I092 abrange sessão e login. Os testes agregados e a CI não equivalem à execução integral dos cenários de sistema/aceitação nem à verificação de produção. Consultar a [I092](../frontend-mobile/testes-de-sistema/I092-automacao-android.md), a [I083](../../frontend-mobile/docs/I083-configuracao-push.md) e a [I096](../ci/m4-descricao-pipeline-sistema-completo-v01.md).

## 6. Instalação, atualização e reversão

Seguir o manual de instalação v02 (I103) e o guia de deployment v01 (I107). Conservar a versão anterior do backend, web, APK e uma cópia recuperável da base de dados; aplicar migrations no ambiente correto antes do arranque. Não usar migrations de avanço como mecanismo de reversão. Verificar `/health`, autenticação, perfil, viagens, pesquisa, pedidos, mensagens, notificações e histórico em ambos os clientes após instalação.

## 7. Referência da entrega

A versão técnica identificada nesta nota é a revisão `af178493e12a3cff36d82cfb381d2fe169fc9d7b`, com evidência no [run 46515003387](https://github.com/gobbrin/LDS2627/actions/runs/46515003387). A referência a uma publicação efetiva, aos endereços de distribuição e às verificações pós-publicação pertence à [I102 — #77](https://github.com/gobbrin/LDS2627/issues/77). Não se atribui a esta execução de CI a natureza de uma publicação externa.
