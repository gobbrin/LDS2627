package pt.ipca.g15.campuscarpool.data.remote

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import java.lang.reflect.Type
import pt.ipca.g15.campuscarpool.domain.model.EstimativaCusto
import pt.ipca.g15.campuscarpool.domain.model.PaginaViagensDoCondutor
import pt.ipca.g15.campuscarpool.domain.model.ViagemDoCondutor

/** Lê o envelope paginado atual e os arrays legados ainda devolvidos por versões anteriores. */
internal class PaginaViagensDoCondutorJsonAdapter : JsonDeserializer<PaginaViagensDoCondutor> {
    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext
    ): PaginaViagensDoCondutor {
        val objeto = json.objetoOpcional("viagens")
        val lista = json.listaDeObjetos("viagens", objeto)
        val viagens: List<ViagemDoCondutor> = context.deserialize(
            lista,
            object : TypeToken<List<ViagemDoCondutor>>() {}.type
        )
        return PaginaViagensDoCondutor(
            total = objeto?.int("total") ?: viagens.size,
            pagina = objeto?.int("pagina") ?: 1,
            tamanho = objeto?.int("tamanho") ?: viagens.size.coerceAtLeast(1),
            viagens = viagens
        ).validar("viagens")
    }
}

/** Lê o envelope paginado atual e o array legado suportado pela V2. */
internal class PaginaConversasJsonAdapter : JsonDeserializer<PaginaConversas> {
    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext
    ): PaginaConversas {
        val objeto = json.objetoOpcional("conversas")
        val lista = json.listaDeObjetos("conversas", objeto)
        val conversas: List<ResumoConversa> = context.deserialize(
            lista,
            object : TypeToken<List<ResumoConversa>>() {}.type
        )
        return PaginaConversas(
            total = objeto?.int("total") ?: conversas.size,
            pagina = objeto?.int("pagina") ?: 1,
            tamanho = objeto?.int("tamanho") ?: conversas.size.coerceAtLeast(1),
            conversas = conversas
        ).validar("conversas")
    }
}

private fun JsonElement.objetoOpcional(chaveLista: String): JsonObject? {
    if (isJsonArray) return null
    if (!isJsonObject) {
        throw JsonParseException("A resposta deve ser uma lista ou um objeto com '$chaveLista'.")
    }
    return asJsonObject
}

private fun JsonElement.listaDeObjetos(chave: String, objeto: JsonObject?) = when {
    isJsonArray -> asJsonArray
    objeto?.get(chave)?.isJsonArray == true -> objeto.getAsJsonArray(chave)
    else -> throw JsonParseException("A resposta não contém a lista '$chave'.")
}

private fun JsonObject.int(chave: String): Int? {
    val valor = get(chave) ?: return null
    if (valor.isJsonNull) return null
    return try {
        valor.asInt
    } catch (erro: RuntimeException) {
        throw JsonParseException("O campo '$chave' não é um número inteiro.", erro)
    }
}

private fun PaginaViagensDoCondutor.validar(nome: String): PaginaViagensDoCondutor {
    if (total < 0 || pagina < 1 || tamanho < 1 || viagens.size > tamanho) {
        throw JsonParseException("A paginação de '$nome' é inválida.")
    }
    return this
}

private fun PaginaConversas.validar(nome: String): PaginaConversas {
    if (total < 0 || pagina < 1 || tamanho < 1 || conversas.orEmpty().size > tamanho) {
        throw JsonParseException("A paginação de '$nome' é inválida.")
    }
    return this
}

/** Lê o histórico cumulativo antigo da V2 e a página atual da API sem deixar totais nulos. */
internal class PaginaHistoricoJsonAdapter : JsonDeserializer<PaginaHistorico> {
    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext
    ): PaginaHistorico {
        if (!json.isJsonObject) {
            throw JsonParseException("A resposta do histórico deve ser um objeto.")
        }
        val objeto = json.asJsonObject

        val viagensCondutor = objeto.lista<ViagemHistorico>(
            "viagensComoCondutor",
            context,
            object : TypeToken<List<ViagemHistorico>>() {}.type
        )
        val viagensPassageiro = objeto.lista<ViagemHistorico>(
            "viagensComoPassageiro",
            context,
            object : TypeToken<List<ViagemHistorico>>() {}.type
        )
        val pedidosEfetuados = objeto.lista<PedidoHistorico>(
            "pedidosEfetuados",
            context,
            object : TypeToken<List<PedidoHistorico>>() {}.type
        )
        val pedidosRecebidos = objeto.lista<PedidoHistorico>(
            "pedidosRecebidos",
            context,
            object : TypeToken<List<PedidoHistorico>>() {}.type
        )
        val notificacoes = objeto.lista<NotificacaoHistorico>(
            "notificacoes",
            context,
            object : TypeToken<List<NotificacaoHistorico>>() {}.type
        )
        val avisos = objeto.lista<AvisoHistorico>(
            "avisos",
            context,
            object : TypeToken<List<AvisoHistorico>>() {}.type
        )
        val totaisJson = objeto.get("totais")?.takeUnless { it.isJsonNull }
        val totais = if (totaisJson?.isJsonObject == true) {
            val dados = totaisJson.asJsonObject
            TotaisHistorico(
                dados.int("viagensComoCondutor") ?: viagensCondutor.size,
                dados.int("viagensComoPassageiro") ?: viagensPassageiro.size,
                dados.int("pedidosEfetuados") ?: pedidosEfetuados.size,
                dados.int("pedidosRecebidos") ?: pedidosRecebidos.size,
                dados.int("notificacoes") ?: notificacoes.size,
                dados.int("avisos") ?: avisos.size
            )
        } else {
            TotaisHistorico(
                viagensCondutor.size,
                viagensPassageiro.size,
                pedidosEfetuados.size,
                pedidosRecebidos.size,
                notificacoes.size,
                avisos.size
            )
        }
        val tamanho = objeto.int("tamanho")
            ?: listOf(
                viagensCondutor.size,
                viagensPassageiro.size,
                pedidosEfetuados.size,
                pedidosRecebidos.size,
                notificacoes.size,
                avisos.size
            ).maxOrNull()?.coerceAtLeast(1)
            ?: 1
        return PaginaHistorico(
            pagina = (objeto.int("pagina") ?: 1).coerceAtLeast(1),
            tamanho = tamanho.coerceAtLeast(1),
            totais = totais,
            viagensComoCondutor = viagensCondutor,
            viagensComoPassageiro = viagensPassageiro,
            pedidosEfetuados = pedidosEfetuados,
            pedidosRecebidos = pedidosRecebidos,
            notificacoes = notificacoes,
            avisos = avisos
        )
    }
}

