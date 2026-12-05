package pt.ipca.g15.campuscarpool.ui.comunidade

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import pt.ipca.g15.campuscarpool.data.remote.ComunidadeApi
import pt.ipca.g15.campuscarpool.data.remote.ErrosApi
import pt.ipca.g15.campuscarpool.data.remote.NotificacaoPessoal
import pt.ipca.g15.campuscarpool.data.remote.PaginaNotificacoes
import pt.ipca.g15.campuscarpool.domain.model.Resultado
import pt.ipca.g15.campuscarpool.ui.EtiquetaCampus
import pt.ipca.g15.campuscarpool.ui.Titulo

/** Caixa de notificações paginada (RF-F006): ler uma, ler todas, mudar de página. */
class NotificacoesVm(api: ComunidadeApi, utilizadorId: () -> String?) :
    ComunidadeVm(api, utilizadorId) {
    /** Página mostrada da caixa, com o total por ler; null até ao primeiro pedido. */
    var caixa by mutableStateOf<PaginaNotificacoes?>(null)
        private set

    /** Número da página mostrada (a contar de 1). */
    var pagina by mutableIntStateOf(1)
        private set

    /** Lê a página `p` (por omissão, a atual). */
    fun carregar(p: Int = pagina) = tarefa { lerPagina(p) }

    /**
     * Evento do hub (`EventosPedido`): relê a página atual sem o indicador «ocupado» e sem apagar
     * o erro nem o aviso que o utilizador está a ler. Corre mesmo com outra tarefa em curso (por
     * exemplo «Marcar como lida»), por isso nenhum evento se perde.
     */
    fun recarregarEmFundo() {
        viewModelScope.launch { lerPagina(pagina) }
    }

    /** Marca a notificação `id` como lida e volta a ler a página. */
    fun ler(id: String) = tarefa {
        if (executar { api.ler(id) }) lerPagina(pagina)
    }

    /**
     * Abrir o objeto de uma notificação (viagem ou conversa) marca-a como lida (UC-F006-01,
     * passo 4; RC26-01). Recebe a notificação aberta; se já estiver lida, não faz nada.
     * Corre em fundo, sem o indicador «ocupado», porque o ecrã muda logo; quando o utilizador
     * voltar, a caixa já vem relida. Uma falha é ignorada: fica o botão «Marcar como lida».
     */
    fun lerAoAbrir(n: NotificacaoPessoal) {
        if (n.lidaEm != null) return
        viewModelScope.launch {
            val marcada = ErrosApi.executarSemCorpo { api.ler(n.id) } is Resultado.Sucesso
            if (marcada) lerPagina(pagina)
        }
    }

    /** Marca todas como lidas e volta a ler a página. */
    fun todas() = tarefa {
        if (executar { api.lerTodas() }) lerPagina(pagina)
    }

    /** Há página seguinte enquanto a atual for menor que o total de páginas. */
    val haSeguinte get() = pagina < (caixa?.totalPaginas ?: 0)

    // Carrega a página pedida. O número da página só muda depois de receber a nova lista (RF-F006-07).
    private suspend fun lerPagina(p: Int) {
        caixa = obter { api.notificacoes(p) } ?: return
        pagina = p
    }
}

/**
 * Caixa de notificações e consentimento do push. Cada notificação com viagem abre o detalhe
 * (`abrirViagem`); uma de mensagem, com `remetenteId`, abre a conversa (`abrirConversa`).
 * Abrir uma notificação por ler marca-a como lida (`lerAoAbrir`).
 * `ativarPush` e `desativarPush` são do `PushGestor` da aplicação (nos testes, funções falsas).
 */
