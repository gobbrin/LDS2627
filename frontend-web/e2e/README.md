# Testes de sistema automáticos do frontend web (I087)

Automatizam os cenários da
[especificação dos testes de sistema](../../docs/frontend-web/testes-de-sistema/m4-especificacao-testes-sistema-frontend-web-v03.md)
com Playwright, em Chrome, contra a API real. Cada teste tem o identificador do cenário no título
(`ST-WEB-F001-03 …`); um cenário com vários casos tem um teste por caso, e uma variante da
especificação tem um teste próprio («(variante, …)»). Cenários automatizados: todos os 116 da
especificação (F001-01 a 30, F002-01 a 16, F003-01 a 08, F004-01 a 20, F005-01 a 09, F006-01 a 07,
F007-01 a 09, F008-01 a 06, F009-01 a 05 e TR-01 a 06), num ficheiro por funcionalidade em `testes/`
(os transversais em `transversais.spec.ts`). Nenhum fica saltado.

## Como correr

Pré-requisitos: Node.js 24, .NET SDK 10 e Chrome. Na pasta `frontend-web/`:

```sh
npm ci
CHROME_BIN=/caminho/para/chrome npm run e2e
```

Um só comando arranca tudo e para tudo no fim:

1. o anfitrião de teste (`anfitriao/`, `dotnet run`): a API em `http://localhost:5100` e o canal
   de teste em `http://localhost:5199`;
2. o frontend: `npm run build` e o `dist` servido por `servidor-web.mjs` em `http://localhost:4200`,
   com os cabeçalhos de segurança e a CSP do README do frontend (as violações aparecem no erro padrão).

Sem `CHROME_BIN`, o Playwright usa o seu Chromium, que se instala com
`npx playwright install chromium`. Outras opções: `npm run e2e -- -g "F001-2"` (só alguns cenários),
`E2E_WORKERS=4 npm run e2e` (em paralelo, por ordem diferente), `npm run e2e:tipos` (verificação de tipos).
Os servidores nunca são reutilizados, para os testes correrem sempre sobre o código atual: se já houver
algo a responder em 5100, 5199 ou 4200, o arranque falha e é preciso parar esses processos.

## Resultados

Em `e2e/resultados/` (ignorada pelo git):

- `registo-cenarios-automatico.csv`: o registo I097 com as mesmas colunas e linhas do
  [modelo](../../docs/frontend-web/testes-de-sistema/I097-registo-cenarios-v01.csv), que não é alterado.
  Os cenários executados ficam com Estado (Passou, Falhou ou Saltado), data e hora, «Automático
  (Playwright)» e o SHA do git, com a marca «com alterações por commitar» se `frontend-web/` ou
  `backend/` tiverem alterações. Um cenário com vários casos fica com o pior resultado e só passa se
  todos os seus testes passarem como esperado (`expectedStatus`); os testes de cada cenário vêm do
  inventário versionado `e2e/inventario-testes.txt`, por isso um caso ou variante que não correu
  (filtrado ou execução interrompida) deixa-o «Saltado». A coluna «Desvio / defeito» leva os desvios declarados abaixo
  (`DESVIOS` em `relatorio-csv.ts`), mesmo quando o cenário passa, e «Por analisar» quando não passa.
- `registo-cenarios-parcial.csv`: o mesmo, mas de uma execução parcial (sem todos os testes do
  inventário: com filtro, só alguns ficheiros, ou interrompida). Nunca substitui o registo de uma
  execução completa. Os cenários sem nenhum teste na execução ficam «Por executar».
- `verificacao-completa.txt`: o veredicto de `verificacao-completa.ts`, `APROVADA` ou `REPROVADA` na
  primeira linha e os motivos a seguir. Só é aprovada a execução que acaba sem falhas, corre cada teste
  do inventário uma vez, à espera de passar e a passar (um `test.skip`, `test.fixme` ou `test.fail`
  reprova), não corre testes fora do inventário e escreve o registo completo com todos os cenários do
  modelo em «Passou». Com `E2E_EXIGIR_COMPLETA=1` (na pipeline), uma execução reprovada termina com erro.
- `relatorio-html/`: relatório do Playwright; `artefactos/`: captura de ecrã e trace dos testes que falham
  (traces só localmente; na pipeline estão desligados, porque guardam os tokens de teste).

**Inventário.** `e2e/inventario-testes.txt` lista os 184 testes («ficheiro › título»). Ao acrescentar,
mudar o nome ou retirar um teste, atualizá-lo no mesmo commit, com o comando que está no cabeçalho do
ficheiro (`--list` não arranca os servidores).

**Tokens de teste.** Os testes nunca comparam nem mostram valores de tokens: contam os emails de
confirmação (`numeroDeTokens`), abrem a ligação de confirmação com `location.assign` (o passo do
`page.goto` mostraria o token no relatório HTML) e comparam endereços sem a parte do pedido.

## Na pipeline (I095)

