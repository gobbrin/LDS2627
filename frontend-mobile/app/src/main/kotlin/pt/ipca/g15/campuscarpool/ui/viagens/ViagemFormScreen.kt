package pt.ipca.g15.campuscarpool.ui.viagens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import pt.ipca.g15.campuscarpool.R
import pt.ipca.g15.campuscarpool.domain.DataHoraFormatter
import pt.ipca.g15.campuscarpool.domain.ValidacaoFormularios
import pt.ipca.g15.campuscarpool.domain.model.CamposViagem
import pt.ipca.g15.campuscarpool.domain.model.DetalhesViagem
import pt.ipca.g15.campuscarpool.domain.model.EstadosViagem
import pt.ipca.g15.campuscarpool.ui.CampoTexto
import pt.ipca.g15.campuscarpool.ui.CartaoCampus
import pt.ipca.g15.campuscarpool.ui.EcraDeslocavel
import pt.ipca.g15.campuscarpool.ui.EtiquetaCampus
import pt.ipca.g15.campuscarpool.ui.MensagemErro
import pt.ipca.g15.campuscarpool.ui.Subtitulo
import pt.ipca.g15.campuscarpool.ui.Titulo
import pt.ipca.g15.campuscarpool.ui.comunidade.MapaRota
import pt.ipca.g15.campuscarpool.ui.comunidade.resumoDaRota

/** Ecrã de criação de viagem (RF-F002-01). */
@Composable
fun CriarViagemScreen(
    estado: EstadoCriarViagem,
    criar: (CamposViagem) -> Unit,
    voltar: () -> Unit
) {
    EcraDeslocavel {
        Titulo(stringResource(R.string.criar_viagem))
        // Na criação não há «Ver nova rota»: a rota calcula-se ao gravar.
        FormularioViagem(
            CamposViagem(),
            SituacaoFormulario(
                erros = estado.errosCampos,
                erro = estado.erro,
                aGuardar = estado.aGuardar,
                ativo = !estado.aGuardar
            ),
            stringResource(R.string.criar_viagem),
            stringResource(R.string.a_criar_viagem),
            criar,
            voltar
        )
    }
}

/**
 * Ecrã de gestão de uma viagem (RF-F002-07, RF-F002-09): rota guardada no mapa, alterar (com
 * «Ver nova rota» antes de gravar, I079), concluir à mão depois da partida (UC-F002-05, A1),
 * indisponibilizar e abrir o detalhe com os pedidos, os passageiros e os avisos (UC-F002-02,
 * passo 3).
 *
 * @param simular pede a rota com os locais escritos, sem gravar.
 * @param locaisMudaram a origem ou o destino mudaram: apaga a pré-visualização.
 * @param concluir conclui a viagem (só aparece numa viagem ativa que já partiu).
 * @param abrirDetalhe abre o detalhe `viagem/{id}`, onde estão os pedidos e os avisos.
 */
@Composable fun GerirViagemScreen(
    estado: EstadoGerirViagem,
    repetir: () -> Unit,
    alterar: (CamposViagem) -> Unit,
    indisponibilizar: () -> Unit,
    voltar: () -> Unit,
    simular: (CamposViagem) -> Unit,
    locaisMudaram: () -> Unit,
    concluir: () -> Unit,
    abrirDetalhe: () -> Unit
) {
    val viagem = estado.viagem
    EcraDeslocavel {
        Titulo(stringResource(R.string.gerir_viagem))
        when {
            viagem != null -> {
                ResumoViagem(viagem)
                RotaGuardada(estado)
                ZonaAlteracao(estado, alterar, simular, locaisMudaram, voltar)
                if (estado.podeConcluir()) {
                    key(estado.versao) { ZonaConcluir(estado, concluir) }
                }
                if (viagem.estado == EstadosViagem.ATIVA) {
                    key(estado.versao) { ZonaIndisponibilizar(estado, indisponibilizar) }
                }
                // RC22-02: os pedidos, os passageiros e os avisos estão no detalhe da viagem.
                TextButton(
                    onClick = abrirDetalhe,
                    modifier = Modifier.testTag("viagem-abrir-detalhe")
                ) {
                    Text(stringResource(R.string.pedidos_passageiros_avisos))
                }
                TextButton(onClick = voltar) {
                    Text(stringResource(R.string.voltar_as_viagens))
                }
            }
            estado.erroCarregar != null -> {
                MensagemErro(estado.erroCarregar)
                if (estado.podeRepetir) {
                    Button(onClick = repetir) { Text(stringResource(R.string.tentar)) }
                }
                TextButton(onClick = voltar) { Text(stringResource(R.string.voltar_as_viagens)) }
            }
            else -> Text(stringResource(R.string.a_carregar_viagem))
        }
    }
}

