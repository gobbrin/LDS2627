package pt.ipca.g15.campuscarpool.sistema

import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Viagem criada por um teste pela API (AUX-07).
 *
 * @property partidaEm partida pedida na criação, em UTC com `Z` (por exemplo
 *   `2026-12-03T10:15:00Z`).
 * @property sufixo texto único da viagem, posto na origem e no destino para as pesquisas não
 *   encontrarem viagens de outros testes.
 */
data class ViagemDeTeste(
    val id: String,
    val origem: String,
    val destino: String,
    val partidaEm: String,
    val lugares: Int,
    val sufixo: String
)

/**
 * Viagens e participações de teste, preparadas pela API real do anfitrião (especificação mobile
 * §4: AUX-07 a AUX-11), como faria o próprio utilizador noutro dispositivo. As datas são sempre
 * relativas ao instante da execução, nunca fixas.
 */
object Viagens {
    /** Texto curto e único, para distinguir os locais de cada viagem. */
    fun sufixoUnico(): String = UUID.randomUUID().toString().take(8)

    /** Instante daqui a `dias` dias, sem segundos (como o formulário o enviaria). */
    fun daquiADias(dias: Long): Instant =
        Instant.now().plus(dias, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES)

    /**
     * AUX-07: viagem ativa e futura de `condutor`. Por omissão: «Porto <sufixo>» → «Braga
     * <sufixo>», 3 lugares, partida daqui a 2 dias.
     */
    fun criar(
        condutor: Conta,
        sufixo: String = sufixoUnico(),
        origem: String = "Porto $sufixo",
        destino: String = "Braga $sufixo",
        partida: Instant = daquiADias(2),
        lugares: Int = 3
    ): ViagemDeTeste {
        val dados = JSONObject()
            .put("origem", origem)
            .put("destino", destino)
            .put("partidaEm", partida.toString())
            .put("lugares", lugares)
        val resposta = AnfitriaoDeTeste.pedirApi("POST", "/viagens", 201, dados, condutor.token)
        val id = JSONObject(resposta).getString("id")
        return ViagemDeTeste(id, origem, destino, partida.toString(), lugares, sufixo)
    }

    /**
     * AUX-10: pedido de participação de `passageiro`; devolve o id da participação. Sem pontos,
     * a recolha é «Maia <sufixo>» e o destino segue o da viagem (null, P-20).
     */
    fun pedir(
        passageiro: Conta,
        viagem: ViagemDeTeste,
        recolha: String? = "Maia ${viagem.sufixo}",
        destino: String? = null
    ): String {
        val corpo = JSONObject()
            .put("viagemId", viagem.id)
            .put("recolha", recolha ?: JSONObject.NULL)
            .put("destino", destino ?: JSONObject.NULL)
        val resposta = AnfitriaoDeTeste.pedirApi("POST", "/pedidos", 201, corpo, passageiro.token)
        return JSONObject(resposta).getString("id")
    }

    /**
     * Decide um pedido pela API: o condutor `aceitar` ou `rejeitar`, o passageiro `cancelar`.
     */
    fun decidir(conta: Conta, participacaoId: String, acao: String) {
        AnfitriaoDeTeste.pedirApi(
            "POST",
            "/participacoes/$participacaoId/$acao",
            204,
            token = conta.token
        )
    }

    /** AUX-11: pedido de `passageiro` já aceite pelo condutor; devolve o id da participação. */
    fun passageiroAceite(
        condutor: Conta,
        passageiro: Conta,
        viagem: ViagemDeTeste,
        recolha: String? = "Maia ${viagem.sufixo}",
        destino: String? = null
    ): String {
        val participacao = pedir(passageiro, viagem, recolha, destino)
        decidir(condutor, participacao, "aceitar")
        return participacao
    }

    /** AUX-09: o condutor indisponibiliza a viagem pela API. */
    fun indisponibilizar(condutor: Conta, viagem: ViagemDeTeste) {
        AnfitriaoDeTeste.pedirApi(
            "POST",
            "/viagens/${viagem.id}/indisponibilizar",
            204,
            token = condutor.token
        )
    }

    /** AUX-08 e AUX-09: a partida passa para o passado e o condutor conclui a viagem pela API. */
    fun concluir(condutor: Conta, viagem: ViagemDeTeste) {
        AnfitriaoDeTeste.recuarPartida(viagem.id)
        AnfitriaoDeTeste.pedirApi(
            "POST",
            "/viagens/${viagem.id}/concluir",
            204,
            token = condutor.token
        )
    }

    /** Detalhe da viagem lido pela API com a sessão de `conta` (`GET /viagens/{id}`). */
    fun consultar(conta: Conta, viagemId: String): JSONObject =
        JSONObject(AnfitriaoDeTeste.pedirApi("GET", "/viagens/$viagemId", 200, token = conta.token))

    /** Rota guardada lida pela API com a sessão de `conta` (`GET /rotas/viagens/{id}`). */
    fun rota(conta: Conta, viagemId: String): JSONObject = JSONObject(
        AnfitriaoDeTeste.pedirApi("GET", "/rotas/viagens/$viagemId", 200, token = conta.token)
    )

    /** Viagens ativas de `condutor` lidas pela API (`GET /viagens/minhas`, até 100). */
    fun minhas(condutor: Conta): JSONArray {
        val resposta = AnfitriaoDeTeste.pedirApi(
            "GET",
            "/viagens/minhas?pagina=1&tamanho=100",
            200,
            token = condutor.token
        )
        return JSONObject(resposta).getJSONArray("viagens")
    }

    /** Página 1 do histórico de `conta` (`GET /historico`, 50 por lista). */
    fun historico(conta: Conta): JSONObject = JSONObject(
        AnfitriaoDeTeste.pedirApi("GET", "/historico?pagina=1&tamanho=50", 200, token = conta.token)
    )
}
