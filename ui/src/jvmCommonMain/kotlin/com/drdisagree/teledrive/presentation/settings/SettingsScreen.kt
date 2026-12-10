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
import com.drdisagree.teledrive.core.telegram.BotPoolClient
import com.drdisagree.teledrive.core.telegram.TelegramCredentials
import com.drdisagree.teledrive.domain.model.AccountProfile
import com.drdisagree.teledrive.domain.repository.AccountRegistry
import com.drdisagree.teledrive.domain.repository.BotPoolRepository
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
    val botPoolRepository = remember(koinScope) { koinScope.getOrNull<BotPoolRepository>() }
    val botPoolClient = remember(koinScope) { koinScope.getOrNull<BotPoolClient>() }
    val scope = rememberCoroutineScope()

    val accounts by accountRegistry?.accounts?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(emptyList()) }
    val activeAccountId by accountRegistry?.activeAccountId?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(AccountDirectoryLayout.DEFAULT_ACCOUNT_ID) }
    val activeAccount by accountRegistry?.activeAccount?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(null) }
    val botPoolSettings by botPoolRepository?.settings?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(com.drdisagree.teledrive.domain.model.BotPoolSettings()) }
    val bots by remember(activeAccountId) {
        botPoolRepository?.observeBots(activeAccountId, 0L)
            ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    var showAccountSheet by remember { mutableStateOf(false) }
    var showAddAccountDialog by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<AccountProfile?>(null) }
    var showBotPoolSheet by remember { mutableStateOf(false) }

    if (showAccountSheet && accountRegistry != null) {
        AccountSwitcherSheet(
            accounts = accounts,
            activeAccountId = activeAccountId,
            onDismiss = { showAccountSheet = false },
            onSelectAccount = { profile ->
                scope.launch { accountRegistry.switchAccount(profile.accountId) }
                showAccountSheet = false
            },
            onAddAccount = {
                editingAccount = null
                showAccountSheet = false
                showAddAccountDialog = true
            },
            onEditCredentials = { profile ->
                editingAccount = profile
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
        AlertDialog(
            onDismissRequest = { showAddAccountDialog = false },
            title = {
                Text(if (editingAccount == null) "Add Telegram Account" else "Edit API Credentials")
            },
            text = {
                Column {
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
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val idInt = apiIdInput.toIntOrNull()
                        if (idInt != null && apiHashInput.length >= 16) {
                            scope.launch {
                                val target = editingAccount
                                if (target != null) {
                                    accountRegistry.updateAccountCredentials(target.accountId, idInt, apiHashInput)
                                } else {
                                    accountRegistry.saveOrUpdatePendingAccount(idInt, apiHashInput)
                                }
                            }
                            showAddAccountDialog = false
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddAccountDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showBotPoolSheet && botPoolRepository != null) {
        BotPoolSettingsSheet(
            bots = bots,
            settings = botPoolSettings,
            onDismiss = { showBotPoolSheet = false },
            onAddTokens = { tokens ->
                scope.launch { botPoolRepository.addBots(activeAccountId, 0L, tokens) }
            },
            onVerifyBot = { bot ->
                scope.launch {
                    val acc = activeAccount ?: return@launch
                    val client = botPoolClient ?: return@launch
                    val apiHash = runCatching { accountRegistry?.decryptApiHash(acc) }.getOrNull()
                        ?: return@launch
                    val token = runCatching { botPoolRepository.decryptToken(bot) }.getOrNull()
                        ?: return@launch
                    client.verifyBot(
                        accountId = activeAccountId,
                        chatId = bot.chatId,
                        botId = bot.botId,
                        botToken = token,
                        credentials = TelegramCredentials(acc.apiId, apiHash)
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
