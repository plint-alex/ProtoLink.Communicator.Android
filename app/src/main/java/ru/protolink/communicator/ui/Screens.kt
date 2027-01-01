package ru.protolink.communicator.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Note
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import kotlin.coroutines.resume
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.provider.OpenableColumns
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.AlertDialog
import ru.protolink.communicator.ui.share.ShareSheetScreen
import ru.protolink.communicator.util.AuthShellGate
import ru.protolink.communicator.util.CloudInteractiveListing
import ru.protolink.communicator.util.CloudLookFilter
import ru.protolink.communicator.util.CloudNarrowShell
import ru.protolink.communicator.util.QuickStoreLocalRootIds
import ru.protolink.communicator.util.FolderLookMode
import ru.protolink.communicator.util.MessengerContactsChrome
import ru.protolink.communicator.util.MessengerNarrowShell
import ru.protolink.communicator.util.MapLocalFolderStrings
import ru.protolink.communicator.util.MapLocalFolderUi
import ru.protolink.communicator.util.NotesRootSettings
import ru.protolink.communicator.util.ChangePasswordStrings
import ru.protolink.communicator.util.MessengerAttachMenuStrings
import ru.protolink.communicator.util.MessengerAttachmentRender
import ru.protolink.communicator.util.MessengerComposerKeys
import ru.protolink.communicator.util.MessengerImageDownscaleStrings
import ru.protolink.communicator.util.MessengerMessageHistoryPage
import ru.protolink.communicator.util.MessengerEditDeletePreferApi
import ru.protolink.communicator.util.ShareAccountStrings
import ru.protolink.communicator.util.ShareSheetStrings
import androidx.documentfile.provider.DocumentFile
import android.net.Uri
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun CommunicatorAppScreen(vm: MainViewModel = hiltViewModel()) {
    val state by vm.state.collectAsState()
    // Cold start: signed-in → Messenger; unsigned → Quick store (QS1 / #notes-without-login).
    var shellBootstrapped by remember { mutableStateOf(false) }
    var wasAuthenticated by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(AuthShellGate.QUICK_STORE_TAB) }
    var showAuthFlow by remember { mutableStateOf(false) }
    val config = LocalConfiguration.current
    val compactWidth = config.screenWidthDp < 600
    val messengerInChat = tab == AuthShellGate.MESSENGER_TAB && state.selectedContact != null
    // QBP1: hoist narrow panel so TopAppBar can host ← left of Settings.
    var qsNarrowPanel by remember { mutableStateOf(CloudNarrowShell.coldOpenPanel()) }
    // TWX1: hoist actual tree paint from CloudScreen (maxWidth) — never guess via config.screenWidthDp.
    // Default true so ← does not flash before first SideEffect on wide cold open with rows.
    var qsTreePainted by remember { mutableStateOf(true) }
    val qsHasTreeRows = state.cloudFolderTree.isNotEmpty()
    val qsShowShellBack = tab == AuthShellGate.QUICK_STORE_TAB &&
        CloudNarrowShell.shouldShowShellBackForTreePaint(qsTreePainted, qsHasTreeRows)
    // MCA1: New group icon in TopAppBar near Settings (not contacts Chats panel).
    var showMessengerCreateGroup by remember { mutableStateOf(false) }
    // STP1: bottom tabs/nav always stay visible (status text may hide when idle).
    // MBP1: Messenger keeps TopAppBar so ← can sit left of Settings.
    // QBP1/NBP1: Quick store keeps TopAppBar for ← left of Settings — never hide solely because a note is open.
    val hideTopBar = MessengerNarrowShell.shouldHideTopBarForMessenger()
    val context = LocalContext.current
    val activity = context as? androidx.activity.ComponentActivity
    val appScope = rememberCoroutineScope()
    // Hoisted so tab leave / ON_PAUSE can flush before NotesScreen disposes the WebView (NBS1).
    var notesWebView by remember { mutableStateOf<WebView?>(null) }
    val currentTab by rememberUpdatedState(tab)
    val currentNotesWebView by rememberUpdatedState(notesWebView)
    val currentNotesSelected by rememberUpdatedState(state.selectedNotePath)

    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* granted or not — notifications simply won't show if denied */ }

    fun promptLogin() {
        showAuthFlow = true
    }

    LaunchedEffect(state.authenticated) {
        if (!shellBootstrapped) {
            tab = AuthShellGate.resolveInitialTab(state.authenticated)
            shellBootstrapped = true
            wasAuthenticated = state.authenticated
            if (state.authenticated) showAuthFlow = false
            return@LaunchedEffect
        }
        when {
            state.authenticated && !wasAuthenticated -> {
                // After login land on Messenger (main signed-in tab).
                tab = AuthShellGate.signedInDefaultTab()
                showAuthFlow = false
            }
            else -> {
                tab = AuthShellGate.resolveTabAfterAuthChange(state.authenticated, tab)
                if (state.authenticated) showAuthFlow = false
            }
        }
        wasAuthenticated = state.authenticated
    }

    // QS1: preferCloudTabNonce no longer hops tabs — Quick store already hosts E6 wizard.
    // Keep nonce for Settings deep-link callers; stay on Quick store when wizard opens.

    LaunchedEffect(state.preferMessengerTabNonce) {
        if (state.preferMessengerTabNonce <= 0) return@LaunchedEffect
        if (AuthShellGate.shouldPromptLoginForTab(state.authenticated, AuthShellGate.MESSENGER_TAB)) {
            promptLogin()
            return@LaunchedEffect
        }
        tab = AuthShellGate.MESSENGER_TAB
    }

    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    DisposableEffect(activity) {
        val owner = activity ?: return@DisposableEffect onDispose { }
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> vm.setAppForeground(true)
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> {
                    // Capture live HTML before background; VM also flushes pending on setAppForeground(false).
                    if (currentTab == AuthShellGate.QUICK_STORE_TAB && currentNotesSelected != null) {
                        flushNotesUnsaved(currentNotesWebView, appScope, vm)
                    }
                    vm.setAppForeground(false)
                }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(activity?.intent?.getStringExtra("openContactId"), state.authenticated, state.contacts.size) {
        val openId = activity?.intent?.getStringExtra("openContactId") ?: return@LaunchedEffect
        if (!state.authenticated || openId.isBlank()) return@LaunchedEffect
        tab = 0
        vm.openContactById(openId)
        activity.intent?.removeExtra("openContactId")
    }

    // adb: am start -n …/.MainActivity --es protolink_force download
    // Prefer MainActivity → PendingDebugIntent (survives auth timing). This is a backup.
    LaunchedEffect(state.authenticated, state.mappings.size) {
        if (!state.authenticated || state.mappings.isEmpty()) return@LaunchedEffect
        activity?.intent?.let { ru.protolink.communicator.PendingDebugIntent.consumeFrom(it) }
        if (!ru.protolink.communicator.PendingDebugIntent.takeForceDownload()) return@LaunchedEffect
        tab = AuthShellGate.QUICK_STORE_TAB
        vm.forceDownloadAllMappedNow()
    }

    // adb self-test: force_create_note / force_delete_note under files/
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(800)
            val act = activity ?: continue
            ru.protolink.communicator.PendingDebugIntent.consumeCreateNoteFile(act.applicationContext)
            if (ru.protolink.communicator.PendingDebugIntent.hasPendingCreateNote()) {
                tab = AuthShellGate.QUICK_STORE_TAB
                vm.consumePendingDebugCreateNote()
            }
            ru.protolink.communicator.PendingDebugIntent.consumeDeleteNoteFile(act.applicationContext)
            if (ru.protolink.communicator.PendingDebugIntent.hasPendingDeleteNote()) {
                tab = AuthShellGate.QUICK_STORE_TAB
                vm.consumePendingDebugDeleteNote()
            }
        }
    }

    // Notes-without-login / QS1: do not hard-return AuthFlow before Quick store.
    // Messenger prompts AuthFlow; Settings gear still available for API URL / Sign in.
    if (showAuthFlow && !state.authenticated) {
        AuthFlowScreen(
            vm = vm,
            status = state.status,
            onOpenSettings = {
                showAuthFlow = false
                vm.toggleSettings(true)
            }
        )
        return
    }

    if (state.showSettings) {
        BackHandler { vm.toggleSettings(false) }
        if (state.pendingConflict != null) {
            val path = state.pendingConflict!!.relativePath
            AlertDialog(
                onDismissRequest = { vm.dismissConflict() },
                title = { Text("Sync conflict") },
                text = {
                    Text(
                        "This file differs on the phone and on the server:\n\n$path\n\n" +
                            "Take from server — overwrite the phone.\n" +
                            "Keep local — upload the phone version to the server."
                    )
                },
                confirmButton = {
                    TextButton(onClick = { vm.resolveConflictTakeServer() }) {
                        Text("Take from server")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { vm.resolveConflictKeepLocal() }) {
                        Text("Keep local")
                    }
                }
            )
        }
        if (state.syncError != null) {
            AlertDialog(
                onDismissRequest = { vm.clearSyncError() },
                title = { Text("Sync error") },
                text = { Text(state.syncError!!) },
                confirmButton = {
                    TextButton(onClick = { vm.clearSyncError() }) { Text("OK") }
                }
            )
        }
        if (state.syncSuccess != null) {
            AlertDialog(
                onDismissRequest = { vm.clearSyncSuccess() },
                title = { Text("Done") },
                text = { Text(state.syncSuccess!!) },
                confirmButton = {
                    TextButton(onClick = { vm.clearSyncSuccess() }) { Text("OK") }
                }
            )
        }
        if (state.pendingForce != null) {
            val push = state.pendingForce!!.push
            AlertDialog(
                onDismissRequest = { vm.dismissForceConfirm() },
                title = { Text(if (push) "Force upload" else "Force download") },
                text = {
                    Text(
                        if (push) {
                            "Overwrite server files with all local files in this mapped folder?"
                        } else {
                            "Overwrite local files with all server files for this mapped folder?"
                        }
                    )
                },
                confirmButton = {
                    TextButton(onClick = { vm.confirmForceMapping() }) {
                        Text(if (push) "Upload all" else "Download all")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { vm.dismissForceConfirm() }) { Text("Cancel") }
                }
            )
        }
        SettingsScreen(
            vm = vm,
            state = state,
            onClose = { vm.toggleSettings(false) },
            onSignIn = {
                vm.toggleSettings(false)
                showAuthFlow = true
            }
        )
        return
    }

    if (state.userError != null) {
        AlertDialog(
            onDismissRequest = { vm.dismissUserError() },
            title = { Text(state.userError!!.title) },
            text = { Text(state.userError!!.detail) },
            confirmButton = {
                TextButton(onClick = { vm.dismissUserError() }) { Text("OK") }
            }
        )
    }

    if (state.pendingConflict != null) {
        val path = state.pendingConflict!!.relativePath
        AlertDialog(
            onDismissRequest = { vm.dismissConflict() },
            title = { Text("Sync conflict") },
            text = {
                Text(
                    "This file differs on the phone and on the server:\n\n$path\n\n" +
                        "Take from server — overwrite the phone.\n" +
                        "Keep local — upload the phone version to the server."
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.resolveConflictTakeServer() }) {
                    Text("Take from server")
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.resolveConflictKeepLocal() }) {
                    Text("Keep local")
                }
            }
        )
    }
    if (state.syncError != null) {
        AlertDialog(
            onDismissRequest = { vm.clearSyncError() },
            title = { Text("Sync error") },
            text = { Text(state.syncError!!) },
            confirmButton = {
                TextButton(onClick = { vm.clearSyncError() }) { Text("OK") }
            }
        )
    }
    if (state.syncSuccess != null) {
        AlertDialog(
            onDismissRequest = { vm.clearSyncSuccess() },
            title = { Text("Done") },
            text = { Text(state.syncSuccess!!) },
            confirmButton = {
                TextButton(onClick = { vm.clearSyncSuccess() }) { Text("OK") }
            }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            if (!hideTopBar) {
                TopAppBar(
                    title = { Text("ProtoLink") },
                    actions = {
                        // Always enabled: while syncing, syncNow coalesces (deferredFull) —
                        // disabled button made three-way Sync taps no-ops under Cloud loaded.
                        IconButton(onClick = { vm.syncNow() }) {
                            Icon(Icons.Default.Sync, "Sync")
                        }
                        // MCA1: New group icon near Settings (left of MBP1 ← / Settings).
                        if (state.authenticated &&
                            MessengerContactsChrome.shouldShowShellNewGroup(
                                tab == AuthShellGate.MESSENGER_TAB
                            )
                        ) {
                            IconButton(onClick = { showMessengerCreateGroup = true }) {
                                Icon(Icons.Default.GroupAdd, contentDescription = "New group")
                            }
                        }
                        // MBP1: ← left of Settings when chat list is off-screen (narrow open conversation).
                        if (MessengerNarrowShell.shouldShowShellBack(compactWidth, messengerInChat)) {
                            IconButton(onClick = { vm.clearSelectedContact() }) {
                                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                            }
                        }
                        // QBP1: ← left of Settings when Folders tree is off-screen (narrow contents).
                        if (qsShowShellBack) {
                            IconButton(onClick = {
                                qsNarrowPanel = CloudNarrowShell.afterBackToTree()
                            }) {
                                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                            }
                        }
                        IconButton(onClick = { vm.toggleSettings(true) }) { Icon(Icons.Default.Settings, "Settings") }
                    }
                )
            }
        },
        bottomBar = {
            // STP1/STR1: NavigationBar always visible; busy status sits to the right of tabs (same row).
            val messengerStatus = rememberMessengerBottomStatusText(
                isChatLoading = state.isChatLoading,
                isContactsLoading = state.isContactsLoading
            )
            val shellStatus = ru.protolink.communicator.util.ShellTabStatusPanel.resolveDisplayText(
                isMessengerTab = tab == AuthShellGate.MESSENGER_TAB,
                isQuickStoreTab = tab == AuthShellGate.QUICK_STORE_TAB,
                messengerBottomStatus = messengerStatus,
                cloudStatus = state.status
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavigationBar(modifier = Modifier.weight(1f)) {
                    NavigationBarItem(
                        selected = tab == AuthShellGate.MESSENGER_TAB,
                        onClick = {
                            if (AuthShellGate.shouldPromptLoginForTab(
                                    state.authenticated, AuthShellGate.MESSENGER_TAB
                                )
                            ) {
                                promptLogin()
                                return@NavigationBarItem
                            }
                            // Returning to Messenger shows the chat list (not a leftover thread).
                            if (tab != AuthShellGate.MESSENGER_TAB && compactWidth) {
                                vm.clearSelectedContact()
                            }
                            // NBS1 AT-NBS-2: leave Quick store Notes pane → flush before tab change.
                            switchTabFlushingNotes(
                                target = AuthShellGate.MESSENGER_TAB,
                                currentTab = tab,
                                web = notesWebView,
                                scope = appScope,
                                vm = vm
                            ) { tab = it }
                        },
                        icon = { Icon(Icons.Default.Message, null) }, label = { Text("Messenger") })
                    NavigationBarItem(
                        selected = tab == AuthShellGate.QUICK_STORE_TAB,
                        onClick = {
                            switchTabFlushingNotes(
                                target = AuthShellGate.QUICK_STORE_TAB,
                                currentTab = tab,
                                web = notesWebView,
                                scope = appScope,
                                vm = vm
                            ) { tab = it }
                        },
                        icon = { Icon(Icons.Default.Folder, null) },
                        label = { Text("Quick store") })
                }
                // CSB3/MLS4/STP1/NER1: never paint quiet Ready; hide status text only when idle.
                if (ru.protolink.communicator.util.ShellTabStatusPanel.showStatusText(shellStatus)) {
                    val statusText = shellStatus!!
                    val showCancel = tab == AuthShellGate.QUICK_STORE_TAB &&
                        ru.protolink.communicator.util.CloudBigFolderOpControl
                            .isCancellableBusyStatus(statusText)
                    val showRetry = tab == AuthShellGate.QUICK_STORE_TAB &&
                        ru.protolink.communicator.util.CloudBigFolderOpControl
                            .isRetryableStatus(statusText)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                        if (showCancel) {
                            TextButton(onClick = { vm.cancelCloudOp() }) {
                                Text("Cancel")
                            }
                        }
                        if (showRetry) {
                            TextButton(onClick = { vm.retryCloudOp() }) {
                                Text("Retry")
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize()
        ) {
            when (tab) {
                AuthShellGate.MESSENGER_TAB -> MessengerScreen(
                    vm,
                    state,
                    compactWidth = compactWidth,
                    showCreateGroup = showMessengerCreateGroup,
                    onShowCreateGroupChange = { showMessengerCreateGroup = it }
                )
                AuthShellGate.QUICK_STORE_TAB -> CloudScreen(
                    vm,
                    state,
                    onNotesWebViewChanged = { notesWebView = it },
                    narrowPanel = qsNarrowPanel,
                    onNarrowPanelChange = { qsNarrowPanel = it },
                    onTreePaintedChange = { qsTreePainted = it }
                )
            }
        }
    }
}

@Composable
fun SettingsScreen(
    vm: MainViewModel,
    state: UiState,
    onClose: () -> Unit,
    onSignIn: () -> Unit = onClose
) {
    var api by remember { mutableStateOf(state.settings.apiBaseAddress) }
    var showChangePassword by remember { mutableStateOf(false) }
    val tgBg = Color(0xFFEFEFF4)
    val tgBlue = Color(0xFF2AABEE)
    val tgCell = Color.White
    val tgDivider = Color(0xFFD1D1D6)
    val tgMuted = Color(0xFF8E8E93)
    val accountLang = remember { java.util.Locale.getDefault().toLanguageTag() }
    val settingsContext = LocalContext.current
    val pickNotesRoot = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            settingsContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            vm.addNotesRoot(uri.toString())
        }
    }

    if (showChangePassword && state.authenticated) {
        ChangePasswordDialog(
            vm = vm,
            lang = accountLang,
            onDismiss = { showChangePassword = false }
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(tgBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(tgCell)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("Close", color = tgBlue) }
            Text(
                "Settings",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.width(64.dp))
        }
        Divider(color = tgDivider, thickness = 0.5.dp)

        // CSB3: Settings status chrome also hides quiet Ready.
        if (ru.protolink.communicator.util.CloudStatusStrip.showStatusBanner(state.status)) {
            Text(
                state.status,
                color = tgMuted,
                fontSize = 13.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tgCell)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
            Divider(color = tgDivider, thickness = 0.5.dp)
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item {
                TgSettingsSectionLabel("Account")
                TgSettingsCard {
                    if (state.authenticated) {
                        TgSettingsRow(
                            title = state.login.ifBlank { "Signed in" },
                            subtitle = "Logged in",
                            trailing = {
                                TextButton(onClick = { vm.logout() }) {
                                    Text("Log out", color = Color(0xFFFF3B30))
                                }
                            }
                        )
                        Divider(Modifier.padding(start = 16.dp), color = tgDivider, thickness = 0.5.dp)
                        TgSettingsRow(
                            title = ChangePasswordStrings.menuLabel(accountLang),
                            subtitle = ChangePasswordStrings.menuHint(accountLang),
                            trailing = {
                                TextButton(onClick = { showChangePassword = true }) {
                                    Text(ChangePasswordStrings.menuLabel(accountLang), color = tgBlue)
                                }
                            }
                        )
                        Divider(Modifier.padding(start = 16.dp), color = tgDivider, thickness = 0.5.dp)
                        TgSettingsRow(
                            title = ShareAccountStrings.copyMyIdLabel(accountLang),
                            subtitle = ShareAccountStrings.copyMyIdHint(accountLang),
                            trailing = {
                                TextButton(onClick = { vm.copyMyUserId() }) {
                                    Text(ShareAccountStrings.copyMyIdLabel(accountLang), color = tgBlue)
                                }
                            }
                        )
                    } else {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "Sign in or create an account to use Messenger and Cloud.",
                                color = tgMuted,
                                fontSize = 14.sp
                            )
                            Button(
                                onClick = onSignIn,
                                modifier = Modifier.fillMaxWidth(),
                                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = tgBlue)
                            ) { Text("Sign in / Create account") }
                        }
                    }
                }
            }

            item {
                TgSettingsSectionLabel("Messenger")
                TgSettingsCard {
                    TgSettingsRow(
                        title = MessengerImageDownscaleStrings.toggleTitle(accountLang),
                        subtitle = MessengerImageDownscaleStrings.toggleHint(accountLang),
                        trailing = {
                            Switch(
                                checked = state.settings.reducePhotoSizeBeforeSend,
                                onCheckedChange = { on ->
                                    vm.saveSettings(
                                        state.settings.copy(reducePhotoSizeBeforeSend = on)
                                    )
                                }
                            )
                        }
                    )
                }
            }

            item {
                val notesRoots = NotesRootSettings.resolveRoots(state.settings)
                val selectedRoot = NotesRootSettings.resolveSelected(state.settings, notesRoots)
                TgSettingsSectionLabel("Notes")
                TgSettingsCard {
                    if (notesRoots.isEmpty()) {
                        TgSettingsRow(
                            title = "Notes root folders",
                            subtitle = "Add a local folder for offline Notes",
                            trailing = {
                                TextButton(onClick = { pickNotesRoot.launch(null) }) {
                                    Text("Add folder", color = tgBlue)
                                }
                            }
                        )
                    } else {
                        notesRoots.forEachIndexed { index, uri ->
                            if (index > 0) {
                                Divider(Modifier.padding(start = 16.dp), color = tgDivider, thickness = 0.5.dp)
                            }
                            val label = MapLocalFolderStrings.suggestedFolderNameFromUri(uri)
                            val isSelected = NotesRootSettings.urisEqual(uri, selectedRoot)
                            TgSettingsRow(
                                title = if (isSelected) "$label (selected)" else label,
                                subtitle = "Remove drops from list only — files stay",
                                trailing = {
                                    Row {
                                        if (!isSelected) {
                                            TextButton(onClick = { vm.selectNotesRoot(uri) }) {
                                                Text("Select", color = tgBlue)
                                            }
                                        }
                                        TextButton(onClick = { vm.removeNotesRoot(uri) }) {
                                            Text("Remove", color = Color(0xFFFF3B30))
                                        }
                                    }
                                }
                            )
                        }
                        Divider(Modifier.padding(start = 16.dp), color = tgDivider, thickness = 0.5.dp)
                        TgSettingsRow(
                            title = "Add Notes folder",
                            subtitle = "OpenDocumentTree — take persistable permission",
                            trailing = {
                                TextButton(onClick = { pickNotesRoot.launch(null) }) {
                                    Text("Add", color = tgBlue)
                                }
                            }
                        )
                    }
                }
            }

            item {
                TgSettingsSectionLabel("Connection")
                TgSettingsCard {
                    TgSettingsRow(
                        title = "App version",
                        subtitle = state.appVersion
                    )
                    Divider(Modifier.padding(start = 16.dp), color = tgDivider, thickness = 0.5.dp)
                    TgSettingsRow(
                        title = "API version",
                        subtitle = state.apiVersionText.ifBlank { "…" },
                        trailing = {
                            TextButton(onClick = { vm.refreshApiVersion() }) {
                                Text("Refresh", color = tgBlue)
                            }
                        }
                    )
                    Divider(Modifier.padding(start = 16.dp), color = tgDivider, thickness = 0.5.dp)
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("API base URL", color = tgMuted, fontSize = 13.sp)
                        OutlinedTextField(api, { api = it }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        TextButton(onClick = { vm.saveSettings(state.settings.copy(apiBaseAddress = api)) }) {
                            Text("Save API", color = tgBlue)
                        }
                    }
                }
            }

            if (state.authenticated) {
                item {
                    val mapLang = remember { java.util.Locale.getDefault().toLanguageTag() }
                    TgSettingsSectionLabel("Cloud sync")
                    TgSettingsCard {
                        TgSettingsRow(
                            title = MapLocalFolderStrings.hubCta(mapLang),
                            subtitle = "Opens Cloud wizard (not Settings-only)",
                            trailing = {
                                TextButton(onClick = {
                                    onClose()
                                    vm.requestAddLocalFolderWizard()
                                }) {
                                    Text("Open", color = tgBlue)
                                }
                            }
                        )
                    }
                }
            }

            if (state.mappings.isNotEmpty()) {
                item {
                    TgSettingsSectionLabel("Mapped folders")
                    TgSettingsCard {
                        state.mappings.forEachIndexed { index, m ->
                            if (index > 0) {
                                Divider(Modifier.padding(start = 16.dp), color = tgDivider, thickness = 0.5.dp)
                            }
                            Column(Modifier.padding(vertical = 4.dp)) {
                                TgSettingsRow(
                                    title = m.cloudFolderName.ifBlank { m.cloudFolderId.take(8) },
                                    subtitle = m.localPath
                                )
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = { vm.requestForceUpload(m.cloudFolderId) },
                                        enabled = !state.forceRunning
                                    ) { Text("Upload all", color = tgBlue) }
                                    TextButton(
                                        onClick = { vm.requestForceDownload(m.cloudFolderId) },
                                        enabled = !state.forceRunning
                                    ) { Text("Download all", color = tgBlue) }
                                    TextButton(onClick = { vm.unmapFolder(m.cloudFolderId) }) {
                                        Text("Unmap", color = Color(0xFFFF3B30))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TgSettingsSectionLabel(text: String) {
    Text(
        text.uppercase(),
        color = Color(0xFF8E8E93),
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun TgSettingsCard(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 0.dp)
            .background(Color.White)
    ) {
        content()
    }
}

@Composable
private fun TgSettingsRow(
    title: String,
    subtitle: String? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontSize = 17.sp, color = Color(0xFF000000))
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    fontSize = 13.sp,
                    color = Color(0xFF8E8E93),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        trailing?.invoke()
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CloudScreen(
    vm: MainViewModel,
    state: UiState,
    onNotesWebViewChanged: (WebView?) -> Unit = {},
    narrowPanel: CloudNarrowShell.Panel? = null,
    onNarrowPanelChange: ((CloudNarrowShell.Panel) -> Unit)? = null,
    onTreePaintedChange: ((Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val notesScope = rememberCoroutineScope()
    var notesWebViewRef by remember { mutableStateOf<WebView?>(null) }
    fun bindNotesWebView(web: WebView?) {
        notesWebViewRef = web
        onNotesWebViewChanged(web)
    }
    var wizardLocalUri by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(
        state.authenticated,
        state.mappings.size,
        state.myCloudRootId,
        state.cloudItems.size,
        state.cloudFolderTree.size
    ) {
        vm.ensureQuickStoreFolderTree()
    }
    val pickTreeForAddLocalOnly = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            // QSL1: Add local = NotesRootSettings only (addNotesRoot → openLocalOnlyRoot).
            vm.addNotesRoot(uri.toString())
        }
    }
    val pickTreeForCurrentMap = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            vm.mapCurrentFolder(uri.toString())
        }
    }
    val pickTreeForWizard = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            wizardLocalUri = uri.toString()
            vm.refreshMapWizardCandidates()
        } else {
            // User cancelled SAF — close wizard (AT-MAP-1 entry must not stick open empty).
            vm.dismissMapLocalFolderWizard()
        }
    }
    LaunchedEffect(state.mapWizardOpen, state.mapWizardPrefillUri) {
        if (!state.mapWizardOpen) {
            wizardLocalUri = null
            return@LaunchedEffect
        }
        val prefill = state.mapWizardPrefillUri
        if (!prefill.isNullOrBlank()) {
            wizardLocalUri = prefill
        } else if (wizardLocalUri.isNullOrBlank()) {
            pickTreeForWizard.launch(null)
        }
    }
    var showCreateFolder by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf("") }
    var itemMenuId by remember { mutableStateOf<String?>(null) }
    var treeMenuId by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var headerOverflowOpen by remember { mutableStateOf(false) }
    var leaveConfirmEntityId by remember { mutableStateOf<String?>(null) }
    // QDN1: CIP2 facts via Info dialog (not lasting header strip).
    var infoSnapshot by remember {
        mutableStateOf<ru.protolink.communicator.util.CloudItemInfoFacts.Snapshot?>(null)
    }
    val lang = remember { java.util.Locale.getDefault().toLanguageTag() }
    val openFile = state.cloudOpenFile
    // QSC1: never fall back to product word Cloud / My Cloud for chrome title; real names only.
    val folderName = openFile?.name
        ?: state.breadcrumb.lastOrNull()?.second
        ?: ""
    // CIT1/QSC1: omit canonical My Cloud / empty when no real folder name.
    val headerEntityId = openFile?.id ?: state.breadcrumb.lastOrNull()?.first
    val headerTitle = remember(headerEntityId, folderName, state.myCloudRootId) {
        if (folderName.isBlank()) {
            ""
        } else {
            ru.protolink.communicator.util.CloudPathStrip.forEntityHeaderTitle(
                headerEntityId,
                folderName,
                state.myCloudRootId
            )
        }
    }
    val igSurface = Color(0xFFFAFAFA)
    val igBorder = Color(0xFFDBDBDB)
    val igAccent = Color(0xFF262626)
    val mappedIds = remember(state.mappings) { state.mappings.map { it.cloudFolderId }.toSet() }
    val currentId = state.breadcrumb.lastOrNull()?.first
    val crumbIds = remember(state.breadcrumb) { state.breadcrumb.map { it.first } }
    // QSB1: no path-strip crumbs/Up; Folders tree is sole path nav. File preview close ≠ folder Up.
    val isSharedListing = currentId.equals(
        ru.protolink.communicator.util.CloudVirtualNodes.SHARED_WITH_ME_ID,
        ignoreCase = true
    )
    val isSharedByMeListing = currentId.equals(
        ru.protolink.communicator.util.CloudVirtualNodes.SHARED_BY_ME_ID,
        ignoreCase = true
    )
    val isRecentListing = currentId.equals(
        ru.protolink.communicator.util.CloudVirtualNodes.RECENT_ID,
        ignoreCase = true
    )
    val isVirtualCurrent = currentId != null &&
        ru.protolink.communicator.util.CloudVirtualNodes.isVirtual(currentId)
    val canMap = ru.protolink.communicator.util.CloudSharedScope.canMapCurrentFolder(
        currentId,
        crumbIds,
        mappedIds,
        state.shareRootCanWrite
    )
    val showBrowseOnlyHint = ru.protolink.communicator.util.CloudSharedScope.showSharedBrowseOnlyHint(
        currentId,
        crumbIds,
        state.shareRootCanWrite
    )
    val canDeleteCurrent =
        currentId != null &&
            openFile == null &&
            !isVirtualCurrent &&
            state.breadcrumb.size > 1 &&
            ru.protolink.communicator.util.CloudFolderDelete.canDeleteItem(
                isVirtualEntry = false,
                itemId = currentId,
                breadcrumbIds = crumbIds,
                shareRootCanWrite = state.shareRootCanWrite
            )
    val canLeaveCurrentSharedRoot = ru.protolink.communicator.util.CloudSharedScope.canLeaveOpenShareRoot(
        currentId,
        crumbIds,
        state.shareRootCanWrite
    )
    val showAddLocalOnlyCta = MapLocalFolderUi.showAddLocalCta(
        currentId,
        crumbIds,
        state.shareRootCanWrite
    )
    val showMapLocalCta = MapLocalFolderUi.showHubCta(
        state.authenticated,
        currentId,
        crumbIds,
        mappedIds,
        state.shareRootCanWrite
    )
    val canMutate = currentId != null && !isVirtualCurrent
    val canShareCurrent = currentId != null && !isVirtualCurrent
    // E9h: narrow stack — cold = Folders tree; open folder → contents; Back → tree.
    // QBP1: panel may be hoisted to shell TopAppBar (← left of Settings).
    var localNarrowPanel by remember { mutableStateOf(CloudNarrowShell.coldOpenPanel()) }
    val narrowPanelState = narrowPanel ?: localNarrowPanel
    fun setNarrowPanel(panel: CloudNarrowShell.Panel) {
        if (onNarrowPanelChange != null) onNarrowPanelChange(panel) else localNarrowPanel = panel
    }
    val qsNotesMode = state.quickStoreNotesMode
    val showQsNotesPane =
        ru.protolink.communicator.navigation.QuickStoreNotesPaneVisibility.showNotesPane(qsNotesMode)
    val showQsFolderList =
        ru.protolink.communicator.navigation.QuickStoreNotesPaneVisibility.showFolderList(qsNotesMode)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
    val isNarrowShell = CloudNarrowShell.isNarrow(maxWidth.value)
    val hasTreeRows = state.cloudFolderTree.isNotEmpty()
    val showTreePanel = CloudNarrowShell.showTreePanel(isNarrowShell, narrowPanelState, hasTreeRows)
    // TWX1: publish paint truth to shell TopAppBar so ← XOR never uses a divergent width.
    SideEffect { onTreePaintedChange?.invoke(showTreePanel) }
    val showContentsPanel =
        CloudNarrowShell.showContentsPanel(isNarrowShell, narrowPanelState, hasTreeRows) &&
            showQsFolderList
    val showBackToTree =
        CloudNarrowShell.shouldShowBackToTree(isNarrowShell, narrowPanelState, hasTreeRows)
    BackHandler(
        enabled = CloudNarrowShell.shouldHandleSystemBackToTree(
            isNarrowShell,
            narrowPanelState,
            hasTreeRows
        )
    ) {
        setNarrowPanel(CloudNarrowShell.afterBackToTree())
    }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Top
    ) {
        // CFC1/QSC1: no Locations ⋮ SWM/SBM/Recent; no Cloud product title / avatar header line.
        // QBP1: folder ← lives in TopAppBar left of Settings; file-close ← stays here (HBT1).
        // QDN1: lasting CIP2 items/Sync strip removed — Info menu → dialog.
        fun openCloudInfo(
            id: String?,
            name: String,
            isFolder: Boolean,
            sizeDisplay: String? = null,
            treePresence: ru.protolink.communicator.util.CloudInteractiveListing.CloudPresenceKind? = null,
            treeUnderSyncMap: Boolean? = null
        ) {
            if (id.isNullOrBlank() && name.isBlank()) return
            val row = id?.let { rid ->
                state.cloudItems.firstOrNull { it.id.equals(rid, ignoreCase = true) }
            }
            val treeRow = id?.let { rid ->
                state.cloudFolderTree.firstOrNull { it.id.equals(rid, ignoreCase = true) }
            }
            val sync = row?.syncStatusLabel?.takeIf { it.isNotBlank() }
                ?: if (isFolder && id != null && mappedIds.any { it.equals(id, ignoreCase = true) }) {
                    ru.protolink.communicator.sync.model.CloudItemSyncStatus.Synced
                } else {
                    null
                }
            val mapping = id?.let { rid ->
                state.mappings.firstOrNull { it.cloudFolderId.equals(rid, ignoreCase = true) }
                    ?.localPath
                    ?.takeIf { it.isNotBlank() }
            }
            val childCount = if (isFolder && id != null && id.equals(currentId, ignoreCase = true)) {
                "${state.cloudItems.size} items · ${state.mappings.size} mapped"
            } else {
                null
            }
            // FPI2: Presence from listing/tree chrome — never leave Id-only when presence is known.
            var presenceKind = treePresence
                ?: row?.presence
                ?: treeRow?.presence
                ?: ru.protolink.communicator.util.CloudInteractiveListing.CloudPresenceKind.Unknown
            if (presenceKind ==
                ru.protolink.communicator.util.CloudInteractiveListing.CloudPresenceKind.Unknown &&
                id != null &&
                ru.protolink.communicator.util.QuickStoreLocalRootIds.isLocalBrowseId(id)
            ) {
                presenceKind =
                    ru.protolink.communicator.util.CloudInteractiveListing.CloudPresenceKind.LocalOnly
            }
            if (presenceKind ==
                ru.protolink.communicator.util.CloudInteractiveListing.CloudPresenceKind.Unknown &&
                id != null &&
                mappedIds.any { it.equals(id, ignoreCase = true) }
            ) {
                presenceKind =
                    ru.protolink.communicator.util.CloudInteractiveListing.CloudPresenceKind.Both
            }
            // UAM1: provisional LocalOnly under map — never Info-default to Both.
            if (presenceKind ==
                ru.protolink.communicator.util.CloudInteractiveListing.CloudPresenceKind.Unknown &&
                id != null &&
                ru.protolink.communicator.util.CloudInteractiveListing.isProvisionalLocalId(id)
            ) {
                presenceKind =
                    ru.protolink.communicator.util.CloudInteractiveListing.CloudPresenceKind.LocalOnly
            }
            val underMap = treeUnderSyncMap
                ?: treeRow?.underSyncMap
                ?: (id != null && (
                    mappedIds.any { it.equals(id, ignoreCase = true) } ||
                        ru.protolink.communicator.util.CloudInteractiveListing.isProvisionalLocalId(id)
                    ))
            val presenceLabel = if (isFolder) {
                ru.protolink.communicator.util.CloudInteractiveListing
                    .infoPresenceLabel(presenceKind, underMap)
                    .takeIf { it.isNotBlank() }
            } else {
                null
            }
            infoSnapshot = ru.protolink.communicator.util.CloudItemInfoFacts.Snapshot(
                title = name.ifBlank { id.orEmpty() }.ifBlank { "Info" },
                presenceLabel = presenceLabel,
                syncLabel = sync,
                idText = id?.takeIf {
                    it.isNotBlank() && !ru.protolink.communicator.util.CloudVirtualNodes.isVirtual(it)
                },
                childCountText = childCount,
                sizeText = sizeDisplay?.takeIf { it.isNotBlank() && it != "—" },
                mappingPath = mapping,
                shareHint = null
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 56.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // QBP1: tree Back is shell TopAppBar. File-preview close ← stays here (HBT1).
            if (!showBackToTree &&
                CloudNarrowShell.shouldShowFileCloseBack(showTreePanel, openFile != null)
            ) {
                // Close file preview only — do not resurrect folder path-Up (QSB1).
                IconButton(onClick = { vm.cloudNavigateUp() }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = igAccent)
                }
            }
            // QDN1: spacer only — no lasting CIP2 facts in header.
            Spacer(Modifier.width(0.dp).weight(1f))
            if (canShareCurrent) {
                IconButton(onClick = { vm.copyCanonicalLink(currentId) }) {
                    Icon(Icons.Default.Link, contentDescription = ShareSheetStrings.copyLink(lang), tint = igAccent)
                }
                IconButton(onClick = { vm.openShareForCurrentFolder() }) {
                    Icon(Icons.Default.IosShare, contentDescription = ShareSheetStrings.shareButton(lang), tint = igAccent)
                }
            }
            // Listing reload only — full mapped sync stays on the app TopAppBar (no duplicate Sync chrome).
            IconButton(onClick = { state.breadcrumb.lastOrNull()?.first?.let { vm.loadCloudFolder(it) } }) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = igAccent)
            }
            if (canMutate) {
                IconButton(onClick = { showCreateFolder = true }) {
                    Icon(Icons.Default.Add, contentDescription = "New", tint = igAccent)
                }
            }
            // QDN1: overflow always offers Info; Delete/Leave when applicable (CFC1: no Locations).
            Box {
                IconButton(onClick = { headerOverflowOpen = true }) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "More",
                        tint = igAccent
                    )
                }
                DropdownMenu(
                    expanded = headerOverflowOpen,
                    onDismissRequest = { headerOverflowOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Info") },
                        onClick = {
                            headerOverflowOpen = false
                            openCloudInfo(
                                id = openFile?.id ?: currentId,
                                name = folderName.ifBlank { headerTitle },
                                isFolder = openFile == null,
                                sizeDisplay = openFile?.let { of ->
                                    state.cloudItems.firstOrNull { it.id.equals(of.id, ignoreCase = true) }
                                        ?.sizeDisplay
                                }
                            )
                        }
                    )
                    // AT-SFD-9: open CloudFolder page Delete → same E12 fork as list rows.
                    if (canDeleteCurrent && currentId != null) {
                        DropdownMenuItem(
                            text = {
                                Text(ru.protolink.communicator.util.CloudFolderDelete.deleteMenu(lang))
                            },
                            onClick = {
                                headerOverflowOpen = false
                                vm.requestDeleteCloudItem(
                                    CloudItem(
                                        id = currentId,
                                        name = folderName.ifBlank { headerTitle }.ifBlank { currentId },
                                        isFolder = true,
                                        isShareRoot = canLeaveCurrentSharedRoot
                                    )
                                )
                            }
                        )
                    }
                    if (canLeaveCurrentSharedRoot) {
                        DropdownMenuItem(
                            text = {
                                Text(ru.protolink.communicator.util.ShareSheetCloudStrings.leaveMenu(lang))
                            },
                            onClick = {
                                headerOverflowOpen = false
                                currentId?.let { leaveConfirmEntityId = it }
                            }
                        )
                    }
                }
            }
        }

        Divider(color = igBorder, thickness = 0.5.dp)

        if (showAddLocalOnlyCta) {
            TextButton(
                onClick = { pickTreeForAddLocalOnly.launch(null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Default.CreateNewFolder, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(MapLocalFolderStrings.addLocalOnlyCta(lang))
            }
        }
        if (showMapLocalCta) {
            TextButton(
                onClick = { vm.requestAddLocalFolderWizard() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Default.Cloud, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(MapLocalFolderStrings.hubCta(lang))
            }
        }

        if (state.mappings.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(state.mappings, key = { it.cloudFolderId }) { m ->
                    val label = m.cloudFolderName.ifBlank { m.cloudFolderId.take(6) }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(72.dp)
                            .clickable {
                                setNarrowPanel(CloudNarrowShell.afterOpenBrowseTarget())
                                vm.openMappedFolder(
                                    m.cloudFolderId,
                                    m.cloudFolderName.ifBlank { m.cloudFolderId.take(8) }
                                )
                            }
                    ) {
                        Box(
                            Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(
                                    brush = androidx.compose.ui.graphics.Brush.linearGradient(
                                        listOf(Color(0xFFF58529), Color(0xFFDD2A7B), Color(0xFF8134AF))
                                    )
                                )
                                .padding(2.5.dp)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .padding(2.dp)
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(igSurface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        label.take(1).uppercase(),
                                        fontWeight = FontWeight.Bold,
                                        color = igAccent
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 11.sp,
                            color = igAccent,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            Divider(color = igBorder, thickness = 0.5.dp)
        }

        // QSB1: path-strip crumb row removed — Folders tree is sole path nav.

        // Map / unmap above the remaining-height pane so LazyColumn keeps the viewport
        // (1.1.21 nested map CTA inside the weight pane left only ~129px for kids).
        if (showContentsPanel && (canMap || (currentId != null && mappedIds.contains(currentId)))) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canMap) {
                    TextButton(onClick = { pickTreeForCurrentMap.launch(null) }) {
                        Icon(Icons.Default.Link, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(MapLocalFolderStrings.mapThisFolder(lang))
                    }
                }
                if (currentId != null && mappedIds.contains(currentId)) {
                    TextButton(onClick = { vm.openMappedFolderOnDisk(currentId) }) {
                        Text("Open on disk")
                    }
                    TextButton(onClick = { vm.unmapFolder(currentId) }) {
                        Text(ru.protolink.communicator.util.ShareSheetCloudStrings.unmap(lang))
                    }
                }
            }
        }
        if (showContentsPanel && showBrowseOnlyHint) {
            Text(
                ru.protolink.communicator.util.ShareSheetCloudStrings.browseOnlyHint(lang),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                fontSize = 13.sp,
                color = Color(0xFF8E8E8E)
            )
        }

        // E9 / E9h: wide = Folders tree | details; narrow (<700dp) = tree XOR contents.
        // 1.1.23 Column(weight)→LazyColumn(weight) still left LazyColumn h=183 on ADY-LX9:
        // header Row expanded ~1150px (icons y≈837) and nested LazyColumn(weight) kept the
        // list strip. Fix = header heightIn cap + Messenger Box(weight)→LazyColumn(fillMaxSize)
        // (no nested LazyColumn weight). Tree keeps verticalScroll Column (already PASS).
        @Composable
        fun FolderLookTabs() {
            // LCO2: compact Local · Cloud · Combined (a11y Local/Cloud/Combined look).
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    FolderLookMode.Local to "Local look",
                    FolderLookMode.Cloud to "Cloud look",
                    FolderLookMode.Combined to "Combined look"
                ).forEach { (mode, a11y) ->
                    val selected = state.folderLookMode == mode
                    TextButton(
                        onClick = { vm.setFolderLookMode(mode) },
                        modifier = Modifier.semantics { contentDescription = a11y },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = when (mode) {
                                FolderLookMode.Local -> "Local"
                                FolderLookMode.Cloud -> "Cloud"
                                FolderLookMode.Combined -> "Combined"
                            },
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) igAccent else Color(0xFF8E8E8E)
                        )
                    }
                }
            }
        }
        @Composable
        fun CloudFolderTreePane(paneModifier: Modifier) {
            // CFL1: no “Folders”/«Папки» heading — tree rows only; LCO2 look tabs above.
            Column(
                paneModifier
                    .background(igSurface)
            ) {
                FolderLookTabs()
                // FTI1 / AT-FTI1-3: open treeMenuId stays until dismiss or that row is gone.
                LaunchedEffect(state.cloudFolderTree, treeMenuId) {
                    val openId = treeMenuId ?: return@LaunchedEffect
                    if (state.cloudFolderTree.none { it.id.equals(openId, ignoreCase = true) }) {
                        treeMenuId = null
                    }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    state.cloudFolderTree.forEach { row ->
                        // Expand + open are sibling click targets (not nested) so name taps
                        // reliably open the folder (AT-CE3) and chevron still toggles (AT-CE9…11).
                        // E9h: name/row open switches narrow panel; chevron expand does not.
                        // QFR1: long-press name → Rename (writable folders).
                        // FTI1: key(row.id) keeps the row composition (and open DropdownMenu) across Sync paints.
                        key(row.id) {
                        val treeMenuOpen = treeMenuId == row.id
                        val canRenameTree = vm.canRenameCloudFolder(
                            row.id,
                            isFolder = true,
                            isVirtualEntry = false
                        )
                        Box {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (row.selected) Color(0xFFE8E8E8) else Color.Transparent
                                    )
                                    .padding(
                                        start = (6 + row.depth * 12).dp,
                                        end = 6.dp,
                                        top = 4.dp,
                                        bottom = 4.dp
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .size(22.dp)
                                        .clickable(
                                            enabled = row.canExpand || row.isLoading || row.isExpanded
                                        ) { vm.toggleFolderTreeExpand(row.id) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    when {
                                        row.isLoading ->
                                            CircularProgressIndicator(
                                                Modifier.size(12.dp),
                                                color = igAccent,
                                                strokeWidth = 1.5.dp
                                            )
                                        row.canExpand || row.isExpanded ->
                                            Icon(
                                                if (row.isExpanded) Icons.Default.ExpandMore
                                                else Icons.Default.KeyboardArrowRight,
                                                contentDescription = if (row.isExpanded) "Collapse" else "Expand",
                                                modifier = Modifier.size(16.dp),
                                                tint = Color(0xFF8E8E8E)
                                            )
                                    }
                                }
                                // RSC1/ASC1 + FIC1: composite icon is a sibling hit target (not inside name open).
                                // Expandable → toggleFolderTreeExpand; leaf → open (Decision FIC1).
                                run {
                                    val darkChrome = isSystemInDarkTheme()
                                    val chrome = row.folderTreeChrome
                                    val contentIcon = when (row.folderContentKind) {
                                        ru.protolink.communicator.util.CloudInteractiveListing
                                            .FolderContentKind.Note -> Icons.Outlined.Description
                                        ru.protolink.communicator.util.CloudInteractiveListing
                                            .FolderContentKind.NoteMixed -> Icons.Outlined.FolderCopy
                                        else -> Icons.Default.Folder
                                    }
                                    val cloudLightChip =
                                        chrome == ru.protolink.communicator.util.CloudInteractiveListing
                                            .FolderTreeChromeKind.Cloud && !darkChrome
                                    val statusTint = Color(
                                        if (cloudLightChip) {
                                            ru.protolink.communicator.util.CloudInteractiveListing
                                                .FOLDER_TREE_STATUS_CLOUD_DARK_ARGB
                                        } else {
                                            ru.protolink.communicator.util.CloudInteractiveListing
                                                .folderTreeStatusArgb(chrome, darkChrome)
                                        }
                                    )
                                    val iconAffordance =
                                        ru.protolink.communicator.util.FolderTreeIconClick
                                            .showExpandAffordance(
                                                row.canExpand,
                                                row.isExpanded,
                                                row.isLoading
                                            )
                                    Box(
                                        Modifier
                                            .padding(end = 4.dp)
                                            .clickable {
                                                when (
                                                    ru.protolink.communicator.util.FolderTreeIconClick
                                                        .resolve(
                                                            ru.protolink.communicator.util
                                                                .FolderTreeIconClick.Target.CompositeIcon,
                                                            iconAffordance
                                                        )
                                                ) {
                                                    ru.protolink.communicator.util.FolderTreeIconClick
                                                        .Intent.ToggleExpand ->
                                                        vm.toggleFolderTreeExpand(row.id)
                                                    ru.protolink.communicator.util.FolderTreeIconClick
                                                        .Intent.Open -> {
                                                        setNarrowPanel(
                                                            CloudNarrowShell.afterOpenFolderFromTree()
                                                        )
                                                        vm.openCloudFolderTreeRow(row.id)
                                                    }
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (cloudLightChip) {
                                            Box(
                                                Modifier
                                                    .size(16.dp)
                                                    .background(
                                                        Color(
                                                            ru.protolink.communicator.util
                                                                .CloudInteractiveListing
                                                                .FOLDER_TREE_STATUS_CLOUD_LIGHT_FILL_ARGB
                                                        ),
                                                        RoundedCornerShape(2.dp)
                                                    )
                                                    .border(
                                                        width = 1.dp,
                                                        color = Color(
                                                            ru.protolink.communicator.util
                                                                .CloudInteractiveListing
                                                                .FOLDER_TREE_STATUS_CLOUD_LIGHT_OUTLINE_ARGB
                                                        ),
                                                        shape = RoundedCornerShape(2.dp)
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    contentIcon,
                                                    contentDescription = row.folderTreeIconAutomationName,
                                                    modifier = Modifier.size(12.dp),
                                                    tint = statusTint
                                                )
                                            }
                                        } else {
                                            Icon(
                                                contentIcon,
                                                contentDescription = row.folderTreeIconAutomationName,
                                                modifier = Modifier.size(16.dp),
                                                tint = statusTint
                                            )
                                        }
                                    }
                                }
                                Row(
                                    Modifier
                                        .weight(1f)
                                        .combinedClickable(
                                            onClick = {
                                                setNarrowPanel(CloudNarrowShell.afterOpenFolderFromTree())
                                                vm.openCloudFolderTreeRow(row.id)
                                            },
                                            onLongClick = {
                                                // QDN1: Info always; Rename when writable.
                                                treeMenuId = row.id
                                            }
                                        ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = row.name,
                                        fontSize = 12.sp,
                                        fontWeight = if (row.selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = igAccent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    // UAM1: trailing bang (not RSI1 four-state marks).
                                    if (row.showSyncAttention) {
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = ru.protolink.communicator.util.CloudInteractiveListing
                                                .SYNC_ATTENTION_GLYPH,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF8E8E8E),
                                            modifier = Modifier.semantics {
                                                contentDescription =
                                                    ru.protolink.communicator.util.CloudInteractiveListing
                                                        .SYNC_ATTENTION_AUTOMATION_NAME
                                            }
                                        )
                                    }
                                }
                            }
                            DropdownMenu(
                                expanded = treeMenuOpen,
                                onDismissRequest = { treeMenuId = null }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Info") },
                                    onClick = {
                                        treeMenuId = null
                                        openCloudInfo(
                                            id = row.id,
                                            name = row.name,
                                            isFolder = true,
                                            treePresence = row.presence,
                                            treeUnderSyncMap = row.underSyncMap
                                        )
                                    }
                                )
                                if (canRenameTree) {
                                    DropdownMenuItem(
                                        text = { Text("Rename") },
                                        onClick = {
                                            treeMenuId = null
                                            renameTarget = row.id to row.name
                                            renameDraft = row.name
                                        }
                                    )
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
        @Composable
        fun CloudContentsNameHeader() {
            // AT-CE2 details header
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(igSurface)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Name",
                    Modifier.weight(1f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF8E8E8E)
                )
                Text(
                    "Type",
                    Modifier.width(52.dp),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF8E8E8E),
                    textAlign = TextAlign.End
                )
                Text(
                    "Size",
                    Modifier.width(44.dp),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF8E8E8E),
                    textAlign = TextAlign.End
                )
                Text(
                    "Date",
                    Modifier.width(56.dp),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF8E8E8E),
                    textAlign = TextAlign.End
                )
            }
            Divider(color = igBorder, thickness = 0.5.dp)
        }
        @Composable
        fun CloudContentsPane(paneModifier: Modifier) {
            // LCO2: project full CML1 union through active look (tree rebuild shares the same mode).
            // Read cloudFolderTree so presence stamps recompose contents Local/Cloud looks.
            val treeRowsForLook = state.cloudFolderTree
            val lookItems = CloudLookFilter.projectItems(
                state.cloudItems,
                state.folderLookMode
            ) { item ->
                val rowPresence = treeRowsForLook
                    .firstOrNull { it.id.equals(item.id, ignoreCase = true) }
                    ?.presence
                    ?: treeRowsForLook
                        .firstOrNull { it.name.equals(item.name, ignoreCase = true) }
                        ?.presence
                val cloudInventoryId = (
                    item.id.isNotBlank() &&
                        !CloudInteractiveListing.isProvisionalLocalId(item.id) &&
                        !QuickStoreLocalRootIds.isLocalBrowseId(item.id)
                    ) || treeRowsForLook.any {
                    it.name.equals(item.name, ignoreCase = true) &&
                        it.id.isNotBlank() &&
                        !CloudInteractiveListing.isProvisionalLocalId(it.id) &&
                        !QuickStoreLocalRootIds.isLocalBrowseId(it.id)
                }
                CloudLookFilter.resolveMappedLookPresence(
                    item.presence,
                    rowPresence ?: vm.lookPresenceForItem(item).takeIf { it != item.presence },
                    cloudInventoryId
                )
            }
            // Messenger pattern: weight Box owns viewport; LazyColumn fillMaxSize (no nested weight).
            Box(paneModifier) {
                if (lookItems.isEmpty() && openFile == null) {
                    Column(Modifier.fillMaxSize()) {
                        CloudContentsNameHeader()
                        Box(
                            Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            ) {
                                Icon(Icons.Default.Cloud, null, Modifier.size(48.dp), tint = Color(0xFFDBDBDB))
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    when {
                                        isSharedListing ->
                                            ru.protolink.communicator.util.ShareSheetCloudStrings.emptySharedTitle(lang)
                                        isSharedByMeListing ->
                                            ru.protolink.communicator.util.ShareSheetCloudStrings.emptySharedByMeTitle(lang)
                                        isRecentListing ->
                                            ru.protolink.communicator.util.ShareSheetCloudStrings.emptyRecentTitle(lang)
                                        else ->
                                            ru.protolink.communicator.util.ShareSheetCloudStrings.emptyFolderTitle(lang)
                                    },
                                    color = igAccent,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    when {
                                        isSharedListing ->
                                            ru.protolink.communicator.util.ShareSheetCloudStrings.emptySharedBody(lang)
                                        isSharedByMeListing ->
                                            ru.protolink.communicator.util.ShareSheetCloudStrings.emptySharedByMeBody(lang)
                                        isRecentListing ->
                                            ru.protolink.communicator.util.ShareSheetCloudStrings.emptyRecentBody(lang)
                                        else ->
                                            ru.protolink.communicator.util.ShareSheetCloudStrings.emptyFolderBody(lang)
                                    },
                                    color = Color(0xFF8E8E8E),
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        // AT-PC2 / E9 preview pane when a CloudFile is open.
                        if (openFile != null) {
                            item(key = "cloud-preview") {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 120.dp, max = 200.dp)
                                        .background(igSurface)
                                        .padding(12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val bytes = state.cloudPreviewBytes
                                    val err = state.cloudPreviewError
                                    when {
                                        bytes != null -> {
                                            val bmp = remember(bytes) {
                                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                            }
                                            if (bmp != null) {
                                                Image(
                                                    bitmap = bmp.asImageBitmap(),
                                                    contentDescription = openFile.name,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Fit
                                                )
                                            } else {
                                                Text(openFile.name, color = igAccent)
                                            }
                                        }
                                        err != null -> Text(err, color = Color(0xFF8E8E8E), fontSize = 13.sp)
                                        else -> CircularProgressIndicator(Modifier.size(28.dp), color = igAccent)
                                    }
                                }
                                Divider(color = igBorder, thickness = 0.5.dp)
                            }
                        }
                        stickyHeader(key = "cloud-name-header") {
                            CloudContentsNameHeader()
                        }
                        items(lookItems, key = { it.id }) { item ->
                            val mapped = mappedIds.contains(item.id)
                            val showMenu = itemMenuId == item.id && !item.isVirtualEntry
                            val canLeaveRow =
                                ru.protolink.communicator.util.CloudSharedScope.canLeaveSharedListRow(
                                    isSharedListing,
                                    item.isShareRoot,
                                    item.isVirtualEntry
                                )
                            val canDeleteRow =
                                ru.protolink.communicator.util.CloudFolderDelete.canDeleteItem(
                                    item.isVirtualEntry,
                                    item.id,
                                    crumbIds,
                                    state.shareRootCanWrite
                                )
                            val typeText = item.typeLabel
                                ?: if (item.isFolder) "Folder" else (item.subtitle ?: "File")
                            Box {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = { vm.openCloudFolder(item) },
                                            onLongClick = {
                                                if (!item.isVirtualEntry) itemMenuId = item.id
                                            }
                                        )
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                                        Icon(
                                            when {
                                                item.isFolder -> Icons.Default.Folder
                                                ru.protolink.communicator.util.CloudFileTypeCue.looksLikeImage(
                                                    item.mimeType,
                                                    item.name
                                                ) -> Icons.Default.Image
                                                else -> Icons.Default.InsertDriveFile
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = if (item.isFolder) Color(0xFF0095F6) else Color(0xFF8E8E8E)
                                        )
                                        if (mapped) {
                                            Box(
                                                Modifier
                                                    .align(Alignment.TopEnd)
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFF0095F6))
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        item.name,
                                        Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontSize = 13.sp,
                                        color = igAccent
                                    )
                                    Text(
                                        typeText,
                                        Modifier.width(52.dp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontSize = 11.sp,
                                        color = Color(0xFF8E8E8E),
                                        textAlign = TextAlign.End
                                    )
                                    Text(
                                        item.sizeDisplay,
                                        Modifier.width(44.dp),
                                        maxLines = 1,
                                        fontSize = 11.sp,
                                        color = Color(0xFF8E8E8E),
                                        textAlign = TextAlign.End
                                    )
                                    Text(
                                        item.dateDisplay,
                                        Modifier.width(56.dp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontSize = 11.sp,
                                        color = Color(0xFF8E8E8E),
                                        textAlign = TextAlign.End
                                    )
                                    // UAM1 bang for LocalOnly-under-map only (AT-UAM1-5 gate).
                                    val presenceGlyph = item.presenceGlyph
                                    val showCms1 = ru.protolink.communicator.sync.model.CloudItemSyncStatus
                                        .showsUnsyncedAffordance(item.syncPhase)
                                    val needsSyncAttention = item.needsSyncAttention
                                    val badge = when {
                                        needsSyncAttention ->
                                            ru.protolink.communicator.util.CloudInteractiveListing
                                                .SYNC_ATTENTION_GLYPH
                                        item.presence ==
                                            ru.protolink.communicator.util.CloudInteractiveListing
                                                .CloudPresenceKind.CloudOnly -> presenceGlyph
                                        item.presence ==
                                            ru.protolink.communicator.util.CloudInteractiveListing
                                                .CloudPresenceKind.Both && showCms1 ->
                                            ru.protolink.communicator.sync.model.CloudItemSyncStatus
                                                .badgeGlyph(item.syncPhase)
                                        item.presence ==
                                            ru.protolink.communicator.util.CloudInteractiveListing
                                                .CloudPresenceKind.Both -> presenceGlyph
                                        showCms1 ->
                                            ru.protolink.communicator.sync.model.CloudItemSyncStatus
                                                .badgeGlyph(item.syncPhase)
                                        else -> ""
                                    }
                                    if (badge.isNotEmpty()) {
                                        Text(
                                            badge,
                                            Modifier
                                                .width(18.dp)
                                                .then(
                                                    if (needsSyncAttention) {
                                                        Modifier.semantics {
                                                            contentDescription =
                                                                ru.protolink.communicator.util
                                                                    .CloudInteractiveListing
                                                                    .SYNC_ATTENTION_AUTOMATION_NAME
                                                        }
                                                    } else Modifier
                                                ),
                                            fontSize = 11.sp,
                                            color = Color(0xFF8E8E8E),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showMenu,
                                    onDismissRequest = { itemMenuId = null }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Info") },
                                        onClick = {
                                            itemMenuId = null
                                            openCloudInfo(
                                                id = item.id,
                                                name = item.name,
                                                isFolder = item.isFolder,
                                                sizeDisplay = item.sizeDisplay
                                            )
                                        }
                                    )
                                    if (item.isFolder && vm.canRenameCloudItem(item)) {
                                        DropdownMenuItem(
                                            text = { Text("Rename") },
                                            onClick = {
                                                itemMenuId = null
                                                renameTarget = item.id to item.name
                                                renameDraft = item.name
                                            }
                                        )
                                    }
                                    if (item.isFolder && (
                                            mappedIds.contains(item.id) ||
                                                vm.canOpenMappedFolderOnDisk(currentId) ||
                                                item.presence !=
                                                ru.protolink.communicator.util.CloudInteractiveListing
                                                    .CloudPresenceKind.Unknown
                                            )
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Open on disk") },
                                            onClick = {
                                                itemMenuId = null
                                                vm.openCloudItemOnDisk(item)
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(ShareSheetStrings.copyLink(lang)) },
                                        onClick = {
                                            itemMenuId = null
                                            vm.copyCanonicalLink(item.id)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(ShareAccountStrings.copyIdLabel(lang)) },
                                        onClick = {
                                            itemMenuId = null
                                            vm.copyEntityId(item.id)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (isSharedByMeListing) ShareSheetStrings.shareMenu(lang)
                                                else ShareSheetStrings.shareButton(lang)
                                            )
                                        },
                                        onClick = {
                                            itemMenuId = null
                                            vm.openShareSheet(
                                                entityId = item.id,
                                                entityName = item.name,
                                                isFolder = item.isFolder,
                                                childCount = 0
                                            )
                                        }
                                    )
                                    if (canLeaveRow) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    ru.protolink.communicator.util.ShareSheetCloudStrings.leave(lang)
                                                )
                                            },
                                            onClick = {
                                                itemMenuId = null
                                                leaveConfirmEntityId = item.id
                                            }
                                        )
                                    }
                                    if (canDeleteRow) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    ru.protolink.communicator.util.CloudFolderDelete.deleteMenu(lang),
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                            },
                                            onClick = {
                                                itemMenuId = null
                                                vm.requestDeleteCloudItem(item)
                                            }
                                        )
                                    }
                                }
                            }
                            Divider(color = igBorder, thickness = 0.5.dp)
                        }
                    }
                }
            }
        }
        @Composable
        fun QuickStoreNotesHost(paneModifier: Modifier) {
            if (!showQsNotesPane || state.selectedNotePath == null) return
            NotesEditorPane(
                title = state.selectedNotePath.orEmpty(),
                content = state.notesContent,
                documentId = state.selectedNoteDocumentId,
                siblingFiles = state.notesSiblingFiles,
                showBack = false,
                onBack = { web, sc -> flushNoteAndLeave(web, sc, vm) },
                onScheduleSave = { html -> vm.scheduleSaveSelectedNote(html) },
                onNewNote = { vm.requestCreateNoteFromEditor() },
                onDeleteNote = { vm.requestDeleteCurrentNote() },
                onOpenSibling = { vm.openNotesSiblingFile(it) },
                onRefreshSiblings = { vm.refreshNotesSiblingFiles() },
                webViewRef = { bindNotesWebView(it) },
                getWebView = { notesWebViewRef },
                scope = notesScope,
                modifier = paneModifier
            )
        }

        @Composable
        fun QuickStoreDetailColumn(columnModifier: Modifier) {
            Column(columnModifier) {
                if (showQsNotesPane && state.selectedNotePath != null) {
                    QuickStoreNotesHost(
                        Modifier
                            .fillMaxWidth()
                            .weight(if (showContentsPanel) 0.48f else 1f)
                    )
                    if (showContentsPanel) {
                        Divider(color = igBorder, thickness = 0.5.dp)
                    }
                }
                if (showContentsPanel) {
                    CloudContentsPane(
                        Modifier
                            .fillMaxWidth()
                            .weight(if (showQsNotesPane && state.selectedNotePath != null) 0.52f else 1f)
                    )
                }
            }
        }

        when {
            showTreePanel && (showContentsPanel || showQsNotesPane) -> {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    CloudFolderTreePane(Modifier.width(168.dp).fillMaxHeight())
                    Divider(
                        color = igBorder,
                        thickness = 0.5.dp,
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(0.5.dp)
                    )
                    QuickStoreDetailColumn(Modifier.weight(1f).fillMaxHeight())
                }
            }
            showTreePanel -> {
                CloudFolderTreePane(Modifier.weight(1f).fillMaxWidth())
            }
            showContentsPanel || showQsNotesPane -> {
                QuickStoreDetailColumn(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }

    infoSnapshot?.let { snap ->
        val factRows = ru.protolink.communicator.util.CloudItemInfoFacts.rows(snap)
        AlertDialog(
            onDismissRequest = { infoSnapshot = null },
            title = { Text(snap.title) },
            text = {
                if (factRows.isEmpty()) {
                    Text("No details available.")
                } else {
                    Column {
                        factRows.forEach { row ->
                            Text(
                                row.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF8E8E8E)
                            )
                            Text(
                                row.value,
                                style = MaterialTheme.typography.bodyMedium,
                                color = igAccent
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { infoSnapshot = null }) { Text("Close") }
            }
        )
    }
    if (state.notesReloadPrompt) {
        AlertDialog(
            onDismissRequest = { vm.dismissNotesReloadPrompt() },
            title = { Text("Note changed on disk") },
            text = {
                Text("This note was updated while you have unsaved edits. Reload from disk or keep your edits?")
            },
            confirmButton = {
                TextButton(onClick = { vm.confirmNotesReloadFromDisk() }) { Text("Reload") }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissNotesReloadPrompt() }) { Text("Keep edits") }
            }
        )
    }
    state.pendingCreateNote?.let { pending ->
        NewNoteDialog(vm = vm, pending = pending)
    }
    state.pendingDeleteNote?.let { pending ->
        val body = if (pending.hasChildren) {
            "Delete “${pending.name}” and all notes inside? This cannot be undone."
        } else {
            "Delete “${pending.name}”? This cannot be undone."
        }
        AlertDialog(
            onDismissRequest = { vm.dismissDeleteNote() },
            title = { Text("Delete note") },
            text = { Text(body) },
            confirmButton = {
                TextButton(
                    onClick = { vm.confirmDeleteNote() },
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissDeleteNote() }) { Text("Cancel") }
            }
        )
    }

    ProtoLinkShareSheetHost(vm = vm, state = state, lang = lang)

    state.pendingDeleteCloud?.let { pending ->
        if (pending.shared) {
            AlertDialog(
                onDismissRequest = { vm.dismissDeleteCloud() },
                title = {
                    Text(ru.protolink.communicator.util.CloudFolderDelete.confirmTitle(lang))
                },
                text = {
                    Text(
                        ru.protolink.communicator.util.CloudFolderDelete.sharedConfirmBody(
                            lang,
                            pending.name,
                            pending.isFolder
                        )
                    )
                },
                confirmButton = {
                    androidx.compose.foundation.layout.Column {
                        if (pending.canWriteForAll) {
                            TextButton(
                                onClick = {
                                    vm.confirmDeleteCloud(
                                        ru.protolink.communicator.util.CloudFolderDelete.SharedDeleteChoice.ForAll
                                    )
                                },
                                colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                )
                            ) {
                                Text(ru.protolink.communicator.util.CloudFolderDelete.forAllUsers(lang))
                            }
                        }
                        TextButton(
                            onClick = {
                                vm.confirmDeleteCloud(
                                    ru.protolink.communicator.util.CloudFolderDelete.SharedDeleteChoice.ForMeOnly
                                )
                            }
                        ) {
                            Text(ru.protolink.communicator.util.CloudFolderDelete.forMeOnly(lang))
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { vm.dismissDeleteCloud() }) {
                        Text(ShareSheetStrings.cancel(lang))
                    }
                }
            )
        } else {
            AlertDialog(
                onDismissRequest = { vm.dismissDeleteCloud() },
                title = {
                    Text(ru.protolink.communicator.util.CloudFolderDelete.confirmTitle(lang))
                },
                text = {
                    Text(
                        ru.protolink.communicator.util.CloudFolderDelete.confirmBody(
                            lang,
                            pending.name,
                            pending.isFolder
                        )
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = { vm.confirmDeleteCloud() },
                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text(ru.protolink.communicator.util.CloudFolderDelete.deleteMenu(lang))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { vm.dismissDeleteCloud() }) {
                        Text(ShareSheetStrings.cancel(lang))
                    }
                }
            )
        }
    }

    leaveConfirmEntityId?.let { leaveId ->
        AlertDialog(
            onDismissRequest = { leaveConfirmEntityId = null },
            title = {
                Text(ru.protolink.communicator.util.ShareSheetCloudStrings.leave(lang))
            },
            text = {
                Text(ru.protolink.communicator.util.ShareSheetCloudStrings.leaveConfirm(lang))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        leaveConfirmEntityId = null
                        vm.leaveShared(leaveId)
                    }
                ) {
                    Text(ru.protolink.communicator.util.ShareSheetCloudStrings.leave(lang))
                }
            },
            dismissButton = {
                TextButton(onClick = { leaveConfirmEntityId = null }) {
                    Text(ShareSheetStrings.cancel(lang))
                }
            }
        )
    }

    if (showCreateFolder) {
        AlertDialog(
            onDismissRequest = { showCreateFolder = false },
            icon = { Icon(Icons.Default.CreateNewFolder, null) },
            title = { Text("New folder") },
            text = {
                OutlinedTextField(
                    value = newFolder,
                    onValueChange = { newFolder = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newFolder.isNotBlank()) {
                            vm.createCloudFolder(newFolder.trim())
                            newFolder = ""
                            showCreateFolder = false
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolder = false }) { Text("Cancel") }
            }
        )
    }

    renameTarget?.let { (renameId, renameCurrent) ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (renameDraft.isNotBlank()) {
                            vm.renameCloudFolder(renameId, renameCurrent, renameDraft)
                            renameTarget = null
                        }
                    }
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    val wizardUri = wizardLocalUri
    val wizardLabel = remember(wizardUri, context) {
        val u = wizardUri ?: return@remember ""
        runCatching {
            DocumentFile.fromTreeUri(context, Uri.parse(u))?.name
        }.getOrNull()
            ?: MapLocalFolderStrings.suggestedFolderNameFromUri(u)
    }
    if (state.mapWizardOpen && !wizardUri.isNullOrBlank()) {
        MapLocalFolderWizardDialog(
            lang = lang,
            localUri = wizardUri,
            localLabel = wizardLabel,
            candidates = state.mapWizardCandidates,
            suggestedName = MapLocalFolderStrings.suggestedFolderNameFromUri(wizardUri),
            busy = state.mapWizardBusy,
            onChangeLocal = {
                wizardLocalUri = null
                pickTreeForWizard.launch(null)
            },
            onDismiss = { vm.dismissMapLocalFolderWizard() },
            onConfirm = { vm.completeAddLocalFolderWizard(it) }
        )
    }
    } // BoxWithConstraints (E9h shell width)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessengerScreen(
    vm: MainViewModel,
    state: UiState,
    compactWidth: Boolean = true,
    showCreateGroup: Boolean = false,
    onShowCreateGroupChange: (Boolean) -> Unit = {}
) {
    var draft by remember { mutableStateOf("") }
    LaunchedEffect(state.composerClearNonce) {
        if (state.composerClearNonce > 0) draft = ""
    }
    LaunchedEffect(state.composerDraftRestore) {
        val restore = state.composerDraftRestore ?: return@LaunchedEffect
        draft = restore
        vm.consumeDraftRestore()
    }
    var stickyDate by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    var stickChatToBottom by remember(state.selectedContact?.userId) { mutableStateOf(true) }
    if (!state.authenticated) {
        Text("Please log in in Settings.", modifier = Modifier.padding(16.dp))
        return
    }

    val inChat = state.selectedContact != null
    if (compactWidth && inChat) {
        BackHandler { vm.clearSelectedContact() }
    }

    val chatRows = remember(state.messages) {
        buildChatRows(state.messages)
    }

    LaunchedEffect(listState, chatRows) {
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: 0
        }.collect { first ->
            var label = ""
            for (i in first downTo 0) {
                val row = chatRows.getOrNull(i) ?: break
                if (row is ChatRow.DateHeader) {
                    label = row.label
                    break
                }
                if (row is ChatRow.Bubble) {
                    label = row.message.dayLabel
                    break
                }
            }
            stickyDate = label
        }
    }

    // Track LazyColumn firstVisible so LoadOlder requires real upward scroll (Win parity).
    var prevOlderGateFirst by remember(state.selectedContact?.userId) { mutableIntStateOf(-1) }
    var prevOlderGateOffset by remember(state.selectedContact?.userId) { mutableIntStateOf(0) }
    LaunchedEffect(listState, state.hasMoreOlderHistory, state.isLoadingOlderHistory) {
        snapshotFlow {
            val info = listState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()?.index ?: 0
            val offset = listState.firstVisibleItemScrollOffset
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            val lastIndex = (info.totalItemsCount - 1).coerceAtLeast(0)
            Triple(first to offset, last, lastIndex)
        }.collect { (firstOffset, last, lastIndex) ->
            val first = firstOffset.first
            val offset = firstOffset.second
            val deltaTowardTop = when {
                prevOlderGateFirst < 0 -> 0 // first sample / open layout — no user scroll
                first < prevOlderGateFirst -> prevOlderGateFirst - first
                first == prevOlderGateFirst && offset < prevOlderGateOffset ->
                    prevOlderGateOffset - offset
                else -> 0
            }
            prevOlderGateFirst = first
            prevOlderGateOffset = offset
            // Stick settle may briefly show mid-list — keep stick only without upward delta
            // (Win ExtentHeightChange). User scroll-up clears stick so LoadOlder can fire.
            val stickingThroughLayout = MessengerMessageHistoryPage.isStickingThroughLayout(
                stickToBottom = stickChatToBottom,
                lastVisibleIndex = last,
                lastIndex = lastIndex,
                scrollDeltaTowardTop = deltaTowardTop,
            )
            if (!stickingThroughLayout) {
                stickChatToBottom = lastIndex <= 0 || last >= lastIndex - 1
            }
            if (MessengerMessageHistoryPage.shouldRequestOlderOnScroll(
                    stickToBottom = stickChatToBottom,
                    loadingOlder = state.isLoadingOlderHistory,
                    canLoadOlder = state.hasMoreOlderHistory,
                    firstVisibleIndex = first,
                    scrollDeltaTowardTop = deltaTowardTop,
                )
            ) {
                vm.loadOlderHistory()
            }
        }
    }

    // Contact open / new tail messages: stick to bottom. Older-page prepend must not jump.
    LaunchedEffect(state.selectedContact?.userId) {
        if (chatRows.isNotEmpty()) {
            listState.scrollToItem(chatRows.lastIndex)
            stickChatToBottom = true
        }
    }
    LaunchedEffect(chatRows.size) {
        if (chatRows.isNotEmpty() && stickChatToBottom && !state.isLoadingOlderHistory) {
            listState.scrollToItem(chatRows.lastIndex)
        }
    }

    // Compact (Telegram): contacts XOR chat. Wide: side-by-side.
    val showContacts = !compactWidth || !inChat
    val showChat = !compactWidth || inChat
    val messengerUiLang = remember { java.util.Locale.getDefault().toLanguageTag() }

    // MCA1: create-group dialog hosted at screen level so TopAppBar icon works even when
    // compact chat hides the contacts list.
    if (showCreateGroup) {
        MessengerCreateGroupDialog(
            peers = state.contacts.filter { !it.isGroup },
            selfUserId = vm.currentUserId(),
            onDismiss = { onShowCreateGroupChange(false) },
            onCreate = { others, title ->
                onShowCreateGroupChange(false)
                vm.createMessengerGroup(others, title)
            }
        )
    }

    if (compactWidth) {
        if (showContacts) {
            MessengerContactsPane(
                contacts = state.contacts,
                isContactsLoading = state.isContactsLoading,
                selectedId = null,
                selfUserId = vm.currentUserId(),
                onSelect = { vm.selectContact(it) },
                onCopyContactId = { vm.copyContactUserId(it.userId) },
                onOpenContactInformation = { vm.openContactInformation(it.userId) },
                onLeaveGroup = { vm.leaveMessengerGroup(it) },
                onHidePeerChat = { vm.hidePeerChat(it) },
                uiLang = messengerUiLang,
                modifier = Modifier.fillMaxSize()
            )
        } else if (showChat) {
            MessengerChatPane(
                vm = vm,
                state = state,
                contact = state.selectedContact,
                chatRows = chatRows,
                listState = listState,
                stickyDate = stickyDate,
                draft = draft,
                onDraftChange = { draft = it },
                onSend = {
                    if (state.editingMessageId != null) {
                        vm.saveEditedMessage(draft)
                    } else if (draft.isNotBlank() || state.pendingAttachments.isNotEmpty()) {
                        vm.sendMessage(draft)
                    }
                },
                onCancelEdit = { vm.cancelEditMessage() },
                api = vm.protoLinkApi,
                publicSiteBaseUrl = state.settings.publicSiteBaseUrl,
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        Row(Modifier.fillMaxSize()) {
            MessengerContactsPane(
                contacts = state.contacts,
                isContactsLoading = state.isContactsLoading,
                selectedId = state.selectedContact?.userId,
                selfUserId = vm.currentUserId(),
                onSelect = { vm.selectContact(it) },
                onCopyContactId = { vm.copyContactUserId(it.userId) },
                onOpenContactInformation = { vm.openContactInformation(it.userId) },
                onLeaveGroup = { vm.leaveMessengerGroup(it) },
                onHidePeerChat = { vm.hidePeerChat(it) },
                uiLang = messengerUiLang,
                modifier = Modifier.weight(0.38f)
            )
            MessengerChatPane(
                vm = vm,
                state = state,
                contact = state.selectedContact,
                chatRows = chatRows,
                listState = listState,
                stickyDate = stickyDate,
                draft = draft,
                onDraftChange = { draft = it },
                onSend = {
                    if (state.editingMessageId != null) {
                        vm.saveEditedMessage(draft)
                    } else if (draft.isNotBlank() || state.pendingAttachments.isNotEmpty()) {
                        vm.sendMessage(draft)
                    }
                },
                onCancelEdit = { vm.cancelEditMessage() },
                api = vm.protoLinkApi,
                publicSiteBaseUrl = state.settings.publicSiteBaseUrl,
                modifier = Modifier.weight(0.62f)
            )
        }
    }
}

private val TgChatBg = Color(0xFFECE5DD)
private val TgHeaderBg = Color(0xFF527998)
private val TgMineBubble = Color(0xFFDCF8C6)
private val TgPeerBubble = Color(0xFFFFFFFF)
private val TgAccent = Color(0xFF2AABEE)
private val TgTickRead = Color(0xFF53BDEB)
private val TgTickSent = Color(0xFF667781)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessengerContactsPane(
    contacts: List<ContactItem>,
    isContactsLoading: Boolean,
    selectedId: String?,
    selfUserId: String?,
    onSelect: (ContactItem) -> Unit,
    onCopyContactId: (ContactItem) -> Unit,
    onOpenContactInformation: (ContactItem) -> Unit,
    onLeaveGroup: (String) -> Unit,
    onHidePeerChat: (String) -> Unit,
    uiLang: String,
    modifier: Modifier = Modifier
) {
    val showEmpty = ru.protolink.communicator.util.MessengerContactsLoad.shouldShowEmpty(
        isContactsLoading,
        contacts.size
    )
    var leaveConfirmId by remember { mutableStateOf<String?>(null) }
    // MCA1: no Chats/Refresh/New-group header — New group is shell TopAppBar icon near Settings.
    Box(modifier.background(MaterialTheme.colorScheme.surface)) {
        when {
            showEmpty -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        ru.protolink.communicator.util.MessengerContactsLoad.EmptyHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
            else -> {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(contacts, key = { it.userId }) { c ->
                        var menuOpen by remember(c.userId) { mutableStateOf(false) }
                        val selected = selectedId != null && selectedId.equals(c.userId, true)
                        val canHide = ru.protolink.communicator.util.MessengerPeerHideForMe.canHidePeer(
                            isGroup = c.isGroup,
                            selfUserId = selfUserId,
                            partnerUserId = c.userId
                        )
                        Box {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (selected) Color(0x142AABEE) else Color.Transparent)
                                    .combinedClickable(
                                        onClick = { onSelect(c) },
                                        onLongClick = { menuOpen = true }
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ContactAvatar(c.displayName)
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    c.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f)
                                )
                                if (c.hasUnread) {
                                    Box(
                                        modifier = Modifier
                                            .background(TgAccent, RoundedCornerShape(percent = 50))
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            c.unreadLabel,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                val idResolved = ShareAccountStrings.formatUserIdForClipboard(c.userId) != null
                                DropdownMenuItem(
                                    text = { Text(ShareAccountStrings.contactInformationLabel(uiLang)) },
                                    onClick = {
                                        menuOpen = false
                                        onOpenContactInformation(c)
                                    },
                                    enabled = idResolved
                                )
                                DropdownMenuItem(
                                    text = { Text(ShareAccountStrings.copyContactIdLabel(uiLang)) },
                                    onClick = {
                                        menuOpen = false
                                        onCopyContactId(c)
                                    },
                                    enabled = idResolved
                                )
                                if (c.isGroup) {
                                    DropdownMenuItem(
                                        text = { Text("Leave group") },
                                        onClick = {
                                            menuOpen = false
                                            leaveConfirmId = c.userId
                                        }
                                    )
                                } else if (canHide) {
                                    DropdownMenuItem(
                                        text = { Text("Hide chat") },
                                        onClick = {
                                            menuOpen = false
                                            onHidePeerChat(c.userId)
                                        }
                                    )
                                }
                            }
                        }
                        Divider(modifier = Modifier.padding(start = 68.dp), color = Color(0x14000000))
                    }
                }
            }
        }
        // STP1: Messenger status text lives in shell bottomBar tabs panel (not list bottom).
    }
    leaveConfirmId?.let { leaveId ->
        AlertDialog(
            onDismissRequest = { leaveConfirmId = null },
            title = { Text("Leave group") },
            text = {
                Text("Leave this group via Prefer Api? You will drop the Chats row; remainers keep the thread.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        leaveConfirmId = null
                        onLeaveGroup(leaveId)
                    }
                ) { Text("Leave") }
            },
            dismissButton = {
                TextButton(onClick = { leaveConfirmId = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun MessengerCreateGroupDialog(
    peers: List<ContactItem>,
    selfUserId: String?,
    onDismiss: () -> Unit,
    onCreate: (Collection<String>, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    val selectable = peers.filter {
        !ru.protolink.communicator.util.MessengerConversationScope.isSelfChat(selfUserId, it.userId)
    }
    val canCreate = ru.protolink.communicator.util.MessengerGroupCreatePreferApi.canSubmit(selected, title)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New group") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Pick ≥2 contacts",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                selectable.forEach { peer ->
                    val checked = selected.any { it.equals(peer.userId, true) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                selected = if (checked) {
                                    selected.filterNot { it.equals(peer.userId, true) }.toSet()
                                } else {
                                    selected + peer.userId
                                }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.material3.Checkbox(
                            checked = checked,
                            onCheckedChange = { on ->
                                selected = if (on) selected + peer.userId
                                else selected.filterNot { it.equals(peer.userId, true) }.toSet()
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(peer.displayName, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(selected, title) },
                enabled = canCreate
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ContactAvatar(name: String, size: androidx.compose.ui.unit.Dp = 48.dp) {
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    val colors = listOf(
        Color(0xFF5B8DEE), Color(0xFF4FAE4E), Color(0xFFE17055),
        Color(0xFF9B59B6), Color(0xFF16A085), Color(0xFFF39C12)
    )
    val bg = colors[(name.hashCode().and(0x7fffffff)) % colors.size]
    Box(
        modifier = Modifier
            .size(size)
            .background(bg, RoundedCornerShape(percent = 50)),
        contentAlignment = Alignment.Center
    ) {
        Text(initial, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun MessengerChatPane(
    vm: MainViewModel,
    state: UiState,
    contact: ContactItem?,
    chatRows: List<ChatRow>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    stickyDate: String,
    draft: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onCancelEdit: () -> Unit,
    api: ru.protolink.communicator.data.api.ProtoLinkApi,
    publicSiteBaseUrl: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var attachMenuExpanded by remember { mutableStateOf(false) }
    var showCloudPicker by remember { mutableStateOf(false) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var deleteConfirmId by remember { mutableStateOf<String?>(null) }
    val uiLang = remember { java.util.Locale.getDefault().toLanguageTag() }
    val isEditing = state.editingMessageId != null

    fun ingestUri(
        uri: android.net.Uri,
        fallbackName: String,
        mimeFallback: String = "image/jpeg"
    ) {
        val cr = context.contentResolver
        var name = fallbackName
        var size = -1L
        cr.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        if (size < 0) {
            size = cr.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
        }
        val mime = cr.getType(uri) ?: vm.guessMime(name, mimeFallback)
        vm.tryAddPendingAttachment(
            localUri = uri.toString(),
            fileName = name,
            mimeType = mime,
            byteLength = size.coerceAtLeast(0L)
        )
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) ingestUri(uri, "image.jpg")
    }

    val documentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) ingestUri(uri, "file", mimeFallback = "application/octet-stream")
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        val file = pendingCameraFile
        pendingCameraFile = null
        if (!ok || file == null || !file.exists() || file.length() <= 0L) return@rememberLauncherForActivityResult
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        vm.tryAddPendingAttachment(
            localUri = uri.toString(),
            fileName = file.name,
            mimeType = "image/jpeg",
            byteLength = file.length(),
            localFilePath = file.absolutePath
        )
    }

    fun launchCamera() {
        val file = vm.newCameraCaptureFile()
        pendingCameraFile = file
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCamera()
        } else {
            vm.setCameraPermissionDenied()
        }
    }

    fun onCameraClick() {
        vm.clearAttachStatus()
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) launchCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    Column(modifier.fillMaxSize().background(TgChatBg)) {
        // MBP1: ← Back lives in TopAppBar left of Settings, not chat-header chrome.
        Row(
            Modifier
                .fillMaxWidth()
                .background(TgHeaderBg)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.width(8.dp))
            if (contact != null) {
                ContactAvatar(contact.displayName, size = 40.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    contact.displayName,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                var headerMenuOpen by remember(contact.userId) { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { headerMenuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More", tint = Color.White)
                    }
                    DropdownMenu(
                        expanded = headerMenuOpen,
                        onDismissRequest = { headerMenuOpen = false }
                    ) {
                        val idResolved =
                            ShareAccountStrings.formatUserIdForClipboard(contact.userId) != null
                        DropdownMenuItem(
                            text = { Text(ShareAccountStrings.contactInformationLabel(uiLang)) },
                            onClick = {
                                headerMenuOpen = false
                                vm.openContactInformation(contact.userId)
                            },
                            enabled = idResolved
                        )
                        DropdownMenuItem(
                            text = { Text(ShareAccountStrings.copyContactIdLabel(uiLang)) },
                            onClick = {
                                headerMenuOpen = false
                                vm.copyContactUserId(contact.userId)
                            },
                            enabled = idResolved
                        )
                    }
                }
            } else {
                Text(
                    "Select a chat",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(start = 8.dp)
                )
            }
        }

        if (contact == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Select a contact to start messaging", color = Color(0xFF667781))
            }
        } else {
            val showChatEmpty = ru.protolink.communicator.util.MessengerChatLoad.shouldShowEmpty(
                state.isChatLoading,
                state.messages.size
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    showChatEmpty && !state.chatLoadError.isNullOrBlank() -> {
                        val err = state.chatLoadError.orEmpty()
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                err,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFF667781),
                                modifier = Modifier.padding(24.dp)
                            )
                        }
                    }
                    showChatEmpty -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                ru.protolink.communicator.util.MessengerChatLoad.EmptyHint,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFF667781),
                                modifier = Modifier.padding(24.dp)
                            )
                        }
                    }
                    state.messages.isNotEmpty() -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 8.dp, horizontal = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(
                                count = chatRows.size,
                                key = { index ->
                                    when (val row = chatRows[index]) {
                                        is ChatRow.DateHeader -> "day:${row.label}"
                                        is ChatRow.Bubble -> "msg:${row.message.id}"
                                    }
                                }
                            ) { index ->
                                when (val row = chatRows[index]) {
                                    is ChatRow.DateHeader -> DateChip(row.label)
                                    is ChatRow.Bubble -> MessageBubble(
                                        m = row.message,
                                        api = api,
                                        publicSiteBaseUrl = publicSiteBaseUrl,
                                        lang = uiLang,
                                        canEdit = vm.canEditMessage(row.message),
                                        canDelete = vm.canDeleteMessage(row.message),
                                        canShowReaders = vm.canShowMessageReaders(row.message),
                                        onEdit = { vm.beginEditMessage(row.message.id) },
                                        onDelete = { deleteConfirmId = row.message.id },
                                        onWhoRead = { vm.openMessageReaders(row.message.id) },
                                        onCopyId = { vm.copyEntityId(row.message.id) },
                                        onRetry = { vm.retryFailedSend(row.message.id) },
                                        onCancelFailed = { vm.cancelFailedSend(row.message.id) }
                                    )
                                }
                            }
                        }
                        if (stickyDate.isNotBlank() && listState.isScrollInProgress) {
                            DateChip(
                                stickyDate,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 4.dp)
                            )
                        }
                    }
                    else -> {
                        // Cold open while Loading — empty chrome, not a full-pane Loading billboard.
                        Box(Modifier.fillMaxSize())
                    }
                }
            }

            // MLS3: composer (textbox+Send) above reserved chat load/sync strip
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Color.White)
            ) {
                if (isEditing) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            ShareAccountStrings.editingBannerText(uiLang),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF667781),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onCancelEdit) {
                            Text(ShareAccountStrings.cancelEditLabel(uiLang))
                        }
                    }
                }
                if (!isEditing && state.pendingAttachments.isNotEmpty()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.pendingAttachments.forEachIndexed { index, draftItem ->
                            Row(
                                Modifier
                                    .background(Color(0xFFF0F2F5), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    when {
                                        draftItem.isCloudPick -> Icons.Default.Cloud
                                        MessengerAttachmentRender.looksLikeImageMime(draftItem.mimeType) ->
                                            Icons.Default.PhotoLibrary
                                        else -> Icons.Default.InsertDriveFile
                                    },
                                    null,
                                    tint = TgAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    Text(
                                        draftItem.fileName,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(120.dp)
                                    )
                                    Text(
                                        if (draftItem.isCloudPick) "Cloud" else formatBytes(draftItem.byteLength),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF667781)
                                    )
                                }
                                IconButton(onClick = { vm.removePendingAttachment(index) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
                state.attachStatusMessage?.let { msg ->
                    Text(
                        msg,
                        color = Color(0xFFB00020),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isEditing) {
                        Box {
                            IconButton(onClick = { attachMenuExpanded = true }) {
                                Icon(Icons.Default.AttachFile, contentDescription = "Attach", tint = TgAccent)
                            }
                            DropdownMenu(
                                expanded = attachMenuExpanded,
                                onDismissRequest = { attachMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(MessengerAttachMenuStrings.camera(uiLang)) },
                                    onClick = {
                                        attachMenuExpanded = false
                                        onCameraClick()
                                    },
                                    leadingIcon = { Icon(Icons.Default.CameraAlt, null) }
                                )
                                DropdownMenuItem(
                                    text = { Text(MessengerAttachMenuStrings.gallery(uiLang)) },
                                    onClick = {
                                        attachMenuExpanded = false
                                        vm.clearAttachStatus()
                                        galleryLauncher.launch("image/*")
                                    },
                                    leadingIcon = { Icon(Icons.Default.PhotoLibrary, null) }
                                )
                                DropdownMenuItem(
                                    text = { Text(MessengerAttachMenuStrings.file(uiLang)) },
                                    onClick = {
                                        attachMenuExpanded = false
                                        vm.clearAttachStatus()
                                        documentLauncher.launch(arrayOf("*/*"))
                                    },
                                    leadingIcon = { Icon(Icons.Default.InsertDriveFile, null) }
                                )
                                DropdownMenuItem(
                                    text = { Text(MessengerAttachMenuStrings.chooseFromCloud(uiLang)) },
                                    onClick = {
                                        attachMenuExpanded = false
                                        vm.clearAttachStatus()
                                        showCloudPicker = true
                                    },
                                    leadingIcon = { Icon(Icons.Default.Cloud, null) }
                                )
                            }
                        }
                    }
                    val editingTarget = state.messages.firstOrNull {
                        it.id.equals(state.editingMessageId, true)
                    }
                    val canSaveEdit = isEditing && MessengerEditDeletePreferApi.canSaveEditedBody(
                        draft,
                        editingTarget?.attachmentIds?.size ?: 0
                    )
                    OutlinedTextField(
                        value = draft,
                        onValueChange = onDraftChange,
                        modifier = Modifier
                            .weight(1f)
                            .onKeyEvent { ev ->
                                // Hardware / physical keyboard only. Soft IME: keep Send button;
                                // do not force ImeAction.Send on multiline (fights newline).
                                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                                val isEnter =
                                    ev.key == Key.Enter || ev.key == Key.NumPadEnter
                                if (!MessengerComposerKeys.shouldSendOnEnter(
                                        isEnterKey = isEnter,
                                        shiftDown = ev.isShiftPressed
                                    )
                                ) {
                                    return@onKeyEvent false
                                }
                                // Consume even when empty-guard blocks — same as Win Handled.
                                if (isEditing) {
                                    if (canSaveEdit) onSend()
                                } else if (draft.isNotBlank() || state.pendingAttachments.isNotEmpty()) {
                                    onSend()
                                }
                                true
                            },
                        placeholder = {
                            Text(
                                when {
                                    isEditing -> ShareAccountStrings.editMessageLabel(uiLang)
                                    state.pendingAttachments.isNotEmpty() -> "Add a caption…"
                                    else -> "Message"
                                }
                            )
                        },
                        maxLines = 4,
                        shape = RoundedCornerShape(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onSend,
                        enabled = if (isEditing) canSaveEdit
                        else draft.isNotBlank() || state.pendingAttachments.isNotEmpty(),
                        shape = RoundedCornerShape(50),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = TgAccent)
                    ) {
                        Text(
                            if (isEditing) ShareAccountStrings.saveEditLabel(uiLang) else "Send"
                        )
                    }
                }
            }
            // STP1: Messenger status text lives in shell bottomBar tabs panel (not under composer).
        }
    }

    deleteConfirmId?.let { deleteId ->
        AlertDialog(
            onDismissRequest = { deleteConfirmId = null },
            title = { Text(ShareAccountStrings.deleteMessageLabel(uiLang)) },
            text = { Text(ShareAccountStrings.deleteMessageConfirm(uiLang)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteConfirmId = null
                    vm.deleteMessage(deleteId)
                }) {
                    Text(ShareAccountStrings.deleteMessageLabel(uiLang))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmId = null }) {
                    Text(ShareAccountStrings.cancelEditLabel(uiLang))
                }
            }
        )
    }

    state.messageReadersDetail?.let { detail ->
        val body = if (detail.readerNames.isEmpty()) {
            ShareAccountStrings.noOneHasReadYet(uiLang)
        } else {
            detail.readerNames.joinToString("\n")
        }
        AlertDialog(
            onDismissRequest = { vm.dismissMessageReaders() },
            title = { Text(ShareAccountStrings.whoReadTitle(uiLang)) },
            text = { Text(body) },
            confirmButton = {
                TextButton(onClick = { vm.dismissMessageReaders() }) {
                    Text("OK")
                }
            }
        )
    }

    val meForPicker = vm.currentUserId()
    if (showCloudPicker && contact != null && !meForPicker.isNullOrBlank() && !isEditing) {
        ru.protolink.communicator.ui.messenger.CloudPickerDialog(
            api = api,
            myUserId = meForPicker,
            recipientUserId = contact.userId,
            lang = uiLang,
            onDismiss = { showCloudPicker = false },
            onPick = { sel ->
                showCloudPicker = false
                vm.tryAddCloudPick(sel.entityId, sel.name, sel.mimeType)
            }
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.0f KB", kb)
    val mb = kb / 1024.0
    return if (mb >= 10) String.format("%.1f MB", mb) else String.format("%.2f MB", mb)
}
private sealed class ChatRow {
    abstract val dayLabel: String?
    data class DateHeader(val label: String) : ChatRow() {
        override val dayLabel: String get() = label
    }
    data class Bubble(val message: MessageItem) : ChatRow() {
        override val dayLabel: String get() = message.dayLabel
    }
}

private fun buildChatRows(messages: List<MessageItem>): List<ChatRow> {
    val out = mutableListOf<ChatRow>()
    var lastDay: String? = null
    for (m in messages) {
        val day = m.dayLabel
        if (day.isNotBlank() && day != lastDay) {
            out.add(ChatRow.DateHeader(day))
            lastDay = day
        }
        out.add(ChatRow.Bubble(m))
    }
    return out
}

@Composable
private fun DateChip(label: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = Color(0xFF54656F),
            modifier = Modifier
                .background(Color(0x99FFFFFF), RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    m: MessageItem,
    api: ru.protolink.communicator.data.api.ProtoLinkApi,
    publicSiteBaseUrl: String,
    lang: String,
    canEdit: Boolean = false,
    canDelete: Boolean = false,
    canShowReaders: Boolean = false,
    onEdit: () -> Unit = {},
    onDelete: () -> Unit = {},
    onWhoRead: () -> Unit = {},
    onCopyId: () -> Unit,
    onRetry: () -> Unit = {},
    onCancelFailed: () -> Unit = {}
) {
    val context = LocalContext.current
    val bubbleColor = if (m.mine) TgMineBubble else TgPeerBubble
    val failed = m.deliveryStatus == DeliveryStatus.Failed
    val uploading = m.deliveryStatus == DeliveryStatus.Uploading
    val sending = m.deliveryStatus == DeliveryStatus.Sending
    val deleted = m.isDeleted
    val align = if (m.mine) Alignment.CenterEnd else Alignment.CenterStart
    val pendingLocal = m.pendingLocalAttachments.orEmpty()
    val hasServerAttachments = !deleted && m.attachmentIds.isNotEmpty()
    // Keep local name visible through Sent when server ids are not yet on the row
    // (reload race); once ids exist, seed MessageAttachmentsColumn instead.
    val hasLocalPreview =
        !deleted && pendingLocal.isNotEmpty() && (uploading || sending || failed || !hasServerAttachments)
    val attachmentSeeds = pendingLocal.mapNotNull { d ->
        val id = d.cloudFileEntityId?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        id.lowercase() to ru.protolink.communicator.util.MessengerAttachmentSeed(
            fileName = d.fileName,
            mimeType = d.mimeType.takeIf { it.isNotBlank() },
            byteLength = d.byteLength.takeIf { it > 0L }
        )
    }.toMap()
    val imageOnly = (hasServerAttachments || hasLocalPreview) && m.text.isBlank()
    val bubblePadding = if (imageOnly) Modifier.padding(2.dp) else Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
    val bubbleAlpha = if (failed) 0.7f else 1f
    var menuOpen by remember(m.id) { mutableStateOf(false) }
    val canCopyText = !deleted && ShareAccountStrings.canCopyMessageText(m.text)
    val canCopyId = ShareAccountStrings.canCopyMessageEntityId(m.id)
    Box(Modifier.fillMaxWidth(), contentAlignment = align) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .padding(horizontal = 4.dp)
                .padding(
                    start = if (m.mine) 40.dp else 0.dp,
                    end = if (m.mine) 0.dp else 40.dp
                )
        ) {
            Column(
                modifier = Modifier
                    .align(if (m.mine) Alignment.End else Alignment.Start)
            ) {
                if (m.showSenderName) {
                    Text(
                        m.senderDisplayName.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF667781),
                        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                    )
                }
                Box {
                    Column(
                        modifier = Modifier
                            .background(bubbleColor.copy(alpha = bubbleAlpha), shape = RoundedCornerShape(12.dp))
                            .combinedClickable(
                                onClick = {},
                                onLongClick = { menuOpen = true }
                            )
                            .then(bubblePadding)
                    ) {
                        if (deleted) {
                            Text(
                                ShareAccountStrings.messageDeletedTombstone(lang),
                                color = Color(0xFF667781),
                                style = MaterialTheme.typography.bodyMedium,
                                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                            )
                        } else {
                            if (hasServerAttachments) {
                                Box {
                                    ru.protolink.communicator.ui.messenger.MessageAttachmentsColumn(
                                        attachmentIds = m.attachmentIds,
                                        api = api,
                                        multiImageMaxHeight = m.attachmentIds.size > 1,
                                        seedsByEntityId = attachmentSeeds
                                    )
                                    if (uploading) {
                                        UploadProgressOverlay(m.uploadProgress)
                                    }
                                }
                            } else if (hasLocalPreview) {
                                Box {
                                    Column {
                                        pendingLocal.forEach { d ->
                                            Text(
                                                d.fileName,
                                                color = Color(0xFF111111),
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                    if (uploading) {
                                        UploadProgressOverlay(m.uploadProgress)
                                    }
                                }
                            }
                            if (m.text.isNotBlank()) {
                                Text(m.text, color = Color(0xFF111111))
                            }
                            if (m.text.isNotBlank() && !failed && !uploading) {
                                ru.protolink.communicator.ui.messenger.MessageUnfurlCards(
                                    bodyText = m.text,
                                    publicSiteBaseUrl = publicSiteBaseUrl,
                                    api = api
                                )
                            }
                        }
                        if (failed && !deleted) {
                            Text(
                                m.statusLine ?: "Couldn't send",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF667781),
                                modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                            )
                            Row(
                                Modifier.fillMaxWidth().padding(top = 2.dp),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = onRetry) {
                                    Text("Retry", color = TgAccent)
                                }
                                TextButton(onClick = onCancelFailed) {
                                    Text("Cancel", color = Color(0xFF667781))
                                }
                            }
                        } else if (m.timeLabel.isNotBlank() || m.showTicks || (m.isEdited && !deleted) || (sending && !deleted)) {
                            Row(
                                modifier = Modifier.align(Alignment.End).padding(top = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (m.isEdited && !deleted) {
                                    Text(
                                        ShareAccountStrings.editedMarkerLabel(lang),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF667781)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                if (sending && !uploading && !deleted) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp).padding(end = 4.dp),
                                        strokeWidth = 1.5.dp,
                                        color = TgAccent
                                    )
                                }
                                if (m.timeLabel.isNotBlank()) {
                                    Text(
                                        m.timeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF667781)
                                    )
                                }
                                if (m.showTicks && !deleted) {
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        m.ticksText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (m.ticksRead) TgTickRead else TgTickSent
                                    )
                                }
                            }
                        }
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (canEdit) {
                            DropdownMenuItem(
                                text = { Text(ShareAccountStrings.editMessageLabel(lang)) },
                                onClick = {
                                    menuOpen = false
                                    onEdit()
                                }
                            )
                        }
                        if (canDelete) {
                            DropdownMenuItem(
                                text = { Text(ShareAccountStrings.deleteMessageLabel(lang)) },
                                onClick = {
                                    menuOpen = false
                                    onDelete()
                                }
                            )
                        }
                        if (canShowReaders) {
                            DropdownMenuItem(
                                text = { Text(ShareAccountStrings.whoReadLabel(lang)) },
                                onClick = {
                                    menuOpen = false
                                    onWhoRead()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(ShareAccountStrings.copyTextLabel(lang)) },
                            onClick = {
                                menuOpen = false
                                val body = ShareAccountStrings.tryGetMessageTextForClipboard(m.text)
                                    ?: return@DropdownMenuItem
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("ProtoLink", body))
                            },
                            enabled = canCopyText
                        )
                        DropdownMenuItem(
                            text = { Text(ShareAccountStrings.copyIdLabel(lang)) },
                            onClick = {
                                menuOpen = false
                                onCopyId()
                            },
                            enabled = canCopyId
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UploadProgressOverlay(progress: Float?) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .background(Color(0x66000000)),
        contentAlignment = Alignment.Center
    ) {
        if (progress != null && progress > 0f) {
            CircularProgressIndicator(
                progress = progress.coerceIn(0f, 1f),
                color = TgAccent,
                trackColor = Color(0x44FFFFFF),
                modifier = Modifier.size(40.dp)
            )
        } else {
            CircularProgressIndicator(
                color = TgAccent,
                modifier = Modifier.size(40.dp)
            )
        }
    }
}

@Composable
fun NotesScreen(
    vm: MainViewModel,
    state: UiState,
    compactWidth: Boolean = true,
    onWebViewChanged: (WebView?) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val editing = state.selectedNotePath != null
    fun bindWebView(web: WebView?) {
        webViewRef = web
        onWebViewChanged(web)
    }
    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            vm.addNotesRoot(uri.toString())
        }
    }

    val notesRoots = remember(state.settings, state.mappings) {
        val roots = NotesRootSettings.resolveRoots(state.settings)
        val selected = NotesRootSettings.resolveSelected(state.settings, roots)
        val mappingRoots = state.mappings.map { it.localPath }
        roots.map { uri ->
            NotesRootChip(
                uri = uri,
                label = MapLocalFolderStrings.suggestedFolderNameFromUri(uri),
                selected = NotesRootSettings.urisEqual(uri, selected),
                notInCloud = MapLocalFolderUi.showNotesNudge(uri, mappingRoots)
            )
        }
    }
    val selectedNotesRootUri = notesRoots.firstOrNull { it.selected }?.uri
        ?: NotesRootSettings.resolveSelected(state.settings)

    LaunchedEffect(selectedNotesRootUri) {
        if (!selectedNotesRootUri.isNullOrBlank() && state.notesTreeRows.isEmpty()) {
            vm.refreshNotesTree()
        }
    }

    // E5: re-list Folder files when the editor becomes visible (SAF has no reliable watcher).
    LaunchedEffect(editing, state.selectedNoteDocumentId) {
        if (editing && state.selectedNoteDocumentId != null) {
            vm.refreshNotesSiblingFiles()
        }
    }

    if (compactWidth && editing) {
        BackHandler {
            flushNoteAndLeave(webViewRef, scope, vm)
        }
    }

    if (state.notesReloadPrompt) {
        AlertDialog(
            onDismissRequest = { vm.dismissNotesReloadPrompt() },
            title = { Text("Note changed on disk") },
            text = {
                Text("This note was updated while you have unsaved edits. Reload from disk or keep your edits?")
            },
            confirmButton = {
                TextButton(onClick = { vm.confirmNotesReloadFromDisk() }) { Text("Reload") }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissNotesReloadPrompt() }) { Text("Keep edits") }
            }
        )
    }

    state.pendingCreateNote?.let { pending ->
        NewNoteDialog(vm = vm, pending = pending)
    }

    state.pendingDeleteNote?.let { pending ->
        val body = if (pending.hasChildren) {
            "Delete “${pending.name}” and all notes inside? This cannot be undone."
        } else {
            "Delete “${pending.name}”? This cannot be undone."
        }
        AlertDialog(
            onDismissRequest = { vm.dismissDeleteNote() },
            title = { Text("Delete note") },
            text = { Text(body) },
            confirmButton = {
                TextButton(
                    onClick = { vm.confirmDeleteNote() },
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissDeleteNote() }) { Text("Cancel") }
            }
        )
    }

    val showTree = !compactWidth || !editing
    val showEditor = editing

    val notesLang = remember { java.util.Locale.getDefault().toLanguageTag() }
    val showNotesNudge = MapLocalFolderUi.showNotesNudge(
        selectedNotesRootUri,
        state.mappings.map { it.localPath }
    )

    if (compactWidth) {
        if (showTree) {
            NotesTreePane(
                rows = state.notesTreeRows,
                selectedId = state.selectedNoteDocumentId,
                hasRoot = notesRoots.isNotEmpty(),
                roots = notesRoots,
                showCloudNudge = showNotesNudge,
                cloudNudgeText = MapLocalFolderStrings.notesNudgeText(notesLang),
                onCloudNudge = {
                    vm.requestAddLocalFolderWizard(selectedNotesRootUri)
                },
                shareAffordanceEpoch = state.notesShareAffordanceEpoch,
                lang = notesLang,
                canShare = { vm.canOpenShareForNotesRow(it) },
                showsShared = { vm.showsExternalShareForNotesRow(it) },
                onShare = { vm.openShareForNotesRow(it) },
                onPrefetchShare = { vm.prefetchNotesShareAffordance(it) },
                onAddRoot = { pickTree.launch(null) },
                onRemoveRoot = { uri ->
                    captureNotesHtmlThen(webViewRef, scope) { html -> vm.removeNotesRoot(uri, html) }
                },
                onSelectRoot = { uri ->
                    captureNotesHtmlThen(webViewRef, scope) { html -> vm.selectNotesRoot(uri, html) }
                },
                onMapRoot = { uri -> vm.requestAddLocalFolderWizard(uri) },
                onRefresh = { vm.refreshNotesTree() },
                onToggleExpand = { vm.toggleNotesExpand(it) },
                onOpen = { row ->
                    // NBS1 AT-NBS-1: capture editor HTML → flush previous → open next.
                    captureNotesHtmlThen(webViewRef, scope) { html -> vm.selectNotesNode(row, html) }
                },
                onCreateNote = { vm.requestCreateNote() },
                onCreateNoteHere = { vm.requestCreateNoteHere(it) },
                onDeleteNote = { vm.requestDeleteNote(it) },
                modifier = Modifier.fillMaxSize()
            )
        } else if (showEditor) {
            // NBP1: ← lives on shell TopAppBar (CloudNarrowShell XOR), not note-panel chrome.
            NotesEditorPane(
                title = state.selectedNotePath.orEmpty(),
                content = state.notesContent,
                documentId = state.selectedNoteDocumentId,
                siblingFiles = state.notesSiblingFiles,
                showBack = false,
                onBack = { web, sc -> flushNoteAndLeave(web, sc, vm) },
                onScheduleSave = { html -> vm.scheduleSaveSelectedNote(html) },
                onNewNote = { vm.requestCreateNoteFromEditor() },
                onDeleteNote = { vm.requestDeleteCurrentNote() },
                onOpenSibling = { vm.openNotesSiblingFile(it) },
                onRefreshSiblings = { vm.refreshNotesSiblingFiles() },
                webViewRef = { bindWebView(it) },
                getWebView = { webViewRef },
                scope = scope,
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        Row(Modifier.fillMaxSize()) {
            NotesTreePane(
                rows = state.notesTreeRows,
                selectedId = state.selectedNoteDocumentId,
                hasRoot = notesRoots.isNotEmpty(),
                roots = notesRoots,
                showCloudNudge = showNotesNudge,
                cloudNudgeText = MapLocalFolderStrings.notesNudgeText(notesLang),
                onCloudNudge = {
                    vm.requestAddLocalFolderWizard(selectedNotesRootUri)
                },
                shareAffordanceEpoch = state.notesShareAffordanceEpoch,
                lang = notesLang,
                canShare = { vm.canOpenShareForNotesRow(it) },
                showsShared = { vm.showsExternalShareForNotesRow(it) },
                onShare = { vm.openShareForNotesRow(it) },
                onPrefetchShare = { vm.prefetchNotesShareAffordance(it) },
                onAddRoot = { pickTree.launch(null) },
                onRemoveRoot = { uri ->
                    captureNotesHtmlThen(webViewRef, scope) { html -> vm.removeNotesRoot(uri, html) }
                },
                onSelectRoot = { uri ->
                    captureNotesHtmlThen(webViewRef, scope) { html -> vm.selectNotesRoot(uri, html) }
                },
                onMapRoot = { uri -> vm.requestAddLocalFolderWizard(uri) },
                onRefresh = { vm.refreshNotesTree() },
                onToggleExpand = { vm.toggleNotesExpand(it) },
                onOpen = { row ->
                    captureNotesHtmlThen(webViewRef, scope) { html -> vm.selectNotesNode(row, html) }
                },
                onCreateNote = { vm.requestCreateNote() },
                onCreateNoteHere = { vm.requestCreateNoteHere(it) },
                onDeleteNote = { vm.requestDeleteNote(it) },
                modifier = Modifier.weight(0.38f)
            )
            if (showEditor) {
                NotesEditorPane(
                    title = state.selectedNotePath.orEmpty(),
                    content = state.notesContent,
                    documentId = state.selectedNoteDocumentId,
                    siblingFiles = state.notesSiblingFiles,
                    showBack = false,
                    onBack = { web, sc -> flushNoteAndLeave(web, sc, vm) },
                    onScheduleSave = { html -> vm.scheduleSaveSelectedNote(html) },
                    onNewNote = { vm.requestCreateNoteFromEditor() },
                    onDeleteNote = { vm.requestDeleteCurrentNote() },
                    onOpenSibling = { vm.openNotesSiblingFile(it) },
                    onRefreshSiblings = { vm.refreshNotesSiblingFiles() },
                    webViewRef = { bindWebView(it) },
                    getWebView = { webViewRef },
                    scope = scope,
                    modifier = Modifier.weight(0.62f)
                )
            } else {
                Box(
                    Modifier.weight(0.62f).fillMaxSize().background(Color(0xFFF0F2F5)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Select a note", color = Color(0xFF667781))
                }
            }
        }
    }

    ProtoLinkShareSheetHost(vm = vm, state = state, lang = notesLang)
}

@Composable
private fun ProtoLinkShareSheetHost(vm: MainViewModel, state: UiState, lang: String) {
    ShareSheetScreen(
        sheet = state.shareSheet,
        lang = lang,
        onDismiss = { vm.closeShareSheet() },
        onCopyCanonical = { vm.copyCanonicalLink(state.shareSheet.entityId) },
        onBeginCreate = { vm.shareSheetBeginCreate() },
        onCancelCreate = { vm.shareSheetCancelCreate() },
        onNewLabelChange = { vm.shareSheetSetNewLabel(it) },
        onExpiryChoice = { vm.shareSheetSetExpiryChoice(it) },
        onCreateLink = { vm.shareSheetCreateLink() },
        onCopyCreated = { vm.shareSheetCopyCreatedUrl() },
        onDoneCreated = { vm.shareSheetDoneCreated() },
        onCopyAndClose = { vm.shareSheetCopyAndClose() },
        onCloseAnyway = { vm.shareSheetDoneCreated(force = true) },
        onConfirmTurnOff = { vm.shareSheetConfirmTurnOff(it) },
        onCancelTurnOff = { vm.shareSheetCancelTurnOff() },
        onTurnOff = { vm.shareSheetTurnOff(it) },
        onExtend = { id, days -> vm.shareSheetExtend(id, days) },
        onToggleExtendMenu = { vm.shareSheetToggleExtendMenu(it) },
        onStartEditLabel = { id, cur -> vm.shareSheetStartEditLabel(id, cur) },
        onEditingLabelChange = { vm.shareSheetSetEditingLabel(it) },
        onSaveLabel = { vm.shareSheetSaveLabel() },
        onCancelEditLabel = { vm.shareSheetCancelEditLabel() },
        onRemovePerson = { vm.shareSheetRemovePerson(it) },
        onToggleInactive = { vm.shareSheetToggleInactive() },
        onRetry = { vm.loadShareSheet() },
        onBeginAddPeople = { vm.shareSheetBeginAddPeople() },
        onCancelAddPeople = { vm.shareSheetCancelAddPeople() },
        onContactSearchChange = { vm.shareSheetSetContactSearch(it) },
        onToggleContact = { vm.shareSheetToggleContact(it) },
        onPasteIdChange = { vm.shareSheetSetPasteId(it) },
        onResolvePaste = { vm.shareSheetResolvePaste() },
        onAddCanWriteChange = { vm.shareSheetSetAddCanWrite(it) },
        onAddPeople = { vm.shareSheetAddPeople() },
        onDismissAddedBanner = { vm.shareSheetDismissAddedBanner() },
        onSendCreatedInMessenger = { vm.shareSheetSendCreatedInMessenger() },
        onSendCanonicalInMessenger = { vm.shareSheetSendCanonicalInMessenger() },
        onCancelMessengerSend = { vm.shareSheetCancelMessengerSend() },
        onPickMessengerSendContact = { vm.shareSheetPickMessengerSendContact(it) },
        messengerContacts = vm.shareMessengerSendContacts(),
        canSendInMessenger = vm.canShareSendInMessenger()
    )
}

@Composable
private fun NewNoteDialog(vm: MainViewModel, pending: PendingCreateNote) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    AlertDialog(
        onDismissRequest = { vm.dismissCreateNote() },
        title = { Text("New note") },
        text = {
            Column {
                if (pending.fromEditor) {
                    Text("Where to create:", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.setCreateNoteInsideCurrent(false) }
                    ) {
                        RadioButton(
                            selected = !pending.insideCurrent,
                            onClick = { vm.setCreateNoteInsideCurrent(false) }
                        )
                        Text("Same section", modifier = Modifier.padding(start = 4.dp))
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.setCreateNoteInsideCurrent(true) }
                    ) {
                        RadioButton(
                            selected = pending.insideCurrent,
                            onClick = { vm.setCreateNoteInsideCurrent(true) }
                        )
                        Text("Inside this note", modifier = Modifier.padding(start = 4.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    "Section: ${pending.sectionLabel}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF667781)
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = pending.titleDraft,
                    onValueChange = { vm.updateCreateNoteTitle(it) },
                    singleLine = true,
                    label = { Text("Title") },
                    isError = pending.titleError != null,
                    supportingText = pending.titleError?.let { { Text(it) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onKeyEvent { ev ->
                            if (ev.key == Key.Enter) {
                                vm.confirmCreateNote()
                                true
                            } else false
                        }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.confirmCreateNote() }) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = { vm.dismissCreateNote() }) { Text("Cancel") }
        }
    )
}

private val NotesHeaderBg = Color(0xFF527998)

/** E11: one Notes SAF root chip (select / muted Not-in-Cloud cue). */
private data class NotesRootChip(
    val uri: String,
    val label: String,
    val selected: Boolean,
    val notInCloud: Boolean
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NotesTreePane(
    rows: List<NoteTreeRow>,
    selectedId: String?,
    hasRoot: Boolean,
    roots: List<NotesRootChip> = emptyList(),
    showCloudNudge: Boolean = false,
    cloudNudgeText: String = "",
    onCloudNudge: () -> Unit = {},
    shareAffordanceEpoch: Int = 0,
    lang: String = "en",
    canShare: (NoteTreeRow) -> Boolean = { false },
    showsShared: (NoteTreeRow) -> Boolean = { false },
    onShare: (NoteTreeRow) -> Unit = {},
    onPrefetchShare: (NoteTreeRow) -> Unit = {},
    onAddRoot: () -> Unit,
    onRemoveRoot: (String) -> Unit = {},
    onSelectRoot: (String) -> Unit = {},
    onMapRoot: (String) -> Unit = {},
    onRefresh: () -> Unit,
    onToggleExpand: (String) -> Unit,
    onOpen: (NoteTreeRow) -> Unit,
    onCreateNote: () -> Unit,
    onCreateNoteHere: (NoteTreeRow) -> Unit,
    onDeleteNote: (NoteTreeRow) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedRootUri = roots.firstOrNull { it.selected }?.uri
    Box(modifier.background(MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Notes", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onAddRoot) { Text(if (hasRoot) "+" else "Choose") }
                if (hasRoot) {
                    TextButton(
                        onClick = { selectedRootUri?.let(onRemoveRoot) },
                        enabled = selectedRootUri != null
                    ) { Text("−") }
                }
                TextButton(onClick = onRefresh) { Text("Refresh") }
                if (hasRoot && LocalConfiguration.current.screenWidthDp >= 600) {
                    TextButton(onClick = onCreateNote) { Text("New note") }
                }
            }
            Divider()
            if (roots.isNotEmpty()) {
                LazyRow(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(roots, key = { it.uri }) { root ->
                        var menuOpen by remember(root.uri) { mutableStateOf(false) }
                        Box {
                            Text(
                                text = root.label,
                                color = when {
                                    root.notInCloud -> Color(0xFF8E8E93)
                                    root.selected -> Color(0xFF2AABEE)
                                    else -> Color(0xFF111B21)
                                },
                                fontSize = 13.sp,
                                fontWeight = if (root.selected) FontWeight.SemiBold else FontWeight.Normal,
                                fontStyle = if (root.notInCloud) androidx.compose.ui.text.font.FontStyle.Italic
                                else androidx.compose.ui.text.font.FontStyle.Normal,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (root.selected) Color(0x1A2AABEE) else Color.Transparent
                                    )
                                    .combinedClickable(
                                        onClick = { onSelectRoot(root.uri) },
                                        onLongClick = { menuOpen = true }
                                    )
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                if (root.notInCloud) {
                                    DropdownMenuItem(
                                        text = { Text(ShareSheetStrings.notInCloudYet(lang) + " — Map…") },
                                        onClick = {
                                            menuOpen = false
                                            onMapRoot(root.uri)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Remove from Notes list") },
                                    onClick = {
                                        menuOpen = false
                                        onRemoveRoot(root.uri)
                                    }
                                )
                            }
                        }
                    }
                }
                Divider()
            }
            if (hasRoot && showCloudNudge) {
                TextButton(
                    onClick = onCloudNudge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        cloudNudgeText,
                        color = Color(0xFF2AABEE),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Divider()
            }

            if (!hasRoot) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No notes folder", color = Color(0xFF667781))
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = onAddRoot) { Text("Choose notes folder") }
                    }
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(rows, key = { it.documentId }) { row ->
                        // Epoch read so lazy share glyphs recompose after prefetch / sheet load.
                        @Suppress("UNUSED_EXPRESSION")
                        shareAffordanceEpoch
                        NotesTreeItem(
                            row = row,
                            selected = row.documentId == selectedId,
                            lang = lang,
                            canShare = canShare(row),
                            showsShared = showsShared(row),
                            onToggleExpand = { onToggleExpand(row.documentId) },
                            onOpen = { onOpen(row) },
                            onLongCreateHere = { onCreateNoteHere(row) },
                            onShare = { onShare(row) },
                            onPrefetchShare = { onPrefetchShare(row) },
                            onDelete = { onDeleteNote(row) }
                        )
                        Divider(
                            modifier = Modifier.padding(start = (12 + row.depth * 20 + 28 + 8).dp),
                            color = Color(0x14000000)
                        )
                    }
                }
            }
        }
        if (hasRoot) {
            FloatingActionButton(
                onClick = onCreateNote,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
                containerColor = NotesHeaderBg,
                contentColor = Color.White
            ) {
                Icon(Icons.Default.Add, contentDescription = "New note")
            }
        }
    }
}

/**
 * Windows-style tree row: title text and an expand chevron only.
 * [indent][chevron 28dp][title]
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NotesTreeItem(
    row: NoteTreeRow,
    selected: Boolean,
    lang: String,
    canShare: Boolean,
    showsShared: Boolean,
    onToggleExpand: () -> Unit,
    onOpen: () -> Unit,
    onLongCreateHere: () -> Unit,
    onShare: () -> Unit,
    onPrefetchShare: () -> Unit,
    onDelete: () -> Unit
) {
    val indent = (row.depth * 20).dp
    var showMenu by remember { mutableStateOf(false) }
    LaunchedEffect(showMenu) {
        if (showMenu) onPrefetchShare()
    }
    Box {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) Color(0x142AABEE) else Color.Transparent)
            .combinedClickable(
                onClick = onOpen,
                onLongClick = { showMenu = true }
            )
            .padding(start = 12.dp + indent, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clickable(enabled = row.hasChildren, onClick = onToggleExpand),
            contentAlignment = Alignment.Center
        ) {
            if (row.hasChildren) {
                Icon(
                    imageVector = if (row.expanded) Icons.Default.ExpandMore else Icons.Default.KeyboardArrowRight,
                    contentDescription = if (row.expanded) "Collapse" else "Expand",
                    tint = Color(0xFF8E8E93),
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        Column(Modifier.weight(1f)) {
            Text(
                row.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                if (row.hasChildren) {
                    if (row.expanded) "Folder · expanded" else "Folder · tap to open"
                } else {
                    "Note"
                },
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF8E8E93),
                maxLines = 1
            )
        }

        if (showsShared) {
            Icon(
                imageVector = Icons.Default.People,
                contentDescription = ShareSheetStrings.shareMenu(lang),
                tint = Color(0xFF8E8E93),
                modifier = Modifier.size(18.dp)
            )
        }
    }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(
                text = { Text("New note here") },
                onClick = {
                    showMenu = false
                    onLongCreateHere()
                }
            )
            DropdownMenuItem(
                text = {
                    Column {
                        Text(ShareSheetStrings.shareMenu(lang))
                        if (!canShare) {
                            Text(
                                ShareSheetStrings.notInCloudYet(lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF8E8E93)
                            )
                        }
                    }
                },
                enabled = canShare,
                onClick = {
                    showMenu = false
                    onShare()
                }
            )
            if (row.relativePath.replace('\\', '/').trim('/').isNotEmpty()) {
                DropdownMenuItem(
                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        showMenu = false
                        onDelete()
                    }
                )
            }
        }
    }
}

@Composable
private fun NotesEditorPane(
    title: String,
    content: String,
    documentId: String?,
    siblingFiles: List<ru.protolink.communicator.data.NotesSiblingFiles.SiblingFile> = emptyList(),
    showBack: Boolean,
    onBack: (WebView?, kotlinx.coroutines.CoroutineScope) -> Unit,
    onScheduleSave: (String) -> Unit,
    onNewNote: () -> Unit,
    onDeleteNote: () -> Unit,
    onOpenSibling: (ru.protolink.communicator.data.NotesSiblingFiles.SiblingFile) -> Unit = {},
    onRefreshSiblings: () -> Unit = {},
    webViewRef: (WebView?) -> Unit,
    getWebView: () -> WebView?,
    scope: kotlinx.coroutines.CoroutineScope,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val formatLang = remember { java.util.Locale.getDefault().toLanguageTag() }
    var hasTextSelection by remember(documentId) { mutableStateOf(false) }
    var selBold by remember(documentId) { mutableStateOf(false) }
    var selItalic by remember(documentId) { mutableStateOf(false) }
    var selUnderline by remember(documentId) { mutableStateOf(false) }
    var selStrike by remember(documentId) { mutableStateOf(false) }
    var selCheckbox by remember(documentId) { mutableStateOf(false) }
    var selBlock by remember(documentId) { mutableStateOf("p") }
    var showLinkDialog by remember { mutableStateOf(false) }
    var linkUrl by remember { mutableStateOf("https://") }
    var showHeadingMenu by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    val showFormatBar = ru.protolink.communicator.util.NotesFormatBarVisibility.shouldShow(
        hasSelection = hasTextSelection,
        formatChromePinned = showHeadingMenu || showLinkDialog
    )

    fun runJs(js: String) {
        getWebView()?.evaluateJavascript(js, null)
    }

    if (showLinkDialog) {
        AlertDialog(
            onDismissRequest = { showLinkDialog = false },
            title = { Text("Insert link") },
            text = {
                OutlinedTextField(
                    value = linkUrl,
                    onValueChange = { linkUrl = it },
                    singleLine = true,
                    label = { Text("URL") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val url = linkUrl.trim()
                    showLinkDialog = false
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        runJs(notesEditorInsertLinkJs(url))
                    }
                }) { Text("Insert") }
            },
            dismissButton = {
                TextButton(onClick = { showLinkDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showHeadingMenu) {
        AlertDialog(
            onDismissRequest = { showHeadingMenu = false },
            title = { Text("Paragraph style") },
            text = {
                Column {
                    listOf(
                        "p" to "Normal",
                        "h1" to "Heading 1",
                        "h2" to "Heading 2",
                        "h3" to "Heading 3"
                    ).forEach { (tag, label) ->
                        TextButton(
                            onClick = {
                                showHeadingMenu = false
                                runJs(notesEditorApplyJs(tag))
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(label) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showHeadingMenu = false }) { Text("Close") }
            }
        )
    }

    Column(modifier.fillMaxSize().background(Color.White).imePadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(NotesHeaderBg)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBack) {
                IconButton(onClick = { onBack(getWebView(), scope) }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
            Text(
                title.ifBlank { "Note" },
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            Box {
                IconButton(onClick = { showOverflow = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More", tint = Color.White)
                }
                DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                    DropdownMenuItem(
                        text = { Text("New note…") },
                        onClick = {
                            showOverflow = false
                            onNewNote()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete note", color = MaterialTheme.colorScheme.error) },
                        onClick = {
                            showOverflow = false
                            onDeleteNote()
                        }
                    )
                }
            }
        }

        key(documentId) {
            var loadedSig by remember(documentId) { mutableStateOf<Int?>(null) }
            // Holder (not Compose state): WebViewClient / JS callbacks must see latest restore.
            val pendingViewport = remember(documentId) {
                object {
                    @JvmField var value: NotesEditorViewport.State? = null
                }
            }
            val scheduleState = rememberUpdatedState(onScheduleSave)
            val contentState = rememberUpdatedState(content)
            val bridge = remember(documentId) {
                NotesEditorBridge(
                    onDirty = {
                        val web = getWebView() ?: return@NotesEditorBridge
                        web.evaluateJavascript(NOTES_GET_HTML_JS) { value ->
                            val html = decodeEvaluateJavascriptString(value).ifBlank { contentState.value }
                            scheduleState.value(html)
                        }
                    },
                    onSelectionState = { hasSelection, bold, italic, underline, strike, checkbox, block ->
                        hasTextSelection = hasSelection
                        selBold = bold
                        selItalic = italic
                        selUnderline = underline
                        selStrike = strike
                        selCheckbox = checkbox
                        selBlock = block
                    },
                    onRequestLink = {
                        linkUrl = "https://"
                        showLinkDialog = true
                    },
                    onOpenLink = { url ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                        }
                    },
                    onEditorActivate = {
                        getWebView()?.let { NotesWebViewIme.requestShow(it) }
                    }
                )
            }
            AndroidView(
                factory = { ctx ->
                    // NotesEditableWebView: onCheckIsTextEditor + explicit showSoftInput / #editor focus.
                    NotesEditableWebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        addJavascriptInterface(bridge, "ProtoLinkNotes")
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                view?.evaluateJavascript(FOCUS_SCROLL_JS, null)
                                val restore = pendingViewport.value
                                if (restore != null) {
                                    pendingViewport.value = null
                                    view?.evaluateJavascript(
                                        NotesEditorViewport.buildRestoreScript(restore),
                                        null
                                    )
                                }
                            }
                        }
                        webViewRef(this)
                    }
                },
                update = { web ->
                    webViewRef(web)
                    val sig = content.length xor content.hashCode()
                    if (loadedSig != sig) {
                        val previousSig = loadedSig
                        loadedSig = sig
                        if (previousSig == null) {
                            loadNotesEditorDocument(web, context, content)
                        } else {
                            // Same-page refresh: prefer in-place #editor (preserve scroll/caret).
                            val inner = NotesEditorHtml.editorInnerHtml(content)
                            web.evaluateJavascript(NotesEditorViewport.buildCaptureScript()) { raw ->
                                val viewport = NotesEditorViewport.parseCaptureResult(raw)
                                web.evaluateJavascript(
                                    NotesEditorViewport.buildApplyInnerHtmlScript(inner, viewport)
                                ) { applied ->
                                    if (!NotesEditorViewport.isApplySuccess(applied)) {
                                        pendingViewport.value = viewport
                                        loadNotesEditorDocument(web, context, content)
                                    }
                                }
                            }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
            )
        }

        // E5/E5a: Folder files — direct-child files only; hide when empty.
        if (siblingFiles.isNotEmpty()) {
            Divider(color = Color(0xFFE0E3E7))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF7F8FA))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Folder files",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onRefreshSiblings) { Text("Refresh") }
            }
            LazyColumn(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .background(Color.White)
            ) {
                items(siblingFiles, key = { it.documentId.ifBlank { it.uri } }) { file ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpenSibling(file) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.InsertDriveFile,
                            contentDescription = null,
                            tint = Color(0xFF667781),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            file.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Divider(
                        modifier = Modifier.padding(start = 42.dp),
                        color = Color(0x14000000)
                    )
                }
            }
        }

        // Pattern 2: compact format chrome above IME only while text is selected (UX-N-A1…A3).
        if (showFormatBar) {
            NotesFormatBar(
                lang = formatLang,
                bold = selBold,
                italic = selItalic,
                underline = selUnderline,
                strike = selStrike,
                checkbox = selCheckbox,
                block = selBlock,
                onBold = { runJs(notesEditorApplyJs("bold")) },
                onItalic = { runJs(notesEditorApplyJs("italic")) },
                onUnderline = { runJs(notesEditorApplyJs("underline")) },
                onStrike = { runJs(notesEditorApplyJs("strikeThrough")) },
                onHeading = { showHeadingMenu = true },
                onBullet = { runJs(notesEditorApplyJs("insertUnorderedList")) },
                onNumbered = { runJs(notesEditorApplyJs("insertOrderedList")) },
                onCheckbox = { runJs(notesEditorApplyJs("checkboxList")) },
                onOutdent = { runJs(notesEditorApplyJs("outdent")) },
                onIndent = { runJs(notesEditorApplyJs("indent")) },
                onLink = {
                    linkUrl = "https://"
                    showLinkDialog = true
                }
            )
        }
    }
}

private fun flushNoteAndLeave(
    web: WebView?,
    scope: kotlinx.coroutines.CoroutineScope,
    vm: MainViewModel
) {
    if (web == null) {
        vm.flushNotesUnsavedWork()
        vm.clearSelectedNote()
        return
    }
    scope.launch {
        val html = captureNotesEditorHtml(web)
        vm.saveSelectedNoteNow(html.ifBlank { vm.state.value.notesContent }, clearAfter = true)
    }
}

/** NBS1: capture live editor HTML (when present) then run [block] with that buffer. */
private fun captureNotesHtmlThen(
    web: WebView?,
    scope: kotlinx.coroutines.CoroutineScope,
    block: (editorHtml: String?) -> Unit
) {
    if (web == null) {
        block(null)
        return
    }
    scope.launch {
        val html = captureNotesEditorHtml(web)
        block(html.ifBlank { null })
    }
}

/** NBS1 AT-NBS-2/3: flush dirty/pending before leaving Notes tab or pausing. */
private fun flushNotesUnsaved(
    web: WebView?,
    scope: kotlinx.coroutines.CoroutineScope,
    vm: MainViewModel,
    then: (() -> Unit)? = null
) {
    if (!vm.hasNotesUnsavedWork() && web == null) {
        then?.invoke()
        return
    }
    scope.launch {
        val html = if (web != null) captureNotesEditorHtml(web) else null
        vm.flushNotesUnsavedWork(html).join()
        then?.invoke()
    }
}

private fun switchTabFlushingNotes(
    target: Int,
    currentTab: Int,
    web: WebView?,
    scope: kotlinx.coroutines.CoroutineScope,
    vm: MainViewModel,
    setTab: (Int) -> Unit
) {
    if (currentTab != AuthShellGate.QUICK_STORE_TAB || currentTab == target) {
        setTab(target)
        return
    }
    flushNotesUnsaved(web, scope, vm) { setTab(target) }
}

private suspend fun captureNotesEditorHtml(web: WebView): String =
    suspendCancellableCoroutine { cont ->
        web.evaluateJavascript(NOTES_GET_HTML_JS) { value ->
            cont.resume(decodeEvaluateJavascriptString(value))
        }
    }

private fun loadNotesEditorDocument(web: WebView, context: android.content.Context, content: String) {
    val editable = NotesEditorHtml.wrap(context, content)
    // loadDataWithBaseURL (not bare loadData/base64): Chromium IME + contenteditable are more
    // reliable with a real https origin on OEM WebViews (Huawei ADY-LX9).
    web.loadDataWithBaseURL(
        "https://appassets.androidplatform.net/notes-editor/",
        editable,
        "text/html",
        "utf-8",
        null
    )
}

/** Keep caret visible above the soft keyboard inside the contenteditable WebView. */
private const val FOCUS_SCROLL_JS = """
(function(){
  if (window.__plFocusScroll) return;
  window.__plFocusScroll = true;
  function scrollCaret(){
    try {
      var sel = window.getSelection && window.getSelection();
      if (!sel || sel.rangeCount === 0) return;
      var r = sel.getRangeAt(0).cloneRange();
      if (r.collapsed) {
        var probe = document.createElement('span');
        probe.appendChild(document.createTextNode('\u200b'));
        r.insertNode(probe);
        probe.scrollIntoView({block:'center', inline:'nearest'});
        var p = probe.parentNode;
        if (p) p.removeChild(probe);
        sel.removeAllRanges();
        sel.addRange(r);
      } else {
        var rect = r.getBoundingClientRect();
        if (rect && (rect.bottom > (window.innerHeight - 24) || rect.top < 24)) {
          var el = sel.focusNode && sel.focusNode.nodeType === 1 ? sel.focusNode : (sel.focusNode && sel.focusNode.parentElement);
          if (el && el.scrollIntoView) el.scrollIntoView({block:'center', inline:'nearest'});
        }
      }
    } catch(e) {}
  }
  document.addEventListener('focusin', scrollCaret, true);
  document.addEventListener('keyup', scrollCaret, true);
  document.addEventListener('input', scrollCaret, true);
  window.addEventListener('resize', scrollCaret);
})();
"""

private class NotesEditorBridge(
    private val onDirty: () -> Unit,
    private val onSelectionState: (Boolean, Boolean, Boolean, Boolean, Boolean, Boolean, String) -> Unit,
    private val onRequestLink: () -> Unit,
    private val onOpenLink: (String) -> Unit,
    private val onEditorActivate: () -> Unit = {}
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onMessage(json: String?) {
        if (json.isNullOrBlank()) return
        main.post {
            runCatching {
                val obj = org.json.JSONObject(json)
                when (obj.optString("type")) {
                    "contentChanged" -> onDirty()
                    "requestLink" -> onRequestLink()
                    "editorActivate" -> onEditorActivate()
                    "openLink" -> {
                        val url = obj.optString("url")
                        if (url.startsWith("http://") || url.startsWith("https://")) onOpenLink(url)
                    }
                    "selectionState" -> onSelectionState(
                        obj.optBoolean("hasSelection"),
                        obj.optBoolean("bold"),
                        obj.optBoolean("italic"),
                        obj.optBoolean("underline"),
                        obj.optBoolean("strike"),
                        obj.optBoolean("checkbox"),
                        obj.optString("block", "p")
                    )
                }
            }
        }
    }

    /** Backward-compatible alias if older injected scripts call markDirty. */
    @JavascriptInterface
    fun markDirty() {
        main.post { onDirty() }
    }
}
