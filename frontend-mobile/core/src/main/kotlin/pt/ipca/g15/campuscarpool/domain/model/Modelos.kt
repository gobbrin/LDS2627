package pt.ipca.g15.campuscarpool.domain.model

import java.time.Instant
import pt.ipca.g15.campuscarpool.domain.DataHoraFormatter

/** Corpo de `POST /autenticacao/login` (RF-F001-10). */
data class Credenciais(val email: String, val password: String)

/** Corpo de `POST /autenticacao/registo` (RF-F001-02). */
data class RegistoPedido(val nome: String, val email: String, val password: String)

/** Corpo de `POST /autenticacao/confirmar`: o token da ligação do email. */
data class ConfirmarPedido(val token: String)

/** Corpo de `POST /autenticacao/reenviar-confirmacao`. */
data class ReenviarConfirmacaoPedido(val email: String)

/** Resposta `{ mensagem }` do registo e do reenvio, para mostrar ao utilizador. */
data class MensagemResposta(val mensagem: String)

/** Resposta do login: o JWT e a validade em segundos (60 min, sem refresh). */
data class TokenAcesso(val accessToken: String, val expiresIn: Long)

/** Resposta de `GET /autenticacao/me`: o id do utilizador do token. */
data class SessaoAtual(val id: String)

/** Sessão guardada no telemóvel: token, utilizador, instante de expiração (ms) e backend. */
data class Sessao(
    val accessToken: String,
    val utilizadorId: String,
    val expiraEm: Long,
    val backend: String
)

/** Ligação externa de um perfil (portefólio, LinkedIn…), com descrição opcional. */
data class LigacaoPerfil(val id: String, val url: String, val descricao: String?)

/** Perfil do utilizador autenticado (RF-F001-20), com email, média e total de avaliações. */
data class PerfilProprio(
    val id: String,
    val nome: String,
    val email: String,
    val curso: String?,
    val instituicao: String?,
    val classificacaoMedia: Double?,
    val totalAvaliacoes: Int,
    val ligacoesExternas: List<LigacaoPerfil> = emptyList()
)

/** Campos de P-10. Não tem email, por isso a interface não o pode mostrar por engano. */
data class PerfilPublico(
    val id: String,
    val nome: String,
    val curso: String?,
    val instituicao: String?,
    val ligacoesExternas: List<LigacaoPerfil>,
    val classificacaoMedia: Double?,
    val totalAvaliacoes: Int
)

/** Resposta de `PUT /utilizadores/me`. */
data class PerfilAtualizado(
    val id: String,
    val nome: String,
    val email: String,
    val curso: String?,
    val instituicao: String?
)

/** Corpo de `PUT /utilizadores/me`; curso e instituição a null não se enviam. */
data class AtualizarPerfilPedido(val nome: String, val curso: String?, val instituicao: String?)

/** Corpo de `POST /utilizadores/me/ligacoes`. */
data class NovaLigacaoPedido(val url: String, val descricao: String?)

/** Corpo de `POST /autenticacao/logout`; com o token push, o backend desativa o dispositivo. */
data class TerminarSessaoPedido(val tokenDispositivo: String? = null)

/** Corpo de `POST /viagens` e de `PUT /viagens/{id}`. `partidaEm` em UTC, com `Z`. */
data class DadosViagem(
    val origem: String,
    val destino: String,
    val partidaEm: String,
    val lugares: Int
)

/**
 * Corpo de `POST /viagens/{id}/simular-alteracao` (RF-F002-07, RF-F008-05): os locais que o
 * condutor quer experimentar antes de gravar. Vão sempre os dois, como no web.
 */
data class LocaisDaViagem(val origem: String, val destino: String)

/** Resposta de `POST /viagens`, com a distância e a duração calculadas (null sem mapas). */
data class ViagemCriada(
    val id: String,
    val origem: String,
    val destino: String,
    val partidaEm: String,
    val lugaresDisponiveis: Int,
    val distanciaKm: Double?,
    val duracaoMinutos: Int?
)

/** Viagem de `GET /viagens/minhas`, que só devolve as viagens ativas do condutor. */
data class ViagemDoCondutor(
    val id: String,
    val origem: String,
    val destino: String,
    val partidaEm: String,
    val lugaresOferecidos: Int,
    val lugaresDisponiveis: Int
)

/** Página de `GET /viagens/minhas` (RF-F002-15, paginação D-4 da I112). */
data class PaginaViagensDoCondutor(
    val total: Int,
    val pagina: Int,
    val tamanho: Int,
    val viagens: List<ViagemDoCondutor>
)

