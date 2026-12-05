package pt.ipca.g15.campuscarpool

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import pt.ipca.g15.campuscarpool.data.remote.PedidosFirebaseService

/**
 * Dois push na barra (RF-F006): cada notificação tem o seu `PendingIntent`, com os extras
 * do seu push. Antes, o `requestCode` fixo fazia o segundo push substituir os extras do primeiro,
 * e tocar no primeiro abria a viagem do segundo.
 */
@RunWith(RobolectricTestRunner::class)
class PushPendingIntentTest {
    /** Dados `data` de um push, como o backend os envia. */
    private fun push(tipo: String, notificacaoId: String, viagemId: String) = mapOf(
        "tipo" to tipo,
        PedidosFirebaseService.EXTRA_NOTIFICACAO to notificacaoId,
        PedidosFirebaseService.EXTRA_VIAGEM to viagemId
    )

    /** Devolve (viagemId, notificacaoId) do `Intent` que a notificação `id` abre ao ser tocada. */
    private fun extrasDaNotificacao(id: Int): Pair<String?, String?> {
        val manager = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(NotificationManager::class.java)
        val notificacao = shadowOf(manager).getNotification(id)
        val intento = shadowOf(notificacao.contentIntent).savedIntent
        return intento.getStringExtra(PedidosFirebaseService.EXTRA_VIAGEM) to
            intento.getStringExtra(PedidosFirebaseService.EXTRA_NOTIFICACAO)
    }

    @Test fun cadaNotificacaoAbreASuaViagemEMarcaASuaNotificacao() {
        val servico = Robolectric.buildService(PedidosFirebaseService::class.java).create().get()
        servico.mostrar(push("PedidoRecebido", "NA", "X"), 1)
        servico.mostrar(push("PedidoAceite", "NB", "Y"), 2)

        assertEquals("X" to "NA", extrasDaNotificacao(1))
        assertEquals("Y" to "NB", extrasDaNotificacao(2))
    }
}
