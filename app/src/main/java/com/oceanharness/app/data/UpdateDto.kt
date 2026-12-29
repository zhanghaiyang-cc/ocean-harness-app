package com.oceanharness.app.data

import kotlinx.serialization.Serializable

@Serializable
data class ClientReleaseDto(
    val available: Boolean = false,
    val platform: String = "",
    val arch: String = "",
    val versionCode: Int = 0,
    val versionName: String = "",
    val releaseNotes: String = "",
    val fileName: String = "",
    val sizeBytes: Long = 0,
    val sha256: String = "",
    val downloadUrl: String = "",
    val publishedAt: String? = null,
)
