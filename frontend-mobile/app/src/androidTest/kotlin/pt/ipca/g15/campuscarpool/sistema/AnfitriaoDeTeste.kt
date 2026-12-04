package pt.ipca.g15.campuscarpool.sistema

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.TimeoutException
import org.json.JSONObject
import pt.ipca.g15.campuscarpool.BuildConfig

/** Resposta de um pedido HTTP feito pelos testes: o código e o corpo em texto (pode vir vazio). */
data class RespostaHttp(val codigo: Int, val corpo: String)

/**
 * Um pedido do tempo real registado pelo anfitrião (AUX-13): o método, o caminho, se o endereço
 * leva bilhete ou token e, no pedido do bilhete, a conta associada.
 */
data class PedidoAoHub(
    val metodo: String,
    val caminho: String,
    val comBilhete: Boolean,
    val comToken: Boolean,
    val conta: String
) {
    /** Verdadeiro se é o pedido do bilhete (`POST …/autenticacao/bilhete-hub`). */
    val eBilhete get() = caminho.endsWith("/autenticacao/bilhete-hub")
}

/**
 * Acesso ao anfitrião de teste (`frontend-web/e2e/anfitriao`, o mesmo dos testes de sistema web)
 * a partir do emulador. Há duas portas no computador, que o emulador vê em `10.0.2.2`:
 * - a API real, em `BuildConfig.API_BASE_URL` (`http://10.0.2.2:5100/api/v1/`), com que a app
 *   foi compilada; os testes preparam dados por ela, como faria um utilizador;
 * - o canal de teste (porta 5199), com as operações auxiliares (AUX) que a API entregue não tem.
 *   Os números AUX deste ficheiro são os da especificação mobile (§4), que não coincidem com os
 *   da especificação web (tabela em `frontend-mobile/e2e/README.md`).
 *
 * Só para os testes de sistema do frontend mobile (I092). O cliente HTTP é o do Android
 * (`HttpURLConnection`), sem bibliotecas novas.
 */
object AnfitriaoDeTeste {
    /** Endereços que só existem no computador de teste; nunca o servidor publicado. */
    private val HOSTS_LOCAIS = setOf("10.0.2.2", "127.0.0.1", "localhost")

    /** Porta do canal de teste no anfitrião (ver `Program.cs` do anfitrião). */
    private const val PORTA_CANAL = 5199

    /** Prazo, em milissegundos, para ligar e para ler `/estado` na confirmação antes de cada teste. */
    private const val LIMITE_DA_CONFIRMACAO_MS = 10_000L

    /** Endereço da API com que a app foi compilada; termina em `/api/v1/`. */
    val api: String = BuildConfig.API_BASE_URL

    /** Endereço do canal de teste: o mesmo computador da API, na porta 5199. */
    val canal: String = "http://${URI(api).host}:$PORTA_CANAL"

    /**
     * Falha logo, com uma mensagem clara, se a app não foi compilada para o anfitrião local ou se
     * o anfitrião não está a correr. Protege a API publicada: sem isto, um APK compilado sem
     * `-PcampusApiUrl` criaria contas de teste no servidor do Azure.
     */
    fun confirmarQueEstaPronto() {
        val host = URI(api).host
        check(host in HOSTS_LOCAIS) {
            "Os testes de sistema só correm contra o anfitrião local, " +
                "mas a app aponta para $api. " +
                "Compilar com -PcampusApiUrl=http://10.0.2.2:5100/api/v1/ " +
                "(ver frontend-mobile/e2e)."
        }
        val falha = sondarEstado(LIMITE_DA_CONFIRMACAO_MS)
        check(falha == null) {
            "O anfitrião de teste não responde em $canal/estado ($falha). Arrancá-lo antes dos " +
                "testes (frontend-mobile/e2e/correr.sh faz isso)."
        }
    }

