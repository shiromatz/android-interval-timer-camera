package com.example.longintervalcamera

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.longintervalcamera.storage.ImageStorageManager
import com.example.longintervalcamera.storage.StoredFile
import com.example.longintervalcamera.ui.AppTheme
import com.example.longintervalcamera.ui.FileIntents
import com.example.longintervalcamera.ui.ImageLoader
import com.example.longintervalcamera.ui.column
import com.example.longintervalcamera.ui.dp
import com.example.longintervalcamera.ui.evenRow
import com.example.longintervalcamera.ui.heading
import com.example.longintervalcamera.ui.padForSystemBars
import com.example.longintervalcamera.ui.secondaryButton
import com.example.longintervalcamera.ui.showIf
import com.example.longintervalcamera.ui.text
import com.example.longintervalcamera.util.TimeUtils

/** Newest-first photo grid for one session. Sharing and deleting work on a selection. */
class FolderActivity : Activity() {
    private lateinit var storageManager: ImageStorageManager
    private lateinit var images: ImageLoader
    private lateinit var sessionId: String
    private lateinit var title: TextView
    private lateinit var path: TextView
    private lateinit var count: TextView
    private lateinit var empty: TextView
    private lateinit var selectButton: TextView
    private lateinit var selectionBar: View

    private var files: List<StoredFile> = emptyList()
    private val selected = mutableSetOf<String>()
    private var selecting = false
    private val adapter = PhotoAdapter()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppTheme.attach(this, newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storageManager = ImageStorageManager(this)
        images = ImageLoader(this)
        sessionId = savedInstanceState?.getString(EXTRA_SESSION_ID)
            ?: intent.getStringExtra(EXTRA_SESSION_ID).orEmpty()
        setContentView(buildContent())
        setSelecting(false)
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(EXTRA_SESSION_ID, sessionId)
    }

    override fun onDestroy() {
        images.close()
        super.onDestroy()
    }

    private fun buildContent(): View {
        title = heading("")
        path = text(size = 12f, color = R.color.text_secondary).apply { setTextIsSelectable(true) }
        count = text(size = 15f, bold = true)
        empty = text(getString(R.string.folder_no_files), color = R.color.text_secondary).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        selectButton = secondaryButton(getString(R.string.folder_select)) { setSelecting(!selecting) }
        val header = column().apply {
            setPadding(dp(16), dp(12), dp(16), dp(8))
            addView(title)
            addView(path)
            addView(count)
            addView(
                evenRow(
                    selectButton,
                    secondaryButton(getString(R.string.button_show_log)) {
                        startActivity(LogActivity.intent(this@FolderActivity, sessionId))
                    },
                    secondaryButton(getString(R.string.folder_other_sessions), ::chooseSession)
                )
            )
        }
        val grid = GridView(this).apply {
            numColumns = COLUMNS
            horizontalSpacing = dp(2)
            verticalSpacing = dp(2)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            adapter = this@FolderActivity.adapter
            setOnItemClickListener { _, _, position, _ -> onPhotoClicked(files[position]) }
            setOnItemLongClickListener { _, _, position, _ ->
                setSelecting(true)
                toggle(files[position])
                true
            }
        }
        selectionBar = evenRow(
            secondaryButton(getString(R.string.folder_select_all)) {
                selected += files.map { it.name }
                showSelection()
            },
            secondaryButton(getString(R.string.folder_share), ::shareSelected),
            secondaryButton(getString(R.string.folder_delete), ::confirmDelete)
        ).apply { setPadding(dp(16), dp(4), dp(16), dp(8)) }

        return column().apply {
            addView(header)
            addView(
                FrameLayout(this@FolderActivity).apply {
                    addView(grid, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                    addView(empty, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                },
                LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
            )
            addView(selectionBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            padForSystemBars()
        }
    }

    private fun load() {
        val requested = sessionId
        val directory = storageManager.sessionDirectory(requested)
        title.text = requested
        path.text = directory.absolutePath
        images.run(work = { storageManager.listImages(directory) }) { loaded ->
            if (requested != sessionId) return@run
            files = loaded
            selected.retainAll(loaded.mapTo(mutableSetOf()) { it.name })
            empty.showIf(loaded.isEmpty())
            selectButton.isEnabled = loaded.isNotEmpty()
            if (loaded.isEmpty()) setSelecting(false) else showSelection()
        }
    }

    private fun chooseSession() {
        images.run(work = { storageManager.listSessionIds() }) { ids ->
            if (isFinishing) return@run
            if (ids.isEmpty()) {
                Toast.makeText(this, getString(R.string.folder_no_files), Toast.LENGTH_SHORT).show()
                return@run
            }
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.folder_other_sessions))
                .setSingleChoiceItems(ids.toTypedArray(), ids.indexOf(sessionId)) { dialog, which ->
                    dialog.dismiss()
                    sessionId = ids[which]
                    setSelecting(false)
                    load()
                }
                .setNegativeButton(getString(R.string.button_cancel), null)
                .show()
        }
    }

    private fun onPhotoClicked(file: StoredFile) {
        if (selecting) toggle(file) else FileIntents.openImage(this, file)
    }

    private fun toggle(file: StoredFile) {
        if (!selected.add(file.name)) selected.remove(file.name)
        showSelection()
    }

    private fun setSelecting(enabled: Boolean) {
        selecting = enabled
        selected.clear()
        selectButton.text = getString(if (enabled) R.string.folder_cancel_selection else R.string.folder_select)
        selectionBar.showIf(enabled)
        showSelection()
    }

    private fun showSelection() {
        count.text = if (selecting) {
            getString(R.string.folder_selected_count, selected.size)
        } else {
            getString(R.string.folder_photo_count, files.size)
        }
        adapter.notifyDataSetChanged()
    }

    private fun selectedFiles() = files.filter { it.name in selected }

    private fun shareSelected() {
        val chosen = selectedFiles()
        if (chosen.isNotEmpty()) FileIntents.shareImages(this, chosen)
    }

    private fun confirmDelete() {
        val chosen = selectedFiles()
        if (chosen.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.folder_delete_title, chosen.size))
            .setMessage(getString(R.string.folder_delete_message))
            .setPositiveButton(getString(R.string.folder_delete)) { _, _ ->
                images.run(work = { chosen.count { !storageManager.delete(it) } }) { failed ->
                    val message = if (failed == 0) R.string.folder_deleted else R.string.folder_delete_failed
                    Toast.makeText(this, getString(message), Toast.LENGTH_SHORT).show()
                    setSelecting(false)
                    load()
                }
            }
            .setNegativeButton(getString(R.string.button_cancel), null)
            .show()
    }

