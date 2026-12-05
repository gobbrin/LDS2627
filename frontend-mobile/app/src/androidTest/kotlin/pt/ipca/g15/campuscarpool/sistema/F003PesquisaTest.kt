package pt.ipca.g15.campuscarpool.sistema

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import pt.ipca.g15.campuscarpool.MainActivity

/**
 * Testes de sistema de F003 (pesquisa e detalhe de viagens) no emulador, contra a API real do
 * anfitrião de teste: TSM-023 a TSM-026 e TSM-030. As viagens têm um sufixo único na origem e no
 * destino, para a pesquisa só encontrar as do próprio teste.
 */
@RunWith(AndroidJUnit4::class)
class F003PesquisaTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    /**
     * TSM-023 — Pesquisar viagens por origem e destino (RF-F003-01, 02, 05). Só aparecem as
     * viagens que correspondem aos filtros, pela partida crescente. Com o TalkBack: o separador
     * escolhido é «separador, selecionado» e a rota do detalhe lê a seta como «para».
     */
    @Test fun tsm023PesquisarPorOrigemEDestino() {
        val condutor = Contas.criarContaConfirmada("CD")
        val s = Viagens.sufixoUnico()
        val felgueirasPorto = Viagens.criar(
            condutor,
            origem = "Felgueiras $s",
            destino = "Porto $s",
            partida = Viagens.daquiADias(3)
        )
        Viagens.criar(
            condutor,
            origem = "Braga $s",
            destino = "Porto $s",
            partida = Viagens.daquiADias(2)
        )
        Viagens.criar(
            condutor,
            origem = "Felgueiras $s",
            destino = "Guimarães $s",
            partida = Viagens.daquiADias(4)
        )
        compose.iniciarSessao(Contas.criarContaConfirmada("T3"))

        // 1. Origem e destino: só Felgueiras → Porto.
        compose.pesquisar("Felgueiras $s", "Porto $s")
        compose.esperarTexto("1 viagem encontrada")
        assertEquals(1, compose.contar(resultado(felgueirasPorto)))
        assertFalse(compose.haTextoQueContem("Braga $s"))
        assertFalse(compose.haTextoQueContem("Guimarães $s"))
        val separadorEscolhido = hasContentDescription("Pesquisa") and
            SemanticsMatcher.expectValue(SemanticsProperties.Selected, true) and
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        assertEquals(1, compose.contar(separadorEscolhido))

        // 2. Só o destino: as duas viagens para o Porto, a mais cedo primeiro.
        compose.pesquisar("", "Porto $s")
        compose.esperarTexto("2 viagens encontradas")
        assertFalse(compose.haTextoQueContem("Guimarães $s"))
        // Posição vertical sem recorte (os resultados podem estar abaixo da parte visível).
        val braga = compose.onNode(hasText("Braga $s")).fetchSemanticsNode().positionInRoot.y
        val felgueiras = compose.onNode(
            hasText("Felgueiras $s")
        ).fetchSemanticsNode().positionInRoot.y
        assertTrue("A viagem mais cedo não vem primeiro ($braga, $felgueiras).", braga < felgueiras)

        // 3. No detalhe, a rota é um cabeçalho lido «Felgueiras … para Porto …».
        compose.pesquisar("Felgueiras $s", "Porto $s")
        compose.esperarTexto("1 viagem encontrada")
        compose.tocar("Consultar detalhe")
        compose.esperarTexto("Detalhe da viagem")
        val rotaLida = hasContentDescription("Felgueiras $s para Porto $s") and isHeading()
        compose.waitUntil(ESPERA_MAXIMA) { compose.contar(rotaLida) == 1 }
    }

    /**
     * TSM-024 — Filtrar disponibilidade e viagens não elegíveis (RF-F003-01, 02, 05). Das quatro
     * viagens (cheia, já partida, indisponível e futura com vaga) só a última aparece.
     */
    @Test fun tsm024FiltrarViagensNaoElegiveis() {
        val condutor = Contas.criarContaConfirmada("CD")
        val s = Viagens.sufixoUnico()
        val origem = "Lousada $s"
        val cheia = Viagens.criar(condutor, origem = origem, destino = "Cheia $s", lugares = 1)
        Viagens.passageiroAceite(condutor, Contas.criarContaConfirmada("PA"), cheia)
        val partida = Viagens.criar(condutor, origem = origem, destino = "Passada $s")
        AnfitriaoDeTeste.recuarPartida(partida.id)
        val indisponivel = Viagens.criar(condutor, origem = origem, destino = "Indisponivel $s")
        Viagens.indisponibilizar(condutor, indisponivel)
        Viagens.criar(condutor, origem = origem, destino = "Vaga $s")
        compose.iniciarSessao(Contas.criarContaConfirmada("T3"))

        compose.pesquisar(origem)

        compose.esperarTexto("1 viagem encontrada")
        assertTrue(compose.haTextoQueContem("Vaga $s"))
        for (fora in listOf("Cheia $s", "Passada $s", "Indisponivel $s")) {
            assertFalse("A pesquisa mostra «$fora».", compose.haTextoQueContem(fora))
        }
    }

    /**
     * TSM-025 — Pesquisa sem resultados e recuperação após falha (RF-F003-01; RNF-USA-02). Sem
     * resultados aparece a sugestão de outros filtros; com a API em falha (503, AUX-13) aparece só
     * a mensagem do serviço, que é outra: nem o estado vazio nem a lista da pesquisa anterior
     * ficam por baixo dela (correção de 01/12); restaurada a API, os resultados aparecem.
     */
    @Test fun tsm025PesquisaSemResultadosERecuperacaoAposFalha() {
        val condutor = Contas.criarContaConfirmada("CD")
        val viagem = Viagens.criar(condutor)
        val terceiro = Contas.criarContaConfirmada("T3")
        val semResultados =
            "Nenhuma viagem corresponde à pesquisa. Experimenta outros filtros ou outra data."
        compose.iniciarSessao(terceiro)

        // 1. Destino que não existe: estado vazio.
        compose.pesquisar("", "Inexistente ${viagem.sufixo}")
        compose.esperarTexto("0 viagens encontradas")
        compose.esperarTexto(semResultados)

        // 2. API em falha: só a mensagem de falha, sem o estado vazio da pesquisa anterior.
        pesquisarComAApiEmFalha(terceiro, viagem.origem)
        assertFalse(compose.haTextoQueContem("viagens encontradas"))
        assertFalse(compose.haTexto(semResultados))

        // 3. Restaurada a API, a mesma pesquisa mostra a viagem e a falha desaparece.
        compose.tocar("Pesquisar")
        compose.esperarTexto("1 viagem encontrada")
        assertEquals(1, compose.contar(resultado(viagem)))
        assertFalse(compose.haTextoQueContem("Serviço temporariamente indisponível"))
        assertFalse(compose.haTexto(semResultados))

        // 4. Nova falha depois de haver resultados: a lista anterior também não fica à vista.
        pesquisarComAApiEmFalha(terceiro, viagem.origem)
        assertEquals(0, compose.contar(resultado(viagem)))
        assertFalse(compose.haTexto("1 viagem encontrada"))
        assertFalse(compose.haTexto("Consultar detalhe"))
    }

    /**
     * Pesquisa `origem` com a API em falha para `conta` (503 com `{ erro }`, AUX-13) e espera pela
     * mensagem de falha (o texto que a API enviou), que pede para tentar de novo; confirma que o
     * filtro escrito continua no campo. No fim a API volta ao normal.
     */
    private fun pesquisarComAApiEmFalha(conta: Conta, origem: String) {
        AnfitriaoDeTeste.falharApi(conta.id, true)
        try {
            compose.pesquisar(origem)
            compose.esperarTexto(
                "Serviço temporariamente indisponível. Tenta novamente dentro de momentos."
            )
            // A falha mantém os filtros (especificação do TSM-025).
            assertEquals(origem, compose.textoDoCampo("comunidade-Origem"))
        } finally {
            AnfitriaoDeTeste.falharApi(conta.id, false)
        }
    }

    /**
     * TSM-026 — Detalhes, condutor e visibilidade dos passageiros (RF-F003-03, 04, 06, 07, 08).
     * O utilizador externo vê o condutor e os dados da viagem, sem os passageiros nem os pontos
     * deles; o passageiro aceite vê «Passageiros aceites» com os pontos; o condutor vê a mesma
     * lista em «Pedir ou gerir participação».
     */
    @Test fun tsm026DetalhesCondutorEVisibilidadeDosPassageiros() {
        val condutor = Contas.criarContaConfirmada("CD")
        val aceite = Contas.criarContaConfirmada("PA")
        val viagem = Viagens.criar(condutor)
        val recolha = "Recolha PA ${viagem.sufixo}"
        Viagens.passageiroAceite(condutor, aceite, viagem, recolha)

        // 1. Utilizador externo.
        compose.iniciarSessao(Contas.criarContaConfirmada("T3"))
        compose.abrirDetalhePelaPesquisa(viagem)
        compose.esperarTexto("Condutor: ${condutor.nome} · Sem avaliações")
        assertTrue(compose.haTexto("Perfil de ${condutor.nome}"))
        assertTrue(compose.haTextoQueContem("2 lugares disponíveis"))
        assertFalse(compose.haTexto("Passageiros aceites"))
        assertFalse("O externo vê a recolha do aceite.", compose.haTextoQueContem(recolha))
        assertFalse(compose.haTextoQueContem(aceite.nome))

        // 2. Passageiro aceite.
        compose.trocarDeConta(aceite)
        compose.abrirDetalhePelaPesquisa(viagem)
        compose.esperarTexto("O teu pedido nesta viagem está aceite.")
        compose.esperarTexto("Passageiros aceites")
        compose.esperarTextoQueContem(aceite.nome)
        assertTrue(compose.haTextoQueContem(recolha))

        // 3. Condutor, pela gestão da viagem.
        compose.trocarDeConta(condutor)
        compose.tocar("As minhas viagens")
        compose.tocarPelaDescricao("Gerir viagem de ${viagem.origem} para ${viagem.destino}")
        compose.tocarNaEtiqueta("viagem-abrir-detalhe")
        compose.esperarTexto("Detalhe da viagem")
        compose.tocar("Pedir ou gerir participação")
        compose.esperarTexto("Passageiros aceites")
        compose.esperarTextoQueContem(aceite.nome)
        assertTrue(compose.haTextoQueContem(recolha))
    }

    /**
     * TSM-030 — Pesquisa e mapa sem localização contínua (RF-F003-01; RNF-PRI-02). A app não pede
     * nem tem autorização de localização; a pesquisa com locais escritos e o mapa funcionam sem
     * GPS, sem nenhum diálogo do sistema a interromper (a atividade continua à frente).
     */
    @Test fun tsm030PesquisaEMapaSemLocalizacao() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val localizacao = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION
        )
        val pedidas = contexto.packageManager
            .getPackageInfo(contexto.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toList()
        for (permissao in localizacao) {
            assertFalse("O manifesto pede $permissao.", permissao in pedidas)
            assertEquals(
                PackageManager.PERMISSION_DENIED,
                contexto.checkSelfPermission(permissao)
            )
        }
        val viagem = Viagens.criar(Contas.criarContaConfirmada("CD"))
        compose.iniciarSessao(Contas.criarContaConfirmada("T3"))

        compose.abrirDetalhePelaPesquisa(viagem)
        val mapa = compose.mapaDesenhado()

        assertTrue(mapa.linhas.single().size > 2)
        assertEquals(Lifecycle.State.RESUMED, compose.activityRule.scenario.state)
    }

    /**
     * Um resultado da pesquisa, pela descrição que o TalkBack lê na linha com os dois nós
     * («Origem: X, destino: Y»). Não se confunde com o texto escrito nos campos de pesquisa.
     */
    private fun resultado(viagem: ViagemDeTeste) =
        hasContentDescription("Origem: ${viagem.origem}, destino: ${viagem.destino}")
}
