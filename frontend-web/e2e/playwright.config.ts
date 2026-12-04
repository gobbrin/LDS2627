import { resolve } from 'node:path';
import { defineConfig, devices } from '@playwright/test';

/**
 * Configuração dos testes de sistema automáticos do frontend web (I087).
 *
 * `npm run e2e` arranca tudo sozinho: o anfitrião de teste (API real com SQLite em memória e serviços
 * externos falsos, em :5100, e o canal das operações auxiliares, em :5199) e o frontend compilado
 * (`npm run build`), servido com a CSP do README em :4200. Depois corre os testes em Chrome.
 *
 * Ambiente da especificação (§4.1): fuso Europe/Lisbon, língua pt-PT. Sem internet: o browser só resolve
 * `localhost`; qualquer outro endereço (por exemplo, os mosaicos do OpenStreetMap) falha logo.
 */
export default defineConfig({
  testDir: './testes',
  outputDir: './resultados/artefactos',
  // Por omissão um teste de cada vez, o mais parecido com a execução manual e o mais leve para a máquina.
  // Cada teste prepara os seus dados e a falha dos mapas (AUX-08) vale só para a conta indicada, por isso os
  // testes podem correr em paralelo e por qualquer ordem (E2E_WORKERS=4 para o provar).
  workers: Number(process.env['E2E_WORKERS'] ?? 1),
  fullyParallel: true,
  retries: 0,
  forbidOnly: !!process.env['CI'],
  timeout: 60_000,
  expect: { timeout: 10_000 },
  reporter: [
    ['list'],
    ['html', { outputFolder: './resultados/relatorio-html', open: 'never' }],
    ['./relatorio-csv.ts'],
    // Depois do registo CSV: lê-o para decidir se a execução serve para o gate (I095).
    ['./verificacao-completa.ts'],
  ],
  use: {
    baseURL: 'http://localhost:4200',
    locale: 'pt-PT',
    timezoneId: 'Europe/Lisbon',
    // Sem traces na pipeline: um trace guarda os pedidos, os cabeçalhos e os endereços (com o token da
    // sessão e o da ligação de confirmação) e iria para o artefacto publicado. Localmente ficam os dos
    // testes que falham, para depuração.
    trace: process.env['CI'] ? 'off' : 'retain-on-failure',
    screenshot: 'only-on-failure',
    launchOptions: {
      // Chrome já instalado na máquina (CHROME_BIN), para não descarregar o Chromium do Playwright.
      executablePath: process.env['CHROME_BIN'] || undefined,
      // Bloqueio da internet: todos os nomes, exceto localhost, dão «não encontrado».
      args: ['--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE localhost'],
    },
  },
  projects: [{ name: 'chrome', use: { ...devices['Desktop Chrome'] } }],
  webServer: [
    {
      // Compila e arranca o anfitrião; fica pronto quando o canal de teste responde. Corre a partir de
      // `backend/`, para o `dotnet` escolher o SDK do `backend/global.json` (o mesmo do backend).
      command: 'dotnet run --project ../frontend-web/e2e/anfitriao/AnfitriaoTestes.csproj',
      cwd: resolve(__dirname, '../../backend'),
      url: 'http://localhost:5199/estado',
      timeout: 300_000,
      // Nunca reutilizar um servidor já a correr: os testes têm de usar o código atual.
      reuseExistingServer: false,
      stdout: 'ignore',
      stderr: 'pipe',
    },
    {
      // Compila o frontend como para produção e serve o dist com os cabeçalhos de segurança.
      command: 'npm run build && node servidor-web.mjs',
      url: 'http://localhost:4200',
      timeout: 300_000,
      // Nunca reutilizar um servidor já a correr: os testes têm de usar o código atual.
      reuseExistingServer: false,
      stdout: 'ignore',
      stderr: 'pipe',
    },
  ],
});
