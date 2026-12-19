package io.github.pranavm716.vgmixr.data.settings

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import io.github.pranavm716.vgmixr.domain.playback.LengthCapSetting
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * [LengthCapSetting] in SharedPreferences. One instance, so a change in now playing reaches the
 * playback service at once. A length the app no longer offers reads as the default.
 */
@Singleton
class PrefsLengthCapSetting @Inject constructor(@ApplicationContext context: Context) :
    LengthCapSetting {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val current = MutableStateFlow(
        LengthCap(
            on = prefs.getBoolean(ON, false),
            seconds = prefs.getInt(SECONDS, LengthCap.DEFAULT_SECONDS)
                .takeIf { it in LengthCap.LENGTHS } ?: LengthCap.DEFAULT_SECONDS
        )
    )

    override val cap: StateFlow<LengthCap> = current.asStateFlow()

    override fun set(cap: LengthCap) {
        prefs.edit {
            putBoolean(ON, cap.on)
            putInt(SECONDS, cap.seconds)
        }
        current.value = cap
    }

    private companion object {
        const val PREFS = "settings"
        const val ON = "length_cap_on"
        const val SECONDS = "length_cap_seconds"
    }
}
