package pt.ipca.g15.campuscarpool.ui.comunidade

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import java.time.Instant
import kotlinx.coroutines.launch
import pt.ipca.g15.campuscarpool.data.remote.ComunidadeApi
import pt.ipca.g15.campuscarpool.data.remote.ErrosApi
import pt.ipca.g15.campuscarpool.data.remote.PassageiroDaViagem
import pt.ipca.g15.campuscarpool.data.remote.PedidoASimular
import pt.ipca.g15.campuscarpool.data.remote.PedidoNovo
import pt.ipca.g15.campuscarpool.data.remote.PontosDoPedido
import pt.ipca.g15.campuscarpool.data.remote.Simulacao
import pt.ipca.g15.campuscarpool.domain.DataHoraFormatter
import pt.ipca.g15.campuscarpool.domain.NumerosPt
import pt.ipca.g15.campuscarpool.domain.model.DetalhesViagem
import pt.ipca.g15.campuscarpool.domain.model.EstadosViagem
import pt.ipca.g15.campuscarpool.domain.model.ParticipacaoPropria
import pt.ipca.g15.campuscarpool.domain.model.Resultado
import pt.ipca.g15.campuscarpool.ui.Titulo

/**
 * Pedido do passageiro numa viagem (RF-F004-01, RF-F004-22): mostra o impacto do pedido antes de
 * o enviar (não grava nada), envia-o e cancela o pedido ativo (RF-F004-15; o aceite só antes da
 * partida, RF-F004-16). P-20: é preciso pelo menos um ponto; o que ficar vazio é a origem ou o
 * destino da viagem e vai a null, que o Gson não envia.
 */
class PedidoPassageiroVm(api: ComunidadeApi, utilizadorId: () -> String?) :
    ComunidadeVm(api, utilizadorId) {
    /** Resultado da última simulação do pedido, ou null. */
    var simulacao by mutableStateOf<Simulacao?>(null)
        private set

    /** Pede a simulação do pedido com os pontos escritos (`POST viagens/{id}/simular-pedido`). */
    fun simular(viagemId: String, recolha: String, destino: String) {
        if (semPontos(recolha, destino)) return
        val pontos = PontosDoPedido(ponto(recolha), ponto(destino))
        tarefa {
            simulacao = null
            simulacao = obter { api.simularPedido(viagemId, pontos) }
        }
    }

    /**
     * Envia o pedido de participação (`POST pedidos`). Se correr bem, esquece a simulação e chama
     * `depois` (o ecrã relê o detalhe, que passa a trazer o pedido em `minhaParticipacao`).
     */
    fun enviar(viagemId: String, recolha: String, destino: String, depois: () -> Unit) {
        if (semPontos(recolha, destino)) return
        val pedido = PedidoNovo(viagemId, ponto(recolha), ponto(destino))
        tarefa {
            if (obter { api.pedir(pedido) } != null) {
                simulacao = null
                depois()
            }
        }
    }

    /**
     * Esquece a simulação mostrada. O ecrã chama-a quando a recolha ou o destino mudam: o resultado
     * deixava de ser o dos pontos que vão ser enviados (RF-F004-22, RC24-01; o web faz o mesmo).
     */
    fun esquecerSimulacao() {
        simulacao = null
    }

    /**
     * Cancela o pedido pendente ou aceite do próprio (`POST participacoes/{id}/cancelar`,
     * RF-F004-15, RF-F004-16). Recebe o `id` de `minhaParticipacao`. Se correr bem, chama `depois`
     * (o ecrã relê o detalhe: o formulário volta e os lugares podem mudar).
     */
    fun cancelar(pedido: String, depois: () -> Unit) = tarefa {
        if (executar { api.decidir(pedido, "cancelar") }) depois()
    }

    /** P-20: devolve true, com o erro no ecrã, se a recolha e o destino estão os dois vazios. */
    private fun semPontos(recolha: String, destino: String): Boolean {
        if (recolha.isNotBlank() || destino.isNotBlank()) return false
        falha(SEM_PONTOS)
        return true
    }

    /** Ponto escrito pelo utilizador, sem espaços; vazio passa a null (extremo da viagem, P-20). */
    private fun ponto(texto: String): String? = texto.trim().ifBlank { null }

    companion object {
        const val SEM_PONTOS = "Indica pelo menos um ponto (recolha ou destino)."
    }
}

