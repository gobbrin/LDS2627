package pt.ipca.g15.campuscarpool.sistema

import android.content.Intent
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import pt.ipca.g15.campuscarpool.MainActivity
import pt.ipca.g15.campuscarpool.data.remote.PedidosFirebaseService

/**
 * Ligações externas à app (`campuscarpool://…`), abertas como o sistema as abriria a partir do
 * email ou de outra app: um `Intent` `ACTION_VIEW` dirigido ao pacote. A atividade é `singleTop`,
 * por isso a ligação chega à atividade já aberta pelo teste (`onNewIntent`).
 */
object Ligacoes {
    /** Ligação de confirmação da conta enviada por email (RF-F001-07). */
    fun confirmarConta(token: String) = abrir("campuscarpool://confirmar-conta?token=$token")

    /** Ligação para o perfil público de um utilizador (RF-F001-19). */
    fun perfil(utilizadorId: String) = abrir("campuscarpool://utilizadores/$utilizadorId")

    /**
     * Toque numa notificação push (TSM-053, em parte): o mesmo `Intent` que a notificação do
     * `PedidosFirebaseService` abre, com o id da viagem e o da notificação nos extras. A receção
     * do push pelo FCM fica de fora (sem Firebase no emulador).
     */
    fun toqueNoPush(viagemId: String, notificacaoId: String) {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(contexto, MainActivity::class.java)
            .putExtra(PedidosFirebaseService.EXTRA_VIAGEM, viagemId)
            .putExtra(PedidosFirebaseService.EXTRA_NOTIFICACAO, notificacaoId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        contexto.startActivity(intent)
    }

    /** Envia o `Intent` `ACTION_VIEW` com este endereço à app em teste. */
    private fun abrir(endereco: String) {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(endereco))
            .setPackage(contexto.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        contexto.startActivity(intent)
    }
}
