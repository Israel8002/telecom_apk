package mx.telecom.evaluacion

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class PreviewPage(val bitmap: Bitmap, val total: Int)

@Composable
internal fun PdfViewer(app: MainActivity, file: StoredFile, close: () -> Unit) {
    BackHandler(onBack = close)
    var page by remember(file.uri) { mutableIntStateOf(0) }
    var totalPages by remember(file.uri) { mutableIntStateOf(0) }
    var actionMessage by remember(file.uri) { mutableStateOf<String?>(null) }
    val scrollState = rememberScrollState()
    LaunchedEffect(file.uri, page) {
        scrollState.scrollTo(0)
    }
    val preview by produceState<Result<PreviewPage>?>(null, file.uri, page) {
        value = null
        value = withContext(Dispatchers.IO) {
            runCatching {
                val fd = app.contentResolver.openFileDescriptor(file.uri, "r")
                    ?: error("El archivo ya no está disponible.")
                fd.use { descriptor ->
                    PdfRenderer(descriptor).use { renderer ->
                        val count = renderer.pageCount
                        check(count > 0) { "El PDF no contiene páginas." }
                        val safePage = page.coerceIn(0, count - 1)
                        renderer.openPage(safePage).use { sheet ->
                            val bitmap = Bitmap.createBitmap(
                                1200,
                                (1200L * sheet.height / sheet.width).toInt().coerceAtLeast(1),
                                Bitmap.Config.ARGB_8888
                            )
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            sheet.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            PreviewPage(bitmap, count)
                        }
                    }
                }
            }
        }
    }
    preview?.getOrNull()?.let { totalPages = it.total }
    val result = preview
    val shown = result?.getOrNull()
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Carbon,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = Panel, modifier = Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            file.name,
                            modifier = Modifier.weight(1f),
                            color = Ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        TextButton(close) { Text("Cerrar") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton({ actionMessage = app.sharePdf(file, email = false) }) { Text("WhatsApp") }
                        TextButton({ actionMessage = app.printPdf(file) }) { Text("Imprimir") }
                        TextButton({ actionMessage = app.sharePdf(file, email = true) }) { Text("Correo") }
                    }
                    actionMessage?.let { Body(it, color = Red) }
                    HorizontalDivider(color = Border)
                }
            }
        },
        bottomBar = {
            if (totalPages > 0) {
                Surface(color = Panel, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                        HorizontalDivider(color = Border)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 64.dp)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { if (page > 0) page-- },
                                enabled = page > 0 && shown != null,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (page > 0 && shown != null) Green else Border
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = Green,
                                    disabledContentColor = Muted.copy(alpha = 0.5f)
                                )
                            ) {
                                Text("‹ Anterior", fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                            Text(
                                "${page + 1} / $totalPages",
                                color = Ink,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(min = 54.dp)
                            )
                            OutlinedButton(
                                onClick = { if (page + 1 < totalPages) page++ },
                                enabled = page + 1 < totalPages && shown != null,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (page + 1 < totalPages && shown != null) Green else Border
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = Green,
                                    disabledContentColor = Muted.copy(alpha = 0.5f)
                                )
                            ) {
                                Text("Siguiente ›", fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            Modifier.fillMaxSize().padding(innerPadding).background(Carbon)
                .verticalScroll(scrollState)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            when {
                shown != null -> Image(
                    shown.bitmap.asImageBitmap(),
                    "Página ${page + 1} del PDF",
                    Modifier.fillMaxWidth(),
                    contentScale = ContentScale.FillWidth
                )
                result == null -> Body("Abriendo PDF…")
                else -> Action("Abrir con otra aplicación", { app.openExternal(file) }, Modifier.fillMaxWidth())
            }
        }
    }
}
