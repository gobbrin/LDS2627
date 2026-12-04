package pt.ipca.g15.campuscarpool.data.remote

import pt.ipca.g15.campuscarpool.domain.model.DetalhesViagem
import pt.ipca.g15.campuscarpool.domain.model.PerfilPublico
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap

/**
 * Pedidos das funcionalidades S08 e S09: pesquisa, participações, mensagens, avisos,
 * notificações, push, tempo real, avaliações e histórico. Os corpos e as respostas são as classes
 * de `ModelosComunidade.kt`, com os nomes da API v06 (contrato da I112).
 * Todos os pedidos levam o token da sessão (`AuthInterceptor` em `ApiFactory`).
 */
interface ComunidadeApi {
    /** Pesquisa de viagens ativas (RF-F003-01). Só se enviam os filtros preenchidos. */
    @GET("pesquisa/viagens")
    suspend fun pesquisar(@QueryMap filtro: Map<String, String>): Response<PaginaPesquisa>

    /** Detalhe de uma viagem, com o condutor e a estimativa de custo (RF-F003-06, RF-F008-10). */
    @GET("viagens/{id}")
    suspend fun detalhe(@Path("id") id: String): Response<DetalhesViagem>

    /** Rota guardada da viagem, com pontos e linha do mapa (RF-F008-07). */
    @GET("rotas/viagens/{id}")
    suspend fun rota(@Path("id") id: String): Response<RotaDaViagem>

    /** Uma página do histórico pessoal (RF-F009); a mesma página vale para as seis listas. */
    @GET("historico")
    suspend fun historico(
        @Query("pagina") pagina: Int,
        @Query("tamanho") tamanho: Int = TAMANHO_HISTORICO
    ): Response<PaginaHistorico>

    /** Pedido de participação (RF-F004-01). */
    @POST("pedidos")
    suspend fun pedir(@Body dados: PedidoNovo): Response<PedidoCriado>

    /** Pedidos pendentes da viagem; só o condutor (RF-F004-08). */
    @GET("viagens/{id}/pedidos")
    suspend fun pendentes(@Path("id") id: String): Response<List<PassageiroDaViagem>>

    /** Passageiros aceites da viagem, com os seus pontos (P-13). */
    @GET("viagens/{id}/passageiros")
    suspend fun passageiros(@Path("id") id: String): Response<List<PassageiroDaViagem>>

    /** Simulação do condutor para um pedido pendente (RF-F004-09); não grava nada. */
    @POST("viagens/{id}/simulacao")
    suspend fun simular(@Path("id") id: String, @Body dados: PedidoASimular): Response<Simulacao>

    /** Simulação do passageiro antes de enviar o pedido (RF-F004-22, ecrã 14); não grava nada. */
    @POST("viagens/{id}/simular-pedido")
    suspend fun simularPedido(
        @Path("id") id: String,
        @Body dados: PontosDoPedido
    ): Response<Simulacao>

    /** Aceitar, rejeitar ou cancelar uma participação (RF-F004-10, 12, 15 e 16); 204. */
    @POST("participacoes/{id}/{acao}")
    suspend fun decidir(@Path("id") id: String, @Path("acao") acao: String): Response<Unit>

    /** Lista de conversas, paginada (RF-F005-08). */
    @GET("mensagens/conversas")
    suspend fun conversas(
        @Query("pagina") pagina: Int = 1,
        @Query("tamanho") tamanho: Int = 20
    ): Response<PaginaConversas>

    /**
     * Mensagens de uma conversa, por ordem cronológica (RF-F005-09). Sem `antesDe` vêm as mais
     * recentes; com `antesDe` = id da mais antiga já mostrada, as anteriores. Menos de
     * `tamanho` mensagens quer dizer que não há mais.
     */
    @GET("mensagens/conversa/{id}")
    suspend fun mensagens(
        @Path("id") id: String,
        @Query("antesDe") antesDe: String? = null,
        @Query("tamanho") tamanho: Int = TAMANHO_CONVERSA
    ): Response<List<MensagemIndividual>>

    /** Envia uma mensagem 1 para 1 (RF-F005-01). */
    @POST("mensagens")
    suspend fun mensagem(@Body dados: NovaMensagem): Response<MensagemIndividual>

