package com.example.util

import com.example.BuildConfig

/**
 * Feature flags for Spark AI.
 * - `builderEnabled`: true in debug builds, false in release builds until the backend is ready.
 */
object FeatureFlags {
    val builderEnabled: Boolean = BuildConfig.DEBUG
}
