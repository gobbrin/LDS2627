# I089 — análise estática do frontend web

## Configuração

ESLint com regras TypeScript/Angular e acessibilidade do template; Prettier para formatação. Configurações existentes preservadas, sem exclusões para ocultar código novo. TypeScript e templates são verificados por `npm run build`.

## Reprodução

`npm ci`, `npm run format:check`, `npm run lint`, `npm run build`.

## Análise preliminar

A compilação e o ESLint passaram no conjunto preparado. Leaflet é CommonJS e gera aviso de otimização no build; não é erro de compilação. Não o ocultar sem avaliar tamanho/alternativa. O lint não prova segurança, autorização, conformidade funcional, cobertura ou ausência de defeitos.

## Verificação final

Executar novamente na branch final, guardar logs, versão do Node/npm, dependências lockfile e resultado. Rever os formulários, cancelamento de pedidos, mensagens escapadas, encerramento de ligações e falhas do mapa. Não há aprovação de revisão/auditoria neste relatório.
