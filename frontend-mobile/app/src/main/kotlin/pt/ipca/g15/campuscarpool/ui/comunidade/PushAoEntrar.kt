package pt.ipca.g15.campuscarpool.ui.comunidade

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import pt.ipca.g15.campuscarpool.data.remote.PushGestor

/**
 * Pede a autorização de notificações logo depois de iniciar sessão (UC-F006-02, passo 1;
 * decisão RC26-D2) e, se for dada, ativa o push do utilizador (regista o token, RF-F006-10/11).
 * Só pergunta se o utilizador ainda não escolheu neste dispositivo (`escolhaPorFazer`). Se
 * recusar, nada se guarda: a caixa continua disponível e o botão «Ativar push de pedidos», no
 * ecrã Notificações, volta a pedir. No Android 12 ou anterior não há permissão a pedir: ativa logo.
 * Não mostra nada: o pedido é o diálogo do próprio Android.
 *
 * @param push gestor do push da aplicação (nos testes, um com sessão e escopo de teste).
 */
@Composable
fun PedirPushAoEntrar(push: PushGestor = appAtual().push) {
    val permissao =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) push.ativar()
        }
    LaunchedEffect(Unit) {
        if (!push.escolhaPorFazer()) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= 33) {
            permissao.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            push.ativar()
        }
    }
}