/**
 * Campos usados de `GET /viagens/{id}` (RF-F003-06), com os lugares oferecidos e os disponíveis.
 * `condutor`, `estimativaCusto` e `estimativaIndisponivelMotivo` só se usam no detalhe da
 * pesquisa (S08); a API manda-os sempre, a null quando não há valor. `minhaParticipacao` é o
 * pedido pendente ou aceite de quem consulta (RF-F004-06), ou null (sem pedido, rejeitado,
 * cancelado ou o próprio condutor). `pontosAdicionais` é o número de recolhas e destinos dos
 * passageiros aceites (RF-F003-03); a API manda-o sempre.
 */
data class DetalhesViagem(
    val id: String,
    val origem: String,
    val destino: String,
    val partidaEm: String,
    val lugaresDisponiveis: Int,
    val lugaresOferecidos: Int,
    val estado: String,
    val distanciaKm: Double?,
    val duracaoMinutos: Int?,
    val condutorId: String,
    val condutor: CondutorViagem? = null,
    val estimativaCusto: EstimativaCusto? = null,
    val estimativaIndisponivelMotivo: String? = null,
    val minhaParticipacao: ParticipacaoPropria? = null,
    val pontosAdicionais: Int = 0
) {
    /**
     * Indica se o passageiro ainda pode cancelar o seu pedido nesta viagem (RF-F004-15,
     * RF-F004-16, P-03), com a regra única de [pedidoCancelavel]. Devolve false se não há
     * pedido ativo.
     */
    fun podeCancelarPedido(agora: Instant = Instant.now()): Boolean {
        val pedido = minhaParticipacao ?: return false
        return pedidoCancelavel(pedido.estado, partidaEm, agora)
    }
}

/**
 * Regra única de cancelar do mobile (RF-F004-15, RF-F004-16, P-03), igual à do domínio: um
 * pedido pendente cancela-se sempre; um aceite só até à hora de partida (depois fica como está,
 * mesmo com a viagem concluída); rejeitados e cancelados nunca. Usam-na o detalhe da viagem
 * ([DetalhesViagem.podeCancelarPedido]) e «Os meus pedidos».
 * Recebe o estado do pedido, a hora de partida da viagem (UTC, ISO 8601) e o instante atual.
 * Devolve true se há botão «Cancelar» a mostrar.
 */
fun pedidoCancelavel(estado: String, partidaEm: String, agora: Instant = Instant.now()): Boolean {
    if (estado == "Pendente") return true
    if (estado != "Aceite") return false
    val partida = DataHoraFormatter.instanteDe(partidaEm) ?: return false
    return partida.isAfter(agora)
}

/**
 * Pedido do próprio numa viagem, no detalhe: `id` da participação (o que se cancela) e `estado`
 * ("Pendente" ou "Aceite"). Com "Aceite" vê os passageiros e os avisos (P-13).
 */
data class ParticipacaoPropria(val id: String, val estado: String)

/** Condutor no detalhe e na pesquisa: nome e média das avaliações (null = sem avaliações). */
data class CondutorViagem(val id: String, val nome: String, val classificacaoMedia: Double?)

/** Estimativa de custo indicativa (RF-F008-10): não é um preço nem um pagamento. */
data class EstimativaCusto(
    val custoTotalEstimado: Double,
    val custoPorParticipante: Double,
    val moeda: String
)

/** Estados de uma viagem (P-04), com os nomes devolvidos pela API. */
object EstadosViagem {
    const val ATIVA = "Ativa"
    const val INDISPONIBILIZADA = "Indisponibilizada"
    const val CONCLUIDA = "Concluida"
}

/** O formulário tal como foi preenchido, antes de validado. */
data class CamposViagem(
    val origem: String = "",
    val destino: String = "",
    val data: String = "",
    val hora: String = "",
    val lugares: String = "1"
)

/** Data («DD/MM/AAAA») e hora («HH:mm») de uma partida, na hora de Portugal. */
data class CamposPartida(val data: String, val hora: String)

/**
 * Resultado de um pedido à API: `Sucesso` com o valor, ou `Falha` com o texto a mostrar e o
 * código HTTP (0 quando não houve resposta, por exemplo sem rede).
 */
sealed interface Resultado<out T> {
    data class Sucesso<T>(val valor: T) : Resultado<T>
    data class Falha(val mensagem: String, val status: Int = 0) : Resultado<Nothing>
}
