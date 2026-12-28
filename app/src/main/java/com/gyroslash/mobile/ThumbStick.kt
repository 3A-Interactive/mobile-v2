package com.gyroslash.mobile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.gyroslash.mobile.net.Stick

/** Başparmak bu kadar kayınca joystick sonuna dayanır: elin tutuşu bozulmadan yapılabilen hareket. */
private val REACH = 52.dp
private const val IDLE_SHARE = 0.18f
private val BASE_RADIUS = 78.dp
private val KNOB_RADIUS = 34.dp

// Telefonu alttan kavrayan elin rahat duran başparmak ucu: tutan elin kenarından ve ekranın altından uzaklığı.
private val THUMB_FROM_EDGE = 150.dp
private val THUMB_FROM_BOTTOM = 230.dp

/**
 * Yürüme joystick'i. Merkezi sabit değildir: başparmak nereye konursa orası merkez olur, yani her elin
 * başparmağına oturur. Oyuncu ekrana bakmadan oynar, joystick'i araması gerekmez.
 *
 * Savururken başparmak kayabilir: parmak dışarı taşınca merkez peşinden gelir, geri dönmek için
 * yolun tamamını gerisin geri gitmek gerekmez.
 */
@Composable
fun ThumbStick(leftHanded: Boolean, onStick: (Stick) -> Unit, modifier: Modifier = Modifier) {
    val send by rememberUpdatedState(onStick)
    DisposableEffect(Unit) { onDispose { send(Stick.CENTER) } }

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val home = with(density) {
            val fromEdge = THUMB_FROM_EDGE.toPx().coerceAtMost(width / 2f + KNOB_RADIUS.toPx())
            Offset(
                if (leftHanded) fromEdge else width - fromEdge,
                (height - THUMB_FROM_BOTTOM.toPx()).coerceAtLeast(height / 2f)
            )
        }
        // Son dokunulan yerde bekler; el değişince o elin tarafına döner.
        var center by remember(home) { mutableStateOf(home) }
        var thumb by remember(home) { mutableStateOf<Offset?>(null) }

        val ring = MaterialTheme.colorScheme.outline
        val fill = MaterialTheme.colorScheme.surfaceVariant
        val knob = MaterialTheme.colorScheme.primary

        Canvas(
            Modifier
                .fillMaxSize()
                .systemGestureExclusion()
                .pointerInput(home) {
                    val reach = REACH.toPx()
                    var active: PointerId? = null
                    try {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                // Avuç içi ekrana değebilir: hareketsiz duran dokunuşun yerine yeni konan parmak
                                // geçer, ama yürüten başparmağın elinden joystick'i almaz.
                                val idle = active == null ||
                                    ((thumb ?: center) - center).getDistance() < reach * IDLE_SHARE
                                event.changes.lastOrNull { it.changedToDown() }?.takeIf { idle }?.let {
                                    active = it.id
                                    center = it.position
                                }
                                val change = event.changes.firstOrNull { it.id == active && it.pressed }
                                if (change == null) {
                                    if (active != null) {
                                        active = null
                                        thumb = null
                                        send(Stick.CENTER)
                                    }
                                } else {
                                    val pull = change.position - center
                                    val distance = pull.getDistance()
                                    if (distance > reach) center = change.position - pull * (reach / distance)
                                    val offset = (change.position - center) / reach
                                    thumb = change.position
                                    // Ekranda y aşağı büyür, joystick'te yukarı ileridir.
                                    send(Stick(offset.x, -offset.y))
                                }
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } finally {
                        thumb = null
                        send(Stick.CENTER)
                    }
                }
        ) {
            drawCircle(fill, BASE_RADIUS.toPx(), center)
            drawCircle(ring, BASE_RADIUS.toPx(), center, style = Stroke(3.dp.toPx()))
            drawCircle(knob, KNOB_RADIUS.toPx(), thumb ?: center)
        }
    }
}
