package com.drdisagree.teledrive.presentation.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.drdisagree.teledrive.core.account.AccountDirectoryLayout
import com.drdisagree.teledrive.core.account.MultiAccountSessionGuard
import com.drdisagree.teledrive.core.telegram.BotPoolClient
import com.drdisagree.teledrive.core.telegram.TelegramAuthState
import com.drdisagree.teledrive.core.telegram.TelegramClient
import com.drdisagree.teledrive.core.telegram.TelegramCredentials
import com.drdisagree.teledrive.domain.model.AccountAuthStatus
import com.drdisagree.teledrive.domain.model.AccountProfile
import com.drdisagree.teledrive.domain.repository.AccountRegistry
import com.drdisagree.teledrive.domain.repository.BotPoolRepository
import com.drdisagree.teledrive.domain.repository.SettingsRepository
import com.drdisagree.teledrive.presentation.components.AccountSwitcherPill
import com.drdisagree.teledrive.presentation.components.AccountSwitcherSheet
import com.drdisagree.teledrive.presentation.components.BotPoolSettingsSheet
import com.drdisagree.teledrive.presentation.components.VerticalScrollbar
import com.drdisagree.teledrive.presentation.components.glass.GlassScaffold
import com.drdisagree.teledrive.presentation.components.glass.GlassToolbarItem
import com.drdisagree.teledrive.presentation.components.glass.GlassToolbarTitle
import com.drdisagree.teledrive.presentation.components.liftedTopAppBarColors
import com.drdisagree.teledrive.presentation.components.rememberToolbarLift
import com.drdisagree.teledrive.presentation.navigation.LocalBottomBarInset
import com.drdisagree.teledrive.presentation.platform.LocalPlatformCapabilities
import com.drdisagree.teledrive.resources.Res
import com.drdisagree.teledrive.resources.common_back
import com.drdisagree.teledrive.resources.settings
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.currentKoinScope

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: (() -> Unit)?,
    onOpenSection: (SettingsSectionType) -> Unit
) {
    val koinScope = currentKoinScope()
    val accountRegistry = remember(koinScope) { koinScope.getOrNull<AccountRegistry>() }
    val telegramClient = remember(koinScope) { koinScope.getOrNull<TelegramClient>() }
    val settingsRepository = remember(koinScope) { koinScope.getOrNull<SettingsRepository>() }
    val botPoolRepository = remember(koinScope) { koinScope.getOrNull<BotPoolRepository>() }
    val botPoolClient = remember(koinScope) { koinScope.getOrNull<BotPoolClient>() }
    val scope = rememberCoroutineScope()

    val accounts by accountRegistry?.accounts?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(emptyList()) }
    val activeAccountId by accountRegistry?.activeAccountId?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(AccountDirectoryLayout.DEFAULT_ACCOUNT_ID) }
    val activeAccount by accountRegistry?.activeAccount?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(null) }
    val authState by telegramClient?.authState?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<TelegramAuthState>(TelegramAuthState.Uninitialized) }
    val userPrefs by settingsRepository?.preferences?.collectAsStateWithLifecycle(
        initialValue = com.drdisagree.teledrive.domain.model.UserPreferences()
    ) ?: remember { mutableStateOf(com.drdisagree.teledrive.domain.model.UserPreferences()) }
    val storageChatId = userPrefs.storageChatId ?: 0L
    val botPoolSettings by botPoolRepository?.settings?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(com.drdisagree.teledrive.domain.model.BotPoolSettings()) }
    val bots by remember(activeAccountId, storageChatId) {
        botPoolRepository?.observeBots(activeAccountId, storageChatId)
            ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    // Auto-seed the primary logged-in account into AccountRegistry if not yet registered.
    androidx.compose.runtime.LaunchedEffect(accounts.isEmpty(), authState) {
        if (accounts.isEmpty() && authState is TelegramAuthState.Ready && accountRegistry != null && settingsRepository != null && telegramClient != null) {
            val creds = runCatching { settingsRepository.getTelegramCredentials() }.getOrNull()
            val user = runCatching { telegramClient.getCurrentUser() }.getOrNull()
            if (creds != null && user != null) {
                val saved = accountRegistry.saveOrUpdatePendingAccount(creds.apiId, creds.apiHash)
                val fullName = listOf(user.firstName, user.lastName)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                accountRegistry.markAccountReady(
                    accountId = saved.accountId,
                    telegramUserId = user.id,
                    displayName = fullName,
                    username = user.username,
                    phoneNumber = user.phoneNumber,
                    avatarPath = null
                )
            }
        }
    }

    var showAccountSheet by remember { mutableStateOf(false) }
    var showAddAccountDialog by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<AccountProfile?>(null) }
    var loginAccountId by remember { mutableStateOf<String?>(null) }
    var previousAccountId by remember { mutableStateOf<String?>(null) }
    var loginError by remember { mutableStateOf<String?>(null) }
    var showBotPoolSheet by remember { mutableStateOf(false) }

    fun cancelAddAccountAuthFlow() {
        val prevId = previousAccountId
        val wasInAuthFlow = loginAccountId != null
        loginAccountId = null
        previousAccountId = null
        showAddAccountDialog = false
        if (wasInAuthFlow && telegramClient != null) {
            scope.launch {
                val prevProfile = accounts.firstOrNull { it.accountId == prevId }
                val prevHash = prevProfile?.let { runCatching { accountRegistry?.decryptApiHash(it) }.getOrNull() }
                if (prevProfile != null && prevHash != null) {
                    accountRegistry?.switchAccount(prevProfile.accountId)
                    telegramClient.switchAccount(
                        prevProfile.accountId,
                        TelegramCredentials(prevProfile.apiId, prevHash)
                    )
                } else {
                    val primaryCreds = runCatching { settingsRepository?.getTelegramCredentials() }.getOrNull()
                    if (primaryCreds != null) {
                        telegramClient.switchAccount(AccountDirectoryLayout.DEFAULT_ACCOUNT_ID, primaryCreds)
                    }
                }
                MultiAccountSessionGuard.endAccountAuthFlow()
            }
        } else {
            MultiAccountSessionGuard.endAccountAuthFlow()
        }
    }

    if (showAccountSheet && accountRegistry != null) {
        AccountSwitcherSheet(
            accounts = accounts,
            activeAccountId = activeAccountId,
            onDismiss = { showAccountSheet = false },
            onSelectAccount = { profile ->
                showAccountSheet = false
                scope.launch {
                    val hash = runCatching { accountRegistry.decryptApiHash(profile) }.getOrNull()
                    if (hash != null && telegramClient != null) {
                        if (profile.authStatus != AccountAuthStatus.READY) {
                            previousAccountId = activeAccountId
                            MultiAccountSessionGuard.beginAccountAuthFlow()
                            loginAccountId = profile.accountId
                            loginError = null
                            showAddAccountDialog = true
                        }
                        accountRegistry.switchAccount(profile.accountId)
                        telegramClient.switchAccount(
                            profile.accountId,
                            TelegramCredentials(profile.apiId, hash)
                        )
                    } else {
                        accountRegistry.switchAccount(profile.accountId)
                    }
                }
            },
            onAddAccount = {
                editingAccount = null
                loginAccountId = null
                loginError = null
                showAccountSheet = false
                showAddAccountDialog = true
            },
            onEditCredentials = { profile ->
                editingAccount = profile
                loginAccountId = null
                loginError = null
                showAccountSheet = false
                showAddAccountDialog = true
            },
            onRemoveAccount = { profile ->
                scope.launch { accountRegistry.removeAccount(profile.accountId) }
            }
        )
    }

    if (showAddAccountDialog && accountRegistry != null) {
        var apiIdInput by remember(editingAccount) {
            mutableStateOf(editingAccount?.apiId?.toString().orEmpty())
        }
        var apiHashInput by remember(editingAccount) { mutableStateOf("") }
        var phoneInput by remember(loginAccountId) { mutableStateOf("") }
        var codeInput by remember(loginAccountId) { mutableStateOf("") }
        var passwordInput by remember(loginAccountId) { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }

        androidx.compose.runtime.LaunchedEffect(loginAccountId, authState) {
            val activeLoginId = loginAccountId ?: return@LaunchedEffect
            if (authState is TelegramAuthState.Ready && telegramClient != null) {
                val user = runCatching { telegramClient.getCurrentUser() }.getOrNull()
                if (user != null) {
                    val fullName = listOf(user.firstName, user.lastName)
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                    accountRegistry.markAccountReady(
                        accountId = activeLoginId,
                        telegramUserId = user.id,
                        displayName = fullName,
                        username = user.username,
                        phoneNumber = user.phoneNumber,
                        avatarPath = null
                    )
                }
                busy = false
                loginAccountId = null
                showAddAccountDialog = false
                MultiAccountSessionGuard.endAccountAuthFlow()
            } else if (authState is TelegramAuthState.Failed) {
                busy = false
                loginError = (authState as TelegramAuthState.Failed).message
            } else if (
                authState is TelegramAuthState.WaitingForPhoneNumber ||
                authState is TelegramAuthState.WaitingForCode ||
                authState is TelegramAuthState.WaitingForPassword
            ) {
                busy = false
            }
        }

        val inAuthFlow = loginAccountId != null
        AlertDialog(
            onDismissRequest = {
                if (!busy) {
                    cancelAddAccountAuthFlow()
                }
            },
            title = {
                val titleText = when {
                    editingAccount != null && !inAuthFlow -> "Edit API Credentials"
                    !inAuthFlow -> "Add Telegram Account"
                    authState is TelegramAuthState.WaitingForPhoneNumber -> "Enter Phone Number"
                    authState is TelegramAuthState.WaitingForCode -> "Enter Verification Code"
                    authState is TelegramAuthState.WaitingForPassword -> "Enter 2FA Password"
                    else -> "Connecting to Telegram..."
                }
                Text(titleText)
            },
            text = {
                Column {
                    if (!inAuthFlow) {
                        OutlinedTextField(
                            value = apiIdInput,
                            onValueChange = { apiIdInput = it.filter(Char::isDigit) },
                            label = { Text("API_ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = apiHashInput,
                            onValueChange = { apiHashInput = it.trim() },
                            label = { Text("API_HASH") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        when (val currentAuth = authState) {
                            is TelegramAuthState.WaitingForPhoneNumber -> {
                                Text(
                                    "Include country code (e.g. +6281234567890)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = phoneInput,
                                    onValueChange = { phoneInput = it.trim() },
                                    label = { Text("Phone Number") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            is TelegramAuthState.WaitingForCode -> {
                                Text(
                                    "Enter the OTP code sent to ${currentAuth.phoneNumber}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = codeInput,
                                    onValueChange = { codeInput = it.filter(Char::isDigit) },
                                    label = { Text("OTP Code") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            is TelegramAuthState.WaitingForPassword -> {
                                if (!currentAuth.passwordHint.isNullOrBlank()) {
                                    Text(
                                        "Hint: ${currentAuth.passwordHint}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(8.dp))
                                }
                                OutlinedTextField(
                                    value = passwordInput,
                                    onValueChange = { passwordInput = it },
                                    label = { Text("2FA Password") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            else -> {
                                Text(
                                    "Initializing isolated Telegram session...",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                    loginError?.let { err ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        loginError = null
                        if (!inAuthFlow) {
                            val idInt = apiIdInput.toIntOrNull()
                            if (idInt == null || apiHashInput.length < 16) {
                                loginError = "Please enter a valid numeric API_ID and API_HASH"
                                return@TextButton
                            }
                            busy = true
                            scope.launch {
                                val target = editingAccount
                                if (target != null) {
                                    accountRegistry.updateAccountCredentials(target.accountId, idInt, apiHashInput)
                                    busy = false
                                    showAddAccountDialog = false
                                } else {
                                    val saved = accountRegistry.saveOrUpdatePendingAccount(idInt, apiHashInput)
                                    previousAccountId = activeAccountId
                                    MultiAccountSessionGuard.beginAccountAuthFlow()
                                    loginAccountId = saved.accountId
                                    if (telegramClient != null) {
                                        telegramClient.switchAccount(
                                            saved.accountId,
                                            TelegramCredentials(idInt, apiHashInput)
                                        )
                                    } else {
                                        busy = false
                                        showAddAccountDialog = false
                                        MultiAccountSessionGuard.endAccountAuthFlow()
                                    }
                                }
                            }
                        } else if (telegramClient != null) {
                            when (authState) {
                                is TelegramAuthState.WaitingForPhoneNumber -> {
                                    if (phoneInput.length < 6) {
                                        loginError = "Enter a valid phone number with country code"
                                        return@TextButton
                                    }
                                    busy = true
                                    scope.launch {
                                        runCatching { telegramClient.submitPhoneNumber(phoneInput) }
                                            .onFailure {
                                                busy = false
                                                loginError = it.message ?: "Failed to submit phone number"
                                            }
                                    }
                                }
                                is TelegramAuthState.WaitingForCode -> {
                                    if (codeInput.isBlank()) {
                                        loginError = "Enter the OTP code"
                                        return@TextButton
                                    }
                                    busy = true
                                    scope.launch {
                                        runCatching { telegramClient.submitCode(codeInput) }
                                            .onFailure {
                                                busy = false
                                                loginError = it.message ?: "Invalid OTP code"
                                            }
                                    }
                                }
                                is TelegramAuthState.WaitingForPassword -> {
                                    if (passwordInput.isBlank()) {
                                        loginError = "Enter your 2FA password"
                                        return@TextButton
                                    }
                                    busy = true
                                    scope.launch {
                                        runCatching { telegramClient.submitPassword(passwordInput) }
                                            .onFailure {
                                                busy = false
                                                loginError = it.message ?: "Invalid 2FA password"
                                            }
                                    }
                                }
                                else -> Unit
                            }
                        }
                    }
                ) {
                    val btnLabel = when {
                        editingAccount != null && !inAuthFlow -> "Save"
                        !inAuthFlow -> "Continue"
                        authState is TelegramAuthState.WaitingForPhoneNumber -> "Send Code"
                        authState is TelegramAuthState.WaitingForCode -> "Verify"
                        authState is TelegramAuthState.WaitingForPassword -> "Unlock"
                        else -> "Wait..."
                    }
                    Text(btnLabel)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        busy = false
                        cancelAddAccountAuthFlow()
                    }
                ) { Text("Cancel") }
            }
        )
    }

    if (showBotPoolSheet && botPoolRepository != null) {
        BotPoolSettingsSheet(
            bots = bots,
            settings = botPoolSettings,
            onDismiss = { showBotPoolSheet = false },
            onAddTokens = { tokens ->
                scope.launch { botPoolRepository.addBots(activeAccountId, storageChatId, tokens) }
            },
            onVerifyBot = { bot ->
                scope.launch {
                    val client = botPoolClient ?: return@launch
                    val creds = activeAccount?.let { acc ->
                        runCatching { accountRegistry?.decryptApiHash(acc) }.getOrNull()
                            ?.let { hash -> TelegramCredentials(acc.apiId, hash) }
                    } ?: runCatching { settingsRepository?.getTelegramCredentials() }.getOrNull()
                        ?: return@launch
                    val token = runCatching { botPoolRepository.decryptToken(bot) }.getOrNull()
                        ?: return@launch
                    val targetChatId = if (bot.chatId != 0L) bot.chatId else storageChatId
                    client.verifyBot(
                        accountId = activeAccountId,
                        chatId = targetChatId,
                        botId = bot.botId,
                        botToken = token,
                        credentials = creds
                    )
                }
            },
            onToggleBot = { bot, enabled ->
                scope.launch { botPoolRepository.setBotEnabled(bot.botId, enabled) }
            },
            onRemoveBot = { bot ->
                scope.launch { botPoolRepository.removeBot(bot.botId) }
            },
            onUpdateSettings = { updated ->
                scope.launch { botPoolRepository.updateSettings(updated) }
            }
        )
    }

    val scrollState = rememberScrollState()
    val lifted by rememberToolbarLift(scrollState)

    GlassScaffold(
        topBar = {
            TopAppBar(
                colors = liftedTopAppBarColors(lifted),
                title = {
                    GlassToolbarTitle { Text(stringResource(Res.string.settings)) }
                },
                navigationIcon = {
                    onBack?.let {
                        GlassToolbarItem {
                            IconButton(onClick = it) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(Res.string.common_back)
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (accountRegistry != null) {
                        AccountSwitcherPill(
                            activeAccount = activeAccount,
                            onClick = { showAccountSheet = true },
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
            ) {
                Spacer(Modifier.height(padding.calculateTopPadding() + 8.dp))
                if (accountRegistry != null || botPoolRepository != null) {
                    SettingsGroup {
                        if (accountRegistry != null) {
                            add {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(role = Role.Button, onClick = { showAccountSheet = true })
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.Group,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    Spacer(Modifier.width(16.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("Telegram Accounts", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            activeAccount?.label ?: "Add & switch accounts (per-account API_ID/HASH)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                                }
                            }
                        }
                        if (botPoolRepository != null) {
                            add {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(role = Role.Button, onClick = { showBotPoolSheet = true })
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.SmartToy,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                    Spacer(Modifier.width(16.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("Channel Admin Bot Pool", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${bots.size} bot(s) · Max ${botPoolSettings.boundedMaxActiveBots} active",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(GROUP_GAP))
                }
                val capabilities = LocalPlatformCapabilities.current
                val hiddenSections = buildSet {
                    if (!capabilities.supportsAutoBackup) add(SettingsSectionType.BACKUP)
                    if (!capabilities.requiresPermissions) add(SettingsSectionType.PERMISSIONS)
                }
                SECTION_GROUPS
                    .map { group -> group.filterNot { it in hiddenSections } }
                    .filter { it.isNotEmpty() }
                    .forEachIndexed { index, group ->
                        if (index > 0) Spacer(Modifier.height(GROUP_GAP))
                        SettingsGroup {
                            group.forEach { section ->
                                add { SectionRow(section = section, onClick = { onOpenSection(section) }) }
                            }
                        }
                    }
                Spacer(
                    Modifier.height(
                        24.dp + padding.calculateBottomPadding() + LocalBottomBarInset.current
                    )
                )
            }
            VerticalScrollbar(scrollState, PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()))
        }
    }
}

@Composable
private fun SectionRow(section: SettingsSectionType, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = section.icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(section.titleRes), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(section.subtitleRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private val SECTION_GROUPS = listOf(
    listOf(SettingsSectionType.ACCOUNT, SettingsSectionType.BACKUP, SettingsSectionType.STORAGE),
    listOf(
        SettingsSectionType.APPEARANCE,
        SettingsSectionType.PLAYBACK,
        SettingsSectionType.NOTIFICATIONS
    ),
    listOf(
        SettingsSectionType.SECURITY,
        SettingsSectionType.PERMISSIONS,
        SettingsSectionType.ADVANCED
    ),
    listOf(SettingsSectionType.ABOUT)
)

private val GROUP_GAP = 16.dp
