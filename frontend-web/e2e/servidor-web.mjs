// Servidor do frontend web para os testes de sistema (I087). Só para testes.
//
// Serve o resultado de `npm run build` (dist/campus-carpool-web/browser) como o servidor de produção deve
// servir (README do frontend, «Build e alojamento»): os cabeçalhos de segurança com a Content Security Policy,
// `config.json` sem cache e o regresso a `index.html` nas rotas da aplicação. Assim os testes correm sobre
// o mesmo código e a mesma política que vão para o ar.
//
// Uso: node e2e/servidor-web.mjs   (porta 4200; API em http://localhost:5100)
import { createReadStream, existsSync, statSync } from 'node:fs';
import { createServer } from 'node:http';
import { extname, join, normalize, resolve } from 'node:path';

const PORTA = 4200;
const API = 'http://localhost:5100';
const RAIZ = resolve(import.meta.dirname, '../dist/campus-carpool-web/browser');

// A política do README, com o endereço da API local (HTTP e WebSocket do hub). As violações são enviadas
// para /csp-relatorio e escritas no erro padrão, que o Playwright mostra.
const CSP = [
  "default-src 'self'",
  "script-src 'self'",
  "style-src 'self'",
  "img-src 'self' data: https://tile.openstreetmap.org",
  `connect-src 'self' ${API} ws://localhost:5100`,
  "font-src 'self'",
  "object-src 'none'",
  "base-uri 'self'",
  "form-action 'self'",
  "frame-ancestors 'none'",
  'report-uri /csp-relatorio',
].join('; ');

const TIPOS = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
  '.woff2': 'font/woff2',
};

if (!existsSync(join(RAIZ, 'index.html'))) {
  console.error(`Não existe ${RAIZ}/index.html: correr primeiro «npm run build».`);
  process.exit(1);
}

/** Escreve no erro padrão o relatório de uma violação da CSP enviado pelo browser. */
function registarViolacao(pedido, resposta) {
  let corpo = '';
  pedido.on('data', (parte) => (corpo += parte));
  pedido.on('end', () => {
    console.error(`VIOLAÇÃO DA CSP: ${corpo}`);
    resposta.end();
  });
}

/**
 * Escolhe o ficheiro a servir: o pedido, se existir dentro da pasta; senão, `index.html`, para a
 * aplicação tratar a rota (por exemplo, /confirmar-conta vinda do email).
 */
function ficheiroDoPedido(caminho) {
  const ficheiro = join(RAIZ, normalize(caminho));
  const existe = ficheiro.startsWith(RAIZ) && existsSync(ficheiro) && statSync(ficheiro).isFile();
  return existe ? ficheiro : join(RAIZ, 'index.html');
}

const servidor = createServer((pedido, resposta) => {
  const caminho = decodeURIComponent(new URL(pedido.url, 'http://servidor').pathname);
  if (caminho === '/csp-relatorio') {
    registarViolacao(pedido, resposta);
    return;
  }
  const ficheiro = ficheiroDoPedido(caminho);
  resposta.setHeader('Content-Security-Policy', CSP);
  resposta.setHeader('Referrer-Policy', 'no-referrer');
  resposta.setHeader('X-Content-Type-Options', 'nosniff');
  resposta.setHeader('Cache-Control', 'no-store');
  resposta.setHeader('Content-Type', TIPOS[extname(ficheiro)] ?? 'application/octet-stream');
  createReadStream(ficheiro).pipe(resposta);
});

servidor.listen(PORTA, 'localhost', () => console.log(`Frontend web em http://localhost:${PORTA}`));
