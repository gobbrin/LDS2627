package pt.ipca.g15.campuscarpool.domain

import java.util.Locale

/**
 * Números escritos como em Portugal, com vírgula decimal, iguais aos do web (`toLocaleString`
 * com `pt-PT`): «21,5 km», «4,3», «5,00 €». Não depende da língua do telemóvel (RC23-06).
 */
object NumerosPt {
    private val PT = Locale.forLanguageTag("pt-PT")

    /** Uma casa decimal, por exemplo 21.5 → «21,5» e 4.0 → «4,0» (distâncias e médias). */
    fun umaCasa(valor: Double): String = String.format(PT, "%.1f", valor)

    /**
     * Valor em dinheiro com duas casas e o símbolo da moeda, por exemplo (5.0, "EUR") → «5,00 €».
     * Outra moeda fica com o código que a API mandou («5,00 USD»).
     */
    fun dinheiro(valor: Double, moeda: String): String {
        val simbolo = if (moeda == "EUR") "€" else moeda
        return String.format(PT, "%.2f", valor) + " " + simbolo
    }
}
