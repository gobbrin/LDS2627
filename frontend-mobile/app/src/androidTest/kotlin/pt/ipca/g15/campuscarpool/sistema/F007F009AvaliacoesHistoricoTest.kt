package pt.ipca.g15.campuscarpool.sistema

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import pt.ipca.g15.campuscarpool.MainActivity
import pt.ipca.g15.campuscarpool.ui.comunidade.AvaliacoesVm
import pt.ipca.g15.campuscarpool.ui.comunidade.SEM_REGISTOS
import pt.ipca.g15.campuscarpool.ui.comunidade.dataPt

/**
 * Testes de sistema de F007 (avaliações) e F009 (histórico) no emulador, contra a API real do
 * anfitrião de teste: TSM-055, TSM-079 e TSM-056. As viagens concluídas preparam-se pela API
 * (partida recuada e conclusão, AUX-08 e AUX-09).
 */
@RunWith(AndroidJUnit4::class)
class F007F009AvaliacoesHistoricoTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    /**
     * TSM-055 — Avaliar após viagem concluída e impedir avaliações indevidas (RF-F007-01 a 05, 07
     * a 09). Só os botões de 1 a 5 para os outros participantes, lidos «Dar N de 5 a <nome>»;
     * avaliar com 1 e alterar para 5; a criação repetida (feita noutro dispositivo) dá a mensagem
     * da API e passa a alterar; o perfil mostra a média e o número, sem os autores.
     */
    @Test fun tsm055AvaliarAposViagemConcluida() {
        val condutor = Contas.criarContaConfirmada("CD")
        val pa = Contas.criarContaConfirmada("PA")
        val pb = Contas.criarContaConfirmada("PB")
        val viagem = Viagens.criar(condutor)
        Viagens.passageiroAceite(condutor, pa, viagem)
        Viagens.passageiroAceite(condutor, pb, viagem, recolha = "Trofa ${viagem.sufixo}")
        Viagens.concluir(condutor, viagem)
        compose.iniciarSessao(pa)
        abrirAvaliacoesPeloHistorico(viagem)

        // Os outros dois participantes, cada um com os botões de 1 a 5; o próprio não.
        for (outro in listOf(condutor, pb)) {
            for (valor in 1..5) {
                assertEquals(1, compose.contar(darValor(valor, outro)))
            }
            assertEquals(0, compose.contar(darValor(0, outro)))
            assertEquals(0, compose.contar(darValor(6, outro)))
        }
        assertEquals(0, compose.contar(hasContentDescription("a ${pa.nome}", substring = true)))

        // Avaliar o condutor com 1 e alterar para 5.
        compose.tocarPelaDescricao("Dar 1 de 5 a ${condutor.nome}")
        compose.esperarTexto("A tua avaliação: 1 de 5")
        compose.esperarTexto(AvaliacoesVm.AVALIACAO_GUARDADA)
        compose.tocarPelaDescricao("Dar 5 de 5 a ${condutor.nome}")
        compose.esperarTexto("A tua avaliação: 5 de 5")
        val minha = Participacoes.minhaAvaliacao(pa, condutor.id)
        assertEquals(5, JSONObject(minha.corpo).getInt("classificacao"))

        // As recusas que o ecrã não oferece, pela API: 0, 6 e a si próprio.
        for ((avaliado, valor) in listOf(condutor to 0, condutor to 6, pa to 3)) {
            val recusa = Participacoes.tentarAvaliar(pa, viagem.id, avaliado.id, valor)
            assertTrue("Avaliação indevida deu ${recusa.codigo}.", recusa.codigo in 400..499)
        }

        // Avaliação de PB já dada noutro dispositivo: o 409 e a passagem a «alterar».
        val outroDispositivo = Participacoes.tentarAvaliar(pa, viagem.id, pb.id, 3)
        assertEquals(201, outroDispositivo.codigo)
        val repetida = Participacoes.tentarAvaliar(pa, viagem.id, pb.id, 4)
        assertEquals(409, repetida.codigo)
        compose.tocarPelaDescricao("Dar 4 de 5 a ${pb.nome}")
        compose.esperarTexto(erroDe(repetida))
        compose.esperarTexto(AvaliacoesVm.PODE_ALTERAR)
        compose.esperarTexto("A tua avaliação: 3 de 5")
        assertEquals(1, Participacoes.resumoDeAvaliacoes(pa, pb.id).getInt("totalAvaliacoes"))

        // O perfil do condutor: média e número, sem lista nem autor.
        Ligacoes.perfil(condutor.id)
        compose.esperarTexto("Classificação: 5,0 / 5 (1 avaliação)")
        assertFalse(compose.haTextoQueContem(pa.nome))
        val resumo = Participacoes.resumoDeAvaliacoes(pb, condutor.id)
        assertEquals(1, resumo.getInt("totalAvaliacoes"))
        assertEquals(5.0, resumo.getDouble("classificacaoMedia"), 0.001)
    }

    /**
     * TSM-079 — Avaliar a partir do perfil público (RF-F007-01, 02, 09). A cria e altera a
     * avaliação de B no perfil de B; o valor dado, a média e o número mudam na página e a
     * alteração não aumenta o número; C, que nunca viajou com B, não tem botões.
     */
    @Test fun tsm079AvaliarAPartirDoPerfilPublico() {
        val b = Contas.criarContaConfirmada("CD")
        val a = Contas.criarContaConfirmada("PA")
        val viagem = Viagens.criar(b)
        Viagens.passageiroAceite(b, a, viagem)
        Viagens.concluir(b, viagem)
        compose.iniciarSessao(a)

        Ligacoes.perfil(b.id)
        compose.esperarTexto("A tua avaliação")
        compose.esperarTexto("Ainda não avaliaste esta pessoa.")
        compose.esperarTexto("Sem avaliações")
        compose.tocarPelaDescricao("Dar 4 de 5")
        compose.esperarTexto("A tua avaliação: 4 de 5")
        compose.esperarTexto("Classificação: 4,0 / 5 (1 avaliação)")
        compose.tocarPelaDescricao("Dar 5 de 5")
        compose.esperarTexto("A tua avaliação: 5 de 5")
        compose.esperarTexto("Classificação: 5,0 / 5 (1 avaliação)")
        assertEquals(1, Participacoes.resumoDeAvaliacoes(a, b.id).getInt("totalAvaliacoes"))

        compose.trocarDeConta(Contas.criarContaConfirmada("T3"))
        Ligacoes.perfil(b.id)
        compose.esperarTexto("Só podes avaliar esta pessoa depois de viajarem juntos.")
        assertEquals(0, compose.contar(hasContentDescription("Dar 1 de 5")))
    }

    /**
     * TSM-056 — Histórico próprio, avaliações e estados das viagens (RF-F009-01 a 08). A vê só os
     * seus registos, com o estado de cada viagem (e o da participação); as viagens pela partida
     * mais recente primeiro e as notificações pela criação; uma lista vazia diz «Sem registos
     * nesta página.»; B não vê nada de A. Depois de A cancelar a participação, o aviso fica.
     */
    @Test fun tsm056HistoricoProprioEEstadosDasViagens() {
        val a = Contas.criarContaConfirmada("CD")
        val outroCondutor = Contas.criarContaConfirmada("PB")
        val ativa = Viagens.criar(a, partida = Viagens.daquiADias(3))
        val indisponivel = Viagens.criar(a, partida = Viagens.daquiADias(2))
        Viagens.indisponibilizar(a, indisponivel)
        val concluida = Viagens.criar(a, partida = Viagens.daquiADias(1))
        Viagens.concluir(a, concluida)
        val comoPassageiro = Viagens.criar(outroCondutor, partida = Viagens.daquiADias(4))
        val participacao = Viagens.passageiroAceite(outroCondutor, a, comoPassageiro)
        val aviso = "Aviso para o histórico ${comoPassageiro.sufixo}"
        Comunicacao.publicarAviso(outroCondutor, comoPassageiro.id, aviso)
        compose.iniciarSessao(a)

        compose.abrirSeparador("Histórico")
        compose.esperarTexto(aviso)

        // Viagens como condutor, com o estado, pela partida mais recente primeiro.
        val doHistorico = Viagens.historico(a).getJSONArray("viagensComoCondutor")
        assertEquals(3, doHistorico.length())
        val esperadas = listOf(
            ativa to "Ativa",
            indisponivel to "Indisponibilizada",
            concluida to "Concluída"
        )
        for ((i, par) in esperadas.withIndex()) {
            val (viagem, estado) = par
            val daApi = doHistorico.getJSONObject(i)
            assertEquals(viagem.id, daApi.getString("id"))
            compose.esperarTexto("${dataPt(daApi.getString("partidaEm"))} · $estado")
        }
        assertTrue(posicao(ativa.origem) < posicao(indisponivel.origem))
        assertTrue(posicao(indisponivel.origem) < posicao(concluida.origem))
        // Como passageiro: o estado da viagem e o da participação.
        compose.esperarTexto("Participação: Aceite")
        // Sem pedidos recebidos: a lista vazia diz-se.
        assertTrue(compose.haTexto(SEM_REGISTOS))
        // Notificações pela criação (o aviso depois do pedido aceite) e o aviso.
        compose.esperarTexto("Aviso do condutor")
        compose.esperarTexto("Pedido aceite")
        assertTrue(posicao("Aviso do condutor") < posicao("Pedido aceite"))

        // B (sem relação) não vê nada de A: as seis listas vazias.
        val b = Contas.criarContaConfirmada("T3")
        compose.trocarDeConta(b)
        compose.abrirSeparador("Histórico")
        compose.waitUntil(ESPERA_MAXIMA) { compose.contar(hasText(SEM_REGISTOS)) == 6 }
        assertFalse(compose.haTextoQueContem(ativa.sufixo))
        assertFalse(compose.haTextoQueContem(aviso))

        // A cancela a participação aceite: o aviso continua no histórico e nas notificações.
        Viagens.decidir(a, participacao, "cancelar")
        val avisos = Viagens.historico(a).getJSONArray("avisos")
        assertEquals(aviso, avisos.getJSONObject(0).getString("conteudo"))
        assertEquals(
            1,
            Comunicacao.notificacoesComTitulo(a, "Aviso do condutor").count {
                it.getString("conteudo") == aviso
            }
        )
    }

    /**
     * Abre a secção «Avaliar participantes» da viagem concluída a partir do histórico (a viagem
     * como passageiro é a primeira com «Abrir viagem»: não há viagens como condutor).
     */
    private fun abrirAvaliacoesPeloHistorico(viagem: ViagemDeTeste) {
        compose.abrirSeparador("Histórico")
        compose.esperarTextoQueContem(viagem.origem)
        compose.tocarNoEnesimo("Abrir viagem", 0)
        compose.esperarTexto("Detalhe da viagem")
        compose.tocar("Avaliar participantes")
        compose.waitUntil(ESPERA_MAXIMA) {
            compose.contar(hasText("Ainda não avaliaste.")) == 2
        }
    }

    /** Botão que dá `valor` a `conta`, pela descrição que o TalkBack lê. */
    private fun darValor(valor: Int, conta: Conta) =
        hasContentDescription("Dar $valor de 5 a ${conta.nome}")

    /** Posição vertical do primeiro elemento cujo texto contém `parte`. */
    private fun posicao(parte: String): Float =
        compose.onAllNodes(hasText(parte, substring = true))[0].fetchSemanticsNode()
            .positionInRoot.y
}
