package pt.ipca.g15.campuscarpool

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import pt.ipca.g15.campuscarpool.data.remote.PushGestor
import pt.ipca.g15.campuscarpool.data.session.SessaoManager
import pt.ipca.g15.campuscarpool.domain.model.TokenAcesso

/** Push (I083): `DELETE /dispositivos` ao desativar e consentimento por utilizador. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PushGestorTest {
    private val contexto = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = contexto.getSharedPreferences("push", Context.MODE_PRIVATE)
    private val api = ComunidadeApiFalsa()

    /** Sessão do utilizador `id` e gestor de push a correr no escopo do teste. */
    private fun TestScope.gestor(id: String = "A"): Pair<SessaoManager, PushGestor> {
        val sessao = SessaoManager(SessaoEmMemoria(), BACKEND, backgroundScope) { 0 }
        sessao.iniciar(TokenAcesso(tokenDeTeste(id), 3600))
        return sessao to PushGestor(contexto, sessao, api, backgroundScope)
    }

    @Test fun desativarAvisaOBackendComOTokenEApagaOLocal() = runTest {
        val (_, push) = gestor()
        runCurrent()
        prefs.edit().putString("token", "fcm-1").commit()
        push.desativar()
        runCurrent()
        assertEquals(listOf("DELETE dispositivos"), api.pedidos)
        assertEquals(setOf("token"), api.corpos.single().keySet())
        assertEquals("fcm-1", api.corpos.single().get("token").asString)
        assertNull(prefs.getString("token", null))
    }

    @Test fun desativarSemTokenNaoChamaAApi() = runTest {
        val (_, push) = gestor()
        runCurrent()
        prefs.edit().remove("token").commit()
        push.desativar()
        runCurrent()
        assertTrue(api.pedidos.isEmpty())
    }

    @Test fun consentimentoEPorUtilizador() = runTest {
        shadowOf(contexto).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val (sessao, push) = gestor("A")
        runCurrent()
        push.ativar()
        assertTrue(push.permitido())
        sessao.iniciar(TokenAcesso(tokenDeTeste("B"), 3600))
        runCurrent()
        assertFalse(push.permitido())
    }

    @Test fun escolhaPorFazerAteAtivarOuDesativar() = runTest {
        // RC26-D2: só se pede a autorização ao entrar a quem ainda não escolheu.
        val (sessao, push) = gestor("C")
        runCurrent()
        prefs.edit().clear().commit()
        assertTrue(push.escolhaPorFazer())
        push.ativar()
        assertFalse(push.escolhaPorFazer())
        sessao.iniciar(TokenAcesso(tokenDeTeste("D"), 3600))
        runCurrent()
        push.desativar()
        runCurrent()
        assertFalse(push.escolhaPorFazer())
    }

    @Test fun tokenNovoComConsentimentoRegistaSoOToken() = runTest {
        shadowOf(contexto).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val (_, push) = gestor("A")
        runCurrent()
        push.ativar()
        push.atualizar("fcm-2")
        runCurrent()
        assertEquals(listOf("POST dispositivos"), api.pedidos)
        assertEquals(setOf("token"), api.corpos.single().keySet())
    }
}
