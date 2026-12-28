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
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodesWithText("53 $").fetchSemanticsNodes().size == 2
        }
        awaitText(activity.getString(R.string.account)).performClick()
        awaitText("Demo · USD").assertIsDisplayed()
        assertTrue(FirebaseApp.getApps(activity).isEmpty())
    }

    private fun awaitText(text: String) = with(compose) {
        waitUntil(timeoutMillis = 30_000) {
            onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText(text)
    }
}