    /**
     * Uma tentativa a `$canal/estado` (código e corpo inteiro) com um prazo total estrito: o
     * pedido corre noutro fio e,
     * se não acabar em `limiteMs`, a ligação é fechada e a tentativa conta como falhada (mesmo
     * que a resposta chegue aos poucos).
     *
     * @param limiteMs prazo total da tentativa, em milissegundos.
     * @return null se o anfitrião respondeu 200 dentro do prazo; senão a causa, em texto: o código
     *   HTTP, o prazo esgotado ou a exceção da rede (por exemplo
     *   `ConnectException: Failed to connect to /10.0.2.2:5199`).
     */
    fun sondarEstado(limiteMs: Long): String? {
        val ligacao = URL("$canal/estado").openConnection() as HttpURLConnection
        ligacao.connectTimeout = limiteMs.toInt()
        ligacao.readTimeout = limiteMs.toInt()
        val fio = Executors.newSingleThreadExecutor()
        try {
            val inicio = System.nanoTime()
            val codigo = fio.submit<Int> {
                val codigo = ligacao.responseCode
                // Lê o corpo até ao fim: uma resposta cortada lança IOException e conta como falha.
                val entrada = if (codigo < 400) ligacao.inputStream else ligacao.errorStream
                entrada?.use { it.readBytes() }
                codigo
            }.get(limiteMs, MILLISECONDS)
            // O get pode devolver uma resposta que acabou já fora do prazo: essa também não conta.
            if (System.nanoTime() - inicio > MILLISECONDS.toNanos(limiteMs)) {
                return "resposta completa só depois de $limiteMs ms"
            }
            return if (codigo == 200) null else "HTTP $codigo"
        } catch (e: TimeoutException) {
            return "sem resposta completa em $limiteMs ms"
        } catch (e: ExecutionException) {
            val causa = e.cause ?: e
            return "${causa.javaClass.simpleName}: ${causa.message}"
        } finally {
            // Fechar a ligação também interrompe um pedido ainda a correr no outro fio.
            ligacao.disconnect()
            fio.shutdownNow()
        }
    }

    /**
     * Pedido à API real com o código esperado; falha com o código e o corpo se vier outro.
     *
     * @param caminho caminho relativo a `/api/v1/`, por exemplo `/autenticacao/login`.
     * @param token token de sessão (Bearer), quando o pedido precisa de sessão.
     * @return o corpo da resposta em texto.
     */
    fun pedirApi(
        metodo: String,
        caminho: String,
        codigoEsperado: Int,
        corpo: JSONObject? = null,
        token: String? = null
    ): String {
        val resposta = pedir(metodo, api + caminho.removePrefix("/"), corpo, token)
        check(resposta.codigo == codigoEsperado) {
            "$metodo $caminho deu ${resposta.codigo} (esperado $codigoEsperado): ${resposta.corpo}"
        }
        return resposta.corpo
    }

    /**
     * AUX-03: o token de confirmação mais recente que o email falso do anfitrião recebeu para
     * este endereço (`GET /tokens?email=` no canal; na especificação web é o AUX-02). Falha se
     * não houver nenhum.
     */
    fun ultimoTokenDeConfirmacao(email: String): String {
        val tokens = tokensDeConfirmacao(email)
        check(tokens.isNotEmpty()) { "Nenhum email de confirmação enviado para $email." }
        return tokens.last()
    }

    /**
     * AUX-03: todos os tokens de confirmação enviados para este email, do mais antigo para o mais
     * recente (lista vazia se nenhum). Serve para contar os emails enviados (TSM-006).
     */
    fun tokensDeConfirmacao(email: String): List<String> {
        val resposta = pedir("GET", "$canal/tokens?email=${codificar(email)}")
        val tokens = JSONObject(resposta.corpo).getJSONArray("tokens")
        return List(tokens.length()) { tokens.getString(it) }
    }

    /**
     * Identificador da conta com este email, mesmo por confirmar, ou null se não existir
     * (`GET /contas/id?email=` no canal; AUX-14 da web). É o oráculo «a conta foi criada?».
     */
    fun idDaConta(email: String): String? {
        val resposta = pedir("GET", "$canal/contas/id?email=${codificar(email)}")
        return if (resposta.codigo == 200) JSONObject(resposta.corpo).getString("id") else null
    }

    /** AUX-04: a ligação de confirmação desta conta expira (recua 25 horas; AUX-03 da web). */
    fun expirarLigacao(email: String) = operar("/ligacoes/expirar?email=${codificar(email)}")

    /**
     * AUX-06: a API volta a aceitar um reenvio para esta conta (recua a ligação 2 minutos, para
     * passar o limite de um reenvio por minuto; AUX-04 da web).
     */
    fun passarIntervaloDeReenvio(email: String) =
        operar("/ligacoes/recuar-reenvio?email=${codificar(email)}")

    /** AUX-08: a partida da viagem passa para uma hora antes de agora (AUX-06 da web). */
    fun recuarPartida(viagemId: String) = operar("/viagens/$viagemId/recuar-partida")

    /**
     * AUX-13: liga ou desliga a falha do serviço de mapas (503) nos pedidos feitos com a sessão
     * desta conta (AUX-08 da web). Só esta conta vê os mapas em baixo.
     */
    fun falharMapas(utilizadorId: String, ativa: Boolean) =
        operar("/mapas/falha?utilizador=$utilizadorId&ativa=$ativa")