/**
 * Gestão dos pedidos pelo condutor (RF-F004-09 a RF-F004-12, P-13): pedidos pendentes, simulação
 * de cada um, aceitar ou rejeitar, e os passageiros aceites com os seus pontos.
 */
class GestaoPedidosVm(api: ComunidadeApi, utilizadorId: () -> String?) :
    ComunidadeVm(api, utilizadorId) {
    /** Viagem do condutor cujos pedidos se gerem. */
    var viagemId: String? = null
        private set

    /**
     * Pedidos pendentes e passageiros aceites da viagem. Cada lista fica null enquanto não foi lida
     * com sucesso: o ecrã só diz «não há» quando a API devolveu uma lista vazia (O2 do 68).
     */
    var pendentes by mutableStateOf<List<PassageiroDaViagem>?>(null)
        private set
    var aceites by mutableStateOf<List<PassageiroDaViagem>?>(null)
        private set

    /** Resultado da última simulação de um pedido pendente. */
    var simulacao by mutableStateOf<Simulacao?>(null)
        private set

    /** Pedido cuja simulação já se tentou (com resultado ou com erro dos mapas). */
    var pedidoSimulado by mutableStateOf<String?>(null)
        private set

    /** Abre a viagem `id`: esquece a simulação e lê as duas listas. */
    fun carregar(id: String) {
        viagemId = id
        tarefa {
            limparSimulacao()
            lerListas()
        }
    }

    /**
     * Evento do hub (`EventosPedido`): relê as listas sem o indicador «ocupado», por isso corre
     * mesmo com uma tarefa em curso. A simulação mantém-se enquanto o pedido simulado estiver
     * pendente, para «Aceitar» não se desativar a meio da decisão (RF-F004-09, como o web).
     * Uma falha nesta releitura não apaga as listas nem mostra um erro que o condutor não pediu
     * (RC24-15, como o detalhe e o web).
     */
    fun recarregarEmFundo() {
        viewModelScope.launch {
            lerListasEmFundo()
            val simulado = pedidoSimulado
            if (simulado != null && pendentes.orEmpty().none { it.id == simulado }) {
                limparSimulacao()
            }
        }
    }

    /**
     * Simula a rota com o pedido pendente (RF-F004-09). Com os mapas em baixo a simulação falha,
     * mas o condutor pode decidir na mesma (contrato da I112: aceitar não depende dos mapas).
     * Um 409 não é uma falha dos mapas: o pedido já não está pendente, a viagem está cheia ou já
     * não está ativa. Aí não se oferece «decidir na mesma» e as listas são relidas (RC24-14).
     */
    fun simular(pedido: String) {
        val v = viagemId ?: return
        tarefa {
            simulacao = null
            when (val r = ErrosApi.executar { api.simular(v, PedidoASimular(pedido)) }) {
                is Resultado.Sucesso -> {
                    simulacao = r.valor
                    pedidoSimulado = pedido
                }
                is Resultado.Falha -> {
                    erro = r.mensagem
                    if (r.status == 409) {
                        lerListas()
                    } else {
                        pedidoSimulado = pedido
                        aviso = SIMULACAO_FALHOU
                    }
                }
            }
        }
    }

    /**
     * Aceita (RF-F004-10) ou rejeita (RF-F004-12) um pedido. Aceitar só depois de tentar simular
     * esse pedido. Se correr bem, esquece a simulação, relê as listas e chama `depois` (o detalhe
     * relê a viagem: aceitar ocupa um lugar).
     */
    fun decidir(pedido: String, acao: String, depois: () -> Unit = {}) {
        if (acao !in ACOES) return
        if (acao == "aceitar" && pedidoSimulado != pedido) return
        tarefa {
            when (val r = ErrosApi.executarSemCorpo { api.decidir(pedido, acao) }) {
                is Resultado.Sucesso -> {
                    limparSimulacao()
                    lerListas()
                    depois()
                }
                is Resultado.Falha -> {
                    erro = r.mensagem
                    // 409: o pedido mudou entretanto (por exemplo, o passageiro cancelou, o que
                    // não chega pelo hub, P-21). Relê-se, para o cartão não ficar com os botões.
                    if (r.status == 409) {
                        limparSimulacao()
                        lerListas()
                    }
                }
            }
        }
    }

    /** Esquece a última simulação: «Aceitar» volta a exigir simular. */
    private fun limparSimulacao() {
        simulacao = null
        pedidoSimulado = null
    }

    /**
     * Lê os pedidos pendentes e os passageiros aceites da viagem. Uma falha (por exemplo, sem
     * ligação) fica escrita em `erro` e não troca a lista: mantém-se a que já estava, ou nenhuma se
     * ainda não foi lida, em vez de se dizer que não há pedidos (O2 do 68).
     */
    private suspend fun lerListas() {
        val id = viagemId ?: return
        obter { api.pendentes(id) }?.let { pendentes = it }
        obter { api.passageiros(id) }?.let { aceites = it }
    }

    /** Como [lerListas], mas cada lista só muda se o pedido correr bem, e sem escrever em `erro`. */
    private suspend fun lerListasEmFundo() {
        val id = viagemId ?: return
        val novosPendentes = ErrosApi.executar { api.pendentes(id) }
        if (novosPendentes is Resultado.Sucesso) pendentes = novosPendentes.valor
        val novosAceites = ErrosApi.executar { api.passageiros(id) }
        if (novosAceites is Resultado.Sucesso) aceites = novosAceites.valor
    }

    companion object {
        val ACOES = setOf("aceitar", "rejeitar")
        const val SIMULACAO_FALHOU = "Não foi possível simular; podes decidir na mesma."
    }
}

