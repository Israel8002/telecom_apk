package mx.telecom.evaluacion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val Carbon = Color(0xFF0E0F11)
internal val Panel = Color(0xFF17191C)
internal val Border = Color(0xFF2C3233)
internal val Ink = Color(0xFFF4F6F5)
internal val Muted = Color(0xFFAEB8B5)
internal val Green = Color(0xFF83E7AC)
internal val GreenInk = Color(0xFF092819)
internal val GreenPanel = Color(0xFF142B21)
internal val Amber = Color(0xFFF1C675)
internal val Red = Color(0xFFFFB4AB)
internal val Tile = RoundedCornerShape(14.dp)
private val ButtonShape = RoundedCornerShape(10.dp)

@Composable
internal fun TelecomTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Green, onPrimary = GreenInk, surface = Panel, background = Carbon,
        onSurface = Ink, onBackground = Ink, onSurfaceVariant = Muted, outline = Border,
        primaryContainer = GreenPanel, onPrimaryContainer = Green, secondary = Green,
        secondaryContainer = GreenPanel, onSecondaryContainer = Green, inverseSurface = GreenPanel,
        inverseOnSurface = Green, error = Red
    ), content = content)
}

@Composable
internal fun Title(value: String, modifier: Modifier = Modifier) =
    Text(value, modifier, color = Ink, fontSize = 34.sp, lineHeight = 38.sp,
        fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)

@Composable
internal fun Heading(value: String, modifier: Modifier = Modifier) =
    Text(value, modifier, color = Ink, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp)

@Composable
internal fun Body(value: String, modifier: Modifier = Modifier, color: Color = Muted) =
    Text(value, modifier, color = color, fontSize = 15.sp, lineHeight = 22.sp)

@Composable
internal fun Label(value: String, modifier: Modifier = Modifier, color: Color = Muted) =
    Text(value, modifier, color = color, fontFamily = FontFamily.Monospace,
        fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.7.sp, fontWeight = FontWeight.Medium)

@Composable
internal fun Boxed(
    modifier: Modifier = Modifier, highlighted: Boolean = false, content: @Composable ColumnScope.() -> Unit
) {
    Surface(modifier.fillMaxWidth(), shape = Tile, color = if (highlighted) GreenPanel else Panel,
        border = BorderStroke(1.dp, if (highlighted) Green.copy(alpha = 0.25f) else Border)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
internal fun Action(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false,
    enabled: Boolean = true
) {
    val size = modifier.heightIn(min = 50.dp)
    if (primary) {
        Button(onClick, size, enabled, shape = ButtonShape,
            colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = GreenInk)) {
            Text(text, fontWeight = FontWeight.Bold)
        }
    } else {
        OutlinedButton(onClick, size, enabled, shape = ButtonShape, border = BorderStroke(1.dp, Border),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)) {
            Text(text, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun ListItem(title: String, detail: String, onClick: () -> Unit, enabled: Boolean = true) {
    Surface(Modifier.fillMaxWidth(), shape = ButtonShape, color = Panel, border = BorderStroke(1.dp, Border)) {
        Row(Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (detail.isNotEmpty()) Body(detail)
            }
            Text("›", Modifier.padding(start = 12.dp), color = Green, fontSize = 23.sp)
        }
    }
}

@Composable
internal fun RackIcon(modifier: Modifier = Modifier) {
    Canvas(modifier.size(78.dp)) {
        val w = size.width
        val h = size.height
        val line = Green.copy(alpha = 0.38f)
        drawRoundRect(line, Offset(w * .08f, h * .09f), Size(w * .84f, h * .82f),
            CornerRadius(w * .09f), style = Stroke(width = 1.dp.toPx()))
        repeat(3) { row ->
            val y = h * (.19f + row * .21f)
            drawRoundRect(line, Offset(w * .16f, y), Size(w * .68f, h * .16f),
                CornerRadius(w * .035f), style = Stroke(width = 1.dp.toPx()))
            drawCircle(Green, radius = w * .025f, center = Offset(w * .24f, y + h * .08f))
            repeat(4) { port ->
                drawRoundRect(line, Offset(w * (.38f + port * .10f), y + h * .055f),
                    Size(w * .065f, h * .052f), CornerRadius(w * .01f))
            }
        }
    }
}

@Composable
internal fun StepStrip(total: Int, current: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(total) { index ->
            Box(Modifier.weight(1f).height(4.dp).background(
                when {
                    index == current -> Green
                    index < current -> Green.copy(alpha = .43f)
                    else -> Border
                }, RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
internal fun MissingCatalog() {
    Column(Modifier.fillMaxWidth().padding(top = 80.dp, start = 24.dp, end = 24.dp)) {
        Title("Telecom")
        Spacer(Modifier.height(12.dp))
        Body("El catálogo operativo falta o no se puede leer. Importa el catálogo y vuelve a compilar.")
    }
}
