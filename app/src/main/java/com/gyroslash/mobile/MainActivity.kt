package com.gyroslash.mobile

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.gyroslash.mobile.haptics.PhoneVibrator
import com.gyroslash.mobile.net.ConnectionState
import com.gyroslash.mobile.net.LinkStatus
import com.gyroslash.mobile.net.PhoneConnection
import com.gyroslash.mobile.net.Stick
import com.gyroslash.mobile.sensor.AndroidSensorSource

private enum class AppScreen {
    CALIBRATION,
    GAME
}

class MainActivity : ComponentActivity() {
    private lateinit var connection: PhoneConnection

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connection = PhoneConnection(
            applicationContext,
            AndroidSensorSource(applicationContext),
            PhoneVibrator(applicationContext)::play
        )
        setContent {
            MaterialTheme {
                GyroslashApp(connection)
            }
        }
    }

    override fun onDestroy() {
        connection.close()
        super.onDestroy()
    }
}

@Composable
private fun GyroslashApp(connection: PhoneConnection) {
    val connectionState by connection.state.collectAsState()
    val leftHanded by connection.leftHanded.collectAsState()
    var screen by rememberSaveable { mutableStateOf(AppScreen.CALIBRATION) }
    val view = LocalView.current

    LaunchedEffect(connectionState.status) {
        when (connectionState.status) {
            LinkStatus.CONNECTED -> screen = AppScreen.GAME
            LinkStatus.IDLE, LinkStatus.LOST -> screen = AppScreen.CALIBRATION
            LinkStatus.CONNECTING -> Unit
        }
    }

    val keepScreenOn = screen == AppScreen.GAME || connectionState.status == LinkStatus.CONNECTING
    DisposableEffect(keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (screen) {
            AppScreen.CALIBRATION -> CalibrationScreen(
                state = connectionState,
                onCalibrate = { connection.connect() },
                onCancel = { connection.disconnect() }
            )
            AppScreen.GAME -> GameScreen(
                state = connectionState,
                leftHanded = leftHanded,
                onStick = connection::moveStick,
                onRecenter = { connection.recenter() },
                onDisconnect = { connection.disconnect() }
            )
        }
    }
}

@Composable
private fun CalibrationScreen(
    state: ConnectionState,
    onCalibrate: () -> Unit,
    onCancel: () -> Unit
) {
    val searching = state.status == LinkStatus.CONNECTING
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("GYROSLASH", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(32.dp))
        Text(
            if (searching) {
                "PC aranıyor. PC'de de Kalibrasyon'a bas."
            } else {
                "Telefon ve PC aynı Wi-Fi'da olsun. Önce PC'de Kalibrasyon'a bas, " +
                    "sonra telefonu kılıç gibi ileri doğru tutup buradakine bas."
            }
        )
        Spacer(Modifier.height(24.dp))
        ConnectionStatus(state)
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = if (searching) onCancel else onCalibrate,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (searching) "Vazgeç" else "Kalibrasyon")
        }
    }
}

/**
 * Telefon kılıç gibi tek elle tutulur: alt kısmın tamamı joystick, düğmeler başparmağın
 * yanlışlıkla değmeyeceği üst tarafta.
 */
@Composable
private fun GameScreen(
    state: ConnectionState,
    leftHanded: Boolean,
    onStick: (Stick) -> Unit,
    onRecenter: () -> Boolean,
    onDisconnect: () -> Unit
) {
    // Savururken kenardan gelen "geri" hareketi oyundan çıkarmasın.
    BackHandler { }
    FullScreenWhileShown()

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().weight(0.36f).padding(start = 24.dp, end = 24.dp, top = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ConnectionStatus(state)
                TextButton(onClick = onDisconnect) { Text("Bağlantıyı kes") }
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onRecenter() },
                modifier = Modifier.fillMaxWidth().height(72.dp)
            ) {
                Text("YENİDEN ORTALA", fontSize = 20.sp)
            }
        }
        ThumbStick(
            leftHanded = leftHanded,
            onStick = onStick,
            modifier = Modifier.fillMaxWidth().weight(0.64f)
        )
    }
}

/** Oyun ekranında sistem çubuklarını gizler; başparmak kayınca bildirim ya da gezinme çubuğu açılmasın. */
@Composable
private fun FullScreenWhileShown() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

@Composable
private fun ConnectionStatus(state: ConnectionState) {
    val label = when (state.status) {
        LinkStatus.IDLE -> "Bağlı değil"
        LinkStatus.CONNECTING -> "PC aranıyor"
        LinkStatus.CONNECTED -> "Bağlandı"
        LinkStatus.LOST -> "Koptu"
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        state.detail?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
    }
}
