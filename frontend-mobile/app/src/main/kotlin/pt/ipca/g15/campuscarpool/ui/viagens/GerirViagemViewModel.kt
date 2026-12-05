package pt.ipca.g15.campuscarpool.ui.viagens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pt.ipca.g15.campuscarpool.data.remote.RotaDaViagem
import pt.ipca.g15.campuscarpool.data.repository.ViagemRepository
import pt.ipca.g15.campuscarpool.domain.DataHoraFormatter
import pt.ipca.g15.campuscarpool.domain.model.CamposViagem
import pt.ipca.g15.campuscarpool.domain.model.DetalhesViagem
import pt.ipca.g15.campuscarpool.domain.model.EstadosViagem
import pt.ipca.g15.campuscarpool.domain.model.Resultado

/** Estado do ecrã de gestão de uma viagem pelo condutor (F002). */
data class EstadoGerirViagem(
    val aCarregar: Boolean = false,
    val viagem: DetalhesViagem? = null,
    val erroCarregar: String? = null,
    val podeRepetir: Boolean = false,
    /** Aumenta a cada leitura, para o formulário voltar aos valores do servidor. */
    val versao: Int = 0,
    val aGuardar: Boolean = false,
    val errosCampos: Map<String, String> = emptyMap(),
    val erro: String? = null,
    val aIndisponibilizar: Boolean = false,
    val erroIndisponibilizar: String? = null,
    /** Conclusão manual em curso e a sua falha (UC-F002-05, A1). */
    val aConcluir: Boolean = false,
    val erroConcluir: String? = null,
    val aviso: String? = null,
    /** Rota guardada (`GET /rotas/viagens/{id}`); null enquanto não chega ou se falhou. */
    val rota: RotaDaViagem? = null,
    /** Porque é que a rota guardada não aparece; não impede alterar a hora nem os lugares. */
    val erroRota: String? = null,
    /** Pré-visualização de `simular-alteracao` (I079): nada foi gravado. */
    val rotaSimulada: RotaDaViagem? = null,
    val aSimular: Boolean = false,
    val erroSimulacao: String? = null
) {
    /** Lugares já ocupados por passageiros aceites: oferecidos menos disponíveis (0 sem viagem). */
    val ocupados: Int
        get() = viagem?.let { it.lugaresOferecidos - it.lugaresDisponiveis } ?: 0

    /** Só uma viagem ativa e ainda por partir é alterável (RF-F002-07, RF-F002-11). */
    fun alteravel(agora: Instant = Instant.now()): Boolean {
        val partida = viagem?.let { DataHoraFormatter.instanteDe(it.partidaEm) }
        return viagem?.estado == EstadosViagem.ATIVA &&
            partida != null &&
            partida.isAfter(agora)
    }

    /**
     * Só uma viagem ativa que já partiu se conclui à mão (UC-F002-05, A1): o mesmo efeito da
     * conclusão automática (RF-F002-12) sem esperar pela chegada. O backend confirma.
     */
    fun podeConcluir(agora: Instant = Instant.now()): Boolean {
        val partida = viagem?.let { DataHoraFormatter.instanteDe(it.partidaEm) }
        return viagem?.estado == EstadosViagem.ATIVA &&
            partida != null &&
            !partida.isAfter(agora)
    }

    /** Valores do formulário a partir da viagem lida, na hora de Portugal; null sem viagem. */
    fun camposIniciais(): CamposViagem? {
        val partida = viagem?.let { DataHoraFormatter.campos(it.partidaEm) } ?: return null
        return CamposViagem(
            viagem.origem,
            viagem.destino,
            partida.data,
            partida.hora,
            viagem.lugaresOferecidos.toString()
        )
    }
}

/**
 * Gestão de uma viagem pelo condutor (F002): ler a viagem e a rota guardada, simular e guardar a
 * alteração (RF-F002-07), indisponibilizar (RF-F002-09) e concluir à mão (UC-F002-05, A1). A
 * criação está no [CriarViagemViewModel]; as validações do formulário são as mesmas nos dois
 * (`validarFormularioViagem`, RF-F002-16).
 */
