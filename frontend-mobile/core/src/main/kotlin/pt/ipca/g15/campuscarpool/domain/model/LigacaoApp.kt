package pt.ipca.g15.campuscarpool.domain.model

import java.net.URLDecoder

/** Destino pedido por uma ligação externa à aplicação (`campuscarpool://…`). */
sealed interface LigacaoApp {
    /** Ligação do email de confirmação, com o token. */
    data class Confirmar(val token: String) : LigacaoApp

    /** Ligação para o perfil público de um utilizador. */
    data class Perfil(val id: String) : LigacaoApp

    /** Viagem aberta pelo toque num push (`viagemId` do `data`). */
    data class Viagem(val id: String) : LigacaoApp

    // Concentra a leitura das ligações de perfil e de confirmação recebidas pela app.
    companion object {
        private const val ESQUEMA = "campuscarpool://"
        private val TOKEN = Regex("[?&]token=([^&#\\s]+)")
        private const val GUID_TEXTO = "[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"
        private val GUID = Regex(GUID_TEXTO)
        private val ID_UTILIZADOR = Regex("utilizadores/($GUID_TEXTO)/?")

        /**
         * Verdadeiro se `texto` é um GUID. Valida o `viagemId` vindo de um `Intent` (a atividade é
         * exportada: outra app pode mandar «a/b», que partiria a navegação).
         */
        fun eGuid(texto: String): Boolean = GUID.matches(texto)

        // Converte um URI da app num destino de perfil ou confirmação.
        // Devolve null quando não reconhece um destino válido.
        fun interpretar(uri: String?): LigacaoApp? {
            val caminho = uri?.trim()?.takeIf { it.startsWith(ESQUEMA) }?.removePrefix(ESQUEMA)
                ?: return null
            ID_UTILIZADOR.matchEntire(caminho)?.let { return Perfil(it.groupValues[1]) }
            if (!caminho.startsWith("confirmar-conta")) return null
            return tokenDaLigacao(caminho)?.let(::Confirmar)
        }

        /** Aceita a ligação completa recebida por email ou apenas o código. */
        fun tokenDoTexto(texto: String): String? {
            val limpo = texto.trim()
            return when {
                limpo.isEmpty() -> null
                limpo.contains("token=") -> tokenDaLigacao(limpo)
                limpo.contains("://") || limpo.any(Char::isWhitespace) -> null
                else -> limpo
            }
        }

        // Extrai da ligação o token e descodifica-o como UTF-8.
        // Devolve null se estiver vazio, ausente ou ilegível.
        private fun tokenDaLigacao(ligacao: String): String? =
            TOKEN.find(ligacao)?.groupValues?.get(1)?.let { valor ->
                runCatching { URLDecoder.decode(valor, Charsets.UTF_8.name()) }.getOrNull()
            }?.takeIf { it.isNotBlank() }
    }
}
