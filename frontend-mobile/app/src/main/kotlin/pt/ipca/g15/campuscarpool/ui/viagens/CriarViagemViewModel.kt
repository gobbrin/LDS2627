package pt.ipca.g15.campuscarpool.ui.viagens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pt.ipca.g15.campuscarpool.data.repository.ViagemRepository
import pt.ipca.g15.campuscarpool.domain.DataHoraFormatter
import pt.ipca.g15.campuscarpool.domain.model.CamposViagem
import pt.ipca.g15.campuscarpool.domain.model.Resultado

/** Estado do ecrã de criação de uma viagem. */
data class EstadoCriarViagem(
    val aGuardar: Boolean = false,
    /** Erros de validação por campo («origem», «destino», «data», «hora», «lugares»). */
    val errosCampos: Map<String, String> = emptyMap(),
    /** Erro da API (por exemplo, mapas em baixo); os dados ficam no formulário. */
    val erro: String? = null,
    /** Mensagem a mostrar depois de criar, com a rota calculada. */
    val aviso: String? = null,
    /** A viagem foi criada: o ecrã volta à lista. */
    val criada: Boolean = false
)

/**
 * Criação de uma viagem pelo condutor (RF-F002-01 a 06). Valida os campos com as mesmas regras da
 * alteração (`validarFormularioViagem`, RF-F002-16) e só chama a API com os dados certos.
 */
class CriarViagemViewModel(
    private val viagens: ViagemRepository,
    private val agora: () -> Instant = Instant::now
) : ViewModel() {
    private val atual = MutableStateFlow(EstadoCriarViagem())
    val estado = atual.asStateFlow()

    /**
     * Valida e cria a viagem (`POST /viagens`). Com sucesso, `criada` passa a verdadeiro e o aviso
     * diz a rota calculada; com falha (RF-F002-17), a mensagem da API fica junto do formulário.
     */
    fun criar(campos: CamposViagem) {
        if (atual.value.aGuardar) return
        val validado = validarFormularioViagem(campos, ocupados = 0, agora = agora())
        atual.update { it.copy(errosCampos = validado.erros, erro = null) }
        val dados = validado.dados ?: return
        atual.update { it.copy(aGuardar = true) }
        viewModelScope.launch {
            val r = viagens.criar(dados)
            atual.update {
                when (r) {
                    is Resultado.Sucesso -> {
                        val rota = DataHoraFormatter.rota(
                            r.valor.distanciaKm,
                            r.valor.duracaoMinutos
                        )
                        it.copy(
                            aGuardar = false,
                            criada = true,
                            aviso = "Viagem criada." + if (rota.isEmpty()) "" else " Rota: $rota."
                        )
                    }
                    // RF-F002-17: a mensagem explica a falha e os dados ficam no formulário.
                    is Resultado.Falha -> it.copy(aGuardar = false, erro = r.mensagem)
                }
            }
        }
    }

    /** O aviso já foi mostrado. */
    fun consumirAviso() = atual.update { it.copy(aviso = null) }

    /** A navegação já voltou depois de criar. */
    fun consumirCriada() = atual.update { it.copy(criada = false) }
}