    /**
     * AUX-13: liga ou desliga a falha da própria API nos pedidos feitos com a sessão desta conta.
     * Operação acrescentada ao anfitrião para o TSM-025, o TSM-062 e o TSM-063.
     *
     * @param modo `ERRO`: 503 com `{ erro }` (a app mostra o texto da API); `SEM_CORPO`: 503 sem
     *   corpo, como o de um proxy (a app mostra o seu próprio texto); `LIGACAO`: a ligação é
     *   cortada sem resposta (a app vê uma falha de rede).
     */
    fun falharApi(utilizadorId: String, ativa: Boolean, modo: ModoDeFalha = ModoDeFalha.ERRO) =
        operar("/api/falha?utilizador=$utilizadorId&ativa=$ativa&modo=${modo.nomeNoAnfitriao}")

    /** AUX-13: apaga o registo das ligações ao tempo real (TSM-051, TSM-074). */
    fun limparRegistoDoHub() = operar("/hub/registo/limpar")

    /**
     * AUX-13: pedidos de bilhete (`POST …/autenticacao/bilhete-hub`) e ligações ao hub
     * (`/hubs/pedidos`) que o anfitrião recebeu desde a última limpeza, pela ordem de chegada.
     */
    fun registoDoHub(): List<PedidoAoHub> {
        val pedidos = JSONObject(pedir("GET", "$canal/hub/registo").corpo).getJSONArray("pedidos")
        return List(pedidos.length()) {
            val p = pedidos.getJSONObject(it)
            PedidoAoHub(
                p.getString("metodo"),
                p.getString("caminho"),
                p.getBoolean("comBilhete"),
                p.getBoolean("comToken"),
                p.getString("conta")
            )
        }
    }

    /** AUX-13: o hub acabou de inicializar a ligação da conta depois da última limpeza. */
    fun ligouAoHub(conta: Conta): Boolean = JSONObject(
        pedir("GET", "$canal/hub/ligou?utilizador=${conta.id}").corpo
    ).getBoolean("ligou")

    /** POST ao canal de teste; falha se a operação não for aceite (204). */
    private fun operar(caminho: String) {
        val resposta = pedir("POST", canal + caminho)
        check(resposta.codigo == 204) {
            "Operação auxiliar $caminho falhou com ${resposta.codigo}: ${resposta.corpo}"
        }
    }

    /** Codifica um valor para ir no endereço (por exemplo, o `+` de um email). */
    private fun codificar(valor: String): String = URLEncoder.encode(valor, "UTF-8")

    /**
     * Faz um pedido HTTP e devolve o código e o corpo, sem interpretar o código.
     *
     * @param corpo JSON a enviar (só nos pedidos que o têm).
     * @param token token de sessão, enviado no cabeçalho `Authorization: Bearer`.
     */
    fun pedir(
        metodo: String,
        endereco: String,
        corpo: JSONObject? = null,
        token: String? = null
    ): RespostaHttp {
        val ligacao = URL(endereco).openConnection() as HttpURLConnection
        try {
            ligacao.requestMethod = metodo
            ligacao.connectTimeout = 10_000
            ligacao.readTimeout = 30_000
            ligacao.setRequestProperty("Accept", "application/json")
            if (token != null) ligacao.setRequestProperty("Authorization", "Bearer $token")
            if (corpo != null) {
                val bytes = corpo.toString().toByteArray()
                ligacao.doOutput = true
                ligacao.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                // Com o tamanho fixo o corpo não fica guardado, por isso o Android não repete o
                // pedido sozinho se a ligação cair a meio (repetido, um registo daria 409 «Email
                // já registado.»): a falha de rede chega ao teste tal como é.
                ligacao.setFixedLengthStreamingMode(bytes.size)
                ligacao.outputStream.use { it.write(bytes) }
            }
            val codigo = ligacao.responseCode
            // Nos erros (4xx, 5xx) o corpo vem por errorStream; pode não haver corpo nenhum.
            val entrada = if (codigo < 400) ligacao.inputStream else ligacao.errorStream
            val texto = entrada?.bufferedReader()?.use { it.readText() } ?: ""
            return RespostaHttp(codigo, texto)
        } finally {
            ligacao.disconnect()
        }
    }
}

/** Como a API falha para uma conta (`AnfitriaoDeTeste.falharApi`), com o nome que o anfitrião usa. */
enum class ModoDeFalha(val nomeNoAnfitriao: String) {
    ERRO("Erro"),
    SEM_CORPO("SemCorpo"),
    LIGACAO("Ligacao")
}
