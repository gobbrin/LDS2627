package pt.ipca.g15.campuscarpool.sistema

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import pt.ipca.g15.campuscarpool.MainActivity

/**
 * Testes de sistema de F001 (registo, confirmação da conta e reenvio da ligação) no emulador,
 * contra a API real do anfitrião de teste: TSM-001 a TSM-008, exceto o TSM-009 (em
 * [F001SessaoTest]). Cada teste cria as suas contas e não depende da ordem.
 */
@RunWith(AndroidJUnit4::class)
class F001RegistoTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    /**
     * TSM-001 — Registo académico válido (RF-F001-02, 05, 06). O ecrã mostra «Verifica o teu
     * email»; a conta fica criada e por confirmar (o início de sessão dá 403), o email falso recebeu
     * a ligação e a app não abriu sessão nem as viagens.
     */
    @Test fun tsm001RegistoAcademicoValido() {
        val email = "condutor+${UUID.randomUUID()}@estg.ipp.pt"
        val palavraPasse = Contas.palavraPasseValida()
        compose.tocar("Criar conta")

        preencherRegisto(Contas.nomeUnico("CD"), email, palavraPasse, palavraPasse)
        compose.tocarNaEtiqueta("registo-submit")

        compose.esperarTexto("Verifica o teu email")
        assertNotNull("A conta não foi criada.", AnfitriaoDeTeste.idDaConta(email))
        assertEquals(403, Contas.codigoDoInicioDeSessao(email, palavraPasse))
        assertEquals(1, AnfitriaoDeTeste.tokensDeConfirmacao(email).size)
        confirmarSemSessaoNaApp("Abriu sessão depois do registo.")
        assertFalse(compose.haTexto("As minhas viagens"))
    }

    /**
     * TSM-002 — Rejeitar domínio de email não académico (RF-F001-03). Aparece o texto da API
     * (400) por baixo do formulário, o ecrã continua no registo e a conta não é criada.
     */
    @Test fun tsm002RejeitarDominioNaoAcademico() {
        val email = "teste+${UUID.randomUUID()}@example.com"
        val palavraPasse = Contas.palavraPasseValida()
        compose.tocar("Criar conta")

        preencherRegisto(Contas.nomeUnico("NC"), email, palavraPasse, palavraPasse)
        compose.tocarNaEtiqueta("registo-submit")

        compose.esperarTexto("É necessário um email académico permitido.")
        compose.esperarTexto("Cria a tua conta")
        assertNull("A conta foi criada.", AnfitriaoDeTeste.idDaConta(email))
        confirmarSemSessaoNaApp()
    }

    /**
     * TSM-003 — Regras da palavra-passe e dados obrigatórios (RF-F001-05, 02). Cada variante
     * inválida mostra o erro por baixo do campo, numa região viva (lida pelo TalkBack quando
     * aparece), e não chega à API; corrigidos os campos, o registo segue.
     */
    @Test fun tsm003RegrasDaPalavraPasseEDadosObrigatorios() {
        val nome = Contas.nomeUnico("CD")
        val email = Contas.emailUnico("CD")
        val valida = Contas.palavraPasseValida()
        val regra = "Usa pelo menos 8 caracteres, com uma letra e um dígito."
        compose.tocar("Criar conta")

        // Cada variante: (nome, email, palavra-passe, confirmação) e o erro esperado.
        val variantes = listOf(
            listOf("", email, valida, valida) to "Indica o teu nome.",
            listOf(nome, "", valida, valida) to "Indica o teu email académico.",
            listOf(nome, email, "", "") to "Indica uma palavra-passe.",
            listOf(nome, email, "abcde12", "abcde12") to regra,
            listOf(nome, email, "abcdefgh", "abcdefgh") to regra,
            listOf(nome, email, "12345678", "12345678") to regra,
            listOf(nome, email, valida, valida + "x") to "As palavras-passe não coincidem."
        )
        for ((campos, erro) in variantes) {
            preencherRegisto(campos[0], campos[1], campos[2], campos[3])
            compose.tocarNaEtiqueta("registo-submit")
            compose.esperarTexto(erro)
            assertTrue("O erro «$erro» não é uma região viva.", erroEmRegiaoViva(erro))
            assertNull("A variante «$erro» chegou à API.", AnfitriaoDeTeste.idDaConta(email))
        }

        preencherRegisto(nome, email, valida, valida)
        compose.tocarNaEtiqueta("registo-submit")
        compose.esperarTexto("Verifica o teu email")
        assertNotNull(AnfitriaoDeTeste.idDaConta(email))
    }

    /**
     * TSM-004 — Email já registado (RF-F001-04). Aparece «Email já registado.» (409) com «Entrar»
     * e «Pedir nova ligação de confirmação»; a primeira conta fica como estava.
     */
    @Test fun tsm004EmailJaRegistado() {
        val primeira = Contas.criarContaConfirmada("CD")
        val outraPalavraPasse = Contas.palavraPasseValida()
        compose.tocar("Criar conta")

        preencherRegisto(
            Contas.nomeUnico("CD"),
            primeira.email,
            outraPalavraPasse,
            outraPalavraPasse
        )
        compose.tocarNaEtiqueta("registo-submit")

        compose.esperarTexto("Email já registado.")
        compose.esperarTexto("Pedir nova ligação de confirmação")
        assertTrue(compose.haTexto("Entrar"))
        // A primeira conta não mudou: o mesmo id e a palavra-passe antiga continua a valer.
        assertEquals(primeira.id, AnfitriaoDeTeste.idDaConta(primeira.email))
        assertEquals(200, Contas.codigoDoInicioDeSessao(primeira.email, primeira.palavraPasse))
        assertEquals(401, Contas.codigoDoInicioDeSessao(primeira.email, outraPalavraPasse))
    }

    /**
     * TSM-005 — Acesso negado a conta por confirmar (RF-F001-07, 10; P-09). A API recusa (403) e
     * a app explica que falta confirmar a conta, sem abrir sessão nem as viagens.
     */
    @Test fun tsm005AcessoNegadoAContaPorConfirmar() {
        val pendente = Contas.criarContaPorConfirmar("PA")
        compose.tocar("Entrar")

        compose.escrever("login-email", pendente.email)
        compose.escrever("login-password", pendente.palavraPasse)
        compose.tocarNaEtiqueta("login-submit")

        compose.esperarTexto("Conta por confirmar.")
        compose.esperarTexto("Abre a ligação que recebeste por email antes de iniciar sessão.")
        confirmarSemSessaoNaApp("Abriu sessão com a conta por confirmar.")
        assertFalse(compose.haTexto("As minhas viagens"))
        assertFalse(compose.haTexto("Terminar sessão"))
    }

    /**
     * TSM-006 — Reenvio da confirmação e intervalo de proteção (RF-F001-21). Passado o intervalo
     * (AUX-06), o reenvio produz uma ligação nova que confirma a conta; repetido logo a seguir, a
     * resposta é a mesma mas não sai outro email; um email que não existe recebe a mesma resposta.
     */
    @Test fun tsm006ReenvioDaConfirmacaoEIntervalo() {
        val pendente = Contas.criarContaPorConfirmar("PA")
        val neutra = "Se existir uma conta pendente associada a este email"
        AnfitriaoDeTeste.passarIntervaloDeReenvio(pendente.email)

        // 1. Reenvio permitido.
        pedirNovaLigacao(pendente.email)
        compose.esperarTextoQueContem(neutra)
        assertEquals(2, AnfitriaoDeTeste.tokensDeConfirmacao(pendente.email).size)

        // 2. Repetido de imediato, dentro do intervalo: a mesma resposta e nenhum email novo.
        compose.tocar("Voltar")
        pedirNovaLigacao(pendente.email)
        compose.esperarTextoQueContem(neutra)
        assertEquals(2, AnfitriaoDeTeste.tokensDeConfirmacao(pendente.email).size)

        // 3. Email que não existe: a mesma resposta, sem revelar que a conta não existe.
        val inexistente = Contas.emailUnico("NC")
        compose.tocar("Voltar")
        pedirNovaLigacao(inexistente)
        compose.esperarTextoQueContem(neutra)
        assertTrue(AnfitriaoDeTeste.tokensDeConfirmacao(inexistente).isEmpty())

        // A ligação reenviada é utilizável: confirma a conta.
        Contas.confirmar(AnfitriaoDeTeste.ultimoTokenDeConfirmacao(pendente.email), 204)
        assertEquals(200, Contas.codigoDoInicioDeSessao(pendente.email, pendente.palavraPasse))
    }

    /**
     * TSM-007 — Confirmar conta com token válido (RF-F001-07). A ligação do email, aberta pelo
     * sistema, confirma a conta; a seguir a entrada funciona e a mesma ligação já não serve.
     */
    @Test fun tsm007ConfirmarContaComTokenValido() {
        val pendente = Contas.criarContaPorConfirmar("PA")
        val token = AnfitriaoDeTeste.ultimoTokenDeConfirmacao(pendente.email)

        Ligacoes.confirmarConta(token)

        compose.esperarTexto("A tua conta está confirmada. Já podes iniciar sessão.")
        compose.tocar("Entrar")
        compose.escrever("login-email", pendente.email)
        compose.escrever("login-password", pendente.palavraPasse)
        compose.tocarNaEtiqueta("login-submit")
        compose.esperarTexto("Terminar sessão")
        assertNotNull(tokenDaApp())
        // O token foi aceite uma só vez.
        val segunda = Contas.confirmar(token, 400)
        assertTrue(segunda.contains("Esta ligação já foi usada."))
    }

    /**
     * TSM-008 — Token inválido, expirado ou reutilizado (RF-F001-08). Cada caso mostra a mensagem
     * da API que o distingue, a conta não fica confirmada por engano e não se abre sessão.
     */
    @Test fun tsm008TokenInvalidoExpiradoOuReutilizado() {
        // 1. Token inexistente, pela ligação do email.
        val inexistente = Contas.criarContaPorConfirmar("PA")
        Ligacoes.confirmarConta(UUID.randomUUID().toString())
        compose.esperarTexto("Ligação de confirmação inválida. Pede uma nova ligação.")
        assertEquals(
            403,
            Contas.codigoDoInicioDeSessao(inexistente.email, inexistente.palavraPasse)
        )

        // 2. Token expirado (AUX-04), colado no ecrã de confirmação.
        val expirada = Contas.criarContaPorConfirmar("PB")
        AnfitriaoDeTeste.expirarLigacao(expirada.email)
        colarToken(AnfitriaoDeTeste.ultimoTokenDeConfirmacao(expirada.email))
        compose.esperarTexto("Esta ligação expirou. Pede uma nova ligação de confirmação.")
        assertEquals(403, Contas.codigoDoInicioDeSessao(expirada.email, expirada.palavraPasse))

        // 3. Token já consumido (AUX-05): confirmado pela API e colado outra vez.
        val usada = Contas.criarContaPorConfirmar("T3")
        val tokenUsado = AnfitriaoDeTeste.ultimoTokenDeConfirmacao(usada.email)
        Contas.confirmar(tokenUsado, 204)
        colarToken(tokenUsado)
        compose.esperarTexto(
            "Esta ligação já foi usada. Se a conta está confirmada, inicia sessão."
        )

        confirmarSemSessaoNaApp("Abriu sessão com uma ligação recusada.")
    }

    /** Preenche o formulário de registo (apaga o que lá estava). */
    private fun preencherRegisto(
        nome: String,
        email: String,
        palavra: String,
        confirmacao: String
    ) {
        compose.escrever("registo-nome", nome)
        compose.escrever("registo-email", email)
        compose.escrever("registo-password", palavra)
        compose.escrever("registo-confirmacao", confirmacao)
    }

    /**
     * Do ecrã inicial ou do de entrada, abre «Pedir nova ligação de confirmação» com o email
     * escrito na entrada e envia o pedido.
     */
    private fun pedirNovaLigacao(email: String) {
        if (compose.haTexto("O caminho para o campus faz-se em companhia.")) compose.tocar("Entrar")
        compose.escrever("login-email", email)
        compose.tocar("Pedir nova ligação de confirmação")
        compose.tocarNaEtiqueta("reenvio-submit")
    }

    /** No ecrã de confirmação (já aberto por uma ligação), cola o token e confirma. */
    private fun colarToken(token: String) {
        compose.escrever("confirmacao-texto", token)
        compose.tocarNaEtiqueta("confirmacao-submit")
    }

    /**
     * Verdadeiro se o texto do erro está numa região viva (`liveRegion`), que o TalkBack lê quando
     * aparece. Procura na árvore sem fusão, onde o texto do erro é um elemento próprio.
     */
    private fun erroEmRegiaoViva(erro: String): Boolean {
        val regiaoViva = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)
        return compose.onAllNodes(hasText(erro) and regiaoViva, useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()
    }
}
