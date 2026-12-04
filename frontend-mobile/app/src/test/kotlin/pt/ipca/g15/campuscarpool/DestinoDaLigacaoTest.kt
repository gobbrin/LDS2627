package pt.ipca.g15.campuscarpool

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pt.ipca.g15.campuscarpool.domain.model.LigacaoApp
import pt.ipca.g15.campuscarpool.ui.destinoDaLigacao

/** Rota aberta por cada ligação externa (email ou toque num push). */
@RunWith(RobolectricTestRunner::class)
class DestinoDaLigacaoTest {
    @Test fun pushComSessaoAbreAViagem() = assertEquals(
        "viagem/$ID_VIAGEM",
        destinoDaLigacao(LigacaoApp.Viagem(ID_VIAGEM), autenticado = true)
    )

    @Test fun pushSemSessaoFicaPendente() =
        assertNull(destinoDaLigacao(LigacaoApp.Viagem(ID_VIAGEM), autenticado = false))

    @Test fun viagemComIdQueNaoEGuidNaoTemDestino() {
        // Outra app pode mandar um `viagemId` qualquer à atividade exportada.
        assertNull(destinoDaLigacao(LigacaoApp.Viagem("a/b"), autenticado = true))
        assertNull(destinoDaLigacao(LigacaoApp.Viagem("V1"), autenticado = true))
    }

    @Test fun perfilSemSessaoFicaPendente() =
        assertNull(destinoDaLigacao(LigacaoApp.Perfil("U1"), autenticado = false))

    @Test fun confirmacaoAbreComOuSemSessaoComOTokenCodificado() {
        assertEquals(
            "confirmar?token=a%2Bb",
            destinoDaLigacao(LigacaoApp.Confirmar("a+b"), autenticado = false)
        )
    }
}
