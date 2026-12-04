package pt.ipca.g15.campuscarpool

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import pt.ipca.g15.campuscarpool.data.remote.PedidosFirebaseService
import pt.ipca.g15.campuscarpool.domain.model.LigacaoApp
import pt.ipca.g15.campuscarpool.ui.autenticacao.LoginViewModel
import pt.ipca.g15.campuscarpool.ui.destinoDaLigacao

/**
 * Toque num push de ponta a ponta, sem dispositivo (RF-F006): o `Intent` montado como
 * em `PedidosFirebaseService` (extras `viagemId` e `notificacaoId`) chega à `MainActivity`, que
 * guarda a viagem como ligação pendente; a navegação abre `viagem/{id}` quando há sessão.
 * Corre sem sessão (o Robolectric não tem o AndroidKeyStore), por isso não se marca como lida.
 */
@RunWith(RobolectricTestRunner::class)
class ToqueNoPushTest {
    /** O mesmo `Intent` que a notificação push abre ao ser tocada. */
    private fun intentoDoPush(viagemId: String) =
        Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .putExtra(PedidosFirebaseService.EXTRA_VIAGEM, viagemId)
            .putExtra(PedidosFirebaseService.EXTRA_NOTIFICACAO, "N1")

    /** O `LoginViewModel` que a atividade criou (o mesmo que a navegação usa). */
    private fun loginDa(atividade: MainActivity) =
        ViewModelProvider(atividade)[LoginViewModel::class.java]

    @Test fun aplicacaoFechadaAbreAViagemDoPush() {
        val intento = intentoDoPush(ID_VIAGEM)
        val atividade = Robolectric.buildActivity(MainActivity::class.java, intento)
            .setup()
            .get()
        val pendente = loginDa(atividade).ligacaoPendente.value
        assertEquals(LigacaoApp.Viagem(ID_VIAGEM), pendente)
        // Com sessão, a navegação vai para o detalhe da viagem; sem sessão, espera pelo login.
        assertEquals("viagem/$ID_VIAGEM", destinoDaLigacao(pendente!!, autenticado = true))
        assertNull(destinoDaLigacao(pendente, autenticado = false))
    }

    @Test fun aplicacaoAbertaRecebeOPushNoOnNewIntent() {
        val controlador = Robolectric.buildActivity(
            MainActivity::class.java,
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
        ).setup()
        assertNull(loginDa(controlador.get()).ligacaoPendente.value)
        controlador.newIntent(intentoDoPush(OUTRA_VIAGEM))
        val pendente = loginDa(controlador.get()).ligacaoPendente.value
        assertEquals(LigacaoApp.Viagem(OUTRA_VIAGEM), pendente)
    }

    @Test fun soUmGuidSegueComoIdDaNotificacao() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        fun intento(id: String) = Intent(contexto, MainActivity::class.java)
            .putExtra(PedidosFirebaseService.EXTRA_NOTIFICACAO, id)
        // A atividade é exportada: um id que não é GUID não chega a `PUT notificacoes/{id}/ler`.
        assertNull(idDaNotificacao(intento("a/b")))
        assertNull(idDaNotificacao(Intent(contexto, MainActivity::class.java)))
        assertEquals(OUTRA_VIAGEM, idDaNotificacao(intento(OUTRA_VIAGEM)))
    }
}

/** Segunda viagem dos testes do push (um GUID, como os que a API envia). */
private const val OUTRA_VIAGEM = "7c9e6679-7425-40de-944b-e07fc1f90ae7"
