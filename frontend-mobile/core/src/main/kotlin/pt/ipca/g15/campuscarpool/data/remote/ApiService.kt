package pt.ipca.g15.campuscarpool.data.remote
import pt.ipca.g15.campuscarpool.domain.model.AtualizarPerfilPedido
import pt.ipca.g15.campuscarpool.domain.model.ConfirmarPedido
import pt.ipca.g15.campuscarpool.domain.model.Credenciais
import pt.ipca.g15.campuscarpool.domain.model.DadosViagem
import pt.ipca.g15.campuscarpool.domain.model.DetalhesViagem
import pt.ipca.g15.campuscarpool.domain.model.LigacaoPerfil
import pt.ipca.g15.campuscarpool.domain.model.LocaisDaViagem
import pt.ipca.g15.campuscarpool.domain.model.MensagemResposta
import pt.ipca.g15.campuscarpool.domain.model.NovaLigacaoPedido
import pt.ipca.g15.campuscarpool.domain.model.PaginaViagensDoCondutor
import pt.ipca.g15.campuscarpool.domain.model.PerfilAtualizado
import pt.ipca.g15.campuscarpool.domain.model.PerfilProprio
import pt.ipca.g15.campuscarpool.domain.model.PerfilPublico
import pt.ipca.g15.campuscarpool.domain.model.ReenviarConfirmacaoPedido
import pt.ipca.g15.campuscarpool.domain.model.RegistoPedido
import pt.ipca.g15.campuscarpool.domain.model.SessaoAtual
import pt.ipca.g15.campuscarpool.domain.model.TerminarSessaoPedido
import pt.ipca.g15.campuscarpool.domain.model.TokenAcesso
import pt.ipca.g15.campuscarpool.domain.model.ViagemCriada
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Pedidos das funcionalidades S07 (F001 identidade e perfil, F002 viagens), com os caminhos da
 * API v06. O token da sessão é posto pelo `AuthInterceptor`.
 */
interface ApiService {
    /** Regista uma conta com email académico (RF-F001-02); responde sempre 202 com uma mensagem. */
    @POST("autenticacao/registo")
    suspend fun registar(@Body dados: RegistoPedido): Response<MensagemResposta>

    /** Confirma a conta com o token da ligação do email (RF-F001-07); 204. */
    @POST("autenticacao/confirmar")
    suspend fun confirmar(@Body dados: ConfirmarPedido): Response<Unit>

    /** Pede uma nova ligação de confirmação (RF-F001-21); invalida as anteriores. */
    @POST("autenticacao/reenviar-confirmacao")
    suspend fun reenviarConfirmacao(
        @Body dados: ReenviarConfirmacaoPedido
    ): Response<MensagemResposta>

    /** Inicia sessão (RF-F001-10): devolve o JWT de 60 min; conta por confirmar dá 403. */
    @POST("autenticacao/login")
    suspend fun login(@Body dados: Credenciais): Response<TokenAcesso>

    /** Confirma a sessão no servidor e devolve o id do utilizador do token. */
    @GET("autenticacao/me")
    suspend fun sessaoAtual(): Response<SessaoAtual>

    /** Termina a sessão (RF-F001-12): revoga o token e desativa o token push indicado. */
    @POST("autenticacao/logout")
    suspend fun logout(@Body pedido: TerminarSessaoPedido): Response<Unit>

    /** Perfil do utilizador autenticado, com email e ligações externas (RF-F001-20). */
    @GET("utilizadores/me")
    suspend fun perfilProprio(): Response<PerfilProprio>

    /** Altera nome, curso e instituição (RF-F001-14); campos opcionais a null não se enviam. */
    @PUT("utilizadores/me")
    suspend fun atualizarPerfil(@Body dados: AtualizarPerfilPedido): Response<PerfilAtualizado>

    /** Acrescenta uma ligação externa ao perfil (RF-F001-15). */
    @POST("utilizadores/me/ligacoes")
    suspend fun adicionarLigacao(@Body dados: NovaLigacaoPedido): Response<LigacaoPerfil>

    /** Remove uma ligação externa do perfil; 204. */
    @DELETE("utilizadores/me/ligacoes/{ligacaoId}")
    suspend fun removerLigacao(@Path("ligacaoId") ligacaoId: String): Response<Unit>

    /** Perfil público de outro utilizador, sem email (P-10, RF-F001-19). */
    @GET("utilizadores/{id}")
    suspend fun perfilPublico(@Path("id") id: String): Response<PerfilPublico>

    /** Cria uma viagem (RF-F002-01); a API calcula a rota com os mapas. */
    @POST("viagens")
    suspend fun criarViagem(@Body dados: DadosViagem): Response<ViagemCriada>

    /**
     * Viagens ativas do condutor, paginadas desde a I112 (D-4): `{ total, pagina, tamanho, viagens }`.
     * O tamanho máximo aceite pela API é 100.
     */
    @GET("viagens/minhas")
    suspend fun minhasViagens(
        @Query("pagina") pagina: Int = 1,
        @Query("tamanho") tamanho: Int = 100
    ): Response<PaginaViagensDoCondutor>

    /** Detalhe de uma viagem, com os lugares oferecidos e os disponíveis. */
    @GET("viagens/{id}")
    suspend fun viagem(@Path("id") id: String): Response<DetalhesViagem>

    /** Altera a viagem (RF-F002-07); só origem ou destino novos chamam os mapas; 204. */
    @PUT("viagens/{id}")
    suspend fun alterarViagem(@Path("id") id: String, @Body dados: DadosViagem): Response<Unit>

    /** Indisponibiliza a viagem (RF-F002-09): deixa de aceitar pedidos; 204. */
    @POST("viagens/{id}/indisponibilizar")
    suspend fun indisponibilizarViagem(@Path("id") id: String): Response<Unit>

    /**
     * Conclui à mão uma viagem ativa que já partiu (UC-F002-05, fluxo A1): o backend cancela os
     * pedidos pendentes (RF-F004-19). Sem corpo; 204, ou 409 se ainda não partiu ou já não está ativa.
     */
    @POST("viagens/{id}/concluir")
    suspend fun concluirViagem(@Path("id") id: String): Response<Unit>

    /**
     * Rota guardada da viagem, para o ecrã de gestão (RF-F008-07): lê a rota já calculada
     * e não chama os mapas. É o mesmo pedido que `ComunidadeApi.rota` usa no detalhe.
     */
    @GET("rotas/viagens/{id}")
    suspend fun rotaDaViagem(@Path("id") id: String): Response<RotaDaViagem>

    /**
     * Simula a alteração da origem ou do destino sem gravar (RF-F002-07, RF-F008-05, RF-F008-10):
     * devolve a rota com as paragens dos passageiros aceites, a distância, a duração e o custo.
     * Erros: 400 locais inválidos, 409 viagem não editável, 422 local não encontrado,
     * 502/503/504 serviço de mapas.
     */
    @POST("viagens/{id}/simular-alteracao")
    suspend fun simularAlteracao(
        @Path("id") id: String,
        @Body locais: LocaisDaViagem
    ): Response<RotaDaViagem>
}
