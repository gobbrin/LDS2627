package pt.ipca.g15.campuscarpool.ui.comunidade

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import pt.ipca.g15.campuscarpool.data.remote.ComunidadeApi
import pt.ipca.g15.campuscarpool.data.remote.ErrosApi
import pt.ipca.g15.campuscarpool.data.remote.PassageiroDaViagem
import pt.ipca.g15.campuscarpool.data.remote.RotaDaViagem
import pt.ipca.g15.campuscarpool.domain.DataHoraFormatter
import pt.ipca.g15.campuscarpool.domain.NumerosPt
import pt.ipca.g15.campuscarpool.domain.model.DetalhesViagem
import pt.ipca.g15.campuscarpool.domain.model.EstadosViagem
import pt.ipca.g15.campuscarpool.domain.model.Resultado
import pt.ipca.g15.campuscarpool.ui.LinhaComDoisNos
import pt.ipca.g15.campuscarpool.ui.MensagemErro
import pt.ipca.g15.campuscarpool.ui.viagens.rotuloEstado

/**
 * Detalhe de uma viagem (RF-F003-06): dados, condutor, estimativa de custo (RF-F008-10) e a rota
 * guardada com o mapa (RF-F008-07). A rota é opcional: se falhar, o detalhe mostra-se na
 * mesma e o erro da rota fica no lugar do mapa (`erroRota`). Ao passageiro aceite mostra também
 * os passageiros aceites, com os pontos de cada um (RF-F003-07, P-13).
 */
class DetalheViagemVm(api: ComunidadeApi, utilizadorId: () -> String?) :
    ComunidadeVm(api, utilizadorId) {
    /** Detalhe da viagem, ou null enquanto não chega (ou se o pedido falhou). */
    var detalhe by mutableStateOf<DetalhesViagem?>(null)
        private set

    /** Rota guardada da viagem, ou null se ainda não chegou ou não foi possível obtê-la. */
    var rota by mutableStateOf<RotaDaViagem?>(null)
        private set

    /**
     * Verdadeiro enquanto se espera pela rota ao abrir ou atualizar o detalhe (não no recarregar
     * em fundo). O ecrã mostra «… km · … min» em vez de um valor que ia mudar a seguir.
     */
    var aCarregarRota by mutableStateOf(false)
        private set

    /**
     * Mensagem da falha da rota (por exemplo «Serviço de mapas indisponível.»), ou vazio. Fica à
     * parte do `erro` geral porque o ecrã a mostra no lugar do mapa, por baixo da origem e do
     * destino em linha (desenho A, decisão d), e o resto do detalhe continua visível.
     */
    var erroRota by mutableStateOf("")
        private set

    /**
     * Verdadeiro se quem vê pode avaliar os participantes: viagem concluída e é o condutor ou um
     * passageiro aceite (RF-F007-01, como o web). Quem não participou não vê o botão.
     */
    var podeAvaliar by mutableStateOf(false)
        private set

    /**
     * Passageiros aceites da viagem (`GET viagens/{id}/passageiros`), mostrados ao passageiro
     * aceite (RF-F003-07). Fica null, e a secção escondida, para quem não tem esse direito.
     */
    var passageiros by mutableStateOf<List<PassageiroDaViagem>?>(null)
        private set

    /**
     * Pede o detalhe e, se correr bem, a rota guardada (`GET /rotas/viagens/{id}`), os
     * passageiros aceites (só se `vePassageiros`) e se o utilizador pode avaliar.
     */
    fun carregar(id: String) = tarefa {
        detalhe = null
        rota = null
        erroRota = ""
        passageiros = null
        podeAvaliar = false
        val lido = obter { api.detalhe(id) } ?: return@tarefa
        detalhe = lido
        lerRota(id)
        lerPassageiros(id)
        podeAvaliar = verSePodeAvaliar(lido)
    }

    /**
     * Evento do hub (`EventosPedido`, por exemplo um pedido aceite): relê o detalhe e a rota sem
     * o indicador «ocupado» e sem apagar o erro mostrado, por isso corre mesmo com uma tarefa em
     * curso. Os lugares, o mapa e os passageiros aceites ficam atualizados sem tocar em
     * «Atualizar detalhe» (como o web); os passageiros depois do detalhe novo, que é quem diz se
     * o pedido do próprio passou a aceite. Se um pedido falhar, mantém o que já estava no ecrã.
     */
    fun recarregarEmFundo(id: String) {
        viewModelScope.launch {
            val lido = obter { api.detalhe(id) } ?: return@launch
            detalhe = lido
            relerRotaEmFundo(id)
            lerPassageiros(id)
            podeAvaliar = verSePodeAvaliar(lido)
        }
    }

    /**
     * Lê a rota guardada da viagem `id` (`GET /rotas/viagens/{id}`) com `aCarregarRota` ligado.
     * Se falhar, guarda a mensagem em `erroRota` e não no `erro` geral (desenho A, decisão d).
     */
    private suspend fun lerRota(id: String) {
        aCarregarRota = true
        try {
            when (val resultado = ErrosApi.executar { api.rota(id) }) {
                is Resultado.Sucesso -> rota = resultado.valor
                is Resultado.Falha -> erroRota = resultado.mensagem
            }
        } finally {
            aCarregarRota = false
        }
    }

    /**
     * Volta a pedir a rota da viagem `id` sem `aCarregarRota`: o mapa fica como está até chegar a
     * nova (RC26-15, como o web). Se chegar, substitui a que se via e apaga o erro da rota; se
     * falhar, mantém a rota que se via e só mostra o erro novo quando não havia rota nenhuma.
     */
    private suspend fun relerRotaEmFundo(id: String) {
        when (val resultado = ErrosApi.executar { api.rota(id) }) {
            is Resultado.Sucesso -> {
                rota = resultado.valor
                erroRota = ""
            }
            is Resultado.Falha -> if (rota == null) erroRota = resultado.mensagem
        }
    }

    /**
     * Lê os passageiros aceites da viagem `id` se quem vê tem direito a vê-los (`vePassageiros`);
     * se não tem, esconde a secção sem pedir nada (a API responderia 403, P-13). Se o pedido
     * falhar, o erro fica visível e mantém-se a lista que já estava.
     */
    private suspend fun lerPassageiros(id: String) {
        if (!vePassageiros) {
            passageiros = null
            return
        }
        obter { api.passageiros(id) }?.let { passageiros = it }
    }

    /**
     * Decide se o utilizador pode avaliar na viagem `v`. Numa viagem concluída, o condutor pode;
     * um passageiro só se o seu pedido estiver aceite (`minhaParticipacao` do detalhe; os aceites
     * continuam aceites depois da conclusão). Não se pede a lista dos passageiros, que daria 403
     * a quem não participou.
     */
    private fun verSePodeAvaliar(v: DetalhesViagem): Boolean {
        if (v.estado != EstadosViagem.CONCLUIDA) return false
        return souCondutor || v.minhaParticipacao?.estado == "Aceite"
    }

    /** Verdadeiro se quem vê o detalhe é o condutor da viagem. */
    val souCondutor get() = eProprio(detalhe?.condutorId)

    /**
     * Verdadeiro se quem vê pode ler os avisos da viagem: o condutor ou um passageiro com o
     * pedido aceite (RF-F005-06, P-13; como o web). A API responde 403 aos outros.
     */
    val podeVerAvisos get() = souCondutor || detalhe?.minhaParticipacao?.estado == "Aceite"

    /**
     * Verdadeiro se o detalhe mostra os passageiros aceites: um passageiro com o pedido aceite
     * (RF-F003-07, P-13; contrato: só o condutor ou um aceite pedem a lista). O condutor também
     * tem direito, mas já vê a mesma lista em «Pedir ou gerir participação» (`PedidosDoCondutor`),
     * por isso o detalhe não a repete nem a pede duas vezes.
     */
    val vePassageiros get() =
        !souCondutor && detalhe?.minhaParticipacao?.estado == "Aceite"
}

