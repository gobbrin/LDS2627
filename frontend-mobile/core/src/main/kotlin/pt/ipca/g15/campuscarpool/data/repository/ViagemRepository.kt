package pt.ipca.g15.campuscarpool.data.repository

import pt.ipca.g15.campuscarpool.data.remote.ApiService
import pt.ipca.g15.campuscarpool.data.remote.ErrosApi
import pt.ipca.g15.campuscarpool.domain.model.DadosViagem
import pt.ipca.g15.campuscarpool.domain.model.LocaisDaViagem
import pt.ipca.g15.campuscarpool.domain.model.Resultado
import pt.ipca.g15.campuscarpool.domain.model.ViagemDoCondutor

/**
 * Viagens do condutor (F002): criar, listar, consultar, alterar, indisponibilizar e concluir; no
 * ecrã de gestão, ler a rota guardada e simular uma alteração dos locais (I079).
 */
class ViagemRepository(private val api: ApiService) {
    /** Cria a viagem (RF-F002-01) com `partidaEm` em UTC terminada em `Z`. */
    suspend fun criar(dados: DadosViagem) = ErrosApi.executar { api.criarViagem(dados) }

    /**
     * Devolve todas as viagens ativas do condutor (RF-F002-15 pede «todas»). A API é paginada
     * (I112, D-4): pede as páginas de 100 em 100 até ter o `total` que a API indica (RC22-10).
     * Uma falha em qualquer página devolve essa falha.
     */
    suspend fun listarMinhas(): Resultado<List<ViagemDoCondutor>> {
        val todas = mutableListOf<ViagemDoCondutor>()
        var pagina = 1
        while (true) {
            val resposta = ErrosApi.executar { api.minhasViagens(pagina) }
            if (resposta is Resultado.Falha) return resposta
            val envelope = (resposta as Resultado.Sucesso).valor
            if (envelope.pagina != pagina || envelope.tamanho <= 0 || envelope.total < 0) {
                return Resultado.Falha("O servidor devolveu uma paginação inválida.")
            }
            todas += envelope.viagens
            // O cálculo pela página evita pedidos adicionais se uma conversa/viagem se repetir
            // entre páginas enquanto a lista é atualizada no servidor.
            if (pagina.toLong() * envelope.tamanho >= envelope.total ||
                envelope.viagens.isEmpty()
            ) {
                return Resultado.Sucesso(todas.distinctBy { it.id })
            }
            pagina++
        }
    }

    /** Detalhe de uma viagem. */
    suspend fun obterDetalhe(id: String) = ErrosApi.executar { api.viagem(id) }

    /** Altera a viagem (RF-F002-07). */
    suspend fun alterar(id: String, dados: DadosViagem) =
        ErrosApi.executarSemCorpo { api.alterarViagem(id, dados) }

    /** Indisponibiliza a viagem (RF-F002-09). */
    suspend fun indisponibilizar(id: String) =
        ErrosApi.executarSemCorpo { api.indisponibilizarViagem(id) }

    /** Conclui à mão uma viagem que já partiu (UC-F002-05, A1; RF-F004-19). */
    suspend fun concluir(id: String) = ErrosApi.executarSemCorpo { api.concluirViagem(id) }

    /** Rota guardada da viagem (RF-F008-07); não chama os mapas. */
    suspend fun rota(id: String) = ErrosApi.executar { api.rotaDaViagem(id) }

    /**
     * Rota que a viagem teria com estes locais, sem gravar (RF-F002-07, RF-F008-05). Recebe os
     * locais já sem espaços nas pontas; devolve a rota simulada ou a falha da API.
     */
    suspend fun simularAlteracao(id: String, origem: String, destino: String) =
        ErrosApi.executar { api.simularAlteracao(id, LocaisDaViagem(origem, destino)) }
}
