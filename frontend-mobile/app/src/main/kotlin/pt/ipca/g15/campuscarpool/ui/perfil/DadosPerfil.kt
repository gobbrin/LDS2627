package pt.ipca.g15.campuscarpool.ui.perfil

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import pt.ipca.g15.campuscarpool.R
import pt.ipca.g15.campuscarpool.domain.NumerosPt
import pt.ipca.g15.campuscarpool.domain.ValidacaoFormularios
import pt.ipca.g15.campuscarpool.domain.model.LigacaoPerfil
import pt.ipca.g15.campuscarpool.ui.AvatarCampus
import pt.ipca.g15.campuscarpool.ui.CartaoCampus
import pt.ipca.g15.campuscarpool.ui.Subtitulo

/**
 * Campos comuns aos dois perfis. Não recebe o email: é um dado que o perfil público não tem.
 * A classificação mostra a média e o número de avaliações, como no web (P-10, RF-F007-11). A
 * média passa por [NumerosPt.umaCasa], a mesma da pesquisa e do detalhe (RC27-C2): «4,3» em
 * qualquer língua do telemóvel.
 */
@Composable fun DadosPerfil(
    nome: String,
    curso: String?,
    instituicao: String?,
    ligacoes: List<LigacaoPerfil>,
    media: Double?,
    totalAvaliacoes: Int
) {
    CartaoCampus {
        AvatarCampus(nome)
        // O nome é o cabeçalho dos dados da pessoa (TalkBack), com o tamanho de sempre.
        Subtitulo(nome, MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.curso, curso ?: stringResource(R.string.nao_indicado)))
        Text(
            stringResource(
                R.string.instituicao,
                instituicao ?: stringResource(R.string.nao_indicada)
            )
        )
        Text(
            if (media == null) {
                stringResource(R.string.sem_avaliacoes)
            } else {
                stringResource(
                    R.string.avaliacao,
                    NumerosPt.umaCasa(media),
                    // «1 avaliação» ou «N avaliações»: o Android escolhe o singular ou o plural.
                    pluralStringResource(
                        R.plurals.total_avaliacoes,
                        totalAvaliacoes,
                        totalAvaliacoes
                    )
                )
            }
        )
    }
    ListaLigacoes(ligacoes)
}

// Apresenta a descrição ou o URL de cada ligação do perfil. Só as ligações http/https ficam
// clicáveis (RF-F001-15): os esquemas que o servidor aceita (RF-F001-16), embora ele valide o
// endereço de outra forma e limite o comprimento.
@Composable private fun ListaLigacoes(ligacoes: List<LigacaoPerfil>) {
    val abrir = LocalUriHandler.current
    Subtitulo(stringResource(R.string.ligacoes_externas))
    if (ligacoes.isEmpty()) {
        Text(stringResource(R.string.sem_ligacoes))
        return
    }
    Column {
        ligacoes.forEach { ligacao ->
            val texto = ligacao.descricao ?: ligacao.url
            if (ValidacaoFormularios.eLigacaoWeb(ligacao.url)) {
                // Sem nenhum browser instalado, o sistema recusa; não há nada a fazer aqui.
                TextButton(onClick = { runCatching { abrir.openUri(ligacao.url) } }) {
                    Text(texto)
                }
            } else {
                Text(texto)
            }
        }
    }
}