/**
 * Participações dentro do detalhe da viagem (RF-F003, RF-F004). O condutor gere os pedidos
 * (`GestaoPedidosVm`); o passageiro simula e envia o seu pedido, ou vê e cancela o que já tem
 * (`PedidoPassageiroVm`, com `minhaParticipacao` do detalhe). Os pedidos de todas as viagens
 * estão no separador «Participações» da comunidade (`MeusPedidosScreen`).
 *
 * @param viagem detalhe já lido pelo ecrã do detalhe.
 * @param souCondutor se quem vê é o condutor da viagem.
 * @param atualizarViagem relê o detalhe depois de uma ação (os lugares podem mudar).
 * @param abrirPerfil abre o perfil público de um passageiro (id): o condutor vê a avaliação antes
 *   de decidir (UC-F004-02 passo 2, RC24-09) e é no perfil que envia a mensagem (RF-F005-01).
 */
@Composable
fun ParticipacoesScreen(
    viagem: DetalhesViagem,
    souCondutor: Boolean,
    atualizarViagem: () -> Unit,
    abrirPerfil: (String) -> Unit = {},
    gestao: GestaoPedidosVm = obterVm(viagem.id) {
        GestaoPedidosVm(it.comunidadeApi, it.utilizadorAtual())
    },
    passageiro: PedidoPassageiroVm = obterVm(viagem.id) {
        PedidoPassageiroVm(it.comunidadeApi, it.utilizadorAtual())
    }
) {
    Titulo("Participações")
    if (souCondutor) {
        PedidosDoCondutor(gestao, viagem.id, atualizarViagem, abrirPerfil)
    } else {
        PedidoDoPassageiro(passageiro, viagem, atualizarViagem)
    }
}

/**
 * Formulário do passageiro: pontos opcionais (P-20), simulação do impacto e envio do pedido.
 * Numa viagem que não aceita pedidos mostra só o motivo ([motivoSemPedido]). Quem já tem um
 * pedido pendente ou aceite nesta viagem (`minhaParticipacao`, RF-F004-06) vê o estado e
 * «Cancelar» em vez do formulário (a API recusaria um segundo pedido com 409).
 *
 * @param depoisDeAlterar chamado depois de enviar ou cancelar: o ecrã relê o detalhe.
 */
@Composable
private fun PedidoDoPassageiro(
    vm: PedidoPassageiroVm,
    v: DetalhesViagem,
    depoisDeAlterar: () -> Unit
) {
    var recolha by rememberSaveable { mutableStateOf("") }
    var destino by rememberSaveable { mutableStateOf("") }
    Estado(vm)
    TextoComSeta("${v.origem} → ${v.destino} · ${textoDosLugares(v.lugaresDisponiveis)}")
    val ativo = v.minhaParticipacao
    if (ativo != null) {
        PedidoAtivo(vm, ativo, v.podeCancelarPedido(), depoisDeAlterar)
        return
    }
    // Numa viagem que já não aceita pedidos, diz porquê em vez de mostrar o formulário (RC24-11).
    motivoSemPedido(v)?.let {
        Text(it)
        return
    }
    // Mudar um ponto apaga a simulação anterior, que já não corresponde ao pedido (RC24-01).
    Campo("Recolha (opcional)", recolha) {
        recolha = it
        vm.esquecerSimulacao()
    }
    Campo("Destino (opcional)", destino) {
        destino = it
        vm.esquecerSimulacao()
    }
    Text(
        "Indica pelo menos um ponto. O que deixares vazio é a origem ou o destino " +
            "da viagem. O pedido aguarda aprovação e não reserva um lugar."
    )
    // A viagem aceita pedidos (`motivoSemPedido` acima); a falta de pontos (P-20) é avisada pelo
    // ViewModel ao tocar.
    val podePedir = !vm.ocupado
    Botao("Ver o impacto do meu pedido", podePedir) { vm.simular(v.id, recolha, destino) }
    vm.simulacao?.let { ResultadoSimulacao(it) }
    Botao("Enviar pedido", podePedir) {
        vm.enviar(v.id, recolha, destino, depoisDeAlterar)
    }
}

