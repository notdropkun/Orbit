package com.pieceofsheit.watchremote.phone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

class RecorderStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val routine = Recorder.stopAndSave(context)
        Toast.makeText(
            context,
            routine?.let { "Saved ${it.name}" } ?: "Nothing recorded",
            Toast.LENGTH_SHORT,
        ).show()
    }
}
