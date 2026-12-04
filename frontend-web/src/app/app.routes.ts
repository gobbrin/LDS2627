import { Routes } from '@angular/router';
import { alteracoesPorGuardarGuard, autenticadoGuard, visitanteGuard } from './core/guards';
export const routes: Routes = [
  {
    path: 'historico',
    canActivate: [autenticadoGuard],
    loadComponent: () => import('./features/historico/historico.page').then((m) => m.HistoricoPage),
    title: 'Histórico · Campus Carpool',
  },
  {
    path: 'notificacoes',
    canActivate: [autenticadoGuard],
    loadComponent: () =>
      import('./features/notificacoes/notificacoes.page').then((m) => m.NotificacoesPage),
    title: 'Notificações · Campus Carpool',
  },
  {
    path: 'avisos/:id',
    canActivate: [autenticadoGuard],
    loadComponent: () => import('./features/comunicacao/avisos.page').then((m) => m.AvisosPage),
    title: 'Avisos · Campus Carpool',
  },
  {
    path: 'mensagens',
    canActivate: [autenticadoGuard],
    loadComponent: () =>
      import('./features/comunicacao/mensagens.page').then((m) => m.MensagensPage),
    title: 'Mensagens · Campus Carpool',
  },
  {
    path: 'participacoes',
    canActivate: [autenticadoGuard],
    loadComponent: () =>
      import('./features/participacoes/meus-pedidos.page').then((m) => m.MeusPedidosPage),
    title: 'Os meus pedidos · Campus Carpool',
  },
  {
    path: 'participacoes/:id',
    canActivate: [autenticadoGuard],
    loadComponent: () =>
      import('./features/participacoes/participacao-viagem.page').then(
        (m) => m.ParticipacaoViagemPage,
      ),
    title: 'Participação na viagem · Campus Carpool',
  },
  {
    path: 'pesquisa',
    canActivate: [autenticadoGuard],
    loadComponent: () => import('./features/pesquisa/pesquisa.page').then((m) => m.PesquisaPage),
    title: 'Encontrar viagem · Campus Carpool',
  },
  {
    path: 'pesquisa/:id',
    canActivate: [autenticadoGuard],
    loadComponent: () => import('./features/pesquisa/detalhe.page').then((m) => m.DetalhePage),
    title: 'Detalhe da viagem · Campus Carpool',
  },
  {
    path: '',
    pathMatch: 'full',
    canActivate: [visitanteGuard],
    loadComponent: () => import('./features/inicio/inicio.page').then((m) => m.InicioPage),
    title: 'Campus Carpool',
  },
  {
    path: 'entrar',
    canActivate: [visitanteGuard],
    loadComponent: () => import('./features/autenticacao/login.page').then((m) => m.LoginPage),
    title: 'Entrar · Campus Carpool',
  },
  {
    path: 'registo',
    canActivate: [visitanteGuard],
    loadComponent: () => import('./features/autenticacao/registo.page').then((m) => m.RegistoPage),
    title: 'Criar conta · Campus Carpool',
  },
  {
    // Sem guarda: a ligação do email tem de funcionar mesmo com uma sessão aberta neste browser.
    path: 'confirmar-conta',
    loadComponent: () =>
      import('./features/autenticacao/confirmacao.page').then((m) => m.ConfirmacaoPage),
    title: 'Confirmar conta · Campus Carpool',
  },
  {
    path: 'reenviar-confirmacao',
    canActivate: [visitanteGuard],
    loadComponent: () =>
      import('./features/autenticacao/reenvio-confirmacao.page').then(
        (m) => m.ReenvioConfirmacaoPage,
      ),
    title: 'Nova ligação de confirmação · Campus Carpool',
  },
  {
    path: 'inicio',
    canActivate: [autenticadoGuard],
    loadComponent: () => import('./features/inicio/inicio.page').then((m) => m.InicioPage),
    title: 'Início · Campus Carpool',
  },
  {
    path: 'perfil',
    canActivate: [autenticadoGuard],
    loadComponent: () => import('./features/perfil/perfil.page').then((m) => m.PerfilPage),
    title: 'Perfil · Campus Carpool',
  },
  {
    path: 'viagens',
    canActivate: [autenticadoGuard],
    loadComponent: () =>
      import('./features/viagens/minhas-viagens.page').then((m) => m.MinhasViagensPage),
    title: 'As minhas viagens · Campus Carpool',
  },
  {
    path: 'viagens/nova',
    canActivate: [autenticadoGuard],
    loadComponent: () =>
      import('./features/viagens/criar-viagem.page').then((m) => m.CriarViagemPage),
    title: 'Criar viagem · Campus Carpool',
  },
  {
    path: 'viagens/:id/editar',
    canActivate: [autenticadoGuard],
    // RC22-09: com alterações por guardar, pede confirmação antes de sair.
    canDeactivate: [alteracoesPorGuardarGuard],
    loadComponent: () =>
      import('./features/viagens/editar-viagem.page').then((m) => m.EditarViagemPage),
    title: 'Gerir viagem · Campus Carpool',
  },
  {
    // Fora de /perfil para o menu não assinalar «Perfil» ao consultar outra pessoa.
    path: 'utilizadores/:id',
    canActivate: [autenticadoGuard],
    loadComponent: () =>
      import('./features/perfil/perfil-publico.page').then((m) => m.PerfilPublicoPage),
    title: 'Perfil de utilizador · Campus Carpool',
  },
  {
    path: '**',
    loadComponent: () => import('./shared/nao-encontrada.page').then((m) => m.NaoEncontradaPage),
    title: 'Página não encontrada · Campus Carpool',
  },
];
