package pt.ipca.g15.campuscarpool.sistema

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import pt.ipca.g15.campuscarpool.MainActivity

/**
 * Testes de sistema de F002 (criação das próprias viagens) no emulador, contra a API real do
 * anfitrião de teste: TSM-013 a TSM-018. A gestão de uma viagem existente está em
 * [F002GerirViagemTest]. Os mapas do anfitrião são falsos: a rota direta tem 1 km e 2 h.
 */
@RunWith(AndroidJUnit4::class)
class F002ViagensTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    /**
     * TSM-013 — Lista de viagens própria vazia (RF-F002-15). Sem viagens, a lista diz-o e oferece
     * «Criar viagem»; a viagem de outro condutor não aparece.
     */
    @Test fun tsm013ListaDeViagensPropriaVazia() {
        val condutor = Contas.criarContaConfirmada("CD")
        val outra = Viagens.criar(Contas.criarContaConfirmada("T3"))
        compose.iniciarSessao(condutor)

        compose.tocar("As minhas viagens")

        compose.esperarTexto("Ainda não tens viagens ativas.")
        assertTrue(compose.haTexto("Criar viagem"))
        assertFalse(compose.haTextoQueContem(outra.origem))
        assertEquals(0, Viagens.minhas(condutor).length())
    }

    /**
     * TSM-014 — Criar viagem válida (RF-F002-01, 02, 04; RF-F008-01, 02). Cria uma só viagem
     * ativa; a lista e a gestão mostram os mesmos locais, hora de Portugal, lugares e rota que a
     * API guardou.
     */
    @Test fun tsm014CriarViagemValida() {
        val condutor = Contas.criarContaConfirmada("CD")
        val sufixo = Viagens.sufixoUnico()
        val origem = "Felgueiras $sufixo"
        val destino = "Porto $sufixo"
        val partida = Viagens.daquiADias(2)
        compose.iniciarSessao(condutor)
        abrirCriarViagem()

        preencherViagem(origem, destino, partida, "3")
        compose.tocarNaEtiqueta("viagem-guardar")

        compose.esperarTexto("Viagem criada. Rota: 1,0 km · cerca de 2 h 0 min.")
        compose.esperarTexto("$origem → $destino")
        compose.esperarTexto(dataApresentada(partida))
        compose.esperarTexto("Lugares disponíveis: 3 de 3")
        val minhas = Viagens.minhas(condutor)
        assertEquals(1, minhas.length())
        val criada = Viagens.consultar(condutor, minhas.getJSONObject(0).getString("id"))
        assertEquals(origem, criada.getString("origem"))
        assertEquals(destino, criada.getString("destino"))
        assertEquals(partida, Instant.parse(criada.getString("partidaEm")))
        assertEquals(3, criada.getInt("lugaresOferecidos"))
        assertEquals(3, criada.getInt("lugaresDisponiveis"))
        assertEquals("Ativa", criada.getString("estado"))
        assertEquals(1.0, criada.getDouble("distanciaKm"), 0.0001)
        assertEquals(120, criada.getInt("duracaoMinutos"))

        // Os detalhes na gestão coincidem com a API.
        compose.tocarPelaDescricao("Gerir viagem de $origem para $destino")
        compose.esperarTexto("Estado: Ativa")
        compose.esperarTexto("Partida: ${dataApresentada(partida)}")
        compose.esperarTexto("Rota: 1,0 km · cerca de 2 h 0 min")
    }

    /**
     * TSM-015 — Impedir criação com campos vazios ou locais iguais (RF-F002-01, 04). Cada
     * variante mostra o erro do campo, mantém os campos válidos e não cria nenhuma viagem.
     */
    @Test fun tsm015ImpedirCriacaoComCamposVaziosOuLocaisIguais() {
        val condutor = Contas.criarContaConfirmada("CD")
        val sufixo = Viagens.sufixoUnico()
        val partida = Viagens.daquiADias(2)
        val longo = "L".repeat(201)
        compose.iniciarSessao(condutor)
        abrirCriarViagem()

        // Cada variante: (origem, destino) e os erros esperados.
        val variantes = listOf(
            ("" to "Porto $sufixo") to listOf("Indica a origem."),
            ("Braga $sufixo" to "") to listOf("Indica o destino."),
            ("Porto $sufixo" to "porto $sufixo") to
                listOf("A origem e o destino não podem ser o mesmo local."),
            (longo to longo) to listOf(
                "A origem tem no máximo 200 caracteres.",
                "O destino tem no máximo 200 caracteres."
            )
        )
        for ((locais, erros) in variantes) {
            preencherViagem(locais.first, locais.second, partida, "2")
            compose.tocarNaEtiqueta("viagem-guardar")
            for (erro in erros) compose.esperarTexto(erro)
            // Os campos válidos continuam preenchidos.
            assertEquals(camposDe(partida).first, compose.textoDoCampo("viagem-data"))
            assertEquals("2", compose.textoDoCampo("viagem-lugares"))
            assertEquals(0, Viagens.minhas(condutor).length())
        }
    }

    /**
     * TSM-016 — Recusar data passada e formato temporal inválido (RF-F002-02; RNF-FIA-04, 05).
     * Ontem, agora e datas ou horas mal escritas são recusadas no ecrã; a partida futura chega à
     * API como o mesmo instante, em UTC (a API só aceita UTC com `Z`).
     */
    @Test fun tsm016RecusarDataPassadaEFormatoInvalido() {
        val condutor = Contas.criarContaConfirmada("CD")
        val sufixo = Viagens.sufixoUnico()
        val origem = "Lousada $sufixo"
        val destino = "Paredes $sufixo"
        val noPassado = "A data e a hora têm de ser posteriores ao momento atual."
        compose.iniciarSessao(condutor)
        abrirCriarViagem()

        // 1. Ontem e o instante atual (minuto de agora, na hora de Portugal).
        preencherViagem(origem, destino, Instant.now().minus(1, ChronoUnit.DAYS), "2")
        compose.tocarNaEtiqueta("viagem-guardar")
        compose.esperarTexto(noPassado)
        preencherViagem(origem, destino, Instant.now().truncatedTo(ChronoUnit.MINUTES), "2")
        compose.tocarNaEtiqueta("viagem-guardar")
        compose.esperarTexto(noPassado)

        // 2. Data e hora que não existem.
        compose.escrever("viagem-data", "31/02/2027")
        compose.escrever("viagem-hora", "25:00")
        compose.tocarNaEtiqueta("viagem-guardar")
        compose.esperarTexto("Indica a data no formato dia/mês/ano.")
        compose.esperarTexto("Indica a hora no formato hh:mm.")
        assertEquals(0, Viagens.minhas(condutor).length())

        // 3. Partida futura: a API recebe o mesmo instante.
        val partida = Viagens.daquiADias(3)
        preencherViagem(origem, destino, partida, "2")
        compose.tocarNaEtiqueta("viagem-guardar")
        compose.esperarTextoQueContem("Viagem criada.")
        val minhas = Viagens.minhas(condutor)
        assertEquals(1, minhas.length())
        val criada = Viagens.consultar(condutor, minhas.getJSONObject(0).getString("id"))
        val recebida = criada.getString("partidaEm")
        assertTrue("A API devolveu $recebida sem Z.", recebida.endsWith("Z"))
        assertEquals(partida, Instant.parse(recebida))
    }

    /**
     * TSM-017 — Validar limites de lugares (RF-F002-03, P-11). 0 e 9 são recusados; 1 e 8
     * criam uma viagem cada, sem duplicados.
     */
    @Test fun tsm017ValidarLimitesDeLugares() {
        val condutor = Contas.criarContaConfirmada("CD")
        val partida = Viagens.daquiADias(2)
        compose.iniciarSessao(condutor)
        abrirCriarViagem()

        val sufixo = Viagens.sufixoUnico()
        preencherViagem("Porto $sufixo", "Braga $sufixo", partida, "0")
        compose.tocarNaEtiqueta("viagem-guardar")
        compose.esperarTexto("Indica pelo menos 1 lugar.")
        compose.escrever("viagem-lugares", "9")
        compose.tocarNaEtiqueta("viagem-guardar")
        compose.esperarTexto("O máximo é 8 lugares.")
        assertEquals(0, Viagens.minhas(condutor).length())

        compose.escrever("viagem-lugares", "1")
        compose.tocarNaEtiqueta("viagem-guardar")
        compose.esperarTexto("Lugares disponíveis: 1 de 1")

        abrirCriarViagem()
        val outro = Viagens.sufixoUnico()
        preencherViagem("Porto $outro", "Braga $outro", partida, "8")
        compose.tocarNaEtiqueta("viagem-guardar")
        compose.esperarTexto("Lugares disponíveis: 8 de 8")

        val minhas = Viagens.minhas(condutor)
        assertEquals(2, minhas.length())
        val lugares = List(minhas.length()) {
            Viagens.consultar(condutor, minhas.getJSONObject(it).getString("id"))
                .getInt("lugaresOferecidos")
        }
        assertEquals(listOf(1, 8), lugares.sorted())
    }

    /**
     * TSM-018 — Apresentar estado e lugares disponíveis (RF-F002-15; RF-F003-06). A lista tem só
     * a viagem ativa, com os lugares a refletir a participação aceite; a indisponibilizada e a
     * concluída aparecem no histórico, com o estado.
     */
    @Test fun tsm018ApresentarEstadoELugaresDisponiveis() {
        val condutor = Contas.criarContaConfirmada("CD")
        val passageiro = Contas.criarContaConfirmada("PA")
        val ativa = Viagens.criar(condutor, lugares = 3)
        Viagens.passageiroAceite(condutor, passageiro, ativa)
        val indisponivel = Viagens.criar(condutor)
        Viagens.indisponibilizar(condutor, indisponivel)
        val concluida = Viagens.criar(condutor)
        Viagens.concluir(condutor, concluida)
        compose.iniciarSessao(condutor)

        compose.tocar("As minhas viagens")
        compose.esperarTexto("${ativa.origem} → ${ativa.destino}")
        compose.esperarTexto("Lugares disponíveis: 2 de 3")
        assertFalse(compose.haTextoQueContem(indisponivel.origem))
        assertFalse(compose.haTextoQueContem(concluida.origem))
        compose.tocarPelaDescricao("Gerir viagem de ${ativa.origem} para ${ativa.destino}")
        compose.esperarTexto("Estado: Ativa")
        compose.esperarTexto("Lugares disponíveis: 2 de 3")
        assertEquals(2, Viagens.consultar(condutor, ativa.id).getInt("lugaresDisponiveis"))

        // As viagens que já não estão ativas ficam no histórico, com o estado.
        compose.tocar("Pesquisar e participar")
        compose.tocar("Histórico")
        compose.esperarTexto("${indisponivel.origem} → ${indisponivel.destino}")
        compose.esperarTexto("${concluida.origem} → ${concluida.destino}")
        compose.esperarTextoQueContem("· Indisponibilizada")
        compose.esperarTextoQueContem("· Concluída")
    }

    /** No ecrã inicial com sessão, abre «As minhas viagens» (se preciso) e «Criar viagem». */
    private fun abrirCriarViagem() {
        if (!compose.haTexto("Criar viagem")) compose.tocar("As minhas viagens")
        compose.esperarTexto("Criar viagem")
        compose.tocarNaEtiqueta("viagens-criar")
        compose.esperarTexto("Lugares oferecidos")
    }

    /** Preenche o formulário da viagem com a partida na hora de Portugal. */
    private fun preencherViagem(
        origem: String,
        destino: String,
        partida: Instant,
        lugares: String
    ) {
        val (data, hora) = camposDe(partida)
        compose.escrever("viagem-origem", origem)
        compose.escrever("viagem-destino", destino)
        compose.escrever("viagem-data", data)
        compose.escrever("viagem-hora", hora)
        compose.escrever("viagem-lugares", lugares)
    }
}

/** Fuso em que a app mostra e lê as horas (RNF-FIA-04). */
val PORTUGAL: ZoneId = ZoneId.of("Europe/Lisbon")

/** A data («dd/MM/aaaa») e a hora («HH:mm») de um instante, na hora de Portugal. */
fun camposDe(instante: Instant): Pair<String, String> {
    val local = instante.atZone(PORTUGAL)
    return DateTimeFormatter.ofPattern("dd/MM/yyyy").format(local) to
        DateTimeFormatter.ofPattern("HH:mm").format(local)
}

/** O instante como a app o apresenta: «dd/MM/aaaa às HH:mm», na hora de Portugal. */
fun dataApresentada(instante: Instant): String {
    val (data, hora) = camposDe(instante)
    return "$data às $hora"
}

/** Lê um campo de texto opcional de um objeto da API (null se faltar ou for `null`). */
fun JSONObject.textoOuNulo(campo: String): String? = if (isNull(campo)) null else getString(campo)
