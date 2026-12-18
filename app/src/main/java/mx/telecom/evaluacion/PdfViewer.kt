package mx.telecom.evaluacion

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class PreviewPage(val bitmap: Bitmap, val total: Int)

@Composable
internal fun PdfViewer(app: MainActivity, file: StoredFile, close: () -> Unit) {
    var page by remember(file.uri) { mutableIntStateOf(0) }
    var actionMessage by remember(file.uri) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val preview by produceState<Result<PreviewPage>?>(null, file.uri, page) {
        value = null
        value = withContext(Dispatchers.IO) {
            runCatching {
                val fd = app.contentResolver.openFileDescriptor(file.uri, "r")
                    ?: error("El archivo ya no está disponible.")
                fd.use { descriptor ->
                    PdfRenderer(descriptor).use { renderer ->
                        renderer.openPage(page).use { sheet ->
                            val bitmap = Bitmap.createBitmap(1200, (1200L * sheet.height / sheet.width).toInt(),
                                Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            sheet.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            PreviewPage(bitmap, renderer.pageCount)
                        }
                    }
                }
            }
        }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Carbon).safeDrawingPadding().padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Body(file.name, Modifier.weight(1f), color = Ink)
                TextButton(close) { Text("Cerrar") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ actionMessage = app.sharePdf(file, email = false) }) { Text("WhatsApp") }
                TextButton({ actionMessage = app.printPdf(file) }) { Text("Imprimir") }
                TextButton({ actionMessage = app.sharePdf(file, email = true) }) { Text("Correo") }
            }
            actionMessage?.let { Body(it, color = Red) }
            val result = preview
            val shown = result?.getOrNull()
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                when {
                    shown != null -> Image(shown.bitmap.asImageBitmap(), "Página ${page + 1} del PDF",
                        Modifier.fillMaxWidth())
                    result == null -> Body("Abriendo PDF…")
                    else -> Action("Abrir con otra aplicación", { app.openExternal(file) }, Modifier.fillMaxWidth())
                }
            }
            if (shown != null) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ preview?.getOrNull()?.let { page-- } }, enabled = page > 0) { Text("Anterior") }
                    Body("${page + 1} / ${shown.total}")
                    TextButton({ page++ }, enabled = page + 1 < shown.total) { Text("Siguiente") }
                }
            }
        }
    }
}
