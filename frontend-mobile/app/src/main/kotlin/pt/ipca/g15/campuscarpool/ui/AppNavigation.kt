package pt.ipca.g15.campuscarpool.ui
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.StateFlow
import pt.ipca.g15.campuscarpool.R
import pt.ipca.g15.campuscarpool.domain.model.LigacaoApp
import pt.ipca.g15.campuscarpool.ui.autenticacao.ConfirmacaoScreen
import pt.ipca.g15.campuscarpool.ui.autenticacao.FaseConfirmacao
import pt.ipca.g15.campuscarpool.ui.autenticacao.LoginScreen
import pt.ipca.g15.campuscarpool.ui.autenticacao.LoginViewModel
import pt.ipca.g15.campuscarpool.ui.autenticacao.ReenvioScreen
import pt.ipca.g15.campuscarpool.ui.autenticacao.RegistoScreen
import pt.ipca.g15.campuscarpool.ui.autenticacao.RegistoViewModel
import pt.ipca.g15.campuscarpool.ui.comunidade.AvaliacaoPerfilVm
import pt.ipca.g15.campuscarpool.ui.comunidade.ComunidadeScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.ConversaScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.DetalheViagemScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.LigacaoTempoReal
import pt.ipca.g15.campuscarpool.ui.comunidade.PedirPushAoEntrar
import pt.ipca.g15.campuscarpool.ui.comunidade.SEPARADORES_COMUNIDADE
import pt.ipca.g15.campuscarpool.ui.comunidade.obterVm
import pt.ipca.g15.campuscarpool.ui.comunidade.utilizadorAtual
import pt.ipca.g15.campuscarpool.ui.inicio.InicioScreen
import pt.ipca.g15.campuscarpool.ui.inicio.proximasViagens
import pt.ipca.g15.campuscarpool.ui.perfil.EditarPerfilScreen
import pt.ipca.g15.campuscarpool.ui.perfil.PerfilPublicoScreen
import pt.ipca.g15.campuscarpool.ui.perfil.PerfilScreen
import pt.ipca.g15.campuscarpool.ui.perfil.PerfilViewModel
import pt.ipca.g15.campuscarpool.ui.viagens.CriarViagemScreen
import pt.ipca.g15.campuscarpool.ui.viagens.CriarViagemViewModel
import pt.ipca.g15.campuscarpool.ui.viagens.GerirViagemScreen
import pt.ipca.g15.campuscarpool.ui.viagens.GerirViagemViewModel
import pt.ipca.g15.campuscarpool.ui.viagens.MinhasViagensScreen
import pt.ipca.g15.campuscarpool.ui.viagens.MinhasViagensViewModel

private const val INICIO = "inicio"
private const val ENTRADA = "login"
private const val REGISTO = "registo"
private const val CONFIRMAR = "confirmar"
private const val REENVIO = "reenvio"
private const val PERFIL = "perfil"
private const val EDITAR_PERFIL = "perfil/editar"
private const val UTILIZADOR = "utilizador"
private const val VIAGENS = "viagens"
private const val NOVA_VIAGEM = "viagens/nova"
private const val COMUNIDADE = "comunidade"
private const val VIAGEM = "viagem"
private const val CONVERSA = "conversa"

private enum class Area(
    val rota: String,
    val rotulo: String,
    val icone: Int,
    val separador: String? = null
) {
    Inicio(INICIO, "Início", R.drawable.nav_inicio),
    Pesquisa(COMUNIDADE, "Pesquisa", R.drawable.nav_pesquisa, "Pesquisa"),
    Viagens(VIAGENS, "Viagens", R.drawable.nav_viagens),
    Mensagens(COMUNIDADE, "Mensagens", R.drawable.nav_mensagens, "Mensagens"),
    Perfil(PERFIL, "Perfil", R.drawable.nav_perfil)
}

