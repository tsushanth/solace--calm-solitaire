package com.factory.solacecalmsolitaire.premium

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.factory.solacecalmsolitaire.billing.BillingManager
import com.factory.solacecalmsolitaire.billing.BillingProducts
import com.factory.solacecalmsolitaire.util.MainDispatcherRule
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import android.app.Application

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class PremiumManagerTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    /** Each test gets its own DataStore file, so cached premium state cannot leak between tests. */
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val context: Application = ApplicationProvider.getApplicationContext()

    /**
     * A fresh preferences store on the test scheduler. It lives in runTest's backgroundScope, so it
     * is closed when the test ends and its work runs when the test advances the scheduler.
     */
    private fun TestScope.newStore(): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = backgroundScope) {
            File(tempFolder.root, "solace_premium.preferences_pb")
        }

    private fun fakeBillingManager(
        owned: MutableStateFlow<Set<String>> = MutableStateFlow(emptySet()),
        synced: MutableStateFlow<Boolean> = MutableStateFlow(false)
    ): BillingManager {
        val manager = mockk<BillingManager>(relaxed = true)
        every { manager.ownedProductIds } returns owned
        every { manager.hasSyncedOnce } returns synced
        return manager
    }

    @Test
    fun `initial state is not premium until cache loads`() = runTest {
        val store = newStore()
        val premiumManager = PremiumManager(context, fakeBillingManager(), store)

        premiumManager.isLoaded.test {
            assertFalse(awaitItem())
            assertTrue(awaitItem())
        }
        assertFalse(premiumManager.isPremium.value)
    }

    @Test
    fun `syncing owned products flips isPremium to true`() = runTest {
        val store = newStore()
        val owned = MutableStateFlow<Set<String>>(emptySet())
        val synced = MutableStateFlow(false)
        val premiumManager = PremiumManager(context, fakeBillingManager(owned, synced), store)

        premiumManager.isPremium.test {
            assertFalse(awaitItem())
            owned.value = setOf(BillingProducts.YEARLY)
            synced.value = true
            assertTrue(awaitItem())
        }
    }

    @Test
    fun `synced with no owned products keeps isPremium false`() = runTest {
        val store = newStore()
        val owned = MutableStateFlow<Set<String>>(emptySet())
        val synced = MutableStateFlow(false)
        val premiumManager = PremiumManager(context, fakeBillingManager(owned, synced), store)

        premiumManager.isLoaded.test { awaitItem(); awaitItem() }
        synced.value = true

        assertFalse(premiumManager.isPremium.value)
    }

    @Test
    fun `activeTier reflects owned product matching a premium tier`() = runTest {
        val store = newStore()
        val owned = MutableStateFlow<Set<String>>(emptySet())
        val synced = MutableStateFlow(false)
        val premiumManager = PremiumManager(context, fakeBillingManager(owned, synced), store)

        premiumManager.activeTier.test {
            assertEquals(null, awaitItem())
            owned.value = setOf(BillingProducts.LIFETIME)
            assertEquals(com.factory.solacecalmsolitaire.billing.PremiumTier.LIFETIME, awaitItem())
        }
    }

    @Test
    fun `premium status persists across manager instances`() = runTest {
        val store = newStore()
        val owned = MutableStateFlow<Set<String>>(emptySet())
        val synced = MutableStateFlow(false)
        val first = PremiumManager(context, fakeBillingManager(owned, synced), store)

        first.isPremium.test {
            assertFalse(awaitItem())
            owned.value = setOf(BillingProducts.MONTHLY)
            synced.value = true
            assertTrue(awaitItem())
        }
        runCurrent() // let the first manager finish writing the entitlement to the store

        val second = PremiumManager(context, fakeBillingManager(), store)
        second.isLoaded.test {
            assertFalse(awaitItem())
            assertTrue(awaitItem())
        }
        assertTrue(second.isPremium.value)
    }

    @Test
    fun `markInitialPaywallSeen persists flag`() = runTest {
        val store = newStore()
        val premiumManager = PremiumManager(context, fakeBillingManager(), store)

        premiumManager.hasSeenInitialPaywall.test {
            assertFalse(awaitItem())
            premiumManager.markInitialPaywallSeen()
            assertTrue(awaitItem())
        }
    }
}