/**
 * Destino `viagem/{id}` da navegação (aberto da pesquisa ou pelo toque num push).
 * Desenho A (passo A1, `9-m4/61-desenho-a.md`): cabeçalho com os factos (uma só distância e
 * duração), a faixa com o estado do pedido, a rota (mapa e pontos, ou a origem e o destino em
 * linha por cima do erro), os passageiros aceites (o nome de cada um abre o perfil) e as ações,
 * com «Contactar condutor» como a principal. Por baixo abre-se a secção escolhida: participações,
 * avisos ou avaliações.
 *
 * @param abrirConversa abre a conversa 1 para 1 com o utilizador indicado (id, nome).
 * @param abrirPerfil abre o perfil público do utilizador com o id dado (RF-F003-04).
 */
@Composable
fun DetalheViagemScreen(
    id: String,
    voltar: () -> Unit,
    abrirConversa: (String, String) -> Unit,
    abrirPerfil: (String) -> Unit,
    vm: DetalheViagemVm = obterVm(id) { DetalheViagemVm(it.comunidadeApi, it.utilizadorAtual()) }
) {
    LaunchedEffect(id) {
        vm.carregar(id)
        // Um evento de tempo real (pedido novo, aceite ou rejeitado) relê o detalhe e a rota.
        EventosPedido.alteracoes.collect { vm.recarregarEmFundo(id) }
    }
    // Secção aberta por baixo do detalhe: nenhuma, «participacoes», «avisos» ou «avaliacoes».
    var seccao by rememberSaveable(id) { mutableStateOf("") }
    Pagina("Detalhe da viagem", voltar) {
        Estado(vm)
        BotaoSecundario("Atualizar detalhe", !vm.ocupado) { vm.carregar(id) }
        val v = vm.detalhe ?: return@Pagina
        CabecalhoDaViagem(v, textoDasMedidas(v, vm.rota, vm.aCarregarRota), abrirPerfil)
        // Estado do pedido do próprio logo a seguir ao cabeçalho (decisão 4; RF-F004-06).
        textoDaFaixa(v, vm.souCondutor)?.let { texto ->
            FaixaDoPedido(texto, aceite = v.minhaParticipacao?.estado == "Aceite")
        }
        // Rota (RF-F008-07): o mapa com a lista dos pontos ou, se a rota falhou, a origem e o
        // destino em linha por cima do erro (decisão d). Enquanto carrega, aqui não aparece nada.
        val rota = vm.rota
        if (rota != null) {
            MapaRota(rota)
        } else if (vm.erroRota.isNotBlank()) {
            LinhaComDoisNos(v.origem, v.destino)
            MensagemErro("A rota está indisponível: ${vm.erroRota}")
        }
        // Quem vai e onde entra e sai, só para o passageiro aceite (RF-F003-07, P-13).
        vm.passageiros?.let { lista ->
            Text("Passageiros aceites")
            if (lista.isEmpty()) Text("Ainda não há passageiros aceites.")
            // O nome abre o perfil, de onde se envia a mensagem (RF-F005-01, P-15), como no web.
            for (p in lista) PassageiroComPontos(p, abrirPerfil)
        }
        // Ações: «Contactar condutor» é a principal (botão cheio, em primeiro; decisão 10); as
        // outras ficam com contorno. Os textos e as regras de cada uma não mudam.
        if (!vm.souCondutor) {
            Botao("Contactar condutor") {
                abrirConversa(v.condutorId, v.condutor?.nome ?: "Condutor")
            }
        }
        BotaoSecundario("Pedir ou gerir participação") {
            seccao = if (seccao == "participacoes") "" else "participacoes"
        }
        // Os avisos só são visíveis ao condutor e aos aceites (RF-F005-06).
        if (vm.podeVerAvisos) {
            BotaoSecundario("Avisos da viagem") {
                seccao = if (seccao == "avisos") "" else "avisos"
            }
        }
        // Só se avaliam viagens concluídas, e só quem participou (RF-F007-01).
        if (vm.podeAvaliar) {
            BotaoSecundario("Avaliar participantes") {
                seccao = if (seccao == "avaliacoes") "" else "avaliacoes"
            }
        }
        when (seccao) {
            "participacoes" -> ParticipacoesScreen(
                v,
                vm.souCondutor,
                atualizarViagem = { vm.recarregarEmFundo(id) },
                abrirPerfil = abrirPerfil
            )
            // Se o pedido deixou de estar aceite (o hub relê o detalhe), a secção fecha-se.
            // Só se publicam avisos numa viagem Ativa (RC25-D2).
            "avisos" -> if (vm.podeVerAvisos) {
                AvisosScreen(id, vm.souCondutor, v.estado == EstadosViagem.ATIVA)
            }
            "avaliacoes" -> AvaliacoesScreen(id)
        }
    }
}

