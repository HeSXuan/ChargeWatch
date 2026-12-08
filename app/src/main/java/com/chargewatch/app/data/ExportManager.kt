package com.chargewatch.app.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.chargewatch.app.R
import com.chargewatch.app.core.export.CsvExporter
import com.chargewatch.app.core.format.Fmt
import com.chargewatch.app.core.model.ChargingSession
import com.chargewatch.app.core.model.DischargeSession
import java.io.File

/** CSV 导出、系统分享、保存到下载目录。 */
class ExportManager(
    private val context: Context,
    private val store: SessionStore,
    private val dischargeStore: DischargeStore,
) {

    fun exportAllCsv(sessions: List<ChargingSession>): File {
        val content = CsvExporter.sessionsToCsv(sessions)
        val file = File(store.cacheDir(), "ChargeWatch_全部充电记录_${Fmt.fileTimestamp(System.currentTimeMillis())}.csv")
        file.writeText(content)
        return file
    }

    fun exportSessionCsv(session: ChargingSession): File {
        val content = CsvExporter.sessionSamplesToCsv(session)
        val file = File(
            store.cacheDir(),
            "ChargeWatch_充电_${Fmt.fileTimestamp(session.startedAt)}_${session.id.take(6)}.csv",
        )
        file.writeText(content)
        return file
    }

    fun exportAllDischargeCsv(sessions: List<DischargeSession>): File {
        val content = CsvExporter.dischargeSessionsToCsv(sessions)
        val file = File(dischargeStore.cacheDir(), "ChargeWatch_全部放电记录_${Fmt.fileTimestamp(System.currentTimeMillis())}.csv")
        file.writeText(content)
        return file
    }

    fun exportDischargeCsv(session: DischargeSession): File {
        val content = CsvExporter.dischargeSamplesToCsv(session)
        val file = File(
            dischargeStore.cacheDir(),
            "ChargeWatch_放电_${Fmt.fileTimestamp(session.startedAt)}_${session.id.take(6)}.csv",
        )
        file.writeText(content)
        return file
    }

    fun shareCsv(file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "ChargeWatch 充电记录")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "分享充电记录").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    /**
     * 保存到系统“下载/ChargeWatch”目录（Android 10+）。
     * 低版本返回 null，调用方可改为系统分享。
     */
    fun saveCsvToDownloads(file: File, displayName: String): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return null
        }
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ChargeWatch")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { output ->
                file.inputStream().use { input -> input.copyTo(output) }
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } catch (_: Exception) {
            null
        }
    }

    fun shareText(text: String, subject: String = "ChargeWatch 充电记录") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_SUBJECT, subject)
        }
        context.startActivity(Intent.createChooser(intent, "分享").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    fun appName(): String = context.getString(R.string.app_name)
}
