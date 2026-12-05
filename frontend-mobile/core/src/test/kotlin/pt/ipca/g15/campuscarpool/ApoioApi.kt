package pt.ipca.g15.campuscarpool

import okhttp3.HttpUrl
import pt.ipca.g15.campuscarpool.data.remote.ApiFactory
import pt.ipca.g15.campuscarpool.data.remote.ApiService
import pt.ipca.g15.campuscarpool.data.session.SessaoManager

/**
 * Serviço Retrofit das funcionalidades S07 (autenticação, perfil, viagens) com um cliente próprio,
 * para os testes do núcleo. Faz o mesmo que o `AppContainer` da aplicação; estava em `ApiFactory`,
 * mas só os testes o usavam (RC28-C2).
 */
internal fun apiDeTeste(url: HttpUrl, sessao: SessaoManager): ApiService =
    ApiFactory.criarServico(url, ApiFactory.cliente(url, sessao), ApiService::class.java)
