package com.example.longintervalcamera

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.example.longintervalcamera.logging.LogRow
import com.example.longintervalcamera.storage.ImageStorageManager
import com.example.longintervalcamera.ui.AppTheme
import com.example.longintervalcamera.ui.FileIntents
import com.example.longintervalcamera.ui.Formats
import com.example.longintervalcamera.ui.ImageLoader
import com.example.longintervalcamera.ui.SessionText
import com.example.longintervalcamera.ui.column
import com.example.longintervalcamera.ui.dp
import com.example.longintervalcamera.ui.evenRow
import com.example.longintervalcamera.ui.heading
import com.example.longintervalcamera.ui.padForSystemBars
import com.example.longintervalcamera.ui.secondaryButton
import com.example.longintervalcamera.ui.showIf
import com.example.longintervalcamera.ui.text
import com.example.longintervalcamera.util.TimeUtils
import java.io.File

/** Capture log of one session, newest first. */
class LogActivity : Activity() {
    private lateinit var storageManager: ImageStorageManager
    private lateinit var background: ImageLoader
    private lateinit var sessionId: String
    private lateinit var missedOnly: CheckBox
    private lateinit var shareButton: View
    private lateinit var empty: TextView

    private var allRows: List<LogRow> = emptyList()
    private var rows: List<LogRow> = emptyList()
    private val adapter = LogAdapter()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppTheme.attach(this, newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storageManager = ImageStorageManager(this)
        background = ImageLoader(this)
        sessionId = intent.getStringExtra(EXTRA_SESSION_ID).orEmpty()
        setContentView(buildContent())
        missedOnly.isChecked = savedInstanceState?.getBoolean(KEY_MISSED_ONLY) == true
    }

    override fun onResume() {
        super.onResume()
        background.run(
            work = { LogRow.parseNewestFirst(storageManager.readLogText(sessionId).orEmpty()) }
        ) { loaded ->
            allRows = loaded
            showRows()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_MISSED_ONLY, missedOnly.isChecked)
    }

    override fun onDestroy() {
        background.close()
        super.onDestroy()
    }

    private fun buildContent(): View {
        missedOnly = CheckBox(this).apply {
            setText(R.string.log_missed_only)
            textSize = 15f
            minHeight = dp(48)
            setOnCheckedChangeListener { _, _ -> showRows() }
        }
        shareButton = secondaryButton(getString(R.string.log_share), ::shareLog)
        empty = text(color = R.color.text_secondary).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        return column().apply {
            addView(column().apply {
                setPadding(dp(16), dp(12), dp(16), dp(4))
                addView(heading(getString(R.string.log_title)))
                addView(text(sessionId, 12f, R.color.text_secondary))
                addView(evenRow(missedOnly, shareButton))
            })
            addView(
                FrameLayout(this@LogActivity).apply {
                    addView(
                        ListView(this@LogActivity).apply { adapter = this@LogActivity.adapter },
                        FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
                    )
                    addView(empty, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))
                },
                LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
            )
            padForSystemBars()
        }
    }

    private fun showRows() {
        rows = if (missedOnly.isChecked) allRows.filter { it.isMissedCapture } else allRows
        empty.text = getString(if (allRows.isEmpty()) R.string.no_log else R.string.log_no_missed)
        empty.showIf(rows.isEmpty())
        shareButton.isEnabled = allRows.isNotEmpty()
        adapter.notifyDataSetChanged()
    }

    private fun shareLog() {
        background.run(
            work = {
                // The log may be split between shared storage and the app's fallback copy.
                storageManager.readLogText(sessionId)?.let { text ->
                    val file = File(File(cacheDir, SHARED_DIRECTORY), "${sessionId}_capture_log.csv")
                    runCatching {
                        file.parentFile?.mkdirs()
                        file.writeText(text)
                        file
                    }.getOrNull()
                }
            }
        ) { file -> file?.let { FileIntents.shareCsv(this, it) } }
    }

    private inner class LogAdapter : BaseAdapter() {
        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): LogRow = rows[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun isEnabled(position: Int): Boolean = false
        override fun areAllItemsEnabled(): Boolean = false

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView as? RowView ?: RowView()
            view.bind(rows[position])
            return view
        }
    }

    private inner class RowView : LinearLayout(this@LogActivity) {
        private val result = text(size = 15f, bold = true)
        private val detail = text(size = 13f, color = R.color.text_secondary)

        init {
            orientation = VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            addView(result)
            addView(detail)
        }

        fun bind(row: LogRow) {
            result.text = SessionText.result(context, row.result)
            result.setTextColor(getColor(if (row.isMissedCapture) R.color.warning else R.color.text_primary))
            val error = listOf(row.errorType, row.errorMessage).filter { it.isNotBlank() }.joinToString(": ")
            detail.text = listOfNotNull(
                getString(R.string.log_row_actual, displayTime(row.actualTime)),
                getString(R.string.log_row_scheduled, displayTime(row.scheduledTime)),
                row.filePath.substringAfterLast('/').takeIf { it.isNotBlank() }
                    ?.let { getString(R.string.log_row_image, it) },
                getString(
                    R.string.log_row_battery_storage,
                    row.batteryPercent.ifBlank { "-" },
                    row.freeSpaceBytes?.let { Formats.bytes(it) } ?: "-"
                ),
                error.takeIf { it.isNotBlank() }?.let { getString(R.string.log_row_error, it) }
            ).joinToString("\n")
        }

        private fun displayTime(csvTime: String): String =
            TimeUtils.formatDisplay(TimeUtils.parseCsv(csvTime), showSeconds = true)
    }

    companion object {
        private const val EXTRA_SESSION_ID = "session_id"
        private const val KEY_MISSED_ONLY = "missed_only"
        private const val SHARED_DIRECTORY = "shared"

        fun intent(context: Context, sessionId: String): Intent =
            Intent(context, LogActivity::class.java).putExtra(EXTRA_SESSION_ID, sessionId)
    }
}
