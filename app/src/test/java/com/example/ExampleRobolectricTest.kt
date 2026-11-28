package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.automation.TotpGenerator
import com.example.data.LocalAccountStore
import com.example.data.TelegramConfigRepository
import com.example.export.XlsxExporter
import com.example.model.Country2Fa
import com.example.model.SavedAccountRecord
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("AutoTask", appName)
    }

    @Test
    fun `launches directly into runner and vault without license or admin tabs`() {
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_tab_runner").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_vault").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("nav_tab_license").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("nav_tab_admin").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("runner_tab_1").assertIsDisplayed()
        composeRule.onNodeWithTag("runner_tab_2").assertIsDisplayed()
        composeRule.onNodeWithTag("runner_tab_3").assertIsDisplayed()
        composeRule.onNodeWithTag("runner_tab_4").assertIsDisplayed()
        composeRule.onNodeWithTag("runner_start_all_button").assertIsDisplayed()

        // Switch to Vault and back to Runner smoothly
        composeRule.onNodeWithTag("nav_tab_vault").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_xlsx_button").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_runner").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("runner_tab_1").assertIsDisplayed()
    }

    @Test
    fun `runner hud supports password entry grid focus toggle tab switching and country picker`() {
        composeRule.waitForIdle()

        // Toggle 4x Grid <-> Focus mode
        composeRule.onNodeWithTag("toggle_split_view_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toggle_split_view_button").performClick()
        composeRule.waitForIdle()

        // Switch tabs smoothly
        composeRule.onNodeWithTag("runner_tab_2").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("runner_tab_3").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("runner_tab_4").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("runner_tab_1").performClick()
        composeRule.waitForIdle()

        // Enter password in HUD
        composeRule.onNodeWithTag("runner_password_input").performTextInput("SmoothPass99!")
        composeRule.waitForIdle()

        // Open Country Picker, search, and select United Kingdom
        composeRule.onNodeWithTag("open_country_picker_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("country_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("country_search_input").performTextInput("United Kingdom")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("country_dialog_item_gb").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `viewmodel starts and stops individual and all tabs without license gate`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = MainViewModel(
            deviceId = "DEV-TEST-001",
            telegramConfigRepository = TelegramConfigRepository(context),
            localAccountStore = LocalAccountStore(context)
        )

        assertEquals(4, vm.tabStates.value.size)
        assertFalse(vm.tabStates.value.any { it.isRunning })

        vm.startTab(0, "MetaPass123", Country2Fa.BD)
        assertTrue(vm.tabStates.value[0].isRunning)
        assertEquals(1, vm.tabStates.value.count { it.isRunning })

        vm.stopTab(0)
        assertFalse(vm.tabStates.value[0].isRunning)

        vm.startAllTabs("MetaPass123", Country2Fa.US, staggerMs = 0L)
        ShadowLooper.idleMainLooper()
        assertEquals(4, vm.tabStates.value.count { it.isRunning })

        vm.stopAllTabs()
        ShadowLooper.idleMainLooper()
        assertEquals(0, vm.tabStates.value.count { it.isRunning })
    }

    @Test
    fun `local account store persists and deduplicates accounts cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = LocalAccountStore(context)
        store.clearSavedAccounts()
        store.savePassword("Secret#123")
        store.saveCountry(Country2Fa.CA)
        assertEquals("Secret#123", store.accountPassword.first())
        assertEquals(Country2Fa.CA, store.selectedCountry.first())

        store.upsertSavedAccount(
            SavedAccountRecord(
                phone = "+15551234567",
                password = "Secret#123",
                username = "alex.test1",
                email = "alex1@tempmail.plus",
                country = "CA",
                twoFactorKey = "JBSWY3DPEHPK3PXP"
            )
        )
        store.upsertSavedAccount(
            SavedAccountRecord(
                phone = "+15551234567",
                password = "Secret#123",
                username = "alex.updated",
                email = "alex1@tempmail.plus",
                country = "CA",
                twoFactorKey = "JBSWY3DPEHPK3PXP"
            )
        )
        val saved = store.savedAccounts.first()
        assertEquals(1, saved.size)
        assertEquals("alex.updated", saved.first().username)
        store.clearSavedAccounts()
    }

    @Test
    fun `totp generator produces valid 6 digit codes from base32 secrets`() {
        val raw = "jbsw y3dp ehpk 3pxp"
        assertTrue(TotpGenerator.isValidBase32Secret(raw))
        assertEquals("JBSWY3DPEHPK3PXP", TotpGenerator.sanitizeSecret(raw))
        assertEquals("996554", TotpGenerator.generateTotp("JBSWY3DPEHPK3PXP", nowMillis = 59_000L))
        // RFC 6238 official SHA-1 test vector ("12345678901234567890") at 59s -> 287082
        assertEquals("287082", TotpGenerator.generateTotp("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", nowMillis = 59_000L))
    }

    @Test
    fun `xlsx exporter writes valid workbook zip structure`() {
        val bytes = XlsxExporter.buildAccountsXlsxBytes(
            listOf(
                SavedAccountRecord(
                    phone = "+8801711000000",
                    password = "PassWord99",
                    username = "tester_bd",
                    email = "tester@tempmail.plus",
                    country = "BD",
                    twoFactorKey = "JBSWY3DPEHPK3PXP"
                )
            )
        )
        assertTrue(bytes.isNotEmpty())
        val entryNames = mutableSetOf<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryNames.add(entry.name)
                entry = zis.nextEntry
            }
        }
        assertTrue(entryNames.contains("[Content_Types].xml"))
        assertTrue(entryNames.contains("xl/workbook.xml"))
        assertTrue(entryNames.contains("xl/worksheets/sheet1.xml"))
        assertTrue(entryNames.contains("xl/sharedStrings.xml"))
    }
}

