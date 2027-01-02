package com.factory.solacecalmsolitaire.viewmodel

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.factory.solacecalmsolitaire.TestSolaceApplication
import com.factory.solacecalmsolitaire.data.datastore.GameSettings
import com.factory.solacecalmsolitaire.data.datastore.SettingsDataStore
import com.factory.solacecalmsolitaire.data.repository.StatsRepository
import com.factory.solacecalmsolitaire.engine.GameState
import com.factory.solacecalmsolitaire.model.PileId
import com.factory.solacecalmsolitaire.model.freshDeck
import com.factory.solacecalmsolitaire.premium.PremiumManager
import com.factory.solacecalmsolitaire.util.MainDispatcherRule
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * [GameViewModel] runs on [Dispatchers.Main][kotlinx.coroutines.Dispatchers.Main], which the
 * [MainDispatcherRule] swaps for a [StandardTestDispatcher][kotlinx.coroutines.test.StandardTestDispatcher].
 * `runTest` shares that dispatcher's scheduler, so the game clock (an endless `delay(1000)` loop)
 * runs on virtual time and tests drive it with [advanceTimeBy]/[runCurrent].
 *
 * Because the clock never ends on its own, `runTest`'s final drain of the scheduler would spin
 * forever if the clock were still running. Every coroutine test therefore goes through
 * [runGameTest], which always stops the clock before the test body returns to `runTest`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = TestSolaceApplication::class)
class GameViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var app: TestSolaceApplication
    private lateinit var settingsFlow: MutableStateFlow<GameSettings>
    private lateinit var isPremium: MutableStateFlow<Boolean>
    private lateinit var isLoaded: MutableStateFlow<Boolean>
    private lateinit var hasSeenPaywall: MutableStateFlow<Boolean>
    private lateinit var statsRepository: StatsRepository

    private fun createViewModel(): GameViewModel = GameViewModel(app)

    /**
     * Runs [block] under [runTest] with a fresh [GameViewModel] on virtual time, then stops the
     * game clock so `runTest` can finish. Pending work at the current virtual time is flushed
     * first, so nothing queued by the test (for example a settings emission that starts a new
     * game) can restart the clock after it has been stopped.
     */
    private fun runGameTest(block: suspend TestScope.(GameViewModel) -> Unit) = runTest {
        val viewModel = createViewModel()
        try {
            block(viewModel)
        } finally {
            runCurrent()
            viewModel.pauseTimer()
        }
    }

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()

        settingsFlow = MutableStateFlow(GameSettings())
        val settingsDataStore = mockk<SettingsDataStore>(relaxed = true)
        every { settingsDataStore.settings } returns settingsFlow
        app.settingsDataStoreOverride = settingsDataStore

        statsRepository = mockk(relaxed = true)
        app.statsRepositoryOverride = statsRepository

        isPremium = MutableStateFlow(false)
        isLoaded = MutableStateFlow(false)
        hasSeenPaywall = MutableStateFlow(false)
        val premiumManager = mockk<PremiumManager>(relaxed = true)
        every { premiumManager.isPremium } returns isPremium
        every { premiumManager.isLoaded } returns isLoaded
        every { premiumManager.hasSeenInitialPaywall } returns hasSeenPaywall
        app.premiumManagerOverride = premiumManager
    }

    @Test
    fun `initial state has started a new game once construction settles`() = runGameTest { viewModel ->
        runCurrent()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(0, state.game.moves)
        assertFalse(state.canUndo)
        assertEquals(FREE_UNDO_LIMIT, state.freeUndosRemaining)
    }

    @Test
    fun `onStockTap draws from stock and enables undo`() = runGameTest { viewModel ->
        runCurrent()
        viewModel.uiState.test {
            awaitItem() // settled initial state

            viewModel.onStockTap()

            val afterDraw = awaitItem()
            assertEquals(1, afterDraw.game.moves)
            assertTrue(afterDraw.canUndo)
        }
    }

    @Test
    fun `requestUndo with no history returns NoHistory`() = runGameTest { viewModel ->
        runCurrent()
        assertEquals(UndoOutcome.NoHistory, viewModel.requestUndo())
    }

    @Test
    fun `free undo allowance is 10 per game`() {
        assertEquals(10, FREE_UNDO_LIMIT)
    }

    @Test
    fun `free users are capped at FREE_UNDO_LIMIT undos per game`() = runGameTest { viewModel ->
        runCurrent()
        viewModel.uiState.test {
            awaitItem() // settled initial state

            repeat(FREE_UNDO_LIMIT + 1) {
                viewModel.onStockTap()
                awaitItem()
            }

            repeat(FREE_UNDO_LIMIT) {
                assertEquals(UndoOutcome.Performed, viewModel.requestUndo())
                awaitItem()
            }
            assertEquals(0, viewModel.uiState.value.freeUndosRemaining)
            assertEquals(UndoOutcome.LimitReached, viewModel.requestUndo())
        }
    }

    @Test
    fun `premium users have unlimited undos`() = runGameTest { viewModel ->
        runCurrent()
        viewModel.uiState.test {
            awaitItem() // settled initial state

            isPremium.value = true
            assertTrue(awaitItem().isPremium)

            repeat(FREE_UNDO_LIMIT + 2) {
                viewModel.onStockTap()
                awaitItem()
            }
            repeat(FREE_UNDO_LIMIT + 2) {
                assertEquals(UndoOutcome.Performed, viewModel.requestUndo())
                awaitItem()
            }
            assertEquals(FREE_UNDO_LIMIT, viewModel.uiState.value.freeUndosRemaining)
        }
    }

    @Test
    fun `startNewGame resets undo history and free undo count`() = runGameTest { viewModel ->
        runCurrent()
        viewModel.uiState.test {
            awaitItem() // settled initial state

            viewModel.onStockTap()
            awaitItem()
            viewModel.requestUndo()
            awaitItem()

            viewModel.startNewGame()
            val afterNewGame = awaitItem()
            assertFalse(afterNewGame.canUndo)
            assertEquals(FREE_UNDO_LIMIT, afterNewGame.freeUndosRemaining)
        }
    }

    @Test
    fun `first launch paywall shows for free users who have not seen it`() = runGameTest { viewModel ->
        runCurrent()
        viewModel.uiState.test {
            awaitItem() // settled initial state

            isLoaded.value = true
            val withPaywall = awaitItem()
            assertTrue(withPaywall.showFirstLaunchPaywall)
        }
    }

    @Test
    fun `first launch paywall does not show once already seen`() {
        hasSeenPaywall.value = true
        runGameTest { viewModel ->
            runCurrent()
            viewModel.uiState.test {
                val initial = awaitItem()
                assertFalse(initial.showFirstLaunchPaywall)

                isLoaded.value = true
                runCurrent()
                expectNoEvents()
            }
        }
    }

    @Test
    fun `first launch paywall does not show for premium users`() {
        isPremium.value = true
        runGameTest { viewModel ->
            runCurrent()
            viewModel.uiState.test {
                val initial = awaitItem()
                assertTrue(initial.isPremium)

                isLoaded.value = true
                runCurrent()
                expectNoEvents()
            }
        }
    }

    @Test
    fun `consumeFirstLaunchPaywallFlag hides paywall and persists the flag`() = runGameTest { viewModel ->
        runCurrent()
        viewModel.uiState.test {
            awaitItem() // settled initial state
            isLoaded.value = true
            assertTrue(awaitItem().showFirstLaunchPaywall)

            viewModel.consumeFirstLaunchPaywallFlag()
            assertFalse(awaitItem().showFirstLaunchPaywall)
        }
        runCurrent()
        coVerify { app.premiumManager.markInitialPaywallSeen() }
    }

    @Test
    fun `setSoundEnabled delegates to settings data store`() = runGameTest { viewModel ->
        runCurrent()

        viewModel.setSoundEnabled(false)
        runCurrent()

        coVerify { app.settingsDataStore.setSoundEnabled(false) }
    }

    @Test
    fun `undo never rewinds elapsed time`() = runGameTest { viewModel ->
        runCurrent()

        viewModel.onStockTap()
        advanceTimeBy(5_000)
        runCurrent()
        val before = viewModel.uiState.value.game.elapsedSeconds
        assertTrue(before >= 5)

        assertEquals(UndoOutcome.Performed, viewModel.requestUndo())
        assertTrue(viewModel.uiState.value.game.elapsedSeconds >= before)
    }

    @Test
    fun `undoing a winning move resumes the timer`() = runGameTest { viewModel ->
        runCurrent()

        // Every card on the foundations except the last king, which sits on tableau 0.
        val deck = freshDeck().map { it.copy(isFaceUp = true) }
        val lastKing = deck.last()
        val foundations = deck.dropLast(1).groupBy { it.suit }.values.toList()
        val nearWon = GameState(
            foundations = foundations,
            tableau = List(7) { if (it == 0) listOf(lastKing) else emptyList() },
            elapsedSeconds = 42
        )
        injectGame(viewModel, nearWon)

        viewModel.onCardTap(PileId.Tableau(0), 0)
        assertTrue(viewModel.uiState.value.game.isWon)

        assertEquals(UndoOutcome.Performed, viewModel.requestUndo())
        val afterUndo = viewModel.uiState.value.game
        assertFalse(afterUndo.isWon)
        assertEquals(42, afterUndo.elapsedSeconds)

        advanceTimeBy(3_000)
        runCurrent()
        assertTrue(viewModel.uiState.value.game.elapsedSeconds > 42)
    }

    @Suppress("UNCHECKED_CAST")
    private fun injectGame(viewModel: GameViewModel, game: GameState) {
        val field = GameViewModel::class.java.getDeclaredField("_uiState").apply { isAccessible = true }
        val flow = field.get(viewModel) as MutableStateFlow<GameUiState>
        flow.value = flow.value.copy(game = game)
    }

    @Test
    fun `setDrawCount delegates to settings data store`() = runGameTest { viewModel ->
        runCurrent()

        viewModel.setDrawCount(1)
        runCurrent()

        coVerify { app.settingsDataStore.setDrawCount(1) }
    }

    @Test
    fun `setCalmMode delegates to settings data store`() = runGameTest { viewModel ->
        runCurrent()

        viewModel.setCalmMode(true)
        runCurrent()

        coVerify { app.settingsDataStore.setCalmMode(true) }
    }

    @Test
    fun `startNewGame uses the saved draw count preference`() = runGameTest { viewModel ->
        runCurrent()
        viewModel.onStockTap() // a move has been played, so no immediate redeal

        settingsFlow.value = GameSettings(drawCount = 1)
        runCurrent()
        assertEquals(1, viewModel.uiState.value.preferredDrawCount)
        assertEquals(3, viewModel.uiState.value.game.drawCount)

        viewModel.startNewGame()
        assertEquals(1, viewModel.uiState.value.game.drawCount)
    }

    @Test
    fun `calm mode setting emission updates uiState`() = runGameTest { viewModel ->
        runCurrent()
        assertFalse(viewModel.uiState.value.calmMode)

        settingsFlow.value = GameSettings(calmMode = true)
        runCurrent()

        assertTrue(viewModel.uiState.value.calmMode)
    }

    @Test
    fun `four-color suits setting flows to uiState and toggling persists`() = runGameTest { viewModel ->
        runCurrent()
        assertFalse(viewModel.uiState.value.fourColorSuits)

        settingsFlow.value = GameSettings(fourColorSuits = true)
        runCurrent()
        assertTrue(viewModel.uiState.value.fourColorSuits)

        viewModel.setFourColorSuits(false)
        runCurrent()
        coVerify { app.settingsDataStore.setFourColorSuits(false) }
    }

    @Test
    fun `changing draw count with no moves played redeals immediately`() = runGameTest { viewModel ->
        runCurrent()
        assertEquals(0, viewModel.uiState.value.game.moves)
        assertEquals(3, viewModel.uiState.value.game.drawCount)

        settingsFlow.value = GameSettings(drawCount = 1)
        runCurrent()

        val state = viewModel.uiState.value
        assertEquals(1, state.preferredDrawCount)
        assertEquals(1, state.game.drawCount)
        assertEquals(0, state.game.moves)
    }

    @Test
    fun `pauseTimer stops the clock and resumeTimer restarts it`() = runGameTest { viewModel ->
        runCurrent()
        advanceTimeBy(3_500)
        val beforePause = viewModel.uiState.value.game.elapsedSeconds
        assertTrue(beforePause > 0)

        viewModel.pauseTimer()
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(beforePause, viewModel.uiState.value.game.elapsedSeconds)

        viewModel.resumeTimer()
        advanceTimeBy(3_500)
        assertTrue(viewModel.uiState.value.game.elapsedSeconds > beforePause)
    }

    @Test
    fun `resumeTimer does not restart the clock on a won game`() = runGameTest { viewModel ->
        runCurrent()
        viewModel.pauseTimer()

        @Suppress("UNCHECKED_CAST")
        val state = GameViewModel::class.java.getDeclaredField("_uiState")
            .apply { isAccessible = true }
            .get(viewModel) as MutableStateFlow<GameUiState>
        val wonGame = state.value.game.copy(
            foundations = freshDeck().chunked(13),
            elapsedSeconds = 42
        )
        state.value = state.value.copy(game = wonGame)
        assertTrue(state.value.game.isWon)

        viewModel.resumeTimer()
        val timerJob = GameViewModel::class.java.getDeclaredField("timerJob")
            .apply { isAccessible = true }
            .get(viewModel)
        assertEquals(null, timerJob)
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(42, viewModel.uiState.value.game.elapsedSeconds)
    }

    @Test
    fun `startDailyDeal gives the same deal on the same day and a new one on another day`() = runGameTest { viewModel ->
        runCurrent()
        assertFalse(viewModel.uiState.value.isDailyDeal)

        viewModel.startDailyDeal(epochDay = 20_000L)
        val first = viewModel.uiState.value
        assertTrue(first.isDailyDeal)
        assertEquals(3, first.game.drawCount)

        viewModel.startDailyDeal(epochDay = 20_000L)
        val again = viewModel.uiState.value.game
        assertEquals(first.game.tableau, again.tableau)
        assertEquals(first.game.stock, again.stock)

        viewModel.startDailyDeal(epochDay = 20_001L)
        val nextDay = viewModel.uiState.value.game
        assertFalse(first.game.tableau == nextDay.tableau && first.game.stock == nextDay.stock)

        viewModel.startNewGame()
        assertFalse(viewModel.uiState.value.isDailyDeal)
    }

    @Test
    fun `startDailyDeal uses the given draw count over the stored preference`() = runGameTest { viewModel ->
        runCurrent()
        assertEquals(3, viewModel.uiState.value.preferredDrawCount)

        viewModel.startDailyDeal(epochDay = 20_000L, drawCount = 1)
        val state = viewModel.uiState.value
        assertTrue(state.isDailyDeal)
        assertEquals(1, state.game.drawCount)
    }
}
