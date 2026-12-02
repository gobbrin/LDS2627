# Manual de instalação e configuração do sistema completo

**Projeto:** G15 — Campus Carpool | **Milestone / sprint:** m4 / S10  
**Issue:** [I103](https://github.com/gobbrin/LDS2627/issues/78) | **Versão:** v02 | **Atualização:** 01/12/2026  
**Executor:** Gil Gabriel da Cunha Leão  
**Revisor:** Vítor Samuel Vieira Lopes  
**Auditor:** Cristiana Gabriela Oliveira Macedo

## 1. Objetivo e versão de referência

Permitir a instalação e execução autónoma do sistema completo, com base na versão integrada de `develop` no commit [af178493](https://github.com/gobbrin/LDS2627/commit/af178493e12a3cff36d82cfb381d2fe169fc9d7b). A versão v01 de m3 é conservada no arquivo cumulativo; a v02 acrescenta os dois frontends e o procedimento de defesa local. As instruções aplicam-se ao sistema integrado na versão de referência.

A instalação recomendada para cada aluno usa Visual Studio (backend), SQL Server LocalDB, PowerShell (web) e Android Studio com emulador. Cada computador tem a sua própria BD e segredo JWT. Os frontends utilizam o mesmo backend da instalação. O ambiente local é independente de Azure SQL/App Service, mas a integração real com serviços externos exige Internet e credenciais autorizadas.

## 2. Pré-requisitos

| Componente | Versão ou ferramenta |
|---|---|
| Windows | Visual Studio compatível com .NET 10 e soluções SLNX; workload ASP.NET e desenvolvimento Web; SQL Server Express LocalDB |
| Backend | SDK .NET 10.0.100 ou feature band 10.0.x compatível (`global.json`: latestFeature); EF Core e dotnet-ef 10.0.x |
| Base de dados | SQL Server LocalDB (`MSSQLLocalDB`); SQL Server local alternativo |
| Frontend web | Node.js >=24.15.0 e <25; npm >=11 e <13 (packageManager npm 11.9.0); Angular 22.2, conforme lockfile |
| Frontend mobile | Android Studio compatível com AGP 8.13.2; JDK 21; Gradle Wrapper 8.13; Kotlin 2.2.21; SDK 36; Build Tools 35.0.0; Platform Tools; emulador Android API >=29 |
| Outras | Git, PowerShell, Chrome para testes web; acesso à Internet na preparação e para serviços externos reais |

Instalar através do Visual Studio Installer e Android Studio SDK Manager. Ativar virtualização de hardware, caso necessário para o emulador. Não instalar globalmente outra versão de Gradle: usar `gradlew.bat`. A primeira obtenção de dependências necessita de Internet; preservar os lockfiles e as versões do projeto.

## 3. Obter e identificar o código

```powershell
git clone https://github.com/gobbrin/LDS2627.git
cd LDS2627
git switch develop
git rev-parse HEAD
git status --short
```

Para reproduzir exatamente a versão aqui analisada, numa cópia limpa e sem alterações locais, usar `git switch --detach af178493e12a3cff36d82cfb381d2fe169fc9d7b`. Para uma entrega posterior aprovada, substituir pelo SHA efetivamente entregue. Não executar os comandos em versões misturadas de API e frontend. As pastas do repositório equivalem a `04.12-backend/m4-v01`, `04.14-frontend-web/m4-v01` e `04.15-frontend-mobile/m4-v01` da entrega cumulativa.

## 4. Configurar a base de dados e o backend (primeira instalação)

### 4.1 LocalDB independente

Confirmar a instalação e iniciar a instância, se necessário:

```powershell
sqllocaldb info
sqllocaldb start MSSQLLocalDB
cd backend
dotnet --list-sdks
dotnet restore CampusCarpool.slnx
```

O `appsettings.json` versionado usa `(localdb)\MSSQLLocalDB`, BD `CampusCarpoolDb`. Para isolar a defesa de outra BD local e substituir qualquer ligação Azure guardada anteriormente, configurar uma BD com nome `CampusCarpoolDefesa` em User Secrets. Se houver variáveis de ambiente que sobreponham esta ligação, removê-las ou corrigi-las antes de arrancar o Visual Studio. Não usar uma ligação SQL de produção.

```powershell
$api = 'src/CampusCarpool.Api'
$ligacao = 'Server=(localdb)\MSSQLLocalDB;Database=CampusCarpoolDefesa;Trusted_Connection=True;TrustServerCertificate=True;'
dotnet user-secrets set 'ConnectionStrings:DefaultConnection' $ligacao --project $api
$bytes = New-Object byte[] 48
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$rng.Dispose()
dotnet user-secrets set 'Jwt:Key' ([Convert]::ToBase64String($bytes)) --project $api
dotnet user-secrets set 'Frontend:ConfirmUrl' 'http://localhost:4200/confirmar-conta' --project $api
dotnet user-secrets set 'Cors:Origens:0' 'http://localhost:4200' --project $api
```

Gerar a chave JWT apenas na primeira configuração (ou quando pretender invalidar sessões). Não partilhar a chave entre instalações. A configuração de desenvolvimento é local ao utilizador Windows. O `appsettings.json` não contém chaves; as variáveis de ambiente têm precedência. Não guardar `secrets.json`, palavras-passe, tokens nem credenciais em Git. Caso não haja LocalDB, instalar SQL Server Express local e definir a ligação da instância escolhida, conservando a mesma base dedicada.

### 4.2 Migrations

```powershell
dotnet tool list --global
# Se dotnet-ef ainda não estiver instalado:
dotnet tool install --global dotnet-ef --version '10.0.*'
dotnet ef --version
$env:ASPNETCORE_ENVIRONMENT = 'Development'
dotnet ef database update --project src/CampusCarpool.Infrastructure --startup-project src/CampusCarpool.Api
dotnet ef migrations list --project src/CampusCarpool.Infrastructure --startup-project src/CampusCarpool.Api
```

A API não aplica migrations ao arrancar. Confirmar no SQL Server Object Explorer do Visual Studio que a base é `CampusCarpoolDefesa`, na instância local e que existe `__EFMigrationsHistory`. Não apagar uma BD existente nem aplicar migrations numa base partilhada sem verificar o alvo e preservar uma cópia. Para rever SQL de migração, usar `dotnet ef migrations script --idempotent` com os mesmos projetos.

### 4.3 Serviços externos (apenas valores privados)

| Configuração | Finalidade / comportamento sem serviço |
|---|---|
| `Jwt:Key`, `Jwt:Issuer`, `Jwt:Audience` | JWT; chave aleatória >=32 bytes, emissor CampusCarpool, audiência CampusCarpool.Clients |
| `EmailAcademico:Dominios` | Domínios autorizados; por defeito estg.ipp.pt |
| `Brevo:ApiKey`, `Brevo:FromEmail`, `Brevo:FromName` | Email de confirmação; sem configuração real, entrega de email não confirmada; registo 202 pode deixar conta pendente |
| `Maps:ApiKey` | OpenRouteService: geocodificação, distâncias, duração e ordem dos pontos; sem chave podem ocorrer respostas 503 |
| `Here:ApiKey` | Geometria HERE Routing v8; sem ela, geometria aproximada pode ser devolvida |
| `Firebase:ProjectId`, `Firebase:ClientEmail`, `Firebase:PrivateKey` | Push FCM; sem configuração, push real não comprovado; caixa de notificações e SignalR são independentes do FCM |
| `Frontend:ConfirmUrl`, `Cors:Origens` | URL de confirmação e origens web autorizadas |

Para cada serviço, usar a conta de teste autorizada e definir os valores através de `dotnet user-secrets set 'Nome:Chave' 'VALOR_PRIVADO' --project $api` ou variável de ambiente equivalente, sem os publicar em terminal partilhado. Para Firebase, configurar o projeto Android `pt.ipca.g15.campuscarpool` e os recursos cliente autorizados segundo [I083](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/frontend-mobile/docs/I083-configuracao-push.md). Nunca incluir chaves privadas de conta de serviço no APK. No Android 13+, conceder permissão de notificações se pretender testar FCM. O sistema não prevê funcionamento offline ou um substituto local de mapas em produção (RR-09); falhas de serviços devem ser comunicadas e registadas.

## 5. Executar o backend no Visual Studio

1. Abrir `backend/CampusCarpool.slnx` no Visual Studio e selecionar `CampusCarpool.Api` como projeto de arranque.
2. Escolher o perfil **http**, que define `ASPNETCORE_ENVIRONMENT=Development` e `applicationUrl=http://localhost:5100`. Não escolher um perfil IIS Express com outra porta. Carregar no botão Run (F5 ou Ctrl+F5).
3. Aguardar o arranque e verificar o endereço no browser ou PowerShell.

```powershell
Invoke-WebRequest http://127.0.0.1:5100/health
```

Esperado: resposta saudável. Confirmar separadamente a ligação à BD por um fluxo autenticado e pelo SQL Server Object Explorer; um health check saudável, por si só, não valida todos os endpoints. A API REST usa `/api/v1` e SignalR `/hubs/pedidos`, com os mecanismos de autenticação do código atual. Manter a janela do Visual Studio aberta. Alternativa CLI: `dotnet run --project src/CampusCarpool.Api --launch-profile http` a partir de `backend/`.

## 6. Executar o frontend web pelo PowerShell

Noutra janela, na raiz do repositório:

```powershell
cd frontend-web
node --version
npm.cmd --version
npm.cmd ci
npm.cmd start
```

Abrir `http://localhost:4200`. O ficheiro `public/config.json` já aponta para `http://localhost:5100/api/v1` na revisão consultada. Conferir antes de executar; se tiver sido alterado localmente, ajustar apenas esse ambiente e não publicar a configuração pessoal.

```json
{ "apiBaseUrl": "http://localhost:5100/api/v1" }
```

Não é necessário que o emulador abra o Angular: o Android comunica com a API. A configuração web é dinâmica; HTTP é admissível apenas nos endereços locais aceites pelo cliente. Em publicação, utilizar HTTPS, configurar a origem CORS exata e publicar a pasta que contém `index.html`, com fallback para as rotas Angular. Não utilizar `--host 0.0.0.0` desnecessariamente. No arranque seguinte, basta `npm.cmd start` se as dependências não mudaram.

## 7. Executar o frontend mobile no Android Studio

Abrir a pasta `frontend-mobile`, não a raiz do repositório. Em Settings > Build, Execution, Deployment > Build Tools > Gradle escolher JDK 21 (JBR compatível). Em SDK Manager instalar Android SDK Platform 36, Build Tools e Platform Tools. No Device Manager criar um AVD Android >= API 29; para push real, escolher imagem com serviços Google compatíveis. Aguardar Gradle Sync.

A revisão consultada usa Azure por defeito no build Android. Para que o botão Run utilize a API local, definir `CAMPUS_API_URL` no ambiente do processo Android Studio e reiniciar completamente a IDE. Não deixar esta configuração ativa quando se pretende produzir um APK de produção.

```powershell
# Executar antes de abrir o Android Studio a partir desta consola:
$env:CAMPUS_API_URL = 'http://10.0.2.2:5100/api/v1/'
# Ajustar o caminho de instalação se necessário:
& 'C:\Program Files\Android\Android Studio\bin\studio64.exe'
```

Fechar todas as instâncias anteriores antes de lançar; confirmar que a propriedade Gradle `campusApiUrl` não sobrepõe a variável. Selecionar `debug`, o emulador e Run. Alternativa reproduzível na pasta `frontend-mobile`, com AVD ligado:

```powershell
.\gradlew.bat --version
adb devices
.\gradlew.bat :app:assembleDebug :app:installDebug '-PcampusApiUrl=http://10.0.2.2:5100/api/v1/'
```

No Chrome do emulador, testar `http://10.0.2.2:5100/health`; este IP representa o loopback do computador anfitrião. Dentro do emulador, `localhost` e `127.0.0.1` representam o próprio Android. A URL da API termina em `/api/v1/`. Não necessita de abrir portas no router nem usar o IP da rede Wi-Fi. Para dispositivo físico por USB, ativar depuração USB, autorizar o computador e executar `adb reverse tcp:5100 tcp:5100`; recompilar debug com `http://127.0.0.1:5100/api/v1/`. Release exige HTTPS e não admite HTTP LAN. A alteração de URL exige recompilação/reinstalação; uma sessão de outro backend deve ser descartada.

## 8. Preparar contas e demonstrar a integração

Usar contas académicas de teste distintas e autorizadas (condutor e passageiro). A versão do repositório não contém contas automáticas nem palavras-passe embutidas. Registar e confirmar por email real, ou usar contas previamente preparadas num ambiente de teste autorizado. Se o email não for entregue, verificar Brevo e o log do trabalhador; não confundir o 202 de registo com confirmação. No Android, o ecrã de confirmação permite colar o token/ligação recebido; a ligação web por defeito não é um App Link Android.

1. Iniciar sessão no web como condutor e no mobile como passageiro.
2. Criar uma viagem futura, com origem/destino reconhecidos pelos serviços de mapas e capacidade conhecida.
3. Pesquisar no Android e pedir participação. Verificar estado Pendente e capacidade não alterada; no web, simular percurso e aceitar manualmente. Confirmar estado e lugares nos dois clientes.
4. Abrir perfil público do outro utilizador e iniciar conversa. Enviar mensagem e confirmar consulta e notificação no outro cliente; testar SignalR sem confundir notificação interna com FCM.
5. Consultar viagens, histórico e avaliações. Preparar previamente dados de teste que satisfaçam as condições reais do backend para uma viagem concluída. Testar erros de validação e falhas controladas de rede/mapas em ambiente isolado.
6. Terminar sessão e confirmar que a zona autenticada deixa de estar acessível.

Cada aluno deve utilizar a sua própria instalação e dados. Não usar a BD de outro aluno. Não alterar regras de negócio nem manipular estados de produção para facilitar uma demonstração. Os testes formais seguem I085/I086/I088 e I090/I091/I093.

## 9. Verificações técnicas e qualidade

Backend, a partir de `backend/`:

```powershell
dotnet restore CampusCarpool.slnx
dotnet build CampusCarpool.slnx -c Release --no-restore
dotnet test CampusCarpool.slnx -c Release --no-build --settings coverage.runsettings --collect:'XPlat Code Coverage' --logger 'trx;LogFileName=test-results.trx'
dotnet format whitespace CampusCarpool.slnx --verify-no-changes
dotnet format style CampusCarpool.slnx --verify-no-changes
```

Para testes de integração SQL Server, configurar `CAMPUSCARPOOL_TESTES_SQLSERVER` com uma instância de teste dedicada autorizada (ver [I064](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/docs/backend/operacao/I064-MANUAL-INSTALACAO-BACKEND.md)); nunca apontar para a BD Azure real. Os testes dependentes de SQL podem ser ignorados se não estiver configurada. Consultar `TestResults/` e `coverage.cobertura.xml`.

Frontend web, a partir de `frontend-web/`:

```powershell
npm.cmd ci
npm.cmd run format:check
npm.cmd run lint
npm.cmd test
npm.cmd run build
```

`npm.cmd run check` agrega as quatro últimas verificações. Usar a versão de Node prevista; não executar `npm audit fix --force` sem revisão. Conferir a cobertura de linhas e os relatórios Karma. O build estático fica no diretório indicado por Angular.

Frontend mobile, a partir de `frontend-mobile/`:

```powershell
.\gradlew.bat :core:test :core:jacocoTestReport :app:testDebugUnitTest :app:jacocoApp
.\gradlew.bat :core:jacocoTestCoverageVerification :app:verificarCoberturaApp
.\gradlew.bat :core:ktlintCheck :app:ktlintCheck :app:lintDebug :app:assembleDebug
.\gradlew.bat :app:assembleDebugAndroidTest
adb devices
.\gradlew.bat :app:connectedDebugAndroidTest
```

Cobertura mínima de linhas: 80% em core e app. Relatórios JaCoCo em `core/build/reports/jacoco/test/` e `app/build/reports/jacoco/jacocoApp/`. Os testes instrumentados exigem dispositivo ligado; compilar o APK de testes não significa executá-los. A pipeline de sistema completo usa os workflows em `.github/workflows/` e exige sucesso dos três componentes. Não contornar os quality gates.

## 10. Resolução de problemas

| Sintoma | Verificação e resolução |
|---|---|
| API não arranca | Confirmar .NET 10, perfil http, `Jwt:Key` e ligação LocalDB; verificar mensagens do Visual Studio |
| Porta 5100/4200 em uso | `Get-NetTCPConnection -LocalPort 5100 -State Listen` (repetir para 4200); parar apenas o processo próprio ou ajustar todos os endereços de forma coerente |
| /health saudável mas operação falha | Conferir endpoint, autorização, contrato JSON, migrations e logs; health não valida todos os fluxos |
| Web dá erro de CORS | Conferir `http://localhost:4200` na lista CORS e `public/config.json` |
| Android não liga | Testar 10.0.2.2:5100/health no AVD; conferir URL embutida, debug e sessão; não usar localhost dentro do AVD |
| Android apresenta erro de interpretação | Confirmar que backend e frontends são do mesmo SHA; comparar JSON do endpoint e contrato; não apagar BD antes do diagnóstico |
| Gradle usa Java incompatível | Selecionar JDK 21 no IDE e confirmar `gradlew --version`; não usar Java 13/25 |
| Emulador não encontrado | Iniciar AVD e executar `adb devices` |
| Origem/destino não encontrados ou 503 | Conferir localização, Internet e `Maps:ApiKey`; HERE apenas afeta geometria; não simular sucesso de serviço indisponível |
| Email não chega / push não chega | Conferir serviço e credenciais; observar logs e permissões; distinguir caixa interna de FCM |
| Node EBADENGINE | Selecionar Node da série 24.15+; reinstalar dependências com lockfile |

## 11. Encerramento, dados e arranque seguinte

Terminar a aplicação mobile e o frontend web (`Ctrl+C`), parar a execução do backend no Visual Studio (Shift+F5). A BD LocalDB persiste. Não executar `DROP DATABASE` para reiniciar a defesa; para backup, utilizar ferramentas SQL Server autorizadas e confirmar a BD alvo; guardar cópia fora do repositório e proteger dados/credenciais. Na próxima sessão iniciar backend, web e AVD pela mesma ordem. Não é necessário recriar a BD ou regenerar o JWT a cada arranque.

## 12. Verificação da instalação e referência técnica

A configuração do sistema foi conferida com os ficheiros de projeto e de execução do commit de referência: `global.json`, `launchSettings.json`, `appsettings.json`, `frontend-web/package.json`, `frontend-web/public/config.json`, `frontend-mobile/app/build.gradle.kts` e README mobile.

A [pipeline de sistema completo de 30/11/2026](https://github.com/gobbrin/LDS2627/actions/runs/46515003387) apresenta sucesso nos três componentes e no quality gate global. Os procedimentos das secções anteriores incluem as verificações de instalação, conectividade, autenticação, integração funcional e execução de testes.

## 13. Referências

- [I064 — manual backend](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/docs/backend/operacao/I064-MANUAL-INSTALACAO-BACKEND.md)
- [Configuração backend](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/backend/src/CampusCarpool.Api/appsettings.json) e [perfil de lançamento](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/backend/src/CampusCarpool.Api/Properties/launchSettings.json)
- [Web package.json](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/frontend-web/package.json) e [configuração dinâmica](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/frontend-web/public/config.json)
- [Mobile README](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/frontend-mobile/README.md), [Gradle](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/frontend-mobile/app/build.gradle.kts) e [I083](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/frontend-mobile/docs/I083-configuracao-push.md)
- [I096 — pipeline](https://github.com/gobbrin/LDS2627/blob/af178493e12a3cff36d82cfb381d2fe169fc9d7b/docs/ci/m4-descricao-pipeline-sistema-completo-v01.md)