O job `sistema-web` de [frontend-web-ci.yml](../../.github/workflows/frontend-web-ci.yml) corre esta
suite em todos os PR e pushes para `develop` e `main` (através de `sistema-ci.yml`) e à mão
(`workflow_dispatch`). Só arranca depois de o job `frontend-web` (formatação, lint, testes unitários,
build) passar. Passos: Node.js 24, o .NET SDK do `backend/global.json`, o Chrome do runner (`CHROME_BIN`),
`npm ci`, `npm run e2e:tipos`, compilação do anfitrião num passo próprio e `npm run e2e` com 1 worker
e `E2E_EXIGIR_COMPLETA=1` (limite de 40 minutos). A compilação e o arranque do anfitrião (`cwd` do
`webServer` na configuração) correm a partir de `backend/`, para o `dotnet` usar o SDK do
`backend/global.json` e não outro instalado no runner; o passo de compilação escreve `dotnet --version`
no log. A pasta `e2e/resultados/` (CSV, veredicto, relatório HTML e capturas, sem traces) fica no
artefacto `m4-frontend-web-sistema-<sha>`, mesmo quando os testes falham.

O job não usa segredos nem chaves: o anfitrião apaga as chaves externas do ambiente e usa serviços falsos.
O `gate-sistema` de `sistema-ci.yml` reprova se o workflow web falhar, for cancelado ou saltado, e exige
também a saída `testes_sistema = sim`, que só o último passo deste job escreve, e só depois de confirmar
`APROVADA` em `verificacao-completa.txt` (sem o ficheiro, reprova). Num PR, o SHA do CSV é o
do commit de junção que o GitHub cria (`refs/pull/<n>/merge`), não o do último commit do ramo.

## O que é falso

O anfitrião parte da `AplicacaoReal` dos testes do backend: o `Program.cs` da API é o real (JwtBearer,
CORS, controllers, hub, erros `{ erro }`), mas:

- base de dados SQLite em memória, nova em cada arranque;
- email falso (`EmailDeTeste`): guarda o token de cada destinatário e pode falhar por destinatário;
- mapas falsos (OpenRouteService simulado, sem rede): coordenadas derivadas do texto, 1 km e 2 h por
  viagem direta (para uma viagem com a partida recuada uma hora continuar ativa), 2 min por troço nas
  simulações;
- linha da rota falsa no lugar da HERE (`LinhaPelosPontos.cs`): passa pelos pontos de cada viagem, pela
  ordem, com um ponto desviado a meio de cada troço, para nunca ser uma reta. Cada viagem tem a sua
  linha, que muda com as paragens; é o que permite a ST-WEB-F008-06 provar que o condutor e um terceiro
  recebem a mesma linha da mesma viagem;
- push falso; nenhuma chave real (HERE, OpenRouteService, Brevo, Firebase) é lida, mesmo que exista
  na máquina;
- **o limitador de pedidos está desligado** (especificação §4.4): cada teste cria as suas contas e a suite
  passaria os 10 pedidos por minuto do registo e do login.

O canal de teste (porta 5199, só em `localhost`) tem as operações auxiliares da especificação §4.4:
AUX-02 (`GET /tokens`), AUX-03 (`POST /ligacoes/expirar`), AUX-04 (`POST /ligacoes/recuar-reenvio`),
AUX-06 (`POST /viagens/{id}/recuar-partida`), AUX-08 (`POST /mapas/falha?utilizador=`), AUX-09
(`POST /email/falha`) e AUX-14 (`GET /contas/id?email=`), que lê o identificador de uma conta por
confirmar (ST-WEB-F005-03, caso A: a conta `NC` não inicia sessão nem tem perfil público). Nenhuma
existe na API entregue. O anfitrião fica fora de `backend/CampusCarpool.slnx`, por isso não entra no
build, nos testes nem na cobertura do backend.

O mesmo anfitrião serve os testes de sistema mobile (I092, `frontend-mobile/e2e`), que acrescentaram
`POST /api/falha?utilizador=&ativa=&modo=` (`FalhaDaApi.cs`, 01/12; modos a 02/12): a API falha em
todos os pedidos da conta indicada (AUX-13 da especificação mobile). `modo=Erro` (por omissão) responde
503 com `{ erro }` (TSM-025, TSM-062); `modo=SemCorpo` responde 503 sem corpo, para a app mostrar o
seu próprio texto (TSM-062); `modo=Ligacao` corta a ligação sem resposta, que a app vê como falta de
rede (TSM-063). Os testes web não a usam.

O AUX-13 mobile inclui também `GET /hub/registo`, `POST /hub/registo/limpar` e `GET /hub/ligou`.
O anfitrião regista os pedidos de bilhete, indicadores dos parâmetros da ligação e o fim da
inicialização do hub para a conta (TSM-051, TSM-074 e TSM-077). Os valores dos bilhetes e dos tokens
ficam fora do registo.

**AUX-08 por conta.** A falha dos mapas vale só para os pedidos feitos com a sessão da conta indicada
(`FalhaDosMapas.cs`: lê o utilizador do token com `ContaDoPedido.Ler`, partilhado com a falha da API e o
registo do hub, e responde 503 às chamadas aos mapas desse pedido). Assim
um teste com os mapas em baixo não afeta os outros, mesmo em paralelo. Os testes usam
`comMapasEmFalha(conta, …)`, que repõe sempre os mapas no fim, mesmo que um passo falhe.