/**
 * Estado do pedido ativo do próprio (`minhaParticipacao`) e o botão «Cancelar», com confirmação
 * (só o passageiro cancela, AD-001; RF-F004-15, RF-F004-16). O botão só aparece se o pedido ainda
 * se pode cancelar (`podeCancelar`): um pedido aceite numa viagem que já partiu fica como está.
 */
@Composable
private fun PedidoAtivo(
    vm: PedidoPassageiroVm,
    ativo: ParticipacaoPropria,
    podeCancelar: Boolean,
    depoisDeCancelar: () -> Unit
) {
    // Verdadeiro enquanto o diálogo de confirmação está aberto.
    var aConfirmar by remember { mutableStateOf(false) }
    // Verdadeiro depois de cancelar este pedido e até o ecrã reler a viagem: evita um segundo
    // cancelamento, que a API recusaria com 409. Volta a falso se o pedido for outro.
    var cancelado by remember(ativo.id) { mutableStateOf(false) }
    Text("Já tens um pedido ${ativo.estado.lowercase()} nesta viagem.")
    if (!cancelado) {
        if (podeCancelar) {
            Botao("Cancelar", !vm.ocupado) { aConfirmar = true }
        } else {
            Text("Este pedido aceite já não se pode cancelar: a viagem já partiu.")
        }
    }
    if (aConfirmar) {
        Confirmacao(
            "cancelar",
            confirmar = {
                aConfirmar = false
                vm.cancelar(ativo.id) {
                    cancelado = true
                    depoisDeCancelar()
                }
            },
            cancelar = { aConfirmar = false }
        )
    }
}

/**
 * Parte do condutor: pedidos pendentes (simular, aceitar, rejeitar, com confirmação) e
 * passageiros aceites com os seus pontos (P-13). O nome de cada um abre o perfil
 * (`PassageiroComPontos`). Recarrega em fundo quando chega um evento de tempo real
 * (`EventosPedido`).
 */
@Composable
private fun PedidosDoCondutor(
    vm: GestaoPedidosVm,
    viagemId: String,
    depoisDeDecidir: () -> Unit,
    abrirPerfil: (String) -> Unit
) {
    LaunchedEffect(viagemId) {
        vm.carregar(viagemId)
        EventosPedido.alteracoes.collect { vm.recarregarEmFundo() }
    }
    // Pedido (com o nome de quem pediu) e ação à espera de confirmação no diálogo (null = sem
    // diálogo). O diálogo nomeia o passageiro, para não se decidir o pedido errado (RC24-16).
    var confirmacao by remember { mutableStateOf<Pair<PassageiroDaViagem, String>?>(null) }

    Estado(vm)
    Botao("Atualizar pedidos", !vm.ocupado) { vm.carregar(viagemId) }
    Text("Pedidos pendentes")
    // Lista vazia: diz-se, em vez de não mostrar nada (UC-F004-02 A1, RC24-09). Lista null (ainda
    // não lida, ou a leitura falhou e o erro está em cima): não se afirma que não há (O2 do 68).
    val pendentes = vm.pendentes
    if (pendentes != null && pendentes.isEmpty()) Text("Não há pedidos por decidir.")
    for (p in pendentes.orEmpty()) {
        // Nos pendentes o id da participação vem sempre (só o condutor os vê).
        val pedido = p.id ?: continue
        Bloco {
            // Perfil e data de quem pediu (UC-F004-02 passo 2, RC24-09).
            PassageiroComPontos(p, abrirPerfil)
            p.criadoEm?.let { Text("Pedido em ${dataPt(it)}") }
            Botao("Simular", !vm.ocupado) { vm.simular(pedido) }
            Botao("Aceitar", !vm.ocupado && vm.pedidoSimulado == pedido) {
                confirmacao = p to "aceitar"
            }
            Botao("Rejeitar", !vm.ocupado) { confirmacao = p to "rejeitar" }
        }
    }
    vm.simulacao?.let { ResultadoSimulacao(it) }
    Text("Passageiros aceites")
    // Como nos pendentes: só se diz «ainda não há» se a lista foi lida e veio vazia.
    val aceites = vm.aceites
    if (aceites != null && aceites.isEmpty()) Text("Ainda não há passageiros aceites.")
    // Só o passageiro cancela (AD-001); o condutor só vê quem vai e onde (P-13).
    for (p in aceites.orEmpty()) PassageiroComPontos(p, abrirPerfil)

    confirmacao?.let { (pedido, acao) ->
        Confirmacao(
            acao,
            alvo = "o pedido de ${pedido.nome}",
            confirmar = {
                confirmacao = null
                pedido.id?.let { vm.decidir(it, acao, depoisDeDecidir) }
            },
            cancelar = { confirmacao = null }
        )
    }
}

