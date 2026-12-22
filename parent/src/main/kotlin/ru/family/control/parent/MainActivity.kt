package ru.family.control.parent

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.ui.viewinterop.AndroidView
import android.webkit.WebView
import android.webkit.WebViewClient
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.hilt.navigation.compose.hiltViewModel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import dagger.hilt.android.AndroidEntryPoint
import ru.family.control.core.pairing.PairingPayload
import ru.family.control.core.ui.FamilyColors
import ru.family.control.core.ui.FamilyTheme
import ru.family.control.core.ui.GlassCard

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            FamilyTheme {
                val vm: ParentViewModel = hiltViewModel()
                val state by vm.ui.collectAsState()
                var email by remember { mutableStateOf("") }
                var password by remember { mutableStateOf("") }
                val children by vm.children.collectAsState()
                val locations by vm.locations.collectAsState()
                val usage by vm.usage.collectAsState()
                val events by vm.events.collectAsState()
                var selectedDevice by remember { mutableStateOf<String?>(null) }
                var packageName by remember { mutableStateOf("") }
                var limitMinutes by remember { mutableStateOf("60") }
                var domain by remember { mutableStateOf("") }

                val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
                    val payload = result.contents?.let(PairingPayload::decode)
                    if (payload == null) {
                        vm.invalidQr()
                    } else {
                        vm.bind(payload)
                    }
                }
                val cameraPermission = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) {
                        qrLauncher.launch(
                            ScanOptions()
                                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                .setPrompt("Отсканируйте QR-код ребёнка")
                                .setBeepEnabled(true)
                                .setOrientationLocked(true)
                        )
                    } else {
                        vm.invalidQr()
                    }
                }

                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF11131B), FamilyColors.Background)
                                )
                            )
                            .padding(horizontal = 18.dp, vertical = 24.dp)
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.Top)
                    ) {
                        Text("FAMILY / PARENT", color = FamilyColors.AccentMint, style = MaterialTheme.typography.labelMedium)
                        Text("Семейный центр", style = MaterialTheme.typography.headlineMedium)
                        if (!state.signedIn) {
                            GlassCard {
                                Text("Вход родителя", style = MaterialTheme.typography.titleLarge)
                                OutlinedTextField(
                                    email,
                                    { email = it },
                                    label = { Text("Email") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    password,
                                    { password = it },
                                    label = { Text("Пароль") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    enabled = !state.loading,
                                    onClick = { vm.signIn(email, password) },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Войти") }
                            }
                        } else {
                            GlassCard {
                                Text("Устройства", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "Обзор местоположения, режима и событий.",
                                    color = FamilyColors.TextSecondary
                                )
                                Button(
                                    onClick = {
                                        cameraPermission.launch(Manifest.permission.CAMERA)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Привязать по QR") }
                            }
                            state.boundDeviceId?.let { Text("Привязано: $it") }

                            children.forEach { child ->
                                Button(
                                    onClick = {
                                        selectedDevice = child.deviceId
                                        vm.selectDevice(child.deviceId)
                                    }
                                ) { Text(child.deviceId) }
                            }

                            if (selectedDevice != null) {
                                val lastLocation = locations.lastOrNull()
                                GlassCard {
                                    Text("Маршрут", style = MaterialTheme.typography.titleMedium)
                                    if (lastLocation == null) {
                                        Text("Ожидаем первую геопозицию", color = FamilyColors.TextSecondary)
                                    } else {
                                        AndroidView(
                                            modifier = Modifier.fillMaxWidth().height(240.dp),
                                            factory = { context ->
                                                WebView(context).apply {
                                                    webViewClient = WebViewClient()
                                                    settings.javaScriptEnabled = true
                                                }
                                            },
                                            update = { web ->
                                                val latitude = lastLocation.latitude
                                                val longitude = lastLocation.longitude
                                                val points = locations.joinToString(separator = ",") {
                                                    "[${it.latitude},${it.longitude}]"
                                                }
                                                val html = """
                                            <!doctype html><html><head>
                                            <meta name="viewport" content="width=device-width,initial-scale=1">
                                            <link rel="stylesheet" href="https://unpkg.com/leaflet/dist/leaflet.css">
                                            <script src="https://unpkg.com/leaflet/dist/leaflet.js"></script>
                                            </head><body style="margin:0">
                                            <div id="m" style="height:240px"></div>
                                            <script>
                                            var m=L.map('m').setView([$latitude,$longitude],16);
                                            L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png',{attribution:'OSM'}).addTo(m);
                                            var route=[$points]; if(route.length){L.polyline(route,{color:'blue'}).addTo(m);L.marker(route[route.length-1]).addTo(m)}
                                            </script></body></html>
                                        """.trimIndent()
                                                web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                                            }
                                        )
                                    }
                                }

                                GlassCard {
                                    Text("Экранное время", style = MaterialTheme.typography.titleMedium)
                                    usage.take(12).forEach { item ->
                                        val minutes = item.foregroundMillis / 60_000L
                                        Text("${item.packageName}: ${minutes} мин", color = FamilyColors.TextSecondary)
                                    }
                                }

                                GlassCard {
                                    Text("События", style = MaterialTheme.typography.titleMedium)
                                    events.take(20).forEach { event ->
                                        Text("${java.time.Instant.ofEpochMilli(event.createdAtMillis)} · ${event.type}")
                                        if (event.type == "EXTRA_TIME_REQUEST") {
                                            val packageNameRequest =
                                                event.fields["packageName"]?.toString().orEmpty()
                                            val minutesRequest =
                                                (event.fields["minutes"] as? Number)?.toInt() ?: 15
                                            Button(onClick = {
                                                vm.approveExtraTime(
                                                    selectedDevice!!,
                                                    event.id,
                                                    packageNameRequest,
                                                    minutesRequest
                                                )
                                            }) { Text("Подтвердить ещё $minutesRequest мин") }
                                        }
                                    }
                                }

                                Button(onClick = {
                                    vm.setSchedule(
                                        selectedDevice!!,
                                        "Сон",
                                        22 * 60,
                                        7 * 60,
                                        127,
                                        "block",
                                        true
                                    )
                                }) { Text("Добавить расписание «Сон»") }

                                OutlinedTextField(
                                    packageName,
                                    { packageName = it },
                                    label = { Text("PackageName приложения") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    limitMinutes,
                                    { limitMinutes = it },
                                    label = { Text("Лимит минут в день") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(onClick = {
                                    vm.setAppPolicy(
                                        selectedDevice!!,
                                        packageName,
                                        "limited",
                                        limitMinutes.toIntOrNull() ?: 60
                                    )
                                }) { Text("Сохранить лимит приложения") }

                                OutlinedTextField(
                                    domain,
                                    { domain = it },
                                    label = { Text("Домен для блокировки") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(onClick = {
                                    vm.setDnsPolicy(selectedDevice!!, domain, "block", "parent")
                                }) { Text("Заблокировать домен") }

                                GlassCard {
                                    Text("Удалённые команды", style = MaterialTheme.typography.titleMedium)
                                    listOf(
                                    "LOCK_SCREEN" to "Заблокировать экран",
                                    "RING" to "Звуковой сигнал",
                                    "SHOW_LOCATION" to "Показать геопозицию",
                                    "PAUSE_INTERNET" to "Пауза интернета",
                                    "SCREENSHOT" to "Снимок экрана",
                                    "SCREEN_STREAM" to "Трансляция экрана",
                                    "REQUEST_CAMERA" to "Фото камеры",
                                    "REQUEST_MICROPHONE" to "Запись микрофона"
                                    ).forEach { (type, label) ->
                                        Button(
                                            onClick = { vm.sendCommand(selectedDevice!!, type, 15) },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text(label) }
                                    }
                                }
                            }
                            TextButton(onClick = vm::signOut) { Text("Выйти") }
                        }
                        if (!BuildConfig.FIREBASE_CONFIGURED) {
                            Text(
                                "Firebase не настроен. Добавьте parent/google-services.json для входа и синхронизации.",
                                color = FamilyColors.Accent
                            )
                        }
                        state.message?.let { Text(it) }
                        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        if (state.loading) CircularProgressIndicator()
                    }
                }
            }
        }
    }
}
