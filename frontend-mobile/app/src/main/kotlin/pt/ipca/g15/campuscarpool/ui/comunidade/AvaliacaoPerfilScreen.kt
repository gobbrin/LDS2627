package pt.ipca.g15.campuscarpool.ui.comunidade

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import pt.ipca.g15.campuscarpool.data.remote.AlteracaoAvaliacao
import pt.ipca.g15.campuscarpool.data.remote.AvaliacaoRegistada
import pt.ipca.g15.campuscarpool.data.remote.ComunidadeApi
import pt.ipca.g15.campuscarpool.data.remote.ErrosApi
import pt.ipca.g15.campuscarpool.data.remote.NovaAvaliacao
import pt.ipca.g15.campuscarpool.data.remote.ResumoAvaliacoes
import pt.ipca.g15.campuscarpool.domain.model.Resultado

/**
 * Estado do bloco «A tua avaliação» no perfil de outra pessoa:
 * - `A_CARREGAR`: à espera de `/minha` (e, se preciso, de `/viagem-comum`);
 * - `ERRO`: uma leitura falhou sem ser 404; mostra o erro e «Tentar novamente»;
 * - `AVALIADA`: já há avaliação própria, que se altera com `PUT`;
 * - `POR_AVALIAR`: ainda não há, mas viajaram juntos; cria-se com `POST`;
 * - `SEM_VIAGEM`: não viajaram juntos numa viagem concluída; não há botões.
 */
enum class EstadoAvaliacaoPerfil { A_CARREGAR, ERRO, AVALIADA, POR_AVALIAR, SEM_VIAGEM }

/**
 * Avaliação dada a outra pessoa, a partir do perfil dela (UC-F007-01 a 03, RC27-D1). Lê `/minha`:
 * com 200 mostra o valor e altera-o com `PUT`; com 404 lê `/viagem-comum`: com 200 permite criar
 * com `POST`, com 404 explica que só se avalia depois de viajarem juntos. Depois de guardar, lê
 * de novo a média e o número (`resumo`), para o perfil os mostrar sem recarregar (RF-F007-09).
 */