/** Campos opcionais em objetos de pedidos devolvidos pela API legada da V2. */
internal class PedidoHistoricoJsonAdapter : JsonDeserializer<PedidoHistorico> {
    @Suppress("UNUSED_PARAMETER")
    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext
    ): PedidoHistorico {
        if (!json.isJsonObject) {
            throw JsonParseException(
                "O pedido do histórico deve ser um objeto."
            )
        }
        val objeto = json.asJsonObject
        return PedidoHistorico(
            id = objeto.texto("id") ?: objeto.texto("pedidoId") ?: "",
            viagemId = objeto.texto("viagemId"),
            origem = objeto.texto("origem") ?: "",
            destino = objeto.texto("destino") ?: "",
            partidaEm = objeto.texto("partidaEm") ?: "",
            estado = objeto.texto("estado") ?: "Indisponível",
            pontoRecolha = objeto.texto("pontoRecolha") ?: objeto.texto("recolha"),
            pontoDestino = objeto.texto("pontoDestino") ?: objeto.texto("destinoPassageiro")
        )
    }
}

/** Lê pontos planos da I112 e coordenadas aninhadas usadas por versões anteriores do backend. */
internal class RotaDaViagemJsonAdapter : JsonDeserializer<RotaDaViagem> {
    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext
    ): RotaDaViagem {
        if (!json.isJsonObject) throw JsonParseException("A resposta da rota deve ser um objeto.")
        val objeto = json.asJsonObject
        val pontos = objeto.get("pontosOrdenados")
            ?.takeIf { it.isJsonArray }
            ?.asJsonArray
            ?.mapIndexedNotNull { indice, elemento ->
                if (!elemento.isJsonObject) return@mapIndexedNotNull null
                val ponto = elemento.asJsonObject
                val coordenadas = ponto.get("coordenadas")?.takeIf { it.isJsonObject }?.asJsonObject
                PontoDaRota(
                    ordem = ponto.int("ordem") ?: indice,
                    tipo = ponto.texto("tipo") ?: "",
                    local = ponto.texto("local") ?: "",
                    latitude = ponto.decimal("latitude") ?: coordenadas?.decimal("latitude"),
                    longitude = ponto.decimal("longitude") ?: coordenadas?.decimal("longitude")
                )
            }.orEmpty()
        val geometria = objeto.get("geometria")
            ?.takeIf { it.isJsonArray }
            ?.asJsonArray
            ?.mapNotNull { elemento ->
                if (!elemento.isJsonArray ||
                    elemento.asJsonArray.size() != 2
                ) {
                    return@mapNotNull null
                }
                val par = elemento.asJsonArray
                val latitude = par[0].decimal()
                val longitude = par[1].decimal()
                if (latitude == null || longitude == null) null else listOf(latitude, longitude)
            }
        val geometriaUtilizavel = geometria?.size ?: 0
        val aproximada = objeto.booleano("geometriaAproximada") ?: (geometriaUtilizavel < 2)
        val custo = objeto.get("estimativaCusto")?.takeUnless { it.isJsonNull }?.let {
            context.deserialize<EstimativaCusto>(it, EstimativaCusto::class.java)
        }
        return RotaDaViagem(
            pontosOrdenados = pontos,
            geometria = geometria,
            geometriaAproximada = aproximada || geometriaUtilizavel < 2,
            distanciaTotalKm = objeto.decimal("distanciaTotalKm") ?: objeto.decimal("distanciaKm"),
            duracaoTotalMinutos = objeto.int("duracaoTotalMinutos") ?: objeto.int("duracaoMinutos"),
            estimativaCusto = custo
        )
    }
}

private fun <T> JsonObject.lista(
    chave: String,
    context: JsonDeserializationContext,
    type: Type
): List<T> {
    val valor = get(chave) ?: return emptyList()
    if (valor.isJsonNull) return emptyList()
    if (!valor.isJsonArray) throw JsonParseException("O campo '$chave' deve ser uma lista.")
    return context.deserialize<List<T>>(valor, type) ?: emptyList()
}

private fun JsonObject.texto(chave: String): String? {
    val valor = get(chave) ?: return null
    if (!valor.isJsonPrimitive || !valor.asJsonPrimitive.isString) return null
    return valor.asString
}

private fun JsonObject.decimal(chave: String): Double? = get(chave)?.decimal()

private fun JsonElement.decimal(): Double? {
    if (!isJsonPrimitive || !asJsonPrimitive.isNumber) return null
    return try {
        asDouble
    } catch (_: RuntimeException) {
        null
    }
}

private fun JsonObject.booleano(chave: String): Boolean? {
    val valor = get(chave) ?: return null
    if (!valor.isJsonPrimitive || !valor.asJsonPrimitive.isBoolean) return null
    return valor.asBoolean
}
