package pt.ipca.g15.campuscarpool.sistema

import java.util.UUID
import org.json.JSONObject

/**
 * Conta de teste confirmada e com sessão aberta pela API (para o teste preparar dados em nome
 * dela). A sessão da app no emulador é outra: abre-se pelo ecrã, como o utilizador faria.
 */
data class Conta(
    val nome: String,
    val email: String,
    val palavraPasse: String,
    val id: String,
    val token: String
) {
    /**
     * Texto da conta sem a palavra-passe nem o token: uma mensagem de falha que mostre a conta
     * não escreve credenciais no registo da execução.
     */
    override fun toString() = "Conta(nome=$nome, email=$email, id=$id)"
}

/**
 * Contas de teste (especificação mobile §4, AUX-02 e AUX-03). Cada teste cria as suas, com email
 * único no domínio aceite pela API (`<papel>-<uuid>@estg.ipp.pt`) e palavra-passe gerada na
 * execução. Não se usam dados pessoais reais. Os papéis são os da especificação web: CD
 * (condutor), PA e PB (passageiros), T3 (terceiro), NC (conta que não existe ou por confirmar).
 */
object Contas {
    /** Email único no domínio aceite pela API, por exemplo `cd-1a2b…@estg.ipp.pt`. */
    fun emailUnico(papel: String): String = "${papel.lowercase()}-${UUID.randomUUID()}@estg.ipp.pt"

    /** Palavra-passe válida (RF-F001-05): mais de 8 caracteres, com letras e dígitos. */
    fun palavraPasseValida(): String = "Teste-${UUID.randomUUID().toString().take(8)}-a1"

    /** Nome único («CD 1a2b3c4d»), para o teste encontrar a conta pelo nome no ecrã. */
    fun nomeUnico(papel: String): String = "$papel ${UUID.randomUUID().toString().take(8)}"

    /**
     * AUX-02: cria uma conta confirmada pela API: registo (202), token do email falso (AUX-03),
     * confirmação (204), início de sessão (200) e `GET /autenticacao/me` para saber o id.
     *
     * @param papel papel da conta na especificação (CD, PA, PB, T3).
     */
    fun criarContaConfirmada(papel: String): Conta {
        val pendente = criarContaPorConfirmar(papel)
        val tokenConfirmacao = AnfitriaoDeTeste.ultimoTokenDeConfirmacao(pendente.email)
        confirmar(tokenConfirmacao, 204)

        val token = iniciarSessao(pendente.email, pendente.palavraPasse)
        val id = idDaSessao(token)
        return Conta(pendente.nome, pendente.email, pendente.palavraPasse, id, token)
    }

    /**
     * AUX-03: regista uma conta pela API (202) e deixa-a por confirmar. O token de confirmação
     * fica no email falso do anfitrião (`AnfitriaoDeTeste.ultimoTokenDeConfirmacao`).
     *
     * @return a conta sem id nem sessão (`id` e `token` vazios: ainda não pode iniciar sessão).
     */
    fun criarContaPorConfirmar(papel: String): Conta {
        val nome = nomeUnico(papel)
        val email = emailUnico(papel)
        val palavraPasse = palavraPasseValida()
        val registo = JSONObject()
            .put("nome", nome)
            .put("email", email)
            .put("password", palavraPasse)
        AnfitriaoDeTeste.pedirApi("POST", "/autenticacao/registo", 202, registo)
        return Conta(nome, email, palavraPasse, id = "", token = "")
    }

    /**
     * Confirma uma conta pela API com o token dado e exige o código esperado (204 se o token
     * vale; 400 se é inválido, expirado ou já usado). Devolve o corpo da resposta.
     */
    fun confirmar(tokenConfirmacao: String, codigoEsperado: Int): String {
        val corpo = JSONObject().put("token", tokenConfirmacao)
        return AnfitriaoDeTeste.pedirApi("POST", "/autenticacao/confirmar", codigoEsperado, corpo)
    }

    /**
     * Código HTTP de um início de sessão pela API, sem exigir sucesso: 200 com a conta
     * confirmada, 403 por confirmar, 401 com credenciais erradas.
     */
    fun codigoDoInicioDeSessao(email: String, palavraPasse: String): Int {
        val credenciais = JSONObject().put("email", email).put("password", palavraPasse)
        return AnfitriaoDeTeste.pedir(
            "POST",
            AnfitriaoDeTeste.api + "autenticacao/login",
            credenciais
        ).codigo
    }

    /** Inicia sessão pela API e devolve o token de acesso. */
    fun iniciarSessao(email: String, palavraPasse: String): String {
        val credenciais = JSONObject().put("email", email).put("password", palavraPasse)
        val resposta = AnfitriaoDeTeste.pedirApi("POST", "/autenticacao/login", 200, credenciais)
        return JSONObject(resposta).getString("accessToken")
    }

    /** Identificador da conta dona do token (`GET /autenticacao/me`). */
    fun idDaSessao(token: String): String {
        val resposta = AnfitriaoDeTeste.pedirApi("GET", "/autenticacao/me", 200, token = token)
        return JSONObject(resposta).getString("id")
    }
}
