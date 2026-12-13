package ru.protolink.communicator.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import ru.protolink.communicator.util.MessengerStatusStrip

/**
 * MLS5 — Compose-facing bottom status: one visible text; rotates while ≥2 candidates concurrent.
 */
@Composable
fun rememberMessengerBottomStatusText(
    isChatLoading: Boolean,
    isContactsLoading: Boolean,
    ephemeralStatus: String? = null
): String {
    val candidates = remember(isChatLoading, isContactsLoading, ephemeralStatus) {
        MessengerStatusStrip.listConcurrentCandidates(
            isChatLoading = isChatLoading,
            isContactsLoading = isContactsLoading,
            ephemeralStatus = ephemeralStatus
        )
    }
    var clockMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(candidates.size) {
        if (candidates.size < 2) {
            clockMs = 0L
            return@LaunchedEffect
        }
        while (true) {
            delay(MessengerStatusStrip.RotateIntervalMs.toLong())
            clockMs += MessengerStatusStrip.RotateIntervalMs.toLong()
        }
    }
    return MessengerStatusStrip.resolveVisibleStatus(candidates, clockMs)
}
