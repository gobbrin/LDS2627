# Campus Carpool — frontend web

Grupo G15 · LDS2627 · m4 · Sprints 07 a 09 (I069 a I076) · contrato da API v06 (I112) ·
versão 0.1.0.

Angular 22 com configuração em execução, cliente HTTP, sessão JWT, interceptores, guardas,
páginas carregadas de forma diferida e interface pt-PT. Funcionalidades: F001 (registo,
confirmação, sessão, perfis), F002 (viagens do condutor, com pré-visualização da nova rota e
conclusão), F003 (pesquisa e detalhe com mapa e passageiros aceites), F004 (pedidos,
simulações e decisões), F005 (mensagens 1 para 1 e avisos), F006 (notificações e tempo real
por SignalR), F007 (avaliações) e F009 (histórico). Onde está cada coisa:
[guia do código](../docs/frontend-web/arquitetura/GUIA-DO-CODIGO.md).

## Instalar e executar

Pré-requisitos: Node.js 24.15 ou superior da série 24, npm 11 ou 12 e Chrome/Chromium
para os testes. As versões concretas das dependências estão no `package-lock.json`.

A partir da raiz do repositório:

```sh
cd frontend-web
npm ci
npm start
```

Abrir `http://localhost:4200`. Para usar a API local, iniciar separadamente o backend
seguindo [o manual de instalação](../docs/backend/operacao/I064-MANUAL-INSTALACAO-BACKEND.md).
Não são incluídas credenciais nem contas de demonstração. É necessária uma conta
académica já confirmada para validar o percurso autenticado.

## Escolher o backend sem alterar código

Editar apenas `public/config.json`, antes ou depois da compilação:

```json
{ "apiBaseUrl": "http://localhost:5100/api/v1" }
```

Para o ambiente público documentado no backend:

```json
{
  "apiBaseUrl": "https://campuscarpool-api-g15-ase2b6g6cbabf7d7.germanywestcentral-01.azurewebsites.net/api/v1"
}
```

O ficheiro é carregado com `cache: no-store` antes do arranque. Depois de `npm run
build`, editar `dist/campus-carpool-web/browser/config.json` permite mudar o destino
sem recompilar. Recarregar a página após a alteração. A configuração é pública:
**nunca colocar chaves, passwords ou tokens neste ficheiro**.

O endereço tem de terminar em `/api/v1`. HTTPS é obrigatório, exceto para localhost,
127.0.0.1 e ::1. A API deve autorizar a origem exata do frontend em `Cors:Origens`
(por exemplo `http://localhost:4200`). A origem inclui esquema, host e porta.
O frontend não desativa CORS nem ignora certificados inválidos. Uma página HTTPS
não deve chamar uma API HTTP.

## Sessão e contratos utilizados