/**
 * Resultado de uma simulação (condutor ou passageiro): distâncias e durações, desvio, ordem
 * dos locais (só na do condutor) e o mapa da `rotaSimulada`. A simulação não grava nada.
 * As distâncias têm uma casa e vírgula decimal, como no web («12,3 km», RC24-16).
 */
@Composable
private fun ResultadoSimulacao(s: Simulacao) {
    Text(textoDaSimulacao("Original", s.distanciaOriginalKm, s.duracaoOriginalMinutos))
    Text(textoDaSimulacao("Simulada", s.distanciaSimuladaKm, s.duracaoSimuladaMinutos))
    Text(textoDaSimulacao("Desvio", s.desvioDistanciaKm, s.desvioDuracaoMinutos))
    val ordemSimulada = s.ordemSimulada.orEmpty()
    if (ordemSimulada.isNotEmpty()) {
        TextoComSeta("Ordem original: ${s.ordemOriginal.orEmpty().joinToString(" → ")}")
        TextoComSeta("Ordem simulada: ${ordemSimulada.joinToString(" → ")}")
    }
    Text("A simulação não altera a viagem.")
    s.rotaSimulada?.let { MapaRota(it) }
}

/**
 * Um passageiro numa lista: o nome, que abre o perfil público dele (de onde se envia a mensagem,
 * RF-F005-01), e por baixo a recolha e o destino (P-13).
 * Recebe o passageiro e o que fazer ao tocar no nome (recebe o id do utilizador).
 */
@Composable
fun PassageiroComPontos(p: PassageiroDaViagem, abrirPerfil: (String) -> Unit) {
    TextButton(onClick = { abrirPerfil(p.passageiroId) }) { Text(p.nome) }
    TextoComSeta(pontosDoPassageiro(p))
}

/** «recolha → destino» de um passageiro; um ponto a null é o extremo da viagem (P-20). */
fun pontosDoPassageiro(p: PassageiroDaViagem): String =
    "${p.recolha ?: "origem da viagem"} → ${p.destino ?: "destino da viagem"}"

/** Linha da simulação, por exemplo («Original», 12.34, 20) → «Original: 12,3 km / 20 min». */
fun textoDaSimulacao(rotulo: String, km: Double, minutos: Int): String =
    "$rotulo: ${NumerosPt.umaCasa(km)} km / $minutos min"

/**
 * Motivo por que a viagem `v` não aceita pedidos, ou null se aceita (RF-F004-01, RC24-11): não
 * está ativa, já partiu (a API responderia 409 «A viagem já partiu.») ou não tem lugares. Recebe
 * o instante atual para se poder testar.
 */
fun motivoSemPedido(v: DetalhesViagem, agora: Instant = Instant.now()): String? {
    val partida = DataHoraFormatter.instanteDe(v.partidaEm)
    val jaPartiu = partida != null && !partida.isAfter(agora)
    return when {
        v.estado != EstadosViagem.ATIVA -> "Esta viagem já não aceita pedidos (não está ativa)."
        jaPartiu -> "Esta viagem já não aceita pedidos (já partiu)."
        v.lugaresDisponiveis <= 0 -> "Esta viagem não tem lugares disponíveis."
        else -> null
    }
}
