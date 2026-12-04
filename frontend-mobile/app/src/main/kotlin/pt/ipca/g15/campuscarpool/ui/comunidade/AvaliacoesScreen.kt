package pt.ipca.g15.campuscarpool.ui.comunidade

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import pt.ipca.g15.campuscarpool.data.remote.AlteracaoAvaliacao
import pt.ipca.g15.campuscarpool.data.remote.AvaliacaoRegistada
import pt.ipca.g15.campuscarpool.data.remote.ComunidadeApi
import pt.ipca.g15.campuscarpool.data.remote.ErrosApi
import pt.ipca.g15.campuscarpool.data.remote.NovaAvaliacao
import pt.ipca.g15.campuscarpool.domain.model.Resultado
import pt.ipca.g15.campuscarpool.ui.Titulo

/** Participante de uma viagem concluída que o utilizador pode avaliar. `minha` a null = por avaliar. */
data class Participante(val id: String, val nome: String, val minha: Int?)

/**
 * Avaliações de uma viagem concluída (F007, I084). Lista o condutor e os passageiros aceites,
 * exceto o próprio utilizador, com a avaliação que ele já deu a cada um. Avaliar cria a avaliação
 * (RF-F007-01) ou, se já existir, altera-a (RF-F007-05): só há uma por par (RF-F007-04). O backend
 * confirma que a viagem está concluída e que ambos participaram (RF-F007-02, P-16).
 */
class AvaliacoesVm(api: ComunidadeApi, utilizadorId: () -> String?) :
    ComunidadeVm(api, utilizadorId) {
    var participantes by mutableStateOf(emptyList<Participante>())
        private set

    /** Verdadeiro se a última leitura falhou (o ecrã mostra o erro e «Tentar novamente»). */
    var leituraFalhou by mutableStateOf(false)
        private set

    /** Lê os participantes da viagem e a avaliação já dada a cada um. */
    fun carregar(viagemId: String) = tarefa {
        leituraFalhou = false
        lerParticipantes(viagemId)
    }

    /**
     * Guarda `valor` (1 a 5) para `participante`: `POST /avaliacoes` se ainda não o avaliou, ou
     * `PUT /avaliacoes/utilizadores/{id}` se já o avaliou. Um valor fora de 1 a 5 é ignorado.
     */
    fun avaliar(viagemId: String, participante: Participante, valor: Int) {
        if (valor !in 1..5) return
        tarefa {
            val guardada = if (participante.minha == null) {
                criar(viagemId, participante, valor)
            } else {
                obter { api.alterarAvaliacao(participante.id, AlteracaoAvaliacao(valor)) }
            }
            if (guardada != null) {
                mudarMinha(participante.id, guardada.classificacao)
                aviso = AVALIACAO_GUARDADA
            }
        }
    }

    /**
     * Cria a avaliação (`POST /avaliacoes`). Um 409 diz que já existe (por exemplo, dada noutro
     * dispositivo): mostra a mensagem, lê a avaliação existente e passa o participante a «alterar»
     * (UC-F007-01 E4, RC27-03). Devolve a avaliação criada, ou null.
     */
    private suspend fun criar(viagemId: String, p: Participante, valor: Int): AvaliacaoRegistada? {
        when (val r = ErrosApi.executar { api.avaliar(NovaAvaliacao(viagemId, p.id, valor)) }) {
            is Resultado.Sucesso -> return r.valor
            is Resultado.Falha -> {
                erro = r.mensagem
                if (r.status == 409) {
                    val existente = ErrosApi.executar { api.minhaAvaliacao(p.id) }
                    if (existente is Resultado.Sucesso) {
                        mudarMinha(p.id, existente.valor.classificacao)
                        aviso = PODE_ALTERAR
                    }
                }
                return null
            }
        }
    }

    /** Guarda no participante `id` a avaliação `valor` que o próprio lhe deu. */
    private fun mudarMinha(id: String, valor: Int) {
        participantes = participantes.map { if (it.id == id) it.copy(minha = valor) else it }
    }

    /**
     * Condutor e passageiros aceites da viagem, menos o próprio, cada um com a sua avaliação. Se
     * a leitura de alguma avaliação falhar sem ser 404, não mostra ninguém: mostra o erro e deixa
     * repetir, em vez de afirmar «Ainda não avaliaste.» (RC27-02).
     */
    private suspend fun lerParticipantes(viagemId: String) {
        participantes = emptyList()
        // `obter` já guarda o erro da API em `erro` quando devolve null.
        val viagem = obter { api.detalhe(viagemId) }
        val aceites = if (viagem != null) obter { api.passageiros(viagemId) } else null
        if (viagem == null || aceites == null) {
            leituraFalhou = true
            return
        }
        val condutor = viagem.condutorId to (viagem.condutor?.nome ?: "Condutor")
        val todos = listOf(condutor) + aceites.map { it.passageiroId to it.nome }
        val lidos = mutableListOf<Participante>()
        for ((id, nome) in todos.filter { (id, _) -> !eProprio(id) }) {
            when (val r = ErrosApi.executar { api.minhaAvaliacao(id) }) {
                is Resultado.Sucesso -> lidos += Participante(id, nome, r.valor.classificacao)
                is Resultado.Falha -> {
                    // 404: ainda não avaliou esta pessoa; não é um erro.
                    if (r.status != 404) {
                        erro = r.mensagem
                        leituraFalhou = true
                        return
                    }
                    lidos += Participante(id, nome, null)
                }
            }
        }
        participantes = lidos
    }

    companion object {
        const val AVALIACAO_GUARDADA = "Avaliação guardada."
        const val PODE_ALTERAR = "Já tinhas avaliado esta pessoa: escolhe outro valor para alterar."
    }
}

/**
 * Secção «Avaliar participantes» do detalhe de uma viagem concluída: um botão por valor de 1 a 5
 * para cada participante. As avaliações recebidas são anónimas (RF-F007-07): aqui só se vê a
 * avaliação que o próprio deu.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AvaliacoesScreen(
    viagemId: String,
    vm: AvaliacoesVm = obterVm(viagemId) { AvaliacoesVm(it.comunidadeApi, it.utilizadorAtual()) }
) {
    LaunchedEffect(viagemId) { vm.carregar(viagemId) }
    Titulo("Avaliar participantes")
    Estado(vm)
    if (vm.leituraFalhou) Botao("Tentar novamente", !vm.ocupado) { vm.carregar(viagemId) }
    for (p in vm.participantes) {
        Bloco {
            Text(p.nome)
            Text(p.minha?.let { "A tua avaliação: $it de 5" } ?: "Ainda não avaliaste.")
            // FlowRow: com o texto ampliado, os botões passam para a linha seguinte (RC27-14).
            FlowRow {
                for (valor in 1..5) {
                    // O TalkBack lê a quem e quanto: «Dar 3 de 5 a Rui» (RC27-13).
                    FilterChip(
                        selected = valor == p.minha,
                        enabled = !vm.ocupado && valor != p.minha,
                        onClick = { vm.avaliar(viagemId, p, valor) },
                        modifier = Modifier.semantics {
                            contentDescription =
                                "Dar $valor de 5 a ${p.nome}"
                        },
                        label = { Text("$valor") }
                    )
                }
            }
        }
    }
}