**O browser nem sempre fala com a API real.** Três casos, todos declarados no registo:

- ST-WEB-F003-04, caso B («Não há viagens disponíveis neste momento.») precisa de uma pesquisa sem
  nenhuma viagem; como a base de dados é partilhada pela suite, a resposta de `GET /pesquisa/viagens` é
  trocada no browser por uma lista vazia (`page.route`). É a única resposta HTTP substituída.
- ST-WEB-F006-05 bloqueia o hub de tempo real: `page.routeWebSocket` fecha cada ligação (e o teste
  confirma que houve tentativas de ligação).
- AUX-10 (API inacessível, ST-WEB-F009-05, TR-02 e TR-05): `context.setOffline(true)` corta a rede
  do browser.

## Regras dos testes

- Cada teste prepara o seu estado: contas com email único (`<papel>-<uuid>@estg.ipp.pt`) e
  palavra-passe gerada; viagens com sufixo único (`utilitarios/`). Não dependem da ordem.
- Esperas por condição (`expect` do Playwright), nunca tempos fixos.
- Sem internet: o Chrome só resolve `localhost` (`--host-resolver-rules`); os mosaicos do
  OpenStreetMap e qualquer outro endereço externo falham logo.
- Fuso `Europe/Lisbon` e língua `pt-PT` no browser.
- Outra conta no mesmo teste: `abrirOutraPagina()` (`utilitarios/teste.ts`) abre outro contexto do
  browser (AUX-11), que fecha no fim do teste.
- Mensagens da API: quando a especificação pede «a mensagem da API», o teste lê o `erro` da resposta
  (`esperarRespostaApi`) e compara-o com o alerta do ecrã; nos erros confirma também o código HTTP
  (`esperarAlertaDaApi`): 409 nos conflitos de estado, 502 quando os mapas falham (AUX-08) ao criar ou
  alterar uma viagem, ao pedir ou ao simular um pedido, e 503 ao aceitar um pedido sem conseguir
  recalcular a rota.
- Content Security Policy: o `test` de `utilitarios/teste.ts` (usado por todos os ficheiros) junta as
  violações da CSP que o Chrome escreve na consola, em todos os contextos do teste, e faz o teste falhar
  se houver alguma.
- Tempo real (P-05, 5 segundos): `abrirComTempoReal()` (`utilitarios/pagina.ts`) abre a página e
  espera que o hub responda ao aperto de mão do SignalR; só depois a outra conta age pela API, e o
  teste espera o novo estado com um limite de 5 s.
- «Colar» texto (ST-WEB-F005-02 C, F005-07 B): `keyboard.insertText`, que respeita o `maxlength` como
  o utilizador; o `fill` muda o valor diretamente e passaria o limite.
- Notificações e mensagens são procuradas pelo nome da conta: `criarContaComNomeUnico()` dá nomes como
  «PA 1a2b3c4d».

## Limitações

- Só Chrome; Firefox, Edge e Safari (RNF-COM-01, cenários `[FP]`) ficam para outro lote.
- Os mapas falsos dão 1 km e 2 min por troço: uma simulação que muda o destino (ST-WEB-F002-13) dá a
  mesma distância da rota anterior, por isso o teste confirma que o ecrã mostra os valores da API, mas
  não distingue as duas rotas pelo número.
- **ST-WEB-F008-01 e ST-WEB-F008-06 correm com a linha falsa pelos pontos** (decisão do Vítor de
  01/12, em vez da HERE gravada). A linha real da HERE fica como **verificação manual, fora do registo
  dos cenários** (CSV I097): com a chave configurada na API local, abrir o detalhe de uma viagem com um
  passageiro aceite, com sessão do condutor e de um terceiro, e confirmar que a linha segue as estradas e
  é a mesma para os dois. A suite nunca lê nem usa uma chave real.
- ST-WEB-F008-06 compara a linha que a página recebeu da API (`geometria`), não o desenho no ecrã: o
  desenho depende do enquadramento, que se ajusta aos marcadores de cada pessoa. Confirma também que a
  linha passa pelos quatro pontos que o condutor vê.
- ST-WEB-TR-01 e TR-02 percorrem as rotas de `app.routes.ts` (6 sem sessão e 14 com sessão, com dados
  próprios); TR-02 provoca erros em 13 delas (formulários vazios, credenciais erradas, identificadores
  inexistentes, rede em baixo no histórico) e só procura as cinco palavras inglesas da especificação.
- ST-WEB-TR-04 corre num bloco com o browser em `America/New_York` (`test.use({ timezoneId })`); as
  duas viagens partem às 10:00 UTC do próximo 15 de janeiro e do próximo 15 de julho.
- A CI corre esta suite e compila o anfitrião (secção «Na pipeline»), mas o `backend-ci.yml` não: uma
  mudança no backend (por exemplo, na `AplicacaoReal` ou nos serviços falsos) que parta o anfitrião só
  é apanhada pelo job `sistema-web`, que corre no mesmo `sistema-ci.yml`.
