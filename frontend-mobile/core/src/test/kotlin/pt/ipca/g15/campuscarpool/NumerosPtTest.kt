package pt.ipca.g15.campuscarpool

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import pt.ipca.g15.campuscarpool.domain.NumerosPt

/** RC23-06: números com vírgula decimal, iguais aos do web, seja qual for a língua da máquina. */
class NumerosPtTest {
    @Test fun umaCasaUsaVirgulaMesmoNumaMaquinaEmIngles() {
        val anterior = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            assertEquals("21,5", NumerosPt.umaCasa(21.5))
            assertEquals("4,0", NumerosPt.umaCasa(4.0))
            assertEquals("12,3", NumerosPt.umaCasa(12.34))
        } finally {
            Locale.setDefault(anterior)
        }
    }

    @Test fun dinheiroComDuasCasasESimboloDoEuro() {
        assertEquals("5,00 €", NumerosPt.dinheiro(5.0, "EUR"))
        assertEquals("2,15 €", NumerosPt.dinheiro(2.15, "EUR"))
        assertEquals("1,50 USD", NumerosPt.dinheiro(1.5, "USD"))
    }
}
