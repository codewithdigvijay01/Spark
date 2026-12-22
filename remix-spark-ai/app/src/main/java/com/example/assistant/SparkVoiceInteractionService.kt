package com.example.assistant

import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService

/**
 * Digital Assistant VoiceInteractionService bound by the Android OS when Spark AI
 * is selected as the default Digital Assistant app.
 */
class SparkVoiceInteractionService : VoiceInteractionService()

