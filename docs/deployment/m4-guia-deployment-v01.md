# Guia de deployment do sistema completo

**Campus Carpool · Grupo G15 · M4 · Sprint 10 · I107 · v01**  
**Base:** `develop` em `af17849` (30/11/2026).  
**Publicação em produção (I102): Por executar.**

A fase 2 da I111 e os trabalhos restantes da I112 da S09 continuam por integrar. O guia descreve os procedimentos que o código e a CI de `af17849` permitem preparar. Será revisto depois dessa integração e após recolher o procedimento efetivamente executado na I102.

## 1. Preparar e identificar a revisão

**Por executar na I102.** Registar SHA, janela, operador, destino da API, base de dados, alojamento estático, canal Android e responsáveis pela validação/reversão. Confirmar permissões e acesso ao armazenamento privado da configuração, à base de dados e à assinatura Android. Guardar a revisão, configuração e artefactos anteriores, bem como um ponto de restauro da base. Confirmar num ambiente de validação que o restauro funciona.

A [pipeline do sistema](../../.github/workflows/sistema-ci.yml) arranca em PR, em push para `develop` ou `main` e por lançamento manual. O gate exige sucesso de backend, web e mobile. O run 46515003387, arquivado nas evidências locais da I095, registou sucesso em `af17849`. A preparação de uma publicação usa o run da revisão escolhida.

| Componente | Verificações e saídas no workflow |
| --- | --- |
| [Backend](../../.github/workflows/backend-ci.yml) | Restore, build Release, formatação, pacotes vulneráveis, testes com cobertura e com SQL Server; mínimo de 80 % de linhas. `campuscarpool-backend` contém `backend/publish/`. `campuscarpool-test-evidence` contém os relatórios dos testes. TTL dos dois artefactos de sete dias. |
| [Web](../../.github/workflows/frontend-web-ci.yml) | `npm ci`, formatação, lint, Karma com cobertura e build. `m4-frontend-web-<SHA>` inclui `frontend-web/dist/` e cobertura. |
| [Android](../../.github/workflows/frontend-mobile-ci.yml) | JDK 21 e Android SDK 36. ktlint, testes JVM, verificações de 80 % de cobertura de linhas nos dois módulos, Android Lint e montagem dos APK debug e de testes. `m4-frontend-mobile-<SHA>` guarda relatórios e APK debug. |

Os workflows arquivam artefactos de CI. As operações de produção, assinatura Android e validação de sistema ficam a cargo da I102 e das issues de testes.

## 2. Configurar API e base de dados

**Por executar na I102.** Usar o runtime .NET 10 e SQL Server/Azure SQL. O [manual I064](../backend/operacao/I064-MANUAL-INSTALACAO-BACKEND.md) descreve Azure App Service e Azure SQL como referência para o backend. A I102 deve confirmar os destinos. Aplicar configuração privada no ambiente do processo da API, com `ASPNETCORE_ENVIRONMENT=Production`.

- Para o arranque, definir `ConnectionStrings__DefaultConnection` para a base alvo com ligação cifrada e certificado validado. Definir `Jwt__Key` com pelo menos 32 bytes e confirmar `Jwt__Issuer` e `Jwt__Audience`.
- Definir `Cors__Origens__0` com a origem HTTPS do frontend, sem caminho. Definir `Frontend__ConfirmUrl` com o endereço HTTPS público do web seguido de `/confirmar-conta`. Rever `EmailAcademico__Dominios__0` e configurar `Brevo__ApiKey` e `Brevo__FromEmail`.
- Configurar `Maps__ApiKey` para OpenRouteService e, se aplicável, `Here__ApiKey` para geometria. Confirmar `Custos__PrecoPorKm`. Para FCM, configurar `Firebase__ProjectId`, `Firebase__ClientEmail` e `Firebase__PrivateKey` no backend e os recursos Android do mesmo projeto, segundo a [I083](../../frontend-mobile/docs/I083-configuracao-push.md).
- No proxy, encaminhar HTTPS e o tráfego de `/hubs/pedidos`, incluindo WebSocket. Configurar `ProxyReverso__Proxies__0` ou `ProxyReverso__Redes__0` para o proxy/rede de confiança, conforme a infraestrutura. Excluir credenciais, tokens, parâmetros de autenticação e dados pessoais dos logs públicos.

O [código da infraestrutura](../../backend/src/CampusCarpool.Infrastructure/DependencyInjection/InfrastructureServiceRegistration.cs) usa SQL Server e deixa as migrações a cargo da operação. Em `backend/`, com o SDK do [`global.json`](../../backend/global.json) e EF CLI 10.0.x, gerar um script idempotente para revisão:

```bash
dotnet restore CampusCarpool.slnx
dotnet ef migrations script --idempotent \
  --project src/CampusCarpool.Infrastructure \
  --startup-project src/CampusCarpool.Api \
  --output m4-migracao.sql
```

**Por executar:** Rever e ensaiar o script sobre uma cópia representativa. Confirmar a base alvo, o estado de `__EFMigrationsHistory`, o ponto de restauro e a compatibilidade da revisão anterior com o esquema novo. Na janela autorizada, aplicar o script com o operador de base de dados e guardar o resultado e a migração aplicada. Na base de código em análise, a última migração é `20261118113310_I112_NotificacaoRemetente`.

