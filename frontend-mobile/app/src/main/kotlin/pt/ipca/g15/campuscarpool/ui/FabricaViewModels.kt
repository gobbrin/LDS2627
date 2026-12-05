package pt.ipca.g15.campuscarpool.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import pt.ipca.g15.campuscarpool.data.repository.AutenticacaoRepository
import pt.ipca.g15.campuscarpool.data.repository.PerfilRepository
import pt.ipca.g15.campuscarpool.data.repository.ViagemRepository
import pt.ipca.g15.campuscarpool.data.session.SessaoManager
import pt.ipca.g15.campuscarpool.ui.autenticacao.LoginViewModel
import pt.ipca.g15.campuscarpool.ui.autenticacao.RegistoViewModel
import pt.ipca.g15.campuscarpool.ui.perfil.PerfilViewModel
import pt.ipca.g15.campuscarpool.ui.viagens.CriarViagemViewModel
import pt.ipca.g15.campuscarpool.ui.viagens.GerirViagemViewModel
import pt.ipca.g15.campuscarpool.ui.viagens.MinhasViagensViewModel

/** Cria os ViewModels S07 com as dependências do `AppContainer` (nos testes, falsas). */
class FabricaViewModels(
    private val sessao: SessaoManager,
    private val autenticacao: AutenticacaoRepository,
    private val perfis: PerfilRepository,
    private val viagens: ViagemRepository
) : ViewModelProvider.Factory {
    // Recebe a classe do ViewModel e devolve a instância com os repositórios de que precisa.
    // Cada ramo do `when` cria o ViewModel da própria classe pedida, por isso a conversão para T
    // no fim é segura; o compilador não o consegue provar com genéricos e avisaria (I094).
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when (modelClass) {
        LoginViewModel::class.java -> LoginViewModel(sessao, autenticacao)
        RegistoViewModel::class.java -> RegistoViewModel(autenticacao)
        PerfilViewModel::class.java -> PerfilViewModel(perfis)
        MinhasViagensViewModel::class.java -> MinhasViagensViewModel(viagens)
        CriarViagemViewModel::class.java -> CriarViagemViewModel(viagens)
        GerirViagemViewModel::class.java ->
            GerirViagemViewModel(viagens, { sessao.estado.value?.utilizadorId })
        else -> throw IllegalArgumentException("ViewModel desconhecido: ${modelClass.name}")
    } as T
}
