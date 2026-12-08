package xx.netkit

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.about.About
import dev.about.AboutConfig
import dev.updater.AboutUpdater
import dev.updater.Updater
import dev.updater.UpdaterConfig
import xx.netkit.ui.DnsScreen
import xx.netkit.ui.HomeScreen
import xx.netkit.ui.HttpScreen
import xx.netkit.ui.IpCalcScreen
import xx.netkit.ui.MtrScreen
import xx.netkit.ui.PingScreen
import xx.netkit.ui.PortScanScreen
import xx.netkit.ui.TracerouteScreen
import xx.netkit.ui.WifiScreen
import xx.netkit.ui.WolScreen
import xx.netkit.ui.LanScreen
import xx.netkit.ui.initialHost
import xx.netkit.ui.NetKitTheme
import xx.netkit.ui.SettingsScreen
import xx.netkit.ui.WindowDark
import xx.netkit.ui.WindowLight
import xx.netkit.ui.accentAt
import xx.netkit.ui.isDarkTheme

// One description of this app's release, for the silent check at start-up and
// the About dialog's button alike.
val UPDATER_CONFIG = UpdaterConfig(appKey = "netkit", repo = "NetKit")

class MainActivity : ComponentActivity() {

    private val connection: ConnectionViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(localizedContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppSettings.load(this)
        // Before the start-up check, so an update dialog is already in the app's accent.
        applyDialogAccent()
        // Looks for a newer build and asks before it downloads anything.
        Updater.checkOnStart(this, UPDATER_CONFIG)
        applyWindowTheme()

        setContent {
            val themeMode by AppSettings.themeMode.collectAsState()
            val accentIndex by AppSettings.accentIndex.collectAsState()
            // The window is outside the composition: a theme changed in
            // Settings is carried out to the bars by hand.
            LaunchedEffect(themeMode) { applyWindowTheme() }
            // The shared dialogs are outside it too, and read the accent when they open.
            LaunchedEffect(accentIndex) { applyDialogAccent() }

            NetKitTheme(themeMode, accentIndex) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    MainScreen(connection, onAbout = ::showAbout, onClose = ::finish)
                }
            }
        }
    }

    /** The connection is watched only while the app is on screen. */
    override fun onStart() {
        super.onStart()
        connection.start()
    }

    override fun onStop() {
        connection.stop()
        super.onStop()
    }

    /**
     * The window background before the first frame and the colour the system
     * bar icons are drawn for, both following the app's theme rather than the
     * system's — the same as in Steps.
     */
    private fun applyWindowTheme() {
        val systemInDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val dark = isDarkTheme(AppSettings.themeMode.value, systemInDark)
        window.setBackgroundDrawable((if (dark) WindowDark else WindowLight).toArgb().toDrawable())
        val style = if (dark) {
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    /** The accent the About and update dialogs are drawn in: the one picked in Settings. */
    private fun applyDialogAccent() {
        About.accent = accentAt(AppSettings.accentIndex.value).toArgb()
    }

    private fun showAbout() {
        About.show(
            this,
            AboutConfig(
                repo = UPDATER_CONFIG.repoName,
                buildDate = BuildConfig.BUILD_DATE,
                updates = AboutUpdater(UPDATER_CONFIG),
            ),
        )
    }
}

@Composable
private fun MainScreen(connection: ConnectionViewModel, onAbout: () -> Unit, onClose: () -> Unit) {
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    // A tool opened from the LAN scanner: the host it starts with, and back returns to the scan.
    var handoffHost by rememberSaveable { mutableStateOf<String?>(null) }
    var returnTo by rememberSaveable { mutableStateOf<Screen?>(null) }
    val back = {
        screen = returnTo ?: Screen.HOME
        returnTo = null
        handoffHost = null
    }
    // Every screen but the list goes back to the list (or to the scan it came
    // from); the list itself lets back leave the app as usual.
    BackHandler(enabled = screen != Screen.HOME, onBack = back)

    Scaffold(
        topBar = {
            AppTopBar(
                screen = screen,
                onBack = back,
                onSettings = {
                    screen = Screen.SETTINGS
                    returnTo = null
                    handoffHost = null
                },
                onAbout = onAbout,
                onClose = onClose,
            )
        },
    ) { innerPadding ->
        val body = Modifier.fillMaxSize().padding(innerPadding)
        Box(body) {
            when (screen) {
                Screen.HOME -> HomeScreen(connection, onOpen = { screen = it })
                Screen.SETTINGS -> SettingsScreen()
                Screen.IP_CALC -> IpCalcScreen(initial = ownSubnet(connection))
                Screen.PING -> PingScreen(viewModel(), initial = handoffHost ?: initialHost())
                Screen.TRACEROUTE -> TracerouteScreen(viewModel(), initial = handoffHost ?: initialHost())
                Screen.MTR -> MtrScreen(viewModel(), initial = handoffHost ?: initialHost())
                Screen.PORTS -> PortScanScreen(viewModel(), initial = handoffHost ?: initialHost())
                Screen.WIFI -> WifiScreen(viewModel())
                Screen.WOL -> WolScreen(viewModel())
                Screen.HTTP -> HttpScreen(viewModel(), initial = handoffHost ?: initialHost())
                Screen.LAN -> LanScreen(viewModel(), onOpenTool = { tool, host ->
                    handoffHost = host
                    returnTo = Screen.LAN
                    screen = tool
                })
                Screen.DNS -> DnsScreen(viewModel(), viewModel(), initial = handoffHost ?: initialHost())
            }
        }
    }
}

/** The phone's first IPv4 address with its prefix, "192.168.1.5/24", or null with none. */
private fun ownSubnet(connection: ConnectionViewModel): String? =
    connection.state.value.info?.ipv4?.firstOrNull()?.let { (address, prefix) -> "$address/$prefix" }

/**
 * On the list: the X that closes the app, the app's name, and the ⋮ menu.
 * Elsewhere: back to the list and the screen's name; on Settings also the (i)
 * that opens About, as in the other apps here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppTopBar(
    screen: Screen,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
    onClose: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    TopAppBar(
        navigationIcon = {
            if (screen == Screen.HOME) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close))
                }
            } else {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            }
        },
        title = { Text(stringResource(screen.titleRes), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.primary,
            titleContentColor = Color.White,
            navigationIconContentColor = Color.White,
            actionIconContentColor = Color.White,
        ),
        actions = {
            when (screen) {
                Screen.HOME -> Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_options))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.settings)) },
                            onClick = {
                                menuOpen = false
                                onSettings()
                            },
                        )
                    }
                }
                Screen.SETTINGS -> IconButton(onClick = onAbout) {
                    Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.about))
                }
                else -> Unit
            }
        },
    )
}
