package com.pieceofsheit.watchremote.phone

import com.pieceofsheit.watchremote.shared.InstalledApp
import com.pieceofsheit.watchremote.shared.Paths
import com.pieceofsheit.watchremote.shared.PhoneStatus
import com.pieceofsheit.watchremote.shared.RemoteCommand
import com.pieceofsheit.watchremote.shared.Routine
import com.pieceofsheit.watchremote.shared.RoutineStep
import com.pieceofsheit.watchremote.shared.RoutineValidator
import com.pieceofsheit.watchremote.shared.StepType
import com.pieceofsheit.watchremote.shared.WatchBattery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProtocolTest {
    @Test fun routineStepRoundTripsAccessibilityFields() {
        val step = RoutineStep(
            type = StepType.ACCESSIBILITY_CLICK,
            x = 5000,
            y = 2500,
            selector = """{"viewId":"com.app:id/send"}""",
            action = "click",
        )
        assertEquals(step, RoutineStep.fromJson(step.toJson()))
    }

    @Test fun phoneStatusRoundTripsBatteryAndRecording() {
        val status = PhoneStatus(
            connected = true,
            batteryPercent = 82,
            batteryCharging = true,
            secureLock = true,
            recording = true,
            recordedSteps = 3,
            dndOn = true,
            name = "Pixel 9",
        )
        assertEquals(status, PhoneStatus.fromJson(status.toJson()))
    }

    @Test fun phoneStatusNameIsOptionalAndCapped() {
        assertNull(PhoneStatus.fromJson("""{"connected":true}""")!!.name)
        val longName = "a".repeat(120)
        val parsed = PhoneStatus.fromJson("""{"connected":true,"name":"$longName"}""")!!
        assertEquals(80, parsed.name!!.length)
        assertNull(PhoneStatus.fromJson("""{"connected":true,"name":"   "}""")!!.name)
    }

    @Test fun remoteCommandRoundTripsWatchBattery() {
        val command = RemoteCommand(
            cmd = StepType.GET_STATUS,
            watchBatteryPercent = 64,
            watchCharging = false,
        )
        assertEquals(command, RemoteCommand.fromJson(command.toJson()))
    }

    @Test fun watchBatteryRoundTrips() {
        val battery = WatchBattery(percent = 64, charging = true)
        assertEquals(battery, WatchBattery.fromJson(battery.toJson()))
    }

    @Test fun batteryPathsAreStable() {
        assertEquals("/remote/battery/request", Paths.BATTERY_REQUEST)
        assertEquals("/remote/battery", Paths.BATTERY)
    }

    @Test fun androidAppActionsAreStable() {
        assertEquals("CLOSE_ALL_APPS", StepType.CLOSE_ALL_APPS)
        assertEquals("MINIMIZE_ALL_APPS", StepType.MINIMIZE_ALL_APPS)
    }

    @Test fun remoteCommandRoundTripsAndroidAppAction() {
        val command = RemoteCommand(cmd = StepType.CLOSE_ALL_APPS)
        assertEquals(command, RemoteCommand.fromJson(command.toJson()))
    }

    @Test fun installedAppListRoundTripsAndValidatesRoutines() {
        val apps = listOf(
            InstalledApp("com.spotify.music", "Spotify"),
            InstalledApp("com.google.android.youtube", "YouTube"),
        )
        assertEquals(apps, InstalledApp.listFromJson(InstalledApp.listToJson(apps)))

        val step = RoutineStep(StepType.OPEN_APP, text = "com.spotify.music", label = "Spotify")
        assertEquals(step, RoutineStep.fromJson(step.toJson()))

        val valid = Routine("id-1", "Morning", listOf(step, RoutineStep(StepType.DELAY, 2000)), 1)
        assertNull(RoutineValidator.validate(valid))

        val badDelay = Routine("id-2", "Bad", listOf(RoutineStep(StepType.DELAY, 10)), 1)
        assertNotNull(RoutineValidator.validate(badDelay))

        val badUrl = Routine("id-3", "Bad url", listOf(RoutineStep(StepType.OPEN_URL, text = "ftp://x")), 1)
        assertNotNull(RoutineValidator.validate(badUrl))
    }

    @Test fun installedAppsFilterMatchesNameAndPackage() {
        val list = listOf(
            LaunchableApp("com.spotify.music", "Spotify", null),
            LaunchableApp("com.whatsapp", "WhatsApp", null),
        )
        assertEquals(1, InstalledApps.filter(list, "spot").size)
        assertEquals(1, InstalledApps.filter(list, "whatsapp").size)
        assertEquals(2, InstalledApps.filter(list, " ").size)

        val apks = listOf(
            InstalledApkEntry("com.example.calc", "Calculator", "1.2", "/data/app/calc.apk", 4_200_000L, false),
            InstalledApkEntry("com.example.big", "Mega Game", "2.0", "/data/app/big.apk", 50_000_000L, true),
        )
        assertEquals(1, InstalledApps.filterApks(apks, "calc").size)
        assertEquals(1, InstalledApps.filterApks(apks, "mega").size)
        assertEquals(2, InstalledApps.filterApks(apks, "").size)
    }
}
