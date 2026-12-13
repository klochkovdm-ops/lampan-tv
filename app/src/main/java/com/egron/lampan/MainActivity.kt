package com.egron.lampan

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.composed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton as MaterialIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton as MaterialOutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton as MaterialTextButton
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.res.painterResource
import com.egron.lampan.raop.AirPlayDevice
import com.egron.lampan.raop.AirPlay2Client
import com.egron.lampan.raop.AirPlayDiscovery
import com.egron.lampan.raop.AirPlayProtocol
import com.egron.lampan.raop.AirPlayReceiverProbe
import com.egron.lampan.ui.theme.LampanTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val silentBoot = this is TvBootActivity
        if (silentBoot) {
            window.setBackgroundDrawableResource(android.R.color.transparent)
            window.decorView.alpha = 0f
            window.setWindowAnimations(0)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (!isFinishing) finish()
            }, 90000)
        }
        enableEdgeToEdge()
        setContent {
            val preferences = remember { PreferencesManager(this@MainActivity) }
            var isDarkTheme by rememberSaveable {
                mutableStateOf(preferences.isDarkThemeEnabled())
            }
            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { isDarkTheme },
                    navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { isDarkTheme },
                )
            }
            LampanTheme(darkTheme = isDarkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainScreen(
                        isDarkTheme = isDarkTheme,
                        bootLaunch = silentBoot || intent.getBooleanExtra("TV_BOOT", false),
                        onToggleTheme = {
                            isDarkTheme = !isDarkTheme
                            preferences.saveDarkThemeEnabled(isDarkTheme)
                        }
                    )
                }
            }
        }
    }
}

class TvBootActivity : MainActivity()

// Helper to get current WiFi SSID
private fun getCurrentSsid(context: Context): String {
    val rawSsid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val connectivityManager =
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork
        val capabilities = connectivityManager.getNetworkCapabilities(network)
        val transportInfo = capabilities?.transportInfo
        if (transportInfo is WifiInfo) {
            transportInfo.ssid
        } else {
            "<unknown ssid>"
        }
    } else {
        val wifiManager = context.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val info = wifiManager.connectionInfo
        info.ssid
    }
    // ssid returns with quotes, e.g. "MyNetwork", or <unknown ssid>
    return rawSsid.replace("\"", "")
}