@Composable
private fun BarraPrincipal(rota: String?, separador: String, mudar: (Area) -> Unit) {
    NavigationBar {
        for (area in Area.entries) {
            val selecionada = when {
                rota == COMUNIDADE -> area.rota == COMUNIDADE && area.separador == separador
                rota?.startsWith("$CONVERSA/") == true -> area == Area.Mensagens
                rota?.startsWith("$VIAGENS/") == true -> area == Area.Viagens
                rota == EDITAR_PERFIL -> area == Area.Perfil
                else -> area.rota == rota
            }
            // Os separadores da comunidade e os títulos podem ter o mesmo texto. O item tem um
            // nome acessível próprio e um identificador estável, mesmo quando o rótulo coincide.
            val etiquetaDoEcra = rota == INICIO && area == Area.Perfil
            val descricao = "Navegar para ${area.rotulo}"
            NavigationBarItem(
                modifier = Modifier.testTag(
                    "nav-" + (area.separador?.let { "$COMUNIDADE/$it" } ?: area.rota)
                ),
                selected = selecionada,
                onClick = { mudar(area) },
                icon = {
                    Icon(
                        painterResource(area.icone),
                        contentDescription = if (etiquetaDoEcra) null else descricao
                    )
                },
                label = {
                    Text(
                        area.rotulo,
                        if (etiquetaDoEcra) {
                            Modifier
                        } else {
                            Modifier.clearAndSetSemantics {
                            }
                        }
                    )
                }
            )
        }
    }
}

// Abre o reenvio com o email pré-preenchido, quando fornecido, codificando-o para o endereço da rota (RF-F001-21).
private fun NavController.abrirReenvio(email: String = "") =
    navigate("$REENVIO?email=${Uri.encode(email)}")

/** Abre a conversa 1 para 1 com `id`; o nome vai codificado no endereço (pode ter espaços). */
private fun NavController.abrirConversa(id: String, nome: String) =
    navigate("$CONVERSA/$id?nome=${Uri.encode(nome)}")

// Abre a entrada logo por cima do início (retira da pilha os ecrãs intermédios) sem a duplicar no topo.
private fun NavController.abrirEntrada() = navigate(ENTRADA) {
    popUpTo(INICIO)
    launchSingleTop = true
}

/**
 * Navegação da aplicação. Mudar de sessão recria o grafo (os destinos privados saem da pilha);
 * sem sessão só há destinos de visitante. Trata também as ligações externas pendentes.
 */
