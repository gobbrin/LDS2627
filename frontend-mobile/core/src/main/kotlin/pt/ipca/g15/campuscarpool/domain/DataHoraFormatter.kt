package pt.ipca.g15.campuscarpool.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import pt.ipca.g15.campuscarpool.domain.model.CamposPartida

/**
 * A API só aceita e devolve datas em UTC com `Z`; a interface trabalha na hora de Portugal
 * continental (RNF-FIA-04), seja qual for o fuso do telemóvel; o que vai para a API segue em UTC
 * terminado em `Z` (RNF-FIA-05).
 */
object DataHoraFormatter {
    val PORTUGAL: ZoneId = ZoneId.of("Europe/Lisbon")
    private val DATA =
        DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT)
    private val HORA = DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT)
    private val APRESENTACAO = DateTimeFormatter.ofPattern("dd/MM/uuuu 'às' HH:mm")
    private val PT = Locale.forLanguageTag("pt-PT")
    private val DIA_POR_EXTENSO = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", PT)

    /** Lê uma data «DD/MM/AAAA» (estrita: 31/02 é inválida); null se não for válida. */
    fun lerData(texto: String): LocalDate? =
        runCatching { LocalDate.parse(texto.trim(), DATA) }.getOrNull()

    /** Lê uma hora «HH:mm»; null se não for válida. */
    fun lerHora(texto: String): LocalTime? =
        runCatching { LocalTime.parse(texto.trim(), HORA) }.getOrNull()

    /** O instante indicado nos campos, ou nulo se a data ou a hora forem inválidas. */
    fun instante(data: String, hora: String, zona: ZoneId = PORTUGAL): Instant? {
        val dia = lerData(data) ?: return null
        val horas = lerHora(hora) ?: return null
        return dia.atTime(horas).atZone(zona).toInstant()
    }

    /** Valor para a API, com `Z`, por exemplo `2026-12-01T09:30:00Z`. */
    fun paraUtc(data: String, hora: String, zona: ZoneId = PORTUGAL): String? =
        instante(data, hora, zona)?.toString()

    /** Lê uma data da API (UTC com `Z` ou com desvio); null se não for válida. */
    fun instanteDe(partidaEm: String): Instant? =
        runCatching { OffsetDateTime.parse(partidaEm).toInstant() }.getOrNull()

    /** Valores dos campos do formulário para uma partida devolvida pela API. */
    fun campos(partidaEm: String, zona: ZoneId = PORTUGAL): CamposPartida? =
        instanteDe(partidaEm)?.atZone(zona)?.let {
            CamposPartida(DATA.format(it), HORA.format(it))
        }

    /** Devolve o texto recebido se não o conseguir ler: é melhor mostrá-lo do que escondê-lo. */
    fun formatar(partidaEm: String, zona: ZoneId = PORTUGAL): String =
        instanteDe(partidaEm)?.atZone(zona)?.let(APRESENTACAO::format) ?: partidaEm

    /**
     * Dia de uma partida por extenso, na hora de Portugal, para o cabeçalho de cada dia da
     * pesquisa (desenho A, decisão 8): por exemplo «Segunda-feira, 30 de novembro», como o
     * `formatarDia` do web. O Java escreve o dia da semana em minúscula; aqui passa a maiúscula
     * por ser o início do cabeçalho. Devolve o texto recebido se não o conseguir ler.
     */
    fun diaPorExtenso(partidaEm: String, zona: ZoneId = PORTUGAL): String {
        val dia = instanteDe(partidaEm)?.atZone(zona) ?: return partidaEm
        val texto = DIA_POR_EXTENSO.format(dia)
        return texto.replaceFirstChar { it.uppercase(PT) }
    }

    /** O calendário devolve a meia-noite UTC do dia escolhido. */
    fun dataDoCalendario(millis: Long): String =
        DATA.format(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC))

    /** Milissegundos da meia-noite UTC do dia, para o calendário do Material. */
    fun paraCalendario(data: String): Long? =
        lerData(data)?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()

    /** Hora escolhida no relógio, em «HH:mm». */
    fun hora(horas: Int, minutos: Int): String = HORA.format(LocalTime.of(horas, minutos))

    /** Texto curto da rota calculada; vazio se a API não tiver distância nem duração. */
    fun rota(distanciaKm: Double?, duracaoMinutos: Int?): String = listOfNotNull(
        distanciaKm?.let { String.format(PT, "%.1f km", it) },
        duracaoMinutos?.let { "cerca de ${duracao(it)}" }
    ).joinToString(" · ")

    /**
     * Duração em minutos escrita como o `formatarDuracao` do web: «25 min» e, a partir de uma
     * hora, «1 h 11 min» (uma hora certa fica «1 h 0 min»).
     */
    fun duracao(minutos: Int): String {
        val horas = minutos / 60
        return if (horas > 0) "$horas h ${minutos % 60} min" else "$minutos min"
    }
}