// Mostra o estado, o percurso, a partida e os lugares; acrescenta a
// distância e a duração quando o backend as devolve (RF-F008-08).
@Composable private fun ResumoViagem(viagem: DetalhesViagem) {
    CartaoCampus {
        EtiquetaCampus(stringResource(R.string.estado_valor, rotuloEstado(viagem.estado)))
        TextoPercurso(viagem.origem, viagem.destino)
        Text(stringResource(R.string.partida_valor, DataHoraFormatter.formatar(viagem.partidaEm)))
        Text(
            stringResource(R.string.lugares_de, viagem.lugaresDisponiveis, viagem.lugaresOferecidos)
        )
        val rota = DataHoraFormatter.rota(viagem.distanciaKm, viagem.duracaoMinutos)
        if (rota.isNotEmpty()) Text(stringResource(R.string.rota_valor, rota))
    }
}

/**
 * Percurso «Origem → Destino». O leitor de ecrã ouve «De Origem para Destino» em vez da seta
 * (RC22-12). Usado na gestão e na lista das viagens.
 */
@Composable internal fun TextoPercurso(
    origem: String,
    destino: String,
    modifier: Modifier = Modifier,
    estilo: TextStyle = MaterialTheme.typography.bodyLarge
) {
    val falado = stringResource(R.string.percurso_falado, origem, destino)
    Text(
        stringResource(R.string.percurso_valor, origem, destino),
        modifier = modifier.semantics { contentDescription = falado },
        style = estilo
    )
}

/**
 * Rota guardada no mapa (RF-F008-07). Se não chegou (sem mapas, sem rede), diz porquê; numa
 * viagem alterável acrescenta que a hora e os lugares se alteram na mesma (contrato da I112),
 * numa que já não é alterável só diz o motivo (RC22-11).
 */
@Composable private fun RotaGuardada(estado: EstadoGerirViagem) {
    Subtitulo(stringResource(R.string.rota_guardada))
    val rota = estado.rota
    val texto = if (estado.alteravel()) {
        R.string.rota_indisponivel
    } else {
        R.string.rota_indisponivel_sem_alteracao
    }
    when {
        rota != null -> MapaRota(rota)
        estado.erroRota != null -> Text(stringResource(texto, estado.erroRota))
        else -> Text(stringResource(R.string.a_carregar_rota))
    }
}

/** Resultado de «Ver nova rota» (I079): km, minutos, custo indicativo e mapa; nada gravado. */
@Composable private fun PreVisualizacao(estado: EstadoGerirViagem) {
    MensagemErro(estado.erroSimulacao)
    val rota = estado.rotaSimulada ?: return
    Subtitulo(stringResource(R.string.nova_rota))
    Text(resumoDaRota(rota))
    MapaRota(rota)
}

// Mostra o formulário e a pré-visualização se a viagem puder ser
// alterada e houver dados para preencher a edição (RF-F002-07).
@Composable private fun ZonaAlteracao(
    estado: EstadoGerirViagem,
    alterar: (CamposViagem) -> Unit,
    simular: (CamposViagem) -> Unit,
    locaisMudaram: () -> Unit,
    cancelar: () -> Unit
) {
    val inicial = estado.camposIniciais()
    if (estado.alteravel() && inicial != null) {
        Subtitulo(stringResource(R.string.alterar_dados))
        // A chave faz o formulário recomeçar dos valores lidos depois de guardar ou de um 409.
        key(estado.versao) {
            FormularioViagem(
                inicial,
                SituacaoFormulario(
                    erros = estado.errosCampos,
                    erro = estado.erro,
                    aGuardar = estado.aGuardar,
                    ativo = !estado.aGuardar && !estado.aIndisponibilizar && !estado.aConcluir,
                    ocupados = estado.ocupados,
                    aSimular = estado.aSimular
                ),
                stringResource(R.string.guardar_alteracoes),
                stringResource(R.string.a_guardar),
                alterar,
                cancelar,
                simular,
                locaisMudaram
            )
        }
        PreVisualizacao(estado)
    } else {
        Text(stringResource(R.string.viagem_nao_alteravel))
        MensagemErro(estado.erro)
    }
}