@Composable fun AppNavigation(
    login: LoginViewModel,
    online: StateFlow<Boolean>,
    fabrica: ViewModelProvider.Factory
) {
    val sessao by login.sessao.collectAsStateWithLifecycle()
    val estado by login.estado.collectAsStateWithLifecycle()
    val comRede by online.collectAsStateWithLifecycle()
    val ligacao by login.ligacaoPendente.collectAsStateWithLifecycle()
    // Mudar de sessão recria o grafo, eliminando destinos privados da pilha de Voltar.
    key(sessao?.accessToken) {
        val nav = rememberNavController()
        if (sessao != null) LigacaoTempoReal()
        // Ao iniciar sessão, pede a autorização de notificações (RC26-D2).
        if (sessao != null) PedirPushAoEntrar()
        val destino by nav.currentBackStackEntryAsState()
        val separador = rememberSaveable { mutableStateOf(SEPARADORES_COMUNIDADE.first()) }

        // Abre uma área da barra inferior (ou dos atalhos do topo); `pagina` escolhe o separador
        // da comunidade. Cada área abre sempre no seu ecrã principal: tira-se da pilha tudo o que
        // está acima do início, sem guardar nem repor o estado anterior. Assim «Início» volta ao
        // início (e não ao último ecrã visitado) e «Pesquisa» ou «Mensagens» mostram o separador
        // pedido, mesmo vindo do detalhe de uma viagem ou de uma conversa.
        fun abrirArea(rota: String, pagina: String? = null) {
            if (pagina != null) separador.value = pagina
            if (nav.currentDestination?.route == rota) return
            if (rota == INICIO) {
                nav.popBackStack(INICIO, inclusive = false)
                return
            }
            nav.navigate(rota) {
                popUpTo(INICIO)
                launchSingleTop = true
            }
        }
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (sessao != null) {
                    BarraPrincipal(destino?.destination?.route, separador.value) {
                        abrirArea(it.rota, it.separador)
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                AvisosDoTopo(comRede, estado.aviso, login::limparAviso)
                if (sessao != null) {
                    Row(Modifier.fillMaxWidth()) {
                        TextButton(onClick = { abrirArea(COMUNIDADE, "Pesquisa") }) {
                            Text("Pesquisar e participar")
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { abrirArea(COMUNIDADE, "Notificações") }) {
                            Icon(
                                painterResource(R.drawable.nav_notificacoes),
                                contentDescription = "Abrir notificações"
                            )
                        }
                    }
                }
                NavHost(
                    navController = nav,
                    startDestination = INICIO,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(INICIO) {
                        val perfilVm = if (sessao !=
                            null
                        ) {
                            viewModel<PerfilViewModel>(factory = fabrica)
                        } else {
                            null
                        }
                        val viagensVm = if (sessao !=
                            null
                        ) {
                            viewModel<MinhasViagensViewModel>(factory = fabrica)
                        } else {
                            null
                        }
                        val perfilInicio = perfilVm?.estado?.collectAsStateWithLifecycle()?.value
                        val viagensInicio = viagensVm?.estado?.collectAsStateWithLifecycle()?.value
                        LaunchedEffect(sessao?.utilizadorId) {
                            perfilVm?.carregarProprio()
                            viagensVm?.carregar()
                        }
                        InicioScreen(
                            sessao != null,
                            { nav.navigate(ENTRADA) },
                            { nav.navigate(REGISTO) },
                            { nav.navigate(PERFIL) },
                            { nav.navigate(VIAGENS) },
                            login::terminarSessao,
                            estado.ocupado,
                            pesquisar = { abrirArea(COMUNIDADE, "Pesquisa") },
                            criarViagem = { nav.navigate(NOVA_VIAGEM) },
                            nome = perfilInicio?.perfil?.nome,
                            proximas = proximasViagens(viagensInicio?.viagens.orEmpty()),
                            resumoDisponivel =
                            viagensInicio?.let { it.carregada && it.erro == null } == true,
                            mostrarAtalhoPerfil = false
                        )
                    }
                    rotaConfirmacao(nav, fabrica, sessao != null)
                    if (sessao == null) {
                        rotasDeVisitante(nav, fabrica, login)
                    } else {
                        rotasDePerfil(nav, fabrica, login)
                        rotasDeViagens(nav, fabrica, login)
                        rotasDeComunidade(nav, separador)
                    }
                }
                // Dentro da mesma composição do NavHost: o grafo já existe quando isto corre.
                LaunchedEffect(ligacao, sessao != null) {
                    val pedida = ligacao ?: return@LaunchedEffect
                    val rota = destinoDaLigacao(pedida, sessao != null)
                    if (rota == null) {
                        // Precisa de sessão: fica pendente e abre-se depois de entrar.
                        nav.abrirEntrada()
                    } else {
                        login.consumirLigacao()
                        nav.navigate(rota)
                    }
                }
                LaunchedEffect(estado.irParaEntrada, sessao) {
                    if (estado.irParaEntrada && sessao == null) {
                        login.consumirIdaParaEntrada()
                        nav.abrirEntrada()
                    }
                }
                LaunchedEffect(destino?.destination?.route) {
                    if (destino?.destination?.route != ENTRADA) login.limparErroEntrada()
                }
            }
        }
    }
}