class AvaliacaoPerfilVm(api: ComunidadeApi, utilizadorId: () -> String?) :
    ComunidadeVm(api, utilizadorId) {
    var estado by mutableStateOf(EstadoAvaliacaoPerfil.A_CARREGAR)
        private set

    /** Avaliação que o próprio já deu; null enquanto não houver. */
    var minha by mutableStateOf<AvaliacaoRegistada?>(null)
        private set

    /** Média e número lidos depois de guardar; null enquanto não se guardou nada. */
    var resumo by mutableStateOf<ResumoAvaliacoes?>(null)
        private set

    /** Viagem concluída em comum, necessária ao `POST`. */
    private var viagemId: String? = null

    /** Lê a avaliação própria dada a `avaliadoId`; sem ela (404), procura a viagem em comum. */
    fun carregar(avaliadoId: String) = tarefa {
        estado = EstadoAvaliacaoPerfil.A_CARREGAR
        when (val r = ErrosApi.executar { api.minhaAvaliacao(avaliadoId) }) {
            is Resultado.Sucesso -> mostrar(r.valor)
            is Resultado.Falha -> {
                // 404: ainda não avaliou; só pode criar se viajaram juntos.
                if (r.status == 404) procurarViagemEmComum(avaliadoId) else falhou(r.mensagem)
            }
        }
    }

    /** Sem avaliação própria: só se pode criar se houver uma viagem concluída em comum. */
    private suspend fun procurarViagemEmComum(avaliadoId: String) {
        when (val r = ErrosApi.executar { api.viagemEmComum(avaliadoId) }) {
            is Resultado.Sucesso -> {
                viagemId = r.valor.viagemId
                estado = EstadoAvaliacaoPerfil.POR_AVALIAR
            }
            is Resultado.Falha -> {
                if (r.status == 404) {
                    estado = EstadoAvaliacaoPerfil.SEM_VIAGEM
                } else {
                    falhou(r.mensagem)
                }
            }
        }
    }

    /** Uma leitura falhou sem ser 404: nunca se afirma «ainda não avaliaste» (RC27-02). */
    private fun falhou(mensagem: String) {
        erro = mensagem
        estado = EstadoAvaliacaoPerfil.ERRO
    }

    /** Mostra a avaliação própria; a partir daqui altera-se com `PUT`. */
    private fun mostrar(avaliacao: AvaliacaoRegistada) {
        minha = avaliacao
        estado = EstadoAvaliacaoPerfil.AVALIADA
    }

    /**
     * Cria a avaliação (`POST /avaliacoes`). Um 409 diz que já existe (dada noutro dispositivo):
     * mostra a mensagem, lê-a e passa a «alterar» (UC-F007-01 E4, RC27-03). Devolve a avaliação
     * criada, ou null.
     */
    private suspend fun criar(viagem: String, avaliadoId: String, valor: Int): AvaliacaoRegistada? {
        when (val r = ErrosApi.executar { api.avaliar(NovaAvaliacao(viagem, avaliadoId, valor)) }) {
            is Resultado.Sucesso -> return r.valor
            is Resultado.Falha -> {
                erro = r.mensagem
                if (r.status == 409) {
                    val existente = ErrosApi.executar { api.minhaAvaliacao(avaliadoId) }
                    if (existente is Resultado.Sucesso) {
                        mostrar(existente.valor)
                        aviso = AvaliacoesVm.PODE_ALTERAR
                    }
                }
                return null
            }
        }
    }

    /**
     * Guarda `valor` (1 a 5): `POST /avaliacoes` com a viagem em comum se ainda não avaliou, ou
     * `PUT /avaliacoes/utilizadores/{id}` se já avaliou. Um valor fora de 1 a 5 é ignorado.
     */
    fun avaliar(avaliadoId: String, valor: Int) {
        if (valor !in 1..5) return
        tarefa {
            val viagem = viagemId
            val guardada = if (estado == EstadoAvaliacaoPerfil.POR_AVALIAR && viagem != null) {
                criar(viagem, avaliadoId, valor)
            } else {
                obter { api.alterarAvaliacao(avaliadoId, AlteracaoAvaliacao(valor)) }
            }
            if (guardada != null) {
                mostrar(guardada)
                aviso = AvaliacoesVm.AVALIACAO_GUARDADA
                resumo = obter { api.resumoAvaliacoes(avaliadoId) } ?: resumo
            }
        }
    }
}

/**
 * Bloco «A tua avaliação» do perfil de `avaliadoId`. No próprio perfil não aparece nem chama a
 * API (ninguém se avalia a si próprio, RF-F007-03).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AvaliacaoPerfil(avaliadoId: String, vm: AvaliacaoPerfilVm) {
    if (vm.eProprio(avaliadoId)) return
    LaunchedEffect(avaliadoId) { vm.carregar(avaliadoId) }
    Text(
        "A tua avaliação",
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() }
    )
    when (vm.estado) {
        EstadoAvaliacaoPerfil.A_CARREGAR -> Text("A carregar a tua avaliação…")
        EstadoAvaliacaoPerfil.ERRO -> {
            Estado(vm)
            Botao("Tentar novamente", !vm.ocupado) { vm.carregar(avaliadoId) }
        }
        EstadoAvaliacaoPerfil.SEM_VIAGEM ->
            Text("Só podes avaliar esta pessoa depois de viajarem juntos.")
        EstadoAvaliacaoPerfil.AVALIADA, EstadoAvaliacaoPerfil.POR_AVALIAR -> {
            val atual = vm.minha?.classificacao
            Text(atual?.let { "A tua avaliação: $it de 5" } ?: "Ainda não avaliaste esta pessoa.")
            Estado(vm)
            // FlowRow: com o texto ampliado, os botões passam para a linha seguinte.
            FlowRow {
                for (valor in 1..5) {
                    // O TalkBack lê quanto se dá (RC27-13); o nome é o do perfil aberto.
                    FilterChip(
                        selected = valor == atual,
                        enabled = !vm.ocupado && valor != atual,
                        onClick = { vm.avaliar(avaliadoId, valor) },
                        modifier = Modifier.semantics { contentDescription = "Dar $valor de 5" },
                        label = { Text("$valor") }
                    )
                }
            }
        }
    }
}
