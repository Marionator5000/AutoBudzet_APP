package pl.autobudzet.app.report

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.autobudzet.app.R
import pl.autobudzet.core.Dates
import pl.autobudzet.core.SaleReport

private const val PDF = "application/pdf"

/** Raporty leżą w pamięci podręcznej aplikacji. Inna aplikacja czyta tylko ten plik, który właściciel jej poda. */
class ReportFiles(private val context: Context) {
    private val folder = File(context.cacheDir, "raport")

    /** Null, gdy pliku nie udało się zapisać, na przykład przy pełnej pamięci. */
    suspend fun write(report: SaleReport): Uri? = withContext(Dispatchers.IO) {
        try {
            // Wczorajszy raport mógł jeszcze wczoraj wysyłać się na Dysk, a dziś nie jest już potrzebny
            folder.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - Duration.ofDays(1).toMillis() }?.forEach { it.deleteRecursively() }
            val file = File(folder, "${System.currentTimeMillis()}/${reportName(report)}")
            file.parentFile!!.mkdirs()
            val pages = ReportPages(report, ResourcesCompat.getFont(context, R.font.inter))
            val document = PdfDocument()
            try {
                repeat(pages.count) { i ->
                    val page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, i + 1).create())
                    pages.draw(i, page.canvas)
                    document.finishPage(page)
                }
                // PDF pisany prosto do pliku nie mówi, że zabrakło miejsca, i zostawia go uciętego
                file.writeBytes(ByteArrayOutputStream().also(document::writeTo).toByteArray())
            } finally {
                document.close()
            }
            FileProvider.getUriForFile(context, "${context.packageName}.pliki", file)
        } catch (_: IOException) {
            null
        }
    }
}

/** „Historia auta – Marka Model, 2019 – 30.12.2026.pdf”, bez znaków, których nie przyjmie komputer. */
fun reportName(report: SaleReport): String {
    val title = report.title.map { if (it.isLetterOrDigit() || it in " ,.-") it else ' ' }.joinToString("").replace(Regex(" +"), " ").trim().take(60)
    return listOf("Historia auta", title, Dates.full(report.made)).filter { it.isNotEmpty() }.joinToString(" – ") + ".pdf"
}

fun viewReport(uri: Uri): Intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, PDF).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

fun sendReport(uri: Uri): Intent = Intent.createChooser(
    // Bez ClipData podgląd w oknie wyboru nie dostałby zgody na odczyt pliku
    Intent(Intent.ACTION_SEND).setType(PDF).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, uri) }, null,
)
