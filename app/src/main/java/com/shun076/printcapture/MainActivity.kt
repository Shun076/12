package com.shun076.printcapture

import android.Manifest
import android.content.ActivityNotFoundException
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    private lateinit var jobsContainer: LinearLayout
    private lateinit var statusText: TextView
    private var pendingAction: (() -> Unit)? = null
    private val refreshHandler = Handler(Looper.getMainLooper())

    private val permissionLauncher =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val denied = result.filterValues { !it }.keys
            val needed = result.keys.filter { it != Manifest.permission.POST_NOTIFICATIONS }
            if (denied.none { it in needed }) {
                pendingAction?.invoke()
            } else {
                statusText.text = "Bluetooth permission is required to capture or share jobs."
            }
            pendingAction = null
        }

    private val enableBluetoothLauncher =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) {
            if (BluetoothAdapter.getDefaultAdapter()?.isEnabled == true) {
                pendingAction?.invoke()
            } else {
                statusText.text = "Turn on Bluetooth to continue."
            }
            pendingAction = null
        }

    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshJobs()
            refreshHandler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    private val jobSavedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshJobs()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                jobSavedReceiver,
                IntentFilter(CaptureService.ACTION_JOB_SAVED),
                RECEIVER_NOT_EXPORTED
            )
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(jobSavedReceiver, IntentFilter(CaptureService.ACTION_JOB_SAVED))
        }
        refreshJobs()
    }

    override fun onResume() {
        super.onResume()
        refreshHandler.post(refreshRunnable)
    }

    override fun onPause() {
        refreshHandler.removeCallbacks(refreshRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        unregisterReceiver(jobSavedReceiver)
        super.onDestroy()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }

        root.addView(TextView(this).apply {
            text = "Print Capture"
            textSize = 26f
            setTextColor(0xFF202124.toInt())
        })
        root.addView(TextView(this).apply {
            text = "Receive Bluetooth SPP print jobs and save them on this device."
            textSize = 16f
            setPadding(0, 8, 0, 16)
        })

        statusText = TextView(this).apply {
            text = "Ready"
            textSize = 14f
            setPadding(0, 0, 0, 12)
        }
        root.addView(statusText)
        root.addView(actionButton("Start capturing") { withBluetoothPermissions(false) { startCapture() } })
        root.addView(actionButton("Stop capturing") {
            stopService(Intent(this, CaptureService::class.java))
            statusText.text = "Capture stopped."
        })
        root.addView(actionButton("Make discoverable") { withBluetoothPermissions(true) { makeDiscoverable() } })
        root.addView(actionButton("Refresh jobs") { refreshJobs() })
        root.addView(TextView(this).apply {
            text = "Saved print jobs"
            textSize = 20f
            setPadding(0, 16, 0, 8)
        })

        jobsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scrollView = ScrollView(this).apply { addView(jobsContainer) }
        root.addView(
            scrollView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
        setContentView(root)
    }

    private fun actionButton(label: String, action: () -> Unit) =
        Button(this).apply {
            text = label
            setOnClickListener { action() }
        }

    private fun withBluetoothPermissions(discoverable: Boolean, action: () -> Unit) {
        val requested = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 31) {
            requested += Manifest.permission.BLUETOOTH_CONNECT
            if (discoverable) requested += Manifest.permission.BLUETOOTH_ADVERTISE
        }
        if (Build.VERSION.SDK_INT >= 33) requested += Manifest.permission.POST_NOTIFICATIONS

        val missing = requested.distinct().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            pendingAction = action
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            action()
        }
    }

    private fun startCapture() {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null) {
            statusText.text = "This device does not support Bluetooth."
            return
        }
        if (!adapter.isEnabled) {
            pendingAction = {
                val intent = Intent(this, CaptureService::class.java)
                ContextCompat.startForegroundService(this, intent)
                statusText.text = "Listening for Bluetooth printer connections."
            }
            enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return
        }
        ContextCompat.startForegroundService(this, Intent(this, CaptureService::class.java))
        statusText.text = "Listening for Bluetooth printer connections."
    }

    private fun makeDiscoverable() {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null) {
            statusText.text = "This device does not support Bluetooth."
            return
        }
        if (!adapter.isEnabled) {
            pendingAction = { makeDiscoverable() }
            enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return
        }
        @Suppress("DEPRECATION")
        startActivity(
            Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
        )
    }

    private fun refreshJobs() {
        if (!::jobsContainer.isInitialized) return
        jobsContainer.removeAllViews()
        val jobs = File(filesDir, "jobs").listFiles()
            ?.filter { it.isFile && it.extension == "prn" }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
        if (jobs.isEmpty()) {
            jobsContainer.addView(TextView(this).apply {
                text = "No print jobs captured yet."
                setPadding(0, 8, 0, 8)
            })
            return
        }

        for (job in jobs) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 8, 0, 8)
            }
            row.addView(TextView(this).apply {
                val date = DateFormat.getDateTimeInstance().format(Date(job.lastModified()))
                text = "$date · ${job.length()} bytes"
                textSize = 15f
            })
            val buttons = LinearLayout(this).apply {
                gravity = Gravity.START
                addView(actionButton("View") { showJob(job) })
                addView(actionButton("Share PDF") { sharePdf(job) })
            }
            row.addView(buttons)
            jobsContainer.addView(row)
        }
    }

    private fun showJob(job: File) {
        val preview = TextView(this).apply {
            text = readableText(job)
            textSize = 14f
            setTextIsSelectable(true)
            setPadding(20, 12, 20, 12)
        }
        val scroll = ScrollView(this).apply { addView(preview) }
        AlertDialog.Builder(this)
            .setTitle(job.name)
            .setView(scroll)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun sharePdf(job: File) {
        try {
            val pdfDirectory = File(cacheDir, "pdfs").apply { mkdirs() }
            val pdfFile = File(pdfDirectory, "${job.nameWithoutExtension}.pdf")
            writePdf(readableText(job), pdfFile)
            val uri: Uri = FileProvider.getUriForFile(this, "$packageName.files", pdfFile)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Share print job"))
        } catch (exception: IOException) {
            Toast.makeText(this, "Could not create the PDF: ${exception.message}", Toast.LENGTH_LONG).show()
        } catch (exception: IllegalArgumentException) {
            Toast.makeText(this, "Could not share the PDF: ${exception.message}", Toast.LENGTH_LONG).show()
        } catch (exception: ActivityNotFoundException) {
            Toast.makeText(this, "Could not create or share the PDF: ${exception.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun writePdf(text: String, file: File) {
        val pageWidth = 595
        val pageHeight = 842
        val leftMargin = 40f
        val topMargin = 48f
        val lineHeight = 16f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f }
        val maxChars = 90
        val lines = text.lines().flatMap { line ->
            if (line.isEmpty()) listOf("") else line.chunked(maxChars)
        }.ifEmpty { listOf("(empty print job)") }

        val document = PdfDocument()
        try {
            var pageNumber = 1
            var page = document.startPage(
                PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            )
            var y = topMargin
            for (line in lines) {
                if (y > pageHeight - topMargin) {
                    document.finishPage(page)
                    pageNumber++
                    page = document.startPage(
                        PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                    )
                    y = topMargin
                }
                page.canvas.drawText(line, leftMargin, y, paint)
                y += lineHeight
            }
            document.finishPage(page)
            FileOutputStream(file).use(document::writeTo)
        } finally {
            document.close()
        }
    }

    private fun readableText(job: File): String =
        job.readBytes().toString(Charsets.UTF_8)
            .filter { it == '\n' || it == '\r' || it == '\t' || it >= ' ' }
            .ifBlank { "(No printable text in this job.)" }

    companion object {
        private const val REFRESH_INTERVAL_MS = 3000L
    }
}
