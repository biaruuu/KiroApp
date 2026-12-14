package com.biaruuu.kiro.data.stream

/** The audio a stream carries, by the same rule the player uses: "Japanese", "English" or "Filipino". */
fun StreamSource.audioName(): String = when {
    !isDub -> "Japanese"
    providerName.startsWith("Filipino") -> "Filipino"
    else -> "English"
}

/** Order of the audio choices in the download picker. */
val DOWNLOAD_AUDIO_ORDER = listOf("Japanese", "English", "Filipino")
