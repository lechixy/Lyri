package com.lechixy.lyri.screens.settings

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.data.playback.MediaSessionSource
import com.lechixy.lyri.data.settings.LocalSettingsRepository
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.data.settings.SettingsRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsHostTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val file = File(context.cacheDir, "settings-host-test.preferences_pb")
    private lateinit var repository: SettingsRepository

    private fun text(id: Int) = context.getString(id)

    @Before fun setUp() {
        file.delete()
        repository = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { file })
    }

    @After fun tearDown() {
        scope.cancel()
        file.delete()
    }

    private lateinit var viewModel: SettingsViewModel

    private fun show(width: Int = 400) {
        viewModel = SettingsViewModel(repository, MediaSessionSource(context, repository, scope), context)
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalSettingsRepository provides repository) {
                    Box(Modifier.requiredSize(width.dp, 700.dp)) { SettingsHost(null, viewModel) }
                }
            }
        }
    }

    @Test fun aboutStandsBelowTheSections() {
        show()
        compose.onNodeWithText(text(R.string.settings_appearance)).assertIsDisplayed()
        // About is no entry of its own; its cards follow the sections on the same page.
        compose.onNodeWithText(text(R.string.settings_about)).assertDoesNotExist()
        val list = compose.onNode(hasScrollAction())
        list.performScrollToNode(hasText(text(R.string.settings_made_by)))
        compose.onNodeWithText(text(R.string.settings_made_by)).assertIsDisplayed()
        list.performScrollToNode(hasText(text(R.string.settings_changelog)))
        compose.onNodeWithText(text(R.string.settings_changelog)).assertIsDisplayed()
    }

    @Test fun aSectionOpensWithItsOwnBackButton() {
        show()
        compose.onNodeWithText(text(R.string.settings_appearance)).performClick()
        compose.onNodeWithText(text(R.string.settings_theme)).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.settings_back)).performClick()
        compose.onNodeWithText(text(R.string.settings_theme)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.settings_general)).assertIsDisplayed()
    }

    @Test fun aSwitchIsStoredAndCanBeReset() {
        show()
        compose.onNodeWithText(text(R.string.settings_appearance)).performClick()
        val reset = context.getString(R.string.settings_reset_value, text(R.string.settings_particles))
        compose.onNodeWithContentDescription(reset).assertDoesNotExist()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text(R.string.settings_particles)))
        compose.onNodeWithText(text(R.string.settings_particles)).performClick()
        compose.waitUntil(5_000) { !stored() }
        compose.onNodeWithContentDescription(reset).performClick()
        compose.waitUntil(5_000) { stored() }
        compose.onNodeWithContentDescription(reset).assertDoesNotExist()
    }

    private fun stored() = runBlocking { repository.get(SettingsKeys.PARTICLES).first() }

    @Test fun theTourOpensAgain() {
        show()
        compose.onNodeWithText(text(R.string.settings_general)).performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text(R.string.settings_tour)))
        compose.onNodeWithText(text(R.string.settings_tour)).performClick()
        compose.runOnIdle { assertEquals(true, viewModel.tourAgain.value) }
        viewModel.completeOnboarding()
        assertEquals(false, viewModel.tourAgain.value)
        compose.waitUntil(5_000) { runBlocking { repository.settings.first() }.onboardingDone }
    }

    @Test fun searchFindsASettingInsideASection() {
        show()
        compose.onNode(hasSetTextAction()).performTextInput(text(R.string.settings_app_language))
        compose.onNodeWithText("${text(R.string.settings_general)} · ${text(R.string.settings_group_language)}").assertIsDisplayed()
        assertEquals(null, runBlocking { repository.settings.first() }.allowedPackages)
    }

    @Test fun aWideWindowShowsTheSectionsBesideThePage() {
        show(width = 900)
        compose.onNodeWithText(text(R.string.settings_made_by)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.settings_appearance)).performClick()
        compose.onNodeWithText(text(R.string.settings_theme)).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.settings_back)).assertDoesNotExist()
    }
}
