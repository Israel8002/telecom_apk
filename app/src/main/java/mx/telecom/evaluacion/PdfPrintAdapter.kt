package mx.telecom.evaluacion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import java.io.OutputStream
import java.util.concurrent.Executors

internal class PdfPrintAdapter(
    private val context: Context,
    private val file: StoredFile
) : PrintDocumentAdapter() {
    private val worker = Executors.newSingleThreadExecutor()
    private var pageCount = 0

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        worker.execute {
            try {
                cancellationSignal.throwIfCanceled()
                renderer().use { pageCount = it.pageCount }
                cancellationSignal.throwIfCanceled()
                val info = PrintDocumentInfo.Builder(file.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(pageCount).build()
                callback.onLayoutFinished(info, oldAttributes != newAttributes)
            } catch (failure: Exception) {
                if (cancellationSignal.isCanceled) callback.onLayoutCancelled()
                else callback.onLayoutFailed(failure.message ?: "No se pudo preparar el PDF.")
            }
        }
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal,
        callback: WriteResultCallback
    ) {
        worker.execute {
            try {
                val selected = (0 until pageCount).filter { index ->
                    pages.any { index in it.start..it.end }
                }
                check(selected.isNotEmpty()) { "Selecciona al menos una página." }
                ParcelFileDescriptor.AutoCloseOutputStream(destination).use { output ->
                    cancellationSignal.throwIfCanceled()
                    if (selected.size == pageCount) {
                        val input = context.contentResolver.openInputStream(file.uri)
                            ?: error("No se pudo abrir el PDF.")
                        input.use {
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                cancellationSignal.throwIfCanceled()
                                val count = it.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                            }
                        }
                    } else {
                        writeSelected(selected, output, cancellationSignal)
                    }
                }
                cancellationSignal.throwIfCanceled()
                callback.onWriteFinished(if (selected.size == pageCount) arrayOf(PageRange.ALL_PAGES)
                    else pages.toList().toTypedArray())
            } catch (failure: Exception) {
                runCatching { destination.close() }
                if (cancellationSignal.isCanceled) callback.onWriteCancelled()
                else callback.onWriteFailed(failure.message ?: "No se pudo preparar la impresión.")
            }
        }
    }

    private fun renderer(): PdfRenderer {
        val descriptor = context.contentResolver.openFileDescriptor(file.uri, "r")
            ?: error("El archivo PDF ya no está disponible.")
        return try {
            PdfRenderer(descriptor)
        } catch (failure: Exception) {
            descriptor.close()
            throw failure
        }
    }

    private fun writeSelected(selected: List<Int>, output: OutputStream, signal: CancellationSignal) {
        val document = PdfDocument()
        try {
            renderer().use { renderer ->
                selected.forEachIndexed { index, number ->
                    signal.throwIfCanceled()
                    renderer.openPage(number).use { original ->
                        val bitmap = Bitmap.createBitmap(original.width * 3, original.height * 3,
                            Bitmap.Config.ARGB_8888)
                        try {
                            bitmap.eraseColor(Color.WHITE)
                            original.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            val page = document.startPage(PdfDocument.PageInfo.Builder(
                                original.width, original.height, index + 1).create())
                            try {
                                page.canvas.drawBitmap(bitmap, null, RectF(0f, 0f, original.width.toFloat(),
                                    original.height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                            } finally {
                                document.finishPage(page)
                            }
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
            }
            signal.throwIfCanceled()
            document.writeTo(output)
        } finally {
            document.close()
        }
    }

    override fun onFinish() {
        worker.shutdown()
    }
}