Todos os pedidos vão para `{apiBaseUrl}/…` (API v06). A tabela completa (rota, página,
serviço, endpoints, RF) está no [guia do código §2](../docs/frontend-web/arquitetura/GUIA-DO-CODIGO.md#2-rota--página--serviço--endpoints--rf).

| Funcionalidade              | Endpoints usados                                                                                                                                                                                         |
| --------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| F001 autenticação           | `POST autenticacao/registo` (202), `confirmar` (204), `reenviar-confirmacao` (202), `login`, `logout` (sem corpo, 204), `GET autenticacao/me`, `POST autenticacao/bilhete-hub`                           |
| F001 perfis                 | `GET/PUT utilizadores/me`, `POST/DELETE utilizadores/me/ligacoes`, `GET utilizadores/{id}`                                                                                                               |
| F002 viagens                | `POST viagens`, `GET viagens/minhas?pagina=&tamanho=`, `GET viagens/{id}`, `PUT viagens/{id}`, `POST viagens/{id}/simular-alteracao`, `POST viagens/{id}/indisponibilizar`, `POST viagens/{id}/concluir` |
| F003 e F008 pesquisa e rota | `GET pesquisa/viagens`, `GET rotas/viagens/{id}`, `GET viagens/{id}/passageiros`                                                                                                                         |
| F004 participações          | `POST viagens/{id}/simular-pedido`, `POST pedidos`, `GET viagens/{id}/pedidos`, `POST viagens/{id}/simulacao`, `POST participacoes/{id}/{aceitar,rejeitar,cancelar}` (sem corpo)                         |
| F005 comunicação            | `GET mensagens/conversas`, `GET mensagens/conversa/{id}?tamanho=50&antesDe=`, `POST mensagens`, `GET/POST viagens/{id}/avisos`                                                                           |
| F006 notificações           | `GET notificacoes?pagina=&tamanhoPagina=`, `PUT notificacoes/{id}/ler`, `PUT notificacoes/ler-todas`; hub `/hubs/pedidos?bilhete=`                                                                       |
| F007 e F009                 | `GET historico?pagina=&tamanho=`, `GET avaliacoes/utilizadores/{id}/minha`, `POST avaliacoes`, `PUT avaliacoes/utilizadores/{id}`                                                                        |

Os corpos levam só os campos do contrato (campos a mais dão 400). O registo responde
sempre 202, mesmo que o email falhe.

O JWT fica em `sessionStorage`, separado por endereço de backend. A palavra-passe
não é persistida. A validade é limitada por `expiresIn` e pela claim `exp`; ler
claims no cliente não valida a assinatura nem substitui a autorização da API.
A sessão recupera após recarregar a página no mesmo separador. Ao arrancar com uma
sessão guardada, a aplicação consulta `/autenticacao/me` para validar a identidade.
Não existe refresh token no backend: após expirar é necessário entrar novamente.

O token só é enviado para a API configurada e nunca para URLs de terceiros ou
operações públicas de autenticação. Um `401` de um pedido autenticado da sessão
atual remove a sessão e reencaminha para `/entrar`. Erros de rede não são
interpretados como expiração. O logout pede primeiro a revogação ao servidor e
limpa sempre a sessão local; se o servidor não confirmar, a interface informa
explicitamente essa limitação. Fechar o separador elimina o armazenamento da
sessão, mas não constitui uma chamada de revogação ao servidor.

A API responde sempre `{ erro: "mensagem" }` (409, 404, 429, 500 incluídos); só o 401 por
falta de sessão vem sem corpo. Mostra-se a mensagem da API nos `4xx` e em `502`, `503` e
`504`; os restantes `5xx` ficam com um texto genérico, sem detalhes internos.

Por omissão, um erro da API aparece na notificação global, que desaparece ao navegar.
Uma página que o mostre no próprio formulário passa `{ erroNaPagina: true }` ao
`ApiClient`, para não o apresentar duas vezes.

`partidaEm` segue sempre em UTC com `Z`; os campos de data e hora e as datas
apresentadas usam a hora de Portugal (RNF-FIA-04), seja qual for o fuso do browser.
A página de gestão lê só `GET /viagens/{id}`, que traz o estado, os lugares
oferecidos e os disponíveis. Não existe `DELETE` de viagens: a viagem é apenas indisponibilizada.

## Estrutura

| Pasta                               | Responsabilidade                                                                                                                                                                           |
| ----------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `src/app/core`                      | Configuração, `ApiClient`, `SessaoService`, interceptores, guardas, aviso global, erros e `TempoRealService` (hub)                                                                         |
| `src/app/shared`                    | Modelos (espelho dos DTO), datas, validadores, `PedidoEstado`, mapa, componentes comuns e página 404                                                                                       |
| `src/app/features/<funcionalidade>` | Um serviço `*-api` (um método por endpoint), páginas e componentes: `autenticacao`, `inicio`, `perfil`, `viagens`, `pesquisa`, `participacoes`, `comunicacao`, `notificacoes`, `historico` |

`/`, `/entrar`, `/registo` e `/reenviar-confirmacao` são rotas de visitante.
`/confirmar-conta` fica aberta, porque a ligação do email tem de funcionar mesmo com uma
sessão iniciada. As restantes exigem sessão. Rotas inexistentes apresentam uma página 404.
As páginas usam os serviços das funcionalidades; não se escrevem endereços da API nos
componentes. O tempo real usa um bilhete de uso único por ligação (nunca o JWT no
endereço), sem religação automática do SignalR: nova tentativa 15 s depois com bilhete novo.

## Qualidade e testes

```sh
npm run format:check
npm run lint
npm test
npm run build
# Ou todos os passos:
npm run check
```

- Jasmine/Karma com ChromeHeadless, conforme o Regulamento Interno v02.
- Testes de sistema automáticos (I087, Playwright, contra a API real): `npm run e2e`; ver
  [e2e/README.md](e2e/README.md).
- Cobertura mínima de linhas: **80%**, bloqueante em `karma.conf.cjs`.
- Relatórios em `coverage/`, incluindo HTML e `lcov.info`.
- ESLint recomendado + TypeScript + Angular, com limites de complexidade fora dos testes
  (`complexity` ≤ 10, profundidade ≤ 3, parâmetros ≤ 4, funções ≤ 60 linhas, ficheiros ≤ 400
  linhas), e Prettier. No código da aplicação (sem os testes) juntam-se as regras com
  informação de tipos (`recommendedTypeChecked`). `npm run lint` falha com qualquer erro
  ou aviso. Detalhe no
  [relatório de análise estática](../docs/frontend-web/analise-estatica/m4-relatorio-analise-estatica-frontend-web-v01.md).
- Todas as páginas entram no relatório de cobertura (`app.routes.spec.ts` carrega-as).
- Apenas bootstrap/configuração declarativa e interfaces sem código executável
  são excluídos da cobertura; `core/configuracao.ts`, que contém lógica, é testado.
- Os testes HTTP usam o backend simulado do Angular: não comprovam o funcionamento
  do ambiente público nem substituem a revisão contra a API real.

Se Chrome não for encontrado, definir `CHROME_BIN` com o caminho do executável.
Em contentores que não suportem sandbox, definir `KARMA_NO_SANDBOX=1` apenas no
ambiente de teste. Não é necessário numa instalação normal.

O workflow [frontend-web-ci.yml](../.github/workflows/frontend-web-ci.yml)
executa instalação pelo lockfile, `npm audit --omit=dev --audit-level=high` (falha com
vulnerabilidades altas ou críticas nas dependências da aplicação), formatação, lint,
testes/cobertura e build, e
arquiva os relatórios e o build. Se esse job passar, o job `sistema-web` corre os testes de
sistema (`npm run e2e:tipos` e `npm run e2e`, I095) e arquiva os resultados; ver
[e2e/README.md](e2e/README.md), «Na pipeline». Não publica automaticamente a aplicação.

## Build e alojamento

```sh
npm run build
```

Publicar o conteúdo de `dist/campus-carpool-web/browser/` num servidor de ficheiros
estáticos. Configurar fallback das rotas da aplicação para `index.html`, permitindo
recarregar diretamente qualquer rota e abrir a ligação `/confirmar-conta` do email. Preservar `config.json`
como JSON, servi-lo sem cache e configurar HTTPS e CORS antes da publicação.
A compilação usa a raiz `/`; alojamento sob um subcaminho requer um `base-href`
correspondente e uma configuração equivalente no servidor.

### Cabeçalhos de segurança (RNF-SEG-12)

O JWT fica em `sessionStorage`; a primeira defesa contra XSS é o escape do Angular (não
há `innerHTML` nem `bypassSecurityTrust*`; as etiquetas do mapa usam `textContent`). A
segunda é uma **Content Security Policy** enviada pelo servidor que aloja o `dist`
(não cabe num `<meta>`, porque `frame-ancestors` só funciona como cabeçalho e o endereço
da API vem de `config.json`). Substituir `api.exemplo.pt` pelo servidor da API:

```text
Content-Security-Policy: default-src 'self'; script-src 'self'; style-src 'self';
  img-src 'self' data: https://tile.openstreetmap.org;
  connect-src 'self' https://api.exemplo.pt wss://api.exemplo.pt; font-src 'self';
  object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'
Referrer-Policy: no-referrer
X-Content-Type-Options: nosniff
```

- `connect-src` limita para onde um script pode enviar o token: só a API (HTTP e o
  WebSocket do hub `/hubs/pedidos`).
- `img-src` inclui o fundo do mapa do OpenStreetMap.
- `Referrer-Policy: no-referrer` vale para a aplicação; os mosaicos do mapa sobrepõem-se a
  ela com `referrerPolicy: 'strict-origin-when-cross-origin'` no `L.tileLayer`, porque a
  política de utilização do OpenStreetMap exige um `Referer` (sem ele os mosaicos respondem
  403). Só a origem do site é enviada, nunca o caminho. Por verificar com rede.
- Para a CSP sem `'unsafe-inline'` funcionar, o build de produção não incorpora CSS
  crítico no `index.html` (`optimization.styles.inlineCritical: false` no
  `angular.json`): essa opção acrescentava um `<style>` e um `<script>` inline. Os
  templates não têm atributos `style`; o Leaflet só mexe nos estilos por CSSOM, que a
  CSP não bloqueia.
- Verificado a 21/11: o `dist` servido com esta política abre `/`, `/entrar` e
  `/registo` sem violações e com a folha de estilos aplicada.
- Verificado a 21/11 contra a API real (backend local com SQL Server, sem chaves
  de mapas, Chrome sem rede externa): registo, confirmação, entrada, viagem, pesquisa,
  pedido, aceitação, hub com bilhete, mensagens, histórico, avaliação e saída sem
  violações da CSP; o mapa desenha a rota guardada com a política acima (o fundo do
  OpenStreetMap não foi testado, por não haver rede). Para a API em `http://localhost`, o
  `connect-src` leva `http://localhost:5100 ws://localhost:5100`.

## Rastreabilidade e estado

Consultar as evidências da [I069](../docs/frontend-web/evidencias/m4-s07-i069-evidencias-v01.md) e da
[I070](../docs/frontend-web/evidencias/m4-s07-i070-evidencias-v01.md) para fontes, diferenças face ao modelo,
verificações executadas e limitações. A implementação
não constitui aprovação do Revisor ou do Auditor nem encerra a Issue.
