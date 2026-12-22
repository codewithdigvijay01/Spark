package com.example.assistant

import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService

/**
 * Factory service that creates the [SparkSession] overlay when the user triggers
 * the system Digital Assistant (power-button long-press or corner/home gesture).
 */
class SparkSessionService : VoiceInteractionSessionService() {

    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return SparkSession(this)
    }
}
