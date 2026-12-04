package pt.ipca.g15.campuscarpool.sistema

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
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
 * Testes de sistema de F001 (perfis e ecrã inicial) no emulador, contra a API real do anfitrião
 * de teste: TSM-011, TSM-012 e TSM-075.
 */
@RunWith(AndroidJUnit4::class)
class F001PerfilTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    /**
     * TSM-011 — Consultar e editar perfil próprio e ligações (RF-F001-14, 15, 16, 20, 22). Os
     * dados guardados persistem; um endereço `javascript:` é recusado; com cinco ligações o
     * formulário desaparece e a API recusa a sexta; a remoção reflete-se no perfil e na API.
     */
    @Test fun tsm011ConsultarEEditarPerfilProprioELigacoes() {
        val conta = Contas.criarContaConfirmada("CD")
        val novoNome = Contas.nomeUnico("CD")
        compose.iniciarSessao(conta)
        compose.tocar("Perfil")
        compose.esperarTexto(conta.nome)

        // 1. Alterar nome, curso e instituição.
        compose.tocar("Editar perfil")
        compose.esperarTexto("Ligações externas")
        compose.escrever("perfil-nome", novoNome)
        compose.escrever("perfil-curso", "Engenharia Informática")
        compose.escrever("perfil-instituicao", "ESTG")
        compose.tocarNaEtiqueta("perfil-guardar")
        compose.esperarTexto("Perfil atualizado.")
        compose.esperarTexto(novoNome)
        compose.esperarTexto("Curso: Engenharia Informática")

        // 2. Quatro ligações, um endereço javascript: recusado e a quinta ligação.
        compose.tocar("Editar perfil")
        compose.esperarTexto("Ligações externas")
        for (i in 1..4) adicionarLigacao("https://exemplo.pt/$i", "Ligação $i")
        compose.escrever("ligacao-url", "javascript:alert(1)")
        compose.tocarNaEtiqueta("ligacao-adicionar")
        compose.esperarTexto("Indica um endereço completo, a começar por http:// ou https://.")
        assertEquals(4, ligacoesNaApi(conta).length())
        adicionarLigacao("https://exemplo.pt/5", "Ligação 5")

        // 3. Com cinco, o formulário dá lugar ao aviso do máximo e a API recusa a sexta.
        compose.esperarTexto(
            "Atingiste o máximo de ligações (5). Remove uma para acrescentar outra."
        )
        assertFalse(compose.haTexto("Adicionar ligação"))
        val sexta = JSONObject().put("url", "https://exemplo.pt/6").put("descricao", "Ligação 6")
        AnfitriaoDeTeste.pedirApi("POST", "/utilizadores/me/ligacoes", 400, sexta, conta.token)

        // 4. Remover uma ligação, com a confirmação no próprio ecrã.
        compose.tocarPelaDescricao("Remover Ligação 3")
        compose.esperarTexto("Remover esta ligação?")
        compose.tocarPelaDescricao("Remover Ligação 3")
        compose.esperarQueDesapareca("Ligação 3")

        // 5. Reler o perfil: no ecrã e na API.
        compose.tocar("Voltar ao perfil")
        compose.esperarTexto("Instituição: ESTG")
        for (i in listOf(1, 2, 4, 5)) compose.esperarTexto("Ligação $i")
        assertFalse(compose.haTexto("Ligação 3"))
        val perfil = JSONObject(
            AnfitriaoDeTeste.pedirApi("GET", "/utilizadores/me", 200, token = conta.token)
        )
        assertEquals(novoNome, perfil.getString("nome"))
        assertEquals("Engenharia Informática", perfil.getString("curso"))
        assertEquals("ESTG", perfil.getString("instituicao"))
        assertEquals(4, perfil.getJSONArray("ligacoesExternas").length())
    }

    /**
     * TSM-012 — Perfil público de outro utilizador e privacidade (RF-F001-17, 19; P-10). Aberto
     * pela ligação `campuscarpool://utilizadores/<id>`, mostra só campos públicos (nunca o email,
     * também ausente da resposta da API); um identificador inexistente dá «não encontrado».
     */
    @Test fun tsm012PerfilPublicoDeOutroUtilizadorEPrivacidade() {
        val a = Contas.criarContaConfirmada("CD")
        val b = Contas.criarContaConfirmada("PA")
        val dadosB = JSONObject()
            .put("nome", b.nome)
            .put("curso", "Design")
            .put("instituicao", "IPCA")
        AnfitriaoDeTeste.pedirApi("PUT", "/utilizadores/me", 200, dadosB, b.token)
        compose.iniciarSessao(a)

        // 1. Perfil público de B.
        Ligacoes.perfil(b.id)
        compose.esperarTexto("Perfil público")
        compose.esperarTexto(b.nome)
        compose.esperarTexto("Curso: Design")
        compose.esperarTexto("Instituição: IPCA")
        assertFalse("O email de B aparece no perfil público.", compose.haTextoQueContem(b.email))
        val publico = AnfitriaoDeTeste.pedirApi(
            "GET",
            "/utilizadores/${b.id}",
            200,
            token = a.token
        )
        assertFalse("A API devolve o email no perfil público.", publico.contains(b.email))

        // 2. Identificador inexistente.
        Ligacoes.perfil(UUID.randomUUID().toString())
        compose.esperarTexto("Este perfil não foi encontrado.")
    }

    /**
     * TSM-075 — Ecrã inicial do visitante (RF-F001-01). Título lido como cabeçalho, descrição e os
     * botões «Criar conta» e «Entrar», sem «Perfil» nem «As minhas viagens»; cada botão abre o seu
     * ecrã.
     */
    @Test fun tsm075EcraInicialDoVisitante() {
        val titulo = "O caminho para o campus faz-se em companhia."
        compose.esperarTexto(titulo)
        assertEquals(1, compose.contar(hasText(titulo) and isHeading()))
        assertTrue(
            compose.haTexto("Uma comunidade académica de partilha de viagens entre estudantes.")
        )
        assertTrue(compose.haTexto("Criar conta"))
        assertTrue(compose.haTexto("Entrar"))
        assertFalse(compose.haTexto("Perfil"))
        assertFalse(compose.haTexto("As minhas viagens"))

        compose.tocar("Criar conta")
        compose.esperarTexto("Cria a tua conta")
        Espresso.pressBack()
        compose.esperarTexto(titulo)

        compose.tocar("Entrar")
        compose.esperarTexto("Email académico")
        assertEquals(1, compose.contar(hasText("Entrar") and isHeading()))
    }

    /** Escreve uma ligação no formulário, adiciona-a e espera que apareça na lista. */
    private fun adicionarLigacao(url: String, descricao: String) {
        compose.escrever("ligacao-url", url)
        compose.escrever("ligacao-descricao", descricao)
        compose.tocarNaEtiqueta("ligacao-adicionar")
        compose.esperarTexto(descricao)
    }

    /** Ligações externas da conta, lidas pela API (`GET /utilizadores/me`). */
    private fun ligacoesNaApi(conta: Conta) = JSONObject(
        AnfitriaoDeTeste.pedirApi("GET", "/utilizadores/me", 200, token = conta.token)
    ).getJSONArray("ligacoesExternas")
}
