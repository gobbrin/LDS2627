package pt.ipca.g15.campuscarpool

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import pt.ipca.g15.campuscarpool.data.remote.PedidosFirebaseService
import pt.ipca.g15.campuscarpool.data.remote.PushGestor
import pt.ipca.g15.campuscarpool.data.session.SessaoManager
import pt.ipca.g15.campuscarpool.domain.model.TokenAcesso
import pt.ipca.g15.campuscarpool.ui.comunidade.PedirPushAoEntrar

/**
 * Push ao iniciar sessão (RC26-D2) e canal próprio dos push (RC26-D1). O diálogo real do
 * Android e a entrega FCM só se veem num telemóvel; aqui a permissão já vem dada pelo Robolectric
 * e o Android responde sem diálogo.
 */
@RunWith(RobolectricTestRunner::class)
class PushAoEntrarTest {
    @get:Rule val compose = createComposeRule()
    private val contexto = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = contexto.getSharedPreferences("push", Context.MODE_PRIVATE)
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val sessao = SessaoManager(SessaoEmMemoria(), BACKEND, escopo) { 0 }
    private lateinit var push: PushGestor

    @Before fun preparar() {
        prefs.edit().clear().commit()
        shadowOf(contexto).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        sessao.iniciar(TokenAcesso(tokenDeTeste("A"), 3600))
        push = PushGestor(contexto, sessao, ComunidadeApiFalsa(), escopo)
    }

    @After fun limpar() = escopo.cancel()

    @Test fun aoEntrarComAPermissaoDadaAtivaOPush() {
        compose.setContent { PedirPushAoEntrar(push) }
        compose.waitForIdle()
        assertTrue(push.permitido())
    }

    @Test fun quemDesativouNaoVoltaASerAtivadoAoEntrar() {
        push.desativar()
        compose.setContent { PedirPushAoEntrar(push) }
        compose.waitForIdle()
        assertFalse(push.permitido())
    }

    @Test fun oArranqueCriaOCanalQueOManifestoIndicaAoFcm() {
        // A aplicação de teste é a `CampusCarpoolApplication`: o `onCreate` já correu.
        val manager = contexto.getSystemService(NotificationManager::class.java)
        assertNotNull(manager.getNotificationChannel(PedidosFirebaseService.CANAL))
        val metadados = contexto.packageManager
            .getApplicationInfo(contexto.packageName, PackageManager.GET_META_DATA).metaData
        assertEquals(
            PedidosFirebaseService.CANAL,
            metadados.getString("com.google.firebase.messaging.default_notification_channel_id")
        )
    }
}