// Pede confirmação antes de indisponibilizar a viagem e impede
// uma segunda submissão enquanto aguarda a resposta (RF-F002-09).
@Composable
private fun ZonaIndisponibilizar(estado: EstadoGerirViagem, indisponibilizar: () -> Unit) {
    var aConfirmar by rememberSaveable { mutableStateOf(false) }
    val ativo = !estado.aIndisponibilizar
    Subtitulo(stringResource(R.string.indisponibilizar_viagem))
    if (aConfirmar) {
        Text(stringResource(R.string.indisponibilizar_pergunta))
        // Um por baixo do outro: com texto grande o «Não» nunca fica sem espaço (RC22-03).
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = indisponibilizar,
                enabled = ativo,
                modifier = Modifier.testTag("viagem-confirmar-indisponibilizar")
            ) {
                Text(
                    stringResource(
                        if (ativo) R.string.sim_indisponibilizar else R.string.a_indisponibilizar
                    )
                )
            }
            TextButton(onClick = { aConfirmar = false }, enabled = ativo) {
                Text(stringResource(R.string.nao))
            }
        }
    } else {
        Text(stringResource(R.string.indisponibilizar_explicacao))
        TextButton(
            onClick = { aConfirmar = true },
            modifier = Modifier.testTag("viagem-indisponibilizar")
        ) {
            Text(stringResource(R.string.indisponibilizar))
        }
    }
    MensagemErro(estado.erroIndisponibilizar)
}

/**
 * Conclusão manual de uma viagem ativa que já partiu (UC-F002-05, fluxo A1; RF-F004-19), com
 * confirmação no próprio ecrã, como a indisponibilização. Os botões ficam um por baixo do outro.
 */
@Composable
private fun ZonaConcluir(estado: EstadoGerirViagem, concluir: () -> Unit) {
    var aConfirmar by rememberSaveable { mutableStateOf(false) }
    val ativo = !estado.aConcluir
    Subtitulo(stringResource(R.string.concluir_viagem))
    if (aConfirmar) {
        Text(stringResource(R.string.concluir_pergunta))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = concluir,
                enabled = ativo,
                modifier = Modifier.testTag("viagem-confirmar-concluir")
            ) {
                Text(stringResource(if (ativo) R.string.sim_concluir else R.string.a_concluir))
            }
            TextButton(onClick = { aConfirmar = false }, enabled = ativo) {
                Text(stringResource(R.string.nao))
            }
        }
    } else {
        TextButton(
            onClick = { aConfirmar = true },
            modifier = Modifier.testTag("viagem-concluir")
        ) {
            Text(stringResource(R.string.concluir_viagem))
        }
    }
    MensagemErro(estado.erroConcluir)
}

/**
 * O que o formulário precisa de saber do ecrã que o mostra (criação ou gestão).
 *
 * @property erros mensagem por campo, junto de cada campo.
 * @property erro erro da API, por cima dos botões.
 * @property aGuardar troca o texto do botão pelo «em curso».
 * @property ativo falso enquanto há uma operação em curso (guardar, indisponibilizar, concluir).
 * @property ocupados lugares já ocupados (só na gestão), para a ajuda «De N a 8.».
 * @property aSimular «Ver nova rota» em curso (só na gestão).
 */
private data class SituacaoFormulario(
    val erros: Map<String, String>,
    val erro: String?,
    val aGuardar: Boolean,
    val ativo: Boolean,
    val ocupados: Int = 0,
    val aSimular: Boolean = false
)

/**
 * Formulário partilhado pela criação e pela gestão (RF-F002-16). Com `simular` (só na gestão)
 * mostra «Ver nova rota»; `locaisMudaram` corre a cada alteração da origem ou do destino.
 */
