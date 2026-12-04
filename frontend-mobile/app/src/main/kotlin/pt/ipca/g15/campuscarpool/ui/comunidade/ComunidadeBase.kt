package pt.ipca.g15.campuscarpool.ui.comunidade

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import pt.ipca.g15.campuscarpool.CampusCarpoolApplication
import pt.ipca.g15.campuscarpool.data.remote.ComunidadeApi
import pt.ipca.g15.campuscarpool.data.remote.ErrosApi
import pt.ipca.g15.campuscarpool.di.AppContainer
import pt.ipca.g15.campuscarpool.domain.DataHoraFormatter
import pt.ipca.g15.campuscarpool.domain.model.Resultado
import pt.ipca.g15.campuscarpool.ui.CartaoCampus
import pt.ipca.g15.campuscarpool.ui.MensagemErro
import retrofit2.Response

/**
 * Base dos ViewModels S08 e S09: guarda o estado «ocupado», a mensagem de erro e um aviso, e
 * faz os pedidos à API. Recebe a API e a forma de saber o utilizador autenticado (nos testes,
 * uma API falsa e um id fixo).
 */
open class ComunidadeVm(val api: ComunidadeApi, val utilizadorId: () -> String?) : ViewModel() {
    /** Verdadeiro enquanto uma tarefa estiver a decorrer (os botões ficam inativos). */
    var ocupado by mutableStateOf(false)
        private set

    /** Mensagem de erro a mostrar (a da API, tal como vem em `{ erro }`), ou vazio. */
    var erro by mutableStateOf("")
        protected set

    /** Mensagem informativa (por exemplo, «Avaliação guardada.»), ou vazio. */
    var aviso by mutableStateOf("")
        protected set

    /**
     * Corre `passos` numa coroutine, com o indicador «ocupado». Se já houver uma tarefa a
     * decorrer, ignora o pedido (evita pedidos repetidos com dois toques no botão).
     */
    fun tarefa(passos: suspend () -> Unit) {
        if (ocupado) return
        ocupado = true
        erro = ""
        aviso = ""
        viewModelScope.launch {
            try {
                passos()
            } catch (cancelamento: CancellationException) {
                throw cancelamento
            } catch (_: Exception) {
                // Uma resposta legada pode omitir campos opcionais. Não deixa uma falha
                // ao transformar a resposta terminar a coroutine e fechar a aplicação.
                if (erro.isBlank()) {
                    erro = "Não foi possível interpretar a resposta. Tenta novamente."
                }
            } finally {
                ocupado = false
            }
        }
    }

    /**
     * Faz um pedido com resposta. Devolve o corpo, ou null depois de guardar em `erro` a mensagem
     * da API (ou a genérica de `ErrosApi`, sem rede ou com um 5xx).
     */
    suspend fun <T> obter(chamada: suspend () -> Response<T>): T? =
        when (val resultado = ErrosApi.executar(chamada)) {
            is Resultado.Sucesso -> resultado.valor
            is Resultado.Falha -> {
                erro = resultado.mensagem
                null
            }
        }

    /** Como `obter`, para respostas sem corpo (204). Devolve true se correu bem. */
    suspend fun executar(chamada: suspend () -> Response<Unit>): Boolean =
        when (val resultado = ErrosApi.executarSemCorpo(chamada)) {
            is Resultado.Sucesso -> true
            is Resultado.Falha -> {
                erro = resultado.mensagem
                false
            }
        }

    /**
     * Verdadeiro se `id` é o do utilizador da sessão (a mensagem é minha, sou o condutor, sou
     * um dos aceites). É o único sítio dos ecrãs da comunidade que compara um id com o da
     * sessão; compara sem distinguir maiúsculas, como os GUID. Sem sessão ou sem `id`, é falso.
     */
    fun eProprio(id: String?): Boolean {
        val atual = utilizadorId()
        return id != null && atual != null && id.equals(atual, ignoreCase = true)
    }

    /** Mostra um erro detetado no próprio cliente, sem chamar a API. */
    fun falha(texto: String) {
        erro = texto
    }
}

/** Contentor de dependências da aplicação (sessão, API, push), lido do contexto Android. */
@Composable
fun appAtual(): AppContainer =
    (LocalContext.current.applicationContext as CampusCarpoolApplication).container

/** Id do utilizador da sessão atual, lido no momento do pedido (null sem sessão). */
fun AppContainer.utilizadorAtual(): () -> String? = { sessao.estado.value?.utilizadorId }

/**
 * Cria (ou reutiliza) o ViewModel do ecrã com as dependências da aplicação. `chave` separa dois
 * ViewModels da mesma classe no mesmo destino (por exemplo, duas conversas diferentes).
 */
@Composable
inline fun <reified T : ComunidadeVm> obterVm(
    chave: String? = null,
    crossinline criar: (AppContainer) -> T
): T {
    val app = appAtual()
    return viewModel(
        key = chaveDoVm(T::class.java, chave),
        factory = viewModelFactory { initializer { criar(app) } }
    )
}

/**
 * Chave do ViewModel no destino da navegação: o nome da classe mais a `chave` do ecrã (null fica
 * null, e o Android usa a chave por omissão, que já inclui a classe). O destino guarda um só
 * ViewModel por chave: sem a classe, o detalhe, as participações, os avisos e as avaliações da
 * mesma viagem (todos com a chave `id`) substituíam-se uns aos outros e perdiam o estado.
 */