/**
 * Rota do destino pedido por uma ligação externa (email, push), ou null se o destino precisar de
 * sessão e não houver. A confirmação da conta funciona com e sem sessão.
 */
internal fun destinoDaLigacao(ligacao: LigacaoApp, autenticado: Boolean): String? = when (ligacao) {
    is LigacaoApp.Confirmar -> "$CONFIRMAR?token=${Uri.encode(ligacao.token)}"
    is LigacaoApp.Perfil -> if (autenticado) "$UTILIZADOR/${ligacao.id}" else null
    // Um id que não é GUID não tem destino: fica sem navegação.
    is LigacaoApp.Viagem ->
        if (autenticado && LigacaoApp.eGuid(ligacao.id)) "$VIAGEM/${ligacao.id}" else null
}

/**
 * Avisos no topo de todos os ecrãs: «Sem ligação» (anunciado sem interromper pelos leitores de ecrã) e o
 * aviso geral da sessão (lido logo), com o botão para o fechar.
 */
@Composable
private fun AvisosDoTopo(comRede: Boolean, aviso: String?, fechar: () -> Unit) {
    if (!comRede) {
        Surface {
            Text(
                stringResource(R.string.sem_rede),
                Modifier.fillMaxWidth().padding(12.dp).semantics {
                    liveRegion = LiveRegionMode.Polite
                }
            )
        }
    }
    if (aviso != null) {
        Surface {
            Column(Modifier.padding(12.dp)) {
                Text(aviso, Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
                TextButton(onClick = fechar) { Text(stringResource(R.string.fechar)) }
            }
        }
    }
}

// Acrescenta ao grafo o destino de confirmação da conta, disponível com ou sem
// sessão, e entrega ao ViewModel o token recebido na rota (RF-F001-07 e RF-F001-08).
private fun NavGraphBuilder.rotaConfirmacao(
    nav: NavHostController,
    fabrica: ViewModelProvider.Factory,
    autenticado: Boolean
) {
    // Fora das rotas de visitante: a ligação do email tem de funcionar mesmo com sessão aberta.
    composable(
        "$CONFIRMAR?token={token}",
        arguments = listOf(
            navArgument("token") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }
        )
    ) { entrada ->
        val vm = viewModel<RegistoViewModel>(factory = fabrica)
        val estado by vm.confirmacao.collectAsStateWithLifecycle()
        val token = entrada.arguments?.getString("token")
        // A fase garante que rodar o ecrã não repete o pedido com a mesma ligação.
        LaunchedEffect(token) {
            if (token != null && vm.confirmacao.value.fase == FaseConfirmacao.INICIAL) {
                vm.confirmar(token)
            }
        }
        ConfirmacaoScreen(
            estado,
            autenticado,
            vm::confirmarTexto,
            vm::repetirConfirmacao,
            { nav.abrirReenvio() },
            { nav.abrirEntrada() },
            { nav.popBackStack() }
        )
    }
}

// Liga os destinos públicos de entrada, registo e reenvio aos respetivos estados e ações.
private fun NavGraphBuilder.rotasDeVisitante(
    nav: NavHostController,
    fabrica: ViewModelProvider.Factory,
    login: LoginViewModel
) {
    composable(ENTRADA) {
        val estado by login.estado.collectAsStateWithLifecycle()
        LoginScreen(
            estado,
            login::entrar,
            { nav.popBackStack() },
            { nav.navigate(REGISTO) },
            { nav.abrirReenvio(it) },
            { nav.navigate(CONFIRMAR) }
        )
    }
    composable(REGISTO) {
        val vm = viewModel<RegistoViewModel>(factory = fabrica)
        val estado by vm.estado.collectAsStateWithLifecycle()
        RegistoScreen(
            estado,
            vm::registar,
            { nav.abrirEntrada() },
            { nav.abrirReenvio(it) },
            { nav.navigate(CONFIRMAR) },
            { nav.popBackStack() }
        )
    }
    composable(
        "$REENVIO?email={email}",
        arguments = listOf(
            navArgument("email") {
                type = NavType.StringType
                defaultValue = ""
            }
        )
    ) { entrada ->
        val vm = viewModel<RegistoViewModel>(factory = fabrica)
        val estado by vm.reenvio.collectAsStateWithLifecycle()
        ReenvioScreen(
            estado,
            entrada.arguments?.getString("email").orEmpty(),
            vm::reenviar,
            { nav.navigate(CONFIRMAR) },
            { nav.abrirEntrada() },
            { nav.popBackStack() }
        )
    }
}

