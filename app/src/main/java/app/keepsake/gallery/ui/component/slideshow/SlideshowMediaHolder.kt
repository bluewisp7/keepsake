package app.keepsake.gallery.ui.component.slideshow

import android.content.Context
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Project: Keepsake
 * File: SlideshowMediaHolder
 *
 * Hands a selection-based slideshow its media list. Callers put the list here and navigate to the
 * `slideshow` route, which carries no uris: a large selection encoded into the route string could
 * exceed navigation limits. The list lives only in memory (never in a route or saved state), so a
 * slideshow restored after process death finds nothing and shows its empty state.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** One hand-over; [id] tells a newer hand-over apart from the one a leaving slideshow clears. */
data class SlideshowMediaSession(val id: Long, val mediaUris: List<SlideshowMedia>)

@Singleton
class SlideshowMediaHolder @Inject constructor() {

    @Volatile
    var session: SlideshowMediaSession? = null
        private set

    private var nextSessionId = 1L

    /** Stores [mediaUris] in the caller's order; the slideshow shuffles only if its setting says so. */
    @Synchronized
    fun handOver(mediaUris: List<SlideshowMedia>): SlideshowMediaSession =
        SlideshowMediaSession(nextSessionId++, mediaUris.toList()).also { session = it }

    /**
     * Forgets the list of session [sessionId]. A slideshow is cleared after its exit animation, so
     * by then a new slideshow may already have been handed over; that newer list is kept.
     */
    @Synchronized
    fun clear(sessionId: Long) {
        if (session?.id == sessionId) session = null
    }
}

/** Lets navigation code reach the singleton holder without adding it to every caller's ViewModel. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SlideshowMediaHolderEntryPoint {
    fun slideshowMediaHolder(): SlideshowMediaHolder
}

fun slideshowMediaHolder(context: Context): SlideshowMediaHolder =
    EntryPointAccessors
        .fromApplication(context.applicationContext, SlideshowMediaHolderEntryPoint::class.java)
        .slideshowMediaHolder()
