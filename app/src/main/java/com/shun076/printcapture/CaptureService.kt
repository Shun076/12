package com.shun076.printcapture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class CaptureService : Service() {
    private val isRunning = AtomicBoolean(false)

    @Volatile
    private var serverSocket: BluetoothServerSocket? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        if (isRunning.compareAndSet(false, true)) {
            Thread(::captureLoop, "print-capture-listener").start()
        }
        return START_NOT_STICKY
    }

    private fun captureLoop() {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null) {
            Log.e(TAG, "Bluetooth is not available on this device")
            stopSelf()
            return
        }

        try {
            serverSocket = adapter.listenUsingRfcommWithServiceRecord(
                SERVICE_NAME,
                SPP_UUID
            )
            while (isRunning.get()) {
                val socket = serverSocket?.accept() ?: break
                captureJob(socket)
            }
        } catch (exception: IOException) {
            if (isRunning.get()) {
                Log.e(TAG, "Bluetooth capture listener stopped unexpectedly", exception)
            }
        } catch (exception: SecurityException) {
            Log.e(TAG, "Bluetooth permission was revoked", exception)
            stopSelf()
        } finally {
            isRunning.set(false)
            try {
                serverSocket?.close()
            } catch (exception: IOException) {
                Log.w(TAG, "Could not close Bluetooth server socket", exception)
            }
            serverSocket = null
            stopSelf()
        }
    }

    private fun captureJob(socket: BluetoothSocket) {
        socket.use { client ->
            val jobsDirectory = File(filesDir, "jobs").apply { mkdirs() }
            val timestamp = System.currentTimeMillis()
            val jobFile = File(jobsDirectory, "print_$timestamp.prn")
            var bytesCaptured = 0L

            try {
                client.inputStream.use { input ->
                    FileOutputStream(jobFile).use { output ->
                        val buffer = ByteArray(4096)
                        while (isRunning.get()) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            bytesCaptured += count
                        }
                    }
                }
            } catch (exception: IOException) {
                Log.e(TAG, "Failed while receiving a print job", exception)
            }

            if (bytesCaptured == 0L) {
                jobFile.delete()
            } else {
                Log.i(TAG, "Saved print job ${jobFile.name} ($bytesCaptured bytes)")
                sendBroadcast(
                    Intent(ACTION_JOB_SAVED)
                        .setPackage(packageName)
                )
            }
        }
    }

    override fun onDestroy() {
        isRunning.set(false)
        try {
            serverSocket?.close()
        } catch (exception: IOException) {
            Log.w(TAG, "Could not close Bluetooth server socket", exception)
        }
        serverSocket = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Print capture",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Print Capture is listening")
            .setContentText("Waiting for a Bluetooth printer connection")
            .setOngoing(true)
            .build()

    companion object {
        const val ACTION_JOB_SAVED = "com.shun076.printcapture.JOB_SAVED"
        private const val TAG = "CaptureService"
        private const val CHANNEL_ID = "print_capture"
        private const val NOTIFICATION_ID = 1
        private const val SERVICE_NAME = "PrintCapture"
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
