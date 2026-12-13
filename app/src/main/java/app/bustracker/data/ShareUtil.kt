package app.bustracker.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ShareUtil {
    private fun dir(ctx: Context) = File(ctx.cacheDir, "exports").apply { mkdirs() }

    fun zipBytes(files: List<CsvFile>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zip ->
            files.forEach {
                zip.putNextEntry(ZipEntry(it.name))
                zip.write(it.content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    /** Shares CSV files, or a single ZIP of them when [zipName] is given. Local data is never touched. */
    fun share(ctx: Context, files: List<CsvFile>, zipName: String? = null, subject: String = "Bus data") {
        val d = dir(ctx)
        d.listFiles()?.forEach { it.delete() }
        val out: List<File>
        val mime: String
        if (zipName != null) {
            out = listOf(File(d, zipName).also { it.writeBytes(zipBytes(files)) })
            mime = "application/zip"
        } else {
            out = files.map { f -> File(d, f.name).also { it.writeText(f.content, Charsets.UTF_8) } }
            mime = "text/csv"
        }
        val uris = out.map { FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", it) }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.type = mime
        intent.putExtra(Intent.EXTRA_SUBJECT, subject)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val clip = ClipData.newRawUri(null, uris[0])
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        intent.clipData = clip
        ctx.startActivity(Intent.createChooser(intent, "Send / Share"))
    }
}
