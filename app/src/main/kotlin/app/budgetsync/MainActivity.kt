package app.budgetsync

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import app.budgetsync.ui.isDarkFor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.budgetsync.ui.AccountScreen
import app.budgetsync.ui.AddExpenseScreen
import app.budgetsync.ui.BudgetTheme
import app.budgetsync.ui.CategoryDetailScreen
import app.budgetsync.ui.HistoryScreen
import app.budgetsync.ui.HomeScreen
import app.budgetsync.ui.LocalAccountLooks
import app.budgetsync.ui.LocalAccounts
import app.budgetsync.ui.LocalCategoryEmojis
import app.budgetsync.ui.ReviewScreen
import app.budgetsync.ui.SettingsScreen

enum class Screen { HOME, ADD, CATEGORY, HISTORY, REVIEW, SETTINGS, ACCOUNT }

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
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var addIncome by rememberSaveable { mutableStateOf(false) }
    var selectedCategory by rememberSaveable { mutableStateOf("") }
    var selectedMonth by rememberSaveable { mutableStateOf("") }   // "" means the current month
    var selectedAccount by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = screen != Screen.HOME) { screen = Screen.HOME }
    val categories by vm.categories.collectAsState()
    val emojis by vm.categoryEmojis.collectAsState()
    val accountLooks by vm.accountLooks.collectAsState()
    val accounts by vm.accountSettings.collectAsState()

    LaunchedEffect(openRequest) {
        when (openRequest) {
            "expense" -> { addIncome = false; screen = Screen.ADD }
            "income" -> { addIncome = true; screen = Screen.ADD }
        }
        if (openRequest != null) onHandled()
    }

    CompositionLocalProvider(
        LocalCategoryEmojis provides emojis, LocalAccountLooks provides accountLooks, LocalAccounts provides accounts,
    ) {
        when (screen) {
            Screen.HOME -> HomeScreen(
                vm,
                categories = categories,
                onAdd = { income -> addIncome = income; screen = Screen.ADD },
                onCategory = { name -> selectedCategory = name; selectedMonth = ""; screen = Screen.CATEGORY },
                onHistory = { screen = Screen.HISTORY },
                onReview = { screen = Screen.REVIEW },
                onAccount = { name -> selectedAccount = name; screen = Screen.ACCOUNT },
                onSettings = { screen = Screen.SETTINGS },
            )
            Screen.ADD -> AddExpenseScreen(
                vm = vm,
                categories = categories,
                startAsIncome = addIncome,
                onSave = { amount, cat, desc, date, account, to -> vm.addEntry(amount, cat, desc, date, account, to); screen = Screen.HOME },
                onBack = { screen = Screen.HOME },
            )
            Screen.CATEGORY -> CategoryDetailScreen(
                vm, selectedCategory, categories = categories, initialMonth = selectedMonth.ifBlank { null },
                onRenamed = { selectedCategory = it },
                onBack = { screen = if (selectedMonth.isBlank()) Screen.HOME else Screen.HISTORY },
            )
            Screen.HISTORY -> HistoryScreen(
                vm,
                onCategory = { name, month -> selectedCategory = name; selectedMonth = month; screen = Screen.CATEGORY },
                onBack = { screen = Screen.HOME },
            )
            Screen.REVIEW -> ReviewScreen(vm, categories, onBack = { screen = Screen.HOME })
            Screen.SETTINGS -> SettingsScreen(vm, onBack = { screen = Screen.HOME })
            Screen.ACCOUNT -> AccountScreen(vm, selectedAccount, categories, onBack = { screen = Screen.HOME })
        }
        UpdatePrompt(vm)
    }
}