private fun hasPermission(context: Context, permission: String): Boolean {
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

private fun requestMediaProjection(
    context: Context,
    launcher: androidx.activity.result.ActivityResultLauncher<Intent>
) {
    val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    launcher.launch(mgr.createScreenCaptureIntent())
}

private enum class ReceiverReachability {
    NONE,
    CHECKING,
    REACHABLE,
    VERIFIED,
    DIFFERENT_RECEIVER,
    UNREACHABLE,
}

private data class AddDeviceReturnState(
    val device: AirPlayDevice?,
    val receiverAddresses: Set<String>,
    val protocol: AirPlayProtocol,
    val ipAddress: String,
)

internal data class GroupTimingReceiver(
    val address: String,
    val key: String,
    val name: String,
)

private const val REACHABILITY_REFRESH_MS = 10_000L
private val RECEIVER_AVAILABLE_COLOR = Color(0xFF4CAF50)

private fun aggregateReceiverReachability(
    addresses: Set<String>,
    statuses: Map<String, ReceiverReachability>,
): ReceiverReachability {
    if (addresses.isEmpty()) return ReceiverReachability.NONE
    val selectedStatuses = addresses.map { statuses[it] ?: ReceiverReachability.CHECKING }
    return when {
        ReceiverReachability.DIFFERENT_RECEIVER in selectedStatuses ->
            ReceiverReachability.DIFFERENT_RECEIVER
        ReceiverReachability.UNREACHABLE in selectedStatuses -> ReceiverReachability.UNREACHABLE
        ReceiverReachability.CHECKING in selectedStatuses -> ReceiverReachability.CHECKING
        selectedStatuses.all { it == ReceiverReachability.VERIFIED } ->
            ReceiverReachability.VERIFIED
        else -> ReceiverReachability.REACHABLE
    }
}

private fun normalizedReceiverAddress(rawAddress: String): String {
    val (host, port) = parseIpAndPort(rawAddress)
    return if (host.isEmpty()) "" else "$host:$port"
}

private fun preferredReceiverAddress(device: AirPlayDevice): String {
    val port = requireNotNull(device.portFor(device.preferredProtocol))
    return "${device.ip}:$port"
}

@Composable
fun MainScreen(
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    bootLaunch: Boolean = false
) {
    val context = LocalContext.current
    val prefsManager = remember { PreferencesManager(context) }
    val airPlay2CredentialStore = remember { AirPlay2CredentialStore(context) }
    val uiScope = rememberCoroutineScope()
    var currentSsid by remember { mutableStateOf(getCurrentSsid(context)) }
    LaunchedEffect(bootLaunch) {
        if (bootLaunch) {
            repeat(30) {
                delay(2000)
                currentSsid = getCurrentSsid(context)
            }
        }
    }

    val initialIpAddress = remember(currentSsid) {
        val networkAddress = prefsManager.getIpForSsid(currentSsid)
        if (currentSsid.isUsableNetworkName()) {
            networkAddress
        } else {
            networkAddress.ifEmpty { prefsManager.getLastUsedIp() }
        }
    }
    val initialDevice = remember(initialIpAddress) {
        val receiver = normalizedReceiverAddress(initialIpAddress)
        val remembered = receiver
            .takeIf { it.isNotEmpty() }
            ?.let(prefsManager::getAirPlayCapabilities)
        remembered ?: receiver.takeIf { it.isNotEmpty() }?.let {
            val (host, port) = parseIpAndPort(initialIpAddress)
            if (
                airPlay2CredentialStore.contains(it) ||
                airPlay2CredentialStore.containsPassword(it)
            ) {
                AirPlayDevice(
                    name = host,
                    ip = host,
                    airPlay2Port = port,
                    airPlay2RequiresPassword = true,
                )
            } else {
                null
            }
        }
    }
    var ipAddress by remember(initialIpAddress) { mutableStateOf(initialIpAddress) }

    // Function to update IP and save to prefs
    val updateIpAddress = { newIp: String ->
        ipAddress = newIp
        if (currentSsid.isNotEmpty() && currentSsid != "<unknown ssid>") {
            prefsManager.saveIpForSsid(currentSsid, newIp)
        }
        prefsManager.saveLastUsedIp(newIp)
    }

    val focusManager = LocalFocusManager.current
    var isConnected by remember { mutableStateOf(false) }
    var isConnecting by remember { mutableStateOf(false) }
    var receiverProtocol by rememberSaveable {
        mutableStateOf(initialDevice?.preferredProtocol ?: AirPlayProtocol.AIRPLAY_1)
    }
    var selectedDevice by remember { mutableStateOf(initialDevice) }
    var knownDevices by remember {
        mutableStateOf(
            (prefsManager.getKnownAirPlayDevices(currentSsid) + listOfNotNull(initialDevice))
                .distinctBy { it.ip }
                .sortedBy { it.name.lowercase() },
        )
    }
    var selectedReceiverAddresses by remember {
        mutableStateOf(initialDevice?.let(::preferredReceiverAddress)?.let(::setOf).orEmpty())
    }
    var pendingReceiverAddresses by remember { mutableStateOf(emptySet<String>()) }
    var isAddingDevice by remember { mutableStateOf(initialDevice == null) }
    var addDeviceReturnState by remember { mutableStateOf<AddDeviceReturnState?>(null) }
    var receiverReachabilityByAddress by remember {
        mutableStateOf(emptyMap<String, ReceiverReachability>())
    }
    var airPlay2Password by remember { mutableStateOf("") }
    var airPlay2PasswordDrafts by remember {
        mutableStateOf(emptyMap<String, String>())
    }
    var hasSavedAirPlay2Pairing by remember { mutableStateOf(false) }
    var hasSavedAirPlay2Password by remember { mutableStateOf(false) }
    var confirmForgetAirPlay2Pairing by remember { mutableStateOf(false) }
    var receiverPendingRemoval by remember { mutableStateOf<AirPlayDevice?>(null) }
    var volume by remember { mutableStateOf(prefsManager.getVolume()) }
    var mutePhoneMediaEnabled by remember { mutableStateOf(prefsManager.isPhoneMediaMuteEnabled()) }
    var phoneMediaMuted by remember { mutableStateOf(false) }
    var receiverVolumes by remember { mutableStateOf(emptyMap<String, Int>()) }
    var volumeRevision by remember { mutableStateOf(0) }
    var volumeAcknowledgement by remember { mutableStateOf(0L) }
    var volumeRequestId by remember { mutableStateOf(System.nanoTime()) }
    var showDebugInformation by remember {
        mutableStateOf(prefsManager.isDebugInformationEnabled())
    }
    var autoStartAttempted by rememberSaveable { mutableStateOf(false) }
    var bootHomeSent by rememberSaveable { mutableStateOf(false) }
    var tvPage by rememberSaveable { mutableStateOf(0) }
    var showManualEntry by rememberSaveable { mutableStateOf(initialIpAddress.isNotBlank() && initialDevice == null) }
    var showReceiverOptions by rememberSaveable { mutableStateOf(false) }
    var nowPlayingInformationEnabled by remember {
        mutableStateOf(prefsManager.isNowPlayingInformationEnabled())
    }
    var nowPlayingAccessEnabled by remember {
        mutableStateOf(isNowPlayingAccessEnabled(context))
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Use a list for logs
    var statusLogs by remember { mutableStateOf(listOf("Ready.")) }
    val listState = rememberLazyListState()
    val appendLog: (String) -> Unit = { message ->
        uiScope.launch {
            statusLogs = (statusLogs + message).takeLast(100)
        }
    }

    // Discovery State
    var isScanning by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var discoveredDevices by remember { mutableStateOf(emptyList<AirPlayDevice>()) }
    val discovery = remember { AirPlayDiscovery(context) }

    val rememberCurrentCapabilities: () -> Unit = {
        val (host, port) = parseIpAndPort(ipAddress)
        if (host.isNotEmpty()) {
            val current = selectedDevice
            val remembered = AirPlayDevice(
                name = current?.name ?: host,
                ip = host,
                airPlay1Port = current?.airPlay1Port
                    ?: port.takeIf { receiverProtocol == AirPlayProtocol.AIRPLAY_1 },
                airPlay2Port = current?.airPlay2Port
                    ?: port.takeIf { receiverProtocol == AirPlayProtocol.AIRPLAY_2 },
                airPlay2RequiresPassword = current?.airPlay2RequiresPassword
                    ?: true.takeIf { receiverProtocol == AirPlayProtocol.AIRPLAY_2 },
                receiverId = current?.receiverId,
                protocolPreference = current?.protocolPreference,
            )
            prefsManager.saveAirPlayCapabilities(remembered, currentSsid)
            selectedDevice = remembered
            knownDevices = prefsManager.getKnownAirPlayDevices(currentSsid)
            if (selectedReceiverAddresses.isEmpty()) {
                selectedReceiverAddresses = setOf(preferredReceiverAddress(remembered))
            }
            isAddingDevice = false
            addDeviceReturnState = null
        }
    }

    LaunchedEffect(ipAddress) {
        val (host, port) = parseIpAndPort(ipAddress)
        if (host.isEmpty()) {
            hasSavedAirPlay2Pairing = false
            hasSavedAirPlay2Password = false
            airPlay2Password = ""
        } else {
            val receiver = "$host:$port"
            try {
                val (hasPairing, savedPassword) = withContext(Dispatchers.IO) {
                    airPlay2CredentialStore.contains(receiver) to
                        airPlay2CredentialStore.loadPassword(receiver)
                }
                hasSavedAirPlay2Pairing = hasPairing
                hasSavedAirPlay2Password = savedPassword != null
                airPlay2Password = airPlay2PasswordDrafts[receiver]
                    ?: savedPassword.orEmpty()
            } catch (error: AirPlay2CredentialStoreException) {
                hasSavedAirPlay2Password = false
                airPlay2Password = airPlay2PasswordDrafts[receiver].orEmpty()
                appendLog("[AP2] ${error.message}")
            }
        }
    }

    val currentReceiverAddress = normalizedReceiverAddress(ipAddress)
    val activeReceiverAddresses = selectedReceiverAddresses.ifEmpty {
        setOf(currentReceiverAddress).filter(String::isNotEmpty).toSet()
    }
    val groupTimingReceivers = selectedReceiverAddresses.map { address ->
        val device = knownDevices.firstOrNull {
            preferredReceiverAddress(it) == address
        }
        GroupTimingReceiver(
            address = address,
            key = device?.let(::receiverSyncKey) ?: address,
            name = device?.name ?: address,
        )
    }.sortedBy { it.name.lowercase() }
    val groupTimingKeys = groupTimingReceivers.map(GroupTimingReceiver::key)
    val timingGroupIdentity = groupSyncIdentity(groupTimingKeys)
    var showCalibration by remember(timingGroupIdentity, isConnected) { mutableStateOf(false) }
    var groupSyncProfile by remember(timingGroupIdentity) {
        mutableStateOf(
            if (groupTimingKeys.distinct().size > 1) {
                prefsManager.getGroupSyncProfile(groupTimingKeys)
            } else {
                null
            },
        )
    }
    val receiverDelaysMs = groupSyncProfile?.let { profile ->
        groupTimingReceivers.associate { receiver ->
            receiver.address to (profile.delaysMs[receiver.key] ?: 0)
        }
    }.orEmpty()
    val receiverReachability = aggregateReceiverReachability(
        activeReceiverAddresses,
        receiverReachabilityByAddress,
    )

    LaunchedEffect(ipAddress, isConnected, selectedReceiverAddresses, knownDevices) {
        val targets = (selectedReceiverAddresses + currentReceiverAddress)
            .filter(String::isNotEmpty)
            .toSet()
        if (targets.isEmpty()) {
            return@LaunchedEffect
        }
        if (isConnected) {
            receiverReachabilityByAddress = receiverReachabilityByAddress + targets.associateWith {
                receiverReachabilityByAddress[it]
                    ?.takeIf { status -> status == ReceiverReachability.VERIFIED }
                    ?: ReceiverReachability.REACHABLE
            }
            return@LaunchedEffect
        }
        while (true) {
            receiverReachabilityByAddress = receiverReachabilityByAddress +
                targets.associateWith { ReceiverReachability.CHECKING }
            val results = coroutineScope {
                targets.map { address ->
                    async(Dispatchers.IO) {
                        val (host, port) = parseIpAndPort(address)
                        address to runCatching {
                            AirPlayReceiverProbe(host, port).getInfo()
                        }.getOrNull()
                    }
                }.awaitAll().toMap()
            }
            var capabilitiesChanged = false
            val statuses = results.mapValues { (address, info) ->
                if (info == null) {
                    ReceiverReachability.UNREACHABLE
                } else {
                    val remembered = selectedDevice
                        ?.takeIf { preferredReceiverAddress(it) == address }
                        ?: prefsManager.getAirPlayCapabilities(address)
                    val rememberedId = remembered?.receiverId
                    val receivedId = info.receiverId
                    if (
                        rememberedId != null &&
                        info.receiverIds.isNotEmpty() &&
                        rememberedId !in info.receiverIds
                    ) {
                        ReceiverReachability.DIFFERENT_RECEIVER
                    } else if (receivedId != null && remembered != null) {
                        if (rememberedId != receivedId) {
                            val identified = remembered.copy(
                                name = info.name ?: remembered.name,
                                receiverId = receivedId,
                            )
                            prefsManager.saveAirPlayCapabilities(identified, currentSsid)
                            if (selectedDevice?.let(::preferredReceiverAddress) == address) {
                                selectedDevice = identified
                            }
                            capabilitiesChanged = true
                        }
                        ReceiverReachability.VERIFIED
                    } else {
                        ReceiverReachability.REACHABLE
                    }
                }
            }
            receiverReachabilityByAddress = receiverReachabilityByAddress + statuses
            if (capabilitiesChanged) {
                knownDevices = prefsManager.getKnownAirPlayDevices(currentSsid)
            }
            delay(REACHABILITY_REFRESH_MS)
        }
    }

    // Listen for errors and status from Service
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == "com.egron.lampan.ERROR") {
                    val error = intent.getStringExtra("ERROR_MSG")
                    if (error != null) {
                        errorMessage = error
                        isConnected = false
                        statusLogs = statusLogs + "Error: $error"
                    }
                } else if (intent?.action == "com.egron.lampan.STATUS") {
                    val status = intent.getStringExtra("STATUS_MSG")
                    if (status != null) {
                        if (status == "[AP2] Pairing identity saved") {
                            hasSavedAirPlay2Pairing = true
                        }
                        if (status == "[AP2] Receiver password saved securely") {
                            hasSavedAirPlay2Password = true
                        }
                        if (status == "Connected. Starting capture...") {
                            receiverReachabilityByAddress = receiverReachabilityByAddress +
                                activeReceiverAddresses.associateWith { address ->
                                    receiverReachabilityByAddress[address]
                                        ?.takeIf {
                                            it == ReceiverReachability.VERIFIED
                                        }
                                        ?: ReceiverReachability.REACHABLE
                                }
                            rememberCurrentCapabilities()
                        }
                        statusLogs = (statusLogs + status).takeLast(100)
                    }
                } else if (intent?.action == AudioCaptureService.ACTION_RECEIVER_STATE) {
                    val active = intent.getStringArrayListExtra(
                        AudioCaptureService.EXTRA_ACTIVE_RECEIVERS,
                    ).orEmpty().toSet()
                    val streamActive = intent.getBooleanExtra(
                        AudioCaptureService.EXTRA_IS_STREAMING,
                        active.isNotEmpty(),
                    )
                    val receiverError = intent.getStringExtra(
                        AudioCaptureService.EXTRA_RECEIVER_ERROR,
                    )
                    isConnected = streamActive
                    if (bootLaunch && streamActive && active.isNotEmpty() && !bootHomeSent) {
                        bootHomeSent = true
                        if (context is TvBootActivity) context.finish()
                        else context?.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    phoneMediaMuted = intent.getBooleanExtra(AudioCaptureService.EXTRA_PHONE_MEDIA_MUTED, false)
                    isConnecting = false
                    if (streamActive && active.isNotEmpty()) {
                        selectedReceiverAddresses = active
                        volume = intent.getFloatExtra(
                            AudioCaptureService.EXTRA_CURRENT_VOLUME,
                            volume,
                        )
                        receiverVolumes = intent.getStringArrayListExtra(
                            AudioCaptureService.EXTRA_VOLUME_RECEIVERS,
                        ).orEmpty().zip(intent.getIntegerArrayListExtra(
                            AudioCaptureService.EXTRA_RECEIVER_VOLUMES,
                        ).orEmpty()).toMap()
                        volumeRevision++
                        volumeAcknowledgement = maxOf(volumeAcknowledgement, intent.getLongExtra(
                            AudioCaptureService.EXTRA_VOLUME_REQUEST_ID, 0,
                        ))
                    }
                    pendingReceiverAddresses = emptySet()
                    receiverError?.let { errorMessage = it }

                    val focusedAddress = selectedDevice?.let(::preferredReceiverAddress)
                    if (active.isNotEmpty() && focusedAddress !in active) {
                        knownDevices.firstOrNull {
                            preferredReceiverAddress(it) in active
                        }?.let { next ->
                            selectedDevice = next
                            receiverProtocol = next.preferredProtocol
                            updateIpAddress(preferredReceiverAddress(next))
                        }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction("com.egron.lampan.ERROR")
            addAction("com.egron.lampan.STATUS")
            addAction(AudioCaptureService.ACTION_RECEIVER_STATE)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        context.startService(
            Intent(context, AudioCaptureService::class.java).apply {
                action = AudioCaptureService.ACTION_QUERY_STATE
            },
        )
        onDispose {
            context.unregisterReceiver(receiver)
        }
    }

    if (errorMessage != null) {
        AlertDialog(
            onDismissRequest = { errorMessage = null },
            title = { Text("Ошибка") },
            text = { Text(errorMessage ?: "Неизвестная ошибка") },
            confirmButton = {
                TextButton(onClick = { errorMessage = null }) {
                    Text("OK")
                }
            }
        )
    }

    if (confirmForgetAirPlay2Pairing) {
        AlertDialog(
            onDismissRequest = { confirmForgetAirPlay2Pairing = false },
            title = { Text("Forget saved AirPlay 2 access?") },
            text = {
                Text(
                    "This removes the saved receiver password and pairing key from this phone. " +
                        "For registered receivers, you may also need to remove Lampan from the " +
                        "receiver's paired-device list before pairing again.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val (host, port) = parseIpAndPort(ipAddress)
                        val receiver = "$host:$port"
                        airPlay2CredentialStore.remove(receiver)
                        airPlay2CredentialStore.removePassword(receiver)
                        hasSavedAirPlay2Pairing = false
                        hasSavedAirPlay2Password = false
                        airPlay2Password = ""
                        airPlay2PasswordDrafts = airPlay2PasswordDrafts - receiver
                        confirmForgetAirPlay2Pairing = false
                        appendLog("[AP2] Saved AirPlay 2 access removed from this phone")
                    },
                ) {
                    Text("Забыть")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmForgetAirPlay2Pairing = false }) {
                    Text("Отмена")
                }
            },
        )
    }

    receiverPendingRemoval?.let { removing ->
        val removingAddress = preferredReceiverAddress(removing)
        val removingActiveReceiver = removingAddress in selectedReceiverAddresses
        val removalScope = if (currentSsid.isUsableNetworkName()) {
            "the device list for $currentSsid"
        } else {
            "the remembered device list"
        }
        AlertDialog(
            onDismissRequest = { receiverPendingRemoval = null },
            title = { Text("Remove ${removing.name}?") },
            text = {
                Text(
                    "This removes the receiver from $removalScope. " +
                        if (isConnected && removingActiveReceiver) {
                            "It will also be disconnected from the current stream. "
                        } else {
                            ""
                        } +
                        "Its saved AirPlay access remains on this phone, and a scan can " +
                        "add it again.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (removingActiveReceiver && (isConnected || isConnecting)) {
                            if (isConnected && selectedReceiverAddresses.size > 1) {
                                pendingReceiverAddresses = setOf(removingAddress)
                                removeReceiverFromStream(context, removingAddress)
                            } else {
                                autoStartAttempted = true
                                stopService(context)
                                pendingReceiverAddresses = emptySet()
                                isConnected = false
                                isConnecting = false
                            }
                        }
                        prefsManager.removeAirPlayDeviceFromNetwork(removing, currentSsid)
                        val remainingKnown = prefsManager.getKnownAirPlayDevices(currentSsid)
                        knownDevices = remainingKnown
                        val remainingSelected = selectedReceiverAddresses.filterTo(mutableSetOf()) {
                            parseIpAndPort(it).first != removing.ip
                        }
                        val focusedAddress = selectedDevice?.let(::preferredReceiverAddress)
                        val next = remainingKnown.firstOrNull {
                            preferredReceiverAddress(it) == focusedAddress &&
                                focusedAddress in remainingSelected
                        } ?: remainingKnown.firstOrNull {
                            preferredReceiverAddress(it) in remainingSelected
                        } ?: remainingKnown.firstOrNull()
                        selectedDevice = next
                        selectedReceiverAddresses = if (remainingSelected.isNotEmpty()) {
                            remainingSelected
                        } else {
                            next?.let(::preferredReceiverAddress)?.let(::setOf).orEmpty()
                        }
                        receiverReachabilityByAddress = receiverReachabilityByAddress.filterKeys {
                            parseIpAndPort(it).first != removing.ip
                        }
                        if (next != null) {
                            receiverProtocol = next.preferredProtocol
                            updateIpAddress(preferredReceiverAddress(next))
                            isAddingDevice = false
                        } else {
                            receiverProtocol = AirPlayProtocol.AIRPLAY_1
                            updateIpAddress("")
                            isAddingDevice = true
                        }
                        receiverPendingRemoval = null
                    },
                ) {
                    Text(
                        if (isConnected && removingActiveReceiver) {
                            "Disconnect and remove"
                        } else {
                            "Удалить"
                        },
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { receiverPendingRemoval = null }) {
                    Text("Отмена")
                }
            },
        )
    }

    // Auto-scroll to bottom
    LaunchedEffect(statusLogs.size) {
        listState.animateScrollToItem(statusLogs.size - 1)
    }

    LaunchedEffect(isScanning) {
        if (isScanning) {
            hasSearched = true
            discovery.discoverDevices().collect {
                discoveredDevices = it
                receiverReachabilityByAddress = receiverReachabilityByAddress +
                    it.associate { device ->
                        preferredReceiverAddress(device) to ReceiverReachability.REACHABLE
                    }
            }
        }
    }

    LaunchedEffect(isScanning) {
        if (isScanning) {
            delay(15_000)
            isScanning = false
        }
    }

    // Older versions knew receivers globally. Attach only receivers that are
    // reachable on this Wi-Fi and still report the remembered stable identity.
    LaunchedEffect(currentSsid) {
        if (!currentSsid.isUsableNetworkName()) return@LaunchedEffect
        val scopedIps = prefsManager.getKnownAirPlayDevices(currentSsid)
            .map(AirPlayDevice::ip)
            .toSet()
        val candidates = prefsManager.getKnownAirPlayDevices()
            .filterNot { it.ip in scopedIps }
            .filterNot { prefsManager.isAirPlayDeviceRemovedFromNetwork(it, currentSsid) }
        if (candidates.isEmpty()) return@LaunchedEffect

        val reachable = coroutineScope {
            candidates.map { device ->
                async(Dispatchers.IO) {
                    val (host, port) = parseIpAndPort(preferredReceiverAddress(device))
                    val info = runCatching {
                        AirPlayReceiverProbe(host, port).getInfo()
                    }.getOrNull()
                    val identityMatches = info != null && (
                        device.receiverId == null || device.receiverId in info.receiverIds
                    )
                    device to info?.takeIf { identityMatches }
                }
            }.awaitAll()
        }
        var changed = false
        reachable.forEach { (device, info) ->
            if (info != null) {
                prefsManager.saveAirPlayCapabilities(
                    device.copy(
                        name = info.name ?: device.name,
                        receiverId = info.receiverId ?: device.receiverId,
                    ),
                    currentSsid,
                )
                changed = true
            }
        }
        if (changed) {
            knownDevices = prefsManager.getKnownAirPlayDevices(currentSsid)
        }
    }

    // MediaProjection Launcher
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            startService(
                context = context,
                resultCode = result.resultCode,
                data = result.data!!,
                rawIp = ipAddress,
                volume = volume,
                useAirPlay2 = receiverProtocol == AirPlayProtocol.AIRPLAY_2,
                useTransientAirPlay2 = receiverProtocol == AirPlayProtocol.AIRPLAY_2 &&
                    selectedDevice?.airPlay2RequiresPassword == false,
                airPlay2Password = airPlay2Password.takeIf { it.isNotEmpty() },
                receiverAddresses = selectedReceiverAddresses.toList(),
                receiverDelaysMs = receiverDelaysMs,
            )
            isConnected = true
            isConnecting = false
        } else {
            isConnecting = false
            Toast.makeText(context, "Захват звука не разрешен", Toast.LENGTH_SHORT).show()
        }
    }

    // Permissions Launcher
    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val audioGranted = permissions[android.Manifest.permission.RECORD_AUDIO]
            ?: hasPermission(context, android.Manifest.permission.RECORD_AUDIO)
        if (audioGranted) {
            requestMediaProjection(context, launcher)
        } else {
            isConnecting = false
            Toast.makeText(
                context,
                "Playback capture permission is required by Android",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // TV prototype: start once when a remembered receiver is verified or reachable.
    LaunchedEffect(receiverReachability, ipAddress, isConnected, isConnecting) {
        if (!autoStartAttempted && !isConnected && !isConnecting &&
            initialIpAddress.isNotBlank() && ipAddress == initialIpAddress &&
            (receiverReachability == ReceiverReachability.VERIFIED ||
                receiverReachability == ReceiverReachability.REACHABLE)) {
            delay(2000)
            autoStartAttempted = true
            isConnecting = true
            if (hasPermission(context, android.Manifest.permission.RECORD_AUDIO)) {
                requestMediaProjection(context, launcher)
            } else {
                permissionsLauncher.launch(arrayOf(android.Manifest.permission.RECORD_AUDIO))
            }
        }
    }

    val scanPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            isScanning = true
        } else {
            Toast.makeText(context, "Требуется доступ к ближайшим устройствам", Toast.LENGTH_SHORT).show()
        }
    }

    val notificationAccessLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        nowPlayingAccessEnabled = isNowPlayingAccessEnabled(context)
        context.startService(
            Intent(context, AudioCaptureService::class.java).apply {
                action = AudioCaptureService.ACTION_REFRESH_NOW_PLAYING
            },
        )
    }

    val findReceivers: () -> Unit = {
        if (!isAddingDevice && knownDevices.isNotEmpty()) {
            addDeviceReturnState = AddDeviceReturnState(
                device = selectedDevice,
                receiverAddresses = selectedReceiverAddresses,
                protocol = receiverProtocol,
                ipAddress = ipAddress,
            )
            if (!isConnected) {
                selectedDevice = null
                selectedReceiverAddresses = emptySet()
                receiverProtocol = AirPlayProtocol.AIRPLAY_1
                ipAddress = ""
            }
            showManualEntry = false
            showReceiverOptions = false
            isAddingDevice = true
        } else if (isScanning) {
            isScanning = false
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                scanPermissionLauncher.launch(android.Manifest.permission.NEARBY_WIFI_DEVICES)
            } else {
                isScanning = true
            }
        }
    }

    val backgroundBrush = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.background,
            MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
        )
    )

    BackHandler(enabled = tvPage != 0) {
        tvPage = 0
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush)
            .safeDrawingPadding()
            .imePadding()
            .padding(horizontal = 36.dp, vertical = 20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(28.dp)).padding(horizontal = 18.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Lampan TV", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            listOf("Главная", "Устройства", "Звук", "Настройки").forEachIndexed { index, label ->
                if (tvPage == index) Button(onClick = { tvPage = index }) { Text(label) }
                else OutlinedButton(onClick = { tvPage = index }) { Text(label) }
            }
        }
        Box(Modifier.weight(1f)) {
        if (tvPage >= 2) {
            SettingsScreen(
                audioOnly = tvPage == 2,
                streaming = isConnected,
                isDarkTheme = isDarkTheme,
                onToggleTheme = onToggleTheme,
                showDebugInformation = showDebugInformation,
                onShowDebugInformationChanged = { enabled ->
                    showDebugInformation = enabled
                    prefsManager.saveDebugInformationEnabled(enabled)
                },
                nowPlayingInformationEnabled = nowPlayingInformationEnabled,
                mutePhoneMediaEnabled = mutePhoneMediaEnabled,
                phoneMediaMuted = phoneMediaMuted,
                onMutePhoneMediaChanged = { enabled ->
                    mutePhoneMediaEnabled = enabled
                    prefsManager.savePhoneMediaMuteEnabled(enabled)
                    context.startService(Intent(context, AudioCaptureService::class.java).apply {
                        action = AudioCaptureService.ACTION_REFRESH_PHONE_MUTE
                    })
                },
                nowPlayingAccessEnabled = nowPlayingAccessEnabled,
                onNowPlayingInformationChanged = { enabled ->
                    nowPlayingInformationEnabled = enabled
                    prefsManager.saveNowPlayingInformationEnabled(enabled)
                    context.startService(
                        Intent(context, AudioCaptureService::class.java).apply {
                            action = AudioCaptureService.ACTION_REFRESH_NOW_PLAYING
                        },
                    )
                    if (enabled && !nowPlayingAccessEnabled) {
                        notificationAccessLauncher.launch(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                        )
                    }
                },
                onManageNowPlayingAccess = {
                    notificationAccessLauncher.launch(
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                    )
                },
                onBack = { tvPage = 0 },
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            if (tvPage == 0) {
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
                    Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surface))).padding(28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        Box(Modifier.size(110.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) {
                            Column(Modifier.size(78.dp).background(Brush.verticalGradient(listOf(Color(0xFF626873), Color(0xFF242830))), RoundedCornerShape(18.dp)).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Box(Modifier.size(28.dp).background(Color(0xFF171A20), RoundedCornerShape(14.dp)))
                                Spacer(Modifier.height(5.dp))
                                Box(Modifier.size(18.dp).background(Color(0xFF171A20), RoundedCornerShape(9.dp)))
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(selectedDevice?.name ?: "Акустика телевизора", style = MaterialTheme.typography.headlineLarge)
                            StatusPill(isConnected)
                            Text(if (receiverProtocol == AirPlayProtocol.AIRPLAY_1) "AirPlay 1 · ALAC · 16 бит · 44,1 кГц" else "AirPlay 2", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (isConnected) OutlinedButton(onClick = {
                    autoStartAttempted = true
                    stopService(context)
                    pendingReceiverAddresses = emptySet()
                    isConnected = false
                }, modifier = Modifier.fillMaxWidth()) { Text("Отключить трансляцию") }
                else Button(onClick = { tvPage = 1 }, modifier = Modifier.fillMaxWidth()) { Text("Выбрать и подключить колонку") }
            }

            if (tvPage == 1) {
            SectionCard(title = if (isAddingDevice || knownDevices.isEmpty()) "Поиск колонки" else "Выбор колонок") {
                if (knownDevices.isNotEmpty() && !isAddingDevice) {
                    Text(
                        text = "Select one or more to play together.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(knownDevices) { device ->
                            val deviceAddress = preferredReceiverAddress(device)
                            DeviceRow(
                                device = device,
                                selected = deviceAddress in selectedReceiverAddresses &&
                                    (!isAddingDevice || isConnected),
                                status = if (deviceAddress in pendingReceiverAddresses) {
                                    ReceiverReachability.CHECKING
                                } else {
                                    receiverReachabilityByAddress[deviceAddress]
                                },
                                onConfigure = {
                                    showReceiverOptions = true
                                    selectedDevice = device
                                    receiverProtocol = device.preferredProtocol
                                    isAddingDevice = false
                                    addDeviceReturnState = null
                                    isScanning = false
                                    updateIpAddress(deviceAddress)
                                },
                                onRemove = { receiverPendingRemoval = device },
                            ) {
                                val protocol = device.preferredProtocol
                                val port = requireNotNull(device.portFor(protocol))
                                val alreadySelected = deviceAddress in selectedReceiverAddresses
                                if (alreadySelected && selectedReceiverAddresses.size > 1) {
                                    if (isConnected) {
                                        if (pendingReceiverAddresses.isEmpty()) {
                                            pendingReceiverAddresses = setOf(deviceAddress)
                                            removeReceiverFromStream(context, deviceAddress)
                                        }
                                    } else {
                                        val remaining = selectedReceiverAddresses - deviceAddress
                                        selectedReceiverAddresses = remaining
                                        val next = knownDevices.firstOrNull {
                                            preferredReceiverAddress(it) in remaining
                                        }
                                        if (next != null) {
                                            selectedDevice = next
                                            receiverProtocol = next.preferredProtocol
                                            updateIpAddress(preferredReceiverAddress(next))
                                        }
                                    }
                                } else if (!alreadySelected) {
                                    selectedDevice = device
                                    receiverProtocol = protocol
                                    isAddingDevice = false
                                    addDeviceReturnState = null
                                    isScanning = false
                                    updateIpAddress("${device.ip}:$port")
                                    if (isConnected) {
                                        val passwordDraft = airPlay2PasswordDrafts[deviceAddress]
                                        val missingAccess = protocol == AirPlayProtocol.AIRPLAY_2 &&
                                            device.airPlay2RequiresPassword != false &&
                                            !airPlay2CredentialStore.contains(deviceAddress) &&
                                            !airPlay2CredentialStore.containsPassword(deviceAddress) &&
                                            passwordDraft.isNullOrEmpty()
                                        when {
                                            missingAccess -> errorMessage =
                                                "Connect to ${device.name} alone once to save its " +
                                                    "AirPlay 2 password before adding it live"
                                            pendingReceiverAddresses.isEmpty() -> {
                                                pendingReceiverAddresses = setOf(deviceAddress)
                                                addReceiverToStream(
                                                    context,
                                                    deviceAddress,
                                                    passwordDraft,
                                                )
                                            }
                                        }
                                    } else {
                                        selectedReceiverAddresses =
                                            selectedReceiverAddresses + deviceAddress
                                    }
                                } else if (!isConnected) {
                                    selectedReceiverAddresses = emptySet()
                                    selectedDevice = null
                                    showReceiverOptions = false
                                    updateIpAddress("")
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (isAddingDevice || knownDevices.isEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Подключение по Wi-Fi", style = MaterialTheme.typography.titleSmall)
                        if (addDeviceReturnState != null) {
                            TextButton(
                                onClick = {
                                    val previous = addDeviceReturnState
                                    isScanning = false
                                    discoveredDevices = emptyList()
                                    isAddingDevice = false
                                    addDeviceReturnState = null
                                    if (previous != null) {
                                        selectedDevice = previous.device
                                        selectedReceiverAddresses = previous.receiverAddresses
                                        receiverProtocol = previous.protocol
                                        updateIpAddress(previous.ipAddress)
                                    }
                                    focusManager.clearFocus()
                                },
                            ) {
                                Text("Отмена")
                            }
                        }
                    }
                    Text(
                        text = "Keep your phone and AirPlay speaker or TV on the same Wi-Fi network.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = findReceivers,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        Text(if (isScanning) "Остановить поиск" else "Найти колонки")
                    }
                    if (isScanning) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Поиск колонок AirPlay…", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            "Nothing showing up? Check that your speaker is on and AirPlay is enabled.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (
                        (isAddingDevice || knownDevices.isEmpty()) &&
                        discoveredDevices.isNotEmpty()
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Nearby speakers",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(discoveredDevices) { device ->
                                DeviceRow(
                                    device = device,
                                    status = if (
                                        preferredReceiverAddress(device) in pendingReceiverAddresses
                                    ) {
                                        ReceiverReachability.CHECKING
                                    } else {
                                        ReceiverReachability.REACHABLE
                                    },
                                ) {
                                    val rememberedPreference = knownDevices
                                        .firstOrNull { it.ip == device.ip }
                                        ?.protocolPreference
                                    val selected = device.copy(
                                        protocolPreference = rememberedPreference,
                                    )
                                    val protocol = selected.preferredProtocol
                                    val port = requireNotNull(selected.portFor(protocol))
                                    selectedDevice = selected
                                    receiverProtocol = protocol
                                    prefsManager.saveAirPlayCapabilities(selected, currentSsid)
                                    knownDevices = prefsManager.getKnownAirPlayDevices(currentSsid)
                                    isAddingDevice = false
                                    addDeviceReturnState = null
                                    updateIpAddress("${selected.ip}:$port")
                                    isScanning = false
                                    val address = preferredReceiverAddress(selected)
                                    if (isConnected) {
                                        val missingAccess = protocol == AirPlayProtocol.AIRPLAY_2 &&
                                            selected.airPlay2RequiresPassword != false &&
                                            !airPlay2CredentialStore.contains(address) &&
                                            !airPlay2CredentialStore.containsPassword(address)
                                        when {
                                            address in selectedReceiverAddresses -> Unit
                                            missingAccess -> errorMessage =
                                                "Connect to ${selected.name} alone once to save its " +
                                                    "AirPlay 2 password before adding it live"
                                            pendingReceiverAddresses.isEmpty() -> {
                                                pendingReceiverAddresses = setOf(address)
                                                addReceiverToStream(context, address)
                                            }
                                        }
                                    } else {
                                        selectedReceiverAddresses = setOf(address)
                                    }
                                }
                            }
                        }
                    }

                    if (hasSearched && !isScanning && discoveredDevices.isEmpty()) {
                        Text("Колонки не найдены", style = MaterialTheme.typography.titleSmall)
                        Text("Проверьте Wi-Fi и AirPlay колонки, затем повторите поиск или введите адрес.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { showManualEntry = !showManualEntry }) {
                        Text(if (showManualEntry) "Скрыть ручную настройку" else "Ввести адрес вручную")
                    }
                    if (showManualEntry) {
                        OutlinedTextField(
                            value = ipAddress,
                            onValueChange = {
                                val remembered = normalizedReceiverAddress(it)
                                    .takeIf(String::isNotEmpty)
                                    ?.let(prefsManager::getAirPlayCapabilities)
                                selectedDevice = remembered
                                if (remembered != null) {
                                    receiverProtocol = remembered.preferredProtocol
                                    selectedReceiverAddresses =
                                        setOf(preferredReceiverAddress(remembered))
                                    isAddingDevice = false
                                    addDeviceReturnState = null
                                } else {
                                    selectedReceiverAddresses = emptySet()
                                }
                                updateIpAddress(it)
                            },
                            label = { Text("IP-адрес и порт") },
                            placeholder = { Text("192.168.1.20:7000") },
                            supportingText = { Text("Адрес указан в сетевых настройках колонки.") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { focusManager.clearFocus() }
                            ),
                            enabled = !isConnected
                        )
                    }
                }

                if (receiverReachability != ReceiverReachability.NONE) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val reachabilityColor = when (receiverReachability) {
                        ReceiverReachability.VERIFIED,
                        ReceiverReachability.REACHABLE -> RECEIVER_AVAILABLE_COLOR
                        ReceiverReachability.DIFFERENT_RECEIVER,
                        ReceiverReachability.UNREACHABLE -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val reachabilityText = when (receiverReachability) {
                        ReceiverReachability.CHECKING -> "Проверка подключения…"
                        ReceiverReachability.VERIFIED -> "Готово к трансляции"
                        ReceiverReachability.REACHABLE -> "Готово к трансляции"
                        ReceiverReachability.DIFFERENT_RECEIVER -> if (
                            activeReceiverAddresses.size > 1
                        ) {
                            "A selected address belongs to a different receiver"
                        } else {
                            "Different receiver found at this address"
                        }
                        ReceiverReachability.UNREACHABLE -> if (
                            activeReceiverAddresses.size > 1
                        ) {
                            "A selected AirPlay receiver is unavailable"
                        } else {
                            "Колонка недоступна. Проверьте Wi-Fi"
                        }
                        ReceiverReachability.NONE -> ""
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (receiverReachability == ReceiverReachability.CHECKING) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Box(modifier = Modifier.size(8.dp).background(reachabilityColor, MaterialTheme.shapes.small))
                        }
                        Text(
                            text = reachabilityText,
                            style = MaterialTheme.typography.bodySmall,
                            color = reachabilityColor,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                if (selectedDevice != null) {
                    Text(
                        text = if (selectedReceiverAddresses.size > 1) {
                            "${selectedReceiverAddresses.size} speakers selected · group playback is experimental."
                        } else {
                            "Колонка: ${selectedDevice?.name}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (showReceiverOptions) {
                        Text("${selectedDevice?.ip} · ${selectedDevice?.protocolLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { showReceiverOptions = false }) { Text("Скрыть параметры подключения") }
                    }
                    val selectableDevice = selectedDevice
                    if (
                        showReceiverOptions && selectableDevice?.airPlay1Port != null &&
                        selectableDevice.airPlay2Port != null &&
                        selectedReceiverAddresses.size <= 1
                    ) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Протокол трансляции",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                AirPlayProtocol.AIRPLAY_1 to "AirPlay 1",
                                AirPlayProtocol.AIRPLAY_2 to "AirPlay 2",
                            ).forEach { (protocol, label) ->
                                val chooseProtocol = {
                                    val oldAddress = preferredReceiverAddress(selectableDevice)
                                    val updated = selectableDevice.copy(
                                        protocolPreference = protocol,
                                    )
                                    val newAddress = preferredReceiverAddress(updated)
                                    prefsManager.saveAirPlayCapabilities(updated, currentSsid)
                                    knownDevices = prefsManager.getKnownAirPlayDevices(currentSsid)
                                    selectedDevice = updated
                                    receiverProtocol = protocol
                                    selectedReceiverAddresses = if (
                                        oldAddress in selectedReceiverAddresses
                                    ) {
                                        selectedReceiverAddresses - oldAddress + newAddress
                                    } else {
                                        setOf(newAddress)
                                    }
                                    updateIpAddress(newAddress)
                                }
                                if (receiverProtocol == protocol) {
                                    Button(
                                        onClick = {},
                                        modifier = Modifier.weight(1f),
                                        enabled = !isConnected && !isConnecting,
                                    ) { Text(label) }
                                } else {
                                    OutlinedButton(
                                        onClick = chooseProtocol,
                                        modifier = Modifier.weight(1f),
                                        enabled = !isConnected && !isConnecting,
                                    ) { Text(label) }
                                }
                            }
                        }
                        Text(
                            text = "Use AirPlay 1 for most speakers. Try AirPlay 2 if your TV or speaker requires it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (showManualEntry && (isAddingDevice || knownDevices.isEmpty())) {
                    Text("Тип подключения", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val airPlay1Selected = receiverProtocol == AirPlayProtocol.AIRPLAY_1
                        if (airPlay1Selected) {
                            Button(
                                onClick = {},
                                modifier = Modifier.weight(1f),
                                enabled = !isConnected && !isConnecting,
                            ) { Text("AirPlay 1") }
                        } else {
                            OutlinedButton(
                                onClick = { receiverProtocol = AirPlayProtocol.AIRPLAY_1 },
                                modifier = Modifier.weight(1f),
                                enabled = !isConnected && !isConnecting,
                            ) { Text("AirPlay 1") }
                        }

                        if (!airPlay1Selected) {
                            Button(
                                onClick = {},
                                modifier = Modifier.weight(1f),
                                enabled = !isConnected && !isConnecting,
                            ) { Text("AirPlay 2") }
                        } else {
                            OutlinedButton(
                                onClick = { receiverProtocol = AirPlayProtocol.AIRPLAY_2 },
                                modifier = Modifier.weight(1f),
                                enabled = !isConnected && !isConnecting,
                            ) { Text("AirPlay 2") }
                        }
                    }
                }

                if (receiverProtocol == AirPlayProtocol.AIRPLAY_2 && !isConnected && (selectedDevice != null || showManualEntry)) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val needsPassword = selectedDevice?.airPlay2RequiresPassword != false
                    if (hasSavedAirPlay2Password) {
                        Text(
                            text = "AirPlay password saved securely.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (hasSavedAirPlay2Pairing) {
                        Text(
                            text = "AirPlay pairing saved securely.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (needsPassword) {
                        OutlinedTextField(
                            value = airPlay2Password,
                            onValueChange = { password ->
                                airPlay2Password = password
                                val receiver = normalizedReceiverAddress(ipAddress)
                                if (receiver.isNotEmpty()) {
                                    airPlay2PasswordDrafts =
                                        airPlay2PasswordDrafts + (receiver to password)
                                }
                            },
                            label = { Text("Пароль или код AirPlay") },
                            supportingText = {
                                Text(
                                    "Optional. Lampan first tries the standard passwordless " +
                                        "AirPlay setup automatically.",
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { focusManager.clearFocus() },
                            ),
                            enabled = !isConnecting,
                        )
                    } else {
                        Text(
                            text = "This receiver does not require an AirPlay password.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!hasSavedAirPlay2Pairing && !hasSavedAirPlay2Password) {
                        Text(
                            text = "Lampan saves access securely after you connect.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (
                        needsPassword &&
                        !hasSavedAirPlay2Pairing &&
                        !hasSavedAirPlay2Password
                    ) {
                        OutlinedButton(
                            onClick = {
                                val (host, port) = parseIpAndPort(ipAddress)
                                if (host.isEmpty()) {
                                    errorMessage = "Введите IP-адрес колонки"
                                } else {
                                    isConnecting = true
                                    uiScope.launch {
                                        try {
                                            withContext(Dispatchers.IO) {
                                                AirPlay2Client(host, port, appendLog).requestSetupCode()
                                            }
                                        } catch (error: Exception) {
                                            errorMessage = "Setup-code request failed: ${error.message}"
                                            appendLog("[AP2] Setup-code request failed: ${error.message}")
                                        } finally {
                                            isConnecting = false
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isConnecting,
                        ) {
                            Text("Показать код на колонке или ТВ")
                        }
                    } else if (
                        needsPassword &&
                        (hasSavedAirPlay2Pairing || hasSavedAirPlay2Password)
                    ) {
                        TextButton(
                            onClick = { confirmForgetAirPlay2Pairing = true },
                            enabled = !isConnecting,
                        ) {
                            Text("Удалить сохраненный доступ AirPlay 2")
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if ((!isAddingDevice || showManualEntry) && !isConnected) Button(
                        onClick = {
                            val (host, _) = parseIpAndPort(ipAddress)
                            val missingGroupAccess = if (selectedReceiverAddresses.size > 1) {
                                knownDevices.firstOrNull { device ->
                                    val address = preferredReceiverAddress(device)
                                    address in selectedReceiverAddresses &&
                                        device.preferredProtocol == AirPlayProtocol.AIRPLAY_2 &&
                                        device.airPlay2RequiresPassword != false &&
                                        !airPlay2CredentialStore.contains(address) &&
                                        !airPlay2CredentialStore.containsPassword(address) &&
                                        !(address == normalizedReceiverAddress(ipAddress) &&
                                            airPlay2Password.isNotEmpty())
                                }
                            } else {
                                null
                            }
                            when {
                                host.isEmpty() -> {
                                    errorMessage = "Введите IP-адрес колонки"
                                }
                                receiverReachability == ReceiverReachability.DIFFERENT_RECEIVER -> {
                                    errorMessage =
                                        "A different receiver is using this remembered address; " +
                                            "select it from a new scan before streaming"
                                }
                                missingGroupAccess != null -> {
                                    errorMessage =
                                        "Connect to ${missingGroupAccess.name} alone once to save " +
                                            "its AirPlay 2 password before grouping it"
                                }
                                else -> {
                                    errorMessage = null
                                    isConnecting = true
                                    val perms = mutableListOf<String>()
                                    if (!hasPermission(
                                            context,
                                            android.Manifest.permission.RECORD_AUDIO,
                                        )
                                    ) {
                                        perms.add(android.Manifest.permission.RECORD_AUDIO)
                                    }
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        !hasPermission(
                                            context,
                                            android.Manifest.permission.POST_NOTIFICATIONS,
                                        )
                                    ) {
                                        perms.add(android.Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    if (perms.isEmpty()) {
                                        requestMediaProjection(context, launcher)
                                    } else {
                                        permissionsLauncher.launch(perms.toTypedArray())
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        enabled = !isConnected && !isConnecting && ipAddress.isNotBlank(),
                    ) {
                        Text(
                            when {
                                isConnecting -> "Подключение…"
                                receiverReachability == ReceiverReachability.UNREACHABLE -> "Повторить подключение"
                                selectedReceiverAddresses.size > 1 ->
                                    "Трансляция на ${selectedReceiverAddresses.size} колонок"
                                else -> "Начать трансляцию"
                            },
                        )
                    }
                }

                if (!isAddingDevice && knownDevices.isNotEmpty()) {
                    TextButton(onClick = findReceivers, modifier = Modifier.fillMaxWidth()) {
                        Text("Добавить колонку")
                    }
                }

                if (isConnected) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            autoStartAttempted = true
                                stopService(context)
                            pendingReceiverAddresses = emptySet()
                            isConnected = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary
                        )
                    ) {
                        Text("Остановить трансляцию")
                    }
                }
            }

            if (knownDevices.isEmpty() && !showManualEntry && !isScanning) {
                Column(modifier = Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Звук через колонку", style = MaterialTheme.typography.titleMedium)
                    Text("Подключите колонку, разрешите захват звука и запустите воспроизведение.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Некоторые приложения ограничивают захват звука. Возможна небольшая задержка.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            }
            if (tvPage == 0 && isConnected && receiverVolumes.isNotEmpty()) {
                SpeakerVolumeCard(
                    groupPercent = (volume * 100).roundToInt(),
                    levels = receiverVolumes,
                    revision = volumeRevision,
                    acknowledgement = volumeAcknowledgement,
                    names = receiverVolumes.keys.associateWith { address ->
                        prefsManager.getAirPlayCapabilities(address)?.name ?: address
                    },
                    onChange = { address, percent ->
                        val requestId = ++volumeRequestId
                        val intent = Intent(context, AudioCaptureService::class.java).apply {
                            action = "SET_VOLUME"
                            putExtra("VOLUME", percent / 100f)
                            putExtra(AudioCaptureService.EXTRA_VOLUME_REQUEST_ID, requestId)
                            address?.let { putExtra(AudioCaptureService.EXTRA_VOLUME_RECEIVER, it) }
                        }
                        context.startService(intent)
                        requestId
                    },
                )
            }

            if (tvPage == 1 && groupTimingReceivers.size > 1 && groupSyncProfile != null) {
                val profile = requireNotNull(groupSyncProfile)
                if (showCalibration && isConnected) {
                    CalibrationDialog(
                        receivers = groupTimingReceivers,
                        onSaved = { updated ->
                            groupSyncProfile = updated
                            prefsManager.saveGroupSyncProfile(groupTimingKeys, updated)
                        },
                        onDismiss = { showCalibration = false },
                    )
                }
                SpeakerTimingCard(
                    receivers = groupTimingReceivers,
                    profile = profile,
                    isConnected = isConnected,
                    onCalibrate = { showCalibration = true },
                    onSelectReference = { receiverKey ->
                        val updated = profile.selectReference(groupTimingKeys, receiverKey)
                        groupSyncProfile = updated
                        prefsManager.saveGroupSyncProfile(groupTimingKeys, updated)
                        if (isConnected) {
                            setGroupReceiverDelays(
                                context = context,
                                delaysMs = groupTimingReceivers.associate { receiver ->
                                    receiver.address to (updated.delaysMs[receiver.key] ?: 0)
                                },
                            )
                        }
                    },
                    onDelayChange = { receiverKey, delayMs ->
                        groupSyncProfile = profile.withDelay(
                            receiverKeys = groupTimingKeys,
                            receiverKey = receiverKey,
                            delayMs = delayMs,
                        )
                    },
                    onDelayChangeFinished = { receiverKey, delayMs ->
                        val updated = (groupSyncProfile ?: profile).withDelay(
                            receiverKeys = groupTimingKeys,
                            receiverKey = receiverKey,
                            delayMs = delayMs,
                        )
                        groupSyncProfile = updated
                        prefsManager.saveGroupSyncProfile(groupTimingKeys, updated)
                        if (isConnected) {
                            groupTimingReceivers.firstOrNull { it.key == receiverKey }
                                ?.let { receiver ->
                                    setReceiverDelay(
                                        context = context,
                                        receiver = receiver.address,
                                        delayMs = updated.delaysMs[receiver.key] ?: 0,
                                    )
                                }
                        }
                    },
                )
            }

            if (tvPage == 1 && showDebugInformation) SectionCard(title = "Журнал") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Session output",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = ClipData.newPlainText("Lampan Logs", statusLogs.joinToString("\n"))
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(context, "Журнал скопирован", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Text("Копировать")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                Spacer(modifier = Modifier.height(8.dp))

                SelectionContainer {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                    ) {
                        items(statusLogs) { log ->
                            Text(
                                text = log,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace
                                )
                            )
                        }
                    }
                }
            }

            }
        }
        }
        }
    }
}

@Composable
private fun SettingsScreen(
    audioOnly: Boolean,
    streaming: Boolean,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    showDebugInformation: Boolean,
    onShowDebugInformationChanged: (Boolean) -> Unit,
    nowPlayingInformationEnabled: Boolean,
    mutePhoneMediaEnabled: Boolean,
    phoneMediaMuted: Boolean,
    onMutePhoneMediaChanged: (Boolean) -> Unit,
    nowPlayingAccessEnabled: Boolean,
    onNowPlayingInformationChanged: (Boolean) -> Unit,
    onManageNowPlayingAccess: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!audioOnly) SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back),
                        contentDescription = "Назад",
                    )
                }
                Column(modifier = Modifier.padding(start = 4.dp)) {
                    Text("Настройки", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Параметры Lampan TV",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (!audioOnly && BuildConfig.NOW_PLAYING_ENABLED) {
            SectionCard(title = "Сейчас играет") {
                SettingsSwitchRow(
                    title = "Передавать сведения о воспроизведении",
                    description = "Share titles, artists, progress, and available cover art " +
                        "with AirPlay 2 receivers.",
                    checked = nowPlayingInformationEnabled,
                    onCheckedChange = onNowPlayingInformationChanged,
                )
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (nowPlayingAccessEnabled) {
                        "Android Notification Access is granted."
                    } else {
                        "Android Notification Access is required before Lampan can read the " +
                            "active media session."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (nowPlayingAccessEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onManageNowPlayingAccess,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Доступ к уведомлениям")
                }
            }
        }

        if (audioOnly) {
            val context = LocalContext.current
            val prefs = context.getSharedPreferences("tv_latency", Context.MODE_PRIVATE)
            var renderMs by remember { mutableStateOf(prefs.getInt("raop_render_ms", 250)) }
            var leadMs by remember { mutableStateOf(prefs.getInt("lead_ms", 250)) }
            var offsetMs by remember { mutableStateOf(prefs.getInt("raop_offset_ms", 0).coerceIn(-500, 0)) }
            val applyOffset: (Int) -> Unit = { value ->
                offsetMs = value.coerceIn(-500, 0)
                prefs.edit().putInt("raop_offset_ms", offsetMs).apply()
                if (streaming) context.startService(Intent(context, AudioCaptureService::class.java).apply { action = "APPLY_AUDIO_SETTINGS" })
            }
            val apply: (Int, Int) -> Unit = { render, lead ->
                renderMs = render
                leadMs = lead
                prefs.edit().putInt("raop_render_ms", render).putInt("lead_ms", lead).apply()
                if (streaming) context.startService(Intent(context, AudioCaptureService::class.java).apply { action = "APPLY_AUDIO_SETTINGS" })
            }
            SectionCard {
                Text("Звук", style = MaterialTheme.typography.headlineLarge)
                Text("Настройте баланс задержки и устойчивости", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(48) { index ->
                        Box(Modifier.weight(1f).height((8 + (index * 17 % 36)).dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f + (index % 5) * 0.12f), RoundedCornerShape(5.dp)))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(Triple("Мин. задержка", 50, 10), Triple("Кино", 250, 40), Triple("Музыка", 2000, 250)).forEach { (label, render, lead) ->
                        if (renderMs == render && leadMs == lead) Button(onClick = { apply(render, lead) }, modifier = Modifier.weight(1f)) { Text(label) }
                        else OutlinedButton(onClick = { apply(render, lead) }, modifier = Modifier.weight(1f)) { Text(label) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    SectionCard(title = "Буфер AirPlay 1") {
                        Text("$renderMs мс", style = MaterialTheme.typography.headlineLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = { apply((renderMs - 50).coerceAtLeast(50), leadMs) }, enabled = renderMs > 50) { Text("−50") }
                            OutlinedButton(onClick = { apply((renderMs + 50).coerceAtMost(2000), leadMs) }, enabled = renderMs < 2000) { Text("+50") }
                        }
                    }
                }
                Column(Modifier.weight(1f)) {
                    SectionCard(title = "Синхронизация") {
                        Text("$leadMs мс", style = MaterialTheme.typography.headlineLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = { apply(renderMs, (leadMs - 10).coerceAtLeast(10)) }, enabled = leadMs > 10) { Text("−10") }
                            OutlinedButton(onClick = { apply(renderMs, (leadMs + 10).coerceAtMost(250)) }, enabled = leadMs < 250) { Text("+10") }
                        }
                    }
                }
            }
            Text("50–200 мс и опережение менее 40 мс — экспериментальный режим. Колонка может не принять малый буфер или пропускать звук. При сбоях выберите «Кино». Фактическую задержку определяет также приёмник.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Настройки применяются автоматически. При активной трансляции колонка переподключится.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            SectionCard(title = "Коррекция задержки AirPlay 1") {
                Text("$offsetMs мс", style = MaterialTheme.typography.headlineLarge)
                Text("Отрицательное значение запрашивает более раннее воспроизведение на колонке. Не меняет HDMI или видео. Экспериментально: возможны пропуски звука.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { applyOffset(offsetMs - 50) }, enabled = offsetMs > -500) { Text("−50") }
                    OutlinedButton(onClick = { applyOffset(offsetMs - 10) }, enabled = offsetMs > -500) { Text("−10") }
                    OutlinedButton(onClick = { applyOffset(offsetMs + 10) }, enabled = offsetMs < 0) { Text("+10") }
                    OutlinedButton(onClick = { applyOffset(offsetMs + 50) }, enabled = offsetMs < 0) { Text("+50") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { applyOffset(0) }, enabled = offsetMs != 0, modifier = Modifier.weight(1f)) { Text("Сброс 0") }
                    OutlinedButton(onClick = { applyOffset(-100) }, enabled = offsetMs != -100, modifier = Modifier.weight(1f)) { Text("−100") }
                    OutlinedButton(onClick = { applyOffset(-450) }, enabled = offsetMs != -450, modifier = Modifier.weight(1f)) { Text("−450") }
                }
                Text("Начните с −100 мс. При сбоях верните 0 мс; профиль буфера сам по себе эту коррекцию не отменяет.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SectionCard(title = "Проверка HDMI / AirPlay") {
                AvSyncTestControl()
            }
            SectionCard(title = "Системная синхронизация") {
                Text("Проверка возможностей Android и HDMI. Ничего не меняет в системе.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                SystemAudioDiagnosticsControl()
            }
        }
        if (!audioOnly) {
        SectionCard(title = "Трансляция") {
            SettingsSwitchRow(
                title = "Отключать звук ТВ при трансляции",
                description = "Восстанавливать звук после остановки трансляции.",
                checked = mutePhoneMediaEnabled,
                onCheckedChange = onMutePhoneMediaChanged,
            )
        }

        SectionCard(title = "Оформление") {
            SettingsSwitchRow(
                title = "Темная тема",
                description = "Использовать темное оформление.",
                checked = isDarkTheme,
                onCheckedChange = { enabled ->
                    if (enabled != isDarkTheme) onToggleTheme()
                },
            )
        }

        SectionCard(title = "Диагностика") {
            SystemAudioDiagnosticsControl()
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            SettingsSwitchRow(
                title = "Показывать журнал диагностики",
                description = "Показывать журнал на главном экране.",
                checked = showDebugInformation,
                onCheckedChange = onShowDebugInformationChanged,
            )
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "Проверка локального воспроизведения звука.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(
                onClick = {
                    ToneGenerator(AudioManager.STREAM_MUSIC, 60).startTone(
                        ToneGenerator.TONE_CDMA_PIP,
                        350,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !phoneMediaMuted,
            ) {
                Text(if (phoneMediaMuted) "Звук ТВ отключен" else "Воспроизвести тестовый звук")
            }
        }

        SectionCard(title = "Обновление") {
            TvUpdateControl()
        }

        SectionCard(title = "О приложении") {
            AboutRow("Версия", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            AboutRow(
                "Вариант",
                if (BuildConfig.NOW_PLAYING_ENABLED) "Now Playing" else "Standard",
            )
            AboutRow("Тип сборки", BuildConfig.BUILD_TYPE)
            AboutRow(
                "Дата сборки",
                formattedBuildTime(BuildConfig.SOURCE_REVISION_TIME_UTC),
            )
            AboutRow("Package", BuildConfig.APPLICATION_ID)
        }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().tvFocus().toggleable(
            value = checked, role = Role.Switch, onValueChange = onCheckedChange,
        ).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

private fun formattedBuildTime(value: String): String = runCatching {
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z")
        .format(Instant.parse(value).atZone(ZoneId.systemDefault()))
}.getOrDefault(value)

@Composable
private fun HeaderCard(
    title: String,
    subtitle: String,
    isConnected: Boolean,
    currentSsid: String,
    onOpenSettings: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineLarge)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onOpenSettings) {
                Icon(painterResource(R.drawable.ic_settings), contentDescription = "Open settings")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusPill(isConnected)
            if (currentSsid.isNotEmpty() && currentSsid != "<unknown ssid>") {
                Text(currentSsid, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun StatusPill(isConnected: Boolean) {
    val color = if (isConnected) {
        Color(0xFF176638)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val textColor = if (isConnected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = color,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = if (isConnected) "Подключено" else "Не подключено",
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = textColor
        )
    }
}

@Composable
private fun SectionCard(
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = {
                if (title != null) {
                    Text(text = title, style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                }
                content()
            }
        )
    }
}

@Composable
private fun SpeakerTimingCard(
    receivers: List<GroupTimingReceiver>,
    profile: GroupSyncProfile,
    isConnected: Boolean,
    onCalibrate: () -> Unit,
    onSelectReference: (String) -> Unit,
    onDelayChange: (String, Int) -> Unit,
    onDelayChangeFinished: (String, Int) -> Unit,
) {
    val referenceName = receivers.firstOrNull { it.key == profile.referenceKey }?.name
        ?: receivers.first().name
    SectionCard(title = "Синхронизация колонок") {
        OutlinedButton(onClick = onCalibrate, enabled = isConnected) {
            Text("Калибровка через микрофон")
        }
        Text(
            text = "Use the receiver you hear latest as the reference, then delay the " +
                "others until they match. " + if (isConnected) {
                    "Changes are applied when you release a slider."
                } else {
                    "These settings will be used the next time this group streams."
                },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(4.dp))

        receivers.forEachIndexed { index, receiver ->
            if (index > 0) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
            }
            val isReference = receiver.key == profile.referenceKey
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(receiver.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (isReference) {
                            "Reference receiver"
                        } else {
                            "Delayed relative to $referenceName"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isReference) {
                    Text(
                        "Reference",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    TextButton(onClick = { onSelectReference(receiver.key) }) {
                        Text("Выбрать основной")
                    }
                }
            }

            if (!isReference) {
                val delayMs = profile.delaysMs[receiver.key] ?: 0
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { delayMs.toFloat() / MAX_RECEIVER_DELAY_MS },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "$delayMs ms",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = {
                            onDelayChange(
                                receiver.key,
                                delayMs - RECEIVER_DELAY_STEP_MS,
                            )
                            onDelayChangeFinished(
                                receiver.key,
                                delayMs - RECEIVER_DELAY_STEP_MS,
                            )
                        },
                        enabled = delayMs > 0,
                    ) {
                        Text("−5 ms")
                    }
                    TextButton(
                        onClick = {
                            onDelayChange(receiver.key, 0)
                            onDelayChangeFinished(receiver.key, 0)
                        },
                        enabled = delayMs != 0,
                    ) {
                        Text("Сбросить")
                    }
                    TextButton(
                        onClick = {
                            onDelayChange(
                                receiver.key,
                                delayMs + RECEIVER_DELAY_STEP_MS,
                            )
                            onDelayChangeFinished(
                                receiver.key,
                                delayMs + RECEIVER_DELAY_STEP_MS,
                            )
                        },
                        enabled = delayMs < MAX_RECEIVER_DELAY_MS,
                    ) {
                        Text("+5 ms")
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(
    device: AirPlayDevice,
    selected: Boolean = false,
    status: ReceiverReachability? = null,
    onConfigure: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var showDeviceMenu by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    this.selected = selected
                    stateDescription = if (selected) "Selected" else "Not selected"
                }
                .tvFocus()
                .combinedClickable(
                    role = Role.Checkbox,
                    onClick = onClick,
                    onLongClick = if (onConfigure != null || onRemove != null) {
                        { showDeviceMenu = true }
                    } else {
                        null
                    },
                ),
            shape = MaterialTheme.shapes.medium,
            color = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = selected, onCheckedChange = null)
                Spacer(modifier = Modifier.size(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = device.name, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = when (status) {
                            ReceiverReachability.CHECKING -> device.protocolLabel
                            ReceiverReachability.UNREACHABLE -> "Unavailable"
                            ReceiverReachability.DIFFERENT_RECEIVER -> "Address changed"
                            ReceiverReachability.VERIFIED, ReceiverReachability.REACHABLE -> "Available"
                            else -> device.protocolLabel
                        } + if (selected) " · Selected" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (onConfigure != null || onRemove != null) {
                    IconButton(onClick = { showDeviceMenu = true }) {
                        Icon(painterResource(R.drawable.ic_more_vert),
                            contentDescription = "Options for ${device.name}")
                    }
                }
            }
        }
        DropdownMenu(
            expanded = showDeviceMenu,
            onDismissRequest = { showDeviceMenu = false },
        ) {
            onConfigure?.let { configure ->
                DropdownMenuItem(
                    text = { Text("Параметры подключения") },
                    onClick = {
                        showDeviceMenu = false
                        configure()
                    },
                )
            }
            onRemove?.let { remove ->
                DropdownMenuItem(
                    text = { Text("Удалить") },
                    onClick = {
                        showDeviceMenu = false
                        remove()
                    },
                )
            }
        }
    }
}

fun startService(
    context: Context,
    resultCode: Int,
    data: Intent,
    rawIp: String,
    volume: Float,
    useAirPlay2: Boolean = false,
    useTransientAirPlay2: Boolean = false,
    airPlay2Password: String? = null,
    receiverAddresses: List<String> = emptyList(),
    receiverDelaysMs: Map<String, Int> = emptyMap(),
) {
    val (host, port) = parseIpAndPort(rawIp)
    val intent = Intent(context, AudioCaptureService::class.java).apply {
        action = "START"
        putExtra("RESULT_CODE", resultCode)
        putExtra("DATA", data)
        putExtra("HOST", host)
        putExtra("PORT", port)
        putExtra("INITIAL_VOLUME", volume)
        putExtra("AIRPLAY2", useAirPlay2)
        putExtra("AIRPLAY2_TRANSIENT", useTransientAirPlay2)
        airPlay2Password?.let { putExtra("AIRPLAY2_PASSWORD", it) }
        putStringArrayListExtra("RECEIVERS", ArrayList(receiverAddresses))
        putStringArrayListExtra(
            AudioCaptureService.EXTRA_DELAY_RECEIVERS,
            ArrayList(receiverDelaysMs.keys),
        )
        putIntegerArrayListExtra(
            AudioCaptureService.EXTRA_RECEIVER_DELAYS_MS,
            ArrayList(receiverDelaysMs.values),
        )
    }
    ContextCompat.startForegroundService(context, intent)
}

fun stopService(context: Context) {
    val intent = Intent(context, AudioCaptureService::class.java).apply {
        action = "STOP"
    }
    context.startService(intent)
}

private fun addReceiverToStream(
    context: Context,
    receiver: String,
    airPlay2Password: String? = null,
) {
    val intent = Intent(context, AudioCaptureService::class.java).apply {
        action = "ADD_RECEIVER"
        putExtra("RECEIVER", receiver)
        airPlay2Password?.let { putExtra("AIRPLAY2_PASSWORD", it) }
    }
    context.startService(intent)
}

private fun removeReceiverFromStream(context: Context, receiver: String) {
    val intent = Intent(context, AudioCaptureService::class.java).apply {
        action = "REMOVE_RECEIVER"
        putExtra("RECEIVER", receiver)
    }
    context.startService(intent)
}

private fun setReceiverDelay(context: Context, receiver: String, delayMs: Int) {
    val intent = Intent(context, AudioCaptureService::class.java).apply {
        action = AudioCaptureService.ACTION_SET_RECEIVER_DELAY
        putExtra(AudioCaptureService.EXTRA_DELAY_RECEIVER, receiver)
        putExtra(AudioCaptureService.EXTRA_RECEIVER_DELAY_MS, delayMs)
    }
    context.startService(intent)
}

private fun setGroupReceiverDelays(context: Context, delaysMs: Map<String, Int>) {
    val intent = Intent(context, AudioCaptureService::class.java).apply {
        action = AudioCaptureService.ACTION_SET_GROUP_DELAYS
        putStringArrayListExtra(
            AudioCaptureService.EXTRA_DELAY_RECEIVERS,
            ArrayList(delaysMs.keys),
        )
        putIntegerArrayListExtra(
            AudioCaptureService.EXTRA_RECEIVER_DELAYS_MS,
            ArrayList(delaysMs.values),
        )
    }
    context.startService(intent)
}

// Helper function to parse IP and optional port
private fun parseIpAndPort(rawIp: String): Pair<String, Int> {
    val parts = rawIp.split(":")
    return if (parts.size == 2) {
        Pair(parts[0].trim(), parts[1].trim().toIntOrNull() ?: 7000)
    } else {
        Pair(rawIp.trim(), 7000) // Default port 7000
    }
}

internal fun Modifier.tvFocus(): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    this.onFocusChanged { focused = it.isFocused || it.hasFocus }
        .border(3.dp, if (focused) Color(0xFF409CFF) else Color.Transparent, shape)
}

@Composable
private fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: androidx.compose.material3.ButtonColors = ButtonDefaults.buttonColors(),
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    MaterialButton(onClick = onClick, modifier = modifier.tvFocus().heightIn(min = 52.dp),
        enabled = enabled, colors = colors, content = content)
}

@Composable
private fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    MaterialOutlinedButton(onClick = onClick, modifier = modifier.tvFocus().heightIn(min = 48.dp),
        enabled = enabled, content = content)
}

@Composable
private fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    MaterialTextButton(onClick = onClick, modifier = modifier.tvFocus().heightIn(min = 48.dp),
        enabled = enabled, content = content)
}

@Composable
private fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable () -> Unit) {
    MaterialIconButton(onClick = onClick, modifier = modifier.tvFocus().size(52.dp),
        enabled = enabled, content = content)
}
