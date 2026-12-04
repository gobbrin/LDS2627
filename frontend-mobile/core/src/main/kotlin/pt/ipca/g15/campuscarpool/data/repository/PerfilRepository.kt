package pt.ipca.g15.campuscarpool.data.repository
import pt.ipca.g15.campuscarpool.data.remote.ApiService
import pt.ipca.g15.campuscarpool.data.remote.ErrosApi
import pt.ipca.g15.campuscarpool.domain.model.AtualizarPerfilPedido
import pt.ipca.g15.campuscarpool.domain.model.NovaLigacaoPedido

/** Perfil próprio e público (F001): ler, alterar e gerir ligações externas. */
class PerfilRepository(private val api: ApiService) {
    /** Perfil do utilizador autenticado (RF-F001-20). */
    suspend fun obterProprio() = ErrosApi.executar { api.perfilProprio() }

    /** Altera o perfil (RF-F001-14); curso e instituição vazios vão a null (não se enviam). */
    suspend fun atualizar(nome: String, curso: String, instituicao: String) = ErrosApi.executar {
        api.atualizarPerfil(
            AtualizarPerfilPedido(nome.trim(), opcional(curso), opcional(instituicao))
        )
    }

    /** Perfil público de outro utilizador (RF-F001-19). */
    suspend fun obterPublico(id: String) = ErrosApi.executar { api.perfilPublico(id) }

    /** Acrescenta uma ligação externa (RF-F001-15); descrição vazia vai a null. */
    suspend fun adicionarLigacao(url: String, descricao: String) = ErrosApi.executar {
        api.adicionarLigacao(NovaLigacaoPedido(url.trim(), opcional(descricao)))
    }

    /** Remove uma ligação externa. */
    suspend fun removerLigacao(id: String) = ErrosApi.executarSemCorpo { api.removerLigacao(id) }

    /** Texto sem espaços nas pontas, ou null se ficar vazio. */
    private fun opcional(valor: String) = valor.trim().ifEmpty { null }
}