/**
 * Cabeçalho do detalhe (RF-F003-06), pela ordem da maqueta e do web: data, estado e lugares; a
 * rota «origem → destino» como cabeçalho; o condutor com a ligação ao perfil (RF-F003-04); os
 * factos (`medidas`, a distância e a duração já escolhidas por `textoDasMedidas`); os pontos
 * adicionais (RF-F003-03) e o custo indicativo (RF-F008-10, RF-F008-11).
 */
@Composable
private fun CabecalhoDaViagem(v: DetalhesViagem, medidas: String, abrirPerfil: (String) -> Unit) {
    // O estado em português, com acento («Concluída»), como na gestão e no web (RC23-20).
    val estado = rotuloEstado(v.estado)
    Text("${dataPt(v.partidaEm)} · $estado · ${textoDosLugares(v.lugaresDisponiveis)}")
    // RC28-12: a rota da viagem é um subtítulo do detalhe e um cabeçalho para o TalkBack.
    TextoComSeta(
        "${v.origem} → ${v.destino}",
        Modifier.semantics { heading() },
        MaterialTheme.typography.titleLarge
    )
    Text(textoDoCondutor(v.condutor?.nome, v.condutor?.classificacaoMedia))
    // RF-F003-04: o perfil do condutor, para o conhecer antes de pedir participação. Botão de
    // texto, como uma ligação, para não competir com a ação principal.
    v.condutor?.let { condutor ->
        TextButton(onClick = { abrirPerfil(v.condutorId) }) { Text("Perfil de ${condutor.nome}") }
    }
    Text(medidas, style = MaterialTheme.typography.titleMedium)
    Text(textoDosPontos(v.pontosAdicionais))
    Text(textoDoCusto(v))
}