class GerirViagemViewModel(
    private val viagens: ViagemRepository,
    private val utilizadorId: () -> String?,
    private val agora: () -> Instant = Instant::now
) : ViewModel() {
    private val atual = MutableStateFlow(EstadoGerirViagem())
    val estado = atual.asStateFlow()
    private var idAberto: String? = null
    private var leitura: Job? = null

    /** Pedido de `simular-alteracao` em curso, para o cancelar se os locais mudarem. */
    private var simulacao: Job? = null

    /** Só a primeira chamada lê: rodar o ecrã não volta a pedir nem apaga o que foi escrito. */
    fun abrir(id: String) {
        if (idAberto == id) return
        idAberto = id
        carregar(id)
    }

    /**
     * Lê a viagem (com os lugares oferecidos) e, por fim, a rota
     * guardada. Apaga a pré-visualização: depois de guardar, a rota nova é a guardada.
     */
    fun carregar(id: String) {
        leitura?.cancel()
        atual.update {
            it.copy(
                aCarregar = true,
                viagem = null,
                erroCarregar = null,
                podeRepetir = false,
                rota = null,
                erroRota = null
            )
        }
        limparSimulacao()
        leitura = viewModelScope.launch {
            val detalhe = viagens.obterDetalhe(id)
            if (detalhe is Resultado.Falha) return@launch falhaAoLer(detalhe)
            val viagem = (detalhe as Resultado.Sucesso).valor
            // O backend volta a confirmar em cada operação; isto só evita ações inúteis.
            if (!viagem.condutorId.equals(utilizadorId(), ignoreCase = true)) {
                return@launch semRepeticao("Só o condutor pode gerir esta viagem.")
            }
            atual.update {
                it.copy(
                    aCarregar = false,
                    viagem = viagem,
                    versao = it.versao + 1
                )
            }
            lerRota(id)
        }
    }

    /**
     * Lê a rota guardada para o mapa do ecrã de gestão (RF-F008-07, não chama os mapas).
     * Uma falha só fica escrita junto do mapa: a hora e os lugares continuam alteráveis.
     */
    private suspend fun lerRota(id: String) {
        when (val r = viagens.rota(id)) {
            is Resultado.Sucesso -> atual.update { it.copy(rota = r.valor) }
            is Resultado.Falha -> atual.update { it.copy(erroRota = r.mensagem) }
        }
    }

    /**
     * «Ver nova rota» (RF-F002-07, RF-F008-05, RF-F008-10, I079): pede à API a rota que a
     * viagem teria com a origem e o destino escritos, sem gravar. Só corre a pedido do condutor
     * (os mapas não se chamam ao escrever). Uma falha (409, 422, 502, 503, 504) fica junto
     * da pré-visualização e não impede guardar a hora ou os lugares.
     */
    fun simular(id: String, campos: CamposViagem) {
        if (atual.value.aSimular) return
        val origem = campos.origem.trim()
        val destino = campos.destino.trim()
        if (origem.isEmpty() || destino.isEmpty()) {
            atual.update { it.copy(rotaSimulada = null, erroSimulacao = LOCAIS_EM_FALTA) }
            return
        }
        atual.update { it.copy(aSimular = true, rotaSimulada = null, erroSimulacao = null) }
        simulacao = viewModelScope.launch {
            val r = viagens.simularAlteracao(id, origem, destino)
            atual.update {
                when (r) {
                    is Resultado.Sucesso -> it.copy(aSimular = false, rotaSimulada = r.valor)
                    is Resultado.Falha -> it.copy(aSimular = false, erroSimulacao = r.mensagem)
                }
            }
        }
    }

    /**
     * Apaga a pré-visualização: a origem ou o destino mudaram e a rota simulada já não vale. Um
     * cálculo ainda em curso é cancelado, porque traria a rota dos locais antigos.
     */
    fun limparSimulacao() {
        simulacao?.cancel()
        atual.update { it.copy(aSimular = false, rotaSimulada = null, erroSimulacao = null) }
    }

    /** Valida e altera a viagem (RF-F002-07); no 409 volta a ler o estado atual. */
    fun alterar(id: String, campos: CamposViagem) {
        if (ocupado()) return
        val dados = validar(campos, atual.value.ocupados) ?: return
        atual.update { it.copy(aGuardar = true) }
        viewModelScope.launch {
            when (val r = viagens.alterar(id, dados)) {
                is Resultado.Sucesso -> {
                    atual.update { it.copy(aGuardar = false, aviso = "Viagem atualizada.") }
                    carregar(id)
                }
                is Resultado.Falha -> {
                    atual.update { it.copy(aGuardar = false, erro = r.mensagem) }
                    // A viagem mudou entretanto (noutro dispositivo ou por um passageiro aceite).
                    if (r.status == CONFLITO) carregar(id)
                }
            }
        }
    }

    /** Indisponibiliza a viagem (RF-F002-09) e volta a lê-la. */
    fun indisponibilizar(id: String) {
        if (ocupado()) return
        atual.update {
            it.copy(aIndisponibilizar = true, erro = null, erroIndisponibilizar = null)
        }
        viewModelScope.launch {
            when (val r = viagens.indisponibilizar(id)) {
                is Resultado.Sucesso -> {
                    atual.update {
                        it.copy(aIndisponibilizar = false, aviso = "Viagem indisponibilizada.")
                    }
                    carregar(id)
                }
                is Resultado.Falha -> if (r.status == CONFLITO) {
                    // Já não está ativa: a mensagem fica junto do estado atualizado.
                    atual.update { it.copy(aIndisponibilizar = false, erro = r.mensagem) }
                    carregar(id)
                } else {
                    atual.update {
                        it.copy(aIndisponibilizar = false, erroIndisponibilizar = r.mensagem)
                    }
                }
            }
        }
    }

    /**
     * Conclui a viagem à mão (UC-F002-05, A1): o backend cancela os pedidos pendentes
     * (RF-F004-19) e os participantes passam a poder avaliar-se. Depois volta a ler a viagem;
     * um 409 (ainda por partir ou já não ativa) fica junto do estado atualizado.
     */
    fun concluir(id: String) {
        if (ocupado()) return
        atual.update { it.copy(aConcluir = true, erro = null, erroConcluir = null) }
        viewModelScope.launch {
            when (val r = viagens.concluir(id)) {
                is Resultado.Sucesso -> {
                    atual.update { it.copy(aConcluir = false, aviso = "Viagem concluída.") }
                    carregar(id)
                }
                is Resultado.Falha -> if (r.status == CONFLITO) {
                    atual.update { it.copy(aConcluir = false, erro = r.mensagem) }
                    carregar(id)
                } else {
                    atual.update { it.copy(aConcluir = false, erroConcluir = r.mensagem) }
                }
            }
        }
    }

    /** O aviso já foi mostrado. */
    fun consumirAviso() = atual.update { it.copy(aviso = null) }

    // Indica se alguma operação de escrita da viagem está em curso, para impedir ações em simultâneo.
    private fun ocupado() =
        atual.value.aGuardar || atual.value.aIndisponibilizar || atual.value.aConcluir

    /** Valida os campos (RF-F002-16) e mostra os erros; devolve os dados a enviar, ou null. */
    private fun validar(campos: CamposViagem, ocupados: Int) =
        validarFormularioViagem(campos, ocupados, agora()).also { validado ->
            atual.update {
                it.copy(errosCampos = validado.erros, erro = null, erroIndisponibilizar = null)
            }
        }.dados

    // Atualiza o ecrã após uma falha de leitura. Só oferece nova tentativa quando a resposta é diferente de 404.
    private fun falhaAoLer(falha: Resultado.Falha) = if (falha.status == NAO_ENCONTRADO) {
        semRepeticao("Viagem não encontrada.")
    } else {
        atual.update {
            it.copy(aCarregar = false, erroCarregar = falha.mensagem, podeRepetir = true)
        }
    }

    private fun semRepeticao(mensagem: String) = atual.update {
        it.copy(aCarregar = false, erroCarregar = mensagem, podeRepetir = false)
    }

    private companion object {
        const val NAO_ENCONTRADO = 404
        const val CONFLITO = 409
        const val LOCAIS_EM_FALTA = "Indica a origem e o destino para ver a nova rota."
    }
}