@Composable private fun FormularioViagem(
    inicial: CamposViagem,
    situacao: SituacaoFormulario,
    textoSubmeter: String,
    textoEmCurso: String,
    submeter: (CamposViagem) -> Unit,
    cancelar: () -> Unit,
    simular: ((CamposViagem) -> Unit)? = null,
    locaisMudaram: () -> Unit = {}
) {
    var origem by rememberSaveable { mutableStateOf(inicial.origem) }
    var destino by rememberSaveable { mutableStateOf(inicial.destino) }
    var data by rememberSaveable { mutableStateOf(inicial.data) }
    var hora by rememberSaveable { mutableStateOf(inicial.hora) }
    var lugares by rememberSaveable { mutableStateOf(inicial.lugares) }
    val erros = situacao.erros
    val ativo = situacao.ativo
    CampoTexto(origem, {
        origem = it
        locaisMudaram()
    }, stringResource(R.string.origem), "viagem-origem", ativo, erros["origem"])
    CampoTexto(destino, {
        destino = it
        locaisMudaram()
    }, stringResource(R.string.destino), "viagem-destino", ativo, erros["destino"])
    CampoTexto(
        data,
        { data = it },
        stringResource(R.string.data),
        "viagem-data",
        ativo,
        erros["data"],
        ajuda = stringResource(R.string.ajuda_data)
    )
    SeletorData(data, ativo) { data = it }
    CampoTexto(
        hora,
        { hora = it },
        stringResource(R.string.hora),
        "viagem-hora",
        ativo,
        erros["hora"],
        ajuda = stringResource(R.string.ajuda_hora)
    )
    SeletorHora(hora, ativo) { hora = it }
    CampoTexto(
        lugares,
        { lugares = it },
        stringResource(R.string.lugares_oferecidos),
        "viagem-lugares",
        ativo,
        erros["lugares"],
        KeyboardType.Number,
        ajuda = stringResource(
            R.string.ajuda_lugares,
            maxOf(ValidacaoFormularios.MIN_LUGARES, situacao.ocupados),
            ValidacaoFormularios.MAX_LUGARES
        )
    )
    MensagemErro(situacao.erro)
    // Um por baixo do outro: com texto grande o «Cancelar» nunca fica sem espaço (RC22-03).
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { submeter(CamposViagem(origem, destino, data, hora, lugares)) },
            enabled = ativo,
            modifier = Modifier.testTag("viagem-guardar")
        ) {
            Text(if (situacao.aGuardar) textoEmCurso else textoSubmeter)
        }
        TextButton(onClick = cancelar, enabled = ativo) {
            Text(stringResource(R.string.cancelar))
        }
    }
    if (simular != null) {
        // Os mapas só se chamam quando o condutor pede, nunca ao escrever.
        TextButton(
            onClick = { simular(CamposViagem(origem, destino, data, hora, lugares)) },
            enabled = ativo && !situacao.aSimular,
            modifier = Modifier.testTag("viagem-simular")
        ) {
            val texto = if (situacao.aSimular) R.string.a_calcular_rota else R.string.ver_nova_rota
            Text(stringResource(texto))
        }
    }
}

// Abre o calendário com a data atual do campo e devolve a escolha confirmada no formato do formulário.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeletorData(valor: String, ativo: Boolean, escolher: (String) -> Unit) {
    var aberto by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { aberto = true }, enabled = ativo) {
        Text(stringResource(R.string.escolher_data))
    }
    if (!aberto) return
    val calendario = rememberDatePickerState(
        initialSelectedDateMillis = DataHoraFormatter.paraCalendario(valor)
    )
    DatePickerDialog(
        onDismissRequest = { aberto = false },
        confirmButton = {
            TextButton(onClick = {
                calendario.selectedDateMillis?.let {
                    escolher(DataHoraFormatter.dataDoCalendario(it))
                }
                aberto = false
            }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = { aberto = false }) { Text(stringResource(R.string.cancelar)) }
        }
    ) { DatePicker(state = calendario) }
}

// Abre o seletor de hora com o valor atual, quando válido, e entrega a hora confirmada ao formulário.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeletorHora(valor: String, ativo: Boolean, escolher: (String) -> Unit) {
    var aberto by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { aberto = true }, enabled = ativo) {
        Text(stringResource(R.string.escolher_hora))
    }
    if (!aberto) return
    val atual = DataHoraFormatter.lerHora(valor)
    val relogio = rememberTimePickerState(
        initialHour = atual?.hour ?: 0,
        initialMinute = atual?.minute ?: 0,
        is24Hour = true
    )
    AlertDialog(
        onDismissRequest = { aberto = false },
        confirmButton = {
            TextButton(onClick = {
                escolher(DataHoraFormatter.hora(relogio.hour, relogio.minute))
                aberto = false
            }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = { aberto = false }) { Text(stringResource(R.string.cancelar)) }
        },
        text = { TimeInput(state = relogio) }
    )
}
