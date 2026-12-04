package pt.ipca.g15.campuscarpool.sistema

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Locale
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import pt.ipca.g15.campuscarpool.MainActivity

/**
 * Testes de sistema de F003 e F008 (mapa, rota e custo) no emulador, contra a API real do
 * anfitrião de teste: TSM-027 a TSM-029 e TSM-073.
 *
 * O mapa (osmdroid) é uma `View` Android fora da árvore de semântica do Compose e os mosaicos não
 * carregam (o emulador não tem Internet). Por isso o oráculo do traçado lê a linha e os
 * marcadores desenhados na `MapView` e compara-os com a `geometria` e os pontos que a API
 * devolve a essa conta (desvio declarado no README, como a ST-WEB-F008-06). A linha do anfitrião
 * passa pelos pontos de cada viagem, com um ponto desviado a meio de cada troço: nunca é uma reta.
 */
@RunWith(AndroidJUnit4::class)
class F008MapaTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    /**
     * TSM-027 — Mostrar percurso e pontos autorizados no mapa (RF-F008-03, 04, 05, 09). O condutor
     * e o aceite veem a rota com a recolha e a saída do aceite; o terceiro só a origem e o destino.
     * Para cada um, a linha desenhada é a `geometria` que a API lhe devolveu e a legenda diz que é
     * o traçado rodoviário (`geometriaAproximada` falso).
     */
    @Test fun tsm027PercursoEPontosAutorizadosNoMapa() {
        val condutor = Contas.criarContaConfirmada("CD")
        val aceite = Contas.criarContaConfirmada("PA")
        val terceiro = Contas.criarContaConfirmada("T3")
        val viagem = Viagens.criar(condutor)
        val recolha = "Maia ${viagem.sufixo}"
        val saida = "Famalicão ${viagem.sufixo}"
        Viagens.passageiroAceite(condutor, aceite, viagem, recolha, saida)

        compose.iniciarSessao(condutor)
        verificarMapa(condutor, viagem, pontosEsperados = 4)
        assertTrue(compose.haTexto(recolha))
        assertTrue(compose.haTexto(saida))

        compose.trocarDeConta(aceite)
        verificarMapa(aceite, viagem, pontosEsperados = 4)
        assertTrue(compose.haTexto(recolha))

        compose.trocarDeConta(terceiro)
        verificarMapa(terceiro, viagem, pontosEsperados = 2)
        assertFalse("O terceiro vê a recolha do aceite.", compose.haTextoQueContem(recolha))
        assertFalse("O terceiro vê a saída do aceite.", compose.haTextoQueContem(saida))
    }

    /**
     * TSM-073 — A mesma linha do mapa para todos (SP-01; RF-F008-07, 09; RF-F003-08; P-13). O
     * condutor e um terceiro recebem e desenham a mesma linha, que não é uma reta; o condutor vê
     * a recolha de B e o terceiro só a origem e o destino. Defeito conhecido (RC23-D1): a linha do
     * terceiro passa pela recolha de B; o caso confirma que a linha é a mesma, não que a esconde.
     */
    @Test fun tsm073AMesmaLinhaDoMapaParaTodos() {
        val condutor = Contas.criarContaConfirmada("CD")
        val b = Contas.criarContaConfirmada("PB")
        val terceiro = Contas.criarContaConfirmada("T3")
        val viagem = Viagens.criar(condutor)
        val recolha = "Maia ${viagem.sufixo}"
        Viagens.passageiroAceite(condutor, b, viagem, recolha)

        compose.iniciarSessao(condutor)
        val linhaDoCondutor = verificarMapa(condutor, viagem, pontosEsperados = 3)
        assertTrue(compose.haTexto(recolha))

        compose.trocarDeConta(terceiro)
        val linhaDoTerceiro = verificarMapa(terceiro, viagem, pontosEsperados = 2)
        assertFalse(compose.haTextoQueContem(recolha))

        assertTrue("A linha é uma reta.", linhaDoCondutor.size > 2)
        assertMesmaLinha(linhaDoCondutor, linhaDoTerceiro)
    }

    /**
     * TSM-028 — Estimativa de custo indicativa (RF-F008-08, 10, 11). O detalhe mostra o custo por
     * participante e o total que a API calculou, com vírgula decimal e a nota de valor indicativo,
     * sem ação de pagamento; com outro passageiro aceite, o valor muda para o novo da API.
     */
    @Test fun tsm028EstimativaDeCustoIndicativa() {
        val condutor = Contas.criarContaConfirmada("CD")
        val aceite = Contas.criarContaConfirmada("PA")
        val viagem = Viagens.criar(condutor)
        Viagens.passageiroAceite(condutor, aceite, viagem)
        compose.iniciarSessao(aceite)

        compose.abrirDetalhePelaPesquisa(viagem)
        val antes = textoDoCusto(Viagens.consultar(aceite, viagem.id))
        compose.esperarTexto(antes)
        val pagamento = hasClickAction() and
            (hasText("pag", substring = true, ignoreCase = true))
        assertEquals("Há uma ação de pagamento.", 0, compose.contar(pagamento))

        // A ocupação muda (outro passageiro aceite, com recolha própria) e o detalhe é relido.
        Viagens.passageiroAceite(
            condutor,
            Contas.criarContaConfirmada("PB"),
            viagem,
            "Ermesinde ${viagem.sufixo}"
        )
        val depois = textoDoCusto(Viagens.consultar(aceite, viagem.id))
        assertNotEquals(antes, depois)
        compose.tocar("Atualizar detalhe")
        compose.esperarTexto(depois)
        assertFalse(compose.haTexto(antes))
    }

    /**
     * TSM-029 — Mapas indisponíveis e rota por recalcular (RF-F008-12; RF-F002-17). Com os mapas
     * em falha (AUX-13), criar a viagem mostra o erro sem criar nada e sem perder os dados, e o
     * ecrã continua utilizável; com a rota por recalcular, o detalhe diz que a rota e o custo
     * estão indisponíveis, sem valores inventados, e mostra o resto.
     */
    @Test fun tsm029MapasIndisponiveisERotaPorRecalcular() {
        val condutor = Contas.criarContaConfirmada("CD")
        val aceite = Contas.criarContaConfirmada("PA")
        val s = Viagens.sufixoUnico()
        val partida = Viagens.daquiADias(2)
        val (data, hora) = camposDe(partida)
        compose.iniciarSessao(condutor)

        // 1. Criar com os mapas em falha: erro, nada gravado, dados mantidos; depois cria.
        compose.tocar("As minhas viagens")
        compose.tocarNaEtiqueta("viagens-criar")
        compose.escrever("viagem-origem", "Amarante $s")
        compose.escrever("viagem-destino", "Penafiel $s")
        compose.escrever("viagem-data", data)
        compose.escrever("viagem-hora", hora)
        AnfitriaoDeTeste.falharMapas(condutor.id, true)
        try {
            compose.tocarNaEtiqueta("viagem-guardar")
            compose.esperarTextoQueContem("Serviço de mapas indisponível")
            assertEquals("Amarante $s", compose.textoDoCampo("viagem-origem"))
            assertEquals(0, Viagens.minhas(condutor).length())
        } finally {
            AnfitriaoDeTeste.falharMapas(condutor.id, false)
        }
        compose.tocarNaEtiqueta("viagem-guardar")
        compose.esperarTexto("Amarante $s → Penafiel $s")

        // 2. Rota por recalcular: o aceite cancela com os mapas em falha.
        val viagem = Viagens.criar(condutor)
        val participacao = Viagens.passageiroAceite(
            condutor,
            aceite,
            viagem,
            "Maia ${viagem.sufixo}",
            "Famalicão ${viagem.sufixo}"
        )
        AnfitriaoDeTeste.falharMapas(aceite.id, true)
        AnfitriaoDeTeste.falharMapas(condutor.id, true)
        try {
            Viagens.decidir(aceite, participacao, "cancelar")
            compose.abrirDetalhePelaPesquisa(viagem)
            compose.esperarTextoQueContem("A rota está indisponível:")
            val custo = compose.onNode(hasText("Custo indicativo:", substring = true))
                .fetchSemanticsNode().config[SemanticsProperties.Text]
                .joinToString()
            assertTrue("Custo inventado: $custo", custo.contains("indispon", ignoreCase = true))
            assertFalse(custo.contains("€"))
            assertTrue(compose.haTexto("Perfil de ${condutor.nome}"))
            assertTrue(compose.haTextoQueContem("3 lugares disponíveis"))
        } finally {
            AnfitriaoDeTeste.falharMapas(aceite.id, false)
            AnfitriaoDeTeste.falharMapas(condutor.id, false)
        }
    }

    /**
     * Abre o detalhe da viagem pela pesquisa e verifica o mapa: a linha desenhada é a `geometria`
     * que a API devolve a `conta`, a legenda é a do traçado rodoviário, há um marcador por ponto e
     * os pontos são os esperados. Devolve a linha desenhada.
     */
    private fun verificarMapa(
        conta: Conta,
        viagem: ViagemDeTeste,
        pontosEsperados: Int
    ): List<Pair<Double, Double>> {
        compose.abrirDetalhePelaPesquisa(viagem)
        val rota = Viagens.rota(conta, viagem.id)
        assertFalse(rota.getBoolean("geometriaAproximada"))
        assertEquals(pontosEsperados, rota.getJSONArray("pontosOrdenados").length())

        val mapa = compose.mapaDesenhado()
        val desenhada = mapa.linhas.single()
        assertMesmaLinha(geometriaDaApi(rota.getJSONArray("geometria")), desenhada)
        assertEquals(pontosEsperados, mapa.marcadores)
        compose.esperarTextoQueContem("Traçado rodoviário da rota.")
        return desenhada
    }

    /**
     * Texto do custo como o detalhe o deve mostrar, a partir dos valores da API: euros com duas
     * casas e vírgula decimal e a nota de valor indicativo (RF-F008-11).
     */
    private fun textoDoCusto(detalhe: JSONObject): String {
        val custo = detalhe.getJSONObject("estimativaCusto")
        val porParticipante = euros(custo.getDouble("custoPorParticipante"))
        val total = euros(custo.getDouble("custoTotalEstimado"))
        return "Custo indicativo: $porParticipante por participante (total $total). " +
            "Valor indicativo para dividir despesas: não é um preço nem um pagamento."
    }

    /** Valor em euros como se escreve em Portugal: «0,10 €». */
    private fun euros(valor: Double): String =
        String.format(Locale.forLanguageTag("pt-PT"), "%.2f", valor) + " €"
}