    /** Avisos de uma viagem (condutor e passageiros aceites). */
    @GET("viagens/{id}/avisos")
    suspend fun avisos(@Path("id") id: String): Response<List<AvisoDaViagem>>

    /** Publica um aviso aos passageiros aceites; só o condutor (RF-F005-05). */
    @POST("viagens/{id}/avisos")
    suspend fun aviso(@Path("id") id: String, @Body dados: NovoAviso): Response<AvisoDaViagem>

    /** Caixa de notificações paginada (RF-F006). O parâmetro chama-se `tamanhoPagina`. */
    @GET("notificacoes")
    suspend fun notificacoes(
        @Query("pagina") pagina: Int,
        @Query("tamanhoPagina") tamanho: Int = 20
    ): Response<PaginaNotificacoes>

    /** Marca uma notificação como lida; 204. */
    @PUT("notificacoes/{id}/ler")
    suspend fun ler(@Path("id") id: String): Response<Unit>

    /** Marca todas como lidas; a resposta (quantas) não se usa. */
    @PUT("notificacoes/ler-todas")
    suspend fun lerTodas(): Response<Unit>

    /** Regista o token FCM deste dispositivo para receber push; 204. */
    @POST("dispositivos")
    suspend fun dispositivo(@Body dados: TokenDispositivo): Response<Unit>

    /**
     * Desativa o token FCM deste dispositivo; 204 mesmo que o token não exista. O Retrofit só
     * aceita corpo num DELETE através de `@HTTP`.
     */
    @HTTP(method = "DELETE", path = "dispositivos", hasBody = true)
    suspend fun removerDispositivo(@Body dados: TokenDispositivo): Response<Unit>

    /**
     * Pede um bilhete de uso único (30 s) para ligar ao hub `/hubs/pedidos` com `?bilhete=`
     * (contrato da I112: o JWT nunca vai no endereço).
     */
    @POST("autenticacao/bilhete-hub")
    suspend fun bilheteHub(): Response<BilheteHub>

    /** Avalia de 1 a 5 quem partilhou uma viagem concluída (RF-F007-01 a RF-F007-04). */
    @POST("avaliacoes")
    suspend fun avaliar(@Body dados: NovaAvaliacao): Response<AvaliacaoRegistada>

    /** Altera a avaliação que o utilizador já deu a `avaliadoId` (RF-F007-05). */
    @PUT("avaliacoes/utilizadores/{id}")
    suspend fun alterarAvaliacao(
        @Path("id") avaliadoId: String,
        @Body dados: AlteracaoAvaliacao
    ): Response<AvaliacaoRegistada>

    /**
     * Perfil público de outro utilizador (RF-F001-19). Usa-se só para o nome da conversa aberta a
     * partir de uma notificação, que traz o `remetenteId` mas não o nome.
     */
    @GET("utilizadores/{id}")
    suspend fun perfilPublico(@Path("id") id: String): Response<PerfilPublico>

    /** A avaliação que o utilizador deu a `avaliadoId`: 200, ou 404 se ainda não avaliou. */
    @GET("avaliacoes/utilizadores/{id}/minha")
    suspend fun minhaAvaliacao(@Path("id") avaliadoId: String): Response<AvaliacaoRegistada>

    /**
     * Uma viagem concluída em que o utilizador e `avaliadoId` participaram (para o `POST` a
     * partir do perfil, RC27-D1): 200, ou 404 se não viajaram juntos (ou é o próprio).
     */
    @GET("avaliacoes/utilizadores/{id}/viagem-comum")
    suspend fun viagemEmComum(@Path("id") avaliadoId: String): Response<ViagemEmComum>

    /** Média e número de avaliações de `utilizadorId` (RF-F007-08 a RF-F007-10). */
    @GET("avaliacoes/utilizadores/{id}")
    suspend fun resumoAvaliacoes(@Path("id") utilizadorId: String): Response<ResumoAvaliacoes>

    companion object {
        /** Elementos por página no histórico (a API aceita de 1 a 100; omissão 20). */
        const val TAMANHO_HISTORICO = 20

        /** Mensagens por página numa conversa (a API aceita de 1 a 100; omissão 50). */
        const val TAMANHO_CONVERSA = 50
    }
}