@Composable
fun NotificacoesScreen(
    abrirViagem: (String) -> Unit,
    abrirConversa: (String, String) -> Unit,
    vm: NotificacoesVm = obterVm { NotificacoesVm(it.comunidadeApi, it.utilizadorAtual()) },
    ativarPush: () -> Unit = appAtual().push::ativar,
    desativarPush: () -> Unit = appAtual().push::desativar,
    pushAtivo: () -> Boolean = appAtual().push::permitido
) {
    LaunchedEffect(Unit) {
        vm.carregar()
        // Um evento de tempo real (pedido novo, aceite ou rejeitado) volta a ler a caixa, em fundo.
        EventosPedido.alteracoes.collect { vm.recarregarEmFundo() }
    }
    Titulo("Notificações")
    Estado(vm)
    ConsentimentoPush(ativarPush, desativarPush, pushAtivo)
    Botao("Atualizar", !vm.ocupado) { vm.carregar() }
    Botao("Marcar todas como lidas", !vm.ocupado) { vm.todas() }
    val caixa = vm.caixa ?: return
    EtiquetaCampus("${caixa.naoLidas} por ler")
    val itens = caixa.itens.orEmpty()
    // UC-F006-01 A1: caixa vazia, diz-se (como o web).
    if (itens.isEmpty()) Text("Não existem notificações.")
    for (n in itens) {
        Bloco {
            // UC-F006-01 passo 3: uma notificação por ler diz «Nova» (lido também pelo TalkBack).
            Text(if (n.lidaEm == null) "Nova: ${n.titulo}" else n.titulo)
            Text(n.conteudo)
            Text(dataPt(n.criadaEm))
            // Cada botão diz de que notificação é, para o TalkBack (RC26-10).
            if (n.lidaEm == null) {
                Botao("Marcar como lida", !vm.ocupado, "Marcar como lida: ${n.titulo}") {
                    vm.ler(n.id)
                }
            }
            n.remetenteId?.let { remetente ->
                // A notificação não traz o nome do remetente: a conversa lê-o do perfil.
                Botao("Abrir conversa", descricao = "Abrir conversa: ${n.titulo}") {
                    vm.lerAoAbrir(n)
                    abrirConversa(remetente, "")
                }
            }
            n.viagemId?.let { viagem ->
                Botao("Abrir viagem", descricao = "Abrir viagem: ${n.titulo}") {
                    vm.lerAoAbrir(n)
                    abrirViagem(viagem)
                }
            }
        }
    }
    Botao("Anterior", !vm.ocupado && vm.pagina > 1) { vm.carregar(vm.pagina - 1) }
    Botao("Seguinte", !vm.ocupado && vm.haSeguinte) { vm.carregar(vm.pagina + 1) }
}

/**
 * Botões do push (I083). A autorização já se pede ao iniciar sessão (`PedirPushAoEntrar`,
 * RC26-D2); aqui o utilizador ativa ou desativa o push deste dispositivo quando quiser. No
 * Android 13+ ativar pede primeiro a permissão de notificações; sem ela, as notificações
 * continuam disponíveis na caixa. Mostra sempre o estado atual (`pushAtivo`) e só o botão que o
 * muda (RC26-07).
 */
@Composable
private fun ConsentimentoPush(
    ativarPush: () -> Unit,
    desativarPush: () -> Unit,
    pushAtivo: () -> Boolean
) {
    var ativo by remember { mutableStateOf(pushAtivo()) }
    var mensagem by remember { mutableStateOf("") }
    // Ao voltar à app relê o estado: a permissão pode ter mudado nas definições do Android.
    LifecycleResumeEffect(Unit) {
        ativo = pushAtivo()
        onPauseOrDispose {}
    }
    val permissao =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) ativarPush()
            ativo = pushAtivo()
            mensagem = if (ok) "" else SEM_PERMISSAO
        }
    Text(if (ativo) PUSH_ATIVO else PUSH_INATIVO)
    if (mensagem.isNotBlank()) Text(mensagem)
    if (ativo) {
        Botao("Desativar push") {
            desativarPush()
            ativo = pushAtivo()
        }
    } else {
        Botao("Ativar push de pedidos") {
            if (Build.VERSION.SDK_INT >= 33) {
                permissao.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                ativarPush()
                ativo = pushAtivo()
            }
        }
    }
}

/** Textos do estado do push neste dispositivo (RC26-07). */
const val PUSH_ATIVO = "Push de pedidos ativo neste dispositivo."
const val PUSH_INATIVO =
    "Push de pedidos desativado neste dispositivo. As notificações continuam nesta caixa."
const val SEM_PERMISSAO = "Sem permissão: as notificações continuam disponíveis nesta caixa."