## 3. Preparar artefactos e publicar

**Por executar na I102.** Reutilizar o artefacto de backend de um run correspondente ao SHA selecionado ou reconstruí-lo na pasta `backend/`:

```bash
dotnet publish src/CampusCarpool.Api/CampusCarpool.Api.csproj -c Release -o publish --no-restore
```

Publicar o conteúdo de `publish/` no serviço .NET, arrancar com `CampusCarpool.Api.dll` e as definições privadas da secção 2. Confirmar HTTPS antes de disponibilizar os clientes. Num serviço com slot de validação, confirmar também a associação das definições ao slot correto.

Para o web, reutilizar o build da mesma revisão ou, em `frontend-web/`, com Node.js ≥24.15.0 e <25 e npm ≥11 e <13, gerar o build:

```bash
npm ci
npm run build
```

Publicar o conteúdo de `dist/campus-carpool-web/browser/`. No destino, servir `config.json` como JSON sem cache, com `apiBaseUrl` igual ao endereço HTTPS da API seguido de `/api/v1`. Configurar fallback para `index.html` nas rotas do Angular, preservando `config.json` e os recursos estáticos. Conferir o acesso direto a `/confirmar-conta`.

Em `frontend-mobile/`, usar JDK 21, Android SDK 36 e o wrapper Gradle 8.13. Com `URL_API` igual à origem HTTPS da API de destino, sem barra final:

```bash
bash gradlew :app:assembleRelease "-PcampusApiUrl=${URL_API}/api/v1/"
```

O APK release é gerado em `app/build/outputs/apk/release/`. Assinar com a chave de distribuição já autorizada, fora do repositório, verificar a assinatura com `apksigner verify` e testar a instalação/atualização no dispositivo. Confirmar `applicationId`, certificado e `versionCode` face à versão instalada e ao canal escolhido. Publicar apenas após validação e registar hashes dos três artefactos, incluindo o APK assinado. A alteração de API no Android exige uma nova compilação. App Links HTTPS requerem a associação do domínio; confirmar o fluxo de confirmação efetivamente disponível no dispositivo.

## 4. Validar o serviço publicado

**Por executar.** Com `URL_API` e `URL_WEB` iguais às origens HTTPS publicadas:

```bash
curl -fsS "${URL_API}/health"
curl -fsS "${URL_WEB}/config.json"
curl -fsS -o /dev/null "${URL_WEB}/confirmar-conta"
```

O `/health` consulta a base de dados; resposta saudável confirma o acesso à tabela de utilizadores. Para validar a aplicação, usar contas e viagens de teste autorizadas:

1. Abrir o web e instalar a release Android. Confirmar configuração, TLS, CORS no navegador, registo e receção/abertura da confirmação por email e sessão nos dois clientes.
2. Criar uma viagem futura, pesquisá-la no outro cliente, conferir rota e custo indicativo, simular e aceitar pedido, e conferir os lugares persistidos. Confirmar mensagens, avisos e a caixa de notificações.
3. Verificar atualização e reconexão do SignalR entre duas sessões. O backend aceita bilhete de uso único no hub, enquanto o web usa `accessTokenFactory`. Confirmar a autenticação no transporte realmente negociado. Validar FCM, permissões e abertura do ecrã num Android autorizado, incluindo segundo plano.
4. Confirmar histórico e avaliações com dados preparados e registar cada oráculo, a data/hora, o SHA, a versão e hash dos artefactos, resultados, falhas e correções. Guardar evidência sanitizada e a decisão de disponibilização. Endereços finais, identificador do run, verificações e decisão ficam **Por preencher**.

## 5. Reverter e acompanhar

**Por executar na I102.** Perante falhas no arranque, acesso à base, autenticação ou fluxos essenciais, suspender a distribuição, recolher os logs e usar a janela de reversão acordada. Repor o web e a sua configuração a partir do pacote anterior. Reverter o slot/pacote da API apenas se for compatível com o esquema aplicado. Se a alteração de esquema exigir recuperação, coordenar o restauro autorizado com o operador de base de dados, considerando as escritas ocorridas desde o ponto de restauro. Manter a versão Android anterior disponível se o canal o permitir. Para instalações já atualizadas, validar a estratégia do canal e, quando necessário, distribuir uma correção assinada com `versionCode` superior. Repetir as verificações da secção 4.

**Por executar na operação inicial.** Acompanhar `/health`, erros 5xx, tempos de resposta, falhas de email, mapas, SignalR e push, bem como a conclusão automática de viagens. Identificar responsável, período de observação e registo de incidentes. Arquivar a referência da publicação e o resultado da reversão, quando aplicável. O plano executado, as decisões e as evidências finais ficam **Por preencher** após I102.

## Referências

- [Manual de instalação do backend I064](../backend/operacao/I064-MANUAL-INSTALACAO-BACKEND.md) e manual do sistema I103, consultado na revisão local `26e9e05`, `docs/I103/m4-manual-instalacao-configuracao-v01.md`, como referência de instalação e configuração.
- [README web](../../frontend-web/README.md), [README Android](../../frontend-mobile/README.md) e [descrição da pipeline](../ci/m4-descricao-pipeline-sistema-completo-v01.md).
