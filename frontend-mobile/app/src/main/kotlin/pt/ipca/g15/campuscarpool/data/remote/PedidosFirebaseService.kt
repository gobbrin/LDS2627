package pt.ipca.g15.campuscarpool.data.remote

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import pt.ipca.g15.campuscarpool.CampusCarpoolApplication
import pt.ipca.g15.campuscarpool.MainActivity

/**
 * Recebe o push FCM (I083). Com a aplicação aberta, só mostra os três tipos com push
 * (`PedidoRecebido`, `PedidoAceite`, `PedidoRejeitado`), com sessão e consentimento. O `data`
 * traz `tipo`, `notificacaoId` e `viagemId` (contrato da I112); os dois ids seguem para a
 * atividade ao tocar.
 *
 * Com a aplicação em segundo plano ou fechada, `onMessageReceived` não corre: é o Android que
 * mostra o bloco `notification` do backend, no canal «pedidos» (o canal por omissão do manifesto),
 * sem verificar a sessão local nem o consentimento (decisão RC26-D1). O filtro é então o registo
 * do token no backend: o logout e «Desativar push» retiram-no.
 */
class PedidosFirebaseService : FirebaseMessagingService() {
    /** Token FCM novo: o `PushGestor` guarda-o e, com consentimento, regista-o no backend. */
    override fun onNewToken(token: String) {
        (application as CampusCarpoolApplication).container.push.atualizar(token)
    }

    /** Mensagem recebida com a aplicação aberta: mostra-a só se for permitido (`podeMostrar`). */
    override fun onMessageReceived(message: RemoteMessage) {
        val tipo = message.data["tipo"] ?: return
        if (!podeMostrar(tipo)) return
        // O texto é o do servidor (o mesmo que o Android mostra com a app em fundo), RC26-05.
        val (titulo, texto) =
            textoDoPush(tipo, message.notification?.title, message.notification?.body)
        mostrar(message.data, (message.messageId ?: tipo).hashCode(), titulo, texto)
    }

    /**
     * Verdadeiro se o tipo tem push, há sessão, o utilizador aceitou o push e (no Android 13+)
     * a permissão de notificações foi dada.
     */
    private fun podeMostrar(tipo: String): Boolean {
        val semPermissao = Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (semPermissao) return false
        val app = (application as CampusCarpoolApplication).container
        return tipo in TIPOS_COM_PUSH && app.sessao.obterToken() != null && app.push.permitido()
    }

    /**
     * Mostra a notificação no canal «pedidos», com `titulo` e `texto`; tocar nela abre a aplicação
     * com os ids do push. `id` vem do id da mensagem, para a mesma mensagem não aparecer duas
     * vezes. `internal` só para o teste (sem sessão no Robolectric, `onMessageReceived` não chega
     * aqui).
     */
    internal fun mostrar(
        dados: Map<String, String>,
        id: Int,
        titulo: String = TITULO_POR_OMISSAO,
        texto: String = TEXTO_POR_OMISSAO
    ) {
        val manager = getSystemService(NotificationManager::class.java)
        // O canal já existe desde o arranque; voltar a criá-lo repõe-no se o utilizador o apagou.
        criarCanal(this)
        // O Android trata como o mesmo PendingIntent os que têm a mesma atividade e o mesmo
        // requestCode (os extras não contam). Com o `id` da notificação como requestCode, cada
        // push abre a sua viagem e marca a sua notificação como lida.
        val intento = PendingIntent.getActivity(
            this,
            id,
            intentoDaNotificacao(dados),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notificacao = Notification.Builder(this, CANAL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setContentIntent(intento)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(id, notificacao)
        } catch (_: SecurityException) {
            // Permissão revogada entre a verificação e a entrega.
        }
    }

    /** Abre a atividade com `notificacaoId` e `viagemId`, para a marcar como lida ao tocar. */
    private fun intentoDaNotificacao(dados: Map<String, String>) =
        Intent(this, MainActivity::class.java).apply {
            dados[EXTRA_NOTIFICACAO]?.let { putExtra(EXTRA_NOTIFICACAO, it) }
            dados[EXTRA_VIAGEM]?.let { putExtra(EXTRA_VIAGEM, it) }
        }

    // Nomes dos campos do push, títulos e textos por omissão e o canal Android dos pedidos (RF-F006-11).
    companion object {
        /** Nomes dos campos `data` do push e dos extras do `Intent` (os mesmos). */
        const val EXTRA_NOTIFICACAO = "notificacaoId"
        const val EXTRA_VIAGEM = "viagemId"

        const val TITULO_POR_OMISSAO = "Campus Carpool"
        const val TEXTO_POR_OMISSAO = "Tens uma atualização de um pedido de participação."

        /**
         * Título e texto da notificação em primeiro plano (RC26-05): os do bloco `notification`
         * do servidor, iguais aos que o Android mostra com a app em fundo. Se o push não os
         * trouxer, um texto que diz o que aconteceu, pelo `tipo`.
         */
        fun textoDoPush(tipo: String, titulo: String?, corpo: String?): Pair<String, String> {
            val porTipo = when (tipo) {
                "PedidoRecebido" -> "Recebeste um pedido de participação."
                "PedidoAceite" -> "O teu pedido de participação foi aceite."
                "PedidoRejeitado" -> "O teu pedido de participação foi rejeitado."
                else -> TEXTO_POR_OMISSAO
            }
            return (titulo ?: TITULO_POR_OMISSAO) to (corpo ?: porTipo)
        }

        /** Os três tipos de notificação que o backend envia por push. */
        val TIPOS_COM_PUSH = setOf("PedidoRecebido", "PedidoAceite", "PedidoRejeitado")

        /**
         * Canal próprio das notificações de pedidos. O mesmo id está no manifesto, como canal por
         * omissão do FCM (`default_notification_channel_id`), para o push em segundo plano.
         */
        const val CANAL = "pedidos"

        /**
         * Cria o canal «Pedidos de participação» (requisito do Android 8+: cada notificação
         * pertence a um canal). Chamado no arranque da aplicação, para o canal já existir quando
         * o Android mostrar um push em segundo plano (RC26-D1); criar um canal que já existe não
         * muda nada.
         */
        fun criarCanal(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(
                    CANAL,
                    "Pedidos de participação",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
    }
}