fun chaveDoVm(classe: Class<*>, chave: String?): String? = chave?.let { "${classe.name}:$it" }

/**
 * Página de um destino da navegação: botão «Voltar», título e o conteúdo numa coluna com
 * deslocamento. Os ecrãs S08 não têm deslocamento próprio, para se poderem encaixar uns nos
 * outros (por exemplo, as participações dentro do detalhe da viagem).
 * O título é um cabeçalho para o TalkBack (RC28-12), como o `Titulo` dos ecrãs de F001/F002, mas
 * mantém o tamanho maior das páginas.
 */
@Composable
fun Pagina(
    titulo: String,
    voltar: () -> Unit,
    deslocamento: ScrollState = rememberScrollState(),
    conteudo: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(deslocamento).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(onClick = voltar) { Text("Voltar") }
        Text(
            titulo,
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium
        )
        conteudo()
    }
}

/** Campo de texto de uma linha; a etiqueta serve também de `testTag` («comunidade-<rótulo>»). */
@Composable
fun Campo(rotulo: String, valor: String, mudar: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = mudar,
        label = { Text(rotulo) },
        modifier = Modifier.fillMaxWidth().testTag("comunidade-$rotulo"),
        singleLine = true
    )
}

/**
 * Botão com texto; `ativo` a false desativa-o (por exemplo, durante um pedido). `descricao`, se
 * vier, é o que o TalkBack lê em vez do texto: começa pelo texto visível e diz a que elemento se
 * refere, por exemplo «Marcar como lida: Pedido aceite» (RC26-10).
 */
@Composable
fun Botao(texto: String, ativo: Boolean = true, descricao: String? = null, acao: () -> Unit) {
    val modificador = if (descricao == null) {
        Modifier
    } else {
        Modifier.semantics { contentDescription = descricao }
    }
    Button(onClick = acao, enabled = ativo, modifier = modificador) { Text(texto) }
}

/**
 * Botão secundário (só contorno), para as ações que não são a principal do ecrã. No detalhe da
 * viagem, «Contactar condutor» é o `Botao` cheio e os outros são este (desenho A, decisão 10).
 * `ativo` a false desativa-o (por exemplo, durante um pedido).
 */
@Composable
fun BotaoSecundario(texto: String, ativo: Boolean = true, acao: () -> Unit) {
    OutlinedButton(onClick = acao, enabled = ativo) { Text(texto) }
}

/**
 * Barra de progresso, mensagem de erro e aviso do ViewModel. O TalkBack lê-os sem o utilizador os
 * procurar (RC28-13): o erro é assertivo (`MensagemErro`, o mesmo dos ecrãs de F001/F002) e o
 * aviso, por exemplo «Avaliação guardada.», é educado (espera que acabe a leitura em curso).
 */
@Composable
fun Estado(vm: ComunidadeVm) {
    if (vm.ocupado) LinearProgressIndicator(Modifier.fillMaxWidth())
    MensagemErro(vm.erro.ifBlank { null })
    if (vm.aviso.isNotBlank()) {
        Text(vm.aviso, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

/**
 * Texto com setas «→» (percurso, pontos, ordem dos locais). O ecrã mostra a seta; o TalkBack lê
 * «para» em vez do nome do símbolo, como o `TextoPercurso` das viagens (RC28-15, RC23-21,
 * RC24-13). Recebe o texto, um modificador opcional (por exemplo, cabeçalho) e o estilo.
 */
@Composable
fun TextoComSeta(
    texto: String,
    modifier: Modifier = Modifier,
    estilo: TextStyle = LocalTextStyle.current
) {
    val falado = texto.replace(" → ", " para ")
    Text(texto, modifier.semantics { contentDescription = falado }, style = estilo)
}

/** Cartão para um elemento de uma lista (viagem, pedido, mensagem, notificação). */
@Composable
fun Bloco(conteudo: @Composable ColumnScope.() -> Unit) {
    CartaoCampus(modifier = Modifier.padding(vertical = 4.dp), conteudo = conteudo)
}

/**
 * Data da API (UTC com `Z`) em «dd/MM/aaaa às HH:mm» na hora de Portugal (RNF-FIA-04). Se não a
 * conseguir ler, devolve o texto recebido.
 */
fun dataPt(valor: String): String = DataHoraFormatter.formatar(valor)

/**
 * Só a hora de uma data da API, «HH:mm» na hora de Portugal (RNF-FIA-04), para a coluna da hora
 * das listas do desenho A (pesquisa e «Os meus pedidos»). Se não a conseguir ler, devolve o texto
 * recebido, como `dataPt`.
 */
fun horaPt(valor: String): String = DataHoraFormatter.campos(valor)?.hora ?: valor

/**
 * Lugares disponíveis de uma viagem, como no web (RC23-22, O1 do 68): «1 lugar disponível» ou
 * «N lugares disponíveis» (singular só para 1). Usado na pesquisa, no detalhe e nas participações.
 */
fun textoDosLugares(lugares: Int): String =
    if (lugares == 1) "1 lugar disponível" else "$lugares lugares disponíveis"
