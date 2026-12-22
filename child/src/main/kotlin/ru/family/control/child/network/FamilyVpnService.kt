package ru.family.control.child.network

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.family.control.child.MainActivity
import java.io.FileInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import javax.inject.Inject

@AndroidEntryPoint
class FamilyVpnService : VpnService() {
    @Inject lateinit var policyRepository: DnsPolicyRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tun: ParcelFileDescriptor? = null
    private var running = false
    private var upstreamSocket: DatagramSocket? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        scope.launch {
            policyRepository.observePolicy().collect { items ->
                policyRepository.replacePolicy(items)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopVpn()
            return START_NOT_STICKY
        }
        startForegroundNotification()
        if (running) return START_STICKY
        startVpn()
        return START_STICKY
    }

    private fun startVpn() {
        try {
            val builder = Builder()
                .setSession("Family DNS filter")
                .setMtu(1500)
                .addAddress("10.0.0.2", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("10.0.0.2")
                .setBlocking(false)
                .setConfigureIntent(
                    PendingIntent.getActivity(
                        this,
                        401,
                        Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
            try {
                builder.addDisallowedApplication(packageName)
            } catch (_: Exception) {
                // Older/custom ROM packages may not expose this operation.
            }
            tun = builder.establish() ?: throw IllegalStateException("VPN permission was not granted")
            running = true
            upstreamSocket = DatagramSocket()
            scope.launch {
                runDnsTunnel()
            }
        } catch (error: Throwable) {
            stopVpn()
            throw error
        }
    }

    private fun runDnsTunnel() {
        val descriptor = tun ?: return
        val input = FileInputStream(descriptor.fileDescriptor)
        val output = descriptor.fileDescriptor
        val buffer = ByteArray(32767)
        val socket = upstreamSocket ?: return

        while (running) {
            try {
                val length = input.read(buffer)
                if (length <= 0) continue
                val request = DnsPacket.parseIPv4Udp(buffer, length) ?: continue
                scope.launch {
                    val (blocked, category) =
                        policyRepository.isBlocked(request.domain)
                    if (blocked) {
                        writeTun(output, DnsPacket.buildBlockedResponse(request))
                        policyRepository.logDomain(request.domain, true, category)
                    } else {
                        try {
                            val socket = DatagramSocket()
                            protect(socket)
                            try {
                                val query = DatagramPacket(
                                    request.dnsBytes,
                                    request.dnsBytes.size,
                                    InetAddress.getByName("1.1.1.1"),
                                    53
                                )
                                socket.send(query)
                                val response = DatagramPacket(ByteArray(4096), 4096)
                                socket.soTimeout = 3000
                                socket.receive(response)
                                val dnsResponse = response.data.copyOfRange(0, response.length)
                                writeTun(
                                    output,
                                    DnsPacket.buildForwardedResponse(request, dnsResponse)
                                )
                            } finally {
                                socket.close()
                            }
                        } catch (_: Throwable) {
                            writeTun(output, DnsPacket.buildBlockedResponse(request))
                        }
                        policyRepository.logDomain(request.domain, false, null)
                    }
                }
            } catch (_: InterruptedException) {
                break
            } catch (_: Throwable) {
                continue
            }
        }
    }

    private fun writeTun(output: java.io.FileDescriptor, packet: ByteArray) {
        try {
            java.io.FileOutputStream(output).write(packet)
        } catch (_: Throwable) {
            // TUN may close while the device is switching networks.
        }
    }

    private fun stopVpn() {
        running = false
        upstreamSocket?.close()
        upstreamSocket = null
        tun?.close()
        tun = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startForegroundNotification() {
        val open = PendingIntent.getActivity(
            this,
            402,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this,
            403,
            Intent(this, FamilyVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Телефон под родительским контролем")
            .setContentText("DNS-фильтр интернета активен")
            .setContentIntent(open)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Остановить",
                stop
            )
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Интернет-фильтр",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Постоянный индикатор семейного DNS-фильтра"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpn()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "family_control_vpn"
        const val NOTIFICATION_ID = 1005
        const val ACTION_STOP = "ru.family.control.STOP_VPN"
    }
}
