package com.pieceofsheit.watchremote.wear

import android.content.Context
import com.pieceofsheit.watchremote.shared.BeamKind
import com.pieceofsheit.watchremote.shared.DeviceInfo
import com.pieceofsheit.watchremote.shared.EcosystemSnapshot
import com.pieceofsheit.watchremote.shared.NowPlaying

/**
 * Builds the small ecosystem snapshot the watch shares with the phone so the
 * phone's dashboard can show Watch / Phone / PC / TV state without talking to
 * the PC or TV directly.
 */
object WatchEcosystemPublisher {
    fun build(context: Context): EcosystemSnapshot {
        val app = context.applicationContext
        val phoneState = WatchRepository.phone.value
        val status = WatchRepository.status.value
        val battery = WatchBatteryReader.read(app)
        val ble = BleServer.state.value
        val lan = WifiPcClient.state.value
        val tv = WifiTvClient.state.value
        BeamRepository.ensureLoaded(app)
        val files = BeamRepository.items.value
        val transport = OutgoingCommandQueue.transport.value
        val pending = OutgoingCommandQueue.pending.value.size
        val watchDetail = buildList {
            transport?.let { add(it.label) }
            if (pending > 0) add("$pending queued")
            if (WatchRepository.ringing.value) add("Ringing")
            WatchRepository.timerLabel.value?.let { add("Timer $it") }
        }.joinToString(" · ").takeIf { it.isNotBlank() }

        val watch = DeviceInfo(
            role = "watch",
            name = WatchIdentity.name(app),
            paired = phoneState.paired,
            connected = phoneState.link == LinkState.Connected,
            batteryPercent = battery?.percent,
            charging = battery?.charging,
            detail = watchDetail,
            freeBytes = runCatching { app.filesDir.usableSpace }.getOrDefault(0L).coerceAtLeast(0L),
        )

        val phone = DeviceInfo(
            role = "phone",
            name = phoneState.name ?: status?.name,
            paired = phoneState.paired,
            connected = phoneState.link == LinkState.Connected,
            batteryPercent = status?.batteryPercent?.takeIf { it >= 0 },
            charging = status?.batteryCharging,
            detail = status?.mediaTitle?.takeIf { it.isNotBlank() }?.let { title ->
                if (status.mediaPlaying) "Playing $title" else title
            },
            freeBytes = status?.freeBytes,
        )

        val pcConnected = lan.link == LinkState.Connected || ble.link == LinkState.Connected
        val pc = DeviceInfo(
            role = "pc",
            name = lan.pcName?.takeIf { it.isNotBlank() } ?: ble.pcName,
            paired = lan.paired || ble.paired,
            connected = pcConnected,
            detail = when {
                lan.link == LinkState.Connected -> "Wi-Fi"
                ble.link == LinkState.Connected -> "Bluetooth"
                else -> null
            },
        )

        val tvInfo = DeviceInfo(
            role = "tv",
            name = tv.tvName,
            paired = tv.paired,
            connected = tv.link == LinkState.Connected,
        )

        return EcosystemSnapshot(
            watch = watch,
            phone = phone,
            pc = pc,
            tv = tvInfo,
            watchNowPlaying = WatchMusicController.currentNowPlaying(),
            pcNowPlaying = PcMediaState.nowPlaying.value,
            watchFiles = files.map { it.name },
            watchAudio = files.filter { it.kind == BeamKind.AUDIO }.map { it.name },
        )
    }

    suspend fun publish(context: Context): Boolean {
        val snapshot = runCatching { build(context) }.getOrNull() ?: return false
        return WatchRemoteClient.sendEcosystem(context.applicationContext, snapshot)
    }
}