/** Cores da faixa do pedido, as mesmas do web (`styles.css`: `.faixa-aceite`, `.faixa-pendente`). */

/**
 * Faixa com o estado do pedido do próprio (desenho A, decisão 4). Recebe o texto de
 * `textoDaFaixa` e se o pedido está aceite: aceite com fundo lima; pendente com fundo cinzento e
 * contorno tracejado, para os dois estados não se distinguirem só pela cor.
 */
@Composable
private fun FaixaDoPedido(texto: String, aceite: Boolean) {
    val forma = RoundedCornerShape(8.dp)
    val contorno = MaterialTheme.colorScheme.outline
    val fundo = if (aceite) {
        Modifier.background(MaterialTheme.colorScheme.primaryContainer, forma)
    } else {
        Modifier.background(MaterialTheme.colorScheme.surfaceVariant, forma).drawBehind {
            val traco = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
            drawRoundRect(
                contorno,
                cornerRadius = CornerRadius(8.dp.toPx()),
                style = Stroke(width = 1.dp.toPx(), pathEffect = traco)
            )
        }
    }
    Text(
        texto,
        Modifier.fillMaxWidth().then(fundo).padding(horizontal = 14.dp, vertical = 11.dp),
        fontWeight = FontWeight.SemiBold
    )
}

/**
 * Texto da faixa do pedido (desenho A, decisão 4; RF-F004-06), o mesmo do web: «O teu pedido
 * nesta viagem está aceite.» ou «… está pendente.». Recebe o detalhe e se quem vê é o condutor.
 * Devolve null ao condutor e a quem não tem pedido pendente nem aceite: um pedido rejeitado chega
 * com `minhaParticipacao` a null e o detalhe fica sem faixa.
 */
fun textoDaFaixa(v: DetalhesViagem, souCondutor: Boolean): String? {
    if (souCondutor) return null
    val pedido = v.minhaParticipacao ?: return null
    val estado = if (pedido.estado == "Aceite") "aceite" else "pendente"
    return "O teu pedido nesta viagem está $estado."
}

/**
 * A distância e a duração do detalhe, uma só de cada (desenho A, decisão 7; RF-F008-03): as da
 * rota quando ela chegou (incluem as recolhas que se veem no mapa), senão as da viagem. Enquanto
 * a rota carrega devolve «… km · … min» (como o «…» do web); sem nenhum dos dois valores,
 * «Distância e duração indisponíveis.», como o web. Recebe o detalhe, a rota (ou null) e se a
 * rota ainda está a carregar.
 */
fun textoDasMedidas(v: DetalhesViagem, rota: RotaDaViagem?, aCarregarRota: Boolean): String {
    if (aCarregarRota) return "… km · … min"
    val km = if (rota != null) rota.distanciaTotalKm else v.distanciaKm
    val minutos = if (rota != null) rota.duracaoTotalMinutos else v.duracaoMinutos
    if (km == null && minutos == null) return "Distância e duração indisponíveis."
    return textoDaDistancia(km, minutos)
}

/**
 * «21,5 km · 25 min» ou «78,5 km · 1 h 11 min», com vírgula decimal como no web (RC23-06); sem
 * rota calculada mostra «Indisponível» em cada valor.
 */
fun textoDaDistancia(km: Double?, minutos: Int?): String {
    val distancia = km?.let { NumerosPt.umaCasa(it) } ?: "Indisponível"
    val duracao = minutos?.let { DataHoraFormatter.duracao(it) } ?: "Indisponível min"
    return "$distancia km · $duracao"
}

/**
 * Estimativa de custo (RF-F008-10): o valor por participante e o total em euros escritos como em
 * Portugal («5,00 €», RC23-06), e a indicação de que é um valor indicativo que não é um pagamento
 * (critério de RF-F008-11, RC23-07; o mesmo texto do web). Sem estimativa mostra, como o web,
 * «Custo indicativo: » seguido do motivo enviado pela API.
 */
fun textoDoCusto(v: DetalhesViagem): String {
    val custo = v.estimativaCusto
    if (custo == null) {
        val motivo = v.estimativaIndisponivelMotivo ?: "Estimativa de custo indisponível."
        return "Custo indicativo: $motivo"
    }
    val porParticipante = NumerosPt.dinheiro(custo.custoPorParticipante, custo.moeda)
    val total = NumerosPt.dinheiro(custo.custoTotalEstimado, custo.moeda)
    return "Custo indicativo: $porParticipante por participante (total $total). $NOTA_CUSTO"
}

/** Nota do custo (RF-F008-11), igual à do web: diz que é um valor indicativo. */
const val NOTA_CUSTO =
    "Valor indicativo para dividir despesas: não é um preço nem um pagamento."
