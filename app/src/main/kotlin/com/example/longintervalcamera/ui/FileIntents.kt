package com.example.longintervalcamera.ui

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.longintervalcamera.R
import com.example.longintervalcamera.storage.StoredFile
import java.io.File

/** Hands files to other apps. */
object FileIntents {
    private const val GOOGLE_PHOTOS_PACKAGE = "com.google.android.apps.photos"

    fun openImage(activity: Activity, file: StoredFile) {
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uriOf(activity, file), "image/jpeg")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { activity.startActivity(Intent(view).setPackage(GOOGLE_PHOTOS_PACKAGE)) }
            .recoverCatching { activity.startActivity(view) }
            .onFailure { toast(activity, R.string.no_image_app) }
    }

    fun shareImages(activity: Activity, files: List<StoredFile>) =
        share(activity, files.map { uriOf(activity, it) }, "image/jpeg")

    fun shareCsv(activity: Activity, file: File) = share(activity, listOf(providerUri(activity, file)), "text/csv")

    private fun share(activity: Activity, uris: List<Uri>, type: String) {
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.type = type
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The chooser only passes the read permission on for URIs in the clip data.
        intent.clipData = ClipData.newRawUri("", uris.first()).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        runCatching { activity.startActivity(Intent.createChooser(intent, null)) }
            .onFailure { toast(activity, R.string.share_failed) }
    }

    private fun uriOf(activity: Activity, file: StoredFile): Uri = file.uri ?: providerUri(activity, file.file)

    private fun providerUri(activity: Activity, file: File): Uri =
        FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)

    private fun toast(activity: Activity, message: Int) =
        Toast.makeText(activity, activity.getString(message), Toast.LENGTH_LONG).show()
}
