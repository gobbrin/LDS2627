package pt.ipca.g15.campuscarpool.data.remote

import pt.ipca.g15.campuscarpool.domain.model.CondutorViagem
import pt.ipca.g15.campuscarpool.domain.model.EstimativaCusto

/*
 * Corpos enviados e respostas da API usados pelas funcionalidades S08 e S09 (pesquisa,
 * participações, mensagens, avisos, notificações, push, avaliações e histórico).
 *
 * Regras (contrato da I112):
 * - cada classe tem só os campos que a aplicação lê ou envia, com os nomes exatos da API v06;
 * - nos corpos enviados, um campo a null não vai no JSON (o Gson omite os null), por isso a API
 *   nunca recebe campos a mais (que recusaria com 400);
 * - as datas chegam em UTC com `Z` e mostram-se na hora de Portugal (`DataHoraFormatter`);
 * - o Gson não aplica os valores por omissão do Kotlin: os campos que a API pode omitir
 *   ou mandar a null são declarados anuláveis e o ecrã trata o null.
 */

// ---------- Pesquisa e detalhe (F003, F008) ----------

/**
 * Viagem nos resultados de `GET /pesquisa/viagens` (RF-F003-03, RF-F003-04): a distância e a
 * duração vêm a null enquanto a rota não estiver calculada; `pontosAdicionais` conta as recolhas
 * e os destinos dos passageiros aceites.
 */
data class ViagemEncontrada(
    val id: String,
    val origem: String,
    val destino: String,
    val partidaEm: String,
    val lugaresDisponiveis: Int,
    val distanciaKm: Double?,
    val duracaoMinutos: Int?,
    val pontosAdicionais: Int,
    val condutor: CondutorViagem?
)

/** Página de resultados da pesquisa: `{ total, pagina, tamanho, viagens }`. */
data class PaginaPesquisa(
    val total: Int,
    val pagina: Int,
    val tamanho: Int,
    val viagens: List<ViagemEncontrada>?
)

/** Ponto da rota com coordenadas (campos planos desde a I112). */
data class PontoDaRota(
    val ordem: Int,
    val tipo: String,
    val local: String,
    val latitude: Double?,
    val longitude: Double?
)

/**
 * Rota de `GET /rotas/viagens/{id}`, de `POST /viagens/{id}/simular-alteracao` e `rotaSimulada`
 * das simulações (RF-F008-07). `geometria` é a linha a desenhar, em pares
 * [latitude, longitude]; `geometriaAproximada` é true quando a linha são só retas entre os pontos
 * (reserva final, sem serviço de mapas). `estimativaCusto` é o custo indicativo (RF-F008-10);
 * as duas simulações também o trazem (a do passageiro com o custo da rota completa, API v06
 * §7.11; RC23-15). Fica anulável porque a API o manda a null quando não o consegue estimar.
 */
data class RotaDaViagem(
    val pontosOrdenados: List<PontoDaRota>?,
    val geometria: List<List<Double>>?,
    val geometriaAproximada: Boolean,
    val distanciaTotalKm: Double?,
    val duracaoTotalMinutos: Int?,
    val estimativaCusto: EstimativaCusto? = null
)

// ---------- Participações (F003, F004) ----------

/** Corpo de `POST /pedidos` (RF-F004-01). P-20: um ponto a null é a origem ou o destino. */
data class PedidoNovo(val viagemId: String, val recolha: String?, val destino: String?)

/** Corpo de `POST /viagens/{id}/simular-pedido` (RF-F004-22): os mesmos pontos, sem viagem. */
data class PontosDoPedido(val recolha: String?, val destino: String?)

/** Corpo de `POST /viagens/{id}/simulacao` (RF-F004-09): o pedido pendente a simular. */
data class PedidoASimular(val pedidoId: String)

/** Resposta de `POST /pedidos`: só se usa o id e o estado. */
data class PedidoCriado(val id: String, val estado: String)

/**
 * Passageiro de `GET /viagens/{id}/pedidos` (pendentes) e de `GET /viagens/{id}/passageiros`
 * (aceites). `id` é a participação: só o condutor o recebe (I112). Um ponto a null é o
 * extremo da viagem (P-20). `criadoEm` é a data do pedido, que só os pendentes trazem
 * (UC-F004-02 passo 2, RC24-09); nos aceites fica null.
 */
data class PassageiroDaViagem(
    val id: String?,
    val passageiroId: String,
    val nome: String,
    val recolha: String?,
    val destino: String?,
    val criadoEm: String? = null
)

/**
 * Resultado das simulações (não gravam nada). A do condutor traz a ordem dos locais; a do
 * passageiro não (`ordemOriginal` e `ordemSimulada` a null). `rotaSimulada` é a rota se o pedido
 * for aceite, para o mapa.
 */
data class Simulacao(
    val distanciaOriginalKm: Double,
    val duracaoOriginalMinutos: Int,
    val distanciaSimuladaKm: Double,
    val duracaoSimuladaMinutos: Int,
    val desvioDistanciaKm: Double,
    val desvioDuracaoMinutos: Int,
    val ordemOriginal: List<String>?,
    val ordemSimulada: List<String>?,
    val rotaSimulada: RotaDaViagem?
)

// ---------- Mensagens e avisos (F005) ----------

/** Conversa na lista: o outro utilizador e a última mensagem (RF-F005-08). */
data class ResumoConversa(
    val outroUtilizadorId: String,
    val outroUtilizadorNome: String,
    val ultimaMensagemId: String,
    val ultimaMensagem: String,
    val ultimaMensagemEm: String
)

