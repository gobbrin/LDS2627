package pt.ipca.g15.campuscarpool.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** Coluna com deslocamento, para os formulários continuarem acessíveis com o teclado aberto. */
@Composable fun EcraDeslocavel(conteudo: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = conteudo
    )
}

/**
 * Título de um ecrã, marcado como cabeçalho para os leitores de ecrã: com o TalkBack, a navegação
 * por cabeçalhos chega a ele (RC21-01).
 */
@Composable fun Titulo(texto: String) {
    Text(
        texto,
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineLarge
    )
}

/**
 * Subtítulo de uma secção dentro de um ecrã (por exemplo «Ligações externas» ou «Alterar dados»),
 * também marcado como cabeçalho para o TalkBack, como o [Titulo] (RC21-01). Mantém o tamanho
 * mais pequeno de cada sítio: recebe o texto e o estilo (por omissão `titleMedium`).
 */
@Composable
fun Subtitulo(texto: String, estilo: TextStyle = MaterialTheme.typography.titleMedium) {
    Text(
        texto,
        Modifier.semantics { heading() },
        style = estilo
    )
}

/** Mensagem de erro junto do formulário, anunciada de imediato pelos leitores de ecrã. */
@Composable fun MensagemErro(texto: String?) {
    if (texto != null) {
        Text(
            texto,
            Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            color = MaterialTheme.colorScheme.error
        )
    }
}

/**
 * Campo de texto com etiqueta, `testTag`, erro por baixo e ajuda opcional. O erro é uma região
 * viva educada: quando aparece, o TalkBack lê-o sem o utilizador ter de procurar o campo (RC21-02).
 */
@Composable fun CampoTexto(
    valor: String,
    aoMudar: (String) -> Unit,
    rotulo: String,
    etiqueta: String,
    ativo: Boolean,
    erro: String? = null,
    teclado: KeyboardType = KeyboardType.Text,
    oculto: Boolean = false,
    ajuda: String? = null
) {
    var visivel by remember { mutableStateOf(false) }
    OutlinedTextField(
        valor,
        aoMudar,
        Modifier.fillMaxWidth().testTag(etiqueta),
        label = { Text(rotulo) },
        singleLine = true,
        enabled = ativo,
        isError = erro != null,
        supportingText = when {
            erro != null -> {
                { Text(erro, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            }
            ajuda != null -> {
                { Text(ajuda) }
            }
            else -> null
        },
        visualTransformation =
        if (oculto && !visivel) PasswordVisualTransformation() else VisualTransformation.None,
        shape = MaterialTheme.shapes.small,
        trailingIcon = if (oculto) {
            {
                TextButton(onClick = { visivel = !visivel }, enabled = ativo) {
                    Text(if (visivel) "Ocultar" else "Mostrar")
                }
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = teclado)
    )
}

/**
 * Cinzento do texto secundário (tipo do ponto na lista dos pontos, locais de um pedido fechado),
 * o mesmo do web (`#5c6f63`, `.ponto-tipo` e `.pedido-fechado`). Contraste de cerca de 5:1 sobre o
 * fundo claro das páginas (5,4:1 sobre branco); não usar dentro de um `Card` (fundo mais escuro).
 */
val CINZENTO_TEXTO: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

/** Cinzento da linha e dos nós de um pedido rejeitado ou cancelado, como no web (`#9aa89d`). */
val CINZENTO_LINHA: Color
    @Composable get() = MaterialTheme.colorScheme.outline

/**
 * Desenho A («Linha»): a origem e o destino de uma viagem numa linha vertical com dois nós, a
 * origem em cima (nó vazio) e o destino em baixo (nó cheio), como o `LinhaViagemComponent` do
 * web. Usa-se no detalhe sem serviço de mapas (decisão d), na pesquisa e em «Os meus pedidos».
 * Recebe a `origem` e o `destino` (texto) e, em `apagada`, se a viagem deve aparecer a cinzento
 * (pedido rejeitado ou cancelado, como o `.pedido-fechado` do web): a linha e os nós a cinzento
 * claro e os locais a [CINZENTO_TEXTO], sem transparência, para o texto manter o contraste.
 * A linha e os nós são só desenho; o TalkBack lê «Origem: Porto, destino: Braga», o mesmo texto
 * escondido do web.
 */
@Composable fun LinhaComDoisNos(origem: String, destino: String, apagada: Boolean = false) {
    val cor = if (apagada) CINZENTO_LINHA else MaterialTheme.colorScheme.primary
    // Sem `apagada`, os locais ficam com a cor normal do texto (Unspecified = a do tema).
    val corDosLocais = if (apagada) CINZENTO_TEXTO else Color.Unspecified
    Row(
        // A altura mínima dos textos dá à coluna dos nós a mesma altura, para a linha os ligar.
        Modifier.height(IntrinsicSize.Min).semantics(mergeDescendants = true) {
            contentDescription = "Origem: $origem, destino: $destino"
        },
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Coluna dos nós: nó vazio, traço que ocupa o espaço que sobra e nó cheio.
        Column(
            Modifier.fillMaxHeight().padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(12.dp).border(2.dp, cor, CircleShape))
            Box(Modifier.width(2.dp).weight(1f).background(cor))
            Box(Modifier.size(12.dp).background(cor, CircleShape))
        }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(origem, color = corDosLocais, fontWeight = FontWeight.SemiBold)
            Text(destino, color = corDosLocais, fontWeight = FontWeight.SemiBold)
        }
    }
}
