package soft.divan.financemanager

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.firebase.FirebaseApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import soft.divan.financemanager.feature.auth.impl.R as AuthResources
import soft.divan.financemanager.presenter.MainActivity
import soft.divan.financemanager.feature.settings.impl.R as SettingsResources

class OfflineDemoTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun guestCanOpenSampleAccountsWithoutInternetPermission() {
        val activity = compose.activity
        assertEquals("soft.divan.financemanager.demo", activity.packageName)
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            activity.checkSelfPermission(Manifest.permission.INTERNET)
        )
        awaitText(activity.getString(AuthResources.string.demo_start)).performClick()
        awaitText(activity.getString(R.string.account)).performClick()
        awaitText("Demo · USD").assertIsDisplayed()
        awaitText("5700 $").assertIsDisplayed()
        assertTrue(FirebaseApp.getApps(activity).isEmpty())
        awaitText(activity.getString(R.string.settings)).performClick()
        awaitText(activity.getString(SettingsResources.string.program_notes)).assertIsDisplayed()
        val sync = activity.getString(SettingsResources.string.synchronization)
        compose.onNodeWithText(sync).assertDoesNotExist()
        awaitText(activity.getString(SettingsResources.string.program_notes)).performClick()
        awaitText(activity.getString(SettingsResources.string.demo_privacy)).assertIsDisplayed()
    }

    private fun awaitText(text: String) = with(compose) {
        waitUntil(timeoutMillis = 30_000) {
            onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText(text)
    }
}
