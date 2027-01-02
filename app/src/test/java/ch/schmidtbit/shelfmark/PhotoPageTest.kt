package ch.schmidtbit.shelfmark

import android.Manifest
import android.app.Application
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.camera.FocusRing
import ch.schmidtbit.shelfmark.ui.camera.LightSwitch
import ch.schmidtbit.shelfmark.ui.camera.PhotoCapture
import ch.schmidtbit.shelfmark.ui.camera.PicturePage
import ch.schmidtbit.shelfmark.ui.camera.Touch
import ch.schmidtbit.shelfmark.ui.camera.WithCameraPermission
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.quotes.LinePicker
import ch.schmidtbit.shelfmark.ui.theme.ShelfmarkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** The page a photo is taken on, and the lines that came out of it. There is no camera here, a wall of paper stands in for it. */
class PhotoPageTest : PaperPageTest() {
    private fun allowed() = shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.CAMERA)

    @Test fun thePageShowsWhereItIsSharp() {
        allowed()
        var light by mutableStateOf(false)
        var ring by mutableStateOf<Touch?>(Touch(Offset(540f, 1100f)))
        show {
            PicturePage(
                stringResource(R.string.quote_photo_hint), onBack = { }, beside = { LightSwitch(light) { light = it } },
                picture = { Box(Modifier.fillMaxSize().background(Color(0xFFD8D2C2))) { ring?.let { FocusRing(it) { ring = null } } } },
            ) { }
        }
        waitForTag("torch")
        shot("paper_photo_day")
        tap("torch")
        assertTrue(light)
        // Once the camera has it the ring goes by itself, and also if the camera never answers.
        ring = Touch(Offset(540f, 1100f), sharp = true)
        waitFor { ring == null }
        ring = Touch(Offset(300f, 700f))
        waitFor { ring == null }
    }

    @Test fun aPhotoCanBeTakenWithLight() {
        allowed()
        show { PhotoCapture("Fotografiere die Seite", onCaptured = { }, onClose = { }) }
        waitForTag("shutter")
        compose.onNodeWithTag("torch").assertIsDisplayed()
        tap("torch")
    }

    @Test fun aBlurryPhotoCanBeTakenAgain() {
        var again = 0
        show { LinePicker(listOf("Ich darf mich nicht fürchten."), onDismiss = { }, onAgain = { again++ }) { } }
        waitForTag("photoAgain")
        shot("paper_pick_lines_blurry_day")
        tap("photoAgain")
        assertEquals(1, again)
    }

    @Test fun theTicksOfAPhotoThatIsGoneAreNotPutOnTheNextOne() {
        // Android ended the app while the lines were open. It keeps the ticks, and the lines are gone: the next photo has others, and more.
        val photo = mutableStateOf(List(3) { "Zeile $it" })
        val phone = StateRestorationTester(compose)
        var taken = ""
        phone.setContent {
            CompositionLocalProvider(LocalContainer provides container, LocalMotion provides false) { ShelfmarkTheme("paper") { LinePicker(photo.value, onDismiss = { }) { taken = it } } }
        }
        rest()
        compose.onNodeWithText("Zeile 1").performClick()
        rest()
        photo.value = List(5) { "Satz $it" }
        phone.emulateSavedInstanceStateRestore()
        rest()
        compose.onNodeWithText("Satz 4").assertIsDisplayed().performClick()
        rest()
        compose.onNodeWithText("Übernehmen").performClick()
        rest()
        assertEquals("Satz 4", taken)
    }

    @Test fun whoeverRefusedTheCameraForGoodIsLedToTheSettingsOfThePhone() {
        // Android says no by itself, without asking anybody.
        val silent = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { dispatchResult(requestCode, false) }
        }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = silent }
        show { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { WithCameraPermission { } } }
        waitForText("Shelfmark darf die Kamera nicht verwenden.")
        tap("allowCamera")
        val opened = shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).nextStartedActivity
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened.action)
        assertEquals("package:ch.schmidtbit.shelfmark", opened.dataString)
    }
}
