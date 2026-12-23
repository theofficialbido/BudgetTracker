package app.budgetsync

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import app.budgetsync.ui.isDarkFor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import app.budgetsync.ui.AccountScreen
import app.budgetsync.ui.AddExpenseScreen
import app.budgetsync.ui.BudgetTheme
import app.budgetsync.ui.CategoryDetailScreen
import app.budgetsync.ui.CheckInScreen
import app.budgetsync.ui.DebtsScreen
import app.budgetsync.ui.FloatingTabBar
import app.budgetsync.ui.LocalTabBarPadding
import app.budgetsync.ui.TabBarClearance
import androidx.compose.ui.Alignment
import app.budgetsync.ui.TabItem
import app.budgetsync.ui.HistoryScreen
import app.budgetsync.ui.HomeScreen
import app.budgetsync.ui.LocalAccountLooks
import app.budgetsync.ui.LocalAccounts
import app.budgetsync.ui.LocalCategoryEmojis
import app.budgetsync.ui.LocalSnackbar
import app.budgetsync.ui.ReviewScreen
import app.budgetsync.ui.SettingsScreen
import kotlinx.coroutines.launch

/** [TABS] is Home, Statistics and Debts side by side; every other screen covers the whole window. */
enum class Screen { TABS, ADD, CATEGORY, REVIEW, SETTINGS, ACCOUNT, CHECK_IN }

