package com.biaruuu.kiro.data.stream

/** The audio a stream carries, by the same rule the player uses: "Japanese", "English" or "Filipino". */
fun StreamSource.audioName(): String = when {
    !isDub -> "Japanese"
    providerName.startsWith("Filipino") -> "Filipino"
    else -> "English"
}

/** The two audios a person can pick when downloading, in the order the picker lists them. */
val DOWNLOAD_AUDIO_ORDER = listOf("English", "Japanese")

/** What the picker, the setting and the dialogs call each audio. */
fun audioLabel(audio: String): String = when (audio) {
    "English" -> "English Dub"
    "Japanese" -> "Japanese Dub"
    "Filipino" -> "Filipino Dub"
    else -> audio
}
