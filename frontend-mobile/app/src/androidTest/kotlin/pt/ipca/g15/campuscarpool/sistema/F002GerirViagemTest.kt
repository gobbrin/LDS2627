package pt.ipca.g15.campuscarpool.sistema

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale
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
 * Testes de sistema de F002 (gestão de uma viagem existente) no emulador, contra a API real do
 * anfitrião de teste: TSM-019 a TSM-022, TSM-069, TSM-070 e TSM-076. As viagens e as
 * participações preparam-se pela API (AUX-07 a AUX-11); as ações do condutor fazem-se no ecrã.
 */
@RunWith(AndroidJUnit4::class)
class F002GerirViagemTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    /**
     * TSM-019 — Alterar viagem e recalcular rota (RF-F002-07, 08, 16, 17). Nova hora, 4 lugares e
     * locais novos ficam gravados; os lugares disponíveis e a rota (pontos, distância e duração)
     * correspondem aos dados novos.
     */
    @Test fun tsm019AlterarViagemERecalcularRota() {
        val condutor = Contas.criarContaConfirmada("CD")
        val viagem = Viagens.criar(condutor, lugares = 3)
        val novaOrigem = "Guimarães ${viagem.sufixo}"
        val novoDestino = "Viana ${viagem.sufixo}"
        val novaPartida = Viagens.daquiADias(3)
        compose.iniciarSessao(condutor)
        abrirGestao(viagem)

        preencherAlteracao(novaOrigem, novoDestino, novaPartida, "4")
        compose.tocarNaEtiqueta("viagem-guardar")

        compose.esperarTexto("Viagem atualizada.")
        compose.esperarTexto("$novaOrigem → $novoDestino")
        compose.esperarTexto("Partida: ${dataApresentada(novaPartida)}")
        compose.esperarTexto("Lugares disponíveis: 4 de 4")
        // A distância e a duração mostradas são as que a API recalculou para os locais novos.
        val recalculada = Viagens.consultar(condutor, viagem.id)
        val km = recalculada.getDouble("distanciaKm")
        val minutos = recalculada.getInt("duracaoMinutos")
        compose.esperarTexto("Rota: ${umaCasa(km)} km · cerca de ${duracao(minutos)}")
        // A rota guardada mostrada é a nova: a lista dos pontos tem os locais novos.
        compose.esperarTexto(novaOrigem)
        compose.esperarTexto(novoDestino)
        assertFalse(compose.haTextoQueContem(viagem.origem))

        val gravada = Viagens.consultar(condutor, viagem.id)
        assertEquals(novaOrigem, gravada.getString("origem"))
        assertEquals(novoDestino, gravada.getString("destino"))
        assertEquals(novaPartida, Instant.parse(gravada.getString("partidaEm")))
        assertEquals(4, gravada.getInt("lugaresOferecidos"))
        assertEquals(4, gravada.getInt("lugaresDisponiveis"))
        assertEquals("Ativa", gravada.getString("estado"))
        val pontos = Viagens.rota(condutor, viagem.id).getJSONArray("pontosOrdenados")
        assertEquals(novaOrigem, pontos.getJSONObject(0).getString("local"))
        assertEquals(novoDestino, pontos.getJSONObject(pontos.length() - 1).getString("local"))
    }

    /**
     * TSM-020 — Impedir redução abaixo de lugares ocupados (RF-F002-08). Com dois passageiros
     * aceites, 1 lugar é recusado no ecrã e também pela API (409); a viagem e as participações
     * ficam como estavam.
     */
    @Test fun tsm020ImpedirReducaoAbaixoDosLugaresOcupados() {
        val condutor = Contas.criarContaConfirmada("CD")
        val viagem = Viagens.criar(condutor, lugares = 3)
        Viagens.passageiroAceite(condutor, Contas.criarContaConfirmada("PA"), viagem)
        Viagens.passageiroAceite(condutor, Contas.criarContaConfirmada("PB"), viagem)
        compose.iniciarSessao(condutor)
        abrirGestao(viagem)

        compose.escrever("viagem-lugares", "1")
        compose.tocarNaEtiqueta("viagem-guardar")

        compose.esperarTexto("Já tens 2 lugares ocupados nesta viagem. Não podes oferecer menos.")
        // A regra também é do servidor: a mesma alteração feita pela API é recusada.
        val alteracao = JSONObject()
            .put("origem", viagem.origem)
            .put("destino", viagem.destino)
            .put("partidaEm", viagem.partidaEm)
            .put("lugares", 1)
        val recusa = AnfitriaoDeTeste.pedirApi(
            "PUT",
            "/viagens/${viagem.id}",
            409,
            alteracao,
            condutor.token
        )
        assertTrue("O 409 não traz { erro }.", JSONObject(recusa).has("erro"))
        val gravada = Viagens.consultar(condutor, viagem.id)
        assertEquals(3, gravada.getInt("lugaresOferecidos"))
        assertEquals(1, gravada.getInt("lugaresDisponiveis"))
        val passageiros = AnfitriaoDeTeste.pedirApi(
            "GET",
            "/viagens/${viagem.id}/passageiros",
            200,
            token = condutor.token
        )
        assertEquals(2, org.json.JSONArray(passageiros).length())
    }

    /**
     * TSM-021 — Bloquear alteração por terceiro ou de viagem não editável (RF-F002-07, 11). O
     * detalhe da viagem de outro condutor e o da viagem concluída do próprio não oferecem ações de
     * gestão; a API recusa as duas alterações (403 e 409) e nada muda.
     */
    @Test fun tsm021BloquearAlteracaoPorTerceiroOuViagemNaoEditavel() {
        val a = Contas.criarContaConfirmada("CD")
        val b = Contas.criarContaConfirmada("T3")
        val deB = Viagens.criar(b)
        val concluidaDeA = Viagens.criar(a)
        Viagens.concluir(a, concluidaDeA)
        val antesB = Viagens.consultar(b, deB.id).toString()
        val antesA = Viagens.consultar(a, concluidaDeA.id).toString()
        compose.iniciarSessao(a)

        // 1. Viagem de B, aberta pela pesquisa: sem ações de gestão.
        compose.tocar("Pesquisar e participar")
        compose.escrever("comunidade-Origem", deB.origem)
        compose.tocar("Pesquisar")
        compose.esperarTexto("1 viagem encontrada")
        compose.tocar("Consultar detalhe")
        compose.esperarTexto("Detalhe da viagem")
        compose.esperarTexto("Contactar condutor")
        assertSemAcoesDeGestao()

        // 2. Viagem concluída de A: não está entre as viagens ativas; o detalhe (pelo histórico)
        //    também não tem ações de gestão.
        compose.tocar("Voltar")
        compose.tocar("Histórico")
        compose.esperarTexto("${concluidaDeA.origem} → ${concluidaDeA.destino}")
        compose.tocar("Abrir viagem")
        compose.esperarTexto("Detalhe da viagem")
        compose.esperarTextoQueContem("Concluída")
        assertSemAcoesDeGestao()
        assertTrue(Viagens.minhas(a).length() == 0)

        // O servidor recusa as duas alterações e nenhuma viagem muda.
        val alteracao = JSONObject()
            .put("origem", "Outra ${deB.sufixo}")
            .put("destino", deB.destino)
            .put("partidaEm", Viagens.daquiADias(4).toString())
            .put("lugares", 2)
        AnfitriaoDeTeste.pedirApi("PUT", "/viagens/${deB.id}", 403, alteracao, a.token)
        AnfitriaoDeTeste.pedirApi("PUT", "/viagens/${concluidaDeA.id}", 409, alteracao, a.token)
        assertEquals(antesB, Viagens.consultar(b, deB.id).toString())
        assertEquals(antesA, Viagens.consultar(a, concluidaDeA.id).toString())
    }

    /**
     * TSM-022 — Indisponibilizar sem eliminar permanentemente (RF-F002-09, 10). «Não» não muda
     * nada; «Sim, indisponibilizar» muda o estado, tira a viagem das ativas e mantém-na no
     * histórico; não há eliminação definitiva.
     */
    @Test fun tsm022IndisponibilizarSemEliminar() {
        val condutor = Contas.criarContaConfirmada("CD")
        val viagem = Viagens.criar(condutor)
        Viagens.passageiroAceite(condutor, Contas.criarContaConfirmada("PA"), viagem)
        Viagens.pedir(Contas.criarContaConfirmada("PB"), viagem)
        compose.iniciarSessao(condutor)
        abrirGestao(viagem)
        assertFalse(compose.haTextoQueContem("Eliminar"))

        // 1. «Não» na confirmação.
        compose.tocarNaEtiqueta("viagem-indisponibilizar")
        compose.esperarTextoQueContem(
            "Os pedidos pendentes e as participações aceites serão cancelados."
        )
        compose.tocar("Não")
        compose.esperarTexto("A viagem deixa de estar disponível, mas o registo é preservado.")
        assertEquals("Ativa", Viagens.consultar(condutor, viagem.id).getString("estado"))

        // 2. Confirmar.
        compose.tocarNaEtiqueta("viagem-indisponibilizar")
        compose.tocarNaEtiqueta("viagem-confirmar-indisponibilizar")
        compose.esperarTexto("Viagem indisponibilizada.")
        compose.esperarTexto("Estado: Indisponibilizada")
        compose.esperarTexto("Esta viagem já não pode ser alterada.")
        assertFalse(compose.haTextoQueContem("Eliminar"))

        // A viagem continua a existir, fora das ativas e no histórico.
        assertEquals(
            "Indisponibilizada",
            Viagens.consultar(condutor, viagem.id).getString("estado")
        )
        assertEquals(0, Viagens.minhas(condutor).length())
        val historico = Viagens.historico(condutor).getJSONArray("viagensComoCondutor")
        val noHistorico = List(historico.length()) { historico.getJSONObject(it) }
            .single { it.getString("id") == viagem.id }
        assertEquals("Indisponibilizada", noHistorico.getString("estado"))
        compose.tocar("Voltar às minhas viagens")
        compose.esperarTexto("Ainda não tens viagens ativas.")
    }

    /**
     * TSM-076 — Concluir viagem depois da partida (UC-F002-05 A1; RF-F002-12; RF-F004-19). A
     * viagem futura não oferece «Concluir viagem»; na já partida, «Não» não muda nada e «Sim,
     * concluir» conclui-a e cancela o pedido pendente de B.
     */
    @Test fun tsm076ConcluirViagemDepoisDaPartida() {
        val condutor = Contas.criarContaConfirmada("CD")
        val b = Contas.criarContaConfirmada("PB")
        val futura = Viagens.criar(condutor)
        val partida = Viagens.criar(condutor)
        Viagens.pedir(b, partida)
        AnfitriaoDeTeste.recuarPartida(partida.id)
        compose.iniciarSessao(condutor)

        // 1. Viagem futura: sem «Concluir viagem».
        abrirGestao(futura)
        assertFalse(compose.haTexto("Concluir viagem"))
        compose.tocar("Voltar às minhas viagens")

        // 2. Viagem já partida: «Não» e depois «Sim, concluir».
        abrirGestao(partida)
        compose.tocarNaEtiqueta("viagem-concluir")
        compose.esperarTexto(
            "A viagem passa a concluída, os pedidos pendentes são cancelados e os " +
                "participantes podem avaliar-se. Confirmas?"
        )
        compose.tocar("Não")
        compose.esperarTexto("Concluir viagem")
        assertEquals("Ativa", Viagens.consultar(condutor, partida.id).getString("estado"))
        compose.tocarNaEtiqueta("viagem-concluir")
        compose.tocarNaEtiqueta("viagem-confirmar-concluir")

        compose.esperarTexto("Viagem concluída.")
        compose.esperarTexto("Estado: Concluída")
        compose.esperarTexto("Esta viagem já não pode ser alterada.")
        assertEquals("Concluida", Viagens.consultar(condutor, partida.id).getString("estado"))
        val pedidosDeB = Viagens.historico(b).getJSONArray("pedidosEfetuados")
        val pedido = List(pedidosDeB.length()) { pedidosDeB.getJSONObject(it) }
            .single { it.getString("viagemId") == partida.id }
        assertEquals("Cancelada", pedido.getString("estado"))
    }

    /**
     * TSM-069 — Simular a alteração da viagem antes de guardar (RF-F002-07, 16; RF-F008-05, 10).
     * «Ver nova rota» mostra os valores novos com a recolha de B sem gravar nada (B não é
     * notificado); depois de guardar, a rota gravada tem os valores simulados.
     */
    @Test fun tsm069SimularAlteracaoAntesDeGuardar() {
        val condutor = Contas.criarContaConfirmada("CD")
        val b = Contas.criarContaConfirmada("PB")
        val viagem = Viagens.criar(condutor)
        val recolha = "Maia ${viagem.sufixo}"
        Viagens.passageiroAceite(condutor, b, viagem, recolha)
        val novoDestino = "Viana ${viagem.sufixo}"
        val notificacoesDeB = notificacoes(b)
        // O que a API simula para o destino novo (o mesmo pedido que o ecrã faz).
        val locais = JSONObject().put("origem", viagem.origem).put("destino", novoDestino)
        val simulada = JSONObject(
            AnfitriaoDeTeste.pedirApi(
                "POST",
                "/viagens/${viagem.id}/simular-alteracao",
                200,
                locais,
                condutor.token
            )
        )
        val km = simulada.getDouble("distanciaTotalKm")
        val minutos = simulada.getInt("duracaoTotalMinutos")
        compose.iniciarSessao(condutor)
        abrirGestao(viagem)

        // 1. Simular: valores novos e o mapa com a recolha de B.
        compose.escrever("viagem-destino", novoDestino)
        compose.tocarNaEtiqueta("viagem-simular")
        compose.esperarTexto("Nova rota (pré-visualização, ainda não gravada)")
        compose.esperarTextoQueContem("${umaCasa(km)} km · ${duracao(minutos)}")
        // A recolha de B aparece duas vezes: na rota guardada e na pré-visualização; o destino
        // novo também duas: no campo e na lista dos pontos da pré-visualização.
        assertEquals(2, compose.contar(hasText(recolha)))
        assertEquals(2, compose.contar(hasText(novoDestino)))

        // 2. Sair sem guardar: nada mudou e B não foi notificado.
        compose.tocar("Voltar às minhas viagens")
        compose.esperarTexto("${viagem.origem} → ${viagem.destino}")
        assertEquals(viagem.destino, Viagens.consultar(condutor, viagem.id).getString("destino"))
        assertEquals(notificacoesDeB, notificacoes(b))

        // 3. Guardar o mesmo destino: a rota gravada tem os valores simulados.
        abrirGestao(viagem)
        compose.escrever("viagem-destino", novoDestino)
        compose.tocarNaEtiqueta("viagem-guardar")
        compose.esperarTexto("Viagem atualizada.")
        compose.esperarTexto("${viagem.origem} → $novoDestino")
        val rota = Viagens.rota(condutor, viagem.id)
        assertEquals(km, rota.getDouble("distanciaTotalKm"), 0.0001)
        assertEquals(minutos, rota.getInt("duracaoTotalMinutos"))
    }

    /**
     * TSM-070 — Alterar só a hora e os lugares sem o serviço de mapas (RF-F002-07, 17). Com os
     * mapas em falha para o condutor (AUX-13) depois de abrir a edição, a alteração é aceite e a
     * distância e a duração ficam iguais.
     */
    @Test fun tsm070AlterarSoHoraELugaresSemMapas() {
        val condutor = Contas.criarContaConfirmada("CD")
        val viagem = Viagens.criar(condutor, lugares = 3)
        val novaPartida = Instant.parse(viagem.partidaEm).plus(1, ChronoUnit.HOURS)
        val antes = Viagens.consultar(condutor, viagem.id)
        compose.iniciarSessao(condutor)
        abrirGestao(viagem)

        AnfitriaoDeTeste.falharMapas(condutor.id, true)
        try {
            val (data, hora) = camposDe(novaPartida)
            compose.escrever("viagem-data", data)
            compose.escrever("viagem-hora", hora)
            compose.escrever("viagem-lugares", "4")
            compose.tocarNaEtiqueta("viagem-guardar")

            compose.esperarTexto("Viagem atualizada.")
            compose.esperarTexto("Partida: ${dataApresentada(novaPartida)}")
            compose.esperarTexto("Lugares disponíveis: 4 de 4")
            // A mesma distância e duração de antes da alteração.
            val km = umaCasa(antes.getDouble("distanciaKm"))
            compose.esperarTexto(
                "Rota: $km km · cerca de ${duracao(antes.getInt("duracaoMinutos"))}"
            )
            assertFalse(compose.haTextoQueContem("Serviço de mapas"))
        } finally {
            AnfitriaoDeTeste.falharMapas(condutor.id, false)
        }
        val depois = Viagens.consultar(condutor, viagem.id)
        assertEquals(novaPartida, Instant.parse(depois.getString("partidaEm")))
        assertEquals(4, depois.getInt("lugaresOferecidos"))
        assertEquals(antes.getDouble("distanciaKm"), depois.getDouble("distanciaKm"), 0.0001)
        assertEquals(antes.getInt("duracaoMinutos"), depois.getInt("duracaoMinutos"))
    }

    /** Abre «As minhas viagens» (se preciso) e a gestão desta viagem; espera pela rota. */
    private fun abrirGestao(viagem: ViagemDeTeste) {
        if (!compose.haEtiqueta("viagens-criar")) compose.tocar("As minhas viagens")
        compose.tocarPelaDescricao("Gerir viagem de ${viagem.origem} para ${viagem.destino}")
        compose.esperarTexto("Estado: Ativa")
        compose.esperarQueDesapareca("A carregar a rota…")
    }

    /** Preenche os campos da alteração com a partida na hora de Portugal. */
    private fun preencherAlteracao(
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

    /** Sem botões nem campos de gestão no ecrã (alterar, indisponibilizar, concluir). */
    private fun assertSemAcoesDeGestao() {
        for (acao in listOf(
            "Guardar alterações",
            "Indisponibilizar",
            "Concluir viagem",
            "Gerir viagem"
        )) {
            assertFalse("O ecrã oferece «$acao».", compose.haTexto(acao))
        }
    }

    /** Número de notificações de `conta` na API (primeira página, até 50). */
    private fun notificacoes(conta: Conta): Int {
        val pagina = AnfitriaoDeTeste.pedirApi(
            "GET",
            "/notificacoes?pagina=1&tamanhoPagina=50",
            200,
            token = conta.token
        )
        return JSONObject(pagina).getJSONArray("itens").length()
    }

    /** Distância com uma casa e vírgula decimal, como a app a escreve («2,0»). */
    private fun umaCasa(valor: Double): String =
        String.format(Locale.forLanguageTag("pt-PT"), "%.1f", valor)

    /** Duração como a app a escreve: «25 min» ou «2 h 0 min». */
    private fun duracao(minutos: Int): String =
        if (minutos >= 60) "${minutos / 60} h ${minutos % 60} min" else "$minutos min"
}
