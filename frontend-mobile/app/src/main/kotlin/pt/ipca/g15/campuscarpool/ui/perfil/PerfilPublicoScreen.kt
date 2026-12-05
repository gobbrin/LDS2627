package pt.ipca.g15.campuscarpool.ui.perfil

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import pt.ipca.g15.campuscarpool.R
import pt.ipca.g15.campuscarpool.ui.EcraDeslocavel
import pt.ipca.g15.campuscarpool.ui.MensagemErro
import pt.ipca.g15.campuscarpool.ui.Titulo
import pt.ipca.g15.campuscarpool.ui.comunidade.AvaliacaoPerfil
import pt.ipca.g15.campuscarpool.ui.comunidade.AvaliacaoPerfilVm

/**
 * Perfil público de outro utilizador (RF-F001-19), sem email (P-10). Com `avaliacao`, mostra
 * também o bloco «A tua avaliação» (RC27-D1); depois de o utilizador guardar, a média e o número
 * vêm do resumo lido de novo por esse ViewModel (RF-F007-09). Com `enviarMensagem`, mostra
 * «Enviar mensagem», que abre a conversa com esta pessoa (id, nome; RF-F005-01, P-15); quem
 * chama não o passa no próprio perfil (a API recusa mensagens para si próprio).
 */
@Composable
fun PerfilPublicoScreen(
    estado: EstadoPerfilPublico,
    repetir: () -> Unit,
    voltar: () -> Unit,
    avaliacao: AvaliacaoPerfilVm? = null,
    enviarMensagem: ((String, String) -> Unit)? = null
) {
    val perfil = estado.perfil
    EcraDeslocavel {
        Titulo(stringResource(R.string.perfil_publico))
        when {
            perfil != null -> {
                // Antes de guardar uma avaliação, vale o que veio com o perfil.
                val resumo = avaliacao?.resumo
                DadosPerfil(
                    perfil.nome,
                    perfil.curso,
                    perfil.instituicao,
                    perfil.ligacoesExternas,
                    resumo?.classificacaoMedia ?: perfil.classificacaoMedia,
                    resumo?.totalAvaliacoes ?: perfil.totalAvaliacoes
                )
                if (enviarMensagem != null) {
                    Button(onClick = { enviarMensagem(perfil.id, perfil.nome) }) {
                        Text(stringResource(R.string.enviar_mensagem))
                    }
                }
                if (avaliacao != null) AvaliacaoPerfil(perfil.id, avaliacao)
            }
            estado.aCarregar -> Text(stringResource(R.string.a_carregar))
            estado.naoEncontrado -> Text(stringResource(R.string.perfil_nao_encontrado))
            else -> {
                MensagemErro(estado.erro)
                Button(onClick = repetir) { Text(stringResource(R.string.tentar)) }
            }
        }
        TextButton(onClick = voltar) { Text(stringResource(R.string.voltar)) }
    }
}
