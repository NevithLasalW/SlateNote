package com.slatenote.app

import android.app.Application
import com.slatenote.app.data.AppPreferences
import com.slatenote.app.data.NoteRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application entry point holding only application-scoped repository and preferences.
 * Launches async 30-day trash auto-purge off the main thread.
 */
class SlateNoteApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val repository: NoteRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        NoteRepository(this)
    }

    val preferences: AppPreferences by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AppPreferences(this)
    }

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            repository.purgeOldTrash()
        }
    }
}
