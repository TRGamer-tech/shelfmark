package ch.schmidtbit.shelfmark.ui.components

import android.content.ComponentCallbacks2
import ch.schmidtbit.shelfmark.ui.paper.Pieces
import ch.schmidtbit.shelfmark.ui.paper.ShadowPicture

/**
 * Gives back what is only kept to be quick, up to eighty megabytes, once nobody looks at the app. Android ends the largest apps in the background first, and who comes
 * back to one that was ended waits for all of it to start again. What is on the screen is held by the screen itself and is there at once.
 *
 * [level] is what Android says (see [ComponentCallbacks2.onTrimMemory]). As soon as the app is out of sight goes what is worked out or read away from the main
 * thread when it is needed again. What a page would have to wait for stays until the app is one of those in the background that may be ended.
 */
internal fun letPicturesGo(level: Int) {
    if (level < ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) return
    LightCabinet.clear()
    ReliefMaps.letGo()
    WallTiles.keep(1)
    if (level < ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) return
    SoftShades.clear()
    SetWords.clear()
    OrnamentPictures.forget()
    WallSwatches.forget()
    Pieces.forget()
    ShadowPicture.forget()
}
