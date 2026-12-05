package pt.ipca.g15.campuscarpool.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Claro = lightColorScheme(
    primary = Color(0xFF006B54),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD0F5E6),
    onPrimaryContainer = Color(0xFF002D22),
    secondary = Color(0xFF315D80),
    secondaryContainer = Color(0xFFD8E9FC),
    onSecondaryContainer = Color(0xFF102E48),
    background = Color(0xFFF3F7F5),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF172621),
    surfaceVariant = Color(0xFFE0EAE5),
    onSurfaceVariant = Color(0xFF40554B)
)
private val Escuro = darkColorScheme(
    primary = Color(0xFF80D9BB),
    onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF07503F),
    onPrimaryContainer = Color(0xFFD0F5E6),
    secondary = Color(0xFFA8C9EC),
    secondaryContainer = Color(0xFF254965),
    onSecondaryContainer = Color(0xFFD8E9FC),
    background = Color(0xFF101D19),
    surface = Color(0xFF192923),
    onSurface = Color(0xFFE4F1EB),
    surfaceVariant = Color(0xFF31443B),
    onSurfaceVariant = Color(0xFFB8CDC2)
)

@Composable
fun CampusTheme(escuro: Boolean = isSystemInDarkTheme(), conteudo: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = if (escuro) Escuro else Claro,
        typography = base.copy(
            headlineLarge = base.headlineLarge.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1).sp
            ),
            headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold)
        ),
        shapes = Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(28.dp)
        ),
        content = conteudo
    )
}

@Composable
fun CartaoCampus(modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = conteudo
        )
    }
}

@Composable
fun AvatarCampus(nome: String) {
    Surface(
        modifier = Modifier.size(48.dp).clearAndSetSemantics {},
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val iniciais = nome.trim().split(" ").filter { it.isNotBlank() }.take(2)
                .joinToString("") { it.take(1).uppercase() }
            Text(iniciais, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun PercursoCampus(origem: String, destino: String) {
    LinhaComDoisNos(origem, destino)
}

@Composable
fun EtiquetaCampus(texto: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            texto,
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelMedium
        )
    }
}
