package pt.ipca.g15.campuscarpool.sistema

import android.Manifest
import android.app.AlarmManager
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.SystemClock
import android.security.NetworkSecurityPolicy
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import java.time.Instant
import java.time.LocalDate
import java.util.TimeZone
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import pt.ipca.g15.campuscarpool.MainActivity
import pt.ipca.g15.campuscarpool.R
import pt.ipca.g15.campuscarpool.ui.comunidade.AvaliacoesVm

/** Início da mensagem da app quando não consegue contactar o servidor (`ErrosApi`, falha de rede). */
private const val SEM_LIGACAO_AO_SERVIDOR = "Não foi possível contactar o servidor."

/**
 * Testes de sistema transversais (requisitos não funcionais) no emulador, contra a API real do
 * anfitrião de teste: TSM-057 (parte no emulador), 059, 061, 062, 063, 064 e 078. A parte
 * estática do TSM-057 e o TSM-058 (segredos no código e no APK) correm fora do emulador, em
 * `e2e/verificacoes-estaticas.sh`.
 */
@RunWith(AndroidJUnit4::class)
class TransversaisTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    private val instrumentacao get() = InstrumentationRegistry.getInstrumentation()
    private val contexto get() = instrumentacao.targetContext

    /**
     * TSM-057 (parte no emulador) — HTTPS em produção e contrato comum (RNF-SEG-01, RNF-COM-03).
     * O APK de teste fala com a API v1 do anfitrião; o texto claro só vale para os três endereços
     * locais da variante debug. A configuração de release e o endereço por omissão (HTTPS)
     * verificam-se em `verificacoes-estaticas.sh`. Se a sessão não abrir, a falha diz se ficou um
     * erro visível, o pedido de entrada pendente ou nenhum dos dois.
     */
    @Test fun tsm057HttpsEContratoComumDaApi() {
        assertTrue(AnfitriaoDeTeste.api, AnfitriaoDeTeste.api.endsWith("/api/v1/"))
        val politica = NetworkSecurityPolicy.getInstance()
        for (local in listOf("10.0.2.2", "127.0.0.1", "localhost")) {
            assertTrue("Recusado para $local.", politica.isCleartextTrafficPermitted(local))
        }
        for (publico in listOf("example.com", "campuscarpool.pt", "azurewebsites.net")) {
            assertFalse("Aceite para $publico.", politica.isCleartextTrafficPermitted(publico))
        }
        val conta = Contas.criarContaConfirmada("CD")
        compose.submeterEntrada(conta)
        esperarSessaoIniciada()
        assertEquals(conta.id, Contas.idDaSessao(tokenDaApp() ?: error("Sem sessão na app.")))
    }

    /**
     * TSM-059 — Renderização segura de conteúdo do utilizador (RNF-SEG-12). Os textos X1 a X4
     * gravados no perfil, numa viagem e numa mensagem aparecem tal e qual a outro utilizador, sem
     * `WebView`; uma ligação `javascript:` (X5) é recusada pela API (no ecrã, TSM-011).
     */
    @Test fun tsm059RenderizacaoSeguraDeConteudoDoUtilizador() {
        val b = Contas.criarContaConfirmada("CD")
        val (x1, x2, x3, x4) = TEXTOS_HTML
        val perfil = JSONObject().put("nome", b.nome).put("curso", x1).put("instituicao", x4)
        AnfitriaoDeTeste.pedirApi("PUT", "/utilizadores/me", 200, perfil, b.token)
        val s = Viagens.sufixoUnico()
        val viagem = Viagens.criar(b, sufixo = s, origem = "$x2 $s", destino = "$x3 $s")
        val a = Contas.criarContaConfirmada("PA")
        Comunicacao.enviarMensagem(b, a, x4)
        val ligacao = JSONObject().put("url", "javascript:alert(1)").put("descricao", "X5")
        val recusa = AnfitriaoDeTeste.pedir(
            "POST",
            AnfitriaoDeTeste.api + "utilizadores/me/ligacoes",
            ligacao,
            b.token
        )
        assertEquals(400, recusa.codigo)
        compose.iniciarSessao(a)

        Ligacoes.perfil(b.id)
        compose.esperarTexto("Curso: $x1")
        compose.esperarTexto("Instituição: $x4")
        assertTrue(compose.semWebView())

        compose.abrirDetalhePelaPesquisa(viagem)
        compose.esperarTexto("$x2 $s → $x3 $s")
        assertTrue(compose.semWebView())

        Ligacoes.perfil(b.id)
        compose.tocar("Enviar mensagem")
        compose.esperarTexto(x4)
        assertTrue(compose.semWebView())
    }

    /**
     * TSM-061 — Não pedir nem conservar localização contínua (RNF-PRI-02). O manifesto não pede
     * localização e nenhum serviço da app é de localização; a pesquisa e o mapa funcionam sem
     * ela; depois de usar o mapa, a app continua sem nenhuma autorização de localização (o
     * segundo plano verifica-se por estes factos, não pela observação do processo; desvio).
     */
    @Test fun tsm061NaoPedirNemConservarLocalizacao() {
        val pacote = contexto.packageName
        val info = contexto.packageManager.getPackageInfo(
            pacote,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES
        )
        val pedidas = info.requestedPermissions.orEmpty().toList()
        assertTrue(pedidas.none { it.contains("LOCATION") })
        for (servico in info.services.orEmpty()) {
            val localizacao = servico.foregroundServiceType and
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            assertEquals("Serviço de localização: ${servico.name}.", 0, localizacao)
        }
        val viagem = Viagens.criar(Contas.criarContaConfirmada("CD"))
        compose.iniciarSessao(Contas.criarContaConfirmada("T3"))

        compose.abrirDetalhePelaPesquisa(viagem)
        assertTrue(compose.mapaDesenhado().linhas.isNotEmpty())

        for (permissao in listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION
        )) {
            assertEquals(PackageManager.PERMISSION_DENIED, contexto.checkSelfPermission(permissao))
        }
    }

    /**
     * TSM-062 — Português europeu e mensagens de erro úteis (RNF-USA-01, 02). Os erros 400, 401,
     * 403, 409 e 503 e o estado vazio mostram frases em português, sem texto técnico, e a
     * navegação continua a funcionar. O 503 corre duas vezes: com `{ erro }` (a app mostra o
     * texto da API) e sem corpo (a app mostra o seu próprio texto). O 429 não se provoca
     * (limitador desligado; desvio).
     */
    @Test fun tsm062PortuguesEuropeuEMensagensDeErroUteis() {
        val pendente = Contas.criarContaPorConfirmar("NC")
        val conta = Contas.criarContaConfirmada("PA")
        val condutor = Contas.criarContaConfirmada("CD")
        val viagem = Viagens.criar(condutor)

        // 401 e 403 na entrada; 409 no registo.
        compose.tocar("Entrar")
        entrar(conta.email, Contas.palavraPasseValida())
        assertMensagemUtil(esperarErro())
        entrar(pendente.email, pendente.palavraPasse)
        compose.esperarTexto("Conta por confirmar.")
        compose.tocar("Criar conta")
        compose.escrever("registo-nome", conta.nome)
        compose.escrever("registo-email", conta.email)
        compose.escrever("registo-password", conta.palavraPasse)
        compose.escrever("registo-confirmacao", conta.palavraPasse)
        compose.tocarNaEtiqueta("registo-submit")
        compose.esperarTexto("Email já registado.")

        // 400 no pedido, 503 e estado vazio na pesquisa.
        compose.tocar("Entrar")
        entrar(conta.email, conta.palavraPasse)
        compose.esperarTexto("Terminar sessão")
        compose.abrirParticipacaoPelaPesquisa(viagem)
        val invalido = Participacoes.tentarPedir(conta, viagem.id, viagem.destino, null)
        compose.escrever("comunidade-Recolha (opcional)", viagem.destino)
        compose.tocar("Enviar pedido")
        compose.esperarTexto(erroDe(invalido))
        assertMensagemUtil(erroDe(invalido))
        // 503 com { erro }: a app mostra o texto que a API enviou (contrato da I112).
        AnfitriaoDeTeste.falharApi(conta.id, true)
        try {
            compose.pesquisar(viagem.origem)
            compose.esperarTexto(
                "Serviço temporariamente indisponível. Tenta novamente dentro de momentos."
            )
        } finally {
            AnfitriaoDeTeste.falharApi(conta.id, false)
        }
        // 503 sem corpo (como o de um proxy): a app mostra o seu próprio texto para o 503.
        AnfitriaoDeTeste.falharApi(conta.id, true, ModoDeFalha.SEM_CORPO)
        try {
            compose.pesquisar(viagem.origem)
            val textoDaApp =
                "O serviço está temporariamente indisponível. Tenta novamente mais tarde."
            compose.esperarTexto(textoDaApp)
            assertMensagemUtil(textoDaApp)
        } finally {
            AnfitriaoDeTeste.falharApi(conta.id, false)
        }
        compose.pesquisar("Inexistente ${viagem.sufixo}")
        compose.esperarTexto(
            "Nenhuma viagem corresponde à pesquisa. Experimenta outros filtros ou outra data."
        )

        // A navegação continua: outro separador abre normalmente.
        compose.tocar("Histórico")
        compose.esperarTexto("Viagens como condutor")
    }

    /**
     * TSM-063 — Robustez perante perda de rede, rotação e restauro (RNF-USA-02, RNF-FIA-04). Sem
     * ligação ao servidor, a lista falha e recupera com «Tentar novamente»; o formulário
     * preenchido sobrevive à rotação; sem rede, aparece o aviso «Sem ligação»; sem ligação ao
     * servidor, guardar mostra a falha de ligação (não um erro de validação) e mantém os dados;
     * com a ligação de volta, a viagem é criada uma só vez, com a hora pedida.
     *
     * A rede do emulador só se corta (modo de avião) para o aviso «Sem ligação». As ações sem
     * ligação (carregar a lista, guardar) usam o corte da ligação pelo anfitrião, só para esta
     * conta (AUX-13, modo `LIGACAO`): a app recebe a mesma falha de rede, mas o teste nunca toca
     * no ecrã com o emulador sem rede (desvio declarado; ver o bloqueio de 02/12 no README).
     */
    @Test fun tsm063RobustezPeranteRedeERotacao() {
        val condutor = Contas.criarContaConfirmada("CD")
        val s = Viagens.sufixoUnico()
        val partida = Viagens.daquiADias(2)
        val (data, hora) = camposDe(partida)
        val campos = mapOf(
            "viagem-origem" to "Felgueiras $s",
            "viagem-destino" to "Porto $s",
            "viagem-data" to data,
            "viagem-hora" to hora,
            "viagem-lugares" to "3"
        )
        compose.iniciarSessao(condutor)

        // 1. Carregar a lista sem ligação ao servidor: a falha de ligação e «Tentar novamente»;
        //    com a ligação de volta, a lista carrega.
        AnfitriaoDeTeste.falharApi(condutor.id, true, ModoDeFalha.LIGACAO)
        try {
            compose.tocar("As minhas viagens")
            compose.esperarTextoQueContem(SEM_LIGACAO_AO_SERVIDOR)
        } finally {
            AnfitriaoDeTeste.falharApi(condutor.id, false)
        }
        compose.tocar(contexto.getString(R.string.tentar))
        compose.esperarTexto(contexto.getString(R.string.criar_viagem))
        compose.tocarNaEtiqueta("viagens-criar")
        compose.esperarTexto("Lugares oferecidos")
        for ((etiqueta, valor) in campos) compose.escrever(etiqueta, valor)

        // 2. Rotação: a atividade é recriada e os campos ficam.
        try {
            rodar(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            for ((etiqueta, valor) in campos) assertEquals(valor, compose.textoDoCampo(etiqueta))
        } finally {
            rodar(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
        }
        for ((etiqueta, valor) in campos) assertEquals(valor, compose.textoDoCampo(etiqueta))

        // 3. Sem rede (modo de avião): o aviso «Sem ligação» aparece; com a rede de volta, some.
        val semRede = contexto.getString(R.string.sem_rede)
        compose.esperarQueDesapareca(semRede)
        try {
            mudarModoDeAviao(ligado = true)
            compose.esperarTexto(semRede)
        } finally {
            mudarModoDeAviao(ligado = false)
        }
        esperarPeloAnfitriao()
        compose.esperarQueDesapareca(semRede)

        // 4. Sem ligação ao servidor: guardar mostra a falha de ligação, sem erros de validação,
        //    e os campos ficam.
        AnfitriaoDeTeste.falharApi(condutor.id, true, ModoDeFalha.LIGACAO)
        try {
            compose.tocarNaEtiqueta("viagem-guardar")
            compose.esperarTextoQueContem(SEM_LIGACAO_AO_SERVIDOR)
            assertFalse(compose.haTexto("Indica a origem."))
            for ((etiqueta, valor) in campos) assertEquals(valor, compose.textoDoCampo(etiqueta))
        } finally {
            AnfitriaoDeTeste.falharApi(condutor.id, false)
        }

        // 5. Com a ligação de volta: nada foi criado; guardar cria uma viagem, com a hora pedida.
        assertEquals(0, Viagens.minhas(condutor).length())
        compose.tocarNaEtiqueta("viagem-guardar")
        compose.esperarTextoQueContem("Viagem criada.")
        val minhas = Viagens.minhas(condutor)
        assertEquals(1, minhas.length())
        assertEquals(partida, Instant.parse(minhas.getJSONObject(0).getString("partidaEm")))
    }

    /**
     * TSM-064 — Hora de Portugal e mudança de fuso (RNF-FIA-04). Com o telemóvel em Berlim, uma
     * viagem de inverno e outra de verão criadas às 14:00 chegam à API em UTC com `Z` sem desvio
     * (14:00Z e 13:00Z) e aparecem às 14:00, em Berlim e em Lisboa.
     */
    @Test fun tsm064HoraDePortugalEMudancaDeFuso() {
        val condutor = Contas.criarContaConfirmada("CD")
        val diaDeInverno = proximoDia(12, 15)
        val diaDeVerao = proximoDia(7, 15)
        // O que se espera, escrito à mão (não calculado pelos mesmos formatadores do teste):
        // 14:00 em Portugal é 14:00Z no inverno e 13:00Z no verão; no ecrã, «dd/MM/aaaa às 14:00».
        val utcEsperado = mapOf(
            "${diaDeInverno}T14:00:00Z" to "${noEcra(diaDeInverno)} às 14:00",
            "${diaDeVerao}T13:00:00Z" to "${noEcra(diaDeVerao)} às 14:00"
        )
        compose.iniciarSessao(condutor)
        try {
            mudarFuso("Europe/Berlin")
            compose.tocar("As minhas viagens")
            for (dia in listOf(diaDeInverno, diaDeVerao)) criarPeloFormulario(dia, "14:00")

            // A API recebeu os instantes certos, em UTC com Z (o texto tal como a API o devolve).
            val minhas = Viagens.minhas(condutor)
            val gravadas = (0 until minhas.length()).map {
                minhas.getJSONObject(it).getString("partidaEm")
            }
            for (texto in gravadas) assertTrue("Sem Z: $texto.", texto.endsWith("Z"))
            assertEquals(utcEsperado.keys, gravadas.map { Instant.parse(it).toString() }.toSet())
            for (noEcra in utcEsperado.values) compose.esperarTexto(noEcra)

            // Em Lisboa, depois de recriar o ecrã, as mesmas horas.
            mudarFuso(FUSO_DE_LISBOA)
            compose.activityRule.scenario.recreate()
            for (noEcra in utcEsperado.values) compose.esperarTexto(noEcra)
        } finally {
            mudarFuso(FUSO_DE_LISBOA)
        }
    }

    /**
     * TSM-078 — Cabeçalhos e anúncio de erros nos ecrãs da comunidade (RNF-USA-02). O título de
     * cada ecrã (e a rota, no detalhe) é um cabeçalho; o erro da API está numa região viva
     * assertiva e o aviso de sucesso numa educada; a seta lê-se «para» e os botões de avaliar
     * dizem a quem e quanto. A leitura real com o TalkBack fica para a verificação manual.
     */
    @Test fun tsm078CabecalhosEAnuncioDeErros() {
        val condutor = Contas.criarContaConfirmada("CD")
        val a = Contas.criarContaConfirmada("PA")
        val ativa = Viagens.criar(condutor)
        Viagens.passageiroAceite(condutor, a, ativa)
        val concluida = Viagens.criar(condutor)
        Viagens.passageiroAceite(condutor, a, concluida)
        Viagens.concluir(condutor, concluida)
        Comunicacao.enviarMensagem(condutor, a, "Olá ${ativa.sufixo}")
        compose.iniciarSessao(a)

        // Comunidade e os seus separadores.
        compose.tocar("Pesquisar e participar")
        esperarCabecalho("Campus Carpool")
        for ((separador, titulo) in listOf(
            "Participações" to "Os meus pedidos",
            "Mensagens" to "Mensagens individuais",
            "Notificações" to "Notificações",
            "Histórico" to "Histórico"
        )) {
            compose.tocar(separador)
            esperarCabecalho(titulo)
        }
        compose.tocar("Mensagens")
        compose.tocarNoQueContem(condutor.nome)
        esperarCabecalho("Conversa com ${condutor.nome}")

        // Detalhe: título, rota lida «para», avisos e participações.
        compose.abrirDetalhePelaPesquisa(ativa)
        esperarCabecalho("Detalhe da viagem")
        val rota = hasContentDescription("${ativa.origem} para ${ativa.destino}") and isHeading()
        assertEquals(1, compose.contar(rota))
        compose.tocar("Avisos da viagem")
        esperarCabecalho("Avisos da viagem")
        compose.tocar("Pedir ou gerir participação")
        esperarCabecalho("Participações")

        // Erro da API: região viva assertiva.
        AnfitriaoDeTeste.falharApi(a.id, true)
        try {
            compose.tocar("Atualizar detalhe")
            val erro = esperarErro()
            assertEquals(1, compose.contar(hasText(erro) and regiaoViva(LiveRegionMode.Assertive)))
        } finally {
            AnfitriaoDeTeste.falharApi(a.id, false)
        }

        // Avaliar, na viagem concluída: cabeçalho, botões com nome e aviso educado.
        compose.abrirSeparador("Histórico")
        compose.esperarTextoQueContem(concluida.origem)
        val posicao = posicaoNoHistorico(a, concluida)
        compose.tocarNoEnesimo("Abrir viagem", posicao)
        compose.esperarTexto("Detalhe da viagem")
        compose.tocar("Avaliar participantes")
        esperarCabecalho("Avaliar participantes")
        compose.tocarPelaDescricao("Dar 4 de 5 a ${condutor.nome}")
        compose.esperarTexto(AvaliacoesVm.AVALIACAO_GUARDADA)
        val aviso = hasText(AvaliacoesVm.AVALIACAO_GUARDADA) and regiaoViva(LiveRegionMode.Polite)
        assertEquals(1, compose.contar(aviso))
    }

    /** Escreve o email e a palavra-passe no ecrã de entrada e toca em «Entrar». */
    private fun entrar(email: String, palavraPasse: String) {
        compose.escrever("login-email", email)
        compose.escrever("login-password", palavraPasse)
        compose.tocarNaEtiqueta("login-submit")
    }

    /**
     * Depois de submeter a entrada, espera (no máximo `ESPERA_MAXIMA`) pela área autenticada
     * («Terminar sessão») ou por um erro visível. A decisão usa só o que se viu na sondagem que
     * terminou a espera: sessão, passa; erro, falha com o texto; nada no prazo, falha e diz se o
     * pedido ainda estava pendente («A entrar…»). Uma sessão que só abra depois não conta.
     */
    private fun esperarSessaoIniciada() {
        val segundos = ESPERA_MAXIMA / 1000
        var sessao = false
        var erro: String? = null
        val inicio = SystemClock.uptimeMillis()
        var vistoEm = inicio
        try {
            compose.waitUntil(ESPERA_MAXIMA) {
                sessao = compose.haTexto("Terminar sessão")
                erro = if (sessao) null else erroVisivel()
                vistoEm = SystemClock.uptimeMillis()
                sessao || erro != null
            }
        } catch (e: ComposeTimeoutException) {
            // Prazo esgotado: a falha mantém-se; só se diz em que estado ficou o ecrã.
            val aEntrar = contexto.getString(R.string.a_entrar)
            val estado = if (compose.haTexto(aEntrar)) {
                "o pedido de entrada continua pendente («$aEntrar»)"
            } else {
                "sem erro visível nem pedido pendente"
            }
            throw AssertionError("Sem sessão ao fim de $segundos s: $estado.", e)
        }
        if (!sessao) throw AssertionError("A entrada falhou com o erro visível «$erro».")
        // A sessão só conta se a sondagem que a viu acabou dentro do prazo.
        if (vistoEm - inicio > ESPERA_MAXIMA) {
            throw AssertionError("A sessão só abriu depois de $segundos s.")
        }
    }

    /** Espera por uma mensagem de erro (região viva assertiva) no ecrã e devolve o texto. */
    private fun esperarErro(): String {
        compose.waitUntil(ESPERA_MAXIMA) { erroVisivel() != null }
        return erroVisivel() ?: error("O erro desapareceu do ecrã.")
    }

    /** Texto da primeira mensagem de erro (região viva assertiva) no ecrã, ou null se não houver. */
    private fun erroVisivel(): String? {
        val erro = regiaoViva(LiveRegionMode.Assertive)
        val nos = compose.onAllNodes(erro, useUnmergedTree = true).fetchSemanticsNodes()
        val no = nos.firstOrNull()
        return no?.config?.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
    }

    /** Falha se a mensagem estiver vazia ou tiver texto técnico (códigos, exceções, JSON). */
    private fun assertMensagemUtil(mensagem: String) {
        assertTrue("Mensagem vazia.", mensagem.isNotBlank())
        for (tecnico in listOf("HTTP", "Exception", "{", "null", "error", "Error")) {
            assertFalse("Mensagem técnica: «$mensagem».", mensagem.contains(tecnico))
        }
    }

    /** Elementos numa região viva do modo dado (assertiva para erros, educada para avisos). */
    private fun regiaoViva(modo: LiveRegionMode) =
        SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, modo)

    /** Espera por um cabeçalho (para o TalkBack) com este texto. */
    private fun esperarCabecalho(texto: String) {
        compose.waitUntil(ESPERA_MAXIMA) { compose.contar(hasText(texto) and isHeading()) > 0 }
    }

    /**
     * Roda o ecrã e espera pela atividade nova, já com a orientação pedida (a recriação é
     * assíncrona: sem esta espera, a recriação podia acontecer a meio do passo seguinte).
     *
     * @param orientacao orientação pedida (`ActivityInfo.SCREEN_ORIENTATION_*`).
     * @param esperada orientação da configuração que a atividade nova tem de ter
     *   (`Configuration.ORIENTATION_*`).
     */
    private fun rodar(orientacao: Int, esperada: Int) {
        compose.activityRule.scenario.onActivity { it.requestedOrientation = orientacao }
        compose.waitUntil(ESPERA_MAXIMA) { orientacaoDaAtividadeRetomada() == esperada }
        compose.esperarTexto("Lugares oferecidos")
    }

    /** Orientação da atividade retomada (à frente), ou null a meio de uma recriação. */
    private fun orientacaoDaAtividadeRetomada(): Int? {
        var orientacao: Int? = null
        instrumentacao.runOnMainSync {
            val retomadas = ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(Stage.RESUMED)
            orientacao = retomadas.firstOrNull()?.resources?.configuration?.orientation
        }
        return orientacao
    }

    /** Muda o fuso horário do emulador (`AlarmManager.setTimeZone`, com a permissão da shell). */
    private fun mudarFuso(fuso: String) {
        instrumentacao.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.SET_TIME_ZONE)
        try {
            contexto.getSystemService(AlarmManager::class.java).setTimeZone(fuso)
        } finally {
            instrumentacao.uiAutomation.dropShellPermissionIdentity()
        }
        compose.waitUntil(ESPERA_MAXIMA) { TimeZone.getDefault().id == fuso }
    }

    /** O próximo dia `dia` do mês `mes` (pelo menos amanhã, no calendário de Portugal). */
    private fun proximoDia(mes: Int, dia: Int): LocalDate {
        val hoje = LocalDate.now(PORTUGAL)
        val data = LocalDate.of(hoje.year, mes, dia)
        return if (data.isAfter(hoje)) data else data.plusYears(1)
    }

    /** A data como se escreve no formulário e no ecrã: «dd/MM/aaaa». */
    private fun noEcra(dia: LocalDate): String =
        "%02d/%02d/%d".format(dia.dayOfMonth, dia.monthValue, dia.year)

    /** Na lista «As minhas viagens», cria uma viagem pelo formulário com este dia e hora. */
    private fun criarPeloFormulario(dia: LocalDate, hora: String) {
        val s = Viagens.sufixoUnico()
        compose.tocarNaEtiqueta("viagens-criar")
        compose.esperarTexto("Lugares oferecidos")
        compose.escrever("viagem-origem", "Barcelos $s")
        compose.escrever("viagem-destino", "Braga $s")
        compose.escrever("viagem-data", noEcra(dia))
        compose.escrever("viagem-hora", hora)
        compose.escrever("viagem-lugares", "2")
        compose.tocarNaEtiqueta("viagem-guardar")
        compose.esperarTextoQueContem("Viagem criada.")
    }

    /** Posição (a contar de 0) do botão «Abrir viagem» desta viagem no histórico de `conta`. */
    private fun posicaoNoHistorico(conta: Conta, viagem: ViagemDeTeste): Int {
        val historico = Viagens.historico(conta)
        val ids = mutableListOf<String>()
        for (lista in listOf("viagensComoCondutor", "viagensComoPassageiro")) {
            val viagens = historico.getJSONArray(lista)
            for (i in 0 until viagens.length()) ids += viagens.getJSONObject(i).getString("id")
        }
        return ids.indexOf(viagem.id)
    }
}
