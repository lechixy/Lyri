package com.lechixy.lyri.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lechixy.lyri.R
import com.lechixy.lyri.data.releases.GitHubRelease
import com.lechixy.lyri.data.releases.ReleaseDialogMode
import com.lechixy.lyri.data.releases.ReleaseDialogRequest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReleaseDialogTest {
    @get:Rule val compose = createComposeRule()

    private fun text(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test fun anUpdateCanBePutOffAndNotesOnlyClosed() {
        compose.setContent {
            var mode by remember { mutableStateOf(ReleaseDialogMode.UpdateAvailable) }
            val release = GitHubRelease("v2.0.0", name = "Release test", body = "# Heading\n\n- **Bold**", publishedAt = "2026-12-01T10:00:00Z")
            MaterialTheme { ReleaseDialog(ReleaseDialogRequest(mode, release)) { mode = ReleaseDialogMode.WhatsNew } }
        }
        compose.onNodeWithText(text(R.string.release_update)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.release_update_available)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.release_later)).performClick()
        compose.onNodeWithText(text(android.R.string.ok)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.release_whats_new)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.release_update)).assertDoesNotExist()
    }
}