// Regista os destinos de consulta e edição do perfil próprio e de
// consulta do perfil público (RF-F001-14, RF-F001-19 e RF-F001-20).
private fun NavGraphBuilder.rotasDePerfil(
    nav: NavHostController,
    fabrica: ViewModelProvider.Factory,
    login: LoginViewModel
) {
    composable(PERFIL) {
        val vm = viewModel<PerfilViewModel>(factory = fabrica)
        val estado by vm.estado.collectAsStateWithLifecycle()
        // Corre sempre que se volta aqui, por isso o perfil mostrado vem do servidor.
        LaunchedEffect(Unit) { vm.carregarProprio() }
        PerfilScreen(
            estado,
            vm::carregarProprio,
            { nav.navigate(EDITAR_PERFIL) },
            { nav.navigate("$UTILIZADOR/$it") },
            { nav.popBackStack() }
        )
    }
    composable(EDITAR_PERFIL) {
        val vm = viewModel<PerfilViewModel>(factory = fabrica)
        val estado by vm.estado.collectAsStateWithLifecycle()
        val perfilAtualizado = stringResource(R.string.perfil_atualizado)
        LaunchedEffect(Unit) { if (vm.estado.value.perfil == null) vm.carregarProprio() }
        LaunchedEffect(estado.guardado) {
            if (estado.guardado) {
                vm.consumirGuardado()
                login.mostrarAviso(perfilAtualizado)
                nav.popBackStack()
            }
        }
        EditarPerfilScreen(
            estado,
            vm::carregarProprio,
            // Cada ação nova apaga o aviso da anterior (ver `rotasDeViagens`).
            { nome, curso, instituicao ->
                login.limparAviso()
                vm.guardar(nome, curso, instituicao)
            },
            vm::adicionarLigacao,
            vm::removerLigacao,
            { nav.popBackStack() }
        )
    }
    composable(
        "$UTILIZADOR/{id}",
        arguments = listOf(navArgument("id") { type = NavType.StringType })
    ) { entrada ->
        val vm = viewModel<PerfilViewModel>(factory = fabrica)
        val estado by vm.publico.collectAsStateWithLifecycle()
        val id = entrada.arguments?.getString("id").orEmpty()
        LaunchedEffect(id) { vm.carregarPublico(id) }
        // F007 (RC27-D1): a avaliação dada a esta pessoa, no perfil dela.
        val avaliacao = obterVm(id) { AvaliacaoPerfilVm(it.comunidadeApi, it.utilizadorAtual()) }
        // F005 (RC25-01): «Enviar mensagem» no perfil de outra pessoa; no próprio não há
        // (`eProprio` compara com o utilizador da sessão, que o ViewModel da avaliação conhece).
        val enviarMensagem = if (avaliacao.eProprio(id)) null else nav::abrirConversa
        PerfilPublicoScreen(
            estado,
            { vm.carregarPublico(id) },
            { nav.popBackStack() },
            avaliacao,
            enviarMensagem
        )
    }
}

