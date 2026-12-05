package pt.ipca.g15.campuscarpool.sistema

import androidx.compose.ui.test.junit4.ComposeTestRule
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pedidos de participação, simulações e avaliações lidos e feitos pela API real do anfitrião
 * (especificação mobile §4: AUX-10 a AUX-12), para preparar os testes de F004 e F007 e para os
 * oráculos do lado da API («o pedido continua pendente?», «os lugares mudaram?»).
 */
object Participacoes {
    /** Pedidos pendentes da viagem, vistos pelo condutor (`GET /viagens/{id}/pedidos`). */
    fun pendentes(condutor: Conta, viagemId: String): JSONArray = JSONArray(
        AnfitriaoDeTeste.pedirApi("GET", "/viagens/$viagemId/pedidos", 200, token = condutor.token)
    )

    /** Passageiros aceites da viagem (`GET /viagens/{id}/passageiros`). */
    fun aceites(conta: Conta, viagemId: String): JSONArray = JSONArray(
        AnfitriaoDeTeste.pedirApi("GET", "/viagens/$viagemId/passageiros", 200, token = conta.token)
    )

    /** Ids dos passageiros (`passageiroId`) de uma lista de pendentes ou de aceites. */
    fun idsDosPassageiros(lista: JSONArray): List<String> =
        List(lista.length()) { lista.getJSONObject(it).getString("passageiroId") }

    /** Pedidos efetuados por `conta`, da página 1 do histórico (até 50). */
    fun pedidosDe(conta: Conta): JSONArray =
        Viagens.historico(conta).getJSONArray("pedidosEfetuados")

    /** Estado do pedido `participacaoId` de `conta` («Pendente», «Aceite»…), lido do histórico. */
    fun estadoDoPedido(conta: Conta, participacaoId: String): String {
        val pedidos = pedidosDe(conta)
        for (i in 0 until pedidos.length()) {
            val pedido = pedidos.getJSONObject(i)
            if (pedido.getString("id") == participacaoId) return pedido.getString("estado")
        }
        error("O pedido $participacaoId não está no histórico de ${conta.email}.")
    }

    /** Lugares disponíveis da viagem, lidos pela API com a sessão de `conta`. */
    fun lugares(conta: Conta, viagemId: String): Int =
        Viagens.consultar(conta, viagemId).getInt("lugaresDisponiveis")

    /** Simulação do condutor para um pedido pendente (`POST /viagens/{id}/simulacao`). */
    fun simularComoCondutor(conta: Conta, viagemId: String, pedidoId: String): RespostaHttp =
        AnfitriaoDeTeste.pedir(
            "POST",
            AnfitriaoDeTeste.api + "viagens/$viagemId/simulacao",
            JSONObject().put("pedidoId", pedidoId),
            conta.token
        )

    /** Simulação do pedido de quem ainda não pediu (`POST /viagens/{id}/simular-pedido`). */
    fun simularPedido(conta: Conta, viagemId: String, recolha: String?): RespostaHttp =
        AnfitriaoDeTeste.pedir(
            "POST",
            AnfitriaoDeTeste.api + "viagens/$viagemId/simular-pedido",
            JSONObject().put("recolha", recolha ?: JSONObject.NULL).put("destino", JSONObject.NULL),
            conta.token
        )

    /** Pedido de participação pela API sem exigir sucesso (para as recusas: 400, 409…). */
    fun tentarPedir(conta: Conta, viagemId: String, recolha: String?, destino: String?) =
        AnfitriaoDeTeste.pedir(
            "POST",
            AnfitriaoDeTeste.api + "pedidos",
            JSONObject()
                .put("viagemId", viagemId)
                .put("recolha", recolha ?: JSONObject.NULL)
                .put("destino", destino ?: JSONObject.NULL),
            conta.token
        )