/** Página de `GET /mensagens/conversas`: `{ total, pagina, tamanho, conversas }`. */
data class PaginaConversas(
    val total: Int,
    val pagina: Int,
    val tamanho: Int,
    val conversas: List<ResumoConversa>?
)

/** Mensagem 1 para 1 (sem `viagemId` desde a I112). */
data class MensagemIndividual(
    val id: String,
    val remetenteId: String,
    val destinatarioId: String,
    val conteudo: String,
    val enviadoEm: String
)

/**
 * Corpo de `POST /mensagens` (RF-F005-01): destinatário e texto de 1 a 1000 caracteres
 * (RF-F005-02).
 */
data class NovaMensagem(val destinatarioId: String, val conteudo: String)

/** Aviso do condutor numa viagem. */
data class AvisoDaViagem(val id: String, val conteudo: String, val criadoEm: String)

/** Corpo de `POST /viagens/{id}/avisos`: só o texto (1 a 100 caracteres). */
data class NovoAviso(val conteudo: String)

// ---------- Notificações e push (F006) ----------

/**
 * Notificação da caixa. `viagemId` liga à viagem; `remetenteId` só vem em `NovaMensagem` e
 * permite abrir a conversa; `lidaEm` a null = por ler.
 */
data class NotificacaoPessoal(
    val id: String,
    val viagemId: String?,
    val remetenteId: String?,
    val tipo: String,
    val titulo: String,
    val conteudo: String,
    val lidaEm: String?,
    val criadaEm: String
)

/** Página de `GET /notificacoes`, com o total por ler para o contador. */
data class PaginaNotificacoes(
    val itens: List<NotificacaoPessoal>?,
    val pagina: Int,
    val totalPaginas: Int,
    val naoLidas: Int
)

/** Corpo de `POST` e `DELETE /dispositivos`: só o token FCM deste telemóvel. */
data class TokenDispositivo(val token: String)

/** Resposta de `POST /autenticacao/bilhete-hub` (bilhete de uso único, 30 s). */
data class BilheteHub(val bilhete: String, val expiraEm: String)

// ---------- Avaliações (F007) ----------

/** Corpo de `POST /avaliacoes` (RF-F007-01): viagem concluída, avaliado e valor de 1 a 5. */
data class NovaAvaliacao(val viagemId: String, val avaliadoId: String, val classificacao: Int)

/** Corpo de `PUT /avaliacoes/utilizadores/{id}` (RF-F007-05): só o novo valor. */
data class AlteracaoAvaliacao(val classificacao: Int)

/** Avaliação dada pelo utilizador autenticado: `{ classificacao, data }`. */
data class AvaliacaoRegistada(val classificacao: Int, val data: String)

/**
 * Resposta de `GET /avaliacoes/utilizadores/{id}/viagem-comum`: uma viagem concluída em que o
 * utilizador e o avaliado participaram, para criar a avaliação a partir do perfil (RC27-D1).
 */
data class ViagemEmComum(val viagemId: String)

/** Resposta de `GET /avaliacoes/utilizadores/{id}`: média (null sem avaliações) e número. */
data class ResumoAvaliacoes(val classificacaoMedia: Double?, val totalAvaliacoes: Int)

// ---------- Histórico (F009) ----------

/**
 * Viagem no histórico, como condutor ou como passageiro, em qualquer estado. Nas viagens como
 * passageiro, `participacaoId` e `estadoParticipacao` (`Aceite` ou `Cancelada`) dizem em que
 * ficou a participação (RF-F009-03); nas viagens como condutor vêm a null.
 */
data class ViagemHistorico(
    val id: String,
    val origem: String,
    val destino: String,
    val partidaEm: String,
    val estado: String,
    val participacaoId: String? = null,
    val estadoParticipacao: String? = null
)

/** Pedido no histórico (efetuado ou recebido). Um ponto a null é o extremo da viagem. */
data class PedidoHistorico(
    val id: String,
    val viagemId: String?,
    val origem: String,
    val destino: String,
    val partidaEm: String,
    val estado: String,
    val pontoRecolha: String?,
    val pontoDestino: String?
)

/** Notificação no histórico. */
data class NotificacaoHistorico(
    val id: String,
    val titulo: String,
    val conteudo: String,
    val criadaEm: String
)

/** Aviso no histórico. */
data class AvisoHistorico(
    val id: String,
    val viagemId: String,
    val conteudo: String,
    val criadoEm: String
)

/** Número de elementos de cada lista inteira do histórico (para saber se há mais páginas). */
data class TotaisHistorico(
    val viagensComoCondutor: Int,
    val viagensComoPassageiro: Int,
    val pedidosEfetuados: Int,
    val pedidosRecebidos: Int,
    val notificacoes: Int,
    val avisos: Int
)

/**
 * Uma página de `GET /historico?pagina=&tamanho=` (RF-F009). A mesma página aplica-se às seis
 * listas: a página 2 traz os elementos 21 a 40 de cada uma (com tamanho 20).
 */
data class PaginaHistorico(
    val pagina: Int,
    val tamanho: Int,
    val totais: TotaisHistorico,
    val viagensComoCondutor: List<ViagemHistorico>?,
    val viagensComoPassageiro: List<ViagemHistorico>?,
    val pedidosEfetuados: List<PedidoHistorico>?,
    val pedidosRecebidos: List<PedidoHistorico>?,
    val notificacoes: List<NotificacaoHistorico>?,
    val avisos: List<AvisoHistorico>?
)