// Liga os destinos de lista, criação e gestão de viagens aos ViewModels e às ações de navegação do condutor.
private fun NavGraphBuilder.rotasDeViagens(
    nav: NavHostController,
    fabrica: ViewModelProvider.Factory,
    login: LoginViewModel
) {
    composable(VIAGENS) {
        val vm = viewModel<MinhasViagensViewModel>(factory = fabrica)
        val estado by vm.estado.collectAsStateWithLifecycle()
        // Corre sempre que se volta aqui: o estado e os lugares vêm do servidor.
        LaunchedEffect(Unit) { vm.carregar() }
        MinhasViagensScreen(
            estado,
            vm::carregar,
            { nav.navigate(NOVA_VIAGEM) },
            { nav.navigate("$VIAGENS/$it/editar") },
            { nav.popBackStack() }
        )
    }
    composable(NOVA_VIAGEM) {
        val vm = viewModel<CriarViagemViewModel>(factory = fabrica)
        val estado by vm.estado.collectAsStateWithLifecycle()
        LaunchedEffect(estado.aviso) {
            estado.aviso?.let {
                vm.consumirAviso()
                login.mostrarAviso(it)
            }
        }
        LaunchedEffect(estado.criada) {
            if (estado.criada) {
                vm.consumirCriada()
                nav.popBackStack()
            }
        }
        CriarViagemScreen(
            estado,
            {
                login.limparAviso()
                vm.criar(it)
            }
        ) { nav.popBackStack() }
    }
    composable(
        "$VIAGENS/{id}/editar",
        arguments = listOf(navArgument("id") { type = NavType.StringType })
    ) { entrada ->
        val vm = viewModel<GerirViagemViewModel>(factory = fabrica)
        val estado by vm.estado.collectAsStateWithLifecycle()
        val id = entrada.arguments?.getString("id").orEmpty()
        LaunchedEffect(id) { vm.abrir(id) }
        LaunchedEffect(estado.aviso) {
            estado.aviso?.let {
                vm.consumirAviso()
                login.mostrarAviso(it)
            }
        }
        GerirViagemScreen(
            estado,
            { vm.carregar(id) },
            // Uma ação nova apaga o aviso de sucesso da anterior: se esta falhar, o topo não
            // pode continuar a dizer, por exemplo, «Viagem atualizada.».
            {
                login.limparAviso()
                vm.alterar(id, it)
            },
            {
                login.limparAviso()
                vm.indisponibilizar(id)
            },
            { nav.popBackStack() },
            { vm.simular(id, it) },
            vm::limparSimulacao,
            {
                login.limparAviso()
                vm.concluir(id)
            },
            { nav.navigate("$VIAGEM/$id") }
        )
    }
}

/**
 * Destinos S08 (só com sessão): a comunidade com os separadores, o detalhe de uma viagem
 * (`viagem/{id}`, aberto da pesquisa, das notificações ou do toque num push) e a conversa com
 * um utilizador (`conversa/{id}?nome=`).
 */
private fun NavGraphBuilder.rotasDeComunidade(
    nav: NavHostController,
    separador: MutableState<String>
) {
    composable(COMUNIDADE) {
        ComunidadeScreen(
            { nav.navigate("$VIAGEM/$it") },
            nav::abrirConversa,
            { nav.navigate("$UTILIZADOR/$it") },
            separador
        )
    }
    composable(
        "$VIAGEM/{id}",
        arguments = listOf(navArgument("id") { type = NavType.StringType })
    ) { entrada ->
        DetalheViagemScreen(
            entrada.arguments?.getString("id").orEmpty(),
            { nav.popBackStack() },
            nav::abrirConversa,
            { nav.navigate("$UTILIZADOR/$it") }
        )
    }
    composable(
        "$CONVERSA/{id}?nome={nome}",
        arguments = listOf(
            navArgument("id") { type = NavType.StringType },
            navArgument("nome") {
                type = NavType.StringType
                defaultValue = ""
            }
        )
    ) { entrada ->
        ConversaScreen(
            entrada.arguments?.getString("id").orEmpty(),
            entrada.arguments?.getString("nome").orEmpty(),
            { nav.popBackStack() }
        )
    }
}
