package ir.daftar.app

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import ir.daftar.app.ui.MoneyText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(
    vm: AppViewModel,
    state: UiState,
    deepLink: String?,
    onDeepLinkHandled: () -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    var prefill by remember { mutableStateOf<Long?>(null) }
    var focusTransaction by remember { mutableStateOf<String?>(null) }
    var unlocked by remember { mutableStateOf(!state.prefs.appLockEnabled) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.prefs.appLockEnabled) {
        if (!state.prefs.appLockEnabled) unlocked = true
    }

    LaunchedEffect(deepLink) {
        val link = deepLink ?: return@LaunchedEffect
        when {
            link.startsWith("daftar://reason/") -> {
                focusTransaction = link.substringAfterLast('/')
                tab = 0
                onDeepLinkHandled()
            }
            link.startsWith("daftar://add") -> {
                prefill = link.substringAfter("missing=", "").toLongOrNull()
                showAdd = true
                onDeepLinkHandled()
            }
            link.startsWith("daftar://bills") || link.startsWith("daftar://plans") -> {
                tab = 3
                onDeepLinkHandled()
            }
            link.startsWith("daftar://review") || link.startsWith("daftar://duplicates") -> {
                tab = 5
                onDeepLinkHandled()
            }
            link.startsWith("daftar://home") -> {
                tab = 0
                onDeepLinkHandled()
            }
            else -> {
                tab = 0
                onDeepLinkHandled()
            }
        }
    }

    LaunchedEffect(state.toast, state.pendingUndo) {
        val message = state.toast ?: return@LaunchedEffect
        val undo = state.pendingUndo
        val result = if (undo != null) {
            snackbar.showSnackbar(
                message = message,
                actionLabel = "بازگرداندن",
                duration = androidx.compose.material3.SnackbarDuration.Long,
            )
        } else {
            snackbar.showSnackbar(message)
            null
        }
        vm.clearToast()
        if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
            vm.performUndo()
        } else {
            vm.clearUndo()
        }
    }

    if (state.prefs.appLockEnabled && !unlocked) {
        LockScreen(state, vm) { unlocked = true }
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                val items = listOf(
                    Triple("خانه", Icons.Filled.Home, 0),
                    Triple("تراکنش", Icons.Filled.List, 1),
                    Triple("گزارش", Icons.Filled.Star, 2),
                    Triple("برنامه", Icons.Filled.DateRange, 3),
                    Triple("بیشتر", Icons.Filled.MoreVert, 4),
                )
                items.forEach { (label, icon, index) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == 0 || tab == 1) {
                FloatingActionButton(onClick = { showAdd = true }) {
                    Icon(Icons.Filled.Add, contentDescription = "ثبت تراکنش")
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                0 -> HomeScreen(vm, state, focusTransaction, { focusTransaction = null }) { tab = it }
                1 -> TransactionsScreen(vm, state)
                2 -> ReportsScreen(vm, state)
                3 -> PlansScreen(vm, state)
                5 -> ReviewScreen(vm, state, onBack = { tab = 4 })
                else -> MoreScreen(vm, state, onOpenReview = { tab = 5 })
            }
        }
    }

    if (showAdd) {
        AddTransactionSheet(vm, state, prefill) {
            showAdd = false
            prefill = null
        }
    }
}

@Composable
fun LockScreen(state: UiState, vm: AppViewModel, onUnlock: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("دفتر", style = MaterialTheme.typography.displaySmall)
        Text(
            "برای دیدن حساب‌ها رمز را وارد کن",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(
            value = pin,
            onValueChange = {
                pin = it.filter { ch -> ch.isDigit() }.take(8)
                error = false
            },
            label = { Text("رمز") },
            isError = error,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            singleLine = true,
            modifier = Modifier.width(220.dp),
        )
        if (error) {
            Text("رمز درست نیست", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = { if (vm.verifyPin(pin)) onUnlock() else error = true },
            enabled = pin.length >= 4,
        ) { Text("باز کن") }

        if (state.prefs.biometricEnabled) {
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.OutlinedButton(onClick = {
                val activity = context as? FragmentActivity
                if (activity == null) return@OutlinedButton
                val prompt = BiometricPrompt(
                    activity,
                    ContextCompat.getMainExecutor(context),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            onUnlock()
                        }
                    },
                )
                prompt.authenticate(
                    BiometricPrompt.PromptInfo.Builder()
                        .setTitle("ورود به دفتر")
                        .setSubtitle("اثر انگشت یا قفل صفحه")
                        .setAllowedAuthenticators(
                            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                        )
                        .build(),
                )
            }) { Text("اثر انگشت") }
        }

        Spacer(Modifier.height(18.dp))
        Text(
            "پایگاه داده با SQLCipher رمزنگاری شده و کلید آن در Keystore اندروید است.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun ReviewScreen(vm: AppViewModel, state: UiState, onBack: () -> Unit) {
    var learnBody by remember { mutableStateOf<String?>(null) }
    var learnIssuer by remember { mutableStateOf<String?>(null) }
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.TextButton(onClick = onBack) { Text("بازگشت") }
                Spacer(Modifier.width(8.dp))
                Text("صندوق بررسی", style = MaterialTheme.typography.headlineSmall)
            }
        }
        if (state.reviewItems.isEmpty()) {
            item { ir.daftar.app.ui.EmptyHint("چیزی برای بررسی نیست. پیامک‌های نامشناخته اینجا می‌مانند تا خودت تصمیم بگیری.") }
        }
        items(state.reviewItems, key = { it.parseId }) { item ->
            val raw = state.sms.firstOrNull { it.id == item.smsRawId }
            val body = item.smsBody ?: raw?.body
            ir.daftar.app.ui.SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.messageType.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    item.smsAddress?.let { addr ->
                        Text(addr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    "اطمینان ${"%.0f".format(item.confidence * 100)}٪" + if (item.reviewReasons.isNotEmpty()) " · " + item.reviewReasons.joinToString(", ") else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
                    Text(
                        body?.take(600) ?: "متن پیامک در دسترس نیست (پیامک خام پاک شده است).",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.markReviewHandled(item.parseId) }) { Text("بررسی شد") }
                    if (body != null) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = { learnBody = body; learnIssuer = item.smsAddress },
                        ) { Text("یاد گرفتن قالب") }
                    }
                }
            }
        }
    }

    if (learnBody != null) {
        LearnTemplateSheet(
            vm = vm,
            state = state,
            sampleText = learnBody!!,
            defaultIssuer = learnIssuer,
            onDismiss = { learnBody = null },
        )
    }
}

@Composable
private fun UnusedMoney(state: UiState) {
    MoneyText(state.totalBalance, state.prefs)
}