private const val TAB_HOME = 0
private const val TAB_STATISTICS = 1
private const val TAB_DEBTS = 2
private const val TAB_COUNT = 3

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    /** Set by the widget and the launcher shortcuts: "expense" or "income" opens the Add screen straight away. */
    private var openRequest by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Every screen starts with the green banner under the status bar, so keep the status bar icons light.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        takeOpenRequest(intent)
        setContent {
            val theme by vm.theme.collectAsState()
            val dark = isDarkFor(theme)
            // The status bar always sits on the dark banner, so its icons stay light. The navigation bar sits on the
            // screen's background, so its icons follow the chosen mode (not just the phone's), and so does the window
            // behind everything (seen for a moment while a screen or dialog opens).
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(NAV_SCRIM_DARK)
                    else SystemBarStyle.light(NAV_SCRIM_LIGHT, NAV_SCRIM_DARK),
                )
            }
            BudgetTheme(theme) {
                val background = MaterialTheme.colorScheme.background.toArgb()
                SideEffect { window.decorView.setBackgroundColor(background) }
                App(vm, openRequest, onHandled = { openRequest = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeOpenRequest(intent)
    }

    private fun takeOpenRequest(intent: Intent?) {
        val what = intent?.getStringExtra(EXTRA_OPEN) ?: return
        intent.removeExtra(EXTRA_OPEN)   // so rotating the screen does not open it again
        openRequest = what
    }

    override fun onStart() {
        super.onStart()
        vm.onOpen()
    }

    companion object {
        const val EXTRA_OPEN = "open"
        // the scrims androidx.activity uses by default behind 3-button navigation
        private const val NAV_SCRIM_LIGHT = 0xE6FFFFFF.toInt()
        private const val NAV_SCRIM_DARK = 0x801B1B1B.toInt()
    }
}

@Composable
private fun App(vm: MainViewModel, openRequest: String?, onHandled: () -> Unit) {
    var screen by rememberSaveable { mutableStateOf(Screen.TABS) }
    var fromCheckIn by rememberSaveable { mutableStateOf(false) }   // Add and To review then go back to the check-in
    var addAccount by rememberSaveable { mutableStateOf<String?>(null) }
    var addAmount by rememberSaveable { mutableStateOf("") }
    val pager = rememberPagerState { TAB_COUNT }
    val scope = rememberCoroutineScope()
    // the tabs keep their month, filters and place while another screen is open
    val savedScreens = rememberSaveableStateHolder()
    var addIncome by rememberSaveable { mutableStateOf(false) }
    var selectedCategory by rememberSaveable { mutableStateOf("") }
    var selectedMonth by rememberSaveable { mutableStateOf("") }   // "" means the current month
    var selectedAccount by rememberSaveable { mutableStateOf("") }
    fun goToTab(tab: Int) { scope.launch { pager.animateScrollToPage(tab) } }
    fun openAdd(income: Boolean, account: String? = null, amount: String = "", checkIn: Boolean = false) {
        addIncome = income; addAccount = account; addAmount = amount; fromCheckIn = checkIn; screen = Screen.ADD
    }
    // To the check-in if it opened this screen, else to the tab you came from; on another tab, to Home.
    fun back() {
        when {
            screen == Screen.TABS -> goToTab(TAB_HOME)
            fromCheckIn && screen != Screen.CHECK_IN -> screen = Screen.CHECK_IN
            else -> screen = Screen.TABS
        }
        fromCheckIn = false
    }
    BackHandler(enabled = screen != Screen.TABS || pager.currentPage != TAB_HOME) { back() }
    val categories by vm.categories.collectAsState()
    val emojis by vm.categoryEmojis.collectAsState()
    val accountLooks by vm.accountLooks.collectAsState()
    val accounts by vm.accountSettings.collectAsState()

    LaunchedEffect(openRequest) {
        when (openRequest) {
            "expense" -> openAdd(income = false)
            "income" -> openAdd(income = true)
        }
        if (openRequest != null) onHandled()
    }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            launch {
                snackbar.currentSnackbarData?.dismiss()
                val r = snackbar.showSnackbar(
                    m.text, actionLabel = if (m.undo != null) "Undo" else null,
                    duration = if (m.undo != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
                if (r == SnackbarResult.ActionPerformed) m.undo?.invoke()
            }
        }
    }

    CompositionLocalProvider(
        LocalCategoryEmojis provides emojis, LocalAccountLooks provides accountLooks, LocalAccounts provides accounts,
        LocalSnackbar provides snackbar,
    ) {
        when (screen) {
            Screen.TABS -> savedScreens.SaveableStateProvider(Screen.TABS.name) {
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalTabBarPadding provides TabBarClearance) {
                        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                            when (page) {
                                TAB_HOME -> HomeScreen(
                                    vm,
                                    categories = categories,
                                    onAdd = { income -> openAdd(income) },
                                    onCategory = { name -> selectedCategory = name; selectedMonth = ""; screen = Screen.CATEGORY },
                                    onStatistics = { goToTab(TAB_STATISTICS) },
                                    onReview = { screen = Screen.REVIEW },
                                    onAccount = { name -> selectedAccount = name; screen = Screen.ACCOUNT },
                                    onSettings = { screen = Screen.SETTINGS },
                                )
                                TAB_STATISTICS -> HistoryScreen(
                                    vm,
                                    onCategory = { name, month -> selectedCategory = name; selectedMonth = month; screen = Screen.CATEGORY },
                                    onCheckIn = { vm.startCheckIn(); screen = Screen.CHECK_IN },
                                )
                                TAB_DEBTS -> DebtsScreen(vm)
                            }
                        }
                    }
                    FloatingTabBar(
                        tabs = listOf(
                            TabItem("Home", Icons.Outlined.Home, Icons.Filled.Home),
                            TabItem("Statistics", Icons.Outlined.BarChart, Icons.Filled.BarChart),
                            TabItem("Debts", Icons.Outlined.Handshake, Icons.Filled.Handshake),
                        ),
                        selected = pager.targetPage,
                        position = { pager.currentPage + pager.currentPageOffsetFraction },
                        onSelect = { goToTab(it) },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
            Screen.ADD -> AddExpenseScreen(
                vm = vm,
                categories = categories,
                startAsIncome = addIncome,
                onSave = { amount, cat, desc, date, account, to -> vm.addEntry(amount, cat, desc, date, account, to); back() },
                onBack = { back() },
                startAccount = addAccount,
                startAmount = addAmount,
            )
            Screen.CATEGORY -> CategoryDetailScreen(
                vm, selectedCategory, categories = categories, initialMonth = selectedMonth.ifBlank { null },
                onRenamed = { selectedCategory = it },
                onBack = { back() },
            )
            Screen.REVIEW -> ReviewScreen(vm, categories, onBack = { back() })
            Screen.SETTINGS -> SettingsScreen(vm, onBack = { back() })
            Screen.ACCOUNT -> AccountScreen(vm, selectedAccount, categories, onBack = { back() })
            Screen.CHECK_IN -> CheckInScreen(
                vm, categories,
                onReview = { fromCheckIn = true; screen = Screen.REVIEW },
                onAdd = { income, account, amount -> openAdd(income, account, amount, checkIn = true) },
                onBack = { back() },
            )
        }
        UpdatePrompt(vm)
    }
}