    private inner class PhotoAdapter : BaseAdapter() {
        override fun getCount(): Int = files.size
        override fun getItem(position: Int): StoredFile = files[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val cell = convertView as? PhotoCell ?: PhotoCell()
            val size = parent.width / COLUMNS
            cell.layoutParams = AbsListView.LayoutParams(MATCH_PARENT, size)
            cell.bind(files[position], size)
            return cell
        }
    }

    private inner class PhotoCell : FrameLayout(this@FolderActivity) {
        private val photo = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        private val time = TextView(context).apply {
            textSize = 11f
            setTextColor(Color.WHITE)
            setBackgroundColor(SCRIM_COLOR)
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        private val check = TextView(context).apply {
            text = "✓"
            textSize = 28f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(SELECTED_COLOR)
        }

        @Volatile
        private var shownPath: String? = null

        init {
            setBackgroundColor(getColor(R.color.card))
            addView(photo, LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(time, LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
            addView(check, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }

        fun bind(file: StoredFile, size: Int) {
            val label = TimeUtils.captureTimeOf(file.name)?.let { TimeUtils.formatDisplay(it, showSeconds = true) }
                ?: file.name
            val isSelected = file.name in selected
            time.text = label
            check.showIf(isSelected)
            contentDescription = if (isSelected) getString(R.string.folder_selected_photo, label) else label

            val path = file.file.path
            if (shownPath == path && photo.drawable != null) return
            shownPath = path
            val cached = images.cached(file)
            photo.setImageBitmap(cached)
            if (cached == null) {
                // Cells recycled during a fling no longer need the photo they asked for.
                images.thumbnail(file, size, wanted = { shownPath == path }) { bitmap ->
                    if (shownPath == path) photo.setImageBitmap(bitmap)
                }
            }
        }
    }

    companion object {
        const val EXTRA_SESSION_ID = "session_id"
        private const val COLUMNS = 3
        private const val SCRIM_COLOR = 0x99000000.toInt()
        private const val SELECTED_COLOR = 0x992563EB.toInt()
    }
}
