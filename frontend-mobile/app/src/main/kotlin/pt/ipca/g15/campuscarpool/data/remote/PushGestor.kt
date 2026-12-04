package pt.ipca.g15.campuscarpool.data.remote

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import pt.ipca.g15.campuscarpool.data.session.SessaoManager

/**
 * Push FCM dos pedidos (I083, RF-F006): só com o consentimento do utilizador e, no Android 13+,
 * com a permissão de notificações. O consentimento pede-se ao iniciar sessão
 * (`PedirPushAoEntrar`, RC26-D2) e muda-se no ecrã Notificações. Guarda-se por utilizador, para
 * não passar para a conta seguinte no mesmo telemóvel.
 *
 * @param sessao sessão atual (com sessão, regista o token; sem sessão, apaga-o).
 * @param api pedidos `POST /dispositivos` e `DELETE /dispositivos`.
 * @param escopo onde correm os pedidos à API (nos testes, o escopo do teste).
 */
class PushGestor(
    private val context: Context,
    private val sessao: SessaoManager,
    private val api: ComunidadeApi,
    private val escopo: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val prefs = context.getSharedPreferences("push", Context.MODE_PRIVATE)

    init {
        escopo.launch {
            sessao.estado.collectLatest {
                if (it == null) eliminarToken() else sincronizar()
            }
        }
    }

    /** Chave do consentimento do utilizador atual, ou null sem sessão. */
    private fun chaveOptIn(): String? = sessao.estado.value?.utilizadorId?.let { "opt_in_$it" }

    /** Verdadeiro se o utilizador atual aceitou o push e o Android o permite. */
    fun permitido(): Boolean {
        val chave = chaveOptIn() ?: return false
        return prefs.getBoolean(chave, false) &&
            (
                Build.VERSION.SDK_INT < 33 ||
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
                )
    }

    /**
     * Verdadeiro se há sessão e o utilizador atual ainda não ativou nem desativou o push neste
     * dispositivo (não há consentimento guardado). Só nesse caso se pede a autorização ao entrar:
     * quem carregou em «Desativar push» não volta a ser ativado no início de sessão seguinte.
     */
    fun escolhaPorFazer(): Boolean {
        val chave = chaveOptIn() ?: return false
        return !prefs.contains(chave)
    }

    /** Guarda o consentimento do utilizador atual e regista o token deste dispositivo. */
    fun ativar() {
        val chave = chaveOptIn() ?: return
        prefs.edit { putBoolean(chave, true) }
        sincronizar()
    }

    /**
     * Retira o consentimento: primeiro avisa o backend (`DELETE /dispositivos` com `{ token }`),
     * para deixar de enviar push para este dispositivo, e só depois apaga o token local.
     */
    fun desativar() {
        chaveOptIn()?.let { chave -> prefs.edit { putBoolean(chave, false) } }
        val token = prefs.getString("token", null)
        escopo.launch {
            if (token != null && sessao.obterToken() != null) {
                ErrosApi.executarSemCorpo { api.removerDispositivo(TokenDispositivo(token)) }
            }
            eliminarToken()
        }
    }

    /** Token novo do FCM: guarda-o e, com consentimento, regista-o para o utilizador atual. */
    fun atualizar(token: String) {
        prefs.edit { putString("token", token) }
        val id = sessao.estado.value?.utilizadorId ?: return
        if (!permitido()) return
        escopo.launch {
            // A sessão pode ter mudado entretanto: só regista para o mesmo utilizador.
            if (sessao.estado.value?.utilizadorId == id) {
                ErrosApi.executarSemCorpo { api.dispositivo(TokenDispositivo(token)) }
            }
        }
    }

    /** Pede o token ao FCM (se houver configuração Firebase) e regista-o. */
    private fun sincronizar() {
        if (!permitido() ||
            sessao.obterToken() == null ||
            FirebaseApp.initializeApp(context) == null
        ) {
            return
        }
        FirebaseMessaging.getInstance().token.addOnSuccessListener { atualizar(it) }
    }

    /** Apaga o token guardado e, com Firebase configurado, o token do FCM. */
    private fun eliminarToken() {
        prefs.edit { remove("token") }
        if (FirebaseApp.initializeApp(context) != null) {
            FirebaseMessaging.getInstance().deleteToken()
        }
    }
}