    /** Decisão sobre um pedido pela API sem exigir sucesso (`aceitar`, `rejeitar`, `cancelar`). */
    fun tentarDecidir(conta: Conta, participacaoId: String, acao: String): RespostaHttp =
        AnfitriaoDeTeste.pedir(
            "POST",
            AnfitriaoDeTeste.api + "participacoes/$participacaoId/$acao",
            token = conta.token
        )

    /** Avaliação pela API sem exigir sucesso (`POST /avaliacoes`). */
    fun tentarAvaliar(conta: Conta, viagemId: String, avaliadoId: String, valor: Int) =
        AnfitriaoDeTeste.pedir(
            "POST",
            AnfitriaoDeTeste.api + "avaliacoes",
            JSONObject()
                .put("viagemId", viagemId)
                .put("avaliadoId", avaliadoId)
                .put("classificacao", valor),
            conta.token
        )

    /** Média e número de avaliações recebidas (`GET /avaliacoes/utilizadores/{id}`). */
    fun resumoDeAvaliacoes(conta: Conta, utilizadorId: String): JSONObject = JSONObject(
        AnfitriaoDeTeste.pedirApi(
            "GET",
            "/avaliacoes/utilizadores/$utilizadorId",
            200,
            token = conta.token
        )
    )

    /** Avaliação que `conta` deu a `avaliadoId` (`GET …/minha`; 404 se ainda não deu). */
    fun minhaAvaliacao(conta: Conta, avaliadoId: String): RespostaHttp = AnfitriaoDeTeste.pedir(
        "GET",
        AnfitriaoDeTeste.api + "avaliacoes/utilizadores/$avaliadoId/minha",
        token = conta.token
    )
}

/** Mensagem do erro numa resposta da API (`{ erro }`). */
fun erroDe(resposta: RespostaHttp): String = JSONObject(resposta.corpo).getString("erro")

/**
 * Abre as participações de uma viagem como passageiro: pesquisa pela origem, abre o detalhe e
 * toca em «Pedir ou gerir participação». A viagem tem de aparecer na pesquisa (ativa, futura e
 * com lugares).
 */
fun ComposeTestRule.abrirParticipacaoPelaPesquisa(viagem: ViagemDeTeste) {
    abrirDetalhePelaPesquisa(viagem)
    tocar("Pedir ou gerir participação")
    esperarTexto("Participações")
}

/**
 * Abre o detalhe de uma viagem do condutor pelo ecrã inicial: «As minhas viagens», «Gerir
 * viagem» e «Ver detalhe»; espera que a rota acabe de carregar. Só a partir do ecrã inicial.
 */
fun ComposeTestRule.abrirDetalheComoCondutor(viagem: ViagemDeTeste) {
    tocar("As minhas viagens")
    tocarPelaDescricao("Gerir viagem de ${viagem.origem} para ${viagem.destino}")
    tocarNaEtiqueta("viagem-abrir-detalhe")
    esperarTexto("Detalhe da viagem")
    esperarTextoQueContem("Custo indicativo:")
    esperarQueDesapareca("… km · … min")
}

/**
 * Abre a gestão dos pedidos de uma viagem do condutor (detalhe e «Pedir ou gerir
 * participação») e espera que as duas listas sejam lidas.
 */
fun ComposeTestRule.abrirGestaoDePedidos(viagem: ViagemDeTeste) {
    abrirDetalheComoCondutor(viagem)
    tocar("Pedir ou gerir participação")
    esperarTexto("Pedidos pendentes")
    waitUntil(ESPERA_MAXIMA) {
        haTexto("Não há pedidos por decidir.") || haTextoQueContem("Pedido em ")
    }
}

/**
 * Abre um separador da comunidade («Participações», «Mensagens», «Notificações», «Histórico»):
 * toca em «Pesquisar e participar», no topo de todos os ecrãs com sessão, e depois no separador.
 */
fun ComposeTestRule.abrirSeparador(nome: String) {
    tocar("Pesquisar e participar")
    esperarTexto("Pesquisar")
    tocar(nome)
}
