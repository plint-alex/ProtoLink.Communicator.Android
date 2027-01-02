package ru.protolink.communicator.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.protolink.communicator.BuildConfig
import ru.protolink.communicator.PendingDebugIntent
import ru.protolink.communicator.data.AppSettings
import ru.protolink.communicator.data.AuthRepository
import ru.protolink.communicator.data.TokenRefresher
import ru.protolink.communicator.data.CloudCodes
import ru.protolink.communicator.data.CloudEntityClassify
import ru.protolink.communicator.data.CloudSyncMappingDto
import ru.protolink.communicator.data.CloudListingDiskCache
import ru.protolink.communicator.data.CloudRecentStore
import ru.protolink.communicator.data.MappingStore
import ru.protolink.communicator.data.MessengerDiskCache
import ru.protolink.communicator.data.MessengerNotifier
import ru.protolink.communicator.data.MessengerReadStore
import ru.protolink.communicator.data.NotesSiblingFiles
import android.provider.DocumentsContract
import ru.protolink.communicator.data.NotesTreeBuilder
import ru.protolink.communicator.data.SafTreeLister
import ru.protolink.communicator.data.SettingsStore
import ru.protolink.communicator.data.SignalRService
import ru.protolink.communicator.data.SystemEntities
import ru.protolink.communicator.data.api.AddEntityRequest
import ru.protolink.communicator.data.api.AddPermissionRequest
import ru.protolink.communicator.data.api.AddValueRequest
import ru.protolink.communicator.data.api.DeleteEntityRequest
import ru.protolink.communicator.data.api.EntityDto
import ru.protolink.communicator.data.api.GetEntitiesRequest
import ru.protolink.communicator.data.api.ProtoLinkApi
import ru.protolink.communicator.data.api.SearchEntitiesRequest
import ru.protolink.communicator.data.api.SendCommandRequest
import ru.protolink.communicator.data.api.UpdateEntityRequest
import ru.protolink.communicator.navigation.QuickStoreNotesChild
import ru.protolink.communicator.navigation.QuickStoreNotesPaneMode
import ru.protolink.communicator.navigation.QuickStoreNotesPaneVisibility
import ru.protolink.communicator.sync.engine.ContentHashUtil
import ru.protolink.communicator.sync.engine.MappedSyncLiveStatus
import ru.protolink.communicator.sync.engine.MappedSyncLiveStatusStore
import ru.protolink.communicator.sync.engine.MappedSyncResumeCursorStore
import ru.protolink.communicator.sync.engine.MappedSyncStatusFormat
import ru.protolink.communicator.sync.engine.SyncEngine
import ru.protolink.communicator.sync.model.SyncMapping
import ru.protolink.communicator.sync.ports.MetadataStore
import ru.protolink.communicator.syncadapt.ApiRemoteCloud
import ru.protolink.communicator.syncadapt.ForceStatusGuard
import ru.protolink.communicator.syncadapt.SafLocalFileSystem
import ru.protolink.communicator.syncadapt.SyncDeferredDrain
import ru.protolink.communicator.syncadapt.SyncFlight
import ru.protolink.communicator.data.messenger.MessengerChatFolderResolver
import ru.protolink.communicator.data.messenger.PendingAttachmentDraft
import ru.protolink.communicator.data.messenger.ProgressRequestBody
import ru.protolink.communicator.util.ApiConnectivity
import ru.protolink.communicator.util.ChatTime
import ru.protolink.communicator.util.CloudFileTypeCue
import ru.protolink.communicator.util.CloudFolderDelete
import ru.protolink.communicator.util.CloudFolderRename
import ru.protolink.communicator.util.CloudFolderTree
import ru.protolink.communicator.util.FolderTreeExpandCollapseRefreshLocalFxc1
import ru.protolink.communicator.util.FolderTreeLocalStore
import ru.protolink.communicator.util.UiLocalDbSyncLds1
import ru.protolink.communicator.util.CombinedFolderDedupe
import ru.protolink.communicator.util.CloudInteractiveListing
import ru.protolink.communicator.util.CloudLookFilter
import ru.protolink.communicator.util.FolderLookMode
import ru.protolink.communicator.util.FolderTreeRowPatch
import ru.protolink.communicator.util.MappedSafUiListing
import ru.protolink.communicator.util.FolderTreeStatusCadence
import ru.protolink.communicator.util.CloudListingStatus
import ru.protolink.communicator.util.CloudMainParent
import ru.protolink.communicator.util.CloudRecentList
import ru.protolink.communicator.util.CloudRootDiscovery
import ru.protolink.communicator.util.CloudRootSelection
import ru.protolink.communicator.util.CloudSharedScope
import ru.protolink.communicator.util.CloudBigFolderOpControl
import ru.protolink.communicator.util.CloudBrowseRoot
import ru.protolink.communicator.util.CloudVirtualNodes
import ru.protolink.communicator.util.EntityMeta
import ru.protolink.communicator.util.JsonValues
import ru.protolink.communicator.util.MapLocalFolderStrings
import ru.protolink.communicator.util.SameNamedCloudFolderHeal
import ru.protolink.communicator.util.MessageStringValues
import ru.protolink.communicator.util.MessengerAttachmentRender
import ru.protolink.communicator.util.MessengerChatsUnion
import ru.protolink.communicator.util.MessengerConversationMerge
import ru.protolink.communicator.util.MessengerConversationScope
import ru.protolink.communicator.util.MessengerAtomicSend
import ru.protolink.communicator.util.MessengerChatLoad
import ru.protolink.communicator.util.MessengerContactsLoad
import ru.protolink.communicator.util.MessengerEditDeletePreferApi
import ru.protolink.communicator.util.MessengerGroupCreatePreferApi
import ru.protolink.communicator.util.MessengerGroupLeavePreferApi
import ru.protolink.communicator.util.MessengerGroupMarkReadPreferApi
import ru.protolink.communicator.util.MessengerImageDownscale
import ru.protolink.communicator.util.MessengerMediaLimits
import ru.protolink.communicator.util.MessengerMessageHistoryPage
import ru.protolink.communicator.util.MessengerNdcGhostDrop
import ru.protolink.communicator.util.MessengerPeerHideForMe
import ru.protolink.communicator.util.MessengerPeerUnread
import ru.protolink.communicator.util.MessengerReadReceiptPersist
import ru.protolink.communicator.util.MessengerSendStateMachine
import ru.protolink.communicator.util.MessengerUnreadNotifyGate
import ru.protolink.communicator.data.api.MarkMessengerGroupMessagesReadRequest
import ru.protolink.communicator.util.NotesBlurLeaveSave
import ru.protolink.communicator.util.PreferOnlineUiCache
import ru.protolink.communicator.util.UserContactsBagClient
import ru.protolink.communicator.data.api.CreateMessengerGroupRequest
import ru.protolink.communicator.data.api.EditMessengerMessageRequest
import androidx.core.content.FileProvider
import ru.protolink.communicator.util.NoteRemoteIdResolver
import ru.protolink.communicator.util.NotesDeleteNavigate
import ru.protolink.communicator.util.NotesRootSettings
import ru.protolink.communicator.util.LocalUriCoverage
import ru.protolink.communicator.util.QuickStoreLocalRootIds
import ru.protolink.communicator.util.NotesTreeCreateVisibility
import ru.protolink.communicator.util.NotesTreeShare
import ru.protolink.communicator.util.PhotosLibrary
import ru.protolink.communicator.util.ShareAccountStrings
import ru.protolink.communicator.util.ShareAddPeople
import ru.protolink.communicator.util.ShareSendInMessenger
import ru.protolink.communicator.util.ShareSheetCloudStrings
import ru.protolink.communicator.util.ShareSheetLogic
import ru.protolink.communicator.util.ShareSheetStrings
import ru.protolink.communicator.util.SharedByMeSummary
import ru.protolink.communicator.ui.share.ShareContactPickerItem
import ru.protolink.communicator.ui.share.SharePersonUi
import ru.protolink.communicator.ui.share.ShareSheetUiState
import ru.protolink.communicator.data.api.CreateShareLinkRequest
import ru.protolink.communicator.data.api.DeleteSharedForAllRequest
import ru.protolink.communicator.data.api.DetachFromMyCloudRequest
import ru.protolink.communicator.data.api.LeaveSharedWithMeRequest
import ru.protolink.communicator.data.api.RemovePermissionRequest
import ru.protolink.communicator.data.api.RevokeShareLinkRequest
import ru.protolink.communicator.data.api.UpdateShareLinkRequest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

data class CloudItem(
    val id: String,
    val name: String,
    val isFolder: Boolean,
    val isVirtualEntry: Boolean = false,
    /** True for Shared-with-me listing rows (share roots from S6). */
    val isShareRoot: Boolean = false,
    val subtitle: String? = null,
    /** MIME when known (CloudFile open / preview). */
    val mimeType: String? = null,
    /** Explorer Type column (AT-CE2): Folder or mime/ext cue. */
    val typeLabel: String? = null,
    /** Explorer Size column — cheap length or em-dash (no N+1). */
    val sizeDisplay: String = "—",
    /** Explorer Date when cheap (updateTime). */
    val dateDisplay: String = "",
    /** Sort key — Win CloudInteractiveListing UpdateTime. */
    val updateTimeMillis: Long = 0L,
    /** CMS1 sync phase token (CloudItemSyncStatus); empty = unknown/legacy. */
    val syncPhase: String = "",
    /** CIP2 facts: exact EN CMS1 label when phase known. */
    val syncStatusLabel: String = "",
    /** CML1 presence under a mapped folder (Unknown when unmapped / E8). */
    val presence: CloudInteractiveListing.CloudPresenceKind =
        CloudInteractiveListing.CloudPresenceKind.Unknown,
    /**
     * UAM1/FPI1: true when this contents row is under a SyncMapping / mapped union.
     * QSL1 unmapped Local roots stay false so bang does not fire (AT-UAM1-5).
     */
    val underSyncMap: Boolean = false,
    /** True when [id] is a CML1 provisional local-only UI key (not an Api entity). */
    val isLocalProvisional: Boolean = false,
    /** Relative path under the map root for provisional / Open on disk nested browse. */
    val localRelativePath: String? = null
) {
    val presenceLabel: String get() = CloudInteractiveListing.presenceLabel(presence)
    val presenceGlyph: String get() = CloudInteractiveListing.presenceGlyph(presence)
    /**
     * UAM1: LocalOnly under SyncMapping / mapped subtree.
     * LNA1: resolved Local (yellow) chrome never bangs even if underSyncMap races.
     */
    val needsSyncAttention: Boolean
        get() {
            val debt = CloudInteractiveListing.needsSyncAttention(presence, underSyncMap)
            val chrome = CloudInteractiveListing.resolveFolderTreeChrome(presence, underSyncMap)
            return CloudInteractiveListing.showSyncAttentionForResolvedChrome(chrome, debt)
        }
    val rowStatusToolTip: String
        get() {
            if (needsSyncAttention) {
                return CloudInteractiveListing.SYNC_ATTENTION_TOOLTIP
            }
            val p = presenceLabel
            if (p.isEmpty()) return syncStatusLabel
            return if (ru.protolink.communicator.sync.model.CloudItemSyncStatus
                    .showsUnsyncedAffordance(syncPhase) ||
                presence == CloudInteractiveListing.CloudPresenceKind.Both
            ) {
                "$p · $syncStatusLabel"
            } else {
                p
            }
        }
}

/** Persistent Folders tree row (AT-PC1 / AT-PC8 / E9b). */
data class CloudFolderTreeRow(
    val id: String,
    val name: String,
    val depth: Int,
    val selected: Boolean,
    val isExpanded: Boolean = false,
    val canExpand: Boolean = false,
    val isLoading: Boolean = false,
    /** CML1/CTV1 raw presence (QSL1 LocalOnly / unmapped CloudOnly / mapped union). */
    val presence: CloudInteractiveListing.CloudPresenceKind =
        CloudInteractiveListing.CloudPresenceKind.Unknown,
    /** FPI1: true when this row is a SyncMapping root or under a mapped union. */
    val underSyncMap: Boolean = false,
    /**
     * SNL1: optional parent-rollup override (Mapped→MappedNotSynced when kids not synced).
     * Null = resolve from presence + underSyncMap only.
     */
    val chromeRollup: CloudInteractiveListing.FolderTreeChromeKind? = null,
    /** RSC1 content kind (Note / NoteMixed / Plain) — shape channel. */
    val folderContentKind: CloudInteractiveListing.FolderContentKind =
        CloudInteractiveListing.FolderContentKind.Plain,
    /**
     * UAM1: trailing bang when self LocalOnly-under-map, file-debt, or rolled descendant debt.
     * Not an FPI1/RSI1 four-state mark column.
     */
    val showSyncAttention: Boolean = false
) {
    /** FPI1/SNL1 chrome kind — RSC1 status tint; FPI2 Info uses presence+underSyncMap. */
    val folderTreeChrome: CloudInteractiveListing.FolderTreeChromeKind
        get() = chromeRollup
            ?: CloudInteractiveListing.resolveFolderTreeChrome(presence, underSyncMap)
    /** FPI1 vocabulary for Info / soft cues / a11y. */
    val presenceLabel: String
        get() = CloudInteractiveListing.folderTreeChromeLabel(folderTreeChrome)
    val showPresence: Boolean
        get() = folderTreeChrome != CloudInteractiveListing.FolderTreeChromeKind.Unknown
    /** RSC1 accessible name: content + status (AT-RSC1-6). */
    val folderTreeIconAutomationName: String
        get() = CloudInteractiveListing.folderTreeContentAutomationName(
            folderContentKind,
            folderTreeChrome
        )
}

/** Open CloudFile preview (AT-PC2 / AT-PC4). */
data class CloudOpenFile(
    val id: String,
    val name: String,
    val mimeType: String?,
    /** Parent folder id used for Up / tree highlight (MainParent). */
    val parentFolderId: String?
)
data class ContactItem(
    /** Peer user id or ConversationGroupId (CHATS1 XOR — see [isGroup]). */
    val userId: String,
    val displayName: String,
    val unreadCount: Int = 0,
    /** True when [userId] is a ConversationGroupId (MGC1), not a partner user. */
    val isGroup: Boolean = false
) {
    val hasUnread: Boolean get() = unreadCount > 0
    val unreadLabel: String get() = if (unreadCount > 99) "99+" else unreadCount.toString()
}

enum class DeliveryStatus { Uploading, Sending, Sent, Read, Failed }

data class MessageItem(
    val id: String,
    val text: String,
    val mine: Boolean,
    val timestampMillis: Long,
    val deliveryStatus: DeliveryStatus = DeliveryStatus.Sent,
    val attachmentIds: List<String> = emptyList(),
    /** 0..1 while Uploading; null when not applicable. */
    val uploadProgress: Float? = null,
    /** Failed footer / oversize / offline copy (UX §7). */
    val statusLine: String? = null,
    /** Partner for Retry when chat selection may have changed (1:1). */
    val partnerUserId: String? = null,
    /** Group conversation id for Retry (MGC1 XOR with [partnerUserId]). */
    val conversationGroupId: String? = null,
    /** In-flight local drafts so Retry reuses CloudFile ids (AT-M26). */
    val pendingLocalAttachments: List<ru.protolink.communicator.data.messenger.PendingAttachmentDraft>? = null,
    /** M15 soft tombstone (`status:deleted`). */
    val isDeleted: Boolean = false,
    /** M15 durable `edited:` marker (false when deleted). */
    val isEdited: Boolean = false,
    /** MRA1: sender User id from `sender:` / UserWhoCreatedId. */
    val senderUserId: String? = null,
    /** MRA1: peer display in group threads (1:1 leaves null). */
    val senderDisplayName: String? = null,
    /** MRA1: reader User ids from reader-scoped `status:read` Parents. */
    val readerUserIds: List<String> = emptyList()
) {
    val timeLabel: String get() = ru.protolink.communicator.util.ChatTime.formatTime(timestampMillis)
    val dayLabel: String get() = ru.protolink.communicator.util.ChatTime.formatDayLabel(timestampMillis)
    val showFailedActions: Boolean get() = mine && deliveryStatus == DeliveryStatus.Failed
    /** MRA1: peer author chrome in group threads only. */
    val showSenderName: Boolean
        get() = !mine
            && !conversationGroupId.isNullOrBlank()
            && !senderDisplayName.isNullOrBlank()
    /** MS2: ticks after Sent/Read for mine and peer; Uploading/Sending/Failed hide them. */
    val showTicks: Boolean
        get() = deliveryStatus == DeliveryStatus.Sent || deliveryStatus == DeliveryStatus.Read
    val ticksText: String
        get() = when (deliveryStatus) {
            DeliveryStatus.Read -> "✓✓"
            DeliveryStatus.Sent -> "✓"
            else -> ""
        }
    val ticksRead: Boolean get() = deliveryStatus == DeliveryStatus.Read
}

/** MRA1 on-demand readers detail sheet. */
data class MessageReadersDetail(
    val messageId: String,
    val readerNames: List<String>
)
data class NoteTreeRow(
    val documentId: String,
    val safDocumentId: String,
    val name: String,
    val relativePath: String,
    val depth: Int,
    val hasChildren: Boolean,
    val expanded: Boolean,
    val folderUri: String,
    val indexUri: String?
)

data class UserError(val title: String, val detail: String)

data class PendingForce(
    val cloudFolderId: String,
    val push: Boolean
)

/** One-file sync conflict: user picks server or local. */
data class PendingConflict(
    val cloudFolderId: String,
    val relativePath: String
)

/** Dialog: create note under [parentRelativePath] (empty = notes root). */
data class PendingCreateNote(
    val parentRelativePath: String,
    val sectionLabel: String,
    val titleDraft: String = "",
    val titleError: String? = null,
    /** Editor flow: choose Same section vs Inside this note. */
    val fromEditor: Boolean = false,
    val insideCurrent: Boolean = false,
    val editorNoteRelativePath: String? = null,
    val editorNoteName: String? = null
)

/** Dialog: confirm delete page folder (recursive). */
data class PendingDeleteNote(
    val relativePath: String,
    val name: String,
    val hasChildren: Boolean
)

/** Dialog: confirm Cloud folder/file delete (E10 / E12). */
data class PendingDeleteCloud(
    val id: String,
    val name: String,
    val isFolder: Boolean,
    /** E12: show me-only / for-all when multi-principal share root. */
    val shared: Boolean = false,
    val canWriteForAll: Boolean = true,
    val isSwmShareRoot: Boolean = false,
    /** Stamped at resolve — PreferDetach must not race SBM load (AT-SFD-4). */
    val knownOutbound: Boolean = false,
    /** Crumb/virtual SWM only — not SWM-list membership. */
    val inSwmScope: Boolean = false
)

data class UiState(
    val authenticated: Boolean = false,
    val login: String = "",
    val status: String = "",
    /** Bumped after a send is accepted locally so the composer can clear the draft. */
    val composerClearNonce: Int = 0,
    /** When set, MessengerScreen puts this text back into the draft field. */
    val composerDraftRestore: String? = null,
    /** M15: lasting Message id currently being edited in the composer (null = send mode). */
    val editingMessageId: String? = null,
    /** Pending camera/gallery chips before Send. */
    val pendingAttachments: List<ru.protolink.communicator.data.messenger.PendingAttachmentDraft> = emptyList(),
    /** Oversize / cap / camera-permission toast under composer. */
    val attachStatusMessage: String? = null,
    val settings: AppSettings = AppSettings(),
    val cloudItems: List<CloudItem> = emptyList(),
    val breadcrumb: List<Pair<String, String>> = emptyList(),
    /** Canonical My Cloud CloudRoot id for CBR1 path-strip display omit. */
    val myCloudRootId: String? = null,
    /** Persistent Folders tree (AT-PC1 / AT-PC8); empty on hub / virtual listings. */
    val cloudFolderTree: List<CloudFolderTreeRow> = emptyList(),
    /** When set, Cloud shows file preview instead of (or above) folder grid — AT-PC2/PC4. */
    val cloudOpenFile: CloudOpenFile? = null,
    /** Decoded preview bytes for [cloudOpenFile] when an image; null while loading or non-image. */
    val cloudPreviewBytes: ByteArray? = null,
    val cloudPreviewError: String? = null,
    /** Share-root id (lowercase) → CanWrite; retained while browsing Shared-with-me descendants. */
    val shareRootCanWrite: Map<String, Boolean> = emptyMap(),
    val mappings: List<CloudSyncMappingDto> = emptyList(),
    val contacts: List<ContactItem> = emptyList(),
    /** True while the contacts list is fetching (#messenger-startup-priority). */
    val isContactsLoading: Boolean = false,
    val selectedContact: ContactItem? = null,
    /** True while open-chat ConversationUserIds is in flight and thread is empty (#MSG_LIST_BLANK). */
    val isChatLoading: Boolean = false,
    /** Soft fail chrome when cold open settles empty (never silent blank). */
    val chatLoadError: String? = null,
    val messages: List<MessageItem> = emptyList(),
    /** True when open chat may have older rows beyond the loaded newest-first window. */
    val hasMoreOlderHistory: Boolean = false,
    /** True while an older-history page request is in flight. */
    val isLoadingOlderHistory: Boolean = false,
    val notesTreeRows: List<NoteTreeRow> = emptyList(),
    val notesExpandedIds: Set<String> = emptySet(),
    val notesContent: String = "",
    val notesDirty: Boolean = false,
    val notesReloadPrompt: Boolean = false,
    val selectedNotePath: String? = null,
    val selectedNoteRelativePath: String? = null,
    val selectedNoteDocumentId: String? = null,
    val selectedNoteSafDocumentId: String? = null,
    val selectedNoteIndexUri: String? = null,
    /** E5/E5a Folder files under the open note (direct-child files only; empty → hide panel). */
    val notesSiblingFiles: List<NotesSiblingFiles.SiblingFile> = emptyList(),
    /** QS1 / AT-QS1-4: Notes pane vs contents list for the open Quick store folder. */
    val quickStoreNotesMode: QuickStoreNotesPaneMode = QuickStoreNotesPaneMode.HideNotes,
    /** LCO2: Folders look Local · Cloud · Combined (cold start = Combined). */
    val folderLookMode: FolderLookMode = FolderLookMode.Combined,
    /**
     * QS1: SAF tree URI used by the embedded Notes pane (mapping localPath).
     * Save/siblings prefer this over NotesRootSettings when set.
     */
    val quickStoreNotesTreeUri: String? = null,
    val showSettings: Boolean = false,
    val syncing: Boolean = false,
    val forceRunning: Boolean = false,
    val pendingForce: PendingForce? = null,
    val pendingConflict: PendingConflict? = null,
    val pendingCreateNote: PendingCreateNote? = null,
    val pendingDeleteNote: PendingDeleteNote? = null,
    val pendingDeleteCloud: PendingDeleteCloud? = null,
    val syncError: String? = null,
    val userError: UserError? = null,
    val syncSuccess: String? = null,
    val appVersion: String = BuildConfig.VERSION_NAME,
    val apiVersionText: String = "",
    val shareSheet: ShareSheetUiState = ShareSheetUiState(),
    /** Bumped when Notes lazy share-affordance cache changes (tree glyphs). */
    val notesShareAffordanceEpoch: Int = 0,
    /**
     * E6: bump after requesting the add-local wizard (legacy Notes→Cloud hop removed in QS1 —
     * Quick store already hosts the wizard).
     */
    val preferCloudTabNonce: Int = 0,
    /** Share Send-in-Messenger: bump to switch Main tab to Messenger after picking a contact. */
    val preferMessengerTabNonce: Int = 0,
    val mapWizardOpen: Boolean = false,
    val mapWizardPrefillUri: String? = null,
    val mapWizardCandidates: List<MapLocalFolderCandidate> = emptyList(),
    val mapWizardBusy: Boolean = false,
    /** MRA1: on-demand who-read sheet for my group message. */
    val messageReadersDetail: MessageReadersDetail? = null
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val api: ProtoLinkApi,
    private val settingsStore: SettingsStore,
    private val mappingStore: MappingStore,
    private val cloudRecentStore: CloudRecentStore,
    private val signalR: SignalRService,
    private val metadataStore: MetadataStore,
    private val remoteCloud: ApiRemoteCloud,
    private val localFs: SafLocalFileSystem,
    private val messengerReadStore: MessengerReadStore,
    private val messengerNotifier: MessengerNotifier,
    private val tokenRefresher: TokenRefresher,
    @ApplicationContext private val appContext: Context
) : ViewModel() {
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state
    private var autoSyncJob: Job? = null
    private var chatPollJob: Job? = null
    private var loadMessagesJob: Job? = null
    private var loadOlderHistoryJob: Job? = null
    /** Coalesce overlapping loadMessages for the same chat (avoid cancel → Socket closed). */
    @Volatile private var loadMessagesQueuedContactId: String? = null
    /** Newest-first high-water mark per contact (lowercase) for Skip paging. */
    private val fetchedNewestFirstCount = ConcurrentHashMap<String, Int>()
    private val hasMoreOlderByContact = ConcurrentHashMap<String, Boolean>()
    private val readReceiptNotified = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** MRA1: userId → login/display (group sender + readers). */
    private val userDisplayCache = ConcurrentHashMap<String, String>()
    private val chatFolderResolver by lazy { MessengerChatFolderResolver(api, settingsStore) }
    /** Last-good Messenger contacts + chat pages (#comm-win-sick-connection Android parity). */
    private val messengerDiskCache by lazy {
        MessengerDiskCache(File(appContext.filesDir, "messenger-cache"))
    }
    /** Last-good Cloud folder listings for sick-connection paint. */
    private val cloudListingDiskCache by lazy {
        CloudListingDiskCache(File(appContext.filesDir, "cloud-listing-cache"))
    }
    /** SPS1 / LDS1: sidecar live mapped-Sync status. UI paints StatusText from this store. */
    private val mappedSyncLiveStatusStore by lazy {
        MappedSyncLiveStatusStore(appContext.filesDir)
    }
    /** SRC1: sidecar mapped-sync-resume-cursor.json. Do not rewrite Room meta on walk ticks. */
    private val mappedSyncResumeCursorStore by lazy {
        MappedSyncResumeCursorStore.forDir(appContext.filesDir)
    }
    /** Current UserContacts bag id (prefer-online ASAP persist). */
    @Volatile private var userContactsBagId: String? = null
    /**
     * Last completed bag GetEntities contact ids (prefer-online).
     * null = no authoritative fetch yet (Interactive timeout); non-null including empty = done.
     */
    @Volatile private var lastAuthoritativeOnlineContactIds: List<String>? = null
    private val uploadGates = ConcurrentHashMap<String, Mutex>()
    /** RemoteId (lowercase) → has external share (Notes tree lazy glyph). */
    private val notesExternalShareByRemoteId = ConcurrentHashMap<String, Boolean>()
    @Volatile private var notesSharePrefetchBusy = false
    @Volatile var appInForeground: Boolean = true
    /** Photos library CloudFolder id from photosfolder: (E7). */
    private var photosLibraryId: String? = null
    /** Code by folder id for tree root pick (CloudRoot vs CloudFolder). */
    private val folderTreeCodes = mutableMapOf<String, String>()
    private var folderTreeRefreshJob: Job? = null
    /** SMP1 Phase 2: serialize stamp+rebuildFolderTreeRows (cadenced status). */
    private val folderTreeStatusBusy = booleanArrayOf(false)
    private val folderTreeStatusQueued = booleanArrayOf(false)
    /** BF1-R: Cancel aborts in-flight Delete/Add mutation between progressive steps. */
    private var userMutationJob: Job? = null
    private var folderTreeRootId: String? = null
    private val folderTreeChildren = linkedMapOf<String, List<CloudFolderTree.Node>>()
    private val folderTreeNames = mutableMapOf<String, String>()
    /** CTV1/FPI1: CML1 presence for Folders-tree rows (LocalOnly/CloudOnly/Both; QSL1 Local). */
    private val folderTreePresence =
        mutableMapOf<String, CloudInteractiveListing.CloudPresenceKind>()
    /** FPI1: tree ids that sit under a SyncMapping (mapped chrome vs plain Local/Cloud). */
    private val folderTreeUnderMap = mutableSetOf<String>()
    /** UAM1: mapped folders with one or more LocalOnly-under-map files (file-debt). */
    private val folderTreeFileDebt = mutableSetOf<String>()
    /** CTV1: SAF/file mirror for a tree folder id (mapped / provisional). */
    private val folderTreeMirror = mutableMapOf<String, CloudFolderDelete.MirrorTarget>()
    /** CTV1: relative path under map root for provisional local-only tree ids. */
    private val folderTreeLocalRelPath = mutableMapOf<String, String>()
    /** RSC1: cached content kind for Folders-tree leading glyph. */
    private val folderTreeContentKind =
        mutableMapOf<String, CloudInteractiveListing.FolderContentKind>()
    private val folderTreeContentKindInFlight = ConcurrentHashMap.newKeySet<String>()
    private val folderTreeExpanded = mutableSetOf<String>()
    private val folderTreeLoaded = mutableSetOf<String>()
    private val folderTreeLoading = mutableSetOf<String>()
    private var folderTreeFolderCount = 0
    private var previewLoadJob: Job? = null
    private var pasteResolveJob: Job? = null

    /**
     * Notes tree refresh state used from [init] (and later create/refresh paths).
     * Must stay **above** [init]: Kotlin runs property initializers / init in class-body order,
     * and [refreshNotesTree] can run its coroutine body before later fields are assigned
     * (1.0.71 NPE on notesTreeRefreshGeneration when declared below init).
     */
    private var notesRootCache: NotesTreeBuilder.Node? = null

    /**
     * Just-created Notes pages kept until a SAF walk lists them.
     * Overlapping refreshNotesTree jobs otherwise replace [notesRootCache] and wipe the row.
     */
    private val pendingCreatedNotes =
        java.util.concurrent.ConcurrentHashMap<String, NotesTreeCreateVisibility.CreatedLeaf>()

    /** Monotonic id so a slower older SAF walk cannot apply after a newer refresh. */
    private val notesTreeRefreshGeneration = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * Win CloudViewModel._listingLoadGeneration — Refresh / navigate must not paint a
     * superseded GetEntities (live CLOUD_BROWSE_EMPTY_DESPITE_API_KIDS under sync GE flood).
     * Declared above [init]: ensureCloudRoot → openMyCloud → loadCloudFolder from init (E9f).
     */
    private val listingLoadGeneration = java.util.concurrent.atomic.AtomicInteger(0)

    /** Win _listingHydrateGeneration — supersede in-flight IncludeValues when Refresh stacks. */
    private val listingHydrateGeneration = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * LastOpen listing-disk paint from [init] → [ensureCloudRoot] touches these
     * before later class-body initializers. Must stay **above** [init]:
     * 1.2.75 cold start NPE Iterable.iterator on null [knownCloudRootIds]
     * when Soft Ready mapped-root paint ran during Main.immediate listing load.
     */
    private var cloudRootId: String? = null
    /** User-parented CloudRoot ids from last ensure pass (multi-root guard). */
    private val knownCloudRootIds = linkedSetOf<String>()
    private var currentFolderId: String? = null
    @Volatile private var fxc1RefreshPaintActive = false
    private data class LocalOnlyBrowseRef(val treeUri: String, val documentId: String?)
    private val localOnlyBrowseById = mutableMapOf<String, LocalOnlyBrowseRef>()

    /** Messenger contacts load generation — supersede slower older fetches (#messenger-startup-priority). */
    private val contactsLoadGeneration = java.util.concurrent.atomic.AtomicInteger(0)

    /** Open-chat select generation — leave Loading budget from select, not from deferred GE start. */
    private val chatSelectGeneration = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * Session tombstones after Cloud delete — Soft Ready / empty-API paint must not resurrect them.
     * Win CloudViewModel._deletedRemoteIds (normalized dash-insensitive).
     */
    private val deletedRemoteIds =
        java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** CMS1: confirmed deletes awaiting remote success (Pending delete honesty). */
    private val pendingDeleteIds =
        java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** E12: outbound Shared-by-me root ids (lowercase) for me/all detect without re-probe. */
    private val outboundShareRootIds =
        java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    init {
        refreshAuth()
        _state.update {
            it.copy(
                settings = settingsStore.load(),
                mappings = mappingStore.load(),
                authenticated = auth.isAuthenticated,
                login = auth.current()?.login.orEmpty()
            )
        }
        if (auth.isAuthenticated) {
            // Contacts first — never wait on cloud root/sync or SignalR.
            loadContacts()
            viewModelScope.launch {
                signalR.onCommand = { type, params -> handleRealtimeCommand(type, params) }
                runCatching { signalR.start() }
            }
            viewModelScope.launch {
                runCatching { ensureCloudRoot() }
            }
            startAutoSyncInterval()
            // adb force-download must win over startup reconcile (conflicts abort full sync).
            if (PendingDebugIntent.takeForceDownload()) {
                forceDownloadAllMappedNow()
            } else {
                requestFullSync()
            }
        }
        if (NotesRootSettings.resolveSelected(settingsStore.load()) != null) {
            refreshNotesTree()
        }
        PendingDebugIntent.takeCreateNoteTitle()?.let { title ->
            Log.e("ProtoLinkNotes", "debug create note: $title")
            createNote("", title)
        }
        PendingDebugIntent.takeDeleteNotePath()?.let { path ->
            Log.e("ProtoLinkNotes", "debug delete note: $path")
            deleteNote(path)
        }
    }

    /** adb self-test: files/force_create_note → create + open at notes root. */
    fun consumePendingDebugCreateNote() {
        val title = PendingDebugIntent.takeCreateNoteTitle() ?: return
        Log.e("ProtoLinkNotes", "debug create note (resume): $title")
        createNote("", title)
    }

    /** adb self-test: files/force_delete_note → recursive delete by relative path. */
    fun consumePendingDebugDeleteNote() {
        val path = PendingDebugIntent.takeDeleteNotePath() ?: return
        Log.e("ProtoLinkNotes", "debug delete note (resume): $path")
        deleteNote(path)
    }

    /** Interval: local-only push (no remote scan). Skips while any sync is active. */
    private fun startAutoSyncInterval(intervalMs: Long = 15_000L) {
        autoSyncJob?.cancel()
        autoSyncJob = viewModelScope.launch {
            while (isActive) {
                delay(intervalMs)
                if (!auth.isAuthenticated) continue
                if (mappingStore.load().isEmpty()) continue
                // Win _cloudMutationSuspend — skip AutoPush during Cloud delete/mirror cleanup.
                if (SyncFlight.isCloudMutationSuspended()) continue
                // Win RequestLocalPushAsync: skip when deferredFull — do not re-arm Uploading.
                // Tip 1.0.124: if deferredFull is orphaned (lane free), reclaim full Sync like
                // Win RequestFullSync when _syncActive==0 — interval skip alone left DOWNLOAD
                // idle No local changes after coalesce (1.0.123 c01a45a2).
                if (SyncFlight.deferredFull.get()) {
                    if (SyncDeferredDrain.shouldReclaimOrphanedDeferred(
                            deferredFull = true,
                            forcePreferred = SyncFlight.forcePreferred.get(),
                            laneHeld = SyncFlight.mutex.isLocked ||
                                _state.value.syncing ||
                                _state.value.forceRunning
                        )
                    ) {
                        requestFullSync()
                    }
                    continue
                }
                if (_state.value.syncing || SyncFlight.mutex.isLocked) continue
                requestLocalPush()
            }
        }
    }

    private fun stopAutoSyncInterval() {
        autoSyncJob?.cancel()
        autoSyncJob = null
    }

    fun refreshAuth() {
        _state.update { it.copy(authenticated = auth.isAuthenticated, login = auth.current()?.login.orEmpty()) }
    }

    fun dismissUserError() {
        _state.update { it.copy(userError = null) }
    }

    private fun showError(title: String, detail: String, ex: Throwable? = null) {
        val full = buildString {
            append(detail)
            if (ex != null) {
                append("\n\n")
                append(ex.javaClass.simpleName)
                append(": ")
                append(ex.message ?: "")
                val cause = ex.cause
                if (cause != null) {
                    append("\nCaused by: ")
                    append(cause.javaClass.simpleName)
                    append(": ")
                    append(cause.message ?: "")
                }
            }
        }
        Log.e("ProtoLinkChat", "$title — $full", ex)
        _state.update {
            it.copy(
                status = "$title: ${detail.take(120)}",
                userError = UserError(title, full.take(4000))
            )
        }
    }

    private fun httpDetail(ex: Throwable): String {
        val http = ex as? retrofit2.HttpException
        if (http == null) return ex.message ?: ex.javaClass.simpleName
        val body = runCatching { http.response()?.errorBody()?.string() }.getOrNull()?.take(1500)
        return "HTTP ${http.code()} ${http.message()}" + (body?.let { "\n$it" } ?: "")
    }


    /** Messenger always; Cloud full sync only on data_changed. */
    private fun handleRealtimeCommand(commandType: String?, parameters: Map<String, Any?>? = null) {
        viewModelScope.launch {
            Log.i("ProtoLinkChat", "realtime command=$commandType selected=${_state.value.selectedContact?.userId}")
            if (commandType.equals("message_read", ignoreCase = true)) {
                handleMessageRead(parameters)
                return@launch
            }
            if (commandType.equals("message_sent", ignoreCase = true)) {
                handleIncomingMessageSent(parameters)
                return@launch
            }
            // M15 Prefer Api realtime — peer-visible edit/delete without full contacts refresh.
            if (commandType.equals("message_edited", ignoreCase = true)
                || commandType.equals("message_deleted", ignoreCase = true)
            ) {
                val openChat = _state.value.selectedContact
                if (openChat != null) loadMessages(openChat)
                setStatusUnlessForce("Live update ($commandType)")
                return@launch
            }
            val openChat = _state.value.selectedContact
            if (openChat != null) loadMessages(openChat)
            loadContacts()
            if (NotesRootSettings.resolveSelected(settingsStore.load()) != null) {
                refreshNotesTree()
            }
            if (commandType.equals("data_changed", ignoreCase = true)) {
                // Force owns the sync lane — coalesce; do not start reconcile during heal/Force wait.
                if (SyncFlight.forcePreferred.get() || _state.value.forceRunning) {
                    SyncFlight.deferredFull.set(true)
                } else {
                    requestFullSync()
                }
            }
            setStatusUnlessForce("Live update${commandType?.let { t -> " ($t)" } ?: ""}")
        }
    }

    private suspend fun handleIncomingMessageSent(parameters: Map<String, Any?>?) {
        val senderId = parameters?.get("senderId")?.toString()
            ?: parameters?.get("SenderId")?.toString()
        val groupId = parameters?.get("conversationGroupId")?.toString()
            ?: parameters?.get("ConversationGroupId")?.toString()
        val text = parameters?.get("messageText")?.toString()
            ?: parameters?.get("MessageText")?.toString()
            ?: "New message"
        val me = auth.current()?.userId
        val fromOther = !senderId.isNullOrBlank() && me != null && !senderId.equals(me, true)
        val open = _state.value.selectedContact
        // CHATS1 XOR: group open keyed by ConversationGroupId; 1:1 by partner/sender id.
        val chatOpen = when {
            open?.isGroup == true && !groupId.isNullOrBlank() ->
                open.userId.equals(groupId, true)
            open?.isGroup != true && fromOther && open != null ->
                senderId.equals(open.userId, true)
            else -> false
        }
        if (MessengerUnreadNotifyGate.shouldShowOsNotification(fromOther, chatOpen, appInForeground)) {
            val notifyKey = groupId?.takeIf { it.isNotBlank() } ?: senderId!!
            val title = _state.value.contacts.firstOrNull { it.userId.equals(notifyKey, true) }?.displayName
                ?: notifyKey
            messengerNotifier.notifyMessage(notifyKey, title, text)
        }
        val openChat = _state.value.selectedContact
        if (openChat != null) loadMessages(openChat)
        else refreshUnreadBadges()
        if (fromOther && !chatOpen) refreshUnreadBadges()
        setStatusUnlessForce("Live update (message_sent)")
    }

    private suspend fun handleMessageRead(parameters: Map<String, Any?>?) {
        // Group Soft receipts: Prefer Api auto-emits message_read with conversationGroupId —
        // refresh badges; do not invent pairwise Persist fan-out for groups.
        val groupId = parameters?.get("conversationGroupId")?.toString()
            ?: parameters?.get("ConversationGroupId")?.toString()
        if (!groupId.isNullOrBlank() && groupId.length >= 32) {
            refreshUnreadBadges()
            return
        }

        val rawIds = parameters?.get("messageIds") ?: parameters?.get("MessageIds")
        val ids = when (rawIds) {
            is Collection<*> -> rawIds.mapNotNull { it?.toString() }.filter { it.isNotBlank() }
            is Array<*> -> rawIds.mapNotNull { it?.toString() }.filter { it.isNotBlank() }
            else -> emptyList()
        }
        if (ids.isEmpty()) return
        for (id in ids) {
            runCatching { persistStatusRead(id) }
        }
        _state.update { s ->
            s.copy(
                messages = s.messages.map { m ->
                    if (m.mine && ids.any { it.equals(m.id, true) })
                        m.copy(deliveryStatus = DeliveryStatus.Read)
                    else m
                }
            )
        }
    }

    /**
     * Durable mark-read: UpdateEntity with full current values + status:read.
     * Never AddValue(status:read) alone — that wipes body/sender/receiver on the new version.
     */
    private suspend fun persistStatusRead(messageId: String) {
        val rows = api.getEntities(
            GetEntitiesRequest(
                ids = listOf(messageId),
                includeValues = true,
                take = 1
            )
        )
        val entity = rows.firstOrNull { it.id.equals(messageId, true) } ?: rows.firstOrNull() ?: return
        val current = entity.values ?: return
        if (current.isEmpty()) return
        if (MessengerReadReceiptPersist.hasStatusRead(current)) return

        val values = MessengerReadReceiptPersist.buildFullRewriteValues(current)
        api.updateEntity(
            UpdateEntityRequest(
                id = messageId,
                code = entity.code?.takeIf { it.isNotBlank() } ?: "Message",
                mainParentId = entity.mainParentId,
                values = values
            )
        )
    }

    private suspend fun markOpenChatRead(contactId: String, messages: List<MessageItem>) {
        messengerReadStore.markOpened(contactId)
        messengerNotifier.cancelForContact(contactId)
        val isGroup = _state.value.selectedContact?.let {
            it.isGroup && it.userId.equals(contactId, true)
        } == true
        val incomingIds = messages
            .filter {
                MessengerReadReceiptPersist.isIncomingEligibleForReaderPersist(
                    isFromMe = it.mine,
                    messageId = it.id
                )
            }
            .map { it.id }
            .filter { readReceiptNotified.add(it.lowercase()) }

        // Groups: Prefer Api Soft receipts (NFR-API-MGC-RR1). Prefer Api auto-emits message_read.
        if (isGroup) {
            if (incomingIds.isNotEmpty()) {
                preferApiMarkGroupRead(contactId, incomingIds)
            }
            refreshUnreadBadges()
            return
        }

        if (incomingIds.isEmpty()) {
            refreshUnreadBadges()
            return
        }
        val me = auth.current()?.userId ?: return
        // Durable mark on the reader tip — do not wait for sender handleMessageRead Persist.
        for (id in incomingIds) {
            runCatching { persistStatusRead(id) }
        }
        runCatching {
            api.sendCommand(
                SendCommandRequest(
                    commandType = "message_read",
                    targetUserId = contactId,
                    parameters = mapOf(
                        "messageIds" to incomingIds,
                        "peerId" to me
                    )
                )
            )
        }
        refreshUnreadBadges()
    }

    private suspend fun preferApiMarkGroupRead(conversationGroupId: String, messageIds: List<String>) {
        // Prefer Api Soft receipts — never invent ParentIds / pairwise fan-out.
        check(!MessengerGroupMarkReadPreferApi.isClientParentIdsMarkReadAllowed())
        val ids = MessengerGroupMarkReadPreferApi.buildBatchBody(messageIds)["messageIds"].orEmpty()
        if (ids.isEmpty()) return
        runCatching {
            api.markMessengerGroupMessagesRead(
                conversationGroupId,
                MarkMessengerGroupMessagesReadRequest(messageIds = ids)
            )
        }
    }

    private suspend fun refreshUnreadBadges() {
        val me = auth.current()?.userId ?: return
        val contacts = _state.value.contacts
        if (contacts.isEmpty()) return
        // Prod GetEntities parentIds:[MESSAGE] alone → []/miss (AT-UN-1/2).
        // 1:1: per-peer conversationUserIds; groups: Prefer Api GET …/unread.
        val counts = contacts.associate { it.userId.lowercase() to 0 }.toMutableMap()
        coroutineScope {
            val jobs = contacts.map { contact ->
                async {
                    val id = contact.userId
                    val n = if (contact.isGroup) {
                        runCatching {
                            val body = api.getMessengerGroupUnread(id).body()
                            (body?.unreadCount ?: 0).coerceAtLeast(0)
                        }.getOrElse { 0 }
                    } else {
                        val rows = runCatching {
                            api.getEntities(
                                GetEntitiesRequest(
                                    parentIds = listOf(SystemEntities.MESSAGE),
                                    includeValues = true,
                                    skip = 0,
                                    take = MessengerPeerUnread.BADGE_PAGE_TAKE,
                                    conversationUserIds =
                                        MessengerConversationScope.conversationUserIds(me, id)
                                )
                            )
                        }.getOrElse { emptyList() }
                        MessengerPeerUnread.countUnreadInPeerConversation(
                            rows,
                            me,
                            id,
                            messengerReadStore.getOpenedUtcMillis(id)
                        )
                    }
                    id.lowercase() to n
                }
            }
            for ((key, n) in jobs.awaitAll()) {
                counts[key] = n
            }
        }
        _state.update { s ->
            s.copy(
                contacts = s.contacts.map { c ->
                    c.copy(unreadCount = counts[c.userId.lowercase()] ?: 0)
                },
                selectedContact = s.selectedContact?.let { sel ->
                    sel.copy(unreadCount = counts[sel.userId.lowercase()] ?: 0)
                }
            )
        }
    }

    fun toggleSettings(show: Boolean) {
        _state.update { it.copy(showSettings = show) }
        if (show) refreshApiVersion()
    }

    fun saveSettings(settings: AppSettings) {
        settingsStore.save(settings)
        _state.update { it.copy(settings = settings) }
        refreshApiVersion()
    }

    fun refreshApiVersion() = viewModelScope.launch {
        _state.update { it.copy(apiVersionText = "Loading…") }
        val text = runCatching {
            val ver = api.getVersion()
            val raw = ver.api?.version?.substringBefore('+').orEmpty()
            when {
                raw.isBlank() -> "Unavailable"
                ver.api?.buildDate.isNullOrBlank() -> raw
                else -> "$raw (${ver.api!!.buildDate})"
            }
        }.getOrElse { "Unavailable" }
        _state.update { it.copy(apiVersionText = text) }
    }

    fun login(user: String, pass: String) = viewModelScope.launch {
        _state.update { it.copy(status = "Logging in…") }
            auth.login(user, pass)
            .onSuccess {
                _state.update { s -> s.copy(authenticated = true, login = it.login, status = "Logged in", showSettings = false) }
                loadContacts()
                viewModelScope.launch {
                    signalR.onCommand = { type, params -> handleRealtimeCommand(type, params) }
                    runCatching { signalR.start() }
                }
                viewModelScope.launch { runCatching { ensureCloudRoot() } }
                startAutoSyncInterval()
                requestFullSync()
            }
            .onFailure { e ->
                _state.update { it.copy(status = "Login failed: ${e.message}") }
            }
    }

    suspend fun registerAsync(
        email: String,
        password: String,
        lang: String = java.util.Locale.getDefault().toLanguageTag()
    ): ru.protolink.communicator.data.RegisterOutcome {
        _state.update { it.copy(status = "Creating account…") }
        val outcome = auth.register(email, password, lang).getOrElse { e ->
            _state.update { it.copy(status = "Registration failed: ${e.message}") }
            return ru.protolink.communicator.data.RegisterOutcome(
                success = false,
                error = e.message ?: "Registration failed"
            )
        }
        _state.update {
            it.copy(
                status = when {
                    !outcome.emailError.isNullOrBlank() -> "Email send failed"
                    !outcome.error.isNullOrBlank() -> outcome.error
                    outcome.success -> "Check your email"
                    else -> "Registration failed"
                }
            )
        }
        return outcome
    }

    /** Exposed for Compose messenger attachment / unfurl loads (reader's own token via Retrofit). */
    val protoLinkApi: ProtoLinkApi get() = api

    fun currentUserId(): String? = auth.current()?.userId

    fun logout() {
        stopAutoSyncInterval()
        chatPollJob?.cancel()
        chatPollJob = null
        loadMessagesJob?.cancel()
        signalR.stop()
        auth.logout()
        ru.protolink.communicator.util.MessengerThumbMemoryCache.clear()
        ru.protolink.communicator.util.MessengerUnfurlCache.clear()
        _state.update {
            it.copy(
                authenticated = false,
                login = "",
                contacts = emptyList(),
                messages = emptyList(),
                selectedContact = null,
                isChatLoading = false,
                chatLoadError = null
            )
        }
    }

    /** Settings → Account Change password (Bearer POST changePassword). */
    suspend fun changePasswordAsync(
        currentPassword: String,
        newPassword: String
    ): ru.protolink.communicator.data.ChangePasswordOutcome =
        auth.changePassword(currentPassword, newPassword)

    /** Keep private [cloudRootId] and UiState.myCloudRootId in lockstep (CBR1 path strip). */
    private fun assignCloudRootId(id: String?) {
        cloudRootId = id
        _state.update { cur ->
            if (cur.myCloudRootId == id) cur else cur.copy(myCloudRootId = id)
        }
    }

    private fun uiLang(): String = Locale.getDefault().toLanguageTag()

    /** Name-slot display name — never first value / mime-as-title (AT-UL2 / E8). */
    private fun entityDisplayName(e: EntityDto): String = EntityMeta.displayName(e)

    /** Folder/file row for Cloud list; files get mime + type-cue subtitle (AT-UL3 / AT-CE2). */
    private fun cloudChildItem(
        e: EntityDto,
        syncMetaLeafNameByRemoteId: ((String) -> String?)? = null
    ): CloudItem? {
        val name = CloudInteractiveListing.resolveRowName(e, syncMetaLeafNameByRemoteId)
        val updateMillis = ChatTime.parseMillis(e.updateTime)
        val date = ChatTime.formatListMeta(updateMillis)
        val phase = resolveCloudItemSyncPhase(e.id)
        val statusLabel = if (phase.isNotBlank()) {
            ru.protolink.communicator.sync.model.CloudItemSyncStatus.labelForPhase(phase)
        } else {
            ""
        }
        return when {
            CloudEntityClassify.isFolder(e.typeEntityId, e.code) -> {
                folderTreeCodes[e.id.lowercase()] = e.code ?: CloudCodes.CLOUD_FOLDER
                CloudItem(
                    id = e.id,
                    name = name,
                    isFolder = true,
                    typeLabel = "Folder",
                    sizeDisplay = "—",
                    dateDisplay = date,
                    updateTimeMillis = updateMillis,
                    syncPhase = phase,
                    syncStatusLabel = statusLabel
                )
            }
            CloudEntityClassify.isFile(e.typeEntityId, e.code) -> {
                val mime = EntityMeta.mimeType(e)
                val typeCue = CloudFileTypeCue.shortLabel(mime, name)
                CloudItem(
                    id = e.id,
                    name = name,
                    isFolder = false,
                    mimeType = mime,
                    subtitle = if (statusLabel.isNotBlank()) "$typeCue · $statusLabel" else typeCue,
                    typeLabel = typeCue,
                    sizeDisplay = "—",
                    dateDisplay = date,
                    updateTimeMillis = updateMillis,
                    syncPhase = phase,
                    syncStatusLabel = statusLabel
                )
            }
            else -> null
        }
    }

    private fun resolveCloudItemSyncPhase(remoteId: String): String {
        if (pendingDeleteIds.contains(CloudFolderDelete.normalizeRemoteId(remoteId))) {
            return ru.protolink.communicator.sync.model.CloudItemSyncStatus.PhasePendingDelete
        }
        val meta = runCatching { metadataStore.findByRemoteId(remoteId) }.getOrNull()
        return meta?.syncPhase.orEmpty()
    }

    private fun syncMetaLeafLookup(folderId: String): ((String) -> String?)? {
        val mapping = mappingStore.load()
            .firstOrNull { it.cloudFolderId.equals(folderId, ignoreCase = true) }
            ?: return null
        val mappingId = mapping.cloudFolderId.replace("-", "")
        val byRemote = runCatching { metadataStore.getAll(mappingId) }
            .getOrDefault(emptyList())
            .associateBy { it.remoteId.lowercase() }
        if (byRemote.isEmpty()) return null
        return { remoteId ->
            byRemote[remoteId.lowercase()]?.relativePath
                ?.let { CloudInteractiveListing.leafName(it) }
                ?.takeIf { it.isNotEmpty() }
        }
    }

    /**
     * Win ResolveListingMetaName: sync-meta leaf → mapping CloudFolderName → known UI name.
     * Used by Folders tree so CSF1 never sticks on folder-{id}. Prefer cheap mapping/list
     * slots; only probe sync-meta stores when those are empty.
     */
    private fun resolveListingMetaName(remoteId: String): String? {
        val mappings = mappingStore.load()
        val mappingName = mappings
            .firstOrNull { it.cloudFolderId.equals(remoteId, ignoreCase = true) }
            ?.cloudFolderName
        val listed = _state.value.cloudItems
            .firstOrNull { it.isFolder && it.id.equals(remoteId, ignoreCase = true) }
            ?.name
        var leaf: String? = null
        if (mappingName.isNullOrBlank() &&
            (listed.isNullOrBlank() ||
                CloudInteractiveListing.isSyntheticFolderUiLabel(remoteId, listed) ||
                CloudInteractiveListing.isUnresolvedFolderPlaceholder(remoteId, listed))
        ) {
            for (m in mappings) {
                val mappingId = m.cloudFolderId.replace("-", "")
                val meta = runCatching { metadataStore.getAll(mappingId) }
                    .getOrDefault(emptyList())
                    .firstOrNull { it.remoteId.equals(remoteId, ignoreCase = true) }
                if (meta != null) {
                    leaf = CloudInteractiveListing.leafName(meta.relativePath)
                        .takeIf { it.isNotEmpty() }
                    break
                }
            }
        }
        return CloudInteractiveListing.resolveAlternateFolderName(
            remoteId,
            leaf,
            mappingName,
            listed
        )
    }

    /**
     * CSF1: after IncludeValues hydrate, push human Names into Folders tree + breadcrumbs
     * / open-file header so residual folder-{guid} does not last.
     */
    private fun applyHydratedNamesToFolderTree(items: List<CloudItem>) {
        val human = items
            .filter { it.isFolder && it.name.isNotBlank() }
            .filter {
                !CloudInteractiveListing.isSyntheticFolderUiLabel(it.id, it.name) &&
                    !CloudInteractiveListing.isUnresolvedFolderPlaceholder(it.id, it.name)
            }
            .map { it.id to it.name.trim() }
        if (human.isEmpty()) return
        if (CloudFolderTree.applyHumanNames(folderTreeNames, folderTreeChildren, human)) {
            rebuildFolderTreeRows()
        }
        applyHydratedNamesToBreadcrumbsAndHeader(human)
    }

    private fun applyHydratedNamesToBreadcrumbsAndHeader(human: List<Pair<String, String>>) {
        val map = linkedMapOf<String, String>()
        for ((id, name) in human) {
            if (id.isBlank() || name.isBlank()) continue
            map[id] = name
        }
        if (map.isEmpty()) return
        _state.update { s ->
            var crumbsChanged = false
            val nextCrumbs = s.breadcrumb.map { crumb ->
                val n = map.entries.firstOrNull { it.key.equals(crumb.first, ignoreCase = true) }?.value
                if (n != null && n != crumb.second) {
                    crumbsChanged = true
                    crumb.first to n
                } else {
                    crumb
                }
            }
            val open = s.cloudOpenFile
            val nextOpen = if (open != null) {
                val n = map.entries.firstOrNull { it.key.equals(open.id, ignoreCase = true) }?.value
                if (n != null && n != open.name) open.copy(name = n) else open
            } else {
                open
            }
            if (!crumbsChanged && nextOpen === open) s
            else s.copy(breadcrumb = nextCrumbs, cloudOpenFile = nextOpen)
        }
    }

    private fun sortCloudListing(items: List<CloudItem>): List<CloudItem> =
        CloudInteractiveListing.dedupeById(items) { it.id }
            .sortedWith(
                CloudInteractiveListing.listingComparator(
                    isFolder = { it.isFolder },
                    updateTimeMillis = { it.updateTimeMillis },
                    name = { it.name }
                )
            )

    /** Sync-meta Soft Ready rows for a mapped folder (empty when unmapped / meta cold). */
    private fun softReadyCloudItems(folderId: String): List<CloudItem> {
        if (CloudInteractiveListing.isProvisionalLocalId(folderId)) {
            return unionStoredLeftoverLocalOnly(folderId, emptyList())
        }
        val mappings = mappingStore.load()
        val selfMap = mappings.firstOrNull {
            it.cloudFolderId.equals(folderId, ignoreCase = true)
        }
        if (selfMap != null) {
            val mappingId = selfMap.cloudFolderId.replace("-", "")
            val metaKids = runCatching { metadataStore.getAll(mappingId) }.getOrDefault(emptyList())
                .filter { !isDeletedRemoteId(it.remoteId) }
            val phaseById = metaKids.associateBy(
                { it.remoteId.replace("-", "").lowercase() },
                { it.syncPhase }
            )
            val soft = CloudInteractiveListing.buildSoftReadyRows(
                folderRemoteId = folderId,
                children = metaKids,
                maxRows = CloudInteractiveListing.MAX_ROWS
            )
            if (soft.isNotEmpty()) {
                val painted = soft
                    .filter { !isDeletedRemoteId(it.id) }
                    .map { row ->
                        val phase = phaseById[row.id.replace("-", "").lowercase()].orEmpty()
                        val pending = pendingDeleteIds.contains(
                            CloudFolderDelete.normalizeRemoteId(row.id)
                        )
                        val effectivePhase = if (pending) {
                            ru.protolink.communicator.sync.model.CloudItemSyncStatus.PhasePendingDelete
                        } else {
                            phase
                        }
                        CloudItem(
                            id = row.id,
                            name = row.name,
                            isFolder = row.isFolder,
                            typeLabel = if (row.isFolder) "Folder" else "File",
                            sizeDisplay = "—",
                            dateDisplay = ChatTime.formatListMeta(row.updateTimeMillis),
                            updateTimeMillis = row.updateTimeMillis,
                            syncPhase = effectivePhase,
                            syncStatusLabel = ru.protolink.communicator.sync.model.CloudItemSyncStatus
                                .labelForPhase(effectivePhase),
                            // ASC1: Soft Ready under a SyncMapping stays underMap (not mute Cloud).
                            presence = CloudInteractiveListing.CloudPresenceKind.CloudOnly,
                            underSyncMap = true
                        )
                    }
                // FSC1: all-deleted Soft Ready kids must fall through to CloudRoot mapping Soft Ready
                // (do not return empty and skip BuildSoftReadyRowsFromMappings).
                if (painted.isNotEmpty()) return unionStoredLeftoverLocalOnly(folderId, painted)
            }
        }
        // CloudRoot: sync-meta empty → paint mapped folders (Win BuildSoftReadyRowsFromMappings).
        // Without this, My Cloud stays 0 items + empty Folders tree while Locations strip shows maps.
        return unionStoredLeftoverLocalOnly(folderId, softReadyMappedRootCloudItems(folderId, mappings))
    }

    /**
     * FSC1 Soft Ready Soft Only: CloudRoot Soft Ready from SyncMappings with Both+underMap so
     * Folders-tree paints lasting Mapped green before Ensure* expand (AT-FSC1-2/4).
     */
    private fun softReadyMappedRootCloudItems(
        folderId: String,
        mappings: List<ru.protolink.communicator.data.CloudSyncMappingDto> = mappingStore.load()
    ): List<CloudItem> {
        val folderCode = folderTreeCodes[folderId.lowercase()]
            ?: if (folderId.equals(cloudRootId, ignoreCase = true) ||
                knownCloudRootIds.any { it.equals(folderId, ignoreCase = true) }
            ) {
                CloudCodes.CLOUD_ROOT
            } else {
                null
            }
        val fromMaps = CloudInteractiveListing.buildSoftReadyRowsFromMappings(
            folderRemoteId = folderId,
            mappings = mappings.map { it.cloudFolderId to it.cloudFolderName },
            knownCloudRootIds = knownCloudRootIds,
            maxRows = CloudInteractiveListing.MAX_ROWS,
            myCloudRootId = cloudRootId,
            folderCode = folderCode
        )
        return fromMaps
            .filter { !isDeletedRemoteId(it.id) }
            .map { row ->
                // FSC1 Soft Ready Soft Only + FTM1 complete: SyncMapping Soft Ready Soft Only
                // paints Mapped (Both). Incomplete gray is for under-map Unknown kids only.
                CloudItem(
                    id = row.id,
                    name = row.name,
                    isFolder = true,
                    typeLabel = "Folder",
                    sizeDisplay = "—",
                    dateDisplay = ChatTime.formatListMeta(row.updateTimeMillis),
                    updateTimeMillis = row.updateTimeMillis,
                    presence = CloudInteractiveListing.softReadyPresenceForMappedRoot(),
                    underSyncMap = true
                )
            }
    }

    private fun isDeletedRemoteId(id: String): Boolean =
        deletedRemoteIds.contains(CloudFolderDelete.normalizeRemoteId(id))

    /** Values-light pages only (structure-complete). Soft Ready when API empty — Win Ready paint. */
    private suspend fun loadCloudFolderChildrenLight(folderId: String): List<CloudItem> {
        // CML1: provisional local-only folder — skip GetEntities (not an Api id).
        val apiOrSoft = if (CloudInteractiveListing.isProvisionalLocalId(folderId)) {
            emptyList()
        } else {
            val metaLeaf = syncMetaLeafLookup(folderId)
            val pageSize = CloudInteractiveListing.PAGE_SIZE
            val maxPages = CloudInteractiveListing.MAX_PAGES
            val light = ArrayList<EntityDto>()
            var skip = 0
            for (page in 0 until maxPages) {
                val batch = api.getEntities(
                    GetEntitiesRequest(
                        parentIds = listOf(folderId),
                        includeValues = false,
                        skip = skip,
                        take = pageSize
                    )
                )
                if (batch.isEmpty()) break
                light.addAll(batch)
                if (batch.size < pageSize) break
                skip += pageSize
            }
            val apiItems = sortCloudListing(
                light.mapNotNull { cloudChildItem(it, metaLeaf) }
                    .filter { !isDeletedRemoteId(it.id) }
            )
            // Soft Ready when GetEntities returned empty (Win TryApplySyncMetaSoftReady).
            // AT-FPI1-5: sparse Api under CloudRoot must not wipe richer Soft Ready maps.
            val soft = softReadyCloudItems(folderId)
            val cloudRootListing = CloudRootSelection.isKnownCloudRoot(folderId, knownCloudRootIds) ||
                folderId.equals(cloudRootId, ignoreCase = true)
            CloudInteractiveListing.preferApiOrSoftReady(
                apiItems,
                soft,
                preferRicherSoftWhenApiSparse = cloudRootListing
            )
        }
        // CML1: mapped folder → local disk ∪ cloud/graph children + presence.
        val unioned = applyMappedLocalUnion(folderId, apiOrSoft).toMutableList()
        // QSN1 / QSL1: re-inject unmapped Notes roots (Api hydrate would otherwise drop them).
        appendUnmappedLocalRootItems(folderId, unioned)
        coalesceCombinedListingRows(folderId, unioned)
        return unioned
    }

    /**
     * FTD2: recover Cloud ids from listing-cache + Soft Ready when the live listing is
     * empty or disk-only so Cloud look contents agree with the Folders tree.
     */
    private fun fillMappedCloudInventoryRows(folderId: String, cloudRows: List<CloudItem>): List<CloudItem> {
        val cached = cloudListingDiskCache.tryLoad(folderId).map {
            CloudItem(
                id = it.id,
                name = if (it.isFolder) {
                    CloudInteractiveListing.sanitizeFolderUiName(it.id, it.name)
                } else {
                    it.name
                },
                isFolder = it.isFolder,
                mimeType = it.mimeType,
                updateTimeMillis = it.updateTimeUtcMillis
            )
        }
        var merged = CloudInteractiveListing.fillMissingCloudInventoryRows(
            cloudRows,
            cached,
            nameOf = { it.name },
            isFolderOf = { it.isFolder }
        )
        val soft = softReadyCloudItems(folderId)
        if (soft.isNotEmpty()) {
            merged = CloudInteractiveListing.fillMissingCloudInventoryRows(
                merged,
                soft,
                nameOf = { it.name },
                isFolderOf = { it.isFolder }
            )
        }
        return merged
    }

    /**
     * CML1: when listed folder is under a mapping, union Api/Soft Ready kids with local
     * SAF/File children (match by leaf name). Unmapped → unchanged (E8).
     */
    private suspend fun applyMappedLocalUnion(folderId: String, cloudRows: List<CloudItem>): List<CloudItem> {
        if (CloudVirtualNodes.isVirtual(folderId)) return cloudRows
        // SYN1: mapped listing paints the local DB. Do not scan SAF on navigate / Refresh.
        if (isSyn1MappedFolderNav(folderId)) return cloudRows
        val breadcrumb = _state.value.breadcrumb
        val mappings = mappingStore.load()
        // MLC1: tree-stamped mirror when breadcrumb lacks map ancestry (deep expand / provisional).
        val mirror = resolveListedFolderMirror(folderId, breadcrumb, mappings)
            ?: resolveTreeFolderMirror(folderId)?.takeIf {
                isFolderTreeParentUnderMap(folderId) ||
                    CloudInteractiveListing.isProvisionalLocalId(folderId) ||
                    isFolderSynced(folderId)
            }
        if (mirror == null) {
            // ASC1: CloudRoot / unmapped listing must not wipe SyncMapping roots to Unknown
            // (Soft Ready then defaulted mute Cloud). Annotate mapped + QSL1 Local roots.
            return cloudRows.map { row ->
                val isLocal = QuickStoreLocalRootIds.isLocalBrowseId(row.id)
                val (presence, underMap) = CloudInteractiveListing.annotateCloudRootListingPresence(
                    isMappedRoot = isFolderSynced(row.id),
                    isLocalBrowse = isLocal
                )
                row.copy(
                    presence = presence,
                    underSyncMap = underMap,
                    isLocalProvisional = false,
                    localRelativePath = null
                )
            }.also { annotated ->
                stampFolderTreePresenceFromListingItems(annotated, folderId)
            }
        }

        val localKids = listMappedLocalDiskChildren(mirror.rootUri, mirror.relativePath)

        val inventoryRows = fillMappedCloudInventoryRows(folderId, cloudRows)
        if (localKids.isEmpty() && inventoryRows.isEmpty()) return inventoryRows

        val mapRelPrefix = mirror.relativePath.replace('\\', '/').trim('/')
        // FTD1: pass id so Soft Ready/hydrate provisional+Api same-leaf twins collapse
        // before contents union (tree already dedupes via mergeMappedLocalFolderTreeKids).
        val matches = CloudInteractiveListing.mergeMappedLocalUnion(
            cloudRows = inventoryRows,
            nameOf = { it.name },
            isFolderOf = { it.isFolder },
            localChildren = localKids,
            idOf = { it.id }
        )

        return matches.mapNotNull { m ->
            when (m.presence) {
                CloudInteractiveListing.CloudPresenceKind.LocalOnly -> {
                    val local = m.local ?: return@mapNotNull null
                    val rel = if (mapRelPrefix.isEmpty()) local.leafName
                    else "$mapRelPrefix/${local.leafName}"
                    val id = CloudInteractiveListing.provisionalLocalId(rel)
                    CloudItem(
                        id = id,
                        name = local.leafName,
                        isFolder = local.isFolder,
                        typeLabel = if (local.isFolder) "Folder" else "File",
                        sizeDisplay = "—",
                        dateDisplay = "",
                        updateTimeMillis = local.lastWriteEpochMs,
                        syncPhase = ru.protolink.communicator.sync.model.CloudItemSyncStatus.PhasePendingMeta,
                        syncStatusLabel = ru.protolink.communicator.sync.model.CloudItemSyncStatus
                            .labelForPhase(
                                ru.protolink.communicator.sync.model.CloudItemSyncStatus.PhasePendingMeta
                            ),
                        presence = CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                        underSyncMap = true,
                        isLocalProvisional = true,
                        localRelativePath = rel
                    )
                }
                else -> {
                    val cloud = m.cloudRow ?: return@mapNotNull null
                    val phase = when {
                        m.presence == CloudInteractiveListing.CloudPresenceKind.Both &&
                            cloud.syncPhase.isBlank() ->
                            ru.protolink.communicator.sync.model.CloudItemSyncStatus.PhaseSynced
                        m.presence == CloudInteractiveListing.CloudPresenceKind.CloudOnly &&
                            cloud.syncPhase.isBlank() ->
                            ru.protolink.communicator.sync.model.CloudItemSyncStatus.PhasePendingMeta
                        else -> cloud.syncPhase
                    }
                    cloud.copy(
                        presence = m.presence,
                        underSyncMap = true,
                        isLocalProvisional = false,
                        syncPhase = phase,
                        syncStatusLabel = ru.protolink.communicator.sync.model.CloudItemSyncStatus
                            .labelForPhase(phase)
                    )
                }
            }
        }.let { sortCloudListing(it) }.also { result ->
            // UAM1/CTV1: feed contents presence + LocalOnly file-debt into Folders-tree caches.
            stampFolderTreePresenceFromListingItems(result, folderId)
        }
    }

    /**
     * Resolve SAF/file mirror for the *listed* Cloud folder (Win TryGetSyncedMirror).
     * Null when unmapped — E8 browse stays Api-only.
     */
    private fun resolveListedFolderMirror(
        folderId: String,
        breadcrumb: List<Pair<String, String>>,
        mappings: List<CloudSyncMappingDto>
    ): CloudFolderDelete.MirrorTarget? {
        val mappedRoot = mappings.firstOrNull {
            it.cloudFolderId.equals(folderId, ignoreCase = true) && it.localPath.isNotBlank()
        }
        if (mappedRoot != null) {
            return CloudFolderDelete.MirrorTarget(
                rootUri = mappedRoot.localPath,
                relativePath = "",
                isMappedRoot = true
            )
        }

        var mapIndex = -1
        var mapping: CloudSyncMappingDto? = null
        for (i in breadcrumb.indices.reversed()) {
            val id = breadcrumb[i].first
            val m = mappings.firstOrNull {
                it.cloudFolderId.equals(id, ignoreCase = true) && it.localPath.isNotBlank()
            }
            if (m != null) {
                mapping = m
                mapIndex = i
                break
            }
        }
        if (mapping == null) return null

        val folderIndex = breadcrumb.indexOfFirst { it.first.equals(folderId, ignoreCase = true) }
        if (folderIndex < 0 || folderIndex < mapIndex) return null
        val segments = ArrayList<String>()
        for (j in (mapIndex + 1)..folderIndex) {
            segments.add(breadcrumb[j].second)
        }
        return CloudFolderDelete.MirrorTarget(
            rootUri = mapping.localPath,
            relativePath = segments.joinToString("/").trim('/'),
            isMappedRoot = false
        )
    }

    /**
     * Soft IncludeValues after Ready paint (Win HydrateListingValuesAsync). Never blanks a
     * Ready listing; merge by id so a shorter hydrate page cannot drop structural folders.
     * [lightItems] is the Ready paint for this folder — never merge against stale hub chrome
     * still sitting in state (CLOUD_BROWSE_HUB_CHROME_INSTEAD_OF_MAP_KIDS).
     */
    private fun hydrateCloudListingAsync(
        folderId: String,
        loadGen: Int,
        lightItems: List<CloudItem>
    ) {
        // CML1: provisional local-only browse has no Api Values page.
        if (CloudInteractiveListing.isProvisionalLocalId(folderId)) return
        val hydrateGen = listingHydrateGeneration.incrementAndGet()
        viewModelScope.launch {
            runCatching {
                val metaLeaf = syncMetaLeafLookup(folderId)
                val pageSize = CloudInteractiveListing.PAGE_SIZE
                val maxPages = CloudInteractiveListing.MAX_PAGES
                val hydrated = ArrayList<EntityDto>()
                var skip = 0
                for (page in 0 until maxPages) {
                    if (!CloudInteractiveListing.shouldApplyListingResult(
                            loadGen,
                            listingLoadGeneration.get(),
                            currentFolderId,
                            folderId
                        )
                    ) {
                        return@runCatching
                    }
                    if (hydrateGen != listingHydrateGeneration.get()) return@runCatching
                    val batch = api.getEntities(
                        GetEntitiesRequest(
                            parentIds = listOf(folderId),
                            includeValues = true,
                            skip = skip,
                            take = pageSize
                        )
                    )
                    if (batch.isEmpty()) break
                    hydrated.addAll(batch)
                    if (batch.size < pageSize) break
                    skip += pageSize
                }
                if (hydrated.isEmpty()) return@runCatching
                if (hydrateGen != listingHydrateGeneration.get()) return@runCatching
                if (!CloudInteractiveListing.shouldApplyListingResult(
                        loadGen,
                        listingLoadGeneration.get(),
                        currentFolderId,
                        folderId
                    )
                ) {
                    return@runCatching
                }
                val hydratedItems = hydrated.mapNotNull { cloudChildItem(it, metaLeaf) }
                if (hydratedItems.isEmpty()) return@runCatching
                // Stale hub chrome must not union into mapped kids (My Cloud/Photos are
                // non-virtual ids — strip-virtual alone is not enough).
                val lightForMerge =
                    if (CloudInteractiveListing.looksLikeHubChromeListing(
                            lightItems.map { it.id },
                            CloudVirtualNodes::isVirtual
                        )
                    ) {
                        emptyList()
                    } else {
                        CloudInteractiveListing.withoutVirtualHubRows(
                            lightItems,
                            id = { it.id },
                            isVirtual = CloudVirtualNodes::isVirtual
                        )
                    }
                val merged = sortCloudListing(
                    applyMappedLocalUnion(
                        folderId,
                        CloudInteractiveListing.mergeHydrateUnionById(
                            light = lightForMerge,
                            hydrated = hydratedItems,
                            id = { it.id },
                            merge = { lightRow: CloudItem, hydratedRow: CloudItem ->
                                // Keep CML1 presence / UAM1 under-map from Ready paint.
                                hydratedRow.copy(
                                    presence = lightRow.presence,
                                    underSyncMap = lightRow.underSyncMap,
                                    isLocalProvisional = lightRow.isLocalProvisional,
                                    localRelativePath = lightRow.localRelativePath
                                )
                            }
                        )
                    )
                )
                val painted = merged.toMutableList()
                appendUnmappedLocalRootItems(folderId, painted)
                coalesceCombinedListingRows(folderId, painted)
                _state.update { it.copy(cloudItems = painted) }
                applyHydratedNamesToFolderTree(painted)
                persistCloudListingDiskAsap(folderId, painted)
                Log.i("ProtoLinkCloud", "listing hydrate id=$folderId count=${painted.size}")
            }.onFailure { e ->
                Log.w("ProtoLinkCloud", "values hydrate soft-fail id=$folderId: ${e.message}")
            }
        }
    }

    /**
     * Win BeginFolderListingLoad + Soft Ready on folder change: paint last-good disk cache
     * when present (#comm-win-sick-connection); else Soft Ready / clear hub chrome so mapped
     * browse never lasts hub siblings as kids while GetEntities is in flight.
     */
    private suspend fun beginFolderListingLoad(folderId: String) {
        if (CloudVirtualNodes.isVirtual(folderId)) {
            _state.update { it.copy(cloudItems = emptyList()) }
            return
        }
        val fromDisk = cloudListingDiskCache.tryLoad(folderId)
        if (PreferOnlineUiCache.shouldPaintCacheBeforeOnline(fromDisk.isNotEmpty())) {
            val cachedItems = sortCloudListing(
                fromDisk.map {
                    // CSF1: old disk cache may still hold folder-{guid}; never lasting-paint it.
                    val name = if (it.isFolder) {
                        CloudInteractiveListing.sanitizeFolderUiName(it.id, it.name)
                    } else {
                        it.name
                    }
                    val provisional = it.isLocalProvisional ||
                        CloudInteractiveListing.isProvisionalLocalId(it.id)
                    CloudItem(
                        id = it.id,
                        name = name,
                        isFolder = it.isFolder,
                        mimeType = it.mimeType,
                        updateTimeMillis = it.updateTimeUtcMillis,
                        presence = parseFxc1Presence(it.presence)
                            ?: if (provisional) {
                                CloudInteractiveListing.CloudPresenceKind.LocalOnly
                            } else {
                                CloudInteractiveListing.CloudPresenceKind.Unknown
                            },
                        underSyncMap = provisional,
                        isLocalProvisional = provisional,
                        localRelativePath = it.localRelativePath
                    )
                }
            )
            // CML1: disk cache rows default Unknown — union so Local/Cloud looks keep mapped kids.
            val painted = unionStoredLeftoverLocalOnly(
                folderId,
                applyMappedLocalUnion(folderId, cachedItems)
            ).toMutableList()
            // QSN1: Notes roots on disk Soft Ready paint before GetEntities.
            appendUnmappedLocalRootItems(folderId, painted)
            coalesceCombinedListingRows(folderId, painted)
            _state.update { it.copy(cloudItems = painted) }
            Log.i(
                "ProtoLinkCloud",
                "listing disk paint navigate id=$folderId count=${painted.size}"
            )
            // CTS1: seed Folders tree ASAP from disk paint (Win TryPaintFolderTreeAsap).
            tryPaintFolderTreeAsap()
            return
        }
        val soft = unionStoredLeftoverLocalOnly(folderId, softReadyCloudItems(folderId)).toMutableList()
        // QSN1: Notes roots on Soft Ready paint before GetEntities / status.
        appendUnmappedLocalRootItems(folderId, soft)
        coalesceCombinedListingRows(folderId, soft)
        if (PreferOnlineUiCache.shouldClearChromeForLoad(soft.isNotEmpty())) {
            _state.update { it.copy(cloudItems = emptyList()) }
        } else {
            _state.update { it.copy(cloudItems = soft) }
        }
        if (soft.isNotEmpty()) {
            Log.i(
                "ProtoLinkCloud",
                "listing Soft Ready navigate id=$folderId count=${soft.size}"
            )
        }
        // CTS1: Soft Ready / mappings → Folders tree before GetEntities (AT-CTV1 Android).
        tryPaintFolderTreeAsap()
    }

    private fun persistCloudListingDiskAsap(folderId: String, items: List<CloudItem>) {
        if (CloudVirtualNodes.isVirtual(folderId)) return
        if (!PreferOnlineUiCache.shouldWriteCacheAsap(onlineFetchSucceeded = true)) return
        // Write even empty listings (Win CloudListingDiskCache.SaveAsap parity) so
        // filesDir/cloud-listing-cache exists after online Cloud load — 1.0.92 skipped empty LastOpen.
        // FXC1: listing persist keeps stored provisional LocalOnly records.
        cloudListingDiskCache.saveAsap(
            folderId,
            items
                .filter {
                    FolderTreeExpandCollapseRefreshLocalFxc1.shouldPersistListingItem(
                        it.isVirtualEntry,
                        QuickStoreLocalRootIds.isLocalBrowseId(it.id)
                    )
                }
                .map {
                    CloudListingDiskCache.CachedListingItem(
                        id = it.id,
                        name = it.name,
                        isFolder = it.isFolder,
                        mimeType = it.mimeType,
                        updateTimeUtcMillis = it.updateTimeMillis,
                        presence = it.presence.name,
                        isLocalProvisional = it.isLocalProvisional,
                        localRelativePath = it.localRelativePath
                    )
                }
        )
    }

    /**
     * Hub is virtual (no disk key). After online Cloud paint, ASAP-fetch My Cloud root so
     * sick boots have a real listing payload under cloud-listing-cache.
     */
    private fun warmCacheMyCloudRootAsap(excludeFolderId: String? = null) {
        val rootId = cloudRootId ?: return
        if (excludeFolderId != null && rootId.equals(excludeFolderId, ignoreCase = true)) return
        viewModelScope.launch {
            runCatching {
                val items = loadCloudFolderChildrenLight(rootId)
                persistCloudListingDiskAsap(rootId, items)
                Log.i("ProtoLinkCloud", "My Cloud root ASAP cache count=${items.size}")
            }.onFailure { e ->
                Log.w("ProtoLinkCloud", "My Cloud root ASAP cache soft-fail: ${e.message}")
            }
        }
    }

    /** Full light+hydrate for callers that need a snapshot (entity open / breadcrumb restore). */
    private suspend fun loadCloudFolderChildren(folderId: String): List<CloudItem> {
        var items = loadCloudFolderChildrenLight(folderId)
        if (CloudInteractiveListing.isProvisionalLocalId(folderId)) return items
        runCatching {
            val metaLeaf = syncMetaLeafLookup(folderId)
            val pageSize = CloudInteractiveListing.PAGE_SIZE
            val maxPages = CloudInteractiveListing.MAX_PAGES
            val hydrated = ArrayList<EntityDto>()
            var skip = 0
            for (page in 0 until maxPages) {
                val batch = api.getEntities(
                    GetEntitiesRequest(
                        parentIds = listOf(folderId),
                        includeValues = true,
                        skip = skip,
                        take = pageSize
                    )
                )
                if (batch.isEmpty()) break
                hydrated.addAll(batch)
                if (batch.size < pageSize) break
                skip += pageSize
            }
            if (hydrated.isNotEmpty()) {
                val hydratedItems = hydrated.mapNotNull { cloudChildItem(it, metaLeaf) }
                items = sortCloudListing(
                    applyMappedLocalUnion(
                        folderId,
                        CloudInteractiveListing.mergeHydrateUnionById(
                            light = items,
                            hydrated = hydratedItems,
                            id = { it.id },
                            merge = { lightRow: CloudItem, hydratedRow: CloudItem ->
                                hydratedRow.copy(
                                    presence = lightRow.presence,
                                    underSyncMap = lightRow.underSyncMap,
                                    isLocalProvisional = lightRow.isLocalProvisional,
                                    localRelativePath = lightRow.localRelativePath
                                )
                            }
                        )
                    )
                )
            }
        }.onFailure { e ->
            Log.w("ProtoLinkCloud", "values hydrate soft-fail id=$folderId: ${e.message}")
        }
        val painted = items.toMutableList()
        appendUnmappedLocalRootItems(folderId, painted)
        coalesceCombinedListingRows(folderId, painted)
        return painted
    }

    /**
     * LCO2: switch Folders look; reprojects tree from cached presence (contents filter in UI).
     */
    fun setFolderLookMode(mode: FolderLookMode) {
        if (_state.value.folderLookMode == mode) return
        _state.update { it.copy(folderLookMode = mode) }
        rebuildFolderTreeRows()
    }

    /** LCO2/FTD2: contents look Presence agrees with Folders-tree cache when listing is Unknown. */
    fun lookPresenceForItem(item: CloudItem): CloudInteractiveListing.CloudPresenceKind {
        var tree = folderTreePresence.entries
            .firstOrNull { it.key.equals(item.id, ignoreCase = true) }
            ?.value
        var cloudInventoryId = item.id.isNotBlank() &&
            !CloudInteractiveListing.isProvisionalLocalId(item.id) &&
            !QuickStoreLocalRootIds.isLocalBrowseId(item.id)
        val listed = currentFolderId
        if ((!cloudInventoryId || tree == null) && !listed.isNullOrBlank()) {
            val match = folderTreeChildren.entries
                .firstOrNull { it.key.equals(listed, ignoreCase = true) }
                ?.value
                ?.firstOrNull { it.name.equals(item.name, ignoreCase = true) }
            if (match != null) {
                if (tree == null) {
                    tree = folderTreePresence.entries
                        .firstOrNull { it.key.equals(match.id, ignoreCase = true) }
                        ?.value
                }
                if (!cloudInventoryId &&
                    match.id.isNotBlank() &&
                    !CloudInteractiveListing.isProvisionalLocalId(match.id) &&
                    !QuickStoreLocalRootIds.isLocalBrowseId(match.id)
                ) {
                    cloudInventoryId = true
                }
            }
        }
        return CloudLookFilter.resolveMappedLookPresence(item.presence, tree, cloudInventoryId)
    }

    /**
     * FTD2: cold Quick store must paint Folders tree + Local/Cloud/Combined looks without
     * requiring open+Back. Seed mapped roots when chrome is still empty.
     */
    fun ensureQuickStoreFolderTree() {
        viewModelScope.launch {
            // LDS1 AT-LDS1-2: cold QS paints LastOpen listing-cache before CloudRoot GetEntities.
            // Only when no real folder is listed yet — later size changes must not yank nav back.
            // FXC1: Refresh listing-size change must not yank LastOpen or CloudRoot resolve.
            if (!FolderTreeExpandCollapseRefreshLocalFxc1.shouldSkipQuickStoreNavYank(
                    currentFolderId,
                    CloudVirtualNodes.isVirtual(currentFolderId.orEmpty())
                )
            ) {
                if (currentFolderId.isNullOrBlank() ||
                    CloudVirtualNodes.isVirtual(currentFolderId.orEmpty())
                ) {
                    tryOpenLastOpenFromListingDisk()
                }
                if (cloudRootId.isNullOrBlank()) {
                    runCatching { ensureCloudRoot() }
                }
            }
            var listed = currentFolderId
            if (listed.isNullOrBlank() || CloudVirtualNodes.isVirtual(listed)) {
                // FTD2: openMyCloud sets currentFolderId then loads async — do not return
                // before seeding, or cold QS hub stays chips-only until open+Back.
                openMyCloud()
                listed = currentFolderId
            }
            if (listed.isNullOrBlank() || CloudVirtualNodes.isVirtual(listed)) return@launch
            val my = cloudRootId
            if (!my.isNullOrBlank()) {
                folderTreeCodes[my.lowercase()] = CloudCodes.CLOUD_ROOT
                folderTreeRootId = my
                folderTreeExpanded.add(my)
            }
            tryPaintFolderTreeAsap()
            val maps = mappingStore.load()
            val visibleIds = _state.value.cloudFolderTree.map { it.id }
            if (!CloudFolderTree.shouldSeedFolderTreeAsap(visibleIds)) {
                val paintedRoot = cloudRootId ?: folderTreeRootId
                if (!paintedRoot.isNullOrBlank() && maps.isNotEmpty()) {
                    softReadyMergeMappedRootsIntoExistingTree(paintedRoot, maps)
                }
                return@launch
            }
            val root = cloudRootId ?: folderTreeRootId ?: return@launch
            if (maps.isEmpty()) return@launch
            folderTreeCodes[root.lowercase()] = CloudCodes.CLOUD_ROOT
            var forced = softReadyMappedRootCloudItems(root, maps)
            if (forced.isEmpty()) {
                forced = maps
                    .filter { it.cloudFolderId.isNotBlank() && !it.cloudFolderId.equals(root, ignoreCase = true) }
                    .map { m ->
                        CloudItem(
                            id = m.cloudFolderId,
                            name = m.cloudFolderName.ifBlank { m.cloudFolderId.take(8) },
                            isFolder = true,
                            presence = CloudInteractiveListing.softReadyPresenceForMappedRoot(),
                            underSyncMap = true
                        )
                    }
            }
            if (forced.isEmpty()) return@launch
            seedFolderTreeFromSoftReadyItems(listed, forced)
            if (_state.value.cloudFolderTree.isEmpty()) {
                applyFolderTreeSeedNodes(
                    root,
                    mergeUnmappedLocalRootTreeNodes(
                        root,
                        CloudFolderTree.buildFolderNodesFromListingRows(
                            forced
                                .filter { !CloudVirtualNodes.isVirtual(it.id) }
                                .map { Triple(it.id, it.name, it.isFolder) }
                        )
                    )
                )
            }
        }
    }

    private suspend fun applyCloudListingItems(items: List<CloudItem>, statusAfterLoad: String?) {
        _state.update { cur ->
            val proposed = CloudListingStatus.afterReload(statusAfterLoad)
            val status = ForceStatusGuard.statusOrNull(
                forceRunning = cur.forceRunning,
                forcePreferred = SyncFlight.forcePreferred.get(),
                proposed = proposed,
                // Live 1.0.99: do not clobber Syncing… with Cloud loaded (three-way Sync idle-ish).
                syncing = cur.syncing
            ) ?: cur.status
            // Keep full CML1 union in state; Compose contents pane projects by folderLookMode.
            cur.copy(cloudItems = items, status = status)
        }
        // CTS1/CTV1: Soft Ready / Ready listing → seed Folders tree while empty/Loading-only.
        val listed = currentFolderId
        if (!listed.isNullOrBlank() && !CloudVirtualNodes.isVirtual(listed)) {
            seedFolderTreeFromSoftReadyItems(listed, items)
            if (_state.value.cloudFolderTree.isEmpty()) {
                tryPaintFolderTreeAsap()
            }
            if (_state.value.cloudFolderTree.isEmpty()) {
                ensureQuickStoreFolderTree()
            }
        }
        refreshQuickStoreNotesPane()
    }

    /**
     * QS1 / AT-QS1-4: recompute Notes pane visibility from the open folder's SAF mirror
     * (NFR-SYNC-1 soft-miss → hide Notes). Opens/clears the embedded editor as needed.
     */
    fun refreshQuickStoreNotesPane() {
        viewModelScope.launch {
            refreshQuickStoreNotesPaneSuspend()
        }
    }

    private suspend fun refreshQuickStoreNotesPaneSuspend() {
        val s = _state.value
        val open = s.cloudOpenFile
        val folderId = when {
            open?.parentFolderId?.isNotBlank() == true -> open.parentFolderId
            else -> currentFolderId
        }
        if (folderId.isNullOrBlank() || CloudVirtualNodes.isVirtual(folderId)) {
            applyQuickStoreNotesHidden()
            return
        }
        // QSL1: unmapped local-only browse uses SAF tree directly (no SyncMappings mirror).
        val qslRef = localOnlyBrowseById[folderId]
        val mirrorRootUri: String
        val mirrorRel: String
        val folderDocId: String
        if (qslRef != null) {
            mirrorRootUri = qslRef.treeUri
            mirrorRel = ""
            val treeUriQ = Uri.parse(qslRef.treeUri)
            folderDocId = qslRef.documentId
                ?: runCatching { DocumentsContract.getTreeDocumentId(treeUriQ) }.getOrNull()
                ?: run {
                    applyQuickStoreNotesHidden()
                    return
                }
        } else {
            val mirror = resolveListedFolderMirror(folderId, s.breadcrumb, mappingStore.load())
            if (mirror == null || mirror.rootUri.isBlank()) {
                applyQuickStoreNotesHidden()
                return
            }
            mirrorRootUri = mirror.rootUri
            mirrorRel = mirror.relativePath
            val treeUriM = Uri.parse(mirror.rootUri)
            folderDocId = runCatching {
                if (mirror.relativePath.isBlank()) {
                    DocumentsContract.getTreeDocumentId(treeUriM)
                } else {
                    NotesTreeBuilder.folderDocumentId(treeUriM, mirror.relativePath)
                }
            }.getOrNull() ?: run {
                applyQuickStoreNotesHidden()
                return
            }
        }
        val treeUri = Uri.parse(mirrorRootUri)
        if (folderDocId.isBlank()) {
            applyQuickStoreNotesHidden()
            return
        }
        val (hasIndex, children) = withContext(Dispatchers.IO) {
            try {
                val entries = SafTreeLister.listChildren(appContext, treeUri, folderDocId)
                val index = SafTreeLister.findIndexHtml(entries)?.uri
                    ?: SafTreeLister.findIndexHtmlByGuess(appContext, treeUri, folderDocId)
                val kids = entries.map { e ->
                    val childHasIndex = if (e.isDirectory) {
                        SafTreeLister.resolveIndexHtml(appContext, treeUri, e.documentId) != null
                    } else {
                        false
                    }
                    QuickStoreNotesChild(
                        name = e.name,
                        isDirectory = e.isDirectory,
                        hasIndex = childHasIndex
                    )
                }
                (index != null) to kids
            } catch (e: Exception) {
                Log.w("ProtoLinkNotes", "QS1 pane soft-fail for $folderDocId: ${e.message}")
                false to emptyList()
            }
        }
        val mode = QuickStoreNotesPaneVisibility.decide(hasIndex, children)
        _state.update {
            it.copy(
                quickStoreNotesMode = mode,
                quickStoreNotesTreeUri = if (QuickStoreNotesPaneVisibility.showNotesPane(mode)) {
                    mirrorRootUri
                } else {
                    null
                }
            )
        }
        if (QuickStoreNotesPaneVisibility.showNotesPane(mode)) {
            val folderName = s.breadcrumb.lastOrNull { it.first.equals(folderId, ignoreCase = true) }?.second
                ?: open?.name
                ?: "Note"
            openQuickStoreNotesFolder(
                treeUriStr = mirrorRootUri,
                relativePath = mirrorRel,
                folderName = folderName,
                safDocumentId = folderDocId
            )
        } else if (s.quickStoreNotesTreeUri != null) {
            clearSelectedNote()
        }
    }

    private fun applyQuickStoreNotesHidden() {
        val hadQs = _state.value.quickStoreNotesTreeUri != null ||
            _state.value.quickStoreNotesMode != QuickStoreNotesPaneMode.HideNotes
        _state.update {
            it.copy(
                quickStoreNotesMode = QuickStoreNotesPaneMode.HideNotes,
                quickStoreNotesTreeUri = null
            )
        }
        if (hadQs) {
            clearSelectedNote()
        }
    }

    /**
     * QS1: open Notes editor for a mapped SAF folder that has index.html (Cloud host pane).
     * Does not require NotesRootSettings — uses [treeUriStr] for resolve/save/siblings.
     */
    private suspend fun openQuickStoreNotesFolder(
        treeUriStr: String,
        relativePath: String,
        folderName: String,
        safDocumentId: String
    ) {
        val treeUri = Uri.parse(treeUriStr)
        val cur = _state.value
        if (cur.quickStoreNotesTreeUri.equals(treeUriStr, ignoreCase = true) &&
            cur.selectedNoteSafDocumentId.equals(safDocumentId, ignoreCase = true) &&
            !cur.selectedNoteIndexUri.isNullOrBlank()
        ) {
            return
        }
        try {
            val (indexUri, html) = withContext(Dispatchers.IO) {
                var index = SafTreeLister.resolveIndexHtml(appContext, treeUri, safDocumentId)
                var text = index?.let { NotesTreeBuilder.readUtf8(appContext, it) }.orEmpty()
                if (index == null) {
                    val empty = "<p><br></p>"
                    index = NotesTreeBuilder.ensureIndexHtml(
                        appContext,
                        treeUri,
                        safDocumentId,
                        empty
                    )
                    text = empty
                }
                index to text
            }
            val body = html.ifBlank { "<p><br></p>" }
            _state.update {
                it.copy(
                    selectedNotePath = folderName,
                    selectedNoteRelativePath = relativePath,
                    selectedNoteDocumentId = safDocumentId,
                    selectedNoteSafDocumentId = safDocumentId,
                    selectedNoteIndexUri = indexUri?.toString(),
                    notesContent = body,
                    notesDirty = false,
                    notesReloadPrompt = false,
                    quickStoreNotesTreeUri = treeUriStr
                )
            }
            refreshNotesSiblingFilesSuspend(
                safDocumentId = safDocumentId,
                relativePath = relativePath
            )
            if (indexUri != null) {
                notesDiskFingerprint = ContentHashUtil.sha256Hex(body.toByteArray(Charsets.UTF_8))
                startNotesDiskPoller()
            } else {
                stopNotesDiskPoller()
            }
        } catch (e: Exception) {
            Log.e("ProtoLinkNotes", "QS1 open failed $folderName", e)
            applyQuickStoreNotesHidden()
        }
    }

    suspend fun ensureCloudRoot() {
        val userId = auth.current()?.userId ?: return
        // LDS1 / Win CTS1: paint LastOpen listing-cache before CloudRoot GetEntities.
        tryOpenLastOpenFromListingDisk()
        val id = resolveCanonicalCloudRootId(userId) ?: return
        assignCloudRootId(id)
        folderTreeCodes[id.lowercase()] = CloudCodes.CLOUD_ROOT
        openMyCloud()
    }

    /**
     * LDS1 AT-LDS1-2: open LastOpen from listing-cache without awaiting CloudRoot resolve.
     * Does not crown LastOpen as canonical My Cloud (Win CTS1 / AT-MAP-2).
     */
    private suspend fun tryOpenLastOpenFromListingDisk(): Boolean {
        val lastOpen = settingsStore.load().lastOpenCloudEntityId?.trim().orEmpty()
        if (lastOpen.isBlank() || CloudVirtualNodes.isVirtual(lastOpen)) return false
        val cached = cloudListingDiskCache.tryLoad(lastOpen)
        if (!cloudListingDiskCache.hasSavedListing(lastOpen) ||
            !PreferOnlineUiCache.shouldOpenLastOpenFromListingDisk(cached.isNotEmpty()) ||
            !UiLocalDbSyncLds1.shouldOpenLastOpenFromListingDiskBeforeCloudRootResolve(
                listingCacheHasKids = cached.isNotEmpty()
            )
        ) {
            return false
        }
        val lang = uiLang()
        currentFolderId = lastOpen
        clearCloudFileOpen()
        folderTreeRootId = lastOpen
        folderTreeExpanded.add(lastOpen)
        folderTreeNames.putIfAbsent(lastOpen, ShareSheetCloudStrings.myCloud(lang))
        _state.update {
            it.copy(
                breadcrumb = CloudBrowseRoot.myCloudCrumb(
                    lastOpen,
                    ShareSheetCloudStrings.myCloud(lang)
                )
            )
        }
        loadCloudFolder(lastOpen)
        val leftoverPainted = unionStoredLeftoverLocalOnly(lastOpen, _state.value.cloudItems)
        if (leftoverPainted.size != _state.value.cloudItems.size) {
            _state.update { it.copy(cloudItems = leftoverPainted) }
        }
        tryPaintFolderTreeAsap()
        Log.i(
            "ProtoLinkCloud",
            "LastOpen listing-disk paint id=$lastOpen count=${cached.size}"
        )
        return true
    }

    /**
     * E9f: cold open = My Cloud (never HubId / buildHubListing as start).
     * Name kept for soft-land call sites (Photos host, etc.).
     */
    fun openCloudHub() = openMyCloud()

    /** E9f: open canonical My Cloud CloudRoot — real children + Folders tree. */
    fun openMyCloud() {
        val lang = uiLang()
        val root = CloudBrowseRoot.coldOpenFolderId(cloudRootId) ?: return
        val name = ShareSheetCloudStrings.myCloud(lang)
        currentFolderId = root
        clearCloudFileOpen()
        // CTD1: keep last-good Folders chrome through Soft Ready/Sync refresh — do not blank
        // cloudFolderTree here (E9d collapse mid-load). Virtual Locations still clear below.
        _state.update {
            it.copy(breadcrumb = CloudBrowseRoot.myCloudCrumb(root, name))
        }
        loadCloudFolder(root)
    }

    // CFC1/QSC1: Locations chrome (openSharedWithMe/ByMe/Recent) deleted — virtual listing
    // helpers remain private for Leave → SWM return and deep-link restore paths.

    private fun openVirtualLocation(
        virtualId: String,
        name: String,
        statusAfterLoad: String? = null
    ) {
        clearCloudFileOpen()
        _state.update {
            it.copy(
                breadcrumb = CloudBrowseRoot.virtualLocationCrumb(virtualId, name),
                cloudFolderTree = emptyList()
            )
        }
        loadCloudFolder(virtualId, statusAfterLoad = statusAfterLoad)
    }

    fun loadCloudFolder(folderId: String, statusAfterLoad: String? = null) = viewModelScope.launch {
        val previousFolderId = currentFolderId
        val folderChanged = previousFolderId == null ||
            !previousFolderId.equals(folderId, ignoreCase = true)
        val loadGen = listingLoadGeneration.incrementAndGet()
        // Supersede any in-flight values hydrate so Refresh cannot stack IncludeValues Take.
        listingHydrateGeneration.incrementAndGet()
        fxc1RefreshPaintActive = false
        currentFolderId = folderId
        clearCloudFileOpen()
        // FVS1: list/open → expand ancestors so Folders tree can select the same folder (AT-FVS1-1/2).
        expandAncestorsForSelectedReveal(folderId)
        // Win BeginFolderListingLoad: clear hub chrome before await so mapped kids never last hub rows
        // (CLOUD_BROWSE_HUB_CHROME_INSTEAD_OF_MAP_KIDS). Same-folder Refresh keeps current paint.
        if (folderChanged) {
            beginFolderListingLoad(folderId)
        }
        // Force must not gate browse (vision #cloud-unmapped-list / #cloud-folder-responsiveness).
        // Live 1.0.57 FATAL was uncaught HttpException on Main — keep soft-fail catch below; never skip GetEntities.
        val lang = uiLang()
        try {
            if (folderId.equals(CloudVirtualNodes.HUB_ID, ignoreCase = true) &&
                PhotosLibrary.isSurfaceEnabled()
            ) {
                ensurePhotosLibraryId()
            }
            // SYN1: mapped name-open / breadcrumb / Back paint from the local DB only.
            if (isSyn1MappedFolderNav(folderId)) {
                paintMappedFolderFromLocalDb()
                return@launch
            }
            // LDS1 AT-LDS1-2: when listing-cache / sync meta already knows the folder,
            // paint that store and do not await GetEntities on the click/nav path.
            if (!CloudVirtualNodes.isVirtual(folderId) &&
                tryCompleteStoreFirstNav(folderId, loadGen, statusAfterLoad)
            ) {
                return@launch
            }
            // Win-parity: Ready paint from values-light (or Soft Ready) BEFORE IncludeValues hydrate
            // + folder tree — hydrate must not block first paint under sync GetEntities flood
            // (CLOUD_BROWSE_EMPTY_DESPITE_API_KIDS / Win 1.0.93 STUCK_LISTING).
            val rawItems = when {
                folderId.equals(CloudVirtualNodes.HUB_ID, ignoreCase = true) -> buildHubListing(lang)
                folderId.equals(CloudVirtualNodes.SHARED_WITH_ME_ID, ignoreCase = true) ->
                    loadSharedWithMeListing(lang)
                folderId.equals(CloudVirtualNodes.SHARED_BY_ME_ID, ignoreCase = true) ->
                    loadSharedByMeListing(lang)
                folderId.equals(CloudVirtualNodes.RECENT_ID, ignoreCase = true) ->
                    loadRecentListing()
                else -> loadCloudFolderChildrenLight(folderId)
            }
            // Real CloudFolder: strip any leaked virtual hub siblings before paint.
            val items = if (CloudVirtualNodes.isVirtual(folderId)) {
                rawItems
            } else {
                CloudInteractiveListing.withoutVirtualHubRows(
                    rawItems,
                    id = { it.id },
                    isVirtual = CloudVirtualNodes::isVirtual
                )
            }
            if (!CloudInteractiveListing.shouldApplyListingResult(
                    loadGen,
                    listingLoadGeneration.get(),
                    currentFolderId,
                    folderId
                )
            ) {
                return@launch
            }
            // Browse stays live during Force (1.0.60) — but never clobber Force banner with
            // "Cloud loaded" (live 1.0.73 FORCE_NO_PROGRESS: Download all disabled + Cloud loaded).
            applyCloudListingItems(items, statusAfterLoad)
            persistCloudListingDiskAsap(folderId, items)
            // Virtual hub never writes its own key — warm My Cloud root so cache dir+payload exist.
            warmCacheMyCloudRootAsap(excludeFolderId = folderId)
            Log.i("ProtoLinkCloud", "listing Ready id=$folderId count=${items.size} gen=$loadGen")
            // Empty/sparse known CloudRoot while duplicates exist → re-resolve richer My Cloud
            // (CLOUD_LISTING_DIVERGE_FOLDER_SET / AT-FPI1-5: sticky qfr1childtest twin vs healthy).
            // Gate on low Ready count so healthy My Cloud does not re-probe roots every paint.
            // Heal ignores LastOpen preferred — tip 1.2.16 re-resolve with LastOpen still returned
            // the same sparse twin when healthy probe was omitted (missing count treated as 0).
            if (!CloudVirtualNodes.isVirtual(folderId) &&
                items.size <= CloudRootSelection.SPARSE_CLOUD_ROOT_CHILD_MAX &&
                CloudRootSelection.isKnownCloudRoot(folderId, knownCloudRootIds)
            ) {
                val userId = auth.current()?.userId
                if (!userId.isNullOrBlank()) {
                    val healed = runCatching {
                        resolveCanonicalCloudRootId(userId, ignoreLastOpenPreferred = true)
                    }.getOrNull()
                    if (healed != null &&
                        CloudRootSelection.shouldHealEmptyCloudRootListing(
                            listedFolderId = folderId,
                            listedItemCount = items.size,
                            knownCloudRootIds = knownCloudRootIds,
                            richerCanonicalId = healed
                        )
                    ) {
                        Log.w(
                            "ProtoLinkCloud",
                            "CloudRoot heal from=$folderId to=$healed listed=${items.size}"
                        )
                        assignCloudRootId(healed)
                        folderTreeCodes[healed.lowercase()] = CloudCodes.CLOUD_ROOT
                        persistLastOpenCloudEntity(healed)
                        openMyCloud()
                        return@launch
                    }
                }
            }
            // Serialize post-paint: tree then soft values hydrate (Win ContinueAfterListingReady).
            refreshFolderTree()
            if (!CloudVirtualNodes.isVirtual(folderId)) {
                hydrateCloudListingAsync(folderId, loadGen, lightItems = items)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!CloudInteractiveListing.shouldApplyListingResult(
                    loadGen,
                    listingLoadGeneration.get(),
                    currentFolderId,
                    folderId
                )
            ) {
                return@launch
            }
            // Soft Ready from sync-meta when mapped Notes exist — sticks past GetEntities timeout.
            if (!CloudVirtualNodes.isVirtual(folderId)) {
                val soft = softReadyCloudItems(folderId)
                if (soft.isNotEmpty()) {
                    Log.w(
                        "ProtoLinkCloud",
                        "listing Soft Ready after fail id=$folderId count=${soft.size}: ${e.message}"
                    )
                    applyCloudListingItems(applyMappedLocalUnion(folderId, soft), statusAfterLoad)
                    refreshFolderTree()
                    hydrateCloudListingAsync(folderId, loadGen, lightItems = soft)
                    return@launch
                }
                // Sick-connection: keep last-good disk paint + soft banner (do not hub-wipe).
                val connectivity = ApiConnectivity.isExpectedConnectivityFailure(e)
                val fromDisk = cloudListingDiskCache.tryLoad(folderId)
                if (PreferOnlineUiCache.shouldPaintCacheBeforeOnline(fromDisk.isNotEmpty())) {
                    val painted = sortCloudListing(
                        fromDisk.map {
                            CloudItem(
                                id = it.id,
                                name = it.name,
                                isFolder = it.isFolder,
                                mimeType = it.mimeType,
                                updateTimeMillis = it.updateTimeUtcMillis
                            )
                        }
                    )
                    Log.w(
                        "ProtoLinkCloud",
                        "listing disk paint after fail id=$folderId count=${painted.size}: ${e.message}"
                    )
                    applyCloudListingItems(applyMappedLocalUnion(folderId, painted), null)
                    _state.update { cur ->
                        val proposed = ShareSheetStrings.offlineBanner(uiLang())
                        val status = ForceStatusGuard.statusOrNull(
                            forceRunning = cur.forceRunning,
                            forcePreferred = SyncFlight.forcePreferred.get(),
                            proposed = proposed,
                            syncing = cur.syncing
                        ) ?: cur.status
                        cur.copy(status = status)
                    }
                    refreshFolderTree()
                    return@launch
                }
                // Already painted (navigate disk paint) + connectivity soft-fail: keep rows.
                if (PreferOnlineUiCache.shouldKeepCacheOnSoftFail(
                        connectivity,
                        _state.value.cloudItems.isNotEmpty()
                    )
                ) {
                    _state.update { cur ->
                        val proposed = ShareSheetStrings.offlineBanner(uiLang())
                        val status = ForceStatusGuard.statusOrNull(
                            forceRunning = cur.forceRunning,
                            forcePreferred = SyncFlight.forcePreferred.get(),
                            proposed = proposed,
                            syncing = cur.syncing
                        ) ?: cur.status
                        cur.copy(status = status)
                    }
                    return@launch
                }
            }
            Log.e("ProtoLinkCloud", "loadCloudFolder failed id=$folderId", e)
            _state.update { cur ->
                val proposed = "Cloud load failed: ${e.message ?: e.javaClass.simpleName}"
                val status = ForceStatusGuard.statusOrNull(
                    forceRunning = cur.forceRunning,
                    forcePreferred = SyncFlight.forcePreferred.get(),
                    proposed = proposed,
                    syncing = cur.syncing
                ) ?: cur.status
                cur.copy(status = status)
            }
        }
    }

    private suspend fun ensurePhotosLibraryId() {
        if (photosLibraryId != null || auth.current()?.userId == null) return
        try {
            val userId = auth.current()?.userId ?: return
            val kids = api.getEntities(
                GetEntitiesRequest(parentIds = listOf(userId), includeValues = true, take = 200)
            )
            photosLibraryId = PhotosLibrary.resolveLibraryIdFromUserChildren(kids)
        } catch (_: Exception) {
            // Best-effort; hub Photos row omitted when unresolved.
        }
    }

    private fun buildHubListing(lang: String): List<CloudItem> {
        val myCloudId = cloudRootId ?: return emptyList()
        val rows = mutableListOf(
            CloudItem(
                id = myCloudId,
                name = ShareSheetCloudStrings.myCloud(lang),
                isFolder = true,
                isVirtualEntry = false
            )
        )
        // Photos hub entry paused (#photos-paused-for-now); keep modules for possible resume.
        val photosLib = photosLibraryId
        if (PhotosLibrary.isSurfaceEnabled() && !photosLib.isNullOrBlank()) {
            rows.add(
                CloudItem(
                    id = photosLib,
                    name = ShareSheetCloudStrings.photos(lang),
                    isFolder = true,
                    isVirtualEntry = false
                )
            )
        }
        rows.add(
            CloudItem(
                id = CloudVirtualNodes.SHARED_WITH_ME_ID,
                name = ShareSheetCloudStrings.sharedWithMe(lang),
                isFolder = true,
                isVirtualEntry = true
            )
        )
        rows.add(
            CloudItem(
                id = CloudVirtualNodes.SHARED_BY_ME_ID,
                name = ShareSheetCloudStrings.sharedByMe(lang),
                isFolder = true,
                isVirtualEntry = true
            )
        )
        rows.add(
            CloudItem(
                id = CloudVirtualNodes.RECENT_ID,
                name = ShareSheetCloudStrings.recent(lang),
                isFolder = true,
                isVirtualEntry = true
            )
        )
        return rows
    }

    /**
     * Recent (C6): show durable MRU; silently drop deleted/forbidden (prune store).
     */
    private suspend fun loadRecentListing(): List<CloudItem> {
        val userId = auth.current()?.userId ?: return emptyList()
        val stored = cloudRecentStore.load(userId)
        if (stored.isEmpty()) return emptyList()

        val ids = stored.map { it.entityId }
        val found = try {
            api.getEntities(GetEntitiesRequest(ids = ids, includeValues = true, take = ids.size))
        } catch (_: Exception) {
            // Offline / transient: show cached names without crashing chrome.
            return stored.map { e ->
                CloudItem(id = e.entityId, name = e.name, isFolder = e.isFolder)
            }
        }

        val byId = found
            .filter { isNavigableCloudEntity(it) }
            .associateBy { it.id.lowercase() }
        val fresh = ArrayList<CloudItem>()
        val pruned = ArrayList<CloudRecentList.Entry>()
        for (entry in stored) {
            val entity = byId[entry.entityId.lowercase()] ?: continue
            val name = entityDisplayName(entity)
            val isFolder = CloudEntityClassify.isFolder(entity.typeEntityId, entity.code)
            val mime = if (!isFolder) EntityMeta.mimeType(entity) else null
            fresh.add(
                CloudItem(
                    id = entity.id,
                    name = name,
                    isFolder = isFolder,
                    mimeType = mime,
                    subtitle = if (!isFolder) CloudFileTypeCue.shortLabel(mime, name) else null
                )
            )
            pruned.add(
                CloudRecentList.Entry(
                    entityId = entity.id,
                    name = name,
                    isFolder = isFolder,
                    openedUtcMillis = entry.openedUtcMillis
                )
            )
        }
        if (pruned.size != stored.size) {
            cloudRecentStore.replace(userId, pruned)
        }
        return fresh
    }

    private fun isNavigableCloudCode(code: String?): Boolean =
        CloudEntityClassify.isCloudFolderOrFile(typeEntityId = null, code = code)

    private fun isNavigableCloudEntity(e: EntityDto): Boolean =
        CloudEntityClassify.isCloudFolderOrFile(e.typeEntityId, e.code)

    private fun recordRecentOpen(entityId: String, name: String, isFolder: Boolean) {
        if (!CloudRecentList.shouldRecordOpen(entityId, cloudRootId)) return
        val userId = auth.current()?.userId ?: return
        try {
            cloudRecentStore.recordOpen(
                userId,
                CloudRecentList.Entry(
                    entityId = entityId,
                    name = name,
                    isFolder = isFolder,
                    openedUtcMillis = System.currentTimeMillis()
                )
            )
        } catch (_: Exception) {
            // Best-effort; navigation must not fail.
        }
    }

    private suspend fun loadSharedWithMeListing(lang: String): List<CloudItem> {
        val list = api.getEntities(
            GetEntitiesRequest(sharedWithMe = true, includeValues = true, take = 500)
        )
        val creatorIds = list.mapNotNull { it.userWhoCreatedId?.takeIf { id -> id.isNotBlank() } }
            .distinct()
        val creatorNames = mutableMapOf<String, String>()
        if (creatorIds.isNotEmpty()) {
            val creators = api.getEntities(
                GetEntitiesRequest(ids = creatorIds, includeValues = true, take = creatorIds.size)
            )
            for (c in creators) {
                creatorNames[c.id.lowercase()] = entityDisplayName(c)
            }
        }
        val canWriteByRoot = mutableMapOf<String, Boolean>()
        val items = list
            .sortedWith(
                compareByDescending<EntityDto> {
                    CloudEntityClassify.isFolder(it.typeEntityId, it.code)
                }.thenByDescending { it.updateTime.orEmpty() }
                    .thenBy { entityDisplayName(it).lowercase() }
            )
            .map { e ->
                val canWrite = e.canWrite == true
                canWriteByRoot[e.id.lowercase()] = canWrite
                val creatorId = e.userWhoCreatedId?.takeIf { it.isNotBlank() }
                val creatorKey = creatorId?.lowercase()
                val creatorName = when {
                    creatorKey != null && creatorNames[creatorKey]?.isNotBlank() == true ->
                        creatorNames.getValue(creatorKey)
                    creatorId != null -> creatorId.replace("-", "").take(8)
                    else -> "—"
                }
                val isFolder = CloudEntityClassify.isFolder(e.typeEntityId, e.code)
                val name = entityDisplayName(e)
                val mime = if (!isFolder) EntityMeta.mimeType(e) else null
                val sharedSub = ShareSheetCloudStrings.sharedRowSubtitle(lang, creatorName, canWrite)
                val typeCue = if (!isFolder) CloudFileTypeCue.shortLabel(mime, name) else null
                val date = ChatTime.formatListMeta(ChatTime.parseMillis(e.updateTime))
                CloudItem(
                    id = e.id,
                    name = name,
                    isFolder = isFolder,
                    isShareRoot = true,
                    mimeType = mime,
                    subtitle = if (typeCue != null) "$typeCue · $sharedSub" else sharedSub,
                    typeLabel = if (isFolder) "Folder" else typeCue,
                    sizeDisplay = "—",
                    dateDisplay = date
                )
            }
        _state.update { it.copy(shareRootCanWrite = canWriteByRoot.toMap()) }
        return items
    }

    /**
     * Shared by me (AT-S54): outbound writeable roots + people/guest summary.
     * Sheet remains detail truth — rows open browse; Share… via existing sheet.
     * No AddParent; no Leave (inbound-only).
     */
    private suspend fun loadSharedByMeListing(lang: String): List<CloudItem> {
        val roots = try {
            api.listSharedByMe(skip = 0, take = 100)
        } catch (_: Exception) {
            // Prod may lag LocalStand tip; never crash Cloud chrome on HTML/404 bodies.
            _state.update { it.copy(status = ShareSheetCloudStrings.sharedByMeLoadFailed(lang)) }
            return emptyList()
        }
        if (roots.isEmpty()) return emptyList()

        val ids = roots.mapNotNull { it.entityId?.takeIf { id -> id.isNotBlank() } }
        val metaById = mutableMapOf<String, EntityDto>()
        if (ids.isNotEmpty()) {
            try {
                val found = api.getEntities(
                    GetEntitiesRequest(ids = ids, includeValues = true, take = ids.size)
                )
                for (e in found) {
                    metaById[e.id.lowercase()] = e
                }
            } catch (_: Exception) {
                // Listing still usable with API names; treat unknown codes as folders.
            }
        }

        return roots.mapNotNull { root ->
            val entityId = root.entityId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            outboundShareRootIds.add(entityId.lowercase())
            val meta = metaById[entityId.lowercase()]
            val name = root.entityName?.takeIf { it.isNotBlank() }
                ?: meta?.let { entityDisplayName(it) }
                ?: entityId.take(8)
            val isFolder = meta == null ||
                CloudEntityClassify.isFolder(meta.typeEntityId, meta.code) ||
                !CloudEntityClassify.isFile(meta.typeEntityId, meta.code)
            val peopleNames = root.peoplePreview.orEmpty().mapNotNull { p ->
                p.displayName?.takeIf { it.isNotBlank() }
            }
            val mime = if (!isFolder) meta?.let { EntityMeta.mimeType(it) } else null
            val sharedSub = SharedByMeSummary.rowSubtitle(
                lang = lang,
                peopleNames = peopleNames,
                peopleMoreCount = root.peopleMoreCount,
                liveGuestLinkCount = root.liveGuestLinkCount,
                hasPublicAccess = root.hasPublicAccess
            ).ifBlank { null }
            val typeCue = if (!isFolder) CloudFileTypeCue.shortLabel(mime, name) else null
            CloudItem(
                id = entityId,
                name = name,
                isFolder = isFolder,
                isShareRoot = true,
                mimeType = mime,
                subtitle = when {
                    typeCue != null && sharedSub != null -> "$typeCue · $sharedSub"
                    typeCue != null -> typeCue
                    else -> sharedSub
                },
                typeLabel = if (isFolder) "Folder" else typeCue,
                sizeDisplay = "—"
            )
        }
    }

    /**
     * UX-LS: remove caller's direct personal grant on a Shared-with-me share root.
     * Confirm is owned by the UI; this performs the Api call + listing refresh.
     */
    fun leaveShared(entityId: String) = viewModelScope.launch {
        val id = entityId.takeIf { it.isNotBlank() && !CloudVirtualNodes.isVirtual(it) } ?: return@launch
        val lang = uiLang()
        val wasOpenRoot = currentFolderId.equals(id, ignoreCase = true)
        val leaveSuccess = ShareSheetCloudStrings.leaveSuccess(lang)
        try {
            api.leaveSharedWithMe(LeaveSharedWithMeRequest(entityId = id))
            val nextCanWrite = _state.value.shareRootCanWrite.toMutableMap().apply {
                remove(id.lowercase())
            }
            val nextItems = _state.value.cloudItems.filterNot { it.id.equals(id, ignoreCase = true) }
            _state.update {
                it.copy(
                    shareRootCanWrite = nextCanWrite,
                    cloudItems = nextItems,
                    status = leaveSuccess
                )
            }
            if (wasOpenRoot) {
                navigateToSharedWithMeListing(lang, statusAfterLoad = leaveSuccess)
            } else if (currentFolderId.equals(CloudVirtualNodes.SHARED_WITH_ME_ID, ignoreCase = true)) {
                loadCloudFolder(CloudVirtualNodes.SHARED_WITH_ME_ID, statusAfterLoad = leaveSuccess)
            }
        } catch (_: Exception) {
            _state.update { it.copy(status = ShareSheetCloudStrings.leaveFailed(lang)) }
        }
    }

    private fun navigateToSharedWithMeListing(lang: String, statusAfterLoad: String? = null) {
        openVirtualLocation(
            CloudVirtualNodes.SHARED_WITH_ME_ID,
            ShareSheetCloudStrings.sharedWithMe(lang),
            statusAfterLoad = statusAfterLoad
        )
    }

    /** Jump to a mapped folder (stories strip) with a sensible breadcrumb. */
    fun openMappedFolder(folderId: String, name: String) {
        val lang = uiLang()
        val root = cloudRootId
        // E9f: crumbs start at My Cloud (no hub crumb).
        val myCloud = root?.let { id -> id to ShareSheetCloudStrings.myCloud(lang) }
        val leaf = folderId to name.ifBlank { "Folder" }
        val crumbs = when {
            root != null && !root.equals(folderId, true) && myCloud != null ->
                listOf(myCloud, leaf)
            root != null && root.equals(folderId, true) && myCloud != null ->
                listOf(myCloud)
            else -> listOf(leaf)
        }
        _state.update { it.copy(breadcrumb = crumbs) }
        loadCloudFolder(folderId)
        recordRecentOpen(folderId, name.ifBlank { "Folder" }, isFolder = true)
    }

    /** Open Cloud folder or file row (AT-PC3/PC4 entity open; anti-SAP). */
    fun openCloudFolder(item: CloudItem) {
        // QSL1: unmapped local-only browse — no Api / SyncEngine.
        if (QuickStoreLocalRootIds.isLocalBrowseId(item.id) && item.isFolder) {
            openLocalOnlyBrowse(item.id, item.name)
            return
        }
        // Recent rows are not children of the virtual folder — open via real Cloud path.
        if (currentFolderId.equals(CloudVirtualNodes.RECENT_ID, ignoreCase = true)) {
            openRecentItem(item)
            return
        }
        if (!item.isFolder) {
            openCloudFileInCurrentFolder(item)
            return
        }
        // Photos library open (anti-SAP AT-PC6). Surface paused: hub row omitted; keep path if listed.
        val photosLib = photosLibraryId
        if (PhotosLibrary.isSurfaceEnabled() &&
            photosLib != null &&
            item.id.equals(photosLib, ignoreCase = true)
        ) {
            val lang = uiLang()
            _state.update {
                it.copy(breadcrumb = listOf(item.id to ShareSheetCloudStrings.photos(lang)))
            }
            loadCloudFolder(item.id)
            recordRecentOpen(item.id, ShareSheetCloudStrings.photos(lang), isFolder = true)
            return
        }
        _state.update { it.copy(breadcrumb = it.breadcrumb + (item.id to item.name)) }
        loadCloudFolder(item.id)
        persistLastOpenCloudEntity(item.id)
        recordRecentOpen(item.id, item.name, isFolder = true)
    }

    /** Tree row click → open that folder entity (AT-CE3 / AT-PC1/PC8). */
    fun openCloudFolderTreeRow(folderId: String) {
        if (folderId.isBlank() || CloudVirtualNodes.isVirtual(folderId)) return
        // Change-then-wait: paint selection before open fetch.
        applyOptimisticFolderTreeSelection(folderId)
        if (currentFolderId.equals(folderId, ignoreCase = true) && _state.value.cloudOpenFile == null) {
            return
        }
        // Prefer local tree trail (Windows parity) — avoids silent-fail parent walks on nested folders.
        val treeRows = _state.value.cloudFolderTree.map { Triple(it.id, it.name, it.depth) }
        var trail = CloudFolderTree.buildAncestorTrail(treeRows, folderId)
        // E9g: stacked rows omit My Cloud — prepend browse parent so crumbs/Up stay correct.
        val myCloud = cloudRootId
        if (trail.isNotEmpty()
            && CloudFolderTree.omitBrowseParentWrapper(
                folderTreeRootId,
                myCloud,
                knownCloudRootIds = knownCloudRootIds
            )
            && myCloud != null
            && !trail[0].first.equals(myCloud, ignoreCase = true)
        ) {
            val myName = folderTreeNames.entries
                .firstOrNull { it.key.equals(myCloud, ignoreCase = true) }
                ?.value
                ?: _state.value.breadcrumb.firstOrNull { it.first.equals(myCloud, ignoreCase = true) }
                    ?.second
                ?: "Cloud"
            trail = listOf(myCloud to myName) + trail
        }
        if (trail.isNotEmpty()) {
            clearCloudFileOpen()
            val composed = CloudFolderTree.composeBreadcrumb(
                _state.value.breadcrumb,
                trail,
                omitPrefixId = CloudVirtualNodes::isVirtual
            )
            _state.update { it.copy(breadcrumb = composed) }
            val name = trail.last().second
            loadCloudFolder(folderId)
            persistLastOpenCloudEntity(folderId)
            recordRecentOpen(folderId, name, isFolder = true)
            return
        }
        viewModelScope.launch { tryOpenCloudEntity(folderId) }
    }

    /** E9b / FXC1: expand/collapse only show or hide already-known children. */
    fun toggleFolderTreeExpand(folderId: String) {
        if (folderId.isBlank()) return
        val row = _state.value.cloudFolderTree.firstOrNull { it.id.equals(folderId, ignoreCase = true) }
            ?: return
        if (row.isExpanded) {
            CloudFolderTree.collapseBranch(folderId, folderTreeChildren, folderTreeExpanded)
            folderTreeLoading.removeAll { it.equals(folderId, ignoreCase = true) }
            rebuildFolderTreeRows()
            return
        }
        // FNE1: known leaves (incl. files-only / empty-of-folders) must not expand.
        if (!row.canExpand) return
        // FXC1: expand only shows already-known in-memory children. Unknown kids wait for Refresh.
        folderTreeExpanded.add(folderId)
        rebuildFolderTreeRows()
    }

    /**
     * FXC1: Refresh paints the current folder listing and tree children from the local DB only.
     * No Sync, no getEntities, no SAF scan, no live fill.
     */
    fun refreshCurrentFolderFromLocalDb() {
        val folderId = currentFolderId
            ?: _state.value.breadcrumb.lastOrNull()?.first
            ?: return
        if (folderId.isBlank() || CloudVirtualNodes.isVirtual(folderId)) return
        currentFolderId = folderId
        fxc1RefreshPaintActive = true
        try {
            val listing = buildFxc1StoredListing(folderId)
            val painted = listing.toMutableList()
            appendUnmappedLocalRootItems(folderId, painted)
            val keepIds = FolderTreeExpandCollapseRefreshLocalFxc1.dropSiblingMappedRootKids(
                currentFolderId = folderId,
                listingIds = painted.map { it.id },
                mappedRootIds = mappingStore.load().map { it.cloudFolderId },
                myCloudRootId = cloudRootId
            ).map { it.lowercase() }.toHashSet()
            painted.removeAll { it.id.lowercase() !in keepIds }
            _state.update { cur ->
                val proposed = CloudListingStatus.afterReload(null)
                val status = ForceStatusGuard.statusOrNull(
                    forceRunning = cur.forceRunning,
                    forcePreferred = SyncFlight.forcePreferred.get(),
                    proposed = proposed,
                    syncing = cur.syncing
                ) ?: cur.status
                cur.copy(cloudItems = painted, status = status)
            }
            persistCloudListingDiskAsap(folderId, painted)
            stampFxc1TreeChildrenFromStoredListing(folderId, painted)
            rebuildFolderTreeRows()
            Log.i("ProtoLinkCloud", "FXC1 Refresh local-DB paint id=$folderId count=${painted.size}")
        } catch (e: Exception) {
            // NFR-SYNC-1: missing mapped path soft-fails this Refresh item and continues.
            Log.w("ProtoLinkCloud", "FXC1 Refresh local-DB soft-fail id=$folderId: ${e.message}")
        }
    }

    private fun buildFxc1StoredListing(folderId: String): List<CloudItem> {
        val listingCache = ArrayList<FolderTreeExpandCollapseRefreshLocalFxc1.StoredListingRow>()
        try {
            for (item in cloudListingDiskCache.tryLoad(folderId)) {
                if (item.id.isNotBlank() && isDeletedRemoteId(item.id) &&
                    !CloudInteractiveListing.isProvisionalLocalId(item.id)
                ) {
                    continue
                }
                val name = if (item.isFolder) {
                    CloudInteractiveListing.sanitizeFolderUiName(item.id, item.name)
                } else {
                    item.name
                }
                listingCache.add(
                    FolderTreeExpandCollapseRefreshLocalFxc1.StoredListingRow(
                        id = item.id,
                        name = name,
                        isFolder = item.isFolder,
                        presence = item.presence,
                        isLocalProvisional = item.isLocalProvisional ||
                            CloudInteractiveListing.isProvisionalLocalId(item.id),
                        relativePath = item.localRelativePath,
                        updateTimeUtcMillis = item.updateTimeUtcMillis,
                        mimeType = item.mimeType
                    )
                )
            }
        } catch (e: Exception) {
            Log.w("ProtoLinkCloud", "FXC1 listing-cache soft-fail id=$folderId: ${e.message}")
        }

        val bound = ArrayList<FolderTreeExpandCollapseRefreshLocalFxc1.StoredListingRow>()
        val localOnly = ArrayList<FolderTreeExpandCollapseRefreshLocalFxc1.StoredListingRow>()
        for (meta in collectFxc1StoredMetaChildren(folderId)) {
            if (meta.remoteId.isNotBlank() && isDeletedRemoteId(meta.remoteId)) continue
            val leaf = CloudInteractiveListing.leafName(meta.relativePath)
                .ifBlank { meta.remoteId.replace("-", "").take(8).ifBlank { meta.relativePath } }
            val utc = meta.remoteUpdateTime?.toEpochMilli() ?: 0L
            if (FolderTreeExpandCollapseRefreshLocalFxc1.isUnboundLocalOnly(meta.remoteId)) {
                val id = FolderTreeExpandCollapseRefreshLocalFxc1.storedLocalOnlyId(
                    meta.relativePath,
                    meta.remoteId
                )
                if (id.isBlank()) continue
                localOnly.add(
                    FolderTreeExpandCollapseRefreshLocalFxc1.StoredListingRow(
                        id = id,
                        name = leaf,
                        isFolder = meta.isFolder,
                        presence = CloudInteractiveListing.CloudPresenceKind.LocalOnly.name,
                        isLocalProvisional = true,
                        relativePath = meta.relativePath,
                        updateTimeUtcMillis = utc
                    )
                )
            } else {
                bound.add(
                    FolderTreeExpandCollapseRefreshLocalFxc1.StoredListingRow(
                        id = meta.remoteId,
                        name = leaf,
                        isFolder = meta.isFolder,
                        relativePath = meta.relativePath,
                        updateTimeUtcMillis = utc
                    )
                )
            }
        }

        val union = FolderTreeExpandCollapseRefreshLocalFxc1.unionStoredListing(
            listingCache,
            bound,
            localOnly
        )
        return union.mapNotNull { row ->
            try {
                val provisional = row.isLocalProvisional ||
                    CloudInteractiveListing.isProvisionalLocalId(row.id)
                val presence = parseFxc1Presence(row.presence)
                    ?: if (provisional) {
                        CloudInteractiveListing.CloudPresenceKind.LocalOnly
                    } else {
                        CloudInteractiveListing.CloudPresenceKind.Unknown
                    }
                CloudItem(
                    id = row.id,
                    name = row.name,
                    isFolder = row.isFolder,
                    mimeType = row.mimeType,
                    typeLabel = if (row.isFolder) "Folder" else row.mimeType,
                    updateTimeMillis = row.updateTimeUtcMillis,
                    presence = presence,
                    underSyncMap = provisional || presence != CloudInteractiveListing.CloudPresenceKind.Unknown,
                    isLocalProvisional = provisional,
                    localRelativePath = row.relativePath
                )
            } catch (e: Exception) {
                Log.w("ProtoLinkCloud", "FXC1 stored row soft-fail id=${row.id}: ${e.message}")
                null
            }
        }
    }

    private fun collectFxc1StoredMetaChildren(folderId: String): List<ru.protolink.communicator.sync.model.SyncItemMeta> {
        val rows = ArrayList<ru.protolink.communicator.sync.model.SyncItemMeta>()
        val seen = HashSet<String>()

        fun addRange(incoming: Iterable<ru.protolink.communicator.sync.model.SyncItemMeta>) {
            for (row in incoming) {
                val key = row.mappingId + "|" + row.relativePath.replace('\\', '/').lowercase()
                if (seen.add(key)) rows.add(row)
            }
        }

        val parentRel = resolveFxc1ParentRelativePath(folderId)
        for (mapping in mappingStore.load()) {
            if (isSyn1MappedFolderNav(folderId) && !mappingOwnsSyn1Folder(mapping, folderId)) continue
            val mappingId = mapping.cloudFolderId.replace("-", "")
            val items = runCatching { metadataStore.getAll(mappingId) }.getOrDefault(emptyList())
            val parentIsThisMappingRoot = mapping.cloudFolderId.equals(folderId, ignoreCase = true)
            val rel = if (parentIsThisMappingRoot) "" else parentRel
            val knowParentPath = FolderTreeExpandCollapseRefreshLocalFxc1
                .canMatchStoredChildrenByParentPath(parentIsThisMappingRoot, rel)
            addRange(
                items.filter { item ->
                    val byRemote = folderId.isNotBlank() &&
                        !CloudInteractiveListing.isProvisionalLocalId(folderId) &&
                        FolderTreeLocalStore.idsMatch(item.parentRemoteId, folderId)
                    val byPath = knowParentPath &&
                        FolderTreeExpandCollapseRefreshLocalFxc1
                            .isDirectChildRelativePath(item.relativePath, rel)
                    byRemote || byPath
                }
            )
        }
        return rows
    }

    /** AT-NDR1-24…49: union stored leftover LocalOnly (unbound meta) without SAF scan. */
    private fun unionStoredLeftoverLocalOnly(folderId: String, items: List<CloudItem>): List<CloudItem> {
        val result = items.toMutableList()
        val seenLeaves = result.map { it.name.trim().lowercase() }.filter { it.isNotEmpty() }.toHashSet()
        val seenIds = result.map { it.id.replace("-", "").lowercase() }.filter { it.isNotEmpty() }.toHashSet()
        for (meta in collectFxc1StoredMetaChildren(folderId)) {
            if (!FolderTreeExpandCollapseRefreshLocalFxc1.isUnboundLocalOnly(meta.remoteId)) continue
            val id = FolderTreeExpandCollapseRefreshLocalFxc1.storedLocalOnlyId(meta.relativePath, meta.remoteId)
            if (id.isBlank()) continue
            val idKey = id.replace("-", "").lowercase()
            if (!seenIds.add(idKey)) continue
            val leaf = CloudInteractiveListing.leafName(meta.relativePath)
                .ifBlank { meta.relativePath }
            val leafKey = leaf.trim().lowercase()
            if (leafKey.isNotEmpty() && leafKey in seenLeaves) continue
            if (leafKey.isNotEmpty()) seenLeaves.add(leafKey)
            result.add(
                CloudItem(
                    id = id,
                    name = leaf,
                    isFolder = meta.isFolder,
                    typeLabel = if (meta.isFolder) "Folder" else "File",
                    presence = CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                    underSyncMap = true,
                    isLocalProvisional = true,
                    localRelativePath = meta.relativePath
                )
            )
        }
        return result
    }

    private fun resolveFxc1ParentRelativePath(folderId: String): String {
        folderTreeLocalRelPath.entries
            .firstOrNull { it.key.equals(folderId, ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?.let { return it.replace('\\', '/').trim('/') }
        if (!CloudInteractiveListing.isProvisionalLocalId(folderId)) {
            val self = runCatching { metadataStore.findByRemoteId(folderId) }.getOrNull()
            if (self != null && self.relativePath.isNotBlank()) {
                return self.relativePath.replace('\\', '/').trim('/')
            }
            val mappingRoot = mappingStore.load().firstOrNull {
                it.cloudFolderId.equals(folderId, ignoreCase = true)
            }
            if (mappingRoot != null) return ""
        }
        folderTreeMirror.entries
            .firstOrNull { it.key.equals(folderId, ignoreCase = true) }
            ?.value
            ?.relativePath
            ?.replace('\\', '/')
            ?.trim('/')
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        runCatching { cloudListingDiskCache.tryLoad(folderId) }.getOrDefault(emptyList())
            .mapNotNull { it.localRelativePath?.takeIf { path -> path.isNotBlank() } }
            .firstOrNull()
            ?.let { return FolderTreeExpandCollapseRefreshLocalFxc1.parentRelativePath(it) }
        if (CloudInteractiveListing.isProvisionalLocalId(folderId)) {
            for (mapping in mappingStore.load()) {
                val mappingId = mapping.cloudFolderId.replace("-", "")
                val items = runCatching { metadataStore.getAll(mappingId) }.getOrDefault(emptyList())
                val hit = items.firstOrNull { item ->
                    FolderTreeExpandCollapseRefreshLocalFxc1
                        .storedLocalOnlyId(item.relativePath, item.remoteId)
                        .equals(folderId, ignoreCase = true)
                }
                if (hit != null && hit.relativePath.isNotBlank()) {
                    return hit.relativePath.replace('\\', '/').trim('/')
                }
            }
        }
        return ""
    }

    private fun parseFxc1Presence(raw: String?): CloudInteractiveListing.CloudPresenceKind? {
        if (raw.isNullOrBlank()) return null
        return CloudInteractiveListing.CloudPresenceKind.entries
            .firstOrNull { it.name.equals(raw, ignoreCase = true) }
    }

    private fun stampFxc1TreeChildrenFromStoredListing(folderId: String, listing: List<CloudItem>) {
        val kids = listing
            .filter { it.isFolder && !it.isVirtualEntry }
            .map { CloudFolderTree.Node(it.id, it.name) }
        val prior = folderTreeChildren.entries
            .firstOrNull { it.key.equals(folderId, ignoreCase = true) }
            ?.value
        if (prior != null) {
            folderTreeFolderCount = (folderTreeFolderCount - prior.size).coerceAtLeast(0)
        }
        for (item in listing.filter { it.isFolder && !it.isVirtualEntry }) {
            folderTreeNames[item.id] = item.name
            folderTreeCodes.putIfAbsent(item.id.lowercase(), CloudCodes.CLOUD_FOLDER)
            if (item.isLocalProvisional ||
                item.presence == CloudInteractiveListing.CloudPresenceKind.LocalOnly
            ) {
                folderTreePresence[item.id] = CloudInteractiveListing.CloudPresenceKind.LocalOnly
                folderTreeUnderMap.add(item.id)
            } else if (item.presence != CloudInteractiveListing.CloudPresenceKind.Unknown) {
                folderTreePresence[item.id] = item.presence
            }
            if (!item.localRelativePath.isNullOrBlank()) {
                folderTreeLocalRelPath[item.id] = item.localRelativePath
            }
        }
        folderTreeFolderCount =
            (folderTreeFolderCount + kids.size).coerceAtMost(CloudFolderTree.DEFAULT_MAX_FOLDERS)
        folderTreeChildren[folderId] = kids
        folderTreeLoaded.add(folderId)
        folderTreeLoading.removeAll { it.equals(folderId, ignoreCase = true) }
    }

    private fun applyOptimisticFolderTreeSelection(folderId: String) {
        val rows = _state.value.cloudFolderTree
        if (rows.isEmpty()) return
        _state.update { s ->
            s.copy(
                cloudFolderTree = rows.map { r ->
                    r.copy(selected = r.id.equals(folderId, ignoreCase = true))
                }
            )
        }
    }

    /**
     * Open a Recent row like normal browse; missing/forbidden skipped silently and pruned.
     * Files open with MainParent crumbs + preview (AT-PC2/PC4).
     */
    private fun openRecentItem(item: CloudItem) = viewModelScope.launch {
        val userId = auth.current()?.userId ?: return@launch
        try {
            val found = api.getEntities(
                GetEntitiesRequest(ids = listOf(item.id), includeValues = true, take = 1)
            )
            val entity = found.firstOrNull()
            if (entity == null || !isNavigableCloudCode(entity.code)) {
                cloudRecentStore.remove(userId, item.id)
                loadCloudFolder(CloudVirtualNodes.RECENT_ID)
                return@launch
            }
            tryOpenCloudEntity(entity.id)
        } catch (_: Exception) {
            // Silent skip — keep listing; no raw errors in chrome.
        }
    }

    fun cloudNavigateTo(index: Int) {
        val crumb = _state.value.breadcrumb.getOrNull(index) ?: return
        // AT-PC5: from a file, Up / crumb to last folder clears file preview first.
        if (_state.value.cloudOpenFile != null && index == _state.value.breadcrumb.lastIndex) {
            clearCloudFileOpen()
            refreshFolderTree()
            return
        }
        _state.update { it.copy(breadcrumb = it.breadcrumb.take(index + 1)) }
        loadCloudFolder(crumb.first)
    }

    /** Header Up: from file → containing folder; else parent crumb (AT-PC5). */
    fun cloudNavigateUp() {
        val open = _state.value.cloudOpenFile
        if (open != null) {
            clearCloudFileOpen()
            refreshFolderTree()
            return
        }
        val last = _state.value.breadcrumb.lastIndex
        if (last < 1) return
        cloudNavigateTo(last - 1)
    }

    private fun openCloudFileInCurrentFolder(item: CloudItem) {
        val parentId = currentFolderId?.takeIf { !CloudVirtualNodes.isVirtual(it) }
        setCloudFileOpen(
            CloudOpenFile(
                id = item.id,
                name = item.name,
                mimeType = item.mimeType,
                parentFolderId = parentId
            )
        )
        // FVS1 AT-FVS1-3: file open → tree selects parent; expand ancestors so row is visible.
        expandAncestorsForSelectedReveal(parentId)
        recordRecentOpen(item.id, item.name, isFolder = false)
        refreshFolderTree()
        loadCloudFilePreview(item.id, item.mimeType, item.name)
    }

    /**
     * FVS1: expand breadcrumb + children-map ancestors of [selectedFolderId] so projectVisible
     * can paint the selected row after rebuild/refresh. Soft: virtual / blank → no-op.
     */
    private fun expandAncestorsForSelectedReveal(selectedFolderId: String?) {
        if (selectedFolderId.isNullOrBlank() || CloudVirtualNodes.isVirtual(selectedFolderId)) return
        val trail = _state.value.breadcrumb
            .map { it.first }
            .filter { it.isNotBlank() && !CloudVirtualNodes.isVirtual(it) }
        val expand = CloudFolderTree.expandSetForSelectedReveal(
            breadcrumbTrail = trail,
            childrenByParent = folderTreeChildren,
            selectedFolderId = selectedFolderId,
            treeRootId = folderTreeRootId
        )
        var touched = false
        for (id in expand) {
            if (folderTreeExpanded.add(id)) touched = true
        }
        if (touched) rebuildFolderTreeRows()
    }

    private fun setCloudFileOpen(file: CloudOpenFile?) {
        previewLoadJob?.cancel()
        _state.update {
            it.copy(
                cloudOpenFile = file,
                cloudPreviewBytes = null,
                cloudPreviewError = null
            )
        }
        refreshQuickStoreNotesPane()
    }

    private fun clearCloudFileOpen() {
        previewLoadJob?.cancel()
        previewLoadJob = null
        _state.update {
            it.copy(cloudOpenFile = null, cloudPreviewBytes = null, cloudPreviewError = null)
        }
        // loadCloudFolder / applyCloudListingItems refresh the Notes pane after listing Ready.
    }

    private fun loadCloudFilePreview(fileId: String, mimeType: String?, fileName: String?) {
        previewLoadJob?.cancel()
        val isImage = mimeType?.startsWith("image/", ignoreCase = true) == true ||
            guessImageFromName(fileName)
        if (!isImage) {
            // Still try getImage for Photos library files without mime — server may resize.
            previewLoadJob = viewModelScope.launch {
                tryLoadImagePreview(fileId)
            }
            return
        }
        previewLoadJob = viewModelScope.launch {
            tryLoadImagePreview(fileId)
        }
    }

    private suspend fun tryLoadImagePreview(fileId: String) {
        try {
            val resp = api.getImage(fileId, width = 1280, height = 1280)
            if (!resp.isSuccessful) {
                _state.update { it.copy(cloudPreviewError = "Preview unavailable") }
                return
            }
            val bytes = withContext(Dispatchers.IO) {
                resp.body()?.bytes()
            }
            if (_state.value.cloudOpenFile?.id.equals(fileId, ignoreCase = true) != true) return
            if (bytes == null || bytes.isEmpty()) {
                _state.update { it.copy(cloudPreviewError = "Preview unavailable") }
            } else {
                _state.update { it.copy(cloudPreviewBytes = bytes, cloudPreviewError = null) }
            }
        } catch (_: Exception) {
            if (_state.value.cloudOpenFile?.id.equals(fileId, ignoreCase = true) == true) {
                _state.update { it.copy(cloudPreviewError = "Preview unavailable") }
            }
        }
    }

    private fun guessImageFromName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val lower = name.lowercase()
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
            lower.endsWith(".png") || lower.endsWith(".gif") ||
            lower.endsWith(".webp") || lower.endsWith(".heic")
    }

    private suspend fun tryOpenCloudEntity(entityId: String): Boolean {
        ensurePhotosLibraryId()
        return try {
            val found = api.getEntities(
                GetEntitiesRequest(ids = listOf(entityId), includeValues = true, take = 1)
            )
            val entity = found.firstOrNull() ?: return false
            if (entity.code.equals(PhotosLibrary.HOST_CODE, ignoreCase = false)) {
                if (!PhotosLibrary.isSurfaceEnabled()) {
                    // Soft-land on Cloud hub — no blank Photos host chrome.
                    openCloudHub()
                    return true
                }
                val lib = photosLibraryId
                if (lib != null && !lib.equals(entityId, ignoreCase = true)) {
                    return tryOpenCloudEntity(lib)
                }
                return false
            }
            if (!CloudEntityClassify.isCloudFolderOrFile(entity.typeEntityId, entity.code)) return false
            val isFolder = CloudEntityClassify.isFolder(entity.typeEntityId, entity.code)
            val chain = ArrayList<Pair<EntityDto, String>>()
            var current = entity
            var currentMainParentId: String? = null
            try {
                currentMainParentId = api.getEntity(entityId).mainParentId
            } catch (_: Exception) {
            }
            for (guard in 0 until 64) {
                val onPhotosLib = photosLibraryId != null &&
                    current.id.equals(photosLibraryId, ignoreCase = true)
                val display = if (current.code == CloudCodes.CLOUD_ROOT) {
                    ShareSheetCloudStrings.myCloud(uiLang())
                } else if (onPhotosLib) {
                    ShareSheetCloudStrings.photos(uiLang())
                } else {
                    entityDisplayName(current)
                }
                chain.add(0, current to display)
                folderTreeCodes[current.id.lowercase()] = current.code ?: ""
                if (current.code == CloudCodes.CLOUD_ROOT) break
                val parents = api.getEntities(
                    GetEntitiesRequest(
                        idsToFindParents = listOf(current.id),
                        includeValues = true,
                        take = 50
                    )
                )
                val parent = CloudMainParent.pickParent(currentMainParentId, parents)
                if (parent == null || !CloudMainParent.isCloudFolderOrRoot(parent.code)) break
                var nextMain: String? = null
                try {
                    nextMain = api.getEntity(parent.id).mainParentId
                } catch (_: Exception) {
                }
                current = parent
                currentMainParentId = nextMain
            }
            if (chain.isEmpty()) return false
            if (chain[0].first.code == CloudCodes.CLOUD_ROOT) {
                assignCloudRootId(chain[0].first.id)
            }
            // E9f: crumbs start at My Cloud / CloudRoot — no hub prepend.
            val folderCrumbs = if (isFolder) {
                chain.map { pair -> pair.first.id to pair.second }
            } else {
                chain.dropLast(1).map { pair -> pair.first.id to pair.second }
            }
            val crumbs = CloudBrowseRoot.withoutHubCrumb(folderCrumbs)
            if (isFolder) {
                _state.update { s -> s.copy(breadcrumb = crumbs) }
                loadCloudFolder(entity.id)
                recordRecentOpen(entity.id, entityDisplayName(entity), isFolder = true)
            } else {
                val parentFolder = folderCrumbs.lastOrNull()?.first
                _state.update { s -> s.copy(breadcrumb = crumbs) }
                if (parentFolder == null) {
                    val root = CloudBrowseRoot.coldOpenFolderId(cloudRootId)
                    if (root != null) loadCloudFolder(root) else openMyCloud()
                } else {
                    currentFolderId = parentFolder
                    val items = loadCloudFolderChildren(parentFolder)
                    val mime = EntityMeta.mimeType(entity)
                    _state.update { s -> s.copy(cloudItems = items) }
                    setCloudFileOpen(
                        CloudOpenFile(
                            id = entity.id,
                            name = entityDisplayName(entity),
                            mimeType = mime,
                            parentFolderId = parentFolder
                        )
                    )
                    recordRecentOpen(entity.id, entityDisplayName(entity), isFolder = false)
                    refreshFolderTree()
                    loadCloudFilePreview(entity.id, mime, entityDisplayName(entity))
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * CTS1: paint Folders tree before GetEntities — Soft Ready / disk / mappings.
     * Called from [beginFolderListingLoad] (change-then-wait). Win TryPaintFolderTreeAsap.
     * FSC1 Soft Ready Soft Only: pin My Cloud Soft Ready from SyncMappings when nested LastOpen
     * would leave Folders tree empty — lasting Mapped/Local tint before Ensure* (AT-FSC1-2/4).
     */
    private suspend fun tryPaintFolderTreeAsap() {
        val listed = currentFolderId
        if (listed.isNullOrBlank() || CloudVirtualNodes.isVirtual(listed)) return
        ensureFolderTreeChromeForSeed()
        var root = folderTreeRootId ?: return
        val my = cloudRootId
        val maps = mappingStore.load()
        // Soft Only remint2: Notes-first ASAP must still Soft Ready Soft Only merge SyncMapping
        // roots (otherwise Folders tree stays empty of Folder · Local/Mapped until Ensure*).
        if (!CloudFolderTree.shouldSeedFolderTreeAsap(_state.value.cloudFolderTree.map { it.id })) {
            softReadyMergeMappedRootsIntoExistingTree(root, maps)
            return
        }
        // FSC1: nested LastOpen may resolve tree root to a mapped leaf — pin My Cloud Soft Ready.
        if (my != null &&
            CloudInteractiveListing.shouldPinMyCloudForSoftReadyTreeSeed(root, my, maps.size)
        ) {
            folderTreeRootId = my
            folderTreeCodes[my.lowercase()] = CloudCodes.CLOUD_ROOT
            folderTreeNames.putIfAbsent(my, ShareSheetCloudStrings.myCloud(uiLang()))
            folderTreeExpanded.add(my)
            root = my
        }
        var seed = collectLocalFolderTreeSeedItems(root, listed)
        if (seed.isEmpty() && maps.isNotEmpty()) {
            val forced = softReadyMappedRootCloudItems(root, maps)
            if (forced.isNotEmpty()) {
                stampFolderTreePresenceFromListingItems(forced, root)
                seed = mergeUnmappedLocalRootTreeNodes(
                    root,
                    CloudFolderTree.buildFolderNodesFromListingRows(
                        forced
                            .filter { !CloudVirtualNodes.isVirtual(it.id) }
                            .map { Triple(it.id, it.name, it.isFolder) }
                    )
                )
            }
        }
        if (seed.isNotEmpty()) {
            applyFolderTreeSeedNodes(root, seed)
            softReadyStampMappedRootsUnderMapKids(seed)
        }
    }

    /**
     * Soft Only remint2: when Notes-first ASAP already painted, still Soft Ready Soft Only merge
     * SyncMapping + Local browse so lasting Y+G / Folder · a11y paint before Ensure*.
     */
    private suspend fun softReadyMergeMappedRootsIntoExistingTree(
        root: String,
        maps: List<ru.protolink.communicator.data.CloudSyncMappingDto>
    ) {
        if (maps.isEmpty()) return
        val forced = softReadyMappedRootCloudItems(root, maps)
        if (forced.isEmpty()) return
        stampFolderTreePresenceFromListingItems(forced, root)
        val seed = mergeUnmappedLocalRootTreeNodes(
            root,
            CloudFolderTree.buildFolderNodesFromListingRows(
                forced
                    .filter { !CloudVirtualNodes.isVirtual(it.id) }
                    .map { Triple(it.id, it.name, it.isFolder) }
            )
        )
        if (seed.isEmpty()) return
        mergeMissingCloudFolderTreeKids(root, seed)
        softReadyStampMappedRootsUnderMapKids(seed)
    }

    /**
     * FSC1 Soft Ready Soft Only: after Soft Ready seed of SyncMapping roots, stamp Mapped green
     * before Ensure*. Union local disk kids only when Soft Ready meta cloud folders are known —
     * empty Soft Ready cloud ∪ local invents false LocalOnly debt → MappedNotSynced red and
     * wipes lasting Mapped green (AT-FSC1-2 Soft Only). Honest debt rollup when Soft Ready
     * cloud kids non-empty (collapsed=expanded AT-FSC1-1/3).
     */
    /**
     * FSC1 Soft Ready Soft Only + SMP1 Phase 1: BFS Soft Ready folder/subfolder kids into the
     * tree cache (no visual expand, no Loaded) so expand honesty + lasting colors settle
     * without click.
     */
    private suspend fun softReadyStampMappedRootsUnderMapKids(seed: List<CloudFolderTree.Node>) {
        if (seed.isEmpty()) return
        val queue = ArrayDeque<String>()
        val enqueued = linkedSetOf<String>()
        for (n in seed) {
            if (n.id.isBlank() || CloudFolderTree.isStartupLoadingPlaceholder(n.id)) continue
            val key = n.id.lowercase()
            if (!enqueued.add(key)) continue
            queue.add(n.id)
        }

        var any = false
        var visited = 0
        val maxNodes = CloudFolderTree.DEFAULT_MAX_FOLDERS
        while (queue.isNotEmpty() && visited < maxNodes) {
            val id = queue.removeFirst()
            visited++
            val underMap = folderTreeUnderMap.any { it.equals(id, ignoreCase = true) }
            if (!isFolderSynced(id) && !underMap) continue

            stampFolderTreePresenceForVisibleRow(id)
            any = true
            resolveTreeFolderMirror(id)?.let { folderTreeMirror[id] = it }

            val softFolderKids = softReadyCloudItems(id)
                .filter { it.isFolder && !CloudVirtualNodes.isVirtual(it.id) }
            if (!CloudInteractiveListing.shouldSoftReadyUnionLocalUnderMapKids(softFolderKids.size)) {
                // Soft Ready Soft Only unknown cloud inventory — keep SyncMapping Mapped green.
                folderTreeLoaded.removeAll { it.equals(id, ignoreCase = true) }
                continue
            }
            val softNodes = softFolderKids.map { CloudFolderTree.Node(it.id, it.name) }
            val softLeafNames = softFolderKids.map { it.name }
            val underKids = if (isSyn1MappedFolderNav(id)) {
                mergeStoredMappedLocalOnlyTreeKids(id, softNodes)
            } else {
                applyMappedLocalUnionToFolderTreeKids(id, softNodes, softLeafNames)
            }
            if (underKids.isEmpty()) {
                folderTreeLoaded.removeAll { it.equals(id, ignoreCase = true) }
                continue
            }
            val prior = folderTreeChildren.entries
                .firstOrNull { it.key.equals(id, ignoreCase = true) }
                ?.value
            folderTreeChildren[id] = coalesceCombinedFolderTreeKids(
                id,
                CloudFolderTree.preferIncomingFolderKidsOrKeepPrior(prior, underKids)
            )
            // Soft Ready Soft Only: do not mark Loaded — Ensure* still owns Api kids.
            folderTreeLoaded.removeAll { it.equals(id, ignoreCase = true) }

            for (kid in underKids) {
                if (kid.id.isBlank() || CloudFolderTree.isStartupLoadingPlaceholder(kid.id)) continue
                val key = kid.id.lowercase()
                if (!enqueued.add(key)) continue
                queue.add(kid.id)
            }
        }
        if (any) rebuildFolderTreeRows()
    }

    /**
     * Soft Ready / Ready listing: seed tree-root children so E9g Folders panel is non-empty
     * before refreshFolderTree GetEntities. CTF1: empty/Loading-only full seed.
     * FPI1: Notes-only ASAP must still merge cloud folder kids when listing has them.
     * CTV1: stamp CML1 presence from listing rows.
     */
    private suspend fun seedFolderTreeFromSoftReadyItems(listedFolderId: String, items: List<CloudItem>) {
        ensureFolderTreeChromeForSeed()
        val root = folderTreeRootId ?: return
        var fromItems = if (listedFolderId.equals(root, ignoreCase = true)) {
            // SNL1: pass listing parent so map kids get underSyncMap before Ensure* union.
            stampFolderTreePresenceFromListingItems(items, listedFolderId)
            val built = CloudFolderTree.buildFolderNodesFromListingRows(
                items
                    .filter { !CloudVirtualNodes.isVirtual(it.id) }
                    .map { Triple(it.id, it.name, it.isFolder) }
            )
            // QSN1: Soft Ready maps must not displace Notes roots until Api (merge ASAP).
            mergeUnmappedLocalRootTreeNodes(root, built)
        } else {
            collectLocalFolderTreeSeedItems(root, listedFolderId)
        }
        if (fromItems.isEmpty()) {
            val maps = mappingStore.load()
            if (maps.isNotEmpty()) {
                val forced = softReadyMappedRootCloudItems(root, maps)
                if (forced.isNotEmpty()) {
                    stampFolderTreePresenceFromListingItems(forced, root)
                    fromItems = mergeUnmappedLocalRootTreeNodes(
                        root,
                        CloudFolderTree.buildFolderNodesFromListingRows(
                            forced
                                .filter { !CloudVirtualNodes.isVirtual(it.id) }
                                .map { Triple(it.id, it.name, it.isFolder) }
                        )
                    )
                }
            }
        }
        if (fromItems.isEmpty()) return
        val visibleIds = _state.value.cloudFolderTree.map { it.id }
        if (CloudFolderTree.shouldSeedFolderTreeAsap(visibleIds)) {
            applyFolderTreeSeedNodes(root, fromItems)
            softReadyStampMappedRootsUnderMapKids(fromItems)
            return
        }
        // FPI1 + Soft Only remint2: Notes-first → merge missing cloud kids AND stamp Mapped green.
        mergeMissingCloudFolderTreeKids(root, fromItems)
        softReadyStampMappedRootsUnderMapKids(fromItems)
    }

    /**
     * FPI1: when Folders tree already has Notes-only ASAP rows, merge listing/Soft Ready cloud
     * folder ids that are missing — without wiping Notes or re-injecting map Soft Ready flicker.
     */
    private fun mergeMissingCloudFolderTreeKids(root: String, incoming: List<CloudFolderTree.Node>) {
        val prior = folderTreeChildren.entries
            .firstOrNull { it.key.equals(root, ignoreCase = true) }
            ?.value
            ?: return
        val priorKeys = prior.mapTo(HashSet()) { it.id.lowercase() }
        val missingCloud = incoming.filter { n ->
            if (n.id.isBlank() || CloudFolderTree.isStartupLoadingPlaceholder(n.id)) return@filter false
            if (QuickStoreLocalRootIds.isLocalBrowseId(n.id)) return@filter false
            !priorKeys.contains(n.id.lowercase())
        }
        // Soft Only remint2: also merge missing Local browse Soft Only roots (QSL1 yellow Soft Only).
        val missingLocal = incoming.filter { n ->
            if (n.id.isBlank() || CloudFolderTree.isStartupLoadingPlaceholder(n.id)) return@filter false
            QuickStoreLocalRootIds.isLocalBrowseId(n.id) && !priorKeys.contains(n.id.lowercase())
        }
        if (missingCloud.isEmpty() && missingLocal.isEmpty()) return
        val merged = coalesceCombinedFolderTreeKids(
            root,
            CloudFolderTree.mergeStackedFolderRoots(
                prior,
                missingLocal + missingCloud,
                root,
                knownCloudRootIds
            )
        )
        for (n in merged) {
            folderTreeNames[n.id] = n.name
            folderTreeCodes.putIfAbsent(n.id.lowercase(), CloudCodes.CLOUD_FOLDER)
            stampFolderTreePresenceForVisibleRow(n.id)
        }
        folderTreeChildren[root] = merged
        folderTreeFolderCount = maxOf(
            folderTreeFolderCount,
            merged.count { !CloudFolderTree.isStartupLoadingPlaceholder(it.id) }
        )
        rebuildFolderTreeRows()
    }

    /**
     * CTV1 / FPI2: copy CML1 presence / provisional paths from contents rows into tree caches.
     * SNL1: when listing parent is under a SyncMapping, stamp kids underSyncMap (never Local).
     * UAM1: stamp parent attention debt from LocalOnly files *or folders*; merge folder kids into
     * the tree cache; always rebuild so collapsed ancestors bang (AT-UAM1-3/4).
     */
    private fun stampFolderTreePresenceFromListingItems(
        items: List<CloudItem>,
        listingParentId: String? = null
    ) {
        val parentUnderMap = !listingParentId.isNullOrBlank() &&
            isFolderTreeParentUnderMap(listingParentId)
        for (item in items) {
            if (CloudVirtualNodes.isVirtual(item.id) || !item.isFolder) continue
            val isLocal = QuickStoreLocalRootIds.isLocalBrowseId(item.id)
            // UAM1 AT-UAM1-3: listing LocalOnly under map wins over Soft Ready CloudOnly/Both on the
            // tree cache — coalesce alone allowed Both to stick and kill needsSyncAttention self bang.
            if (!isLocal &&
                item.presence == CloudInteractiveListing.CloudPresenceKind.LocalOnly &&
                (parentUnderMap ||
                    item.isLocalProvisional ||
                    CloudInteractiveListing.isProvisionalLocalId(item.id))
            ) {
                folderTreePresence[item.id] = CloudInteractiveListing.CloudPresenceKind.LocalOnly
                folderTreeUnderMap.add(item.id)
            } else {
                val existing = folderTreePresence.entries
                    .firstOrNull { it.key.equals(item.id, ignoreCase = true) }
                    ?.value
                    ?: CloudInteractiveListing.CloudPresenceKind.Unknown
                val coalesced = CloudInteractiveListing.coalesceFolderTreePresence(
                    existing,
                    item.presence,
                    isLocal
                )
                if (coalesced != CloudInteractiveListing.CloudPresenceKind.Unknown) {
                    folderTreePresence[item.id] = coalesced
                }
                if (isLocal) {
                    folderTreeUnderMap.removeAll { it.equals(item.id, ignoreCase = true) }
                } else if (parentUnderMap ||
                    item.underSyncMap ||
                    item.isLocalProvisional ||
                    CloudInteractiveListing.isProvisionalLocalId(item.id) ||
                    isFolderSynced(item.id)
                ) {
                    folderTreeUnderMap.add(item.id)
                }
            }
            if (item.isLocalProvisional && !item.localRelativePath.isNullOrBlank()) {
                folderTreeLocalRelPath[item.id] = item.localRelativePath
            }
        }
        if (!listingParentId.isNullOrBlank()) {
            if (parentUnderMap) {
                mergeUnderMapListingFoldersIntoTreeChildren(listingParentId, items)
            }
            stampFolderTreeFileDebtFromListing(listingParentId, items)
        }
        // Nested Soft Ready seed often skips rebuild when root kids are unchanged —
        // still refresh showSyncAttention after debt/presence stamps.
        if (folderTreeRootId != null && _state.value.cloudFolderTree.isNotEmpty()) {
            rebuildFolderTreeRows()
        }
    }

    /**
     * UAM1: keep under-map listing folders in [folderTreeChildren] so expand/self bang and
     * collapsed-descendant rollup see LocalOnly kids without waiting for Ensure* (AT-UAM1-3).
     * Does not mark Loaded — Api Ensure* still owns canonical cloud kids.
     */
    private fun mergeUnderMapListingFoldersIntoTreeChildren(
        parentId: String,
        items: List<CloudItem>
    ) {
        val listingFolders = items
            .filter { !CloudVirtualNodes.isVirtual(it.id) && it.isFolder }
            .map { CloudFolderTree.Node(it.id, it.name) }
        if (listingFolders.isEmpty()) return

        val prior = folderTreeChildren.entries
            .firstOrNull { it.key.equals(parentId, ignoreCase = true) }
            ?.value
            .orEmpty()
        val byId = linkedMapOf<String, CloudFolderTree.Node>()
        for (n in prior) {
            if (CloudFolderTree.isStartupLoadingPlaceholder(n.id)) continue
            byId[n.id.lowercase()] = n
        }
        for (n in listingFolders) {
            byId[n.id.lowercase()] = n
            folderTreeNames[n.id] = n.name
            folderTreeCodes.putIfAbsent(n.id.lowercase(), CloudCodes.CLOUD_FOLDER)
        }
        val merged = coalesceCombinedFolderTreeKids(
            parentId,
            byId.values.sortedBy { it.name.lowercase() }
        )
        folderTreeChildren.keys
            .filter { it.equals(parentId, ignoreCase = true) }
            .toList()
            .forEach { folderTreeChildren.remove(it) }
        folderTreeChildren[parentId] = merged
        folderTreeFolderCount = maxOf(
            folderTreeFolderCount,
            merged.count { !CloudFolderTree.isStartupLoadingPlaceholder(it.id) }
        )
    }

    /**
     * UAM1: parent has LocalOnly-under-map files *or folders* in the current contents listing.
     * Folder-only debt must stamp the mapped parent — visible DFS rollup alone misses collapsed ancestors.
     * Also stamp each LocalOnly *folder* id itself so visible tree self bang (AT-UAM1-3) does not
     * depend solely on Presence surviving Soft Ready / Ensure* coalesces.
     */
    private fun stampFolderTreeFileDebtFromListing(parentId: String, items: List<CloudItem>) {
        if (parentId.isBlank() || !isFolderTreeParentUnderMap(parentId)) {
            folderTreeFileDebt.removeAll { it.equals(parentId, ignoreCase = true) }
            return
        }
        var hasLocalOnlyFolder = false
        for (item in items) {
            if (CloudVirtualNodes.isVirtual(item.id) || !item.isFolder || item.id.isBlank()) continue
            folderTreeFileDebt.removeAll { it.equals(item.id, ignoreCase = true) }
            if (item.presence == CloudInteractiveListing.CloudPresenceKind.LocalOnly) {
                folderTreeFileDebt.add(item.id)
                hasLocalOnlyFolder = true
            }
        }
        val hasAttentionDebt = hasLocalOnlyFolder ||
            items.any {
                !CloudVirtualNodes.isVirtual(it.id) &&
                    !it.isFolder &&
                    it.presence == CloudInteractiveListing.CloudPresenceKind.LocalOnly
            }
        folderTreeFileDebt.removeAll { it.equals(parentId, ignoreCase = true) }
        if (hasAttentionDebt) folderTreeFileDebt.add(parentId)
    }

    /**
     * UAM1: expand stamped debt ids to tree + breadcrumb under-map ancestors (AT-UAM1-4).
     * Nested provisional debt may lack a tree-parent link until expand — breadcrumb covers that.
     */
    private fun resolveFolderTreeSyncAttentionDebtIds(): Set<String> {
        val debt = folderTreeFileDebt.mapTo(mutableSetOf()) { it.lowercase() }
        for (id in folderTreeFileDebt.toList()) {
            var walk = id
            for (guard in 0 until CloudFolderTree.DEFAULT_MAX_DEPTH) {
                val parent = folderTreeChildren.entries.firstOrNull { (_, kids) ->
                    kids.any { n -> n.id.equals(walk, ignoreCase = true) }
                }?.key ?: break
                debt.add(parent.lowercase())
                walk = parent
            }
        }
        val crumbs = _state.value.breadcrumb
        for (i in crumbs.indices) {
            val cid = crumbs[i].first
            if (cid.isBlank() || !debt.contains(cid.lowercase())) continue
            for (j in 0 until i) {
                val ancestor = crumbs[j].first
                if (ancestor.isBlank()) continue
                if (isFolderTreeParentUnderMap(ancestor) || isFolderSynced(ancestor)) {
                    debt.add(ancestor.lowercase())
                }
            }
        }
        return debt
    }

    /** UAM1: compare local files vs cloud leaf names under a mapped parent. */
    private fun stampFolderTreeFileDebt(
        parentId: String,
        localKids: List<CloudInteractiveListing.LocalDiskChild>,
        cloudLeafNames: Iterable<String>?
    ) {
        if (parentId.isBlank() || !isFolderTreeParentUnderMap(parentId)) {
            folderTreeFileDebt.removeAll { it.equals(parentId, ignoreCase = true) }
            return
        }
        folderTreeFileDebt.removeAll { it.equals(parentId, ignoreCase = true) }
        if (CloudInteractiveListing.hasLocalOnlyFileDebt(localKids, cloudLeafNames)) {
            folderTreeFileDebt.add(parentId)
        }
    }

    private fun collectLocalFolderTreeSeedItems(
        treeRootId: String,
        listedFolderId: String
    ): List<CloudFolderTree.Node> {
        val seed: List<CloudFolderTree.Node> = run {
            val soft = softReadyCloudItems(treeRootId)
            if (soft.isNotEmpty()) {
                // ASC1: Soft Ready ASAP must stamp Mapped/Local before first paint
                // (do not rely on rebuild alone after Unknown Soft Ready soft residual).
                stampFolderTreePresenceFromListingItems(soft, treeRootId)
                return@run CloudFolderTree.buildFolderNodesFromListingRows(
                    soft
                        .filter { !CloudVirtualNodes.isVirtual(it.id) }
                        .map { Triple(it.id, it.name, it.isFolder) }
                )
            }
            val fromDisk = cloudListingDiskCache.tryLoad(treeRootId)
            if (PreferOnlineUiCache.shouldPaintCacheBeforeOnline(fromDisk.isNotEmpty())) {
                val diskRows = fromDisk.filter { !isDeletedRemoteId(it.id) }
                // ASC1: disk Soft Ready must stamp Mapped/Local before first paint (same as soft path).
                stampFolderTreePresenceFromListingItems(
                    diskRows.map { row ->
                        val isLocal = QuickStoreLocalRootIds.isLocalBrowseId(row.id)
                        val (presence, underMap) =
                            CloudInteractiveListing.annotateCloudRootListingPresence(
                                isMappedRoot = isFolderSynced(row.id),
                                isLocalBrowse = isLocal
                            )
                        CloudItem(
                            id = row.id,
                            name = row.name,
                            isFolder = row.isFolder,
                            presence = presence,
                            underSyncMap = underMap
                        )
                    },
                    treeRootId
                )
                return@run CloudFolderTree.buildFolderNodesFromListingRows(
                    diskRows.map { Triple(it.id, it.name, it.isFolder) }
                )
            }
            if (listedFolderId.equals(treeRootId, ignoreCase = true) &&
                _state.value.cloudItems.isNotEmpty()
            ) {
                val live = _state.value.cloudItems.filter { !CloudVirtualNodes.isVirtual(it.id) }
                stampFolderTreePresenceFromListingItems(live, treeRootId)
                return@run CloudFolderTree.buildFolderNodesFromListingRows(
                    live.map { Triple(it.id, it.name, it.isFolder) }
                )
            }
            emptyList()
        }
        // QSN1: Notes SAF unmapped roots join ASAP seed — never wait for GetEntities / status.
        return mergeUnmappedLocalRootTreeNodes(treeRootId, seed)
    }

    /**
     * Pin tree root from breadcrumb (same pick as refreshFolderTree) so Soft Ready seed
     * can paint before GetEntities. Does not clear last-good kids (CTD1).
     */
    private fun ensureFolderTreeChromeForSeed() {
        val listed = currentFolderId
        if (listed.isNullOrBlank() || CloudVirtualNodes.isVirtual(listed)) return
        val crumbMeta = _state.value.breadcrumb.map { pair ->
            val id = pair.first
            val code = if (id.equals(cloudRootId, ignoreCase = true)) {
                CloudCodes.CLOUD_ROOT
            } else {
                folderTreeCodes[id.lowercase()]
            }
            id to code
        }
        val rootId = CloudFolderTree.resolveFoldersTreeRootId(
            crumbMeta,
            photosLibraryId,
            cloudRootId,
            CloudVirtualNodes::isVirtual
        ) ?: return
        folderTreeRootId = rootId
        val crumbName = _state.value.breadcrumb.firstOrNull { pair ->
            pair.first.equals(rootId, ignoreCase = true)
        }?.second
        folderTreeNames[rootId] = crumbName
            ?: if (
                photosLibraryId != null &&
                rootId.equals(photosLibraryId, ignoreCase = true)
            ) {
                ShareSheetCloudStrings.photos(uiLang())
            } else {
                "Cloud"
            }
        if (rootId.equals(cloudRootId, ignoreCase = true)
            || knownCloudRootIds.any { it.equals(rootId, ignoreCase = true) }
        ) {
            folderTreeCodes[rootId.lowercase()] = CloudCodes.CLOUD_ROOT
        }
        folderTreeExpanded.add(rootId)
    }

    private fun applyFolderTreeSeedNodes(root: String, fromItems: List<CloudFolderTree.Node>) {
        var priorKids = folderTreeChildren.entries
            .firstOrNull { it.key.equals(root, ignoreCase = true) }
            ?.value
        if (priorKids != null &&
            priorKids.any { CloudFolderTree.isStartupLoadingPlaceholder(it.id) }
        ) {
            priorKids = priorKids.filter { !CloudFolderTree.isStartupLoadingPlaceholder(it.id) }
        }
        val folderKids = coalesceCombinedFolderTreeKids(
            root,
            CloudFolderTree.mergeStackedFolderRoots(
                fromItems,
                priorKids,
                root,
                knownCloudRootIds
            )
        )
        if (folderKids.isEmpty()) return
        if (folderTreeLoaded.any { it.equals(root, ignoreCase = true) } &&
            priorKids != null &&
            priorKids.isNotEmpty() &&
            priorKids.map { it.id.lowercase() }.sorted() ==
            folderKids.map { it.id.lowercase() }.sorted()
        ) {
            return
        }
        for (n in folderKids) {
            folderTreeNames[n.id] = n.name
            folderTreeCodes.putIfAbsent(n.id.lowercase(), CloudCodes.CLOUD_FOLDER)
            // FSC1 Soft Ready Soft Only: stamp Mapped/Local before first paint (not wait Ensure*).
            stampFolderTreePresenceForVisibleRow(n.id)
        }
        folderTreeChildren[root] = folderKids
        // Soft Ready / disk seed is provisional — do not mark Loaded so refresh still fetches.
        folderTreeLoaded.removeAll { it.equals(root, ignoreCase = true) }
        folderTreeLoading.removeAll { it.equals(root, ignoreCase = true) }
        folderTreeExpanded.add(root)
        folderTreeFolderCount = maxOf(
            folderTreeFolderCount,
            folderKids.count { !CloudFolderTree.isStartupLoadingPlaceholder(it.id) }
        )
        rebuildFolderTreeRows()
    }

    private fun refreshFolderTree() {
        folderTreeRefreshJob?.cancel()
        folderTreeRefreshJob = viewModelScope.launch {
            val listed = currentFolderId
            if (listed.isNullOrBlank() || CloudVirtualNodes.isVirtual(listed)) {
                clearFolderTree()
                return@launch
            }
            // Force must not gate tree refresh after browse (same soft-fail as loadCloudFolder).
            ensurePhotosLibraryId()
            val crumbMeta = _state.value.breadcrumb.map { pair ->
                val id = pair.first
                val code = if (id.equals(cloudRootId, ignoreCase = true)) {
                    CloudCodes.CLOUD_ROOT
                } else {
                    folderTreeCodes[id.lowercase()]
                }
                id to code
            }
            // E9g: pin Folders root to canonical My Cloud while it remains on the crumb trail
            // so open-child / Up cannot flip omitBrowseParentWrapper via a drifted pick.
            var rootId = CloudFolderTree.resolveFoldersTreeRootId(
                crumbMeta,
                photosLibraryId,
                cloudRootId,
                CloudVirtualNodes::isVirtual
            )
            if (rootId.isNullOrBlank() && !cloudRootId.isNullOrBlank()) {
                rootId = cloudRootId
            }
            if (rootId.isNullOrBlank()) {
                clearFolderTree()
                return@launch
            }
            val treeRoot = rootId
            try {
                // CTF1: same-root navigate must not wipe Folders chrome (MyNotesFolder flash).
                val priorRootId = folderTreeRootId
                val sameRoot = CloudFolderTree.keepChildrenAcrossRefresh(priorRootId, treeRoot)
                val baselineExpanded = CloudFolderTree.expandSetForRefresh(
                    priorRootId,
                    treeRoot,
                    folderTreeExpanded.toList()
                )
                if (sameRoot) {
                    folderTreeLoaded.clear()
                    folderTreeLoading.clear()
                    folderTreeExpanded.add(treeRoot)
                } else {
                    resetFolderTreeCache()
                    folderTreeExpanded.addAll(baselineExpanded)
                }
                val crumbName = _state.value.breadcrumb.firstOrNull { pair ->
                    pair.first.equals(treeRoot, ignoreCase = true)
                }?.second
                folderTreeNames[treeRoot] = crumbName
                    ?: if (
                        photosLibraryId != null &&
                        treeRoot.equals(photosLibraryId, ignoreCase = true)
                    ) {
                        ShareSheetCloudStrings.photos(uiLang())
                    } else {
                        "Cloud"
                    }
                // Keep CloudRoot stamp across resetFolderTreeCache so E9g omit stays durable.
                if (treeRoot.equals(cloudRootId, ignoreCase = true)
                    || knownCloudRootIds.any { it.equals(treeRoot, ignoreCase = true) }
                ) {
                    folderTreeCodes[treeRoot.lowercase()] = CloudCodes.CLOUD_ROOT
                }
                ensureFolderTreeChildrenLoaded(treeRoot)
                val still = currentFolderId
                if (still == null || CloudVirtualNodes.isVirtual(still)) {
                    clearFolderTree()
                    return@launch
                }
                // Union expands (Toggle may have landed during await); reload expanded kids.
                for (id in CloudFolderTree.unionExpandSets(
                    baselineExpanded,
                    folderTreeExpanded.toList(),
                    treeRoot
                )) {
                    folderTreeExpanded.add(id)
                }
                for (id in folderTreeExpanded.toList()) {
                    if (id.equals(treeRoot, ignoreCase = true)) continue
                    ensureFolderTreeChildrenLoaded(id)
                }
                // FTM1 + SMP1 Phase 1: eager recursive metadata fill (no visual expand).
                eagerPrefetchFolderTreeMetadata(treeRoot)
                folderTreeRootId = treeRoot
                rebuildFolderTreeRows()
            } catch (_: Exception) {
                // Keep prior tree on transient failure.
            }
        }
    }

    /**
     * FTM1: BFS Ensure* for lasting sync metadata without expanding visual rows.
     * Parents rebuild after each load so complete chrome paints ASAP while descendants continue.
     * Caps work to DEFAULT_MAX_FOLDERS; NFR-SYNC-1 soft-fail leaves Incomplete gray per item.
     */
    private suspend fun eagerPrefetchFolderTreeMetadata(treeRoot: String) {
        if (treeRoot.isBlank() || CloudFolderTree.isStartupLoadingPlaceholder(treeRoot)) return
        val queue = ArrayDeque<String>()
        queue.add(treeRoot)
        var visited = 0
        val maxNodes = CloudFolderTree.DEFAULT_MAX_FOLDERS
        while (queue.isNotEmpty() && visited < maxNodes) {
            val id = queue.removeFirst()
            if (CloudFolderTree.isStartupLoadingPlaceholder(id)) continue
            if (!folderTreeLoaded.any { it.equals(id, ignoreCase = true) }) {
                try {
                    ensureFolderTreeChildrenLoaded(id)
                } catch (_: Exception) {
                    continue // soft-fail: leave Incomplete; do not wipe tree
                }
                visited++
                rebuildFolderTreeRows()
            }
            val kids = folderTreeChildren.entries
                .firstOrNull { it.key.equals(id, ignoreCase = true) }
                ?.value
                ?: continue
            for (kid in kids) {
                if (CloudFolderTree.isStartupLoadingPlaceholder(kid.id)) continue
                if (folderTreeLoaded.any { it.equals(kid.id, ignoreCase = true) }) continue
                queue.add(kid.id)
            }
        }
    }

    /**
     * LDS1: when the local store already has the folder, settle listing from that store
     * and fill live in background. Returns true when click/nav must not await GetEntities.
     */
    private suspend fun tryCompleteStoreFirstNav(
        folderId: String,
        loadGen: Int,
        statusAfterLoad: String?
    ): Boolean {
        val listingPresent = cloudListingDiskCache.hasSavedListing(folderId)
        val metaKnown = isFolderTreeParentMetaKnown(folderId)
        if (UiLocalDbSyncLds1.shouldAwaitLiveGetEntitiesOnNav(listingPresent, metaKnown)) {
            return false
        }
        val items = listingItemsFromLocalStore(folderId, listingPresent)
        applyCloudListingItems(items, statusAfterLoad)
        persistCloudListingDiskAsap(folderId, items)
        refreshFolderTree()
        Log.i("ProtoLinkCloud", "listing store-first nav id=$folderId count=${items.size} gen=$loadGen")
        if (!isSyn1MappedFolderNav(folderId)) {
            viewModelScope.launch {
                fillListingFromLiveInBackground(folderId, loadGen, statusAfterLoad)
            }
        }
        return true
    }

    /** SYN1: mapped folder tree / navigate reads the local DB, not SAF or remote. */
    private fun isSyn1MappedFolderNav(folderId: String): Boolean =
        folderId.isNotBlank() &&
            !CloudVirtualNodes.isVirtual(folderId) &&
            (isFolderSynced(folderId) ||
                isFolderTreeParentUnderMap(folderId) ||
                CloudInteractiveListing.isProvisionalLocalId(folderId))

    /** SYN1: mapped paint uses FXC1 stored listing/tree from the local DB. */
    private fun paintMappedFolderFromLocalDb() {
        refreshCurrentFolderFromLocalDb()
    }

    /** LDS1: UI observes Sync store writes and paints without awaiting GetEntities. */
    private suspend fun paintListedFolderFromStore() {
        val folderId = currentFolderId ?: return
        if (CloudVirtualNodes.isVirtual(folderId)) return
        beginFolderListingLoad(folderId)
        refreshFolderTree()
    }

    private suspend fun fillListingFromLiveInBackground(
        folderId: String,
        loadGen: Int,
        statusAfterLoad: String?
    ) {
        try {
            val liveItems = loadCloudFolderChildrenLight(folderId)
            if (!CloudInteractiveListing.shouldApplyListingResult(
                    loadGen,
                    listingLoadGeneration.get(),
                    currentFolderId,
                    folderId
                )
            ) {
                return
            }
            val listingPresent = cloudListingDiskCache.hasSavedListing(folderId)
            val storeItems = listingItemsFromLocalStore(folderId, listingPresent)
            val keepStore = UiLocalDbSyncLds1.shouldKeepStoreListingWhenLiveFillEmpty(
                storeCount = storeItems.size,
                liveCount = liveItems.size
            )
            val items = if (keepStore) {
                Log.i(
                    "ProtoLinkCloud",
                    "listing background fill keep store id=$folderId store=${storeItems.size} live=${liveItems.size}"
                )
                storeItems
            } else {
                liveItems
            }
            applyCloudListingItems(items, statusAfterLoad)
            if (!keepStore) {
                persistCloudListingDiskAsap(folderId, items)
            }
            if (items.size <= CloudRootSelection.SPARSE_CLOUD_ROOT_CHILD_MAX &&
                CloudRootSelection.isKnownCloudRoot(folderId, knownCloudRootIds)
            ) {
                val userId = auth.current()?.userId
                if (!userId.isNullOrBlank()) {
                    val healed = runCatching {
                        resolveCanonicalCloudRootId(userId, ignoreLastOpenPreferred = true)
                    }.getOrNull()
                    if (healed != null &&
                        CloudRootSelection.shouldHealEmptyCloudRootListing(
                            listedFolderId = folderId,
                            listedItemCount = items.size,
                            knownCloudRootIds = knownCloudRootIds,
                            richerCanonicalId = healed
                        )
                    ) {
                        Log.w(
                            "ProtoLinkCloud",
                            "CloudRoot heal from=$folderId to=$healed listed=${items.size}"
                        )
                        assignCloudRootId(healed)
                        folderTreeCodes[healed.lowercase()] = CloudCodes.CLOUD_ROOT
                        persistLastOpenCloudEntity(healed)
                        openMyCloud()
                        return
                    }
                }
            }
            refreshFolderTree()
            hydrateCloudListingAsync(folderId, loadGen, lightItems = items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ProtoLinkCloud", "listing background fill soft-fail id=$folderId: ${e.message}")
        }
    }

    private suspend fun listingItemsFromLocalStore(
        folderId: String,
        listingPresent: Boolean
    ): List<CloudItem> {
        val fromStore = if (listingPresent) {
            cloudListingDiskCache.tryLoad(folderId).map {
                val name = if (it.isFolder) {
                    CloudInteractiveListing.sanitizeFolderUiName(it.id, it.name)
                } else {
                    it.name
                }
                val provisional = it.isLocalProvisional ||
                    CloudInteractiveListing.isProvisionalLocalId(it.id)
                CloudItem(
                    id = it.id,
                    name = name,
                    isFolder = it.isFolder,
                    mimeType = it.mimeType,
                    updateTimeMillis = it.updateTimeUtcMillis,
                    presence = parseFxc1Presence(it.presence)
                        ?: if (provisional) {
                            CloudInteractiveListing.CloudPresenceKind.LocalOnly
                        } else {
                            CloudInteractiveListing.CloudPresenceKind.Unknown
                        },
                    underSyncMap = provisional,
                    isLocalProvisional = provisional,
                    localRelativePath = it.localRelativePath
                )
            }.filter { !isDeletedRemoteId(it.id) || CloudInteractiveListing.isProvisionalLocalId(it.id) }
        } else {
            softReadyCloudItems(folderId)
        }
        val painted = applyMappedLocalUnion(folderId, sortCloudListing(fromStore)).toMutableList()
        appendUnmappedLocalRootItems(folderId, painted)
        coalesceCombinedListingRows(folderId, painted)
        return painted
    }

    private fun isFolderTreeParentMetaKnown(parentId: String): Boolean {
        if (parentId.isBlank()) return false
        for (mapping in mappingStore.load()) {
            val mappingId = mapping.cloudFolderId.replace("-", "")
            val items = runCatching { metadataStore.getAll(mappingId) }.getOrDefault(emptyList())
            if (items.any {
                    FolderTreeLocalStore.idsMatch(it.remoteId, parentId) ||
                        FolderTreeLocalStore.idsMatch(it.parentRemoteId, parentId)
                }
            ) {
                return true
            }
        }
        return false
    }

    private fun folderTreeMetaFolderKids(parentId: String): List<FolderTreeLocalStore.StoreKid> {
        val rows = ArrayList<Triple<String, String, Boolean>>()
        val parentRel = resolveFxc1ParentRelativePath(parentId)
        for (mapping in mappingStore.load()) {
            if (isSyn1MappedFolderNav(parentId) && !mappingOwnsSyn1Folder(mapping, parentId)) continue
            val mappingId = mapping.cloudFolderId.replace("-", "")
            val items = runCatching { metadataStore.getAll(mappingId) }.getOrDefault(emptyList())
            val parentIsThisMappingRoot = mapping.cloudFolderId.equals(parentId, ignoreCase = true)
            val rel = if (parentIsThisMappingRoot) "" else parentRel
            val knowParentPath = FolderTreeExpandCollapseRefreshLocalFxc1
                .canMatchStoredChildrenByParentPath(parentIsThisMappingRoot, rel)
            for (item in items) {
                val byRemote = FolderTreeLocalStore.idsMatch(item.parentRemoteId, parentId)
                val byPath = knowParentPath &&
                    FolderTreeExpandCollapseRefreshLocalFxc1
                        .isDirectChildRelativePath(item.relativePath, rel)
                if (!byRemote && !byPath) continue
                if (item.remoteId.isNotBlank() && isDeletedRemoteId(item.remoteId)) continue
                val unbound = FolderTreeExpandCollapseRefreshLocalFxc1.isUnboundLocalOnly(item.remoteId)
                val id = if (unbound) {
                    FolderTreeExpandCollapseRefreshLocalFxc1.storedLocalOnlyId(item.relativePath, item.remoteId)
                } else {
                    item.remoteId
                }
                if (id.isBlank()) continue
                val name = CloudInteractiveListing.leafName(item.relativePath)
                    .ifBlank { id.take(8) }
                rows.add(Triple(id, name, item.isFolder))
            }
        }
        return FolderTreeLocalStore.folderKidsFromListing(rows)
    }

    /** FTI1 / NFR-SYNC-1: mapped SAF listing off Main; missing path returns empty kids. */
    private suspend fun listMappedLocalDiskChildren(
        rootUri: String,
        relativePath: String
    ): List<CloudInteractiveListing.LocalDiskChild> =
        MappedSafUiListing.listImmediateSoft(localFs, rootUri, relativePath)
            .map {
                CloudInteractiveListing.LocalDiskChild(
                    leafName = it.relativePath.substringAfterLast('/').ifBlank { it.relativePath },
                    isFolder = it.isFolder,
                    lastWriteEpochMs = 0L
                )
            }
            .filter { it.leafName.isNotBlank() }

    /** NFR-SYNC-1: missing SAF path soft-fails empty kids and continues. */
    private suspend fun mappedSafFolderStoreKids(parentId: String): List<FolderTreeLocalStore.StoreKid>? {
        if (!isFolderTreeParentUnderMap(parentId)) return null
        val mirror = resolveTreeFolderMirror(parentId) ?: return emptyList()
        val localKids = listMappedLocalDiskChildren(mirror.rootUri, mirror.relativePath)
        val union = CloudInteractiveListing.mergeMappedLocalFolderTreeKids(
            cloudFolderKids = emptyList(),
            localChildren = localKids,
            mapRelPrefix = mirror.relativePath.replace('\\', '/').trim('/')
        )
        return union.map { FolderTreeLocalStore.StoreKid(it.id, it.name, true) }
    }

    /**
     * LDS1: stamp folder kids from listing-cache + sync metadata + SAF.
     * Returns true when the store knows this parent (including known-empty).
     */
    private suspend fun tryApplyFolderTreeChildrenFromLocalStore(
        parentId: String,
        priorKids: List<CloudFolderTree.Node>?
    ): Boolean {
        if (parentId.isBlank() || CloudFolderTree.isStartupLoadingPlaceholder(parentId)) return false
        val listingPresent = cloudListingDiskCache.hasSavedListing(parentId)
        val listing = if (listingPresent) cloudListingDiskCache.tryLoad(parentId) else emptyList()
        val listingKids = FolderTreeLocalStore.folderKidsFromListing(
            listing
                .filter { !isDeletedRemoteId(it.id) }
                .map { Triple(it.id, it.name, it.isFolder) }
        )
        val metaKnown = isFolderTreeParentMetaKnown(parentId)
        val metaKids = folderTreeMetaFolderKids(parentId)
        val diskKids = if (isSyn1MappedFolderNav(parentId)) {
            storedMappedLocalOnlyFolderKids(parentId)
        } else {
            mappedSafFolderStoreKids(parentId)
        }
        val resolved = FolderTreeLocalStore.tryResolveFolderKids(
            listingCachePresent = listingPresent,
            listingKids = listingKids,
            metaKnown = metaKnown,
            metaKids = metaKids,
            diskFolderKids = diskKids
        )
        if (!resolved.known) return false

        val cloudLeafNames = (
            listing.map { it.name } +
                metaKids.map { it.name }
            )
            .filter { it.isNotBlank() }
            .distinct()
        var mergedKids: List<CloudFolderTree.Node> = resolved.folderKids
        for (n in mergedKids) {
            folderTreeNames[n.id] = n.name
            folderTreeCodes.putIfAbsent(n.id.lowercase(), CloudCodes.CLOUD_FOLDER)
        }
        val omitWrapper = CloudFolderTree.omitBrowseParentWrapper(
            treeRootId = parentId,
            myCloudRootId = cloudRootId,
            treeRootIsCloudRoot = parentId.equals(cloudRootId, ignoreCase = true) ||
                knownCloudRootIds.any { it.equals(parentId, ignoreCase = true) },
            knownCloudRootIds = knownCloudRootIds,
            treeRootName = folderTreeNames.entries
                .firstOrNull { it.key.equals(parentId, ignoreCase = true) }
                ?.value
        )
        if (omitWrapper) {
            val softMaps = softReadyCloudItems(parentId)
            stampFolderTreePresenceFromListingItems(softMaps, parentId)
            val mapSeed = CloudFolderTree.buildFolderNodesFromListingRows(
                softMaps
                    .filter { !CloudVirtualNodes.isVirtual(it.id) }
                    .map { Triple(it.id, it.name, it.isFolder) }
            )
            mergedKids = CloudFolderTree.mergeStackedFolderRoots(
                mergedKids,
                mapSeed,
                parentId,
                knownCloudRootIds
            )
            mergedKids = mergeUnmappedLocalRootTreeNodes(parentId, mergedKids)
            for (n in mergedKids) {
                folderTreeNames[n.id] = n.name
                folderTreeCodes.putIfAbsent(n.id.lowercase(), CloudCodes.CLOUD_FOLDER)
                stampFolderTreePresenceForVisibleRow(n.id)
            }
        }
        val priorReal = priorKids?.filter { !CloudFolderTree.isStartupLoadingPlaceholder(it.id) }
        var kept = CloudFolderTree.preferIncomingFolderKidsOrKeepPrior(priorReal, mergedKids)
        if (isFolderTreeParentUnderMap(parentId)) {
            kept = CloudFolderTree.mergePriorProvisionalLocalOnlyKids(
                priorReal,
                kept,
                CloudInteractiveListing::isProvisionalLocalId
            )
        }
        kept = if (isSyn1MappedFolderNav(parentId)) {
            mergeStoredMappedLocalOnlyTreeKids(parentId, kept)
        } else {
            applyMappedLocalUnionToFolderTreeKids(parentId, kept, cloudLeafNames)
        }
        kept = coalesceCombinedFolderTreeKids(parentId, kept)
        val priorCount = priorReal?.size ?: 0
        folderTreeFolderCount =
            (folderTreeFolderCount - priorCount + kept.size)
                .coerceAtLeast(0)
                .coerceAtMost(CloudFolderTree.DEFAULT_MAX_FOLDERS)
        folderTreeChildren[parentId] = kept
        folderTreeLoaded.add(parentId)
        Log.i("ProtoLinkCloud", "folderTree store-first expand id=$parentId kids=${kept.size}")
        return true
    }

    private suspend fun ensureFolderTreeChildrenLoaded(parentId: String) {
        if (folderTreeLoaded.any { it.equals(parentId, ignoreCase = true) }) return
        // MLC1: do not blank under-map expands solely for DEFAULT_MAX_FOLDERS while disk may have kids.
        if (CloudFolderTree.shouldBlankExpandForFolderCap(
                folderTreeFolderCount,
                CloudFolderTree.DEFAULT_MAX_FOLDERS,
                isFolderTreeParentUnderMap(parentId)
            )
        ) {
            folderTreeChildren[parentId] = emptyList()
            folderTreeLoaded.add(parentId)
            return
        }
        val priorKids = folderTreeChildren.entries
            .firstOrNull { it.key.equals(parentId, ignoreCase = true) }
            ?.value

        // CTV1: provisional local-only tree folder — no Api id; list nested local folders only.
        if (CloudInteractiveListing.isProvisionalLocalId(parentId)) {
            val localOnly = buildMappedLocalOnlyFolderTreeKids(parentId)
            val keptLocal = CloudFolderTree.preferIncomingFolderKidsOrKeepPrior(priorKids, localOnly)
            if (localOnly.isNotEmpty() && keptLocal !== priorKids) {
                folderTreeFolderCount =
                    (folderTreeFolderCount + localOnly.size)
                        .coerceAtMost(CloudFolderTree.DEFAULT_MAX_FOLDERS)
            }
            folderTreeChildren[parentId] = keptLocal
            folderTreeLoaded.add(parentId)
            return
        }

        // QSR1: synthetic browse hub — all configured Notes roots as stacked siblings (no Api).
        if (QuickStoreLocalRootIds.isBrowseHubId(parentId)) {
            val hubKids = buildConfiguredLocalRootItems(priorKids?.map { it.id })
                .map { CloudFolderTree.Node(it.id, it.name) }
            val keptHub = CloudFolderTree.preferIncomingFolderKidsOrKeepPrior(priorKids, hubKids)
            for (n in keptHub) {
                folderTreeNames[n.id] = n.name
                folderTreeCodes.putIfAbsent(n.id.lowercase(), CloudCodes.CLOUD_FOLDER)
                folderTreePresence[n.id] = CloudInteractiveListing.CloudPresenceKind.LocalOnly
                folderTreeUnderMap.removeAll { it.equals(n.id, ignoreCase = true) }
            }
            if (hubKids.isNotEmpty() && keptHub !== priorKids) {
                folderTreeFolderCount =
                    (folderTreeFolderCount + hubKids.size)
                        .coerceAtMost(CloudFolderTree.DEFAULT_MAX_FOLDERS)
            }
            folderTreeChildren[parentId] = coalesceCombinedFolderTreeKids(parentId, keptHub)
            folderTreeLoaded.add(parentId)
            return
        }

        // QSL1/FPI1: unmapped local-only root/child — SAF folders only (no Api); Local chrome.
        if (QuickStoreLocalRootIds.isLocalBrowseId(parentId) ||
            (localOnlyBrowseById.containsKey(parentId) &&
                !isFolderSynced(parentId) &&
                !CloudInteractiveListing.isProvisionalLocalId(parentId))
        ) {
            val qslKids = buildQuickStoreLocalOnlyFolderTreeKids(parentId)
            val keptQsl = CloudFolderTree.preferIncomingFolderKidsOrKeepPrior(priorKids, qslKids)
            if (qslKids.isNotEmpty() && keptQsl !== priorKids) {
                folderTreeFolderCount =
                    (folderTreeFolderCount + qslKids.size)
                        .coerceAtMost(CloudFolderTree.DEFAULT_MAX_FOLDERS)
            }
            folderTreeChildren[parentId] = keptQsl
            folderTreeLoaded.add(parentId)
            return
        }

        // LDS1: paint listing-cache / sync meta / SAF before GetEntities when the store knows kids.
        if (tryApplyFolderTreeChildrenFromLocalStore(parentId, priorKids)) {
            return
        }

        // SYN1: mapped tree kids come from the local DB. Unknown kids wait for Refresh.
        if (isSyn1MappedFolderNav(parentId)) {
            folderTreeChildren[parentId] = priorKids
                ?.filter { !CloudFolderTree.isStartupLoadingPlaceholder(it.id) }
                ?: emptyList()
            folderTreeLoaded.add(parentId)
            return
        }

        // FPI1 / Win parity: values-light tree Ensure — IncludeValues under sync GE flood
        // soft-fails empty and left Notes-only ASAP with no cloud kids (AT-FPI1-5).
        val list = api.getEntities(
            GetEntitiesRequest(
                parentIds = listOf(parentId),
                includeValues = false,
                take = CloudInteractiveListing.PAGE_SIZE
            )
        )
        // UAM1: all cloud leaf names (files + folders) for LocalOnly file-debt under maps.
        val cloudLeafNames = list.mapNotNull {
            CloudInteractiveListing.resolveRowName(it, ::resolveListingMetaName)
                .takeIf { n -> n.isNotBlank() }
        }
        // CSF1: ResolveRowName prefers Name→Code→sync-meta/mapping; never lasting folder-{id}.
        val folderKids = ArrayList<CloudFolderTree.Node>()
        val parentUnderMap = isFolderTreeParentUnderMap(parentId)
        for (e in list.filter { CloudFolderTree.isFolderTreeEntity(it.typeEntityId, it.code) }
            .sortedBy {
                CloudInteractiveListing.resolveRowName(it, ::resolveListingMetaName).lowercase()
            }) {
            // MLC1: under-map soft-truncate exempt — still collect cloud kids for local∪cloud union.
            if (!parentUnderMap && folderTreeFolderCount >= CloudFolderTree.DEFAULT_MAX_FOLDERS) break
            folderTreeCodes[e.id.lowercase()] = e.code ?: CloudCodes.CLOUD_FOLDER
            val name = CloudInteractiveListing.resolveRowName(e, ::resolveListingMetaName)
            folderTreeNames[e.id] = name
            folderKids.add(CloudFolderTree.Node(e.id, name))
            folderTreeFolderCount++
        }
        // E9g / AT-CTV1: empty My Cloud GetEntities → merge mapping Soft Ready orphans so
        // Folders tree paints while Locations strip already shows maps.
        var mergedKids: List<CloudFolderTree.Node> = folderKids
        val omitWrapper = CloudFolderTree.omitBrowseParentWrapper(
            treeRootId = parentId,
            myCloudRootId = cloudRootId,
            treeRootIsCloudRoot = parentId.equals(cloudRootId, ignoreCase = true) ||
                knownCloudRootIds.any { it.equals(parentId, ignoreCase = true) },
            knownCloudRootIds = knownCloudRootIds,
            treeRootName = folderTreeNames.entries
                .firstOrNull { it.key.equals(parentId, ignoreCase = true) }
                ?.value
        )
        if (omitWrapper) {
            val softMaps = softReadyCloudItems(parentId)
            // FSC1 Soft Ready Soft Only: stamp Both+underMap Soft Ready Soft Only before merge.
            stampFolderTreePresenceFromListingItems(softMaps, parentId)
            val mapSeed = CloudFolderTree.buildFolderNodesFromListingRows(
                softMaps
                    .filter { !CloudVirtualNodes.isVirtual(it.id) }
                    .map { Triple(it.id, it.name, it.isFolder) }
            )
            mergedKids = CloudFolderTree.mergeStackedFolderRoots(
                folderKids,
                mapSeed,
                parentId,
                knownCloudRootIds
            )
            // QSL1/QSN1: unmapped Notes SAF roots as stacked depth-0 siblings.
            mergedKids = mergeUnmappedLocalRootTreeNodes(parentId, mergedKids)
            for (n in mergedKids) {
                folderTreeNames[n.id] = n.name
                folderTreeCodes.putIfAbsent(n.id.lowercase(), CloudCodes.CLOUD_FOLDER)
                stampFolderTreePresenceForVisibleRow(n.id)
            }
        }
        // CTD1: empty GetEntities mid Soft Ready/Sync must not blank E9g → collapse Folders panel.
        // Drop CTS1 Loading placeholder from prior so Soft Ready / Api can replace it.
        val priorReal = priorKids
            ?.filter { !CloudFolderTree.isStartupLoadingPlaceholder(it.id) }
        var kept = CloudFolderTree.preferIncomingFolderKidsOrKeepPrior(priorReal, mergedKids)
        if (kept !== mergedKids && kept !== folderKids) {
            // Kept prior real kids — undo count bumps from this empty/partial pass.
            folderTreeFolderCount =
                (folderTreeFolderCount - folderKids.size).coerceAtLeast(0)
        } else if (mergedKids !== folderKids) {
            val added = (mergedKids.size - folderKids.size).coerceAtLeast(0)
            if (added > 0) {
                folderTreeFolderCount =
                    (folderTreeFolderCount + added)
                        .coerceAtMost(CloudFolderTree.DEFAULT_MAX_FOLDERS)
            }
        }
        // MLC1 Soft Ready honesty: non-empty Api must not drop prior provisional LocalOnly under-map kids.
        if (isFolderTreeParentUnderMap(parentId)) {
            kept = CloudFolderTree.mergePriorProvisionalLocalOnlyKids(
                priorReal,
                kept,
                CloudInteractiveListing::isProvisionalLocalId
            )
        }
        // CTV1/MLC1: under a mapping, union local-disk/SAF folders + presence.
        // Runs even when cloud kids were soft-truncated at DEFAULT_MAX_FOLDERS.
        val beforeMergeCount = kept.size
        kept = applyMappedLocalUnionToFolderTreeKids(parentId, kept, cloudLeafNames)
        kept = coalesceCombinedFolderTreeKids(parentId, kept)
        val addedLocalOnly = (kept.size - beforeMergeCount).coerceAtLeast(0)
        if (addedLocalOnly > 0) {
            folderTreeFolderCount =
                (folderTreeFolderCount + addedLocalOnly)
                    .coerceAtMost(CloudFolderTree.DEFAULT_MAX_FOLDERS)
        }
        folderTreeChildren[parentId] = kept
        folderTreeLoaded.add(parentId)
    }

    /** CTV1: resolve SAF/file mirror for a Folders-tree parent (mapped / cached / breadcrumb). */
    private fun resolveTreeFolderMirror(folderId: String): CloudFolderDelete.MirrorTarget? {
        folderTreeMirror.entries
            .firstOrNull { it.key.equals(folderId, ignoreCase = true) }
            ?.value
            ?.let { return it }

        val mappings = mappingStore.load()
        val selfMap = mappings.firstOrNull {
            it.cloudFolderId.equals(folderId, ignoreCase = true) && it.localPath.isNotBlank()
        }
        if (selfMap != null) {
            val mirror = CloudFolderDelete.MirrorTarget(
                rootUri = selfMap.localPath,
                relativePath = "",
                isMappedRoot = true
            )
            folderTreeMirror[folderId] = mirror
            return mirror
        }

        if (CloudInteractiveListing.isProvisionalLocalId(folderId)) {
            val rel = folderTreeLocalRelPath.entries
                .firstOrNull { it.key.equals(folderId, ignoreCase = true) }
                ?.value
                ?.replace('\\', '/')
                ?.trim('/')
            if (!rel.isNullOrBlank()) {
                val rootMap = mappings.firstOrNull { it.localPath.isNotBlank() } ?: return null
                val mirror = CloudFolderDelete.MirrorTarget(
                    rootUri = rootMap.localPath,
                    relativePath = rel,
                    isMappedRoot = false
                )
                folderTreeMirror[folderId] = mirror
                return mirror
            }
        }

        val fromListing = resolveListedFolderMirror(
            folderId,
            _state.value.breadcrumb,
            mappings
        )
        if (fromListing != null) {
            folderTreeMirror[folderId] = fromListing
            return fromListing
        }

        val parentEntry = folderTreeChildren.entries.firstOrNull { (_, kids) ->
            kids.any { it.id.equals(folderId, ignoreCase = true) }
        } ?: return null
        val parentMirror = resolveTreeFolderMirror(parentEntry.key) ?: return null
        val leaf = folderTreeNames.entries
            .firstOrNull { it.key.equals(folderId, ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: return null
        val childRel = listOf(parentMirror.relativePath, leaf)
            .filter { it.isNotBlank() }
            .joinToString("/")
            .replace('\\', '/')
            .trim('/')
        val mirror = CloudFolderDelete.MirrorTarget(
            rootUri = parentMirror.rootUri,
            relativePath = childRel,
            isMappedRoot = false
        )
        folderTreeMirror[folderId] = mirror
        return mirror
    }

    /**
     * CTV1/FPI1: under a mapping, merge local-disk/SAF folders into Folders-tree kids and stamp presence.
     * Unmapped Api kids → CloudOnly tree chrome (FPI1). Missing path / SAF soft-fails empty local (NFR-SYNC-1).
     * UAM1: stamp parent file-debt from LocalOnly files vs [cloudLeafNames].
     */
    private suspend fun applyMappedLocalUnionToFolderTreeKids(
        parentId: String,
        cloudKids: List<CloudFolderTree.Node>,
        cloudLeafNames: List<String>? = null
    ): List<CloudFolderTree.Node> {
        val mirror = resolveTreeFolderMirror(parentId)
        val parentUnderMap = isFolderTreeParentUnderMap(parentId)
        if (mirror == null || !parentUnderMap) {
            folderTreeFileDebt.removeAll { it.equals(parentId, ignoreCase = true) }
            for (n in cloudKids) {
                if (CloudFolderTree.isStartupLoadingPlaceholder(n.id)) continue
                stampFolderTreePresenceForVisibleRow(n.id)
            }
            return cloudKids
        }

        val localKids = listMappedLocalDiskChildren(mirror.rootUri, mirror.relativePath)

        stampFolderTreeFileDebt(
            parentId,
            localKids,
            cloudLeafNames ?: cloudKids.map { it.name }
        )

        val mapRelPrefix = mirror.relativePath.replace('\\', '/').trim('/')
        val union = CloudInteractiveListing.mergeMappedLocalFolderTreeKids(
            cloudFolderKids = cloudKids.map { it.id to it.name },
            localChildren = localKids,
            mapRelPrefix = mapRelPrefix
        )

        val result = ArrayList<CloudFolderTree.Node>(union.size)
        for (row in union) {
            folderTreeNames[row.id] = row.name
            folderTreeCodes.putIfAbsent(row.id.lowercase(), CloudCodes.CLOUD_FOLDER)
            folderTreePresence[row.id] = row.presence
            folderTreeUnderMap.add(row.id)
            if (!row.localRelativePath.isNullOrBlank()) {
                folderTreeLocalRelPath[row.id] = row.localRelativePath
            }
            val childRel = listOf(mirror.relativePath, row.name)
                .filter { it.isNotBlank() }
                .joinToString("/")
                .replace('\\', '/')
                .trim('/')
            folderTreeMirror[row.id] = CloudFolderDelete.MirrorTarget(
                rootUri = mirror.rootUri,
                relativePath = childRel,
                isMappedRoot = false
            )
            // Mapped cloud folder that is itself a map root keeps its LocalPath.
            val selfMap = mappingStore.load().firstOrNull {
                it.cloudFolderId.equals(row.id, ignoreCase = true) && it.localPath.isNotBlank()
            }
            if (selfMap != null) {
                folderTreeMirror[row.id] = CloudFolderDelete.MirrorTarget(
                    rootUri = selfMap.localPath,
                    relativePath = "",
                    isMappedRoot = true
                )
            }
            result.add(CloudFolderTree.Node(row.id, row.name))
        }

        // FTM1 Incomplete→complete: after under-map union for a SyncMapping parent, parent chrome
        // is Mapped (Both) — Soft Ready Soft Only may have left Unknown gray until this Ensure.
        if (isFolderSynced(parentId)) {
            folderTreePresence[parentId] = CloudInteractiveListing.CloudPresenceKind.Both
            folderTreeUnderMap.add(parentId)
        }

        return result
    }

    /** CTV1: expand a provisional local-only tree folder — nested stored kids only (SYN1). */
    private suspend fun buildMappedLocalOnlyFolderTreeKids(parentId: String): List<CloudFolderTree.Node> {
        val stored = collectFxc1StoredMetaChildren(parentId)
            .filter { it.isFolder }
            .map { meta ->
                val id = FolderTreeExpandCollapseRefreshLocalFxc1.storedLocalOnlyId(
                    meta.relativePath,
                    meta.remoteId
                ).ifBlank { meta.remoteId }
                val name = CloudInteractiveListing.leafName(meta.relativePath).ifBlank { meta.relativePath }
                folderTreeNames[id] = name
                folderTreeCodes.putIfAbsent(id.lowercase(), CloudCodes.CLOUD_FOLDER)
                folderTreePresence[id] = CloudInteractiveListing.CloudPresenceKind.LocalOnly
                folderTreeUnderMap.add(id)
                folderTreeLocalRelPath[id] = meta.relativePath
                CloudFolderTree.Node(id, name)
            }
        if (stored.isNotEmpty() || isSyn1MappedFolderNav(parentId)) return stored
        val mirror = resolveTreeFolderMirror(parentId) ?: return emptyList()
        val localKids = listMappedLocalDiskChildren(mirror.rootUri, mirror.relativePath)
        // UAM1: provisional LocalOnly tree has no cloud kids — any local file is file-debt.
        stampFolderTreeFileDebt(parentId, localKids, emptyList())
        val mapRelPrefix = mirror.relativePath.replace('\\', '/').trim('/')
        val union = CloudInteractiveListing.mergeMappedLocalFolderTreeKids(
            cloudFolderKids = emptyList(),
            localChildren = localKids,
            mapRelPrefix = mapRelPrefix
        )
        return union.map { row ->
            folderTreeNames[row.id] = row.name
            folderTreeCodes.putIfAbsent(row.id.lowercase(), CloudCodes.CLOUD_FOLDER)
            folderTreePresence[row.id] = row.presence
            folderTreeUnderMap.add(row.id)
            if (!row.localRelativePath.isNullOrBlank()) {
                folderTreeLocalRelPath[row.id] = row.localRelativePath
            }
            val childRel = listOf(mirror.relativePath, row.name)
                .filter { it.isNotBlank() }
                .joinToString("/")
                .replace('\\', '/')
                .trim('/')
            folderTreeMirror[row.id] = CloudFolderDelete.MirrorTarget(
                rootUri = mirror.rootUri,
                relativePath = childRel,
                isMappedRoot = false
            )
            CloudFolderTree.Node(row.id, row.name)
        }
    }

    /** QSL1/FPI1: expand unmapped Notes SAF tree — nested folders stamp Local chrome. */
    private suspend fun buildQuickStoreLocalOnlyFolderTreeKids(parentId: String): List<CloudFolderTree.Node> {
        val ref = localOnlyBrowseById[parentId] ?: return emptyList()
        val kids = listLocalOnlyChildren(ref.treeUri, ref.documentId, rootUri = ref.treeUri)
        val result = ArrayList<CloudFolderTree.Node>()
        for (kid in kids) {
            if (!kid.isFolder) continue
            folderTreeNames[kid.id] = kid.name
            folderTreeCodes.putIfAbsent(kid.id.lowercase(), CloudCodes.CLOUD_FOLDER)
            folderTreePresence[kid.id] = CloudInteractiveListing.CloudPresenceKind.LocalOnly
            folderTreeUnderMap.removeAll { it.equals(kid.id, ignoreCase = true) }
            result.add(CloudFolderTree.Node(kid.id, kid.name))
        }
        return result
    }

    private fun mappingOwnsSyn1Folder(
        mapping: ru.protolink.communicator.data.CloudSyncMappingDto,
        folderId: String
    ): Boolean {
        if (mapping.cloudFolderId.equals(folderId, ignoreCase = true)) return true
        val compact = mapping.cloudFolderId.replace("-", "")
        if (CloudInteractiveListing.isProvisionalLocalId(folderId)) {
            val storedIds = runCatching { metadataStore.getAll(compact) }.getOrDefault(emptyList())
                .map {
                    FolderTreeExpandCollapseRefreshLocalFxc1.storedLocalOnlyId(
                        it.relativePath,
                        it.remoteId
                    )
                }
            if (FolderTreeExpandCollapseRefreshLocalFxc1.mappingOwnsProvisionalLocalOnly(
                    folderId,
                    storedIds
                )
            ) {
                return true
            }
        }
        val self = runCatching { metadataStore.findByRemoteId(folderId) }.getOrNull()
        if (self != null) {
            return self.mappingId.replace("-", "").equals(compact, ignoreCase = true) ||
                self.mappingId.equals(mapping.cloudFolderId, ignoreCase = true)
        }
        val mirror = resolveTreeFolderMirror(folderId) ?: return false
        return mapping.localPath.isNotBlank() &&
            mapping.localPath.equals(mirror.rootUri, ignoreCase = true)
    }

    private fun storedMappedLocalOnlyFolderKids(parentId: String): List<FolderTreeLocalStore.StoreKid> =
        collectFxc1StoredMetaChildren(parentId)
            .filter { it.isFolder && FolderTreeExpandCollapseRefreshLocalFxc1.isUnboundLocalOnly(it.remoteId) }
            .map { meta ->
                val id = FolderTreeExpandCollapseRefreshLocalFxc1.storedLocalOnlyId(
                    meta.relativePath,
                    meta.remoteId
                )
                val name = CloudInteractiveListing.leafName(meta.relativePath).ifBlank { meta.relativePath }
                FolderTreeLocalStore.StoreKid(id, name, true)
            }
            .filter { it.id.isNotBlank() && it.name.isNotBlank() }

    private fun mergeStoredMappedLocalOnlyTreeKids(
        parentId: String,
        cloudKids: List<CloudFolderTree.Node>
    ): List<CloudFolderTree.Node> {
        val result = cloudKids.toMutableList()
        val seen = result.map { it.name.trim().lowercase() }.filter { it.isNotEmpty() }.toHashSet()
        for (kid in storedMappedLocalOnlyFolderKids(parentId)) {
            val leaf = kid.name.trim().lowercase()
            if (leaf.isNotEmpty() && leaf in seen) continue
            if (leaf.isNotEmpty()) seen.add(leaf)
            folderTreeNames[kid.id] = kid.name
            folderTreeCodes.putIfAbsent(kid.id.lowercase(), CloudCodes.CLOUD_FOLDER)
            folderTreePresence[kid.id] = CloudInteractiveListing.CloudPresenceKind.LocalOnly
            folderTreeUnderMap.add(kid.id)
            result.add(CloudFolderTree.Node(kid.id, kid.name))
        }
        return result
    }

    private fun isFolderSynced(folderId: String): Boolean =
        mappingStore.load().any { it.cloudFolderId.equals(folderId, ignoreCase = true) }

    private fun isFolderTreeParentUnderMap(parentId: String): Boolean {
        if (parentId.isBlank()) return false
        if (isFolderSynced(parentId)) return true
        if (CloudInteractiveListing.isProvisionalLocalId(parentId)) return true
        return folderTreeUnderMap.any { it.equals(parentId, ignoreCase = true) }
    }

    /**
     * LCO2: presence-filter folder-tree kids before DFS projection (Combined = identity).
     * Startup placeholders always kept so ▸ loading chrome stays honest.
     */
    private fun projectFolderTreeChildrenForLook(): Map<String, List<CloudFolderTree.Node>> {
        val mode = _state.value.folderLookMode
        if (mode == FolderLookMode.Combined) return folderTreeChildren
        val projected = linkedMapOf<String, List<CloudFolderTree.Node>>()
        for ((parent, kids) in folderTreeChildren) {
            projected[parent] = kids.filter { kid ->
                CloudFolderTree.isStartupLoadingPlaceholder(kid.id) ||
                    CloudLookFilter.isVisible(
                        CloudLookFilter.resolveMappedLookPresence(
                            folderTreePresence.entries
                                .firstOrNull { it.key.equals(kid.id, ignoreCase = true) }
                                ?.value
                                ?: CloudInteractiveListing.CloudPresenceKind.Unknown,
                            folderTreePresence.entries
                                .firstOrNull { it.key.equals(kid.id, ignoreCase = true) }
                                ?.value,
                            kid.id.isNotBlank() &&
                                !CloudInteractiveListing.isProvisionalLocalId(kid.id) &&
                                !QuickStoreLocalRootIds.isLocalBrowseId(kid.id)
                        ),
                        mode
                    )
            }
        }
        return projected
    }

    /** FPI1: ensure visible stacked roots have Local / Cloud / Mapped chrome before paint. */
    private fun stampFolderTreePresenceForVisibleRow(id: String) {
        if (id.isBlank() || CloudFolderTree.isStartupLoadingPlaceholder(id)) return
        if (QuickStoreLocalRootIds.isLocalBrowseId(id)) {
            folderTreePresence[id] = CloudInteractiveListing.CloudPresenceKind.LocalOnly
            folderTreeUnderMap.removeAll { it.equals(id, ignoreCase = true) }
            return
        }
        if (isFolderSynced(id)) {
            folderTreeUnderMap.add(id)
            val cur = folderTreePresence.entries
                .firstOrNull { it.key.equals(id, ignoreCase = true) }
                ?.value
            // FSC1 Soft Ready Soft Only + FTM1 complete: SyncMapping Soft Ready Soft Only is known
            // Mapped (Both). Incomplete gray is for under-map Unknown kids (resolveFolderTreeChrome),
            // not Soft Ready Soft Only roots stuck Unknown forever after Soft Ready seed.
            // Keep LocalOnly (UAM1 bang / MappedNotSynced honesty under map).
            if (cur == null ||
                cur == CloudInteractiveListing.CloudPresenceKind.Unknown ||
                cur == CloudInteractiveListing.CloudPresenceKind.CloudOnly
            ) {
                folderTreePresence[id] = CloudInteractiveListing.CloudPresenceKind.Both
            }
            return
        }

        // UAM1 AT-UAM1-3 + LNA1: provisional ⇒ LocalOnly presence (Soft Ready Both must not hide
        // bang when already under a sync map via listing stamp). Do not invent underSyncMap from
        // provisional id alone — yellow Local chrome is correct when not under a map.
        if (CloudInteractiveListing.isProvisionalLocalId(id)) {
            folderTreePresence[id] = CloudInteractiveListing.CloudPresenceKind.LocalOnly
            return
        }
        val cur = folderTreePresence.entries
            .firstOrNull { it.key.equals(id, ignoreCase = true) }
            ?.value
        if (cur == null || cur == CloudInteractiveListing.CloudPresenceKind.Unknown) {
            folderTreePresence[id] = CloudInteractiveListing.CloudPresenceKind.CloudOnly
            folderTreeUnderMap.removeAll { it.equals(id, ignoreCase = true) }
        }
    }

    private fun rebuildFolderTreeRows() {
        // SMP1 Phase 2: next status update starts only after the previous completes.
        FolderTreeStatusCadence.run(folderTreeStatusBusy, folderTreeStatusQueued) {
            rebuildFolderTreeRowsCore()
        }
    }

    private fun rebuildFolderTreeRowsCore() {
        val treeRoot = folderTreeRootId
        if (treeRoot.isNullOrBlank()) {
            if (_state.value.cloudFolderTree.isNotEmpty()) {
                _state.update { s -> s.copy(cloudFolderTree = emptyList()) }
            }
            return
        }
        val openFile = _state.value.cloudOpenFile
        val selected = CloudFolderTree.selectedFolderId(
            isFileOpen = openFile != null,
            openEntityId = if (openFile != null) openFile.id else currentFolderId,
            parentFolderId = openFile?.parentFolderId ?: currentFolderId
        )
        val treeRootCode = folderTreeCodes.entries
            .firstOrNull { it.key.equals(treeRoot, ignoreCase = true) }
            ?.value
        val rootName = folderTreeNames.entries
            .firstOrNull { it.key.equals(treeRoot, ignoreCase = true) }
            ?.value
            ?: _state.value.breadcrumb.firstOrNull { it.first.equals(treeRoot, ignoreCase = true) }
                ?.second
        val omitWrapper = CloudFolderTree.omitBrowseParentWrapper(
            treeRootId = treeRoot,
            myCloudRootId = cloudRootId,
            treeRootIsCloudRoot = CloudEntityClassify.isCloudRootCode(treeRootCode)
                || treeRoot.equals(cloudRootId, ignoreCase = true),
            knownCloudRootIds = knownCloudRootIds,
            treeRootName = rootName
        )
        // LCO2: filter kids by presence before DFS so tree + contents share the same look.
        val childrenForLook = projectFolderTreeChildrenForLook()
        val visible = if (omitWrapper) {
            // E9g: My Cloud children as sequential depth-0 stacked trees (no wrapper row).
            CloudFolderTree.projectVisibleStackedChildren(
                browseParentId = treeRoot,
                childrenByParent = childrenForLook,
                expandedIds = folderTreeExpanded,
                loadedParentIds = folderTreeLoaded,
                selectedId = selected,
                loadingIds = folderTreeLoading
            )
        } else {
            CloudFolderTree.projectVisible(
                root = CloudFolderTree.Node(treeRoot, rootName ?: "Cloud"),
                childrenByParent = childrenForLook,
                expandedIds = folderTreeExpanded,
                loadedParentIds = folderTreeLoaded,
                selectedId = selected,
                loadingIds = folderTreeLoading
            )
        }
        val stamped = visible.map { row ->
            stampFolderTreePresenceForVisibleRow(row.id)
            val presence = folderTreePresence.entries
                .firstOrNull { it.key.equals(row.id, ignoreCase = true) }
                ?.value
                ?: CloudInteractiveListing.CloudPresenceKind.Unknown
            // LNA1: provisional / QSL1 local-browse ids are NOT underSyncMap by id alone —
            // propagateUnderSyncMapByDepth inherits real map ancestry; listing stamp owns under-map kids.
            val underMap = folderTreeUnderMap.any { it.equals(row.id, ignoreCase = true) } ||
                isFolderSynced(row.id)
            Triple(row, presence, underMap)
        }
        // SNL1: nested kids under a Mapped/synced ancestor inherit UnderSyncMap (never yellow Local).
        val depths = stamped.map { it.first.depth }
        val underPropagated = CloudInteractiveListing.propagateUnderSyncMapByDepth(
            depths,
            stamped.map { it.third }
        )
        val baseChrome = stamped.mapIndexed { i, triple ->
            CloudInteractiveListing.resolveFolderTreeChrome(triple.second, underPropagated[i])
        }
        val rolledVisible = CloudInteractiveListing.applyFolderTreeChromeRollup(depths, baseChrome)
        val folderTreeKidsOf: (String) -> Iterable<String>? = { parent ->
            folderTreeChildren.entries
                .firstOrNull { it.key.equals(parent, ignoreCase = true) }
                ?.value
                ?.filter { !CloudFolderTree.isStartupLoadingPlaceholder(it.id) }
                ?.map { it.id }
        }
        val folderTreeBaseChromeOf: (String) -> CloudInteractiveListing.FolderTreeChromeKind = { childId ->
            val presence = folderTreePresence.entries
                .firstOrNull { it.key.equals(childId, ignoreCase = true) }
                ?.value
                ?: CloudInteractiveListing.CloudPresenceKind.Unknown
            val under = folderTreeUnderMap.any { it.equals(childId, ignoreCase = true) } ||
                isFolderSynced(childId)
            CloudInteractiveListing.resolveFolderTreeChrome(presence, under)
        }
        // FSC1: collapsed not-synced kids are absent from visible DFS — still roll Mapped→red.
        val rolled = rolledVisible.mapIndexed { i, chrome ->
            CloudInteractiveListing.applyCachedChromeRollupIfMapped(
                chrome,
                stamped[i].first.id,
                folderTreeKidsOf,
                folderTreeBaseChromeOf
            )
        }
        // UAM1: self LocalOnly-under-map OR stamped debt (files+folders, ancestor-expanded)
        // OR cached collapsed descendants; then OR rollup across visible depths.
        val debtIds = resolveFolderTreeSyncAttentionDebtIds()
        val selfAttention = stamped.mapIndexed { i, triple ->
            val rowId = triple.first.id
            CloudInteractiveListing.needsSyncAttention(triple.second, underPropagated[i]) ||
                debtIds.contains(rowId.lowercase()) ||
                CloudInteractiveListing.hasCachedDescendantSyncAttention(
                    rootId = rowId,
                    childrenOf = folderTreeKidsOf,
                    nodeHasSelfAttention = { childId ->
                        val presence = folderTreePresence.entries
                            .firstOrNull { it.key.equals(childId, ignoreCase = true) }
                            ?.value
                            ?: CloudInteractiveListing.CloudPresenceKind.Unknown
                        // LNA1: provisional id alone ≠ underSyncMap for needsSyncAttention.
                        val under = folderTreeUnderMap.any { it.equals(childId, ignoreCase = true) } ||
                            isFolderSynced(childId)
                        CloudInteractiveListing.needsSyncAttention(presence, under) ||
                            debtIds.contains(childId.lowercase())
                    }
                )
        }
        val attention = CloudInteractiveListing.applySyncAttentionRollup(depths, selfAttention)
        val nextRows = stamped.mapIndexed { i, triple ->
            val row = triple.first
            val resolved = baseChrome[i]
            val painted = rolled[i]
            CloudFolderTreeRow(
                id = row.id,
                name = row.name,
                depth = row.depth,
                selected = row.selected,
                isExpanded = row.isExpanded,
                canExpand = row.canExpand,
                isLoading = row.isLoading,
                presence = triple.second,
                underSyncMap = underPropagated[i],
                chromeRollup = if (painted != resolved) painted else null,
                folderContentKind = resolveFolderTreeContentKind(row.id),
                // LNA1: Local chrome ⇒ never bang (gate after debt/rollup).
                showSyncAttention = CloudInteractiveListing.showSyncAttentionForResolvedChrome(
                    painted,
                    attention[i]
                )
            )
        }
        // FTI1: patch add/remove/change; keep unchanged row identity; skip emit when nothing moved.
        _state.update { s ->
            val patched = FolderTreeRowPatch.reconcileById(s.cloudFolderTree, nextRows) { it.id }
            if (patched === s.cloudFolderTree) s else s.copy(cloudFolderTree = patched)
        }
    }

    private fun resetFolderTreeCache() {
        folderTreeChildren.clear()
        folderTreeNames.clear()
        folderTreePresence.clear()
        folderTreeUnderMap.clear()
        folderTreeFileDebt.clear()
        folderTreeMirror.clear()
        folderTreeLocalRelPath.clear()
        folderTreeContentKind.clear()
        folderTreeContentKindInFlight.clear()
        folderTreeExpanded.clear()
        folderTreeLoaded.clear()
        folderTreeLoading.clear()
        folderTreeFolderCount = 0
    }

    /**
     * RSC1: QS1 Decide → content kind for lasting tree glyph. Missing/Cloud-only path → Plain
     * (NFR-SYNC-1 soft continue). Cached per tree id until [resetFolderTreeCache].
     */
    private fun resolveFolderTreeContentKind(folderId: String): CloudInteractiveListing.FolderContentKind {
        if (folderId.isBlank() || CloudFolderTree.isStartupLoadingPlaceholder(folderId)) {
            return CloudInteractiveListing.FolderContentKind.Plain
        }
        folderTreeContentKind.entries
            .firstOrNull { it.key.equals(folderId, ignoreCase = true) }
            ?.value
            ?.let { return it }

        // FXC1 Refresh: glyphs from stored local-DB kids only. No SAF detect.
        if (fxc1RefreshPaintActive) {
            val kind = detectMappedFolderTreeContentKindFromStore(folderId)
            folderTreeContentKind[folderId] = kind
            return kind
        }

        // FTI1: do not list SAF on Main during rebuild; slightly stale Plain until IO detect.
        prefetchFolderTreeContentKind(folderId)
        return CloudInteractiveListing.FolderContentKind.Plain
    }

    private fun prefetchFolderTreeContentKind(folderId: String) {
        val key = folderId.lowercase()
        if (!folderTreeContentKindInFlight.add(key)) return
        viewModelScope.launch {
            val kind = try {
                if (fxc1RefreshPaintActive) {
                    detectMappedFolderTreeContentKindFromStore(folderId)
                } else {
                    withContext(Dispatchers.IO) { detectFolderTreeContentKind(folderId) }
                }
            } catch (e: Exception) {
                Log.w("ProtoLinkCloud", "RSC1 content soft-fail for $folderId: ${e.message}")
                CloudInteractiveListing.FolderContentKind.Plain
            }
            folderTreeContentKind[folderId] = kind
            folderTreeContentKindInFlight.remove(key)
            rebuildFolderTreeRows()
        }
    }

    private fun detectFolderTreeContentKind(folderId: String): CloudInteractiveListing.FolderContentKind {
        if (isSyn1MappedFolderNav(folderId)) {
            return detectMappedFolderTreeContentKindFromStore(folderId)
        }
        val qslRef = localOnlyBrowseById.entries
            .firstOrNull { it.key.equals(folderId, ignoreCase = true) }
            ?.value
        val treeUri: Uri
        val folderDocId: String
        if (qslRef != null) {
            treeUri = Uri.parse(qslRef.treeUri)
            folderDocId = qslRef.documentId
                ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                ?: return CloudInteractiveListing.FolderContentKind.Plain
        } else {
            val mirror = resolveTreeFolderMirror(folderId)
                ?: return CloudInteractiveListing.FolderContentKind.Plain
            if (mirror.rootUri.isBlank()) {
                return CloudInteractiveListing.FolderContentKind.Plain
            }
            treeUri = Uri.parse(mirror.rootUri)
            folderDocId = runCatching {
                if (mirror.relativePath.isBlank()) {
                    DocumentsContract.getTreeDocumentId(treeUri)
                } else {
                    NotesTreeBuilder.folderDocumentId(treeUri, mirror.relativePath)
                }
            }.getOrNull() ?: return CloudInteractiveListing.FolderContentKind.Plain
        }
        if (folderDocId.isBlank()) {
            return CloudInteractiveListing.FolderContentKind.Plain
        }

        val entries = SafTreeLister.listChildren(appContext, treeUri, folderDocId)
        val hasIndex = SafTreeLister.findIndexHtml(entries) != null ||
            SafTreeLister.findIndexHtmlByGuess(appContext, treeUri, folderDocId) != null
        val children = entries.map { e ->
            val childHasIndex = if (e.isDirectory) {
                SafTreeLister.resolveIndexHtml(appContext, treeUri, e.documentId) != null
            } else {
                false
            }
            QuickStoreNotesChild(
                name = e.name,
                isDirectory = e.isDirectory,
                hasIndex = childHasIndex
            )
        }
        val mode = QuickStoreNotesPaneVisibility.decide(hasIndex, children)
        return CloudInteractiveListing.folderContentKindFromQuickStoreMode(mode)
    }

    /** SYN1: mapped tree glyphs read stored local-DB kids, not SAF. */
    private fun detectMappedFolderTreeContentKindFromStore(
        folderId: String
    ): CloudInteractiveListing.FolderContentKind {
        val kids = collectFxc1StoredMetaChildren(folderId)
        val hasIndex = kids.any {
            !it.isFolder && CloudInteractiveListing.leafName(it.relativePath)
                .let { n -> n.equals("index.html", true) || n.equals("index.htm", true) }
        }
        val children = kids.map { meta ->
            val name = CloudInteractiveListing.leafName(meta.relativePath).ifBlank { meta.relativePath }
            val childHasIndex = meta.isFolder && collectFxc1StoredMetaChildren(
                if (SyncMetaRemoteIdBound(meta.remoteId)) meta.remoteId
                else FolderTreeExpandCollapseRefreshLocalFxc1.storedLocalOnlyId(meta.relativePath, meta.remoteId)
            ).any {
                !it.isFolder && CloudInteractiveListing.leafName(it.relativePath)
                    .let { n -> n.equals("index.html", true) || n.equals("index.htm", true) }
            }
            QuickStoreNotesChild(
                name = name,
                isDirectory = meta.isFolder,
                hasIndex = childHasIndex
            )
        }
        val mode = QuickStoreNotesPaneVisibility.decide(hasIndex, children)
        return CloudInteractiveListing.folderContentKindFromQuickStoreMode(mode)
    }

    private fun SyncMetaRemoteIdBound(remoteId: String): Boolean =
        ru.protolink.communicator.sync.engine.SyncMetaRemoteIdUniqueness.isBound(remoteId)

    private fun clearFolderTree() {
        if (_state.value.cloudFolderTree.isEmpty() && folderTreeRootId == null) return
        folderTreeRootId = null
        resetFolderTreeCache()
        _state.update { s -> s.copy(cloudFolderTree = emptyList()) }
    }

    fun copyCanonicalLink(entityId: String?) {
        val id = entityId?.takeIf { it.isNotBlank() && !CloudVirtualNodes.isVirtual(it) } ?: return
        val url = ShareSheetLogic.buildCanonicalLink(_state.value.settings.publicSiteBaseUrl, id)
        copyTextToClipboard(url, ShareSheetStrings.copied(uiLang()))
    }

    /** Cloud row: copy entity Guid D (not URL). No-op for virtual hub rows / invalid ids. */
    fun copyEntityId(entityId: String?) {
        if (entityId.isNullOrBlank() || CloudVirtualNodes.isVirtual(entityId)) return
        val text = ShareAccountStrings.formatEntityIdForClipboard(entityId) ?: return
        copyTextToClipboard(text, ShareAccountStrings.copiedLabel(uiLang()))
    }

    fun copyMyUserId() {
        val id = auth.current()?.userId ?: return
        copyTextToClipboard(id, ShareAccountStrings.copiedLabel(uiLang()))
    }

    /** Messenger: copy contact user id (D format). No-op / clear status when unresolved. */
    fun copyContactUserId(userId: String?) {
        val text = ShareAccountStrings.formatUserIdForClipboard(userId)
        if (text == null) {
            _state.update { it.copy(status = "") }
            return
        }
        copyTextToClipboard(text, ShareAccountStrings.copiedLabel(uiLang()))
    }

    /** Messenger: open contact public user home in browser. No-op when Guid unresolved. */
    fun openContactInformation(userId: String?) {
        val id = ShareAccountStrings.formatUserIdForClipboard(userId) ?: return
        val url = ShareSheetLogic.buildCanonicalLink(_state.value.settings.publicSiteBaseUrl, id)
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        } catch (e: Exception) {
            Log.w("ProtoLinkMessenger", "open contact information failed", e)
            _state.update { it.copy(status = "Could not open browser") }
        }
    }

    private fun copyTextToClipboard(text: String, status: String) {
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("ProtoLink", text))
        _state.update { it.copy(status = status) }
    }

    fun openShareSheet(
        entityId: String?,
        entityName: String?,
        isFolder: Boolean,
        childCount: Int = 0,
        isNote: Boolean = false
    ) {
        val id = entityId?.takeIf { it.isNotBlank() && !CloudVirtualNodes.isVirtual(it) } ?: return
        val online = isNetworkAvailable()
        val name = entityName?.takeIf { it.isNotBlank() } ?: id.take(8)
        _state.update {
            it.copy(
                shareSheet = ShareSheetUiState(
                    isOpen = true,
                    entityId = id,
                    entityName = name,
                    isFolder = isFolder,
                    isNote = isNote,
                    childCount = if (isFolder) childCount else 0,
                    canEdit = true,
                    isOnline = online,
                    isLoading = online
                )
            )
        }
        if (online) loadShareSheet() else {
            _state.update { s -> s.copy(shareSheet = s.shareSheet.copy(isLoading = false)) }
        }
    }

    /** Same E2 gate as Copy link (AC-NS-1 / AT-S47): Cloud-linked note folder RemoteId. */
    fun tryResolveNotesRemoteId(relativePath: String?): String? {
        val notesRoot = NotesRootSettings.resolveSelected(_state.value.settings)
        val mappings = mappingStore.load()
        return NoteRemoteIdResolver.resolve(
            notesRootUri = notesRoot,
            noteRelativePath = relativePath,
            mappings = mappings
        ) { mappingId ->
            runCatching { metadataStore.getAll(mappingId) }.getOrDefault(emptyList())
        }
    }

    fun canOpenShareForNotesRow(row: NoteTreeRow): Boolean =
        tryResolveNotesRemoteId(row.relativePath) != null

    fun showsExternalShareForNotesRow(row: NoteTreeRow): Boolean {
        val id = tryResolveNotesRemoteId(row.relativePath)?.lowercase() ?: return false
        return notesExternalShareByRemoteId[id] == true
    }

    fun openShareForNotesRow(row: NoteTreeRow) {
        val id = tryResolveNotesRemoteId(row.relativePath)
        if (id == null) {
            _state.update {
                it.copy(status = ShareSheetStrings.notInCloudYet(uiLang()))
            }
            return
        }
        openShareSheet(
            entityId = id,
            entityName = row.name,
            isFolder = true,
            childCount = 0,
            isNote = true
        )
    }

    /**
     * Lazy prefetch for one Cloud-linked Notes node when the long-press menu opens (no full-tree scan).
     */
    fun prefetchNotesShareAffordance(row: NoteTreeRow) {
        val id = tryResolveNotesRemoteId(row.relativePath) ?: return
        val key = id.lowercase()
        if (notesExternalShareByRemoteId.containsKey(key)) return
        if (!isNetworkAvailable()) return
        if (notesSharePrefetchBusy) return
        notesSharePrefetchBusy = true
        viewModelScope.launch {
            try {
                val links = api.listShareLinks(id)
                val grants = api.listShareGrants(id)
                val live = links.count { it.isLive }
                val has = NotesTreeShare.hasExternalShare(
                    grants,
                    live,
                    auth.current()?.userId
                )
                rememberNotesExternalShare(key, has)
            } catch (_: Exception) {
                // Offline / error: omit glyph rather than invent “shared”.
            } finally {
                notesSharePrefetchBusy = false
            }
        }
    }

    private fun rememberNotesExternalShare(remoteIdLower: String, hasExternal: Boolean) {
        val prev = notesExternalShareByRemoteId.put(remoteIdLower, hasExternal)
        if (prev == hasExternal) return
        _state.update { it.copy(notesShareAffordanceEpoch = it.notesShareAffordanceEpoch + 1) }
    }

    private fun captureNotesShareAffordanceFromOpenSheet() {
        val sheet = _state.value.shareSheet
        if (!sheet.isOpen || sheet.entityId.isBlank()) return
        val grants = sheet.people.map { it.grant }
        val has = NotesTreeShare.hasExternalShare(
            grants,
            sheet.liveLinks.size,
            auth.current()?.userId
        )
        rememberNotesExternalShare(sheet.entityId.lowercase(), has)
    }

    fun openShareForCurrentFolder() {
        val crumb = _state.value.breadcrumb.lastOrNull() ?: return
        if (CloudVirtualNodes.isVirtual(crumb.first)) return
        openShareSheet(
            entityId = crumb.first,
            entityName = crumb.second,
            isFolder = true,
            childCount = _state.value.cloudItems.size
        )
    }

    fun closeShareSheet(force: Boolean = false) {
        val sheet = _state.value.shareSheet
        if (!sheet.isOpen) return
        if (!force && sheet.showCreatedPanel && !sheet.createdUrlCopied && !sheet.showCloseWithoutCopy) {
            _state.update { it.copy(shareSheet = it.shareSheet.copy(showCloseWithoutCopy = true)) }
            return
        }
        _state.update { it.copy(shareSheet = ShareSheetUiState()) }
    }

    fun shareSheetBeginCreate() {
        updateShareSheet {
            it.copy(
                showCreateForm = true,
                showCreatedPanel = false,
                showCloseWithoutCopy = false,
                createdUrl = null,
                createdUrlCopied = false,
                newLabel = "",
                expiryChoice = 30,
                errorText = null,
                showAddPeople = false,
                messengerSendUrl = null
            )
        }
    }

    fun shareSheetCancelCreate() {
        updateShareSheet { it.copy(showCreateForm = false, newLabel = "") }
    }

    fun shareSheetSetNewLabel(value: String) {
        updateShareSheet { it.copy(newLabel = value) }
    }

    fun shareSheetSetExpiryChoice(days: Int) {
        updateShareSheet { it.copy(expiryChoice = days) }
    }

    fun shareSheetCreateLink() = viewModelScope.launch {
        val sheet = _state.value.shareSheet
        if (!ShareSheetLogic.canMutate(sheet.isOnline, sheet.canEdit, sheet.showCreatedPanel) || sheet.busy) return@launch
        updateShareSheet { it.copy(busy = true, errorText = null) }
        val payload = ShareSheetLogic.expiryPayload(sheet.expiryChoice)
        try {
            val result = api.createShareLink(
                CreateShareLinkRequest(
                    entityId = sheet.entityId,
                    label = sheet.newLabel.trim().takeIf { it.isNotEmpty() },
                    expiresAt = payload.expiresAtIso,
                    neverExpires = payload.neverExpires,
                    includeSubtree = sheet.isFolder,
                    canWrite = false
                )
            )
            val url = result.url?.takeIf { it.isNotBlank() }
            updateShareSheet {
                it.copy(
                    busy = false,
                    showCreateForm = false,
                    newLabel = "",
                    createdUrl = url,
                    createdUrlCopied = false,
                    showCloseWithoutCopy = false,
                    showCreatedPanel = !url.isNullOrBlank()
                )
            }
            if (url.isNullOrBlank()) {
                updateShareSheet { it.copy(errorText = ShareSheetStrings.createFailed(uiLang())) }
            }
        } catch (_: Exception) {
            updateShareSheet {
                it.copy(busy = false, errorText = ShareSheetStrings.createFailed(uiLang()))
            }
        }
    }

    fun shareSheetCopyCreatedUrl() {
        val url = _state.value.shareSheet.createdUrl ?: return
        copyTextToClipboard(url, ShareSheetStrings.copied(uiLang()))
        updateShareSheet { it.copy(createdUrlCopied = true, showCloseWithoutCopy = false) }
    }

    fun shareSheetSendCreatedInMessenger() {
        val url = ShareSendInMessenger.normalizeUrl(_state.value.shareSheet.createdUrl) ?: return
        beginMessengerSendPicker(url)
    }

    fun shareSheetSendCanonicalInMessenger() {
        val sheet = _state.value.shareSheet
        val url = ShareSendInMessenger.canonicalUrl(
            _state.value.settings.publicSiteBaseUrl,
            sheet.entityId
        ) ?: return
        beginMessengerSendPicker(url)
    }

    fun shareSheetCancelMessengerSend() {
        updateShareSheet { it.copy(messengerSendUrl = null) }
    }

    fun shareSheetPickMessengerSendContact(userId: String) {
        val url = ShareSendInMessenger.normalizeUrl(_state.value.shareSheet.messengerSendUrl) ?: return
        val contact = _state.value.contacts.firstOrNull {
            it.userId.equals(userId, ignoreCase = true)
        } ?: return
        // Intentional send of the link — leave created panel without UX-S2 warn (same as Win callback).
        closeShareSheet(force = true)
        _state.update {
            it.copy(
                selectedContact = contact,
                composerDraftRestore = url,
                preferMessengerTabNonce = it.preferMessengerTabNonce + 1,
                status = ""
            )
        }
        loadMessages(contact)
        startChatPoll()
    }

    private fun beginMessengerSendPicker(url: String) {
        val contacts = messengerSendContactItems()
        if (contacts.isEmpty()) {
            _state.update {
                it.copy(status = ShareSheetStrings.sendInMessengerNoContacts(uiLang()))
            }
            return
        }
        updateShareSheet { it.copy(messengerSendUrl = url) }
    }

    private fun messengerSendContactItems(): List<ShareContactPickerItem> {
        val me = auth.current()?.userId?.lowercase()
        return _state.value.contacts
            .filter { c -> c.userId.lowercase() != me }
            .map { c ->
                val name = ShareAddPeople.pickResolvedDisplayName(c.displayName, null)
                    ?: c.displayName.takeIf { !ShareAddPeople.isGuidText(it) }
                    ?: "…"
                ShareContactPickerItem(userId = c.userId, name = name)
            }
    }

    fun shareMessengerSendContacts(): List<ShareContactPickerItem> = messengerSendContactItems()

    fun canShareSendInMessenger(): Boolean = messengerSendContactItems().isNotEmpty()

    fun shareSheetDoneCreated(force: Boolean = false) {
        val sheet = _state.value.shareSheet
        if (!force && !sheet.createdUrlCopied) {
            updateShareSheet { it.copy(showCloseWithoutCopy = true) }
            return
        }
        updateShareSheet {
            it.copy(
                showCreatedPanel = false,
                showCloseWithoutCopy = false,
                createdUrl = null,
                createdUrlCopied = false
            )
        }
        loadShareSheet()
    }

    fun shareSheetCopyAndClose() {
        shareSheetCopyCreatedUrl()
        shareSheetDoneCreated(force = true)
    }

    fun shareSheetConfirmTurnOff(linkId: String) {
        updateShareSheet { it.copy(confirmTurnOffId = linkId) }
    }

    fun shareSheetCancelTurnOff() {
        updateShareSheet { it.copy(confirmTurnOffId = null) }
    }

    fun shareSheetTurnOff(linkId: String) = viewModelScope.launch {
        val sheet = _state.value.shareSheet
        if (!ShareSheetLogic.canMutate(sheet.isOnline, sheet.canEdit, sheet.showCreatedPanel)) return@launch
        try {
            api.revokeShareLink(RevokeShareLinkRequest(shareLinkId = linkId))
            _state.update { it.copy(status = ShareSheetStrings.guestLinkTurnedOff(uiLang())) }
            updateShareSheet { it.copy(confirmTurnOffId = null) }
            loadShareSheet()
        } catch (_: Exception) {
            updateShareSheet { it.copy(errorText = ShareSheetStrings.revokeFailed(uiLang())) }
        }
    }

    fun shareSheetExtend(linkId: String, days: Int) = viewModelScope.launch {
        val sheet = _state.value.shareSheet
        if (!ShareSheetLogic.canMutate(sheet.isOnline, sheet.canEdit, sheet.showCreatedPanel)) return@launch
        val payload = ShareSheetLogic.expiryPayload(days)
        try {
            api.updateShareLink(
                UpdateShareLinkRequest(
                    shareLinkId = linkId,
                    expiresAt = payload.expiresAtIso,
                    neverExpires = payload.neverExpires
                )
            )
            updateShareSheet { it.copy(extendMenuId = null) }
            loadShareSheet()
        } catch (_: Exception) {
            updateShareSheet { it.copy(errorText = ShareSheetStrings.updateFailed(uiLang())) }
        }
    }

    fun shareSheetToggleExtendMenu(linkId: String?) {
        updateShareSheet { it.copy(extendMenuId = linkId) }
    }

    fun shareSheetStartEditLabel(linkId: String, current: String) {
        updateShareSheet { it.copy(editingLabelId = linkId, editingLabelDraft = current) }
    }

    fun shareSheetSetEditingLabel(value: String) {
        updateShareSheet { it.copy(editingLabelDraft = value) }
    }

    fun shareSheetCancelEditLabel() {
        updateShareSheet { it.copy(editingLabelId = null, editingLabelDraft = "") }
    }

    fun shareSheetSaveLabel() = viewModelScope.launch {
        val sheet = _state.value.shareSheet
        val linkId = sheet.editingLabelId ?: return@launch
        if (!ShareSheetLogic.canMutate(sheet.isOnline, sheet.canEdit, sheet.showCreatedPanel)) return@launch
        try {
            api.updateShareLink(
                UpdateShareLinkRequest(
                    shareLinkId = linkId,
                    label = sheet.editingLabelDraft.trim().takeIf { it.isNotEmpty() }
                )
            )
            updateShareSheet { it.copy(editingLabelId = null, editingLabelDraft = "") }
            loadShareSheet()
        } catch (_: Exception) {
            updateShareSheet { it.copy(errorText = ShareSheetStrings.updateFailed(uiLang())) }
        }
    }

    fun shareSheetRemovePerson(permissionForId: String) = viewModelScope.launch {
        val sheet = _state.value.shareSheet
        if (!ShareSheetLogic.canMutate(sheet.isOnline, sheet.canEdit, sheet.showCreatedPanel)) return@launch
        updateShareSheet { it.copy(peopleErrorText = null) }
        try {
            api.removePermission(
                RemovePermissionRequest(entityId = sheet.entityId, permissionForId = permissionForId)
            )
            loadShareSheet()
        } catch (_: Exception) {
            updateShareSheet { it.copy(peopleErrorText = ShareSheetStrings.removeFailed(uiLang())) }
        }
    }

    fun shareSheetToggleInactive() {
        updateShareSheet { it.copy(showInactiveExpanded = !it.showInactiveExpanded) }
    }

    fun shareSheetBeginAddPeople() {
        val sheet = _state.value.shareSheet
        if (!ShareSheetLogic.canMutate(sheet.isOnline, sheet.canEdit, sheet.showCreatedPanel)) return
        if (sheet.showCreateForm || sheet.showCreatedPanel) return
        if (_state.value.contacts.isEmpty()) loadContacts()
        updateShareSheet {
            it.copy(
                showAddPeople = true,
                showAddedBanner = false,
                addedBannerText = null,
                contactSearch = "",
                pasteId = "",
                pastePreviewName = null,
                pastePreviewError = null,
                pasteResolvedUserId = null,
                addCanWrite = false,
                errorText = null,
                messengerSendUrl = null
            )
        }
        rebuildShareContactPicker()
    }

    fun shareSheetCancelAddPeople() {
        pasteResolveJob?.cancel()
        pasteResolveJob = null
        updateShareSheet {
            it.copy(
                showAddPeople = false,
                contactSearch = "",
                contactPicker = emptyList(),
                pasteId = "",
                pastePreviewName = null,
                pastePreviewError = null,
                pasteResolvedUserId = null,
                addCanWrite = false
            )
        }
    }

    fun shareSheetSetContactSearch(query: String) {
        updateShareSheet { it.copy(contactSearch = query) }
        rebuildShareContactPicker()
    }

    fun shareSheetToggleContact(userId: String) {
        updateShareSheet { sheet ->
            sheet.copy(
                contactPicker = sheet.contactPicker.map { row ->
                    if (row.userId.equals(userId, true)) row.copy(isSelected = !row.isSelected)
                    else row
                }
            )
        }
    }

    fun shareSheetSetPasteId(value: String) {
        pasteResolveJob?.cancel()
        updateShareSheet {
            it.copy(
                pasteId = value,
                pastePreviewName = null,
                pastePreviewError = null,
                pasteResolvedUserId = null
            )
        }
        // share-sheet-ux §4: auto-resolve GUID / URL / email after debounce (Win parity 350ms).
        if (!ShareAddPeople.shouldAutoResolvePaste(value)) return
        pasteResolveJob = viewModelScope.launch {
            delay(350)
            shareSheetResolvePaste()
        }
    }

    fun shareSheetSetAddCanWrite(canWrite: Boolean) {
        updateShareSheet { it.copy(addCanWrite = canWrite) }
    }

    fun shareSheetDismissAddedBanner() {
        updateShareSheet { it.copy(showAddedBanner = false, addedBannerText = null) }
    }

    fun shareSheetResolvePaste() = viewModelScope.launch {
        val sheet = _state.value.shareSheet
        if (!ShareSheetLogic.canMutate(sheet.isOnline, sheet.canEdit, sheet.showCreatedPanel) ||
            !sheet.showAddPeople || sheet.busy
        ) return@launch
        val raw = sheet.pasteId
        val paste = ShareAddPeople.classifyPasteLookup(raw)
        if (paste.kind == ShareAddPeople.PasteLookupKind.Empty) {
            updateShareSheet {
                it.copy(
                    pastePreviewName = null,
                    pasteResolvedUserId = null,
                    pastePreviewError = ShareSheetStrings.noUserWithId(uiLang())
                )
            }
            return@launch
        }
        updateShareSheet { it.copy(busy = true, pastePreviewError = null, pastePreviewName = null) }
        try {
            val user = when (paste.kind) {
                ShareAddPeople.PasteLookupKind.ById -> api.getUserById(paste.value)
                ShareAddPeople.PasteLookupKind.ByLogin -> api.getUser(paste.value)
                ShareAddPeople.PasteLookupKind.Empty -> error("unreachable")
            }
            // Stale if paste changed while Auth was in flight.
            if (_state.value.shareSheet.pasteId != raw) {
                updateShareSheet { it.copy(busy = false) }
                return@launch
            }
            val resolvedId = user.id?.trim()?.takeIf { it.isNotEmpty() }
            val name = ShareAddPeople.pickResolvedDisplayName(user.name, user.login)
            if (resolvedId == null || name == null) {
                updateShareSheet {
                    it.copy(
                        busy = false,
                        pasteResolvedUserId = null,
                        pastePreviewName = null,
                        pastePreviewError = ShareSheetStrings.noUserWithId(uiLang())
                    )
                }
            } else {
                updateShareSheet {
                    it.copy(
                        busy = false,
                        pasteResolvedUserId = resolvedId.lowercase(),
                        pastePreviewName = name,
                        pastePreviewError = null
                    )
                }
            }
        } catch (_: Exception) {
            if (_state.value.shareSheet.pasteId != raw) {
                updateShareSheet { it.copy(busy = false) }
                return@launch
            }
            updateShareSheet {
                it.copy(
                    busy = false,
                    pasteResolvedUserId = null,
                    pastePreviewName = null,
                    pastePreviewError = ShareSheetStrings.noUserWithId(uiLang())
                )
            }
        }
    }

    fun shareSheetAddPeople() = viewModelScope.launch {
        val sheet = _state.value.shareSheet
        if (!ShareSheetLogic.canMutate(sheet.isOnline, sheet.canEdit, sheet.showCreatedPanel) ||
            !sheet.showAddPeople || sheet.busy
        ) return@launch
        val selected = sheet.contactPicker.filter { it.isSelected }
        val targets = linkedMapOf<String, String>()
        for (c in selected) targets[c.userId.lowercase()] = c.name
        val pasteId = sheet.pasteResolvedUserId
        val pasteName = sheet.pastePreviewName
        if (!pasteId.isNullOrBlank() && !pasteName.isNullOrBlank()) {
            targets[pasteId.lowercase()] = pasteName
        }
        if (targets.isEmpty()) return@launch
        updateShareSheet { it.copy(busy = true, errorText = null) }
        val canWrite = sheet.addCanWrite
        try {
            for ((userId, _) in targets) {
                api.addPermission(
                    AddPermissionRequest(
                        permissionForId = userId,
                        canWrite = canWrite,
                        id = sheet.entityId,
                        includeSubtree = sheet.isFolder
                    )
                )
            }
            // Cloud people-share E13: appear = My Cloud (Notes keep link toast via isNote).
            val plantsUnderMyCloud = !sheet.isNote
            val toast = if (targets.size > 1) {
                ShareSheetStrings.addedToastMany(uiLang(), targets.size, plantsUnderMyCloud)
            } else {
                ShareSheetStrings.addedToast(
                    uiLang(),
                    targets.values.first(),
                    canWrite,
                    plantsUnderMyCloud
                )
            }
            updateShareSheet {
                it.copy(
                    busy = false,
                    showAddPeople = false,
                    contactSearch = "",
                    contactPicker = emptyList(),
                    pasteId = "",
                    pastePreviewName = null,
                    pastePreviewError = null,
                    pasteResolvedUserId = null,
                    addCanWrite = false,
                    showAddedBanner = true,
                    addedBannerText = toast
                )
            }
            _state.update { it.copy(status = toast) }
            loadShareSheet()
            // E13 AT-CFS-2: refresh open Cloud browse (ParentIds) without requiring SWM.
            if (plantsUnderMyCloud) {
                val browseId = currentFolderId
                if (!browseId.isNullOrBlank() && !CloudVirtualNodes.isVirtual(browseId)) {
                    loadCloudFolder(browseId)
                }
            }
        } catch (_: Exception) {
            updateShareSheet {
                it.copy(busy = false, errorText = ShareSheetStrings.loadFailed(uiLang()))
            }
        }
    }

    private fun rebuildShareContactPicker() {
        val sheet = _state.value.shareSheet
        if (!sheet.showAddPeople) return
        val me = auth.current()?.userId?.lowercase()
        val already = sheet.people
            .mapNotNull { it.grant.permissionForId?.lowercase() }
            .toSet()
        val base = _state.value.contacts
            .filter { c ->
                val id = c.userId.lowercase()
                id != me && id !in already
            }
            .map { c ->
                val name = ShareAddPeople.pickResolvedDisplayName(c.displayName, null)
                    ?: c.displayName.takeIf { !ShareAddPeople.isGuidText(it) }
                    ?: "…"
                ShareContactPickerItem(userId = c.userId, name = name, isSelected = false)
            }
        val selected = sheet.contactPicker.filter { it.isSelected }.map { it.userId.lowercase() }.toSet()
        val filtered = ShareAddPeople.filterContacts(base, { it.name }, sheet.contactSearch)
            .map { row -> row.copy(isSelected = selected.contains(row.userId.lowercase())) }
        updateShareSheet { it.copy(contactPicker = filtered) }
    }

    fun loadShareSheet() = viewModelScope.launch {
        val sheet = _state.value.shareSheet
        if (!sheet.isOpen) return@launch
        val online = isNetworkAvailable()
        if (!online) {
            updateShareSheet { it.copy(isOnline = false, isLoading = false) }
            return@launch
        }
        updateShareSheet { it.copy(isOnline = true, isLoading = true, errorText = null) }
        try {
            val entityId = sheet.entityId
            val me = auth.current()?.userId
            val entity = api.getEntities(
                GetEntitiesRequest(ids = listOf(entityId), includeValues = false, take = 1)
            ).firstOrNull()
            val creatorId = entity?.userWhoCreatedId
            val perms = runCatching { api.getPermissions(entityId) }.getOrDefault(emptyList())
            val canEdit = when {
                me != null && perms.any {
                    it.permissionForId.equals(me, true) && it.canWrite
                } -> true
                me != null && creatorId.equals(me, true) -> true
                CloudSharedScope.isInSharedWithMeScope(_state.value.breadcrumb.map { it.first }) -> {
                    val root = CloudSharedScope.tryGetActiveShareRootId(
                        _state.value.breadcrumb.map { it.first }
                    )
                    root != null && _state.value.shareRootCanWrite[root.lowercase()] == true
                }
                else -> true
            }
            val links = api.listShareLinks(entityId)
            val grants = api.listShareGrants(entityId)
            val parts = ShareSheetLogic.partitionLinks(links)
            val people = ShareSheetLogic.peopleFromGrants(grants, creatorId, currentUserId = me).map {
                SharePersonUi(it.grant, it.isCreator)
            }
            updateShareSheet {
                it.copy(
                    isLoading = false,
                    canEdit = canEdit,
                    creatorUserId = creatorId,
                    liveLinks = parts.live,
                    inactiveLinks = parts.inactive,
                    people = people
                )
            }
            if (sheet.isNote) captureNotesShareAffordanceFromOpenSheet()
        } catch (_: Exception) {
            updateShareSheet {
                it.copy(isLoading = false, errorText = ShareSheetStrings.loadFailed(uiLang()))
            }
        }
    }

    private fun updateShareSheet(block: (ShareSheetUiState) -> ShareSheetUiState) {
        _state.update { it.copy(shareSheet = block(it.shareSheet)) }
    }

    fun mapCurrentFolder(treeUri: String) {
        val folderId = currentFolderId ?: run {
            _state.update { it.copy(status = "Open a cloud folder first, then map") }
            return
        }
        val crumbIds = _state.value.breadcrumb.map { it.first }
        val mappedIds = mappingStore.load().map { it.cloudFolderId }.toSet()
        if (!CloudSharedScope.canMapCurrentFolder(
                folderId,
                crumbIds,
                mappedIds,
                _state.value.shareRootCanWrite
            )
        ) {
            _state.update { it.copy(status = ShareSheetCloudStrings.browseOnlyHint(uiLang())) }
            return
        }
        val name = _state.value.breadcrumb.lastOrNull()?.second ?: "Folder"
        mapFolder(folderId, treeUri, name)
    }

    /** Persist mapping + full reconcile into an existing Cloud folder id (never creates the mapped root). */
    fun mapFolder(folderId: String, treeUri: String, folderName: String) {
        if (treeUri.isBlank()) {
            _state.update { it.copy(status = MapLocalFolderStrings.localMissing(uiLang())) }
            return
        }
        // BF1-R: soft-block Map while exclusive Sync/Delete/Add holds the lane.
        if (SyncFlight.isExclusiveLaneBusy()) {
            _state.update { it.copy(status = CloudBigFolderOpControl.SOFT_BLOCK_BUSY) }
            return
        }
        val code = folderTreeCodes[folderId.lowercase()]
        if (CloudRootSelection.shouldRefuseMapping(code, folderId, knownCloudRootIds)) {
            _state.update {
                it.copy(status = "Cannot map onto CloudRoot — pick a CloudFolder under My Cloud")
            }
            return
        }
        _state.update { it.copy(status = CloudBigFolderOpControl.MAPPING_STATUS) }
        val list = mappingStore.load().toMutableList()
        // One Cloud id and one local tree URI — drop stale dual maps (same Notes root → wrong id).
        list.removeAll {
            it.cloudFolderId.equals(folderId, ignoreCase = true) ||
                it.localPath.equals(treeUri, ignoreCase = true)
        }
        val name = folderName.ifBlank { "Folder" }
        list.add(CloudSyncMappingDto(folderId, treeUri, name))
        mappingStore.save(list)
        _state.update {
            it.copy(
                mappings = list,
                status = "Mapped — syncing…",
                mapWizardOpen = false,
                mapWizardBusy = false,
                mapWizardPrefillUri = null
            )
        }
        // ASC1: stamp Mapped green on the SyncMapping root before sync hydrate (live PNG hard).
        stampFolderTreePresenceForVisibleRow(folderId)
        if (folderTreeRootId != null) rebuildFolderTreeRows()
        syncNow()
    }

    /**
     * E6 local-first wizard entry (Cloud hub CTA, Notes nudge, Settings deep-link).
     * Prefill skips SAF when Notes already chose a tree URI.
     * Candidate listing soft-fails (interactive pages only) so SameNamed cross-root
     * discovery cannot block wizard chrome (AT-NMR-7 / AT-MAP-2).
     */
    fun requestAddLocalFolderWizard(prefilledLocalUri: String? = null) {
        if (SyncFlight.isExclusiveLaneBusy()) {
            _state.update { it.copy(status = CloudBigFolderOpControl.SOFT_BLOCK_BUSY) }
            return
        }
        if (!auth.isAuthenticated) {
            _state.update { it.copy(status = "Log in before mapping a folder", showSettings = true) }
            return
        }
        val lang = uiLang()
        val priorStatus = _state.value.status
        _state.update {
            it.copy(
                status = MapLocalFolderStrings.wizardOpening(lang),
                preferCloudTabNonce = it.preferCloudTabNonce + 1,
                showSettings = false
            )
        }
        viewModelScope.launch {
            try {
                ensureWizardCloudRoot()
                val parent = resolveWizardParentFolderId()
                if (parent.isNullOrBlank()) {
                    _state.update {
                        it.copy(
                            status = MapLocalFolderStrings.wizardParentMissing(lang),
                            mapWizardOpen = false,
                            mapWizardBusy = false
                        )
                    }
                    return@launch
                }
                val candidates = loadUnmappedChildFolders(parent)
                _state.update {
                    it.copy(
                        mapWizardOpen = true,
                        mapWizardPrefillUri = prefilledLocalUri?.takeIf { u -> u.isNotBlank() },
                        mapWizardCandidates = candidates,
                        mapWizardBusy = false,
                        status = priorStatus
                    )
                }
            } catch (e: Exception) {
                Log.w(
                    "ProtoLinkCloud",
                    "requestAddLocalFolderWizard failed: ${e.javaClass.simpleName}: ${e.message}"
                )
                _state.update {
                    it.copy(
                        status = MapLocalFolderStrings.wizardOpenFailed(lang),
                        mapWizardOpen = false,
                        mapWizardBusy = false
                    )
                }
            }
        }
    }

    fun dismissMapLocalFolderWizard() {
        _state.update {
            it.copy(
                mapWizardOpen = false,
                mapWizardBusy = false,
                mapWizardPrefillUri = null,
                mapWizardCandidates = emptyList()
            )
        }
    }

    fun refreshMapWizardCandidates() {
        viewModelScope.launch {
            ensureWizardCloudRoot()
            val parent = resolveWizardParentFolderId()
            val candidates = if (parent != null) loadUnmappedChildFolders(parent) else emptyList()
            _state.update { it.copy(mapWizardCandidates = candidates) }
        }
    }

    fun completeAddLocalFolderWizard(result: MapLocalFolderWizardResult) {
        viewModelScope.launch {
            _state.update { it.copy(mapWizardBusy = true) }
            try {
                ensureWizardCloudRoot()
                val parent = resolveWizardParentFolderId()
                    ?: run {
                        _state.update {
                            it.copy(
                                mapWizardBusy = false,
                                status = "Cloud root unavailable"
                            )
                        }
                        return@launch
                    }
                val folderId: String
                val folderName: String
                if (result.createNew) {
                    val name = result.newFolderName?.trim().orEmpty()
                    if (name.isEmpty()) {
                        _state.update { it.copy(mapWizardBusy = false) }
                        return@launch
                    }
                    // Prefer existing same-named child under create parent (interactive pages).
                    // Cross-CloudRoot duals: Sync SameNamedCloudFolderHeal — do not hang confirm.
                    val existing = MapLocalFolderWizardCandidates.preferSameNamedUnderParent(
                        name,
                        loadWizardParentChildren(parent)
                    )
                    if (existing != null) {
                        folderId = existing.first
                        folderName = existing.second.ifBlank { name }
                    } else {
                        val createdId = createCloudFolderUnder(parent, name)
                        if (createdId == null) {
                            _state.update {
                                it.copy(mapWizardBusy = false, status = "Could not create Cloud folder")
                            }
                            return@launch
                        }
                        folderId = createdId
                        folderName = name
                    }
                } else {
                    folderId = result.existingFolderId ?: run {
                        _state.update { it.copy(mapWizardBusy = false) }
                        return@launch
                    }
                    folderName = result.existingFolderName.orEmpty()
                }
                mapFolder(folderId, result.localUri, folderName)
                loadCloudFolder(parent)
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        mapWizardBusy = false,
                        status = e.message ?: e.javaClass.simpleName
                    )
                }
            }
        }
    }

    private suspend fun ensureCloudRootQuiet() {
        if (cloudRootId != null) return
        val userId = auth.current()?.userId ?: return
        val id = resolveCanonicalCloudRootId(userId) ?: return
        assignCloudRootId(id)
        folderTreeCodes[id.lowercase()] = CloudCodes.CLOUD_ROOT
    }

    /**
     * Ensure My Cloud id without stalling Notes nudge on full richness walks (AT-NMR-7).
     * Fast path when Cloud is already Ready with a known root.
     */
    private suspend fun ensureWizardCloudRoot() {
        val root = cloudRootId
        val mapped = mappingStore.load().map { it.cloudFolderId.lowercase() }.toSet()
        // Win CanUseWizardCloudRootFastPath cousin: keep non-mapped proven My Cloud; never
        // overwrite with newest empty ghost (tip 1.1.17 wizard-newest AT-MAP / empty My Cloud).
        if (!root.isNullOrBlank() &&
            knownCloudRootIds.any { it.equals(root, ignoreCase = true) } &&
            !mapped.contains(root.lowercase())
        ) {
            return
        }

        if (root.isNullOrBlank() || knownCloudRootIds.none { it.equals(root, ignoreCase = true) }) {
            ensureCloudRootQuiet()
        }
        val roots = knownCloudRootIds.map { CloudRootSelection.Candidate(it) }
        val wizardRoot = CloudRootSelection.pickWizardCreateParentRoot(
            roots = roots,
            mappedCloudFolderIds = mapped,
            retainedCanonicalId = cloudRootId
        )
        if (!wizardRoot.isNullOrBlank()) {
            assignCloudRootId(wizardRoot)
            folderTreeCodes[wizardRoot.lowercase()] = CloudCodes.CLOUD_ROOT
        }
    }

    /**
     * Win EnsureRoot / ApplyCanonicalCloudRootFromUserChildren: kind-parent MyCloudRoots merge
     * + page under-user fully (UserContacts flood buries CloudRoot past take=200), then
     * PickCanonical + richness so empty self-parented twins cannot become My Cloud
     * (ANDROID_SOFTREADY_EMPTY_LISTING / CLOUD_LISTING_DIVERGE_FOLDER_SET).
     *
     * @param ignoreLastOpenPreferred Ready heal path — do not re-crown sparse keep-data LastOpen
     * while richness / non-self pick can move My Cloud (AT-FPI1-5 residual after 1.2.16).
     */
    private suspend fun resolveCanonicalCloudRootId(
        userId: String,
        ignoreLastOpenPreferred: Boolean = false
    ): String? {
        val roots = loadUserCloudRootCandidates()
        knownCloudRootIds.clear()
        for (r in roots) knownCloudRootIds.add(r.id)
        if (roots.isEmpty()) {
            // Only mint when both kind + under-user legs returned nothing (not mid-page fail).
            val created = api.addEntity(
                AddEntityRequest(code = CloudCodes.CLOUD_ROOT, parentIds = listOf(userId))
            ).id ?: return null
            knownCloudRootIds.add(created)
            return created
        }
        val mapped = mappingStore.load().map { it.cloudFolderId }.toSet()
        val lastOpen = settingsStore.load().lastOpenCloudEntityId
        val preferred = if (ignoreLastOpenPreferred) {
            null
        } else {
            CloudRootSelection.resolvePreferredCloudRootId(
                knownCloudRootIds = knownCloudRootIds,
                lastOpenCloudEntityId = lastOpen,
                currentMyCloudRootId = cloudRootId
            )
        }
        val counts = if (roots.size > 1) {
            probeCloudRootFolderChildCounts(roots.map { it.id })
        } else {
            emptyMap()
        }
        val picked = CloudRootSelection.pickCanonicalPreferringRichness(
            roots = roots,
            mappedCloudFolderIds = mapped,
            preferredId = preferred,
            folderChildCountByRemoteId = counts
        )
        Log.i(
            "ProtoLinkCloud",
            "CloudRoot pick id=$picked roots=${roots.size} preferred=$preferred " +
                "ignoreLastOpen=$ignoreLastOpenPreferred counts=$counts"
        )
        // When richness overrides empty LastOpen, persist so keep-data does not re-stick.
        if (!picked.isNullOrBlank() &&
            !ignoreLastOpenPreferred &&
            preferred != null &&
            !picked.equals(preferred, ignoreCase = true)
        ) {
            persistLastOpenCloudEntity(picked)
        }
        if (!picked.isNullOrBlank() && ignoreLastOpenPreferred) {
            persistLastOpenCloudEntity(picked)
        }
        return picked
    }

    /**
     * Win ApplyCanonicalCloudRootFromUserChildren: merge kind-parent GetMyCloudRoots with
     * under-user Code=CloudRoot pages. Capture MainParentId for non-self prefer.
     */
    private suspend fun loadUserCloudRootCandidates(): List<CloudRootSelection.Candidate> {
        val userId = auth.current()?.userId ?: return emptyList()
        val byId = LinkedHashMap<String, CloudRootSelection.Candidate>()

        fun absorb(e: EntityDto) {
            val id = e.id.trim()
            if (id.isEmpty()) return
            val key = id.lowercase()
            val next = CloudRootSelection.Candidate(
                id = id,
                creationTime = e.creationTime,
                mainParentId = e.mainParentId
            )
            val prev = byId[key]
            if (prev == null) {
                byId[key] = next
            } else if (prev.mainParentId.isNullOrBlank() && !next.mainParentId.isNullOrBlank()) {
                byId[key] = prev.copy(mainParentId = next.mainParentId)
            }
        }

        // Kind-parent AND(root, folder, me) — fast path for tip-created roots (may be ghost-only).
        runCatching {
            var skip = 0
            val pageSize = 200
            while (skip <= 5_000) {
                val kindRoots = api.getEntities(
                    GetEntitiesRequest(
                        parentIds = listOf(
                            CloudCodes.ROOT_KIND_ENTITY_ID,
                            CloudCodes.FOLDER_KIND_ENTITY_ID,
                            userId
                        ),
                        parentIdsMatchAny = false,
                        includeValues = false,
                        skip = skip,
                        take = pageSize
                    )
                )
                if (kindRoots.isEmpty()) break
                for (e in kindRoots) absorb(e)
                if (kindRoots.size < pageSize) break
                skip += pageSize
            }
        }.onFailure { e ->
            Log.w("ProtoLinkCloud", "GetMyCloudRoots soft-fail: ${e.message}")
        }

        // Under-user Code=CloudRoot — finds legacy healthy roots missing kind parents (8aec…).
        var skip = 0
        val pageSize = 200
        while (skip <= 5_000) {
            val children = api.getEntities(
                GetEntitiesRequest(
                    parentIds = listOf(userId),
                    includeValues = false,
                    skip = skip,
                    take = pageSize
                )
            )
            if (children.isEmpty()) break
            for (e in children) {
                if (!e.code.equals(CloudCodes.CLOUD_ROOT, ignoreCase = true)) continue
                absorb(e)
            }
            if (children.size < pageSize) break
            skip += pageSize
        }
        // AT-FPI1-5 residual after 1.2.19: kind-parent returns only self-parented ghosts
        // (5c33/a57f/b53b); healthy 8aec parents maps but has no kind edge / under-user row.
        // Absorb CloudRoot ancestors of mapping folders, else climb owned-folder MainParent.
        absorbMissingHealthyCloudRoots(userId, byId, ::absorb)
        return byId.values.toList()
    }

    /**
     * When kind+under-user miss the non-self My Cloud, discover it via mapping
     * IdsToFindParents / MainParent chain, or (maps empty / still ghosts-only) a short
     * AND(folder-kind, me) sample climbed toward CloudRoot.
     */
    private suspend fun absorbMissingHealthyCloudRoots(
        userId: String,
        byId: LinkedHashMap<String, CloudRootSelection.Candidate>,
        absorb: (EntityDto) -> Unit
    ) {
        val mappingIds = CloudRootDiscovery.mappingAnchorIds(
            mappingStore.load().map { it.cloudFolderId }
        )
        for (id in mappingIds.take(CloudRootDiscovery.OWNED_FOLDER_ANCHOR_MAX)) {
            absorbCloudRootAncestorsOf(id, absorb)
        }
        if (!CloudRootDiscovery.shouldClimbOwnedFolderAnchors(byId.values.toList())) return

        val owned = runCatching {
            api.getEntities(
                GetEntitiesRequest(
                    parentIds = listOf(CloudCodes.FOLDER_KIND_ENTITY_ID, userId),
                    parentIdsMatchAny = false,
                    includeValues = false,
                    take = CloudRootDiscovery.OWNED_FOLDER_ANCHOR_MAX
                )
            )
        }.getOrElse { emptyList() }
        if (owned.isEmpty()) return

        val parentById = HashMap<String, String?>()
        for (e in owned) {
            val id = e.id.trim()
            if (id.isEmpty()) continue
            parentById[id] = e.mainParentId
            parentById[id.lowercase()] = e.mainParentId
        }
        val seeds = CloudRootDiscovery.climbSeedIds(owned.map { it.id }, parentById)
        for (id in seeds) {
            absorbCloudRootAncestorsOf(id, absorb)
            if (!CloudRootDiscovery.shouldClimbOwnedFolderAnchors(byId.values.toList())) {
                Log.i(
                    "ProtoLinkCloud",
                    "CloudRoot owned-folder climb absorbed non-self roots=${byId.size}"
                )
                return
            }
        }
    }

    /** IdsToFindParents CloudRoot hits + MainParentId chain (up to 3 hops). */
    private suspend fun absorbCloudRootAncestorsOf(
        entityId: String,
        absorb: (EntityDto) -> Unit
    ) {
        val id = entityId.trim()
        if (id.isEmpty()) return
        val parents = runCatching {
            api.getEntities(
                GetEntitiesRequest(
                    idsToFindParents = listOf(id),
                    includeValues = false,
                    take = 50
                )
            )
        }.getOrElse { emptyList() }
        for (p in parents) {
            if (p.code.equals(CloudCodes.CLOUD_ROOT, ignoreCase = true)) absorb(p)
        }
        var cursor = id
        repeat(3) {
            val ents = runCatching {
                api.getEntities(
                    GetEntitiesRequest(ids = listOf(cursor), includeValues = false, take = 1)
                )
            }.getOrElse { emptyList() }
            val e = ents.firstOrNull() ?: return
            if (e.code.equals(CloudCodes.CLOUD_ROOT, ignoreCase = true)) {
                absorb(e)
                return
            }
            val mp = e.mainParentId?.trim().orEmpty()
            if (mp.isEmpty()) return
            cursor = mp
        }
    }

    private suspend fun probeCloudRootFolderChildCounts(rootIds: List<String>): Map<String, Int> {
        val out = HashMap<String, Int>(rootIds.size)
        for (id in rootIds) {
            if (id.isBlank()) continue
            val kids = runCatching {
                api.getEntities(
                    GetEntitiesRequest(
                        parentIds = listOf(id),
                        includeValues = false,
                        take = CloudInteractiveListing.PAGE_SIZE
                    )
                )
            }.getOrNull() ?: continue // omit unknown (Win wizard) — do not write false 0
            out[id.lowercase()] = CloudInteractiveListing.folderChildCount(kids)
        }
        return out
    }

    private fun persistLastOpenCloudEntity(entityId: String) {
        if (entityId.isBlank() || CloudVirtualNodes.isVirtual(entityId)) return
        val cur = settingsStore.load()
        if (cur.lastOpenCloudEntityId.equals(entityId, ignoreCase = true)) return
        settingsStore.save(cur.copy(lastOpenCloudEntityId = entityId))
    }

    private fun resolveWizardParentFolderId(): String? {
        val current = currentFolderId
        if (current != null && !CloudVirtualNodes.isVirtual(current)) return current
        // Prefer newest non-mapped CloudRoot for create-then-map (Win PickWizardCreateParentRoot).
        val roots = knownCloudRootIds.map { CloudRootSelection.Candidate(it) }
        if (roots.isNotEmpty()) {
            val mapped = mappingStore.load().map { it.cloudFolderId }.toSet()
            CloudRootSelection.pickWizardCreateParentRoot(roots, mapped)?.let { return it }
        }
        return cloudRootId
    }

    /**
     * Soft-fail interactive parent listing only — never SameNamed cross-root discovery
     * (unbounded includeValues paging blocked wizard open; AT-NMR-7).
     */
    private suspend fun loadUnmappedChildFolders(parentId: String): List<MapLocalFolderCandidate> {
        return try {
            val list = loadWizardParentChildren(parentId)
            val mapped = mappingStore.load().map { it.cloudFolderId }.toSet()
            MapLocalFolderWizardCandidates.fromParentListing(list, mapped)
        } catch (e: Exception) {
            // Create-new still works with an empty pick list; do not abort the wizard.
            Log.w(
                "ProtoLinkCloud",
                "LoadUnmappedChildFolders soft-fail: ${e.javaClass.simpleName}: ${e.message}"
            )
            emptyList()
        }
    }

    /** Interactive-bounded GetEntities under wizard create parent (Win InteractiveListingMaxPages). */
    private suspend fun loadWizardParentChildren(parentId: String): List<EntityDto> {
        if (parentId.isBlank() || CloudVirtualNodes.isVirtual(parentId)) return emptyList()
        val out = ArrayList<EntityDto>()
        var skip = 0
        val pageSize = CloudInteractiveListing.PAGE_SIZE
        for (page in 0 until CloudInteractiveListing.MAX_PAGES) {
            val children = runCatching {
                api.getEntities(
                    GetEntitiesRequest(
                        parentIds = listOf(parentId),
                        includeValues = true,
                        skip = skip,
                        take = pageSize
                    )
                )
            }.getOrElse { emptyList() }
            if (children.isEmpty()) break
            out += children
            if (children.size < pageSize) break
            skip += pageSize
        }
        return out
    }

    /**
     * Immediate folder children (paged). Values-light first so files-first API order
     * does not burn the page budget on IncludeValues, then hydrate folder names by id.
     */
    private suspend fun loadChildFolderSiblingsRaw(parentId: String): List<SameNamedCloudFolderHeal.Sibling> {
        if (parentId.isBlank() || CloudVirtualNodes.isVirtual(parentId)) return emptyList()
        val folderIds = ArrayList<String>()
        val creationById = linkedMapOf<String, String?>()
        var skip = 0
        val pageSize = 500
        val maxSkip = 20_000
        while (skip <= maxSkip) {
            val children = runCatching {
                api.getEntities(
                    GetEntitiesRequest(
                        parentIds = listOf(parentId),
                        includeValues = false,
                        skip = skip,
                        take = pageSize
                    )
                )
            }.getOrElse { emptyList() }
            if (children.isEmpty()) break
            for (e in children) {
                if (!CloudEntityClassify.isFolder(e.typeEntityId, e.code)) continue
                if (e.id.isBlank()) continue
                folderIds.add(e.id)
                creationById.putIfAbsent(e.id.lowercase(), e.creationTime)
            }
            if (children.size < pageSize) break
            skip += pageSize
        }
        if (folderIds.isEmpty()) return emptyList()
        val nameById = linkedMapOf<String, String>()
        for (chunk in folderIds.distinctBy { it.lowercase() }.chunked(80)) {
            val hydrated = runCatching {
                api.getEntities(
                    GetEntitiesRequest(
                        ids = chunk,
                        includeValues = true,
                        take = chunk.size
                    )
                )
            }.getOrElse { emptyList() }
            for (e in hydrated) {
                if (e.id.isBlank()) continue
                nameById[e.id.lowercase()] = entityDisplayName(e)
            }
        }
        return folderIds.distinctBy { it.lowercase() }.map { id ->
            SameNamedCloudFolderHeal.Sibling(
                id = id,
                name = nameById[id.lowercase()].orEmpty(),
                creationTime = creationById[id.lowercase()]
            )
        }
    }

    /**
     * Exact-title CloudFolder/CloudRoot hits via SearchEntities — supplements root
     * child paging when Drive pollution buries canonical MyNotesFolder (898c1453).
     * Tries [queries] in order (display casing first — live FAIL hits=0 on lowercased key).
     */
    private suspend fun searchCloudFoldersByExactName(
        queries: List<String>
    ): List<SameNamedCloudFolderHeal.Sibling> {
        val triedExact = linkedSetOf<String>()
        for (raw in queries) {
            val q = raw.trim()
            if (q.length < 2) continue
            if (!triedExact.add(q)) continue
            val pageHits = searchCloudFoldersByExactNameOnce(q)
            if (pageHits.isNotEmpty()) return pageHits
        }
        return emptyList()
    }

    private suspend fun searchCloudFoldersByExactNameOnce(q: String): List<SameNamedCloudFolderHeal.Sibling> {
        var skip = 0
        val pageSize = 50
        val out = ArrayList<SameNamedCloudFolderHeal.Sibling>()
        var pages = 0
        while (pages < 4) {
            pages++
            val response = runCatching {
                api.searchEntities(
                    SearchEntitiesRequest(query = q, skip = skip, take = pageSize),
                    fromCache = false
                )
            }.onFailure { e ->
                android.util.Log.e(
                    "ProtoLinkSync",
                    "same-named heal name-search error q=$q ${e.javaClass.simpleName}: ${e.message}"
                )
            }.getOrNull() ?: return out

            if (!response.isSuccessful) {
                android.util.Log.e(
                    "ProtoLinkSync",
                    "same-named heal name-search http=${response.code()} q=$q"
                )
                return out
            }
            val body = response.body() ?: return out
            val items = body.items.orEmpty()
            val filtered = SameNamedCloudFolderHeal.filterExactTitleFolderHits(
                query = q,
                hits = items.map {
                    SameNamedCloudFolderHeal.SearchTitleHit(
                        id = it.id,
                        title = it.title,
                        code = it.code,
                        typeTag = it.typeTag,
                        updateTime = it.updateTime
                    )
                },
                folderCode = CloudCodes.CLOUD_FOLDER,
                rootCode = CloudCodes.CLOUD_ROOT
            )
            android.util.Log.e(
                "ProtoLinkSync",
                "same-named heal name-search q=$q raw=${items.size} exactFolders=${filtered.size} skip=$skip"
            )
            out += filtered
            if (filtered.isNotEmpty() || !body.hasMore || items.isEmpty()) break
            skip += pageSize
        }
        return out.distinctBy { it.id.lowercase() }
    }

    private suspend fun loadUserCloudRootsRaw(): List<SameNamedCloudFolderHeal.Sibling> {
        val userId = auth.current()?.userId ?: return emptyList()
        val out = mutableListOf<SameNamedCloudFolderHeal.Sibling>()
        var skip = 0
        val pageSize = 500
        while (skip <= 5_000) {
            val children = api.getEntities(
                GetEntitiesRequest(
                    parentIds = listOf(userId),
                    includeValues = true,
                    skip = skip,
                    take = pageSize
                )
            )
            if (children.isEmpty()) break
            for (e in children) {
                if (e.code != CloudCodes.CLOUD_ROOT) continue
                out.add(
                    SameNamedCloudFolderHeal.Sibling(
                        id = e.id,
                        name = entityDisplayName(e),
                        creationTime = e.creationTime
                    )
                )
            }
            if (children.size < pageSize) break
            skip += pageSize
        }
        return out
    }

    /**
     * Immediate parent siblings merged with same-named folders under other CloudRoots
     * (Drive / oldest), so dual MyNotesFolder across Android root vs Win Drive remaps.
     * When [onlyNames] still has nameHits under 2 after root paging, SearchEntities
     * exact-title merge closes FORCE_HEAL_DISCOVER_MISS_DRIVE_898 (files-first pollution).
     */
    private suspend fun loadChildFolderSiblingsForDiscovery(
        parentId: String,
        mustIncludeRootIds: Collection<String> = emptyList(),
        onlyNames: Set<String>? = null,
        mappingDisplayByLower: Map<String, String> = emptyMap()
    ): List<SameNamedCloudFolderHeal.Sibling> {
        val local = loadChildFolderSiblingsRaw(parentId)
        val roots = runCatching { loadUserCloudRootsRaw() }.getOrElse { emptyList() }
        val must = buildList {
            addAll(mustIncludeRootIds)
            if (parentId.isNotBlank()) add(parentId)
        }
        val rootIds = SameNamedCloudFolderHeal.cloudRootIdsForDiscovery(
            cloudRoots = roots,
            mustIncludeIds = must,
            maxRoots = 16
        )
        val fromRoots = mutableListOf<SameNamedCloudFolderHeal.Sibling>()
        for (rootId in rootIds) {
            if (rootId.equals(parentId, ignoreCase = true)) continue
            fromRoots += runCatching { loadChildFolderSiblingsRaw(rootId) }.getOrElse { emptyList() }
        }
        var merged = SameNamedCloudFolderHeal.mergeById(local, fromRoots)
        val names = onlyNames?.filter { it.isNotBlank() }?.toSet().orEmpty()
        val needing = SameNamedCloudFolderHeal.namesNeedingMoreHits(merged, names)
        if (needing.isNotEmpty()) {
            val fromSearch = mutableListOf<SameNamedCloudFolderHeal.Sibling>()
            for (n in needing) {
                val queries = SameNamedCloudFolderHeal.exactTitleSearchQueries(
                    needLower = n,
                    siblings = merged,
                    mappingDisplayByLower = mappingDisplayByLower
                )
                val hits = searchCloudFoldersByExactName(queries)
                android.util.Log.e(
                    "ProtoLinkSync",
                    "same-named heal name-search name=$n queries=$queries hits=${hits.size}"
                )
                fromSearch += hits
            }
            merged = SameNamedCloudFolderHeal.mergeExactNameSearchHits(merged, fromSearch, names)
        }
        return enrichDuplicateSiblingChildCounts(merged, onlyNames)
    }

    private suspend fun loadChildFolderSiblings(parentId: String): List<SameNamedCloudFolderHeal.Sibling> {
        return enrichDuplicateSiblingChildCounts(loadChildFolderSiblingsRaw(parentId))
    }

    /**
     * When same-named folders collide, load immediate child counts so canonical pick
     * prefers the populated Win/AC id over an older empty duplicate.
     * [onlyNames] limits enrich API calls (heal/wizard pass mapped or desired name).
     */
    private suspend fun enrichDuplicateSiblingChildCounts(
        siblings: List<SameNamedCloudFolderHeal.Sibling>,
        onlyNames: Set<String>? = null
    ): List<SameNamedCloudFolderHeal.Sibling> {
        if (siblings.size < 2) return siblings
        val dupNames = siblings
            .groupBy { it.name.trim().lowercase() }
            .filter { it.key.isNotEmpty() && it.value.size >= 2 }
            .keys
            .let { keys ->
                if (onlyNames == null || onlyNames.isEmpty()) keys
                else keys.filter { it in onlyNames }.toSet()
            }
        if (dupNames.isEmpty()) return siblings
        return siblings.map { s ->
            if (s.name.trim().lowercase() !in dupNames) return@map s
            // Win honesty: junk CloudFiles on a twin must not outrank a folder-rich canonical
            // (live FAIL: twin 0bc549dd ~132 files beat 898c1453 ~24 folders; near-clone
            // 29 folders+86 dumps still beat 28+25 on folderChildCount alone — score demotes).
            val kids = runCatching {
                api.getEntities(
                    GetEntitiesRequest(
                        parentIds = listOf(s.id),
                        includeValues = false,
                        take = 500
                    )
                )
            }.getOrDefault(emptyList())
            s.copy(
                immediateChildCount = CloudInteractiveListing.folderChildCount(kids),
                immediateFileCount = CloudInteractiveListing.fileChildCount(kids)
            )
        }
    }

    /**
     * Remap Notes/Cloud mappings that point at a duplicate same-named CloudFolder
     * onto the canonical sibling (populated preferred, then oldest CreationTime).
     * Discovers same-named folders across CloudRoots (Android root vs Win Drive).
     *
     * Win parity: runs under Force claim (no forcePreferred early bail). Persist
     * [mappingStore] before exclusive Force/Sync work so twin maps do not Force the empty id.
     */
    private suspend fun healDuplicateSameNamedMappings(): Int {
        val mappings = mappingStore.load()
        if (mappings.isEmpty()) return 0
        val parentByMapped = linkedMapOf<String, String>()
        val ancestorRootByMapped = linkedMapOf<String, String>()
        for (m in mappings) {
            val parents = runCatching {
                api.getEntities(
                    GetEntitiesRequest(
                        idsToFindParents = listOf(m.cloudFolderId),
                        includeValues = false,
                        take = 50
                    )
                )
            }.getOrElse { emptyList() }
            val mainParentId = runCatching {
                api.getEntity(m.cloudFolderId).mainParentId
            }.getOrNull()
            val parent = CloudMainParent.pickParent(mainParentId, parents)
                ?.takeIf { CloudMainParent.isCloudFolderOrRoot(it.code) }
                ?: continue
            parentByMapped[m.cloudFolderId] = parent.id
            val rootId = parents.firstOrNull { it.code == CloudCodes.CLOUD_ROOT }?.id
                ?: parent.id.takeIf { parent.code == CloudCodes.CLOUD_ROOT }
            if (!rootId.isNullOrBlank()) {
                ancestorRootByMapped[m.cloudFolderId] = rootId
            }
        }
        if (parentByMapped.isEmpty()) return 0
        val mustRoots = ancestorRootByMapped.values.distinctBy { it.lowercase() }
        val mappingDisplayByLower = linkedMapOf<String, String>()
        for (m in mappings) {
            val display = m.cloudFolderName.trim()
            if (display.isEmpty()) continue
            mappingDisplayByLower.putIfAbsent(display.lowercase(), display)
        }
        val mappedNames = mappingDisplayByLower.keys
        val siblingsByParent = linkedMapOf<String, List<SameNamedCloudFolderHeal.Sibling>>()
        for (parentId in parentByMapped.values.distinctBy { it.lowercase() }) {
            val siblings = loadChildFolderSiblingsForDiscovery(
                parentId = parentId,
                mustIncludeRootIds = mustRoots,
                onlyNames = mappedNames,
                mappingDisplayByLower = mappingDisplayByLower
            )
            siblingsByParent[parentId] = siblings
            val nameHits = mappedNames.associateWith { n ->
                siblings.count { it.name.trim().equals(n, ignoreCase = true) }
            }
            android.util.Log.e(
                "ProtoLinkSync",
                "same-named heal discover parent=$parentId siblings=${siblings.size} nameHits=$nameHits"
            )
        }
        val rows = mappings.map {
            SameNamedCloudFolderHeal.MappingRow(it.cloudFolderId, it.localPath, it.cloudFolderName)
        }
        val remaps = SameNamedCloudFolderHeal.remapsForDuplicateNames(
            mappings = rows,
            siblingsByParent = siblingsByParent,
            parentIdByMappedId = parentByMapped
        )
        if (remaps.isEmpty()) return 0
        val healedRows = SameNamedCloudFolderHeal.applyRemaps(rows, remaps)
        for (r in remaps) {
            runCatching { metadataStore.clearMapping(r.fromId.replace("-", "")) }
            android.util.Log.e(
                "ProtoLinkSync",
                "same-named heal remap ${r.fromId} → ${r.toId} (${r.folderName})"
            )
        }
        val healed = healedRows.map {
            CloudSyncMappingDto(it.cloudFolderId, it.localPath, it.cloudFolderName)
        }
        // Disk first — Win heal persist before UI apply (1.0.85 class).
        mappingStore.save(healed)
        _state.update { it.copy(mappings = healed) }
        return remaps.size
    }

    private suspend fun createCloudFolderUnder(parentId: String, name: String): String? {
        if (CloudVirtualNodes.isVirtual(parentId)) return null
        val id = api.addEntity(
            AddEntityRequest(
                code = CloudCodes.CLOUD_FOLDER,
                parentIds = listOf(parentId),
                values = listOf(AddValueRequest(value = name, parentIds = listOf(CloudCodes.NAME_TYPE_ID)))
            )
        ).id ?: return null
        // Sync Adapters.addFolder + Win AddEntityAsync: re-assert NAME so Cloud UI never sticks on folder-{guid}.
        if (EntityMeta.shouldReassertDisplayName(id, name, isFolder = true)) {
            api.addValue(id, AddValueRequest(value = name, parentIds = listOf(CloudCodes.NAME_TYPE_ID)))
        }
        return id
    }
    fun unmapFolder(cloudFolderId: String) {
        val list = mappingStore.load().toMutableList()
        val removed = list.firstOrNull { it.cloudFolderId == cloudFolderId }
        if (removed == null) {
            _state.update { it.copy(status = "Mapping not found") }
            return
        }
        list.removeAll { it.cloudFolderId == cloudFolderId }
        mappingStore.save(list)
        val mappingId = cloudFolderId.replace("-", "")
        runCatching { metadataStore.clearMapping(mappingId) }
        _state.update {
            it.copy(
                mappings = list,
                status = "Unmapped “${removed.cloudFolderName.ifBlank { cloudFolderId.take(8) }}”"
            )
        }
    }

    /**
     * CML1: true when current listed folder (or [folderId]) is under a mapping with a known
     * local/SAF root — Open on disk affordance. Unmapped → false (menu hidden).
     */
    fun canOpenMappedFolderOnDisk(folderId: String? = currentFolderId): Boolean {
        val id = folderId?.takeIf { it.isNotBlank() } ?: return false
        if (CloudVirtualNodes.isVirtual(id)) return false
        return resolveListedFolderMirror(id, _state.value.breadcrumb, mappingStore.load()) != null
    }

    /**
     * CML1 Open on disk: reveal/open mapped SAF tree / document UI when the platform allows.
     * Soft-fails with an honest status when the path/URI cannot be opened.
     */
    fun openMappedFolderOnDisk(folderId: String? = currentFolderId) {
        val id = folderId?.takeIf { it.isNotBlank() }
        if (id == null) {
            _state.update { it.copy(status = "Not mapped") }
            return
        }
        val mirror = resolveListedFolderMirror(id, _state.value.breadcrumb, mappingStore.load())
        if (mirror == null || mirror.rootUri.isBlank()) {
            _state.update { it.copy(status = "Not mapped") }
            return
        }
        val opened = runCatching {
            val tree = android.net.Uri.parse(mirror.rootUri)
            val docId = if (mirror.relativePath.isBlank()) {
                DocumentsContract.getTreeDocumentId(tree)
            } else {
                NotesTreeBuilder.folderDocumentId(tree, mirror.relativePath)
            }
            val docUri = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                )
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!opened) {
            _state.update {
                it.copy(status = "Open on disk unavailable on this device")
            }
        }
    }

    /** CML1: Open on disk for a listed folder row under the current map (AT-CML1-3). */
    fun openCloudItemOnDisk(item: CloudItem) {
        if (!item.isFolder || item.isVirtualEntry) {
            _state.update { it.copy(status = "Not mapped") }
            return
        }
        val mappings = mappingStore.load()
        // Mapped root row.
        val mappedRoot = mappings.firstOrNull {
            it.cloudFolderId.equals(item.id, ignoreCase = true) && it.localPath.isNotBlank()
        }
        if (mappedRoot != null) {
            openMappedFolderOnDisk(item.id)
            return
        }
        val mirror = CloudFolderDelete.resolveMirrorTarget(
            itemId = item.id,
            itemName = item.name,
            breadcrumb = _state.value.breadcrumb,
            mappings = mappings
        )
        if (mirror == null) {
            _state.update { it.copy(status = "Not mapped") }
            return
        }
        val opened = runCatching {
            val tree = android.net.Uri.parse(mirror.rootUri)
            val docId = if (mirror.relativePath.isBlank()) {
                DocumentsContract.getTreeDocumentId(tree)
            } else {
                NotesTreeBuilder.folderDocumentId(tree, mirror.relativePath)
            }
            val docUri = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                )
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!opened) {
            _state.update { it.copy(status = "Open on disk unavailable on this device") }
        }
    }

    fun syncNow() {
        // Win RequestFullSyncCoreAsync: when busy (_syncActive) → deferredFull +
        // CancelBudgetedExclusiveOnly + return (holder DrainDeferred). Do NOT multi-second
        // WaitAsync/spin (tip 1.0.121 waitForLane → UPLOAD Sync miss + Force sticky).
        // Tip 1.0.123/124: CancelBudgeted one-shot reclaim + soft-cap handoff + orphan
        // reclaim when deferredFull sits with lane free (1.0.123 DOWNLOAD idle).
        requestFullSync()
    }

    /**
     * BF1 / BF1-R user Cancel: abort in-flight Delete/Add mutation + exclusive Sync/Force;
     * local files stay (no empty-inventory wipe).
     * Win CancelCloudOpAsync / CancelUserCloudOpAsync parity.
     */
    fun cancelCloudOp() {
        viewModelScope.launch {
            _state.update {
                it.copy(status = CloudBigFolderOpControl.CANCELLING_STATUS, syncing = true)
            }
            userMutationJob?.cancel()
            runCatching { SyncFlight.cancelUserCloudOp(15_000L) }
            _state.update { cur ->
                val nextStatus =
                    if (CloudBigFolderOpControl.isCancellableBusyStatus(cur.status) ||
                        cur.status.equals(CloudBigFolderOpControl.CANCELLING_STATUS, ignoreCase = true)
                    ) {
                        CloudBigFolderOpControl.CANCELLED_STATUS
                    } else {
                        cur.status
                    }
                cur.copy(
                    status = nextStatus,
                    syncing = false,
                    forceRunning = false
                )
            }
        }
    }

    /**
     * BF1 Retry after Cancel/fail — re-Sync; Soft Ready EIN + NFR-SYNC-1 keep local success.
     */
    fun retryCloudOp() {
        _state.update { it.copy(status = "Syncing…") }
        syncNow()
    }

    /** LDS1: paint stored mapped-Sync status. Do not reload listing for this paint. */
    private fun paintMappedSyncLiveStatus(live: MappedSyncLiveStatus) {
        mappedSyncLiveStatusStore.write(live)
        val painted = mappedSyncLiveStatusStore.readStatusText()
            ?: MappedSyncStatusFormat.formatStatus(live)
        _state.update { cur ->
            if (!cur.syncing || cur.forceRunning) cur else cur.copy(status = painted)
        }
    }

    private fun mappedSyncEngine(): SyncEngine =
        SyncEngine(
            metadataStore,
            localFs,
            remoteCloud,
            onLiveStatus = { live -> paintMappedSyncLiveStatus(live) },
            resumeStore = mappedSyncResumeCursorStore
        )

    /** Force (or conflict resolve) owns the status banner — do not clobber with coalesce text. */
    private fun forceOwnsStatus(): Boolean =
        ForceStatusGuard.ownsStatus(
            _state.value.forceRunning,
            SyncFlight.forcePreferred.get(),
            syncing = _state.value.syncing
        )

    /** Apply [status] only when Force/Sync does not own the banner (1.0.66 FORCE_NO_PROGRESS). */
    private fun setStatusUnlessForce(status: String) {
        _state.update { cur ->
            val next = ForceStatusGuard.statusOrNull(
                forceRunning = cur.forceRunning,
                forcePreferred = SyncFlight.forcePreferred.get(),
                proposed = status,
                syncing = cur.syncing
            ) ?: return@update cur
            cur.copy(status = next)
        }
    }

    /**
     * Full reconcile (startup / SignalR / manual).
     * Win [CloudMappedSyncCoordinator.RequestFullSyncCoreAsync]: coalesce-only when busy
     * (deferredFull + CancelBudgetedExclusiveOnly + return). Holder DrainDeferred settles.
     */
    private fun requestFullSync() {
        viewModelScope.launch {
            if (!auth.isAuthenticated) {
                _state.update {
                    it.copy(status = "Log in before sync", syncing = false, showSettings = true)
                }
                return@launch
            }
            // Win-parity (1.0.117 DOWNLOAD/LOCAL_DELETE residual): claim deferredFull BEFORE heal
            // so interval AutoPush skips (RequestLocalPushAsync deferred gate) and cannot finish
            // with "No local changes" without DrainDeferred. Tip @6e9be86 drained only when
            // deferred was already set — heal-before-claim left the Sync tap as AutoPush chrome.
            SyncFlight.deferredFull.set(true)
            // Tip 1.0.126: paint coalesce-visible chrome BEFORE heal. Heal does GetEntities and
            // can outlast tester WaitBusyClear's first 9s idle window — 1.0.125 DOWNLOAD stayed
            // "No local changes" (sawSyncing=False) while Sync had not yet painted Syncing….
            // Win RequestFullSync is busy while scheduling; "Full sync queued…" is the coalesce
            // banner (also used when lane held). Do not clobber Force/Syncing owners.
            if (!ForceStatusGuard.ownsStatus(
                    _state.value.forceRunning,
                    SyncFlight.forcePreferred.get(),
                    syncing = _state.value.syncing
                )
            ) {
                _state.update { it.copy(status = "Full sync queued…") }
            }
            // Win: heal before exclusive/coalesce so remap persists even when Sync defers to Force.
            runCatching { healDuplicateSameNamedMappings() }
            if (SyncFlight.forcePreferred.get() || _state.value.forceRunning) {
                // deferred already claimed — Force banner stays; queued text already set if idle.
                return@launch
            }
            val mappings = mappingStore.load()
            if (mappings.isEmpty()) {
                SyncFlight.deferredFull.set(false)
                _state.update {
                    it.copy(
                        status = MapLocalFolderStrings.emptyMappingsHint(uiLang()),
                        syncing = false
                    )
                }
                return@launch
            }
            var acquired = SyncFlight.mutex.tryLock()
            if (!acquired) {
                // Win: busy → CancelBudgetedExclusiveOnly + return; holder drains deferredFull.
                // One-shot reclaim after cancel — AutoPush unlocks promptly; do not spin
                // waitForLane (1.0.121 UPLOAD/Force race). Unlimited Sync holder stays coalesce.
                SyncFlight.cancelBudgetedExclusiveOnly()
                if (SyncFlight.forcePreferred.get() || _state.value.forceRunning) {
                    return@launch
                }
                delay(SYNC_CANCEL_RECLAIM_MS)
                acquired = SyncFlight.mutex.tryLock()
                // Holder may have unlocked during cancel/delay while our deferredFull claim
                // remains — Win idle path WaitAsync/runs; do not park orphan for interval skip
                // (1.0.123 DOWNLOAD chrome idle No local changes / lateSAF=NO).
                if (!acquired &&
                    SyncDeferredDrain.shouldReclaimOrphanedDeferred(
                        deferredFull = SyncFlight.deferredFull.get(),
                        forcePreferred = SyncFlight.forcePreferred.get(),
                        laneHeld = SyncFlight.mutex.isLocked || _state.value.syncing
                    )
                ) {
                    acquired = SyncFlight.mutex.tryLock()
                }
                if (!acquired) {
                    if (!_state.value.syncing) {
                        _state.update { it.copy(status = "Full sync queued…") }
                    }
                    // Coalesce return — Win holder DrainDeferred settles. If the holder unlocks
                    // without handoff (soft-cap TOCTOU / SyncWorker), reclaim at staggered
                    // deadlines without waitForLane spin (1.0.125 DOWNLOAD idle after upload).
                    viewModelScope.launch reclaim@{
                        var elapsed = 0L
                        for (target in SYNC_ORPHAN_RECLAIM_DEADLINES_MS) {
                            delay(target - elapsed)
                            elapsed = target
                            if (SyncDeferredDrain.shouldReclaimOrphanedDeferred(
                                    deferredFull = SyncFlight.deferredFull.get(),
                                    forcePreferred = SyncFlight.forcePreferred.get(),
                                    laneHeld = SyncFlight.mutex.isLocked ||
                                        _state.value.syncing ||
                                        _state.value.forceRunning
                                )
                            ) {
                                requestFullSync()
                                return@reclaim
                            }
                            if (!SyncFlight.deferredFull.get() ||
                                SyncFlight.forcePreferred.get()
                            ) {
                                return@reclaim
                            }
                        }
                    }
                    return@launch
                }
            }
            // Re-claim after acquire — holder may have Exchange-drained the startup claim.
            SyncFlight.deferredFull.set(true)
            // Mutex owner must not be the Force preempt target (1.0.65: cancelling this Job
            // trapped finally behind reconcile child joins). runDeferringToForce binds work.
            _state.update { it.copy(status = "Syncing…", syncing = true) }
            var reloadAfterRelease = false
            var handoffDeferred: Boolean
            try {
                // deferredFull claimed → Win-style drain; re-drain if Sync/SignalR re-claims
                // while we still hold exclusive (AutoPush "No local changes" orphan class).
                val drained = drainDeferredFullUntilQuiescent()
                val lastLocal = drained.localChanges
                val lastRemote = drained.remoteChanges
                if (SyncFlight.forcePreferred.get()) {
                    // Clear sticky "Syncing…" when Force preempts (1.0.112 Force 0-files success
                    // no longer overwrote status; tester chrome stayed Syncing after yield).
                    _state.update { cur ->
                        val clearSyncingText = cur.status.startsWith("Syncing")
                        cur.copy(
                            syncing = false,
                            status = if (clearSyncingText) "Sync deferred for Force…" else cur.status
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            status = "Sync complete (local $lastLocal, remote $lastRemote)",
                            syncing = false,
                            mappings = mappingStore.load()
                        )
                    }
                    reloadAfterRelease = true
                }
            } catch (e: CancellationException) {
                _state.update { cur ->
                    if (ForceStatusGuard.ownsStatus(
                            cur.forceRunning,
                            SyncFlight.forcePreferred.get(),
                            syncing = cur.syncing
                        )
                    ) {
                        cur.copy(syncing = false)
                    } else {
                        cur.copy(syncing = false, status = "Sync cancelled")
                    }
                }
                throw e
            } catch (e: Exception) {
                Log.e("ProtoLinkSync", "sync failed", e)
                handleSyncFailure(e)
            } finally {
                handoffDeferred = SyncDeferredDrain.shouldHandoffDeferred(
                    SyncFlight.deferredFull.get(),
                    SyncFlight.forcePreferred.get()
                )
                if (SyncFlight.mutex.isLocked) SyncFlight.mutex.unlock()
            }
            // Soft pass-cap may leave deferredFull set — re-enter like a fresh Win full
            // request so DOWNLOAD Sync taps are not orphaned (1.0.122 No local changes).
            if (handoffDeferred &&
                !SyncFlight.forcePreferred.get() &&
                !_state.value.forceRunning
            ) {
                requestFullSync()
            }
            // LDS1 AT-LDS1-3: Sync writes store + bytes; UI later paints store — no listing reload step.
            if (reloadAfterRelease &&
                !_state.value.forceRunning &&
                !SyncFlight.forcePreferred.get() &&
                !UiLocalDbSyncLds1.ExclusiveSyncReloadsListingAsPipelineStep
            ) {
                paintListedFolderFromStore()
            }
        }
    }

    /**
     * Win [CloudMappedSyncCoordinator.DrainDeferredWhileHoldingExclusiveAsync].
     * Caller must hold [SyncFlight.mutex]. Does not paint Cloud (reload after unlock).
     * Only runs reconcile while deferredFull was set (Win Exchange==1 loop) — never an
     * unconditional first pass (1.0.117 drain always-reconciled once when mis-invoked).
     *
     * Tip 1.0.119 soft [SYNC_FULL_BUDGET_MS] aborted Walk before ApplyLocal Removed→DeleteEntity
     * (delete Sync REGRESS) and could idle chrome No local changes before progressive map-root
     * land (1.0.119 DOWNLOAD residual). Win does not soft-abort full Sync — LastSync stamps per
     * mapping after Apply*; AutoPush keeps its 60s budget. Progressive Walk (Force wave class)
     * lands Api-only kids early; do not cancel the pass.
     */
    private suspend fun drainDeferredFullWhileHoldingExclusive(): SyncEngine.Result {
        var last = SyncEngine.Result(localChanges = 0, remoteChanges = 0)
        // Cap coalesce re-loops so continuous SignalR (Agents churn) cannot sticky-Sync forever
        // on SAF/phone Walk cost — first pass already applied download/delete; extra passes only
        // delay Sync complete chrome (1.0.116 LOCAL_DELETE sticky Syncing).
        var passes = 0
        while (
            passes < MAX_DEFERRED_FULL_PASSES_PER_HOLD &&
                SyncFlight.deferredFull.getAndSet(false) &&
                !SyncFlight.forcePreferred.get()
        ) {
            val currentMappings = mappingStore.load()
            val result = withContext(Dispatchers.IO) {
                val engineMappings = currentMappings.map {
                    SyncMapping(
                        id = it.cloudFolderId.replace("-", ""),
                        cloudFolderId = it.cloudFolderId,
                        localRootPath = it.localPath,
                        cloudFolderName = it.cloudFolderName
                    )
                }
                SyncFlight.runDeferringToForce {
                    val engine = mappedSyncEngine()
                    // AT-MHC: hide prune must not wait for leftover sibling Push.
                    engine.pruneHiddenMappedCloudFiles(engineMappings)
                    // MSC3: leftover fixture/Agents files upload before Walk holds the lane.
                    runCatching { engine.pushLocalChanges(engineMappings) }
                    engine.reconcileAll(engineMappings)
                }
            }
            if (result == null) {
                // Force yield — stop coalesce; caller paints Sync complete unless Force.
                break
            }
            last = result
            passes++
        }
        return last
    }

    /**
     * Drain until [SyncFlight.deferredFull] stays clear while we still hold exclusive.
     * Win RunExclusiveAsync keeps the lane until deferred Exchange settles; Android AutoPush
     * previously drained once then painted "No local changes" while Sync's coalesce claim
     * arrived after the Exchange loop — orphan deferredFull + DOWNLOAD miss (1.0.120).
     */
    private suspend fun drainDeferredFullUntilQuiescent(): SyncEngine.Result {
        var last = drainDeferredFullWhileHoldingExclusive()
        var extra = 0
        while (
            SyncDeferredDrain.shouldDrainAgain(
                deferredFull = SyncFlight.deferredFull.get(),
                forcePreferred = SyncFlight.forcePreferred.get(),
                extraPassesUsed = extra,
                maxExtraPasses = MAX_DEFERRED_FULL_PASSES_PER_HOLD
            )
        ) {
            last = drainDeferredFullWhileHoldingExclusive()
            extra++
        }
        return last
    }

    private fun handleSyncFailure(e: Exception) {
        // Decide/cloud-wins — SyncConflictException removed (D-LEGACY-CONFLICT). Failures surface as status.
        val detail = e.message ?: e.javaClass.simpleName
        // Sick Api / refused / timeout: soft banner only — never block UI with Sync error OK modal
        // (#comm-win-sick-connection / Session-1 hardModal FAIL on 1.0.92).
        val connectivity = ApiConnectivity.isExpectedConnectivityFailure(e)
        if (!PreferOnlineUiCache.shouldShowHardSyncErrorModal(connectivity)) {
            Log.w("ProtoLinkSync", "sync soft-fail connectivity: $detail")
            _state.update { cur ->
                val proposed = ShareSheetStrings.offlineBanner(uiLang())
                val status = ForceStatusGuard.statusOrNull(
                    forceRunning = cur.forceRunning,
                    forcePreferred = SyncFlight.forcePreferred.get(),
                    proposed = proposed,
                    syncing = cur.syncing
                ) ?: cur.status
                cur.copy(
                    status = status,
                    syncing = false,
                    syncError = null
                )
            }
            return
        }
        _state.update { cur ->
            val status = ForceStatusGuard.statusOrNull(
                forceRunning = cur.forceRunning,
                forcePreferred = SyncFlight.forcePreferred.get(),
                proposed = "Sync failed: $detail",
                syncing = cur.syncing
            ) ?: cur.status
            cur.copy(
                status = status,
                syncing = false,
                syncError = detail
            )
        }
    }

    fun dismissConflict() {
        _state.update { it.copy(pendingConflict = null) }
    }

    /** Keep phone file and overwrite server for the conflicted path, then resume sync. */
    fun resolveConflictKeepLocal() {
        val pending = _state.value.pendingConflict ?: return
        _state.update { it.copy(pendingConflict = null) }
        resolveConflictPath(pending, takeServer = false)
    }

    /** Take server file and overwrite phone for the conflicted path, then resume sync. */
    fun resolveConflictTakeServer() {
        val pending = _state.value.pendingConflict ?: return
        _state.update { it.copy(pendingConflict = null) }
        resolveConflictPath(pending, takeServer = true)
    }

    private fun resolveConflictPath(pending: PendingConflict, takeServer: Boolean) {
        viewModelScope.launch {
            val mapping = mappingStore.load().firstOrNull { it.cloudFolderId == pending.cloudFolderId }
            if (mapping == null) {
                _state.update { it.copy(syncError = "Mapped folder not found for conflict resolve") }
                return@launch
            }
            if (!auth.isAuthenticated) {
                _state.update { it.copy(syncError = "Log in before resolving conflict") }
                return@launch
            }
            _state.update {
                it.copy(
                    status = if (takeServer) "Taking server version…" else "Uploading local version…",
                    forceRunning = true
                )
            }
            var locked = false
            try {
                locked = SyncFlight.acquireForForce(120_000)
                if (!locked) throw IllegalStateException("Timed out waiting for sync lock")
                withContext(Dispatchers.IO) {
                    val engineMapping = SyncMapping(
                        id = mapping.cloudFolderId.replace("-", ""),
                        cloudFolderId = mapping.cloudFolderId,
                        localRootPath = mapping.localPath,
                        cloudFolderName = mapping.cloudFolderName
                    )
                    val engine = SyncEngine(metadataStore, localFs, remoteCloud)
                    if (takeServer) engine.forcePullPath(engineMapping, pending.relativePath)
                    else engine.forcePushPath(engineMapping, pending.relativePath)
                }
                if (!takeServer) notifyOtherDevices()
                _state.update {
                    it.copy(
                        forceRunning = false,
                        status = if (takeServer) "Took server: ${pending.relativePath}"
                        else "Uploaded local: ${pending.relativePath}",
                        syncSuccess = if (takeServer) "Server version saved on phone"
                        else "Phone version uploaded to server"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ProtoLinkSync", "conflict resolve failed", e)
                _state.update {
                    it.copy(
                        forceRunning = false,
                        status = "Conflict resolve failed",
                        syncError = e.message ?: e.javaClass.simpleName
                    )
                }
                return@launch
            } finally {
                if (locked && SyncFlight.mutex.isLocked) SyncFlight.mutex.unlock()
                SyncFlight.clearForcePreferred()
            }
            // Continue sync — may hit another conflict file.
            requestFullSync()
            refreshNotesTree()
        }
    }

    /** Local-only push (interval / note save). Skips if sync busy. Notifies peers after uploads. */
    private fun requestLocalPush() {
        viewModelScope.launch {
            if (!auth.isAuthenticated) return@launch
            if (SyncFlight.isCloudMutationSuspended()) return@launch
            if (SyncFlight.forcePreferred.get() || _state.value.forceRunning) return@launch
            // Win RequestLocalPushAsync skips when deferredFull is set.
            if (SyncFlight.deferredFull.get()) return@launch
            val mappings = mappingStore.load()
            if (mappings.isEmpty()) return@launch
            if (_state.value.syncing || !SyncFlight.mutex.tryLock()) return@launch
            _state.update { it.copy(status = "Uploading local changes…", syncing = true) }
            var budgetExpired = false
            var applied = 0
            var drainedFull = false
            var handoffDeferred: Boolean
            SyncFlight.markBudgetedExclusive(true)
            try {
                try {
                    applied = withContext(Dispatchers.IO) {
                        // Win CloudMappedSyncCoordinator.AutoPushBudget — cancel hung SAF-hash push
                        // so deferred full Sync can reclaim the lane (sticky Uploading residual).
                        withTimeout(AUTO_PUSH_BUDGET_MS) {
                            val engineMappings = mappings.map {
                                SyncMapping(
                                    id = it.cloudFolderId.replace("-", ""),
                                    cloudFolderId = it.cloudFolderId,
                                    localRootPath = it.localPath,
                                    cloudFolderName = it.cloudFolderName
                                )
                            }
                            SyncFlight.runDeferringToForce {
                                mappedSyncEngine()
                                    .pushLocalChanges(engineMappings)
                            } ?: 0
                        }
                    }
                } catch (e: TimeoutCancellationException) {
                    budgetExpired = true
                    Log.w(
                        "ProtoLinkSync",
                        "local push AutoPushBudget (${AUTO_PUSH_BUDGET_MS}ms) expired — draining deferred"
                    )
                } catch (e: CancellationException) {
                    // Win RunExclusiveAsync catches OCE from CancelBudgeted/Force then drains.
                    if (SyncFlight.forcePreferred.get()) throw e
                }

                if (SyncFlight.forcePreferred.get()) {
                    _state.update { it.copy(syncing = false, mappings = mappingStore.load()) }
                    return@launch
                }

                // Win RunExclusiveAsync: always DrainDeferredWhileHoldingExclusive after push/cancel
                // (no-op when deferredFull clear). Do not unlock then requestFullSync.
                SyncFlight.markBudgetedExclusive(false)
                var wantFullChrome = budgetExpired || SyncFlight.deferredFull.get()
                if (wantFullChrome) {
                    _state.update {
                        it.copy(status = "Syncing…", syncing = true)
                    }
                }
                var drained = drainDeferredFullUntilQuiescent()
                // Sync tap may claim deferredFull after first quiescent check while we hold
                // mutex — drain again and flip chrome to Syncing…/Sync complete (1.0.120
                // DOWNLOAD idle "No local changes" with orphaned deferredFull).
                if (SyncDeferredDrain.shouldRefuseIdlePaint(
                        SyncFlight.deferredFull.get(),
                        SyncFlight.forcePreferred.get()
                    )
                ) {
                    wantFullChrome = true
                    _state.update {
                        it.copy(status = "Syncing…", syncing = true)
                    }
                    drained = drainDeferredFullUntilQuiescent()
                }
                drainedFull = wantFullChrome
                if (wantFullChrome) {
                    if (SyncFlight.forcePreferred.get()) {
                        _state.update { cur ->
                            val clearSyncingText = cur.status.startsWith("Syncing")
                            cur.copy(
                                syncing = false,
                                status = if (clearSyncingText) {
                                    "Sync deferred for Force…"
                                } else {
                                    cur.status
                                },
                                mappings = mappingStore.load()
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                status = "Sync complete (local ${drained.localChanges}, remote ${drained.remoteChanges})",
                                syncing = false,
                                mappings = mappingStore.load()
                            )
                        }
                    }
                } else if (SyncDeferredDrain.shouldRefuseIdlePaint(
                        SyncFlight.deferredFull.get(),
                        SyncFlight.forcePreferred.get()
                    )
                ) {
                    // Own lane — refuse idle paint if Sync coalesced in the last instant.
                    drainedFull = true
                    _state.update {
                        it.copy(status = "Syncing…", syncing = true)
                    }
                    drained = drainDeferredFullUntilQuiescent()
                    _state.update {
                        it.copy(
                            status = "Sync complete (local ${drained.localChanges}, remote ${drained.remoteChanges})",
                            syncing = false,
                            mappings = mappingStore.load()
                        )
                    }
                } else {
                    // Own lane — do not call forceOwnsStatus(syncing=true) or completion is skipped.
                    // Sync may claim deferredFull after this check; finally handoffDeferred +
                    // staggered orphan reclaim cover that TOCTOU (1.0.125 DOWNLOAD idle).
                    _state.update {
                        it.copy(
                            status = if (applied > 0) {
                                "Uploaded local changes ($applied)"
                            } else {
                                "No local changes"
                            },
                            syncing = false,
                            mappings = mappingStore.load()
                        )
                    }
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(syncing = false) }
                throw e
            } catch (e: Exception) {
                Log.e("ProtoLinkSync", "local push failed", e)
                handleSyncFailure(e)
            } finally {
                SyncFlight.markBudgetedExclusive(false)
                handoffDeferred = SyncDeferredDrain.shouldHandoffDeferred(
                    SyncFlight.deferredFull.get(),
                    SyncFlight.forcePreferred.get()
                )
                if (SyncFlight.mutex.isLocked) SyncFlight.mutex.unlock()
            }
            // Soft cap / TOCTOU may leave deferredFull — hand off so Sync coalesce is not
            // orphaned into idle "No local changes" (1.0.122 DOWNLOAD REGRESS).
            if (handoffDeferred &&
                !SyncFlight.forcePreferred.get() &&
                !_state.value.forceRunning
            ) {
                requestFullSync()
            }
            // Win: notify + folder paint after exclusive release (not under Uploading/Syncing hold).
            if (!_state.value.forceRunning && !SyncFlight.forcePreferred.get()) {
                if (applied > 0) notifyOtherDevices()
                if ((applied > 0 || drainedFull) &&
                    !UiLocalDbSyncLds1.ExclusiveSyncReloadsListingAsPipelineStep
                ) {
                    paintListedFolderFromStore()
                }
            }
        }
    }

    private companion object {
        /** Win CloudMappedSyncCoordinator.AutoPushBudget. */
        const val AUTO_PUSH_BUDGET_MS = 60_000L

        /**
         * Max reconcile passes per exclusive hold (1 + coalesce). Continuous SignalR must not
         * sticky-Sync forever on phone Walk cost (1.0.116 LOCAL_DELETE residual). Residual
         * deferredFull after this soft cap → [SyncDeferredDrain.shouldHandoffDeferred].
         */
        const val MAX_DEFERRED_FULL_PASSES_PER_HOLD = 2

        /**
         * After CancelBudgetedExclusiveOnly, one short pause so AutoPush can unlock before
         * a single tryLock reclaim (Win cancel-push reclaim). Not waitForLane spin.
         */
        const val SYNC_CANCEL_RECLAIM_MS = 50L

        /**
         * After coalesce-return ("Full sync queued…"), staggered orphan reclaim if
         * deferredFull remains with lane free (1.0.123–125 DOWNLOAD idle). Shorter than
         * AutoPush interval; not waitForLane mutex spin. Multiple deadlines cover SyncWorker
         * soft-cap unlock that misses the first 250ms window.
         */
        const val SYNC_ORPHAN_RECLAIM_MS = 250L
        val SYNC_ORPHAN_RECLAIM_DEADLINES_MS = longArrayOf(250L, 1_000L, 3_000L)
    }

    private suspend fun notifyOtherDevices() {
        val me = auth.current()?.userId ?: return
        runCatching {
            api.sendCommand(
                SendCommandRequest(
                    commandType = "data_changed",
                    targetUserId = me,
                    parameters = mapOf("source" to "cloud_sync")
                )
            )
        }.onFailure { Log.w("ProtoLinkSync", "notifyOtherDevices failed", it) }
    }

    fun clearSyncError() {
        _state.update { it.copy(syncError = null) }
    }

    fun clearSyncSuccess() {
        _state.update { it.copy(syncSuccess = null) }
    }

    fun requestForceUpload(cloudFolderId: String) {
        _state.update {
            it.copy(
                pendingForce = PendingForce(cloudFolderId = cloudFolderId, push = true)
            )
        }
    }

    fun requestForceDownload(cloudFolderId: String) {
        _state.update {
            it.copy(
                pendingForce = PendingForce(cloudFolderId = cloudFolderId, push = false)
            )
        }
    }

    /**
     * Overwrite phone FS from cloud for every mapped folder (no confirm dialog).
     * Used by adb: `am start … --es protolink_force download`
     */
    fun forceDownloadAllMappedNow() {
        viewModelScope.launch {
            // Claim lane before heal so SignalR/startup reconcile cannot grab SyncFlight for 10m+.
            SyncFlight.preemptExclusiveForForce()
            try {
                android.util.Log.e("ProtoLinkSync", "forceDownloadAllMappedNow start")
                withContext(Dispatchers.IO) { tokenRefresher.refreshBlocking() }
                val healed = runCatching { healDuplicateSameNamedMappings() }.getOrDefault(0)
                if (healed > 0) {
                    android.util.Log.e("ProtoLinkSync", "force download: healed $healed same-named duplicate map(s)")
                }
                val ids = mappingStore.load().map { it.cloudFolderId }
                if (ids.isEmpty()) {
                    _state.update { it.copy(syncError = "No mapped folders for force download") }
                    android.util.Log.e("ProtoLinkSync", "force download: no mapped folders")
                    return@launch
                }
                for (id in ids) {
                    // Outer owns forcePreferred for the whole batch (heal + all maps).
                    runForceMappingAndAwait(id, push = false, managePreferred = false)
                }
                refreshNotesTree()
                android.util.Log.e("ProtoLinkSync", "forceDownloadAllMappedNow finished status=${_state.value.status}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ProtoLinkSync", "forceDownloadAllMappedNow failed", e)
                _state.update {
                    it.copy(
                        forceRunning = false,
                        status = "Force sync failed",
                        syncError = e.message ?: e.javaClass.simpleName
                    )
                }
            } finally {
                SyncFlight.clearForcePreferred()
                if (SyncFlight.deferredFull.get()) requestFullSync()
            }
        }
    }

    fun dismissForceConfirm() {
        _state.update { it.copy(pendingForce = null) }
    }

    fun confirmForceMapping() {
        val pending = _state.value.pendingForce ?: return
        _state.update { it.copy(pendingForce = null) }
        android.util.Log.e(
            "ProtoLinkSync",
            "confirmForceMapping push=${pending.push} cloudFolderId=${pending.cloudFolderId}"
        )
        runForceMapping(pending.cloudFolderId, push = pending.push)
    }

    private fun runForceMapping(cloudFolderId: String, push: Boolean) {
        viewModelScope.launch { runForceMappingAndAwait(cloudFolderId, push, managePreferred = true) }
    }

    /**
     * @param managePreferred when true (UI Force), claim/clear forcePreferred around this map.
     *   Batch adb Force sets preferred outside and passes false so heal+maps stay exclusive.
     */
    private suspend fun runForceMappingAndAwait(
        cloudFolderId: String,
        push: Boolean,
        managePreferred: Boolean
    ) {
        val requested = mappingStore.load().firstOrNull {
            it.cloudFolderId.equals(cloudFolderId, ignoreCase = true)
        }
        if (requested == null) {
            _state.update { it.copy(syncError = "Mapped folder not found") }
            return
        }
        if (!auth.isAuthenticated) {
            _state.update { it.copy(syncError = "Log in before force sync") }
            return
        }
        if (_state.value.forceRunning) {
            _state.update { it.copy(syncError = "Force sync already running") }
            return
        }
        val forceStatus = if (push) "Force upload…" else "Force download…"
        if (managePreferred) SyncFlight.preemptExclusiveForForce()
        _state.update {
            it.copy(
                forceRunning = true,
                status = forceStatus
            )
        }
        android.util.Log.e("ProtoLinkSync", "force ${if (push) "upload" else "download"} started (forceRunning)")
        var locked = false
        val exclusive = currentCoroutineContext()[Job]
        try {
            // Win StartForcePull/Push: HealSameNamedMappingsAsync + ResolveMappingAfterHeal
            // before exclusive Force work — including under forcePreferred claim.
            val healed = runCatching { healDuplicateSameNamedMappings() }.getOrDefault(0)
            if (healed > 0) {
                android.util.Log.e(
                    "ProtoLinkSync",
                    "force ${if (push) "upload" else "download"}: healed $healed same-named duplicate map(s)"
                )
            }
            val resolvedRow = SameNamedCloudFolderHeal.resolveMappingAfterHeal(
                requestedId = requested.cloudFolderId,
                requestedLocalPath = requested.localPath,
                mappings = mappingStore.load().map {
                    SameNamedCloudFolderHeal.MappingRow(
                        it.cloudFolderId,
                        it.localPath,
                        it.cloudFolderName
                    )
                }
            )
            val mapping = resolvedRow?.let {
                CloudSyncMappingDto(it.cloudFolderId, it.localPath, it.cloudFolderName)
            }
            if (mapping == null) {
                _state.update {
                    it.copy(
                        forceRunning = false,
                        status = "Force sync failed",
                        syncError = "Mapped folder not found after heal"
                    )
                }
                return
            }
            if (!SyncFlight.mutex.tryLock()) {
                _state.update { it.copy(status = "Waiting for sync lock…") }
                // Preempt holder (startup/SignalR/SyncWorker) — do not sit 600s behind reconcile.
                locked = SyncFlight.acquireForForce(120_000)
                if (!locked) {
                    throw IllegalStateException("Timed out waiting for sync lock")
                }
            } else {
                SyncFlight.forcePreferred.set(true)
                locked = true
            }
            // Re-assert after lock wait — local push / coalesce may have raced the banner.
            _state.update { it.copy(forceRunning = true, status = forceStatus) }
            if (exclusive != null) SyncFlight.bindExclusiveJob(exclusive)
            android.util.Log.e(
                "ProtoLinkSync",
                "force ${if (push) "upload" else "download"} locked cloudFolderId=${mapping.cloudFolderId}, pulling…"
            )
            // Re-assert banner while pull runs — Contacts/SignalR enrich must not look like silent exit.
            val bannerHeartbeat = viewModelScope.launch {
                while (isActive) {
                    delay(4_000)
                    if (!_state.value.forceRunning) break
                    _state.update { cur ->
                        if (cur.forceRunning) cur.copy(status = forceStatus) else cur
                    }
                }
            }
            val count = try {
                withContext(Dispatchers.IO) {
                    val engineMapping = SyncMapping(
                        id = mapping.cloudFolderId.replace("-", ""),
                        cloudFolderId = mapping.cloudFolderId,
                        localRootPath = mapping.localPath,
                        cloudFolderName = mapping.cloudFolderName
                    )
                    val engine = SyncEngine(metadataStore, localFs, remoteCloud)
                    if (push) engine.forcePushMapping(engineMapping)
                    else engine.forcePullMapping(engineMapping)
                }
            } finally {
                bannerHeartbeat.cancel()
            }
            val msg = if (push) {
                "Force upload complete ($count file(s))"
            } else {
                "Force download complete ($count file(s))"
            }
            android.util.Log.e("ProtoLinkSync", msg)
            if (push) {
                notifyOtherDevices()
            }
            _state.update {
                it.copy(
                    forceRunning = false,
                    status = msg,
                    syncSuccess = msg
                )
            }
        } catch (e: CancellationException) {
            // Do not leave forceRunning stuck — that freezes UI on "Full sync queued…" forever.
            _state.update {
                it.copy(
                    forceRunning = false,
                    status = "Force sync cancelled"
                )
            }
            throw e
        } catch (e: Exception) {
            Log.e("ProtoLinkSync", "force sync failed", e)
            runCatching {
                java.io.File(appContext.filesDir, "force_last_error.txt")
                    .writeText("${e.javaClass.simpleName}: ${e.message}\n${e.stackTraceToString().take(4000)}")
            }
            _state.update {
                it.copy(
                    forceRunning = false,
                    status = "Force sync failed",
                    syncError = e.message ?: e.javaClass.simpleName
                )
            }
        } finally {
            if (exclusive != null) SyncFlight.clearExclusiveJob(exclusive)
            var reloadAfterForceDrain = false
            if (locked && SyncFlight.mutex.isLocked) {
                if (managePreferred) {
                    // Win RunForceExclusiveAsync: clear preferred then DrainDeferred on same hold
                    // (1.0.117 delete-plant Force unlock→requestFullSync left sticky Force upload /
                    // orphaned Full sync queued while Sync never drained).
                    SyncFlight.clearForcePreferred()
                    if (SyncFlight.deferredFull.get()) {
                        try {
                            _state.update {
                                it.copy(
                                    forceRunning = false,
                                    syncing = true,
                                    status = "Syncing…"
                                )
                            }
                            val drained = drainDeferredFullWhileHoldingExclusive()
                            if (!SyncFlight.forcePreferred.get()) {
                                _state.update {
                                    it.copy(
                                        status = "Sync complete (local ${drained.localChanges}, remote ${drained.remoteChanges})",
                                        syncing = false,
                                        mappings = mappingStore.load()
                                    )
                                }
                                reloadAfterForceDrain = true
                            } else {
                                _state.update { it.copy(syncing = false) }
                            }
                        } catch (e: CancellationException) {
                            _state.update { it.copy(syncing = false) }
                            if (SyncFlight.mutex.isLocked) SyncFlight.mutex.unlock()
                            throw e
                        } catch (e: Exception) {
                            Log.e("ProtoLinkSync", "force drain deferred failed", e)
                            handleSyncFailure(e)
                        }
                    }
                }
                if (SyncFlight.mutex.isLocked) SyncFlight.mutex.unlock()
            } else if (managePreferred) {
                SyncFlight.clearForcePreferred()
                if (SyncFlight.deferredFull.get()) requestFullSync()
            }
            if (reloadAfterForceDrain &&
                !_state.value.forceRunning &&
                !SyncFlight.forcePreferred.get() &&
                !UiLocalDbSyncLds1.ExclusiveSyncReloadsListingAsPipelineStep
            ) {
                paintListedFolderFromStore()
            }
        }
    }

    fun createCloudFolder(name: String) = viewModelScope.launch {
        if (SyncFlight.isExclusiveLaneBusy()) {
            _state.update { it.copy(status = CloudBigFolderOpControl.SOFT_BLOCK_BUSY) }
            return@launch
        }
        val parent = currentFolderId ?: return@launch
        createCloudFolderUnder(parent, name) ?: return@launch
        loadCloudFolder(parent)
    }

    /** QFR1: writable folder Rename gate (tree + list long-press). */
    fun canRenameCloudFolder(itemId: String, isFolder: Boolean, isVirtualEntry: Boolean): Boolean {
        if (!isFolder) return false
        val crumbIds = _state.value.breadcrumb.map { it.first }
        val allowsWrite = CloudFolderDelete.canDeleteItem(
            isVirtualEntry,
            itemId,
            crumbIds,
            _state.value.shareRootCanWrite
        )
        return CloudFolderRename.canRenameFolder(
            isFolder = true,
            isVirtualEntry = isVirtualEntry,
            itemId = itemId,
            allowsWrite = allowsWrite,
            myCloudRootId = _state.value.myCloudRootId,
            knownCloudRootIds = knownCloudRootIds.toSet()
        )
    }

    fun canRenameCloudItem(item: CloudItem): Boolean =
        canRenameCloudFolder(item.id, item.isFolder, item.isVirtualEntry)

    /**
     * QFR1: persist Rename — local SAF move under maps when mirrored; else AddValue(NAME).
     * Mapped root URI is not moved (SAF tree grant); only Cloud/display name updates.
     */
    fun renameCloudFolder(itemId: String, currentName: String, newNameRaw: String) =
        viewModelScope.launch {
            if (!canRenameCloudFolder(itemId, isFolder = true, isVirtualEntry = false)) {
                _state.update { it.copy(status = "You don't have permission to rename this folder.") }
                return@launch
            }
            if (SyncFlight.isExclusiveLaneBusy()) {
                _state.update { it.copy(status = CloudBigFolderOpControl.SOFT_BLOCK_BUSY) }
                return@launch
            }
            val nameTrim = CloudFolderRename.sanitizeFolderName(newNameRaw)
            if (nameTrim.isEmpty()) {
                _state.update { it.copy(status = "Invalid folder name.") }
                return@launch
            }
            if (CloudFolderRename.namesEqual(nameTrim, currentName)) return@launch

            try {
                val mirror = folderTreeMirror[itemId]
                    ?: resolveTreeFolderMirror(itemId)
                val isLocalBrowse = QuickStoreLocalRootIds.isLocalBrowseId(itemId)
                var didLocalMove = false
                var syncMap: CloudSyncMappingDto? = null

                if (mirror != null && !mirror.isMappedRoot && mirror.relativePath.isNotBlank()) {
                    val newRel = CloudFolderRename.siblingRelative(mirror.relativePath, nameTrim)
                    if (newRel != null) {
                        localFs.move(mirror.rootUri, mirror.relativePath, newRel, isFolder = true)
                        folderTreeMirror[itemId] = mirror.copy(relativePath = newRel)
                        didLocalMove = true
                        syncMap = mappingStore.load().firstOrNull {
                            it.localPath.equals(mirror.rootUri, ignoreCase = true)
                        }
                    }
                }

                if (syncMap != null) {
                    mappedSyncEngine().reconcileAll(
                        listOf(
                            SyncMapping(
                                id = syncMap.cloudFolderId.replace("-", ""),
                                cloudFolderId = syncMap.cloudFolderId,
                                localRootPath = syncMap.localPath,
                                cloudFolderName = syncMap.cloudFolderName
                            )
                        )
                    )
                } else if (!isLocalBrowse && !didLocalMove) {
                    api.addValue(
                        itemId,
                        AddValueRequest(value = nameTrim, parentIds = listOf(CloudCodes.NAME_TYPE_ID))
                    )
                } else if (isLocalBrowse && !didLocalMove) {
                    _state.update { it.copy(status = "Local folder path not found.") }
                    return@launch
                }

                // Mapped root / any mapping row for this id — refresh display name.
                val maps = mappingStore.load().toMutableList()
                val mapIdx = maps.indexOfFirst { it.cloudFolderId.equals(itemId, ignoreCase = true) }
                if (mapIdx >= 0) {
                    maps[mapIdx] = maps[mapIdx].copy(cloudFolderName = nameTrim)
                    mappingStore.save(maps)
                    _state.update { it.copy(mappings = maps) }
                }

                folderTreeNames[itemId] = nameTrim
                _state.update { s ->
                    s.copy(
                        status = "Renamed",
                        cloudFolderTree = s.cloudFolderTree.map { row ->
                            if (row.id.equals(itemId, ignoreCase = true)) row.copy(name = nameTrim)
                            else row
                        },
                        cloudItems = s.cloudItems.map { row ->
                            if (row.id.equals(itemId, ignoreCase = true)) row.copy(name = nameTrim)
                            else row
                        },
                        breadcrumb = s.breadcrumb.map { crumb ->
                            if (crumb.first.equals(itemId, ignoreCase = true)) crumb.first to nameTrim
                            else crumb
                        }
                    )
                }
                currentFolderId?.let { loadCloudFolder(it) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(status = "Rename failed: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }

    /** E10 / E12: show confirm for Cloud item Delete (gated by CanWrite under Shared-with-me). */
    fun requestDeleteCloudItem(item: CloudItem) {
        val crumbIds = _state.value.breadcrumb.map { it.first }
        if (!CloudFolderDelete.canDeleteItem(
                item.isVirtualEntry,
                item.id,
                crumbIds,
                _state.value.shareRootCanWrite
            )
        ) {
            _state.update { it.copy(status = CloudFolderDelete.permissionDenied(uiLang())) }
            return
        }
        viewModelScope.launch {
            val swmRoot = isSwmShareRootItem(item)
            var knownOutbound = outboundShareRootIds.contains(item.id.lowercase())
            // AT-SFD-4: always probe grants — skipping when swmRoot already true left outbound
            // false and PreferDetach fell through to creator Leave (MainParent no-op).
            val hasGrants = try {
                // AT-SFD-2: owner self-grant alone is not "shared".
                CloudFolderDelete.hasExternalGrants(
                    api.listShareGrants(item.id).map { it.permissionForId },
                    currentUserId()
                )
            } catch (_: Exception) {
                false
            }
            if (hasGrants) {
                outboundShareRootIds.add(item.id.lowercase())
                knownOutbound = true
            }
            val shared = CloudFolderDelete.isSharedDeleteTarget(swmRoot, knownOutbound, hasGrants)
            _state.update {
                it.copy(
                    pendingDeleteCloud = PendingDeleteCloud(
                        id = item.id,
                        name = item.name,
                        isFolder = item.isFolder,
                        shared = shared,
                        canWriteForAll = true,
                        isSwmShareRoot = swmRoot,
                        knownOutbound = knownOutbound,
                        inSwmScope = CloudSharedScope.isInSharedWithMeScope(
                            _state.value.breadcrumb.map { it.first }
                        )
                    )
                )
            }
        }
    }

    private fun isSwmShareRootItem(item: CloudItem): Boolean {
        if (item.isVirtualEntry || CloudVirtualNodes.isVirtual(item.id)) return false
        val crumbs = _state.value.breadcrumb.map { it.first }
        val onSwmListing = crumbs.lastOrNull()?.equals(CloudVirtualNodes.SHARED_WITH_ME_ID, ignoreCase = true) == true
            || currentFolderId.equals(CloudVirtualNodes.SHARED_WITH_ME_ID, ignoreCase = true)
        if (onSwmListing && item.isShareRoot) return true
        val active = CloudSharedScope.tryGetActiveShareRootId(crumbs)
        return active != null &&
            active.equals(item.id, ignoreCase = true) &&
            _state.value.shareRootCanWrite.containsKey(item.id.lowercase())
    }

    fun dismissDeleteCloud() {
        _state.update { it.copy(pendingDeleteCloud = null) }
    }

    fun confirmDeleteCloud(choice: CloudFolderDelete.SharedDeleteChoice = CloudFolderDelete.SharedDeleteChoice.ForAll) {
        val pending = _state.value.pendingDeleteCloud ?: return
        _state.update { it.copy(pendingDeleteCloud = null) }
        when {
            pending.shared && choice == CloudFolderDelete.SharedDeleteChoice.ForMeOnly ->
                deleteSharedForMeOnly(pending)
            pending.shared && choice == CloudFolderDelete.SharedDeleteChoice.ForAll ->
                deleteCloudItem(pending.id, pending.name, pending.isFolder, forAllShared = true)
            choice == CloudFolderDelete.SharedDeleteChoice.Cancel -> Unit
            else -> deleteCloudItem(pending.id, pending.name, pending.isFolder, forAllShared = false)
        }
    }

    private fun deleteSharedForMeOnly(pending: PendingDeleteCloud) {
        val crumbIds = _state.value.breadcrumb.map { it.first }
        // Prefer resolve-time stamps; crumb SWM as fallback (not SWM-list membership).
        val inSwmScope = pending.inSwmScope || CloudSharedScope.isInSharedWithMeScope(crumbIds)
        val outbound = pending.knownOutbound || outboundShareRootIds.contains(pending.id.lowercase())
        // AT-SFD-4: creator Leave is MainParent no-op — Detach when outbound / outside SWM.
        if (!CloudFolderDelete.preferDetachForMeOnly(
                pending.isSwmShareRoot,
                inSwmScope,
                outbound
            )
        ) {
            leaveShared(pending.id)
            return
        }
        viewModelScope.launch {
            try {
                // AT-SFD-4 reopen: verify MainParent self-root; retry once if Api claim lies.
                if (!tryDetachFromMyCloudVerified(pending.id)) {
                    _state.update {
                        it.copy(status = CloudFolderDelete.detachFailedStatus(uiLang(), pending.name))
                    }
                    return@launch
                }
                outboundShareRootIds.remove(pending.id.lowercase())
                val listed = currentFolderId
                val statusOk = CloudFolderDelete.detachedStatus(uiLang(), pending.name)
                val viewingDetached = listed.equals(pending.id, ignoreCase = true) ||
                    crumbIds.any { it.equals(pending.id, ignoreCase = true) }
                if (viewingDetached) {
                    val parent = crumbIds.asReversed().firstOrNull { id ->
                        !id.equals(pending.id, ignoreCase = true) &&
                            !CloudVirtualNodes.isVirtual(id)
                    } ?: cloudRootId
                    if (!parent.isNullOrBlank()) {
                        loadCloudFolder(parent, statusAfterLoad = statusOk)
                    } else {
                        _state.update { it.copy(status = statusOk) }
                    }
                } else if (listed != null) {
                    loadCloudFolder(listed, statusAfterLoad = statusOk)
                } else {
                    _state.update { it.copy(status = statusOk) }
                }
                refreshFolderTree()
            } catch (e: Exception) {
                showError("Detach failed", httpDetail(e), e)
            }
        }
    }

    private suspend fun tryDetachFromMyCloudVerified(entityId: String): Boolean {
        repeat(2) {
            val result = api.detachFromMyCloud(DetachFromMyCloudRequest(entityId = entityId))
            if (!result.detached) return@repeat
            val mp = runCatching { api.getEntity(entityId).mainParentId }.getOrNull()
            // Fail-closed: require readable self-root (do not trust mainParentCleared alone).
            if (mp != null && mp.equals(entityId, ignoreCase = true)) return true
        }
        return false
    }

    private fun deleteCloudItem(
        id: String,
        name: String,
        isFolder: Boolean,
        forAllShared: Boolean = false
    ) {
        userMutationJob?.cancel()
        userMutationJob = viewModelScope.launch {
        val crumbIds = _state.value.breadcrumb.map { it.first }
        if (!CloudFolderDelete.canDeleteItem(
                isVirtualEntry = false,
                itemId = id,
                breadcrumbIds = crumbIds,
                shareRootCanWrite = _state.value.shareRootCanWrite
            )
        ) {
            _state.update { it.copy(status = CloudFolderDelete.permissionDenied(uiLang())) }
            return@launch
        }

        val mappings = mappingStore.load()
        val wasMappedRoot = isFolder && mappings.any { it.cloudFolderId.equals(id, ignoreCase = true) }
        val mirror = CloudFolderDelete.resolveMirrorTarget(
            itemId = id,
            itemName = name,
            breadcrumb = _state.value.breadcrumb,
            mappings = mappings
        ) ?: run {
            // Prefer metadata relative path when breadcrumb path is incomplete (e.g. Recent).
            val meta = runCatching { metadataStore.findByRemoteId(id) }.getOrNull()
            if (meta != null) {
                val map = mappings.firstOrNull {
                    it.cloudFolderId.replace("-", "")
                        .equals(meta.mappingId, ignoreCase = true) ||
                        it.cloudFolderId.equals(meta.mappingId, ignoreCase = true)
                }
                if (map != null && map.localPath.isNotBlank()) {
                    CloudFolderDelete.MirrorTarget(
                        rootUri = map.localPath,
                        relativePath = meta.relativePath,
                        isMappedRoot = meta.relativePath.isBlank()
                    )
                } else null
            } else null
        }

        // BF1 AT-BF1-6: soft-block while Sync/Force owns the lane.
        if (SyncFlight.isExclusiveLaneBusy()) {
            _state.update { it.copy(status = CloudBigFolderOpControl.SOFT_BLOCK_BUSY) }
            return@launch
        }

        // Known local subtree — progressive when large (BF1-R); else single-root Api cascade.
        // CDC1: collect before Pending delete / abort so folder descendants cancel at confirm.
        val knownIds = linkedSetOf<String>()
        if (isFolder) {
            collectKnownLocalSubtreeIds(id, knownIds)
        } else {
            knownIds.add(id)
        }

        // Win SuspendMappedRootWatchers — AutoPush must not recreate soft-hidden tree from local.
        SyncFlight.suspendCloudMutation()
        var backgroundStarted = false
        try {
            // CMS1: Pending delete honesty immediately; browse stays free while DeleteEntity runs.
            // CDC1: abort in-flight upload/download for deleted id + known descendants at confirm.
            val pendingKey = CloudFolderDelete.normalizeRemoteId(id)
            for (kid in knownIds) {
                pendingDeleteIds.add(CloudFolderDelete.normalizeRemoteId(kid))
            }
            ru.protolink.communicator.sync.engine.CloudTransferAbortGate.abortTransfers(knownIds)
            discardIncompletePartialsForAbortedIds(knownIds)
            _state.update { st ->
                st.copy(
                    status = "Deleting…",
                    cloudItems = st.cloudItems.map { row ->
                        val rowKey = CloudFolderDelete.normalizeRemoteId(row.id)
                        val aborted = knownIds.any {
                            CloudFolderDelete.normalizeRemoteId(it) == rowKey
                        }
                        if (!aborted) row
                        else row.copy(
                            syncPhase = ru.protolink.communicator.sync.model.CloudItemSyncStatus.PhasePendingDelete,
                            syncStatusLabel = ru.protolink.communicator.sync.model.CloudItemSyncStatus.PendingDelete
                        )
                    }
                )
            }
            val deletedIds = linkedSetOf<String>()

            if (forAllShared) {
                api.deleteSharedForAll(DeleteSharedForAllRequest(entityId = id))
                deletedIds.add(id)
            } else if (isFolder && CloudBigFolderOpControl.shouldUseProgressiveDelete(knownIds.size)) {
                CloudFolderDelete.deleteKnownSubtreeProgressive(
                    rootId = id,
                    knownChildren = { parentId -> enumerateKnownChildrenForDelete(parentId) },
                    deleteEntity = { entityId ->
                        api.deleteEntity(DeleteEntityRequest(entityId))
                    },
                    deletedIds = deletedIds,
                    reportProgress = { done, total ->
                        _state.update {
                            it.copy(status = CloudBigFolderOpControl.formatDeletingProgress(done, total))
                        }
                    }
                )
            } else {
                CloudFolderDelete.deleteSingleRoot(
                    rootId = id,
                    deleteEntity = { entityId ->
                        api.deleteEntity(DeleteEntityRequest(entityId))
                    },
                    deletedIds = deletedIds
                )
            }
            deletedIds.addAll(knownIds)
            outboundShareRootIds.remove(id.lowercase())

            // NDR1: persist durable tombstones before dropping present binds.
            for (gone in deletedIds) {
                val bound = runCatching { metadataStore.findByRemoteId(gone) }.getOrNull() ?: continue
                runCatching {
                    metadataStore.tombstones.persistDelete(
                        bound.mappingId,
                        bound.relativePath,
                        bound.remoteId,
                        bound.isFolder
                    )
                }
            }
            if (!wasMappedRoot && mirror != null && mirror.relativePath.isNotBlank()) {
                val mapping = mappings.firstOrNull { it.localPath == mirror.rootUri }
                val mappingId = mapping?.cloudFolderId?.replace("-", "")
                if (mappingId != null) {
                    runCatching {
                        val prefix = mirror.relativePath.trim('/').lowercase()
                        metadataStore.getAll(mappingId)
                            .filter {
                                val rel = it.relativePath.replace('\\', '/').trim('/').lowercase()
                                rel == prefix || (prefix.isNotEmpty() && rel.startsWith("$prefix/"))
                            }
                            .forEach { row ->
                                metadataStore.tombstones.persistDelete(
                                    mappingId,
                                    row.relativePath,
                                    row.remoteId,
                                    row.isFolder
                                )
                            }
                    }
                }
            }
            // Soft Ready paints sync-meta when GetEntities empty — purge all cascade ids (Win).
            runCatching { metadataStore.removeByRemoteIds(deletedIds) }
            runCatching { metadataStore.dropListingCacheRemoteIds(deletedIds) }
            runCatching { cloudListingDiskCache.removeRemoteIds(deletedIds) }
            if (wasMappedRoot) {
                unmapFolderQuiet(id)
            } else if (mirror != null && mirror.relativePath.isNotBlank()) {
                val mapping = mappings.firstOrNull {
                    it.localPath == mirror.rootUri
                }
                val mappingId = mapping?.cloudFolderId?.replace("-", "")
                if (mappingId != null) {
                    runCatching { metadataStore.delete(mappingId, mirror.relativePath) }
                    // Drop descendant meta under the deleted folder path (prefix).
                    runCatching {
                        val prefix = mirror.relativePath.trim('/').lowercase()
                        if (prefix.isNotEmpty()) {
                            metadataStore.getAll(mappingId)
                                .filter {
                                    val rel = it.relativePath.replace('\\', '/').trim('/').lowercase()
                                    rel == prefix || rel.startsWith("$prefix/")
                                }
                                .forEach { metadataStore.delete(mappingId, it.relativePath) }
                        }
                    }
                }
            }
            val goneKeys = deletedIds.map { CloudFolderDelete.normalizeRemoteId(it) }.toHashSet()
            for (gone in deletedIds) {
                deletedRemoteIds.add(CloudFolderDelete.normalizeRemoteId(gone))
            }
            // Drop known ids from folder-tree cache so Soft Ready seed cannot resurrect rows.
            val treeKeys = folderTreeChildren.keys.toList()
            for (key in treeKeys) {
                if (goneKeys.contains(CloudFolderDelete.normalizeRemoteId(key))) {
                    folderTreeChildren.remove(key)
                    continue
                }
                folderTreeChildren[key] = folderTreeChildren[key].orEmpty().filter { n ->
                    !goneKeys.contains(CloudFolderDelete.normalizeRemoteId(n.id))
                }
            }

            val openFile = _state.value.cloudOpenFile
            if (openFile?.id.equals(id, ignoreCase = true)) {
                clearCloudFileOpen()
            }

            // Chrome Done = Api + local purge (Win optimistic). Soft Ready / loadCloudFolder background.
            for (kid in knownIds) {
                pendingDeleteIds.remove(CloudFolderDelete.normalizeRemoteId(kid))
            }
            pendingDeleteIds.remove(pendingKey)
            ru.protolink.communicator.sync.engine.CloudTransferAbortGate.clearAborted(deletedIds)
            val statusOk = CloudFolderDelete.deletedStatus(uiLang(), name)
            _state.update { st ->
                st.copy(
                    status = statusOk,
                    cloudItems = st.cloudItems.filter { row ->
                        !goneKeys.contains(CloudFolderDelete.normalizeRemoteId(row.id))
                    }
                )
            }

            // Background: CancelAndWaitIdle (Win parity) + mirror IO + quiet reload.
            val listed = currentFolderId
            backgroundStarted = true
            viewModelScope.launch {
                try {
                    SyncFlight.cancelAndWaitIdle(8_000L)
                    CloudFolderDelete.softDeleteLocalMirror(localFs, mirror, isFolder)
                    if (listed != null) {
                        loadCloudFolder(listed, statusAfterLoad = statusOk)
                    }
                    refreshFolderTree()
                } catch (bg: Exception) {
                    showError("Delete cleanup", httpDetail(bg), bg)
                } finally {
                    SyncFlight.resumeCloudMutation()
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            // AT-BF1-4: Cancel mid-flight — local disk intact; no optimistic purge as success.
            for (kid in knownIds) {
                pendingDeleteIds.remove(CloudFolderDelete.normalizeRemoteId(kid))
            }
            pendingDeleteIds.remove(CloudFolderDelete.normalizeRemoteId(id))
            _state.update {
                it.copy(status = CloudBigFolderOpControl.CANCELLED_STATUS, syncing = false)
            }
            throw e
        } catch (e: Exception) {
            for (kid in knownIds) {
                pendingDeleteIds.remove(CloudFolderDelete.normalizeRemoteId(kid))
            }
            pendingDeleteIds.remove(CloudFolderDelete.normalizeRemoteId(id))
            _state.update { st ->
                st.copy(
                    cloudItems = st.cloudItems.map { row ->
                        if (!row.id.equals(id, ignoreCase = true)) row
                        else row.copy(
                            syncPhase = ru.protolink.communicator.sync.model.CloudItemSyncStatus.PhaseFailed,
                            syncStatusLabel = ru.protolink.communicator.sync.model.CloudItemSyncStatus.Failed
                        )
                    }
                )
            }
            val http = e as? retrofit2.HttpException
            if (http?.code() == 403) {
                _state.update { it.copy(status = CloudFolderDelete.permissionDenied(uiLang())) }
            } else {
                showError("Delete failed", httpDetail(e), e)
            }
        } finally {
            if (!backgroundStarted) {
                SyncFlight.resumeCloudMutation()
            }
        }
        }
    }

    /**
     * CDC1: discard incomplete download partials for aborted ids only (Transferring/Pending meta).
     * Never wipe Synced siblings / whole-tree.
     */
    private fun discardIncompletePartialsForAbortedIds(abortedIds: Collection<String>) {
        if (abortedIds.isEmpty()) return
        val aborted = abortedIds.map {
            ru.protolink.communicator.sync.engine.CloudTransferAbortGate.normalizeId(it)
        }.toHashSet()
        val mappings = runCatching { mappingStore.load() }.getOrDefault(emptyList())
        for (map in mappings) {
            if (map.localPath.isBlank()) continue
            val mid = map.cloudFolderId.replace("-", "")
            val rows = runCatching { metadataStore.getAll(mid) }.getOrDefault(emptyList())
                .map {
                    ru.protolink.communicator.sync.engine.CloudDeleteCancelTransfers.MetaRow(
                        remoteId = it.remoteId,
                        relativePath = it.relativePath,
                        isFolder = it.isFolder,
                        syncPhase = it.syncPhase
                    )
                }
            ru.protolink.communicator.sync.engine.CloudDeleteCancelTransfers
                .discardIncompletePartialsForIds(localFs, map.localPath, rows, aborted)
        }
    }

    /** Known children for progressive delete (folder-tree / sync-meta / listing) — no HTTP. */
    private fun enumerateKnownChildrenForDelete(parentId: String): List<CloudFolderDelete.ChildRef> {
        val list = ArrayList<CloudFolderDelete.ChildRef>()
        folderTreeChildren.entries
            .firstOrNull { it.key.equals(parentId, ignoreCase = true) }
            ?.value
            ?.forEach { n ->
                list.add(
                    CloudFolderDelete.ChildRef(
                        id = n.id,
                        code = CloudCodes.CLOUD_FOLDER,
                        typeEntityId = CloudEntityClassify.TYPE_CLOUD_FOLDER_ID
                    )
                )
            }
        runCatching {
            mappingStore.load().flatMap { m ->
                val mid = m.cloudFolderId.replace("-", "")
                runCatching { metadataStore.getAll(mid) }.getOrDefault(emptyList())
            }
        }.getOrDefault(emptyList())
            .filter {
                it.parentRemoteId.isNotBlank() &&
                    CloudFolderDelete.normalizeRemoteId(it.parentRemoteId) ==
                    CloudFolderDelete.normalizeRemoteId(parentId)
            }
            .forEach { row ->
                if (row.remoteId.isBlank()) return@forEach
                list.add(
                    CloudFolderDelete.ChildRef(
                        id = row.remoteId,
                        code = if (row.isFolder) CloudCodes.CLOUD_FOLDER else CloudCodes.CLOUD_FILE,
                        typeEntityId = if (row.isFolder) {
                            CloudEntityClassify.TYPE_CLOUD_FOLDER_ID
                        } else {
                            CloudEntityClassify.TYPE_CLOUD_FILE_ID
                        }
                    )
                )
            }
        val listed = currentFolderId
        if (listed != null && listed.equals(parentId, ignoreCase = true)) {
            for (row in _state.value.cloudItems) {
                list.add(
                    CloudFolderDelete.ChildRef(
                        id = row.id,
                        code = if (row.isFolder) CloudCodes.CLOUD_FOLDER else CloudCodes.CLOUD_FILE,
                        typeEntityId = if (row.isFolder) {
                            CloudEntityClassify.TYPE_CLOUD_FOLDER_ID
                        } else {
                            CloudEntityClassify.TYPE_CLOUD_FILE_ID
                        }
                    )
                )
            }
        }
        return list
    }

    /**
     * Gather folder/file ids under [rootId] from local folder-tree cache, sync-meta, and
     * current listing — no GetEntities. Used to purge after single-root DeleteEntity.
     */
    private fun collectKnownLocalSubtreeIds(rootId: String, into: MutableCollection<String>) {
        val metaByParent = linkedMapOf<String, MutableList<CloudFolderDelete.ChildRef>>()
        val allMeta = runCatching {
            // All mappings: Soft Ready may hold children under any map that covers this tree.
            mappingStore.load().flatMap { m ->
                val mid = m.cloudFolderId.replace("-", "")
                runCatching { metadataStore.getAll(mid) }.getOrDefault(emptyList())
            }
        }.getOrDefault(emptyList())
        for (row in allMeta) {
            if (row.remoteId.isBlank() || row.parentRemoteId.isBlank()) continue
            val parentKey = CloudFolderDelete.normalizeRemoteId(row.parentRemoteId)
            metaByParent.getOrPut(parentKey) { mutableListOf() }.add(
                CloudFolderDelete.ChildRef(
                    id = row.remoteId,
                    code = if (row.isFolder) CloudCodes.CLOUD_FOLDER else CloudCodes.CLOUD_FILE,
                    typeEntityId = if (row.isFolder) {
                        CloudEntityClassify.TYPE_CLOUD_FOLDER_ID
                    } else {
                        CloudEntityClassify.TYPE_CLOUD_FILE_ID
                    }
                )
            )
        }

        CloudFolderDelete.collectKnownSubtreeIds(
            rootId = rootId,
            knownChildren = { parentId ->
                val list = ArrayList<CloudFolderDelete.ChildRef>()
                folderTreeChildren.entries
                    .firstOrNull { it.key.equals(parentId, ignoreCase = true) }
                    ?.value
                    ?.forEach { n ->
                        list.add(
                            CloudFolderDelete.ChildRef(
                                id = n.id,
                                code = CloudCodes.CLOUD_FOLDER,
                                typeEntityId = CloudEntityClassify.TYPE_CLOUD_FOLDER_ID
                            )
                        )
                    }
                metaByParent[CloudFolderDelete.normalizeRemoteId(parentId)]?.let { list.addAll(it) }
                if (currentFolderId.equals(parentId, ignoreCase = true)) {
                    for (row in _state.value.cloudItems) {
                        list.add(
                            CloudFolderDelete.ChildRef(
                                id = row.id,
                                code = if (row.isFolder) CloudCodes.CLOUD_FOLDER else CloudCodes.CLOUD_FILE,
                                typeEntityId = if (row.isFolder) {
                                    CloudEntityClassify.TYPE_CLOUD_FOLDER_ID
                                } else {
                                    CloudEntityClassify.TYPE_CLOUD_FILE_ID
                                }
                            )
                        )
                    }
                }
                list
            },
            into = into
        )
    }

    /** Unmap without status toast (mapped-root delete honesty). */
    private fun unmapFolderQuiet(cloudFolderId: String) {
        val list = mappingStore.load().toMutableList()
        if (list.none { it.cloudFolderId.equals(cloudFolderId, ignoreCase = true) }) return
        list.removeAll { it.cloudFolderId.equals(cloudFolderId, ignoreCase = true) }
        mappingStore.save(list)
        val mappingId = cloudFolderId.replace("-", "")
        runCatching { metadataStore.clearMapping(mappingId) }
        _state.update { it.copy(mappings = list) }
    }

    fun loadContacts() = viewModelScope.launch {
        val userId = auth.current()?.userId ?: return@launch
        val gen = contactsLoadGeneration.incrementAndGet()
        // New load: no authoritative bag kids until this attempt completes GetEntities.
        lastAuthoritativeOnlineContactIds = null
        _state.update { it.copy(isContactsLoading = true) }
        // Sick/cold: paint last-good disk contacts before online prefer (never blank wipe).
        if (_state.value.contacts.isEmpty()) {
            tryPaintContactsFromDisk(userId)
        }
        // Leave Loading chrome if Interactive budget elapses (never silent empty forever).
        // Budget ≠ connectivity — do not sticky OfflineBanner (Win PreferOnlineUiCache).
        launch {
            delay(MessengerContactsLoad.InteractiveHttpTimeoutMs)
            if (gen == contactsLoadGeneration.get() && _state.value.isContactsLoading) {
                _state.update { cur ->
                    val proposed = when {
                        PreferOnlineUiCache.ShouldShowOfflineBannerOnInteractiveBudgetElapsed &&
                            PreferOnlineUiCache.shouldKeepCacheOnSoftFail(true, cur.contacts.isNotEmpty()) ->
                            ShareSheetStrings.offlineBanner(uiLang())
                        cur.contacts.isEmpty() -> MessengerContactsLoad.LoadFailedSoft
                        else -> cur.status
                    }
                    val status = ForceStatusGuard.statusOrNull(
                        forceRunning = cur.forceRunning,
                        forcePreferred = SyncFlight.forcePreferred.get(),
                        proposed = proposed,
                        syncing = cur.syncing
                    ) ?: cur.status
                    cur.copy(isContactsLoading = false, status = status)
                }
            }
        }
        try {
            // Prefer disk bag only when last-good list is partner-bearing — sticky thin priorBag
            // must not skip StartupFast escalate (UC_BAG_PICK_STARTUPFAST / Tina off newest page).
            val diskContactCount = messengerDiskCache.tryLoadContacts(userId).size
                .coerceAtLeast(_state.value.contacts.size)
            val bagFromCache =
                if (PreferOnlineUiCache.ShouldPreferCachedUserContactsBag &&
                    PreferOnlineUiCache.shouldTrustCachedUserContactsBagId(diskContactCount)
                ) {
                    messengerDiskCache.tryLoadUserContactsBagId(userId)
                } else {
                    null
                }
            val bagId = if (!bagFromCache.isNullOrBlank()) {
                bagFromCache
            } else {
                withTimeoutOrNull(MessengerContactsLoad.InteractiveHttpTimeoutMs) {
                    ensureUserContactsBagIdStartupFast(userId)
                }
            }
            if (gen != contactsLoadGeneration.get()) return@launch
            if (bagId.isNullOrBlank()) {
                _state.update { cur ->
                    val proposed = if (cur.contacts.isEmpty()) {
                        MessengerContactsLoad.LoadFailedSoft
                    } else {
                        // Budget abandon ≠ connectivity — keep paint; Continue reconciles richest.
                        cur.status
                    }
                    val status = ForceStatusGuard.statusOrNull(
                        forceRunning = cur.forceRunning,
                        forcePreferred = SyncFlight.forcePreferred.get(),
                        proposed = proposed,
                        syncing = cur.syncing
                    ) ?: cur.status
                    cur.copy(
                        contacts = if (cur.contacts.isEmpty()) emptyList() else cur.contacts,
                        status = status,
                        isContactsLoading = false
                    )
                }
                // Thin plant must not stick while Continue awaits EnsureBagId (storm).
                stripThinUntrustedContactsOnInteractiveAbandon(userId)
                // Win budget-elapsed parity: still richest-bag reconcile in background (Tina).
                launch { continueContactsAfterPaint(userId, "", gen) }
                return@launch
            }
            userContactsBagId = bagId

            // Timeout ≠ empty bag: do not treat Interactive cancel as authoritative empty online
            // (that left planted stale sticky under shrink-guard after ensureSelf merge).
            val contactsOrTimeout = withTimeoutOrNull(MessengerContactsLoad.InteractiveHttpTimeoutMs) {
                api.getEntities(
                    GetEntitiesRequest(parentIds = listOf(bagId), includeValues = true, take = 2000)
                )
            }
            if (gen != contactsLoadGeneration.get()) return@launch
            if (contactsOrTimeout == null) {
                // Timeout: leave lastAuthoritativeOnlineContactIds untouched (still null / prior).
                _state.update { cur ->
                    cur.copy(isContactsLoading = false)
                }
                stripThinUntrustedContactsOnInteractiveAbandon(userId)
                launch { continueContactsAfterPaint(userId, bagId, gen) }
                return@launch
            }

            // Prefer-online ASAP: self row uses signed-in login immediately (not UUID), so planted
            // stale disk names are replaced before background GetUserById finishes (Win parity).
            val meLogin = auth.current()?.login?.takeIf { it.isNotBlank() }
            val items = mutableListOf<ContactItem>()
            for (e in contactsOrTimeout) {
                val uid = MessengerContactsLoad.tryParseContactUserId(
                    e.values,
                    e.code,
                    selfUserId = userId,
                    selfLogin = meLogin
                ) ?: continue
                items.add(
                    ContactItem(
                        uid,
                        MessengerContactsLoad.displayNameForContact(
                            contactUserId = uid,
                            selfUserId = userId,
                            peerProvisional = uid,
                            selfLogin = meLogin
                        )
                    )
                )
            }

            val ready = items.distinctBy { c -> c.userId.lowercase() }
            lastAuthoritativeOnlineContactIds = ready.map { it.userId }
            applyOnlineContactsToState(ready)
            mergeGroupChatsFromApi(gen)
            persistContactsDiskAsap(userId)
            // Stay on chat list until the user opens a conversation (phones show list first).
            refreshUnreadBadges()
            if (_state.value.shareSheet.showAddPeople) rebuildShareContactPicker()

            // Self-row + name enrich after first paint (Background OK; do not starve Interactive).
            launch {
                continueContactsAfterPaint(userId, bagId, gen)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("ProtoLinkContacts", "loadContacts failed", e)
            if (gen != contactsLoadGeneration.get()) return@launch
            val connectivity = ApiConnectivity.isExpectedConnectivityFailure(e)
            _state.update { cur ->
                val proposed = when {
                    PreferOnlineUiCache.shouldKeepCacheOnSoftFail(connectivity, cur.contacts.isNotEmpty()) ->
                        ShareSheetStrings.offlineBanner(uiLang())
                    cur.contacts.isEmpty() -> MessengerContactsLoad.LoadFailedSoft
                    else -> "Contacts failed: ${e.message}"
                }
                val status = ForceStatusGuard.statusOrNull(
                    forceRunning = cur.forceRunning,
                    forcePreferred = SyncFlight.forcePreferred.get(),
                    proposed = proposed,
                    syncing = cur.syncing
                ) ?: cur.status
                cur.copy(status = status, isContactsLoading = false)
            }
            if (PreferOnlineUiCache.shouldKeepCacheOnSoftFail(connectivity, _state.value.contacts.isNotEmpty())) {
                val softBag = userContactsBagId
                    ?: messengerDiskCache.tryLoadUserContactsBagId(userId)
                if (!softBag.isNullOrBlank()) {
                    launch { continueContactsAfterPaint(userId, softBag, gen) }
                }
            }
        } finally {
            if (gen == contactsLoadGeneration.get() && _state.value.isContactsLoading) {
                _state.update { it.copy(isContactsLoading = false) }
            }
        }
    }

    private fun tryPaintContactsFromDisk(ownerUserId: String) {
        val cached = messengerDiskCache.tryLoadContacts(ownerUserId)
        if (!PreferOnlineUiCache.shouldPaintCacheBeforeOnline(cached.isNotEmpty())) return
        val hidden = messengerDiskCache.tryLoadHiddenPeerIds(ownerUserId)
        val painted = MessengerPeerHideForMe.omitHiddenPeers(
            contacts = cached.map { row ->
                ContactItem(
                    userId = row.id,
                    displayName = if (row.isGroup) {
                        row.name.ifBlank { row.id }
                    } else {
                        MessengerContactsLoad.displayNameForContact(
                            contactUserId = row.id,
                            selfUserId = ownerUserId,
                            peerProvisional = row.name,
                            selfLogin = auth.current()?.login
                        )
                    },
                    isGroup = row.isGroup
                )
            },
            hiddenPartnerIds = hidden,
            isGroup = { it.isGroup },
            idOf = { it.userId }
        )
        _state.update { cur ->
            if (cur.contacts.isNotEmpty()) cur
            else cur.copy(contacts = painted)
        }
        Log.i("ProtoLinkContacts", "disk paint contacts count=${painted.size}")
    }

    private fun persistContactsDiskAsap(ownerUserId: String) {
        val contacts = _state.value.contacts
        val existing = messengerDiskCache.tryLoadContacts(ownerUserId)
        if (contacts.isEmpty()) {
            // Authoritative empty / enrich-drop: wipe thin planted disk (Tina rich disk kept).
            if (PreferOnlineUiCache.shouldClearContactsCacheWhenIncomingEmpty(existing.size)) {
                messengerDiskCache.saveContactsAsap(ownerUserId, emptyList(), null)
            }
            return
        }
        val bagToPersist =
            if (PreferOnlineUiCache.shouldPersistUserContactsBagId(contacts.size)) {
                userContactsBagId
            } else {
                null
            }
        val incomingSubset = PreferOnlineUiCache.isOnlineSubsetOfPainted(
            contacts.map { it.userId },
            existing.map { it.id }
        )
        if (!PreferOnlineUiCache.shouldReplaceContactsCache(
                contacts.size,
                existing.size,
                incomingSubset
            )
        ) {
            if (!bagToPersist.isNullOrBlank()) {
                messengerDiskCache.saveContactsAsap(
                    ownerUserId,
                    if (existing.isNotEmpty()) {
                        existing
                    } else {
                        contacts.map {
                            MessengerDiskCache.CachedContact(it.userId, it.displayName, it.isGroup)
                        }
                    },
                    bagToPersist
                )
            }
            return
        }
        messengerDiskCache.saveContactsAsap(
            ownerUserId,
            contacts.map {
                MessengerDiskCache.CachedContact(it.userId, it.displayName, it.isGroup)
            },
            bagToPersist
        )
    }

    /**
     * Interactive timeout/abandon: replace thin planted STALE with signed-in self login ASAP
     * (UI + disk) so prefer-online is not sticky while Continue awaits bag kids / EnsureBagId.
     */
    private fun stripThinUntrustedContactsOnInteractiveAbandon(userId: String) {
        val painted = _state.value.contacts
        val peerCount = painted.count { !it.isGroup }
        if (!PreferOnlineUiCache.shouldStripThinPaintOnInteractiveAbandon(peerCount)) return
        val meLogin = auth.current()?.login?.takeIf { it.isNotBlank() }
        val keptGroups = painted.filter { it.isGroup }
        val selfOnly =
            (if (meLogin != null) listOf(ContactItem(userId, meLogin)) else emptyList()) + keptGroups
        _state.update { cur ->
            cur.copy(contacts = selfOnly, isContactsLoading = false)
        }
        messengerDiskCache.saveContactsAsap(
            userId,
            selfOnly.map { MessengerDiskCache.CachedContact(it.userId, it.displayName, it.isGroup) },
            userContactsBagId = null
        )
        Log.i(
            "ProtoLinkContacts",
            "strip thin plant on interactive abandon → self=${selfOnly.size}"
        )
    }

    /** Apply online bag kids with prefer-online reconcile (subset-aware replace + name upsert). */
    private fun applyOnlineContactsToState(ready: List<ContactItem>) {
        val me = auth.current()?.userId.orEmpty()
        val hidden = if (me.isNotBlank()) {
            messengerDiskCache.tryLoadHiddenPeerIds(me)
        } else {
            emptySet()
        }
        val painted = _state.value.contacts
        val keptGroups = painted.filter { it.isGroup }
        val peerPainted = painted.filter { !it.isGroup }
        val onlineVisible = MessengerPeerHideForMe.omitHiddenPeers(
            contacts = ready,
            hiddenPartnerIds = hidden,
            isGroup = { it.isGroup },
            idOf = { it.userId }
        )
        val reconciledPeers = PreferOnlineUiCache.reconcileContactsAfterOnline(
            painted = peerPainted,
            online = onlineVisible,
            idOf = { it.userId }
        ).let { peers ->
            MessengerPeerHideForMe.omitHiddenPeers(
                contacts = peers,
                hiddenPartnerIds = hidden,
                isGroup = { it.isGroup },
                idOf = { it.userId }
            )
        }
        val reconciled = reconciledPeers + keptGroups.filter { g ->
            reconciledPeers.none { it.userId.equals(g.userId, ignoreCase = true) }
        }
        Log.i("ProtoLinkContacts", "online replace contacts count=${reconciled.size}")
        _state.update { cur ->
            val proposed = "Contacts: ${reconciled.size}"
            val status = ForceStatusGuard.statusOrNull(
                forceRunning = cur.forceRunning,
                forcePreferred = SyncFlight.forcePreferred.get(),
                proposed = proposed,
                syncing = cur.syncing
            ) ?: cur.status
            cur.copy(contacts = reconciled, status = status, isContactsLoading = false)
        }
    }

    /**
     * Prefer Api Chats-union groups into the same Contacts list (CHATS1).
     * Peers stay on UserContacts bag.
     * NDC1: after successful Prefer Api chats, drop local groups omitted by Api (ghost seed).
     */
    private suspend fun mergeGroupChatsFromApi(generation: Int) {
        try {
            val body = withTimeoutOrNull(MessengerContactsLoad.InteractiveHttpTimeoutMs) {
                api.getMessengerChats().string()
            } ?: return
            if (generation != contactsLoadGeneration.get()) return
            val groups = MessengerChatsUnion.groupRowsOnly(MessengerChatsUnion.parseRows(body))
            val apiGroupIds = groups.mapNotNull { it.conversationGroupId }
            val ownerId = auth.current()?.userId.orEmpty()
            val omitted = MessengerNdcGhostDrop.omittedGroupIds(
                contacts = _state.value.contacts,
                apiGroupIds = apiGroupIds,
                isGroup = { it.isGroup },
                idOf = { it.userId }
            )
            if (ownerId.isNotBlank()) {
                for (ghostId in omitted) {
                    messengerDiskCache.deleteGroupMessagesAsap(ownerId, ghostId)
                }
            }
            _state.update { cur ->
                var next = MessengerNdcGhostDrop.dropOmittedGroups(
                    contacts = cur.contacts,
                    apiGroupIds = apiGroupIds,
                    isGroup = { it.isGroup },
                    idOf = { it.userId }
                )
                for (row in groups) {
                    val groupId = row.conversationGroupId ?: continue
                    val title = row.title.ifBlank { groupId }
                    val existing = next.firstOrNull { it.isGroup && it.userId.equals(groupId, true) }
                    next = if (existing != null) {
                        if (existing.displayName == title) next
                        else next.map {
                            if (it.isGroup && it.userId.equals(groupId, true)) {
                                it.copy(displayName = title)
                            } else it
                        }
                    } else {
                        next + ContactItem(
                            userId = groupId,
                            displayName = title,
                            isGroup = true
                        )
                    }
                }
                val selected = cur.selectedContact
                val clearSelected = MessengerNdcGhostDrop.isSelectedGroupDropped(
                    selectedId = selected?.userId,
                    selectedIsGroup = selected?.isGroup == true,
                    apiGroupIds = apiGroupIds
                )
                cur.copy(
                    contacts = next,
                    selectedContact = if (clearSelected) null else selected,
                    messages = if (clearSelected) emptyList() else cur.messages,
                    isChatLoading = if (clearSelected) false else cur.isChatLoading
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ProtoLinkContacts", "mergeGroupChatsFromApi soft-fail", e)
        }
    }

    /**
     * Startup-fast bag for Messenger contacts ASAP (#messenger-startup-priority).
     * Short first page: enrich + pick. Full page (newest-first truncation): escalate
     * page-all + early-exit enrich so partner bags off-page (Tina) are not hidden.
     */
    private suspend fun ensureUserContactsBagIdStartupFast(userId: String): String? =
        UserContactsBagClient.ensureBagIdStartupFast(
            api,
            userId,
            selfLogin = auth.current()?.login?.takeIf { it.isNotBlank() }
        )

    private suspend fun continueContactsAfterPaint(
        userId: String,
        bagId: String,
        gen: Int
    ) {
        try {
            // Win ContinueContacts order: known-bag kids / ensureSelf+enrich BEFORE EnsureBagId.
            // Prior richest-first starved online replace under Sync/Notes GetEntities storm
            // (disk paint only; planted STALE sticky; no online-replace log).
            if (bagId.isNotBlank()) {
                replaceContactRowsFromBag(bagId, userId, gen)
                if (gen != contactsLoadGeneration.get()) return
            } else {
                val activeBag = userContactsBagId.orEmpty()
                if (activeBag.isNotBlank()) {
                    val partnerBearingBefore =
                        PreferOnlineUiCache.shouldKeepPaintedOnAuthoritativeEmptyOnline(
                            _state.value.contacts.count { !it.isGroup }
                        )
                    ensureSelfContactRow(userId, activeBag, gen)
                    if (gen != contactsLoadGeneration.get()) return
                    pruneUntrustedContactsAfterEnsureSelf(userId, partnerBearingBefore, gen)
                    if (gen != contactsLoadGeneration.get()) return
                }
                mergeGroupChatsFromApi(gen)
                if (gen != contactsLoadGeneration.get()) return
                enrichContactDisplayNames(userId, gen)
                if (gen != contactsLoadGeneration.get()) return
                persistContactsDiskAsap(userId)
            }

            // Background richest-bag escalate (Tina off StartupFast newest page).
            val rich = UserContactsBagClient.ensureBagId(
                api,
                userId,
                selfLogin = auth.current()?.login?.takeIf { it.isNotBlank() }
            )
            if (gen != contactsLoadGeneration.get()) return
            if (!rich.isNullOrBlank() && (
                    userContactsBagId.isNullOrBlank() ||
                        !rich.equals(userContactsBagId, ignoreCase = true)
                    )
            ) {
                userContactsBagId = rich
                replaceContactRowsFromBag(rich, userId, gen)
            } else {
                mergeGroupChatsFromApi(gen)
                if (gen != contactsLoadGeneration.get()) return
                persistContactsDiskAsap(userId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Soft: provisional list already shown.
            Log.w("ProtoLinkContacts", "continueContactsAfterPaint soft-fail", e)
            if (ApiConnectivity.isExpectedConnectivityFailure(e) &&
                PreferOnlineUiCache.shouldKeepCacheOnSoftFail(true, _state.value.contacts.isNotEmpty())
            ) {
                _state.update { cur ->
                    val proposed = ShareSheetStrings.offlineBanner(uiLang())
                    val status = ForceStatusGuard.statusOrNull(
                        forceRunning = cur.forceRunning,
                        forcePreferred = SyncFlight.forcePreferred.get(),
                        proposed = proposed,
                        syncing = cur.syncing
                    ) ?: cur.status
                    cur.copy(status = status)
                }
            }
        }
    }

    /** Bag swap after EnsureBagId must not shrink a richer startup/disk paint. */
    private suspend fun replaceContactRowsFromBag(bagId: String, userId: String, gen: Int) {
        val contacts = runCatching {
            api.getEntities(
                GetEntitiesRequest(parentIds = listOf(bagId), includeValues = true, take = 2000)
            )
        }.getOrNull() ?: return
        if (gen != contactsLoadGeneration.get()) return

        val meLogin = auth.current()?.login?.takeIf { it.isNotBlank() }
        val items = mutableListOf<ContactItem>()
        for (e in contacts) {
            val uid = MessengerContactsLoad.tryParseContactUserId(
                e.values,
                e.code,
                selfUserId = userId,
                selfLogin = meLogin
            ) ?: continue
            items.add(
                ContactItem(
                    uid,
                    MessengerContactsLoad.displayNameForContact(
                        contactUserId = uid,
                        selfUserId = userId,
                        peerProvisional = uid,
                        selfLogin = meLogin
                    )
                )
            )
        }
        val ready = items.distinctBy { c -> c.userId.lowercase() }
        lastAuthoritativeOnlineContactIds = ready.map { it.userId }
        // Shrink-guard inside reconcile keeps Tina when thin ⊆ rich.
        applyOnlineContactsToState(ready)
        val partnerBearingBefore =
            PreferOnlineUiCache.shouldKeepPaintedOnAuthoritativeEmptyOnline(
                _state.value.contacts.count { !it.isGroup }
            )
        ensureSelfContactRow(userId, bagId, gen)
        if (gen != contactsLoadGeneration.get()) return
        pruneUntrustedContactsAfterEnsureSelf(userId, partnerBearingBefore, gen)
        if (gen != contactsLoadGeneration.get()) return
        mergeGroupChatsFromApi(gen)
        if (gen != contactsLoadGeneration.get()) return
        enrichContactDisplayNames(userId, gen)
        if (gen != contactsLoadGeneration.get()) return
        persistContactsDiskAsap(userId)
        refreshUnreadBadges()
        if (_state.value.shareSheet.showAddPeople) rebuildShareContactPicker()
    }

    /** Drop planted/foreign peer rows after ensureSelf (PREFER_ONLINE_STALE_PLANT). Keep MGC1 groups. */
    private fun pruneUntrustedContactsAfterEnsureSelf(
        userId: String,
        partnerBearingPaintBeforeEnsureSelf: Boolean,
        gen: Int
    ) {
        if (gen != contactsLoadGeneration.get()) return
        val groups = _state.value.contacts.filter { it.isGroup }
        val peers = _state.value.contacts.filter { !it.isGroup }
        val prunedPeers = PreferOnlineUiCache.retainTrustedContactsAfterEnsureSelf(
            contacts = peers,
            selfId = userId,
            authoritativeOnlineIds = lastAuthoritativeOnlineContactIds,
            partnerBearingPaintBeforeEnsureSelf = partnerBearingPaintBeforeEnsureSelf,
            idOf = { it.userId }
        )
        val pruned = prunedPeers + groups.filter { g ->
            prunedPeers.none { it.userId.equals(g.userId, ignoreCase = true) }
        }
        if (pruned.size == _state.value.contacts.size &&
            pruned.map { it.userId.lowercase() } ==
            _state.value.contacts.map { it.userId.lowercase() }
        ) {
            return
        }
        _state.update { cur ->
            val proposed = "Contacts: ${pruned.size}"
            val status = ForceStatusGuard.statusOrNull(
                forceRunning = cur.forceRunning,
                forcePreferred = SyncFlight.forcePreferred.get(),
                proposed = proposed,
                syncing = cur.syncing
            ) ?: cur.status
            cur.copy(contacts = pruned, status = status)
        }
    }

    private suspend fun enrichContactDisplayNames(userId: String, gen: Int) {
        val current = _state.value.contacts
        val forceRefresh = PreferOnlineUiCache.ShouldForceLoginRefreshAfterCachePaint
        val meLogin = auth.current()?.login?.takeIf { it.isNotBlank() }
        val enriched = current.mapNotNull { c ->
            when {
                c.isGroup -> c // Prefer Api chats title; never GetUserById on ConversationGroupId.
                else -> {
                    val lookup = runCatching { api.getUserById(c.userId) }
                    val u = lookup.getOrNull()
                    val lookupSucceeded = lookup.isSuccess && u != null
                    // Prefer lasting name/login email — never replace bag email with GUID-shaped name.
                    // Self uses the same enrich path as peers (#messenger-self-as-contact).
                    val display = ShareAddPeople.pickResolvedDisplayName(u?.name, u?.login)
                        ?: c.displayName.takeIf {
                            !ShareAddPeople.isGuidText(it) &&
                                !it.equals(MessengerContactsLoad.LegacySelfBrandLabel, ignoreCase = true)
                        }
                        ?: meLogin.takeIf { c.userId.equals(userId, true) }
                    val connectivity = lookup.exceptionOrNull()?.let {
                        ApiConnectivity.isExpectedConnectivityFailure(it)
                    } == true
                    when {
                        display != null -> c.copy(displayName = display)
                        PreferOnlineUiCache.shouldDropUnknownContactAfterLoginRefresh(
                            forceLoginRefresh = forceRefresh,
                            userLookupSucceeded = lookupSucceeded,
                            isExpectedConnectivityFailure = connectivity
                        ) -> null
                        else -> c
                    }
                }
            }
        }.sortedBy { it.displayName.lowercase() }
        if (gen != contactsLoadGeneration.get()) return
        val selectedId = _state.value.selectedContact?.userId
        _state.update { s ->
            val proposed = "Contacts: ${enriched.size}"
            val status = ForceStatusGuard.statusOrNull(
                forceRunning = s.forceRunning,
                forcePreferred = SyncFlight.forcePreferred.get(),
                proposed = proposed,
                syncing = s.syncing
            ) ?: s.status
            s.copy(
                contacts = enriched.map { e ->
                    val prev = s.contacts.firstOrNull { it.userId.equals(e.userId, true) }
                    e.copy(unreadCount = prev?.unreadCount ?: 0)
                },
                selectedContact = selectedId?.let { id ->
                    val hit = enriched.firstOrNull { it.userId.equals(id, true) }
                    val prev = s.selectedContact
                    hit?.copy(unreadCount = prev?.unreadCount ?: 0) ?: s.selectedContact
                } ?: s.selectedContact,
                status = status
            )
        }
        refreshUnreadBadges()
        if (_state.value.shareSheet.showAddPeople) rebuildShareContactPicker()
    }

    private suspend fun ensureSelfContactRow(userId: String, bagId: String, gen: Int) {
        if (gen != contactsLoadGeneration.get()) return
        val selfHit = runCatching {
            api.getEntities(
                GetEntitiesRequest(
                    parentIds = listOf(bagId, userId),
                    includeValues = true,
                    take = 10
                )
            ).firstOrNull()
        }.getOrNull()
        if (gen != contactsLoadGeneration.get()) return
        val hasSelf = _state.value.contacts.any { it.userId.equals(userId, true) }
        if (hasSelf) {
            // Keep existing self row; enrichContactDisplayNames paints login/name like peers.
            return
        }
        val bagCode = auth.current()?.login?.takeIf { it.isNotBlank() }
            ?: selfHit?.code?.takeIf { it.isNotBlank() }
            ?: "Me"
        if (selfHit == null) {
            runCatching {
                api.addEntity(
                    AddEntityRequest(
                        code = bagCode,
                        parentIds = listOf(bagId, userId),
                        values = listOf(
                            AddValueRequest(value = "userid:$userId", parentIds = emptyList())
                        )
                    )
                )
            }
        }
        if (gen != contactsLoadGeneration.get()) return
        _state.update { cur ->
            if (cur.contacts.any { it.userId.equals(userId, true) }) cur
            else {
                cur.copy(
                    contacts = listOf(
                        ContactItem(userId, bagCode)
                    ) + cur.contacts
                )
            }
        }
    }

    fun selectContact(c: ContactItem) {
        val me = auth.current()?.userId
        val gen = chatSelectGeneration.incrementAndGet()
        val moreOlder = hasMoreOlderByContact[c.userId.lowercase()] == true
        _state.update {
            it.copy(
                selectedContact = c,
                messages = emptyList(),
                isChatLoading = false,
                chatLoadError = null,
                hasMoreOlderHistory = moreOlder,
                isLoadingOlderHistory = false,
                editingMessageId = null
            )
        }
        if (me != null) tryPaintMessagesFromDisk(me, c.userId, c.isGroup)
        val hasCached = _state.value.messages.isNotEmpty()
        val showLoading = MessengerChatLoad.shouldShowLoadingOnSelect(
            hasSelectedContact = true,
            hasCachedThread = hasCached
        )
        if (showLoading) {
            _state.update { it.copy(isChatLoading = true, chatLoadError = null) }
            viewModelScope.launch {
                delay(MessengerChatLoad.InteractiveHttpTimeoutMs)
                if (gen != chatSelectGeneration.get()) return@launch
                val cur = _state.value
                if (cur.selectedContact?.userId.equals(c.userId, true) != true) return@launch
                if (!cur.isChatLoading) return@launch
                _state.update { s ->
                    s.copy(
                        isChatLoading = false,
                        chatLoadError = if (s.messages.isEmpty()) MessengerChatLoad.LoadFailedSoft else null
                    )
                }
            }
        }
        loadMessages(c)
        startChatPoll()
    }

    private fun tryPaintMessagesFromDisk(
        ownerUserId: String,
        conversationId: String,
        isGroup: Boolean
    ) {
        val cached = messengerDiskCache.tryLoadMessages(ownerUserId, conversationId, isGroup)
        if (!PreferOnlineUiCache.shouldPaintCacheBeforeOnline(cached.isNotEmpty())) return
        val painted = cached.map {
            MessageItem(
                id = it.entityId,
                text = if (it.isDeleted) "" else it.text,
                mine = it.isFromMe,
                timestampMillis = it.timestampUtcMillis,
                deliveryStatus = DeliveryStatus.Sent,
                attachmentIds = if (it.isDeleted) emptyList() else it.attachmentIds,
                partnerUserId = if (isGroup) null else conversationId,
                conversationGroupId = if (isGroup) conversationId else null,
                isDeleted = it.isDeleted,
                isEdited = it.isEdited && !it.isDeleted
            )
        }.sortedWith(compareBy({ it.timestampMillis }, { it.id }))
        _state.update { cur ->
            if (cur.selectedContact?.userId.equals(conversationId, true) != true) cur
            else if (cur.messages.isNotEmpty()) cur
            else cur.copy(messages = painted)
        }
        Log.i(
            "ProtoLinkChat",
            "disk paint messages conversation=$conversationId group=$isGroup count=${painted.size}"
        )
    }

    private fun persistMessagesDiskAsap(
        ownerUserId: String,
        conversationId: String,
        serverMsgs: List<MessageItem>,
        isGroup: Boolean
    ) {
        if (!PreferOnlineUiCache.shouldWriteCacheAsap(onlineFetchSucceeded = true)) return
        if (serverMsgs.isEmpty()) return
        messengerDiskCache.saveMessagesAsap(
            ownerUserId,
            conversationId,
            serverMsgs.map {
                MessengerDiskCache.CachedMessage(
                    entityId = it.id,
                    text = it.text,
                    senderName = if (it.mine) ownerUserId else conversationId,
                    timestampUtcMillis = it.timestampMillis,
                    isFromMe = it.mine,
                    attachmentIds = it.attachmentIds,
                    isDeleted = it.isDeleted,
                    isEdited = it.isEdited && !it.isDeleted
                )
            },
            isGroup = isGroup
        )
    }

    /** Shared GetEntities → MessageItem mapper (M15 deleted/edited + attachment-only + MRA1). */
    private fun mapEntityToMessageItem(
        e: EntityDto,
        me: String,
        conversationId: String,
        isGroup: Boolean
    ): MessageItem? {
        val vals = e.values ?: return null
        val texts = vals.mapNotNull { JsonValues.asText(it.value)?.trim()?.takeIf { t -> t.isNotEmpty() } }
        val sender = texts.firstOrNull { it.startsWith("sender:", true) }?.substringAfter(":")
            ?: e.userWhoCreatedId?.takeIf { it.isNotBlank() }
            ?: return null
        val valueDateRaw = texts.firstOrNull { ChatTime.looksLikeIsoDate(it) }
        val forBodyParse = texts.filter { !ChatTime.looksLikeIsoDate(it) }
        val parsed = MessageStringValues.parse(forBodyParse)
        val isDeleted = MessageStringValues.isDeleted(texts)
        val isEdited = MessageStringValues.isEdited(texts) && !isDeleted
        // Attachment-only: keep when ids present. Soft-deleted: keep tombstone even if body cleared.
        if (!isDeleted && parsed.bodyText.isBlank() && parsed.attachmentIds.isEmpty()) return null
        val millis = ChatTime.resolveMessageMillis(e.creationTime, e.updateTime, valueDateRaw)
        val isMine = sender.equals(me, ignoreCase = true)
            || e.userWhoCreatedId?.equals(me, ignoreCase = true) == true
        // MS2: Prefer Api status:read drives ✓✓ for mine and peer (no fake ticks).
        val isRead = texts.any { it.equals("status:read", true) }
        val readerIds = if (isGroup) MessengerReadReceiptPersist.listReaderUserIds(vals) else emptyList()
        return MessageItem(
            id = e.id,
            text = if (isDeleted) "" else parsed.bodyText,
            mine = isMine,
            timestampMillis = millis,
            deliveryStatus = if (isRead) DeliveryStatus.Read else DeliveryStatus.Sent,

            // Hide attachment chrome on tombstone (entity rows kept server-side / M5).
            attachmentIds = if (isDeleted) emptyList() else parsed.attachmentIds,
            partnerUserId = if (isGroup) null else conversationId,
            conversationGroupId = if (isGroup) conversationId else null,
            isDeleted = isDeleted,
            isEdited = isEdited,
            senderUserId = sender,
            readerUserIds = readerIds
        )
    }

    private suspend fun enrichGroupAuthorship(item: MessageItem, isGroup: Boolean): MessageItem {
        if (!isGroup || item.mine) return item
        val sid = item.senderUserId?.takeIf { it.isNotBlank() } ?: return item
        val name = resolveUserDisplayName(sid)
        return if (name.isNullOrBlank()) item else item.copy(senderDisplayName = name)
    }

    private suspend fun resolveUserDisplayName(userId: String): String? {
        val key = userId.trim().lowercase()
        if (key.isEmpty()) return null
        userDisplayCache[key]?.let { return it }
        val u = runCatching { api.getUserById(userId) }.getOrNull()
        val name = ShareAddPeople.pickResolvedDisplayName(u?.name, u?.login)
            ?: u?.login?.trim()?.takeIf { it.isNotEmpty() && !ShareAddPeople.isGuidText(it) }
        if (!name.isNullOrBlank()) {
            userDisplayCache[key] = name
            return name
        }
        return null
    }

    fun canShowMessageReaders(message: MessageItem?): Boolean =
        message != null
            && !message.isDeleted
            && !message.conversationGroupId.isNullOrBlank()
            && ShareAccountStrings.canCopyMessageEntityId(message.id)
            && (message.mine || message.readerUserIds.isNotEmpty())

    fun openMessageReaders(messageId: String) {
        val message = _state.value.messages.firstOrNull { it.id.equals(messageId, true) } ?: return
        if (!canShowMessageReaders(message)) return
        viewModelScope.launch {
            val names = message.readerUserIds.mapNotNull { id ->
                resolveUserDisplayName(id)
            }
            _state.update {
                it.copy(
                    messageReadersDetail = MessageReadersDetail(
                        messageId = message.id,
                        readerNames = names
                    )
                )
            }
        }
    }

    fun dismissMessageReaders() {
        if (_state.value.messageReadersDetail == null) return
        _state.update { it.copy(messageReadersDetail = null) }
    }

    fun canEditMessage(message: MessageItem?): Boolean =
        message != null
            && MessengerEditDeletePreferApi.canSenderMutate(
                isFromMe = message.mine,
                isDateSeparator = false,
                isDeleted = message.isDeleted,
                entityId = message.id
            )
            && message.deliveryStatus != DeliveryStatus.Uploading
            && message.deliveryStatus != DeliveryStatus.Sending
            && message.deliveryStatus != DeliveryStatus.Failed

    fun canDeleteMessage(message: MessageItem?): Boolean = canEditMessage(message)

    fun beginEditMessage(messageId: String) {
        val message = _state.value.messages.firstOrNull { it.id.equals(messageId, true) } ?: return
        if (!canEditMessage(message)) return
        _state.update {
            it.copy(
                editingMessageId = message.id,
                composerDraftRestore = message.text,
                pendingAttachments = emptyList(),
                attachStatusMessage = null
            )
        }
    }

    fun cancelEditMessage() {
        if (_state.value.editingMessageId == null) return
        _state.update {
            it.copy(
                editingMessageId = null,
                composerClearNonce = it.composerClearNonce + 1,
                composerDraftRestore = null
            )
        }
    }

    fun saveEditedMessage(text: String) = viewModelScope.launch {
        val editingId = _state.value.editingMessageId ?: return@launch
        val target = _state.value.messages.firstOrNull { it.id.equals(editingId, true) } ?: return@launch
        if (!canEditMessage(target)) return@launch

        if (MessengerEditDeletePreferApi.isSoftHideDeleteAllowed()
            || MessengerEditDeletePreferApi.isRawUpdateEntityEditDeleteAllowed()
            || MessengerEditDeletePreferApi.isClientParentIdsEditDeleteAllowed()
        ) {
            setStatusUnlessForce("Edit blocked: SoftHide/UpdateEntity lasting path forbidden")
            return@launch
        }

        if (!MessengerEditDeletePreferApi.canSaveEditedBody(text, target.attachmentIds.size)) {
            val lang = java.util.Locale.getDefault().toLanguageTag()
            setStatusUnlessForce(
                if (ShareSheetCloudStrings.isRussian(lang))
                    "Текст не может быть пустым"
                else
                    "Message text cannot be empty"
            )
            return@launch
        }

        try {
            val resp = api.editMessengerMessage(
                messageId = target.id,
                body = EditMessengerMessageRequest(bodyText = text)
            )
            if (!resp.isSuccessful) {
                val raw = resp.errorBody()?.string()?.take(400).orEmpty()
                setStatusUnlessForce("Edit failed: HTTP ${resp.code()} $raw".trim())
                return@launch
            }
            val bodyText = text.trimEnd()
            _state.update { s ->
                s.copy(
                    messages = s.messages.map { m ->
                        if (m.id.equals(target.id, true))
                            m.copy(text = bodyText, isEdited = true, isDeleted = false)
                        else m
                    },
                    editingMessageId = null,
                    composerClearNonce = s.composerClearNonce + 1
                )
            }
            val open = _state.value.selectedContact
            val me = auth.current()?.userId
            if (open != null && me != null) {
                persistMessagesDiskAsap(me, open.userId, _state.value.messages, open.isGroup)
            }
        } catch (ex: Exception) {
            if (ex is kotlinx.coroutines.CancellationException) throw ex
            setStatusUnlessForce("Edit failed: ${ex.message}")
        }
    }

    fun deleteMessage(messageId: String) = viewModelScope.launch {
        val target = _state.value.messages.firstOrNull { it.id.equals(messageId, true) } ?: return@launch
        if (!canDeleteMessage(target)) return@launch

        if (MessengerEditDeletePreferApi.isSoftHideDeleteAllowed()
            || MessengerEditDeletePreferApi.isRawUpdateEntityEditDeleteAllowed()
            || MessengerEditDeletePreferApi.isClientParentIdsEditDeleteAllowed()
        ) {
            setStatusUnlessForce("Delete blocked: SoftHide/UpdateEntity lasting path forbidden")
            return@launch
        }

        try {
            val resp = api.deleteMessengerMessage(messageId = target.id)
            if (!resp.isSuccessful) {
                val raw = resp.errorBody()?.string()?.take(400).orEmpty()
                setStatusUnlessForce("Delete failed: HTTP ${resp.code()} $raw".trim())
                return@launch
            }
            _state.update { s ->
                val nextEditing =
                    if (s.editingMessageId?.equals(target.id, true) == true) null else s.editingMessageId
                s.copy(
                    messages = s.messages.map { m ->
                        if (m.id.equals(target.id, true))
                            m.copy(
                                isDeleted = true,
                                isEdited = false,
                                text = "",
                                attachmentIds = emptyList(),
                                pendingLocalAttachments = null
                            )
                        else m
                    },
                    editingMessageId = nextEditing,
                    composerClearNonce = if (nextEditing == null && s.editingMessageId != null)
                        s.composerClearNonce + 1
                    else s.composerClearNonce
                )
            }
            val open = _state.value.selectedContact
            val me = auth.current()?.userId
            if (open != null && me != null) {
                persistMessagesDiskAsap(me, open.userId, _state.value.messages, open.isGroup)
            }
        } catch (ex: Exception) {
            if (ex is kotlinx.coroutines.CancellationException) throw ex
            setStatusUnlessForce("Delete failed: ${ex.message}")
        }
    }

    fun clearSelectedContact() {
        chatPollJob?.cancel()
        chatPollJob = null
        loadMessagesQueuedContactId = null
        loadMessagesJob?.cancel()
        loadOlderHistoryJob?.cancel()
        chatSelectGeneration.incrementAndGet()
        _state.update {
            it.copy(
                selectedContact = null,
                messages = emptyList(),
                isChatLoading = false,
                chatLoadError = null,
                hasMoreOlderHistory = false,
                isLoadingOlderHistory = false,
                editingMessageId = null
            )
        }
    }

    /**
     * NDC1 create group — Prefer Api CreateGroup only (≥2 other contacts + title).
     * No FE invent ParentIds / SoftHide recreate.
     */
    fun createMessengerGroup(otherMemberIds: Collection<String>, title: String) =
        viewModelScope.launch {
            val me = auth.current()?.userId ?: return@launch
            if (!MessengerGroupCreatePreferApi.canSubmit(otherMemberIds, title)) {
                _state.update {
                    it.copy(status = "Pick ≥2 contacts and a title to create a group")
                }
                return@launch
            }
            val members = runCatching {
                MessengerGroupCreatePreferApi.memberUserIdsForRequest(me, otherMemberIds)
            }.getOrElse { err ->
                _state.update { it.copy(status = err.message ?: "Create group failed") }
                return@launch
            }
            try {
                val resp = api.createMessengerGroup(
                    CreateMessengerGroupRequest(
                        title = title.trim(),
                        memberUserIds = members
                    )
                )
                if (!resp.isSuccessful) {
                    val detail = resp.errorBody()?.string()?.take(400).orEmpty()
                    _state.update {
                        it.copy(status = "Create group failed: HTTP ${resp.code()} $detail".trim())
                    }
                    return@launch
                }
                val body = resp.body()
                val groupId = body?.groupId?.takeIf { it.length >= 32 }
                    ?: body?.conversationGroupId?.takeIf { it.length >= 32 }
                if (groupId.isNullOrBlank()) {
                    _state.update { it.copy(status = "Create group failed: missing groupId") }
                    return@launch
                }
                val display = body?.title?.takeIf { it.isNotBlank() } ?: title.trim()
                val row = ContactItem(userId = groupId, displayName = display, isGroup = true)
                _state.update { cur ->
                    val withoutDup = cur.contacts.filterNot {
                        it.isGroup && it.userId.equals(groupId, true)
                    }
                    cur.copy(
                        contacts = withoutDup + row,
                        status = if (body?.reused == true) {
                            "Opened existing group"
                        } else {
                            "Group created"
                        }
                    )
                }
                persistContactsDiskAsap(me)
                selectContact(row)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ProtoLinkContacts", "createMessengerGroup failed", e)
                _state.update {
                    it.copy(status = "Create group failed: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }

    /**
     * NDC1 / LEAVE1 Prefer Api self-leave. Never SoftHide / DeleteEntity / invent ParentIds.
     */
    fun leaveMessengerGroup(conversationGroupId: String) = viewModelScope.launch {
        val me = auth.current()?.userId ?: return@launch
        val groupId = conversationGroupId.trim()
        if (groupId.length < 32) return@launch
        // AT-NDC-5: Prefer Api leave only — SoftHide/DeleteEntity leave forbidden.
        check(!MessengerGroupLeavePreferApi.isSoftHideLeaveAllowed())
        check(!MessengerGroupLeavePreferApi.isDeleteEntityLeaveAllowed())
        check(!MessengerGroupLeavePreferApi.isClientParentIdsLeaveAllowed())
        val path = MessengerGroupLeavePreferApi.buildLeavePath(groupId)
        try {
            val resp = api.leaveMessengerGroup(groupId)
            if (!resp.isSuccessful) {
                val detail = resp.errorBody()?.string()?.take(400).orEmpty()
                _state.update {
                    it.copy(
                        status = "Leave group failed: HTTP ${resp.code()} $detail (Prefer Api $path)".trim()
                    )
                }
                return@launch
            }
            if (!MessengerGroupLeavePreferApi.shouldDropChatsRowAfterLeaveHttp(true)) return@launch
            messengerDiskCache.deleteGroupMessagesAsap(me, groupId)
            _state.update { cur ->
                val next = cur.contacts.filterNot {
                    it.isGroup && it.userId.equals(groupId, true)
                }
                val selected = cur.selectedContact
                val clearSelected = selected != null &&
                    selected.isGroup &&
                    selected.userId.equals(groupId, true)
                cur.copy(
                    contacts = next,
                    selectedContact = if (clearSelected) null else selected,
                    messages = if (clearSelected) emptyList() else cur.messages,
                    isChatLoading = if (clearSelected) false else cur.isChatLoading,
                    status = "Left group"
                )
            }
            persistContactsDiskAsap(me)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ProtoLinkContacts", "leaveMessengerGroup failed", e)
            _state.update {
                it.copy(status = "Leave group failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** NDC1 1:1 hide-for-me — local omit only; no message DeleteEntity / Cloud revoke. */
    fun hidePeerChat(partnerUserId: String) {
        val me = auth.current()?.userId ?: return
        val peer = partnerUserId.trim()
        if (!MessengerPeerHideForMe.canHidePeer(isGroup = false, selfUserId = me, partnerUserId = peer)) {
            return
        }
        val nextHidden = MessengerPeerHideForMe.withHiddenPartner(
            messengerDiskCache.tryLoadHiddenPeerIds(me),
            peer
        )
        messengerDiskCache.saveHiddenPeerIdsAsap(me, nextHidden)
        _state.update { cur ->
            val next = MessengerPeerHideForMe.omitHiddenPeers(
                contacts = cur.contacts,
                hiddenPartnerIds = nextHidden,
                isGroup = { it.isGroup },
                idOf = { it.userId }
            )
            val clearSelected = cur.selectedContact?.isGroup != true &&
                cur.selectedContact?.userId.equals(peer, true) == true
            cur.copy(
                contacts = next,
                selectedContact = if (clearSelected) null else cur.selectedContact,
                messages = if (clearSelected) emptyList() else cur.messages,
                isChatLoading = if (clearSelected) false else cur.isChatLoading,
                status = "Chat hidden"
            )
        }
        persistContactsDiskAsap(me)
    }

    private fun startChatPoll() {
        chatPollJob?.cancel()
        chatPollJob = viewModelScope.launch {
            while (isActive) {
                delay(2_000)
                val open = _state.value.selectedContact ?: break
                loadMessages(open)
            }
        }
    }

    fun loadMessages(c: ContactItem) {
        val contactId = c.userId
        val active = loadMessagesJob
        if (active?.isActive == true) {
            // Do not cancel in-flight GetEntities (Socket closed); queue one follow-up pass.
            loadMessagesQueuedContactId = contactId
            return
        }
        loadMessagesJob = viewModelScope.launch {
            var targetContactId = contactId
            while (isActive) {
                loadMessagesQueuedContactId = null
                val me = auth.current()?.userId ?: return@launch
                val open = _state.value.selectedContact
                if (open == null || !open.userId.equals(targetContactId, ignoreCase = true)) {
                    Log.w("ProtoLinkChat", "loadMessages skip stale contact=$targetContactId selected=${open?.userId}")
                    return@launch
                }
                val isGroup = open.isGroup
                val convIds = if (isGroup) {
                    emptyList()
                } else {
                    MessengerConversationScope.conversationUserIds(me, targetContactId)
                }
                val selfChat = !isGroup && MessengerConversationScope.isSelfChat(me, targetContactId)
                Log.i(
                    "ProtoLinkChat",
                    "loadMessages start contact=$targetContactId group=$isGroup selfChat=$selfChat convIds=${convIds.size}"
                )
                try {
                    // Sick/cold: paint last-good disk page before online prefer (always refresh after).
                    if (_state.value.messages.isEmpty()) {
                        tryPaintMessagesFromDisk(me, targetContactId, isGroup)
                        if (_state.value.messages.isNotEmpty()) {
                            _state.update { it.copy(isChatLoading = false, chatLoadError = null) }
                        }
                    }

                    val all = api.getEntities(
                        GetEntitiesRequest(
                            parentIds = listOf(SystemEntities.MESSAGE),
                            includeValues = true,
                            skip = 0,
                            take = MessengerConversationScope.MESSAGE_PAGE_SIZE,
                            conversationUserIds = if (isGroup) null else convIds,
                            conversationGroupId = if (isGroup) targetContactId else null
                        )
                    )
                    val selectedId = _state.value.selectedContact?.userId
                    if (selectedId == null || !selectedId.equals(targetContactId, ignoreCase = true)) {
                        Log.w("ProtoLinkChat", "loadMessages skip stale contact=$targetContactId selected=$selectedId")
                        return@launch
                    }

                    // Server already scoped to this conversation (newest-first); UI sorts oldest→newest.
                    val msgs = buildList {
                        for (e in all) {
                            val item = mapEntityToMessageItem(e, me, targetContactId, isGroup) ?: continue
                            add(enrichGroupAuthorship(item, isGroup))
                        }
                    }.sortedWith(compareBy({ it.timestampMillis }, { it.id }))

                    // Drop pending sends that now exist on the server (same non-blank body from me).
                    // Never drop Failed / blank-body (attachment-only) — empty bodies collide and wipe Retry.
                    val serverMineBodies = msgs.filter { it.mine }.map { it.text.trim() }.toHashSet()
                    val contactKey = targetContactId.lowercase()
                    pendingChatSends.keys.toList().forEach { localId ->
                        val pendingContact = pendingChatSendContact[localId] ?: return@forEach
                        if (!pendingContact.equals(contactKey, ignoreCase = true)) return@forEach
                        val pendingMsg = pendingChatSends[localId] ?: return@forEach
                        val body = pendingMsg.text.trim()
                        if (!MessengerSendStateMachine.shouldDropPendingAfterServerBodyMatch(
                                body,
                                pendingMsg.deliveryStatus
                            )
                        ) {
                            return@forEach
                        }
                        if (body in serverMineBodies) {
                            pendingChatSends.remove(localId)
                            pendingChatSendContact.remove(localId)
                        }
                    }

                    val pendingForChat = pendingChatSends.mapNotNull { (localId, msg) ->
                        val pc = pendingChatSendContact[localId] ?: return@mapNotNull null
                        if (pc.equals(contactKey, ignoreCase = true)) msg else null
                    }
                    val prev = _state.value.messages
                    val keepPainted = MessengerChatLoad.shouldKeepPaintedOnEmptyOnline(prev.size, msgs.size)
                    val merged = MessengerConversationMerge.mergeServerAndPending(prev, msgs, pendingForChat)
                    if (keepPainted) {
                        Log.w(
                            "ProtoLinkChat",
                            "loadMessages empty online keep paint raw=${all.size} matched=${msgs.size} painted=${prev.size} merged=${merged.size}"
                        )
                    } else {
                        Log.i(
                            "ProtoLinkChat",
                            "loadMessages done raw=${all.size} matched=${msgs.size} pending=${pendingForChat.size} merged=${merged.size}"
                        )
                    }
                    // Empty GE over last-good paint: keep rows (never silent EmptyHint wipe).
                    // Soft LoadFailedSoft only if somehow still empty after keep.
                    val nextError =
                        if (keepPainted && merged.isEmpty()) MessengerChatLoad.LoadFailedSoft
                        else null
                    val fetchedKey = targetContactId.lowercase()
                    if (!keepPainted) {
                        val priorFetched = fetchedNewestFirstCount[fetchedKey] ?: 0
                        fetchedNewestFirstCount[fetchedKey] =
                            MessengerMessageHistoryPage.afterRecentFetch(priorFetched, all.size)
                        if (!hasMoreOlderByContact.containsKey(fetchedKey)) {
                            hasMoreOlderByContact[fetchedKey] =
                                MessengerMessageHistoryPage.hasMoreOlder(all.size)
                        }
                    }
                    val moreOlder = hasMoreOlderByContact[fetchedKey] == true
                    if (prev.size == merged.size &&
                        prev.zip(merged).all { (a, b) ->
                            a.id == b.id && a.text == b.text && a.mine == b.mine &&
                                a.deliveryStatus == b.deliveryStatus && a.attachmentIds == b.attachmentIds &&
                                a.statusLine == b.statusLine && a.uploadProgress == b.uploadProgress &&
                                a.pendingLocalAttachments == b.pendingLocalAttachments
                        }
                    ) {
                        _state.update {
                            it.copy(
                                isChatLoading = false,
                                chatLoadError = nextError,
                                hasMoreOlderHistory = moreOlder
                            )
                        }
                        if (!keepPainted) markOpenChatRead(targetContactId, merged)
                    } else {
                        _state.update { cur ->
                            val proposed = "Messages: ${merged.size}"
                            val status = ForceStatusGuard.statusOrNull(
                                forceRunning = cur.forceRunning,
                                forcePreferred = SyncFlight.forcePreferred.get(),
                                proposed = proposed,
                                syncing = cur.syncing
                            ) ?: cur.status
                            cur.copy(
                                messages = merged,
                                status = status,
                                isChatLoading = false,
                                chatLoadError = nextError,
                                hasMoreOlderHistory = moreOlder
                            )
                        }
                        if (!keepPainted) markOpenChatRead(targetContactId, merged)
                    }
                    if (!keepPainted) {
                        persistMessagesDiskAsap(me, targetContactId, merged, isGroup)
                    }
                } catch (ex: Exception) {
                    if (ex is kotlinx.coroutines.CancellationException) throw ex
                    // Always drop Loading on fault so cold open cannot stick blank forever
                    // (MessengerChatLoad.shouldClearLoadingOnFault).
                    if (ApiConnectivity.isExpectedConnectivityFailure(ex) &&
                        PreferOnlineUiCache.shouldKeepCacheOnSoftFail(true, _state.value.messages.isNotEmpty())
                    ) {
                        Log.w("ProtoLinkChat", "loadMessages soft-fail keep cache", ex)
                        _state.update { cur ->
                            val proposed = ShareSheetStrings.offlineBanner(uiLang())
                            val status = ForceStatusGuard.statusOrNull(
                                forceRunning = cur.forceRunning,
                                forcePreferred = SyncFlight.forcePreferred.get(),
                                proposed = proposed,
                                syncing = cur.syncing
                            ) ?: cur.status
                            cur.copy(status = status, isChatLoading = false)
                        }
                    } else if (_state.value.messages.isEmpty()) {
                        _state.update {
                            it.copy(
                                isChatLoading = false,
                                chatLoadError = MessengerChatLoad.LoadFailedSoft
                            )
                        }
                        if (!ApiConnectivity.isExpectedConnectivityFailure(ex)) {
                            showError("Load messages failed", httpDetail(ex), ex)
                        }
                    } else if (ApiConnectivity.isExpectedConnectivityFailure(ex)) {
                        _state.update { cur ->
                            val proposed = ShareSheetStrings.offlineBanner(uiLang())
                            val status = ForceStatusGuard.statusOrNull(
                                forceRunning = cur.forceRunning,
                                forcePreferred = SyncFlight.forcePreferred.get(),
                                proposed = proposed,
                                syncing = cur.syncing
                            ) ?: cur.status
                            cur.copy(status = status, isChatLoading = false)
                        }
                    } else {
                        _state.update { it.copy(isChatLoading = false) }
                        showError("Load messages failed", httpDetail(ex), ex)
                    }
                }

                val queued = loadMessagesQueuedContactId ?: break
                val stillOpen = _state.value.selectedContact ?: break
                if (!stillOpen.userId.equals(queued, ignoreCase = true)) break
                targetContactId = queued
            }
        }
    }

    /**
     * Fetch the next older newest-first page (Skip = already fetched). No-op when exhausted/busy.
     */
    fun loadOlderHistory() {
        val open = _state.value.selectedContact ?: return
        val contactId = open.userId
        val key = contactId.lowercase()
        if (_state.value.isLoadingOlderHistory) return
        if (hasMoreOlderByContact[key] != true) return
        val fetched = fetchedNewestFirstCount[key] ?: return
        if (loadOlderHistoryJob?.isActive == true) return

        loadOlderHistoryJob = viewModelScope.launch {
            val me = auth.current()?.userId ?: return@launch
            val isGroup = open.isGroup
            _state.update { it.copy(isLoadingOlderHistory = true) }
            try {
                val skip = MessengerMessageHistoryPage.nextOlderSkip(fetched)
                val convIds = if (isGroup) {
                    emptyList()
                } else {
                    MessengerConversationScope.conversationUserIds(me, contactId)
                }
                val all = api.getEntities(
                    GetEntitiesRequest(
                        parentIds = listOf(SystemEntities.MESSAGE),
                        includeValues = true,
                        skip = skip,
                        take = MessengerConversationScope.MESSAGE_PAGE_SIZE,
                        conversationUserIds = if (isGroup) null else convIds,
                        conversationGroupId = if (isGroup) contactId else null
                    )
                )
                val selectedId = _state.value.selectedContact?.userId
                if (selectedId == null || !selectedId.equals(contactId, ignoreCase = true)) return@launch

                val page = buildList {
                    for (e in all) {
                        val item = mapEntityToMessageItem(e, me, contactId, isGroup) ?: continue
                        add(enrichGroupAuthorship(item, isGroup))
                    }
                }

                val prev = _state.value.messages
                val merged = MessengerConversationMerge.mergeOlderWindow(prev, page)
                fetchedNewestFirstCount[key] =
                    MessengerMessageHistoryPage.afterOlderFetch(fetched, all.size)
                val more = MessengerMessageHistoryPage.hasMoreOlder(all.size)
                hasMoreOlderByContact[key] = more
                _state.update {
                    it.copy(
                        messages = merged,
                        hasMoreOlderHistory = more,
                        isLoadingOlderHistory = false
                    )
                }
                if (page.isNotEmpty()) persistMessagesDiskAsap(me, contactId, merged, isGroup)
            } catch (ex: Exception) {
                if (ex is kotlinx.coroutines.CancellationException) throw ex
                Log.w("ProtoLinkChat", "loadOlderHistory failed", ex)
                _state.update { it.copy(isLoadingOlderHistory = false) }
            }
        }
    }

    fun consumeDraftRestore() {
        _state.update { it.copy(composerDraftRestore = null) }
    }

    fun clearAttachStatus() {
        _state.update { it.copy(attachStatusMessage = null) }
    }

    fun setCameraPermissionDenied() {
        _state.update { it.copy(attachStatusMessage = MessengerMediaLimits.CameraPermissionDeniedEn) }
    }

    /** Returns false when refused (oversize / soft cap). Image downscale runs off main when enabled. */
    fun tryAddPendingAttachment(
        localUri: String,
        fileName: String,
        mimeType: String,
        byteLength: Long,
        localFilePath: String? = null
    ): Boolean {
        _state.update { it.copy(attachStatusMessage = null) }
        if (localUri.isBlank()) return false
        if (_state.value.pendingAttachments.size >= 50) {
            _state.update { it.copy(attachStatusMessage = MessengerMediaLimits.CapRefuseEn) }
            return false
        }
        val name = fileName.ifBlank { "file" }
        val mime = mimeType.ifBlank { "application/octet-stream" }
        val reduceOn = _state.value.settings.reducePhotoSizeBeforeSend
        val wantDownscale = MessengerImageDownscale.shouldApply(reduceOn, mime, isCloudPick = false)
        if (!wantDownscale) {
            if (MessengerMediaLimits.isOversize(byteLength)) {
                _state.update { it.copy(attachStatusMessage = MessengerMediaLimits.OversizeMessageEn) }
                return false
            }
            commitPendingAttachment(localUri, name, mime, byteLength, localFilePath)
            return true
        }
        viewModelScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                MessengerImageDownscale.encodeToCacheJpeg(
                    context = appContext,
                    uri = Uri.parse(localUri),
                    localFilePath = localFilePath,
                    originalFileName = name
                )
            }
            if (prepared != null) {
                val contentUri = FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    prepared.file
                ).toString()
                if (MessengerMediaLimits.isOversize(prepared.byteLength)) {
                    _state.update { it.copy(attachStatusMessage = MessengerMediaLimits.OversizeMessageEn) }
                    return@launch
                }
                commitPendingAttachment(
                    localUri = contentUri,
                    fileName = prepared.fileName,
                    mimeType = prepared.mimeType,
                    byteLength = prepared.byteLength,
                    localFilePath = prepared.file.absolutePath
                )
            } else {
                Log.w("ProtoLinkChat", "image downscale fell back to original: $name ($mime, $byteLength B)")
                if (MessengerMediaLimits.isOversize(byteLength)) {
                    _state.update { it.copy(attachStatusMessage = MessengerMediaLimits.OversizeMessageEn) }
                    return@launch
                }
                commitPendingAttachment(localUri, name, mime, byteLength, localFilePath)
            }
        }
        return true
    }

    private fun commitPendingAttachment(
        localUri: String,
        fileName: String,
        mimeType: String,
        byteLength: Long,
        localFilePath: String?
    ) {
        if (_state.value.pendingAttachments.size >= 50) {
            _state.update { it.copy(attachStatusMessage = MessengerMediaLimits.CapRefuseEn) }
            return
        }
        val draft = PendingAttachmentDraft(
            localUri = localUri,
            fileName = fileName,
            mimeType = mimeType,
            byteLength = byteLength,
            localFilePath = localFilePath
        )
        _state.update { it.copy(pendingAttachments = it.pendingAttachments + draft) }
    }

    /** M3 — queue an existing CloudFile by id (no local path, no copy / addFile). */
    fun tryAddCloudPick(entityId: String, fileName: String, mimeType: String?): Boolean {
        _state.update { it.copy(attachStatusMessage = null) }
        val id = entityId.trim().lowercase()
        if (id.isBlank()) return false
        val maxPendingQueue = MessengerMediaLimits.MaxAttachmentsPerMessage * 3
        if (_state.value.pendingAttachments.size >= maxPendingQueue) {
            _state.update { it.copy(attachStatusMessage = MessengerMediaLimits.CapRefuseEn) }
            return false
        }
        if (_state.value.pendingAttachments.any {
                it.isCloudPick && it.cloudFileEntityId.equals(id, ignoreCase = true)
            }
        ) {
            return false
        }
        val name = fileName.ifBlank { "file" }
        val mime = mimeType?.takeIf { it.isNotBlank() } ?: guessMime(name, "application/octet-stream")
        val draft = PendingAttachmentDraft(
            localUri = "",
            fileName = name,
            mimeType = mime,
            byteLength = 0L,
            cloudFileEntityId = id,
            uploadCompleted = true,
            isCloudPick = true
        )
        _state.update { it.copy(pendingAttachments = it.pendingAttachments + draft) }
        return true
    }

    fun removePendingAttachment(index: Int) {
        _state.update { s ->
            if (index !in s.pendingAttachments.indices) return@update s
            s.copy(pendingAttachments = s.pendingAttachments.toMutableList().also { it.removeAt(index) })
        }
    }

    fun sendMessage(text: String) = viewModelScope.launch {
        val me = auth.current()?.userId?.trim()?.lowercase()
        if (me.isNullOrBlank()) {
            Log.e("ProtoLinkChat", "sendMessage aborted: no userId")
            showError("Send failed", "Not logged in")
            _state.update { it.copy(composerDraftRestore = text) }
            return@launch
        }
        val contact = _state.value.selectedContact
        val peer = contact?.userId?.trim()?.lowercase()
        if (peer.isNullOrBlank()) {
            Log.e("ProtoLinkChat", "sendMessage aborted: no selected contact")
            showError("Send failed", "No contact selected")
            _state.update { it.copy(composerDraftRestore = text) }
            return@launch
        }
        val isGroup = contact.isGroup
        val body = text.trim()
        val drafts = _state.value.pendingAttachments.toList()
        if (body.isEmpty() && drafts.isEmpty()) return@launch
        // Group media grants Remaining (MGC1 text v1) — refuse attachments on groups.
        if (isGroup && drafts.isNotEmpty()) {
            showError("Send failed", "Group media is not available yet")
            _state.update { it.copy(composerDraftRestore = text) }
            return@launch
        }

        _state.update {
            it.copy(
                pendingAttachments = emptyList(),
                attachStatusMessage = null,
                composerClearNonce = it.composerClearNonce + 1
            )
        }

        val batches = if (drafts.isEmpty()) {
            listOf(emptyList())
        } else {
            MessengerAttachmentRender.splitBatches(drafts, MessengerMediaLimits.MaxAttachmentsPerMessage)
        }

        for ((i, batch) in batches.withIndex()) {
            val batchText = if (i == 0) body else ""
            sendOneOptimistic(me, peer, contact.displayName, batchText, batch, isGroup)
        }
    }

    fun retryFailedSend(messageId: String) = viewModelScope.launch {
        val optimistic = _state.value.messages.firstOrNull { it.id == messageId } ?: return@launch
        if (!optimistic.showFailedActions) return@launch
        val me = auth.current()?.userId?.trim()?.lowercase() ?: return@launch
        val isGroup = !optimistic.conversationGroupId.isNullOrBlank() ||
            (_state.value.selectedContact?.isGroup == true && optimistic.partnerUserId.isNullOrBlank())
        val peer = (
            if (isGroup) {
                optimistic.conversationGroupId ?: _state.value.selectedContact?.userId
            } else {
                optimistic.partnerUserId ?: _state.value.selectedContact?.userId
            }
            )?.trim()?.lowercase() ?: return@launch
        if (isGroup && !optimistic.pendingLocalAttachments.isNullOrEmpty()) {
            markFailed(optimistic.id, "Group media is not available yet")
            return@launch
        }
        if (!isNetworkAvailable()) {
            markFailed(optimistic.id, MessengerMediaLimits.OfflineSendFailedEn)
            return@launch
        }
        val partnerName = _state.value.contacts.firstOrNull { it.userId.equals(peer, true) }?.displayName
            ?: _state.value.selectedContact?.displayName
            ?: "Chat"
        val drafts = MessengerAtomicSend.prepareDraftsForAtomicRetry(
            optimistic.pendingLocalAttachments.orEmpty()
        )
        updatePendingMessage(optimistic.id) {
            it.copy(
                statusLine = null,
                deliveryStatus = MessengerSendStateMachine.onRetry(),
                pendingLocalAttachments = drafts
            )
        }
        val gate = uploadGates.getOrPut(peer) { Mutex() }
        gate.withLock {
            executeSendPipeline(
                optimisticId = optimistic.id,
                me = me,
                peer = peer,
                partnerName = partnerName,
                text = optimistic.text,
                drafts = drafts.toMutableList(),
                allowFolderReresolve = true,
                isGroup = isGroup
            )
        }
    }

    fun cancelFailedSend(messageId: String) = viewModelScope.launch {
        val optimistic = _state.value.messages.firstOrNull { it.id == messageId } ?: return@launch
        if (!optimistic.showFailedActions) return@launch
        for (draft in optimistic.pendingLocalAttachments.orEmpty()) {
            if (draft.isCloudPick) continue // M3 — never delete the original Cloud entity
            val id = draft.cloudFileEntityId ?: continue
            runCatching {
                api.deleteEntity(ru.protolink.communicator.data.api.DeleteEntityRequest(id))
            }
        }
        pendingChatSends.remove(messageId)
        pendingChatSendContact.remove(messageId)
        _state.update { s -> s.copy(messages = s.messages.filterNot { it.id == messageId }) }
    }

    private suspend fun sendOneOptimistic(
        me: String,
        peer: String,
        partnerName: String,
        text: String,
        drafts: List<PendingAttachmentDraft>,
        isGroup: Boolean
    ) {
        val sentAtMillis = System.currentTimeMillis()
        val optimisticId = "local-${System.nanoTime()}"
        val needsUpload = drafts.any { !it.isCloudPick }
        val optimistic = MessageItem(
            id = optimisticId,
            text = text,
            mine = true,
            timestampMillis = sentAtMillis,
            deliveryStatus = MessengerSendStateMachine.onBubbleCreated(needsUpload),
            attachmentIds = emptyList(),
            partnerUserId = if (isGroup) null else peer,
            conversationGroupId = if (isGroup) peer else null,
            pendingLocalAttachments = drafts
        )
        pendingChatSends[optimisticId] = optimistic
        pendingChatSendContact[optimisticId] = peer
        _state.update {
            it.copy(
                messages = it.messages + optimistic,
                status = if (needsUpload) "Uploading…" else "Sending…"
            )
        }
        Log.i(
            "ProtoLinkChat",
            "sendMessage start me=$me peer=$peer group=$isGroup bodyLen=${text.length} attachments=${drafts.size}"
        )

        if (!isNetworkAvailable()) {
            markFailed(optimisticId, MessengerMediaLimits.OfflineSendFailedEn)
            if (_state.value.composerDraftRestore == null && text.isNotBlank()) {
                _state.update { it.copy(composerDraftRestore = text) }
            }
            if (drafts.isNotEmpty()) {
                _state.update { s ->
                    s.copy(pendingAttachments = s.pendingAttachments + drafts.map { cloneDraft(it) })
                }
            }
            return
        }

        val gate = uploadGates.getOrPut(peer) { Mutex() }
        gate.withLock {
            executeSendPipeline(
                optimisticId = optimisticId,
                me = me,
                peer = peer,
                partnerName = partnerName,
                text = text,
                drafts = drafts.toMutableList(),
                allowFolderReresolve = true,
                isGroup = isGroup
            )
        }
    }

    private suspend fun executeSendPipeline(
        optimisticId: String,
        me: String,
        peer: String,
        partnerName: String,
        text: String,
        drafts: MutableList<PendingAttachmentDraft>,
        allowFolderReresolve: Boolean,
        isGroup: Boolean
    ) {
        // Text-only and media: one cube create via sendWithAttachments
        // (MessagesFromMe+MessagesToMe / MessagesToGroup).
        // Do not AddEntity under legacy SystemEntities.MESSAGE / Sent / Received — that path never
        // lands in CONV1 dual-AND listing (LEGACY_SENT_PATH / send disappears).
        executeAtomicMediaSend(
            optimisticId = optimisticId,
            me = me,
            peer = peer,
            partnerName = partnerName,
            text = text,
            drafts = drafts,
            allowFolderReresolve = allowFolderReresolve,
            isGroup = isGroup
        )
    }

    /** One `POST api/Messenger/sendWithAttachments` for text-only, new uploads, and/or M3 picks. */
    private suspend fun executeAtomicMediaSend(
        optimisticId: String,
        me: String,
        peer: String,
        partnerName: String,
        text: String,
        drafts: MutableList<PendingAttachmentDraft>,
        allowFolderReresolve: Boolean,
        isGroup: Boolean
    ) {
        val newUploads = MessengerAtomicSend.collectNewUploads(drafts).toMutableList()
        val existingIds = MessengerAtomicSend.collectExistingIds(drafts)
        if (existingIds.size != drafts.count { it.isCloudPick }) {
            markFailed(optimisticId, MessengerMediaLimits.UploadFailedEn)
            return
        }
        for (draft in newUploads) {
            if (MessengerMediaLimits.isOversize(draft.byteLength)) {
                _state.update { it.copy(attachStatusMessage = MessengerMediaLimits.OversizeMessageEn) }
                markFailed(optimisticId, MessengerMediaLimits.OversizeMessageEn)
                return
            }
        }

        val needsUpload = MessengerAtomicSend.needsChatFolder(drafts)
        if (isGroup && needsUpload) {
            markFailed(optimisticId, "Group media is not available yet")
            return
        }
        updatePendingMessage(optimisticId) {
            it.copy(
                deliveryStatus = if (needsUpload) DeliveryStatus.Uploading else DeliveryStatus.Sending,
                statusLine = null
            )
        }

        var chatFolderId: String? = null
        if (needsUpload) {
            try {
                chatFolderId = chatFolderResolver.resolveOrCreate(me, peer, partnerName)
            } catch (ex: Exception) {
                Log.e("ProtoLinkChat", "chat folder resolve failed", ex)
                markFailed(optimisticId, MessengerMediaLimits.UploadFailedEn)
                return
            }
        }

        try {
            try {
                postAtomicSend(
                    optimisticId, peer, chatFolderId, text, existingIds, newUploads, drafts, isGroup
                )
            } catch (ex: Exception) {
                if (allowFolderReresolve && needsUpload && MessengerChatFolderResolver.isStaleFolderFailure(ex)) {
                    chatFolderId = chatFolderResolver.reResolveAndCreate(me, peer, partnerName)
                    postAtomicSend(
                        optimisticId, peer, chatFolderId, text, existingIds, newUploads, drafts, isGroup
                    )
                } else {
                    throw ex
                }
            }
        } catch (ex: Exception) {
            Log.e("ProtoLinkChat", "atomic send failed", ex)
            val line = if (MessengerAtomicSend.looksLikeFileTooLarge(ex.message)) {
                _state.update { it.copy(attachStatusMessage = MessengerMediaLimits.OversizeMessageEn) }
                MessengerMediaLimits.OversizeMessageEn
            } else {
                MessengerMediaLimits.UploadFailedEn
            }
            markFailed(optimisticId, line)
        }
    }

    private suspend fun postAtomicSend(
        optimisticId: String,
        peer: String,
        chatFolderId: String?,
        text: String,
        existingIds: List<String>,
        newUploads: MutableList<PendingAttachmentDraft>,
        allDrafts: MutableList<PendingAttachmentDraft>,
        isGroup: Boolean
    ) {
        if (!MessengerConversationScope.isValidXorSelection(
                if (isGroup) null else peer,
                if (isGroup) peer else null
            )
        ) {
            error("Provide exactly one of PartnerUserId or ConversationGroupId.")
        }
        val plain = "text/plain".toMediaTypeOrNull()
        val partnerBody = if (isGroup) null else peer.toRequestBody(plain)
        val groupBody = if (isGroup) peer.toRequestBody(plain) else null
        val folderBody = chatFolderId?.takeIf { it.isNotBlank() }?.toRequestBody(plain)
        val bodyTextPart = text.takeIf { it.isNotBlank() }?.toRequestBody(plain)
        val existingBody = MessengerAtomicSend.formatExistingAttachmentIds(existingIds).toRequestBody(plain)

        val grandTotal = newUploads.sumOf { it.byteLength.coerceAtLeast(0L) }.coerceAtLeast(1L)
        var bytesBefore = 0L
        val fileParts = mutableListOf<MultipartBody.Part>()
        val openStreams = mutableListOf<java.io.InputStream>()
        try {
            for (draft in newUploads) {
                val uri = Uri.parse(draft.localUri)
                val input = appContext.contentResolver.openInputStream(uri)
                    ?: draft.localFilePath?.let { File(it).inputStream() }
                    ?: error("Cannot open attachment stream")
                openStreams.add(input)
                val offset = bytesBefore
                val body = ProgressRequestBody(
                    inputStream = input,
                    contentLength = draft.byteLength.coerceAtLeast(0L),
                    contentType = draft.mimeType,
                    onProgress = { written, _ ->
                        val fraction = ((offset + written).toFloat() / grandTotal.toFloat()).coerceIn(0f, 1f)
                        updatePendingMessage(optimisticId) { it.copy(uploadProgress = fraction) }
                    }
                )
                fileParts.add(MultipartBody.Part.createFormData("files", draft.fileName, body))
                bytesBefore += draft.byteLength.coerceAtLeast(0L)
            }

            val result = api.sendWithAttachments(
                partnerUserId = partnerBody,
                conversationGroupId = groupBody,
                chatFolderId = folderBody,
                bodyText = bodyTextPart,
                existingAttachmentIds = existingBody,
                files = fileParts
            )
            val messageId = result.messageId?.takeIf { it.isNotBlank() }
                ?: error("sendWithAttachments returned empty messageId")
            val attachmentIds = result.attachmentIds.orEmpty()

            for (i in newUploads.indices) {
                if (i < attachmentIds.size) {
                    newUploads[i] = newUploads[i].copy(
                        cloudFileEntityId = attachmentIds[i],
                        uploadCompleted = true
                    )
                }
            }
            for (i in allDrafts.indices) {
                if (!allDrafts[i].isCloudPick) {
                    val match = newUploads.firstOrNull {
                        it.localUri == allDrafts[i].localUri && it.fileName == allDrafts[i].fileName
                    }
                    if (match != null) allDrafts[i] = match
                } else {
                    allDrafts[i] = allDrafts[i].copy(uploadCompleted = true)
                }
            }

            val optimistic = pendingChatSends[optimisticId]
                ?: _state.value.messages.firstOrNull { it.id == optimisticId }
            val sentAtMillis = optimistic?.timestampMillis ?: System.currentTimeMillis()
            val sentMsg = MessageItem(
                id = messageId,
                text = text,
                mine = true,
                timestampMillis = sentAtMillis,
                deliveryStatus = MessengerSendStateMachine.onMessageCommitted(),
                attachmentIds = attachmentIds,
                partnerUserId = if (isGroup) null else peer,
                conversationGroupId = if (isGroup) peer else null,
                pendingLocalAttachments = allDrafts.toList()
            )
            pendingChatSends.remove(optimisticId)
            pendingChatSendContact.remove(optimisticId)
            _state.update { s ->
                s.copy(
                    messages = s.messages.map { if (it.id == optimisticId) sentMsg else it },
                    status = "Sent $messageId"
                )
            }
            // UI already has messageId + attachmentIds + draft seeds; immediate reload races
            // attachment GetEntities (Socket closed) and can blank the file-row. Poll covers sync.
        } finally {
            for (s in openStreams) runCatching { s.close() }
        }
    }

    private fun cloneDraft(d: PendingAttachmentDraft) =
        if (d.isCloudPick) {
            d.copy() // keep entity id + uploadCompleted for M3 re-queue
        } else {
            d.copy(cloudFileEntityId = null, uploadCompleted = false)
        }

    private fun markFailed(optimisticId: String, statusLine: String) {
        updatePendingMessage(optimisticId) {
            it.copy(
                deliveryStatus = MessengerSendStateMachine.onFailure(),
                statusLine = statusLine
            )
        }
    }

    private fun updatePendingMessage(optimisticId: String, transform: (MessageItem) -> MessageItem) {
        _state.update { s ->
            val base = pendingChatSends[optimisticId]
                ?: s.messages.firstOrNull { it.id == optimisticId }
                ?: return@update s
            val next = transform(base)
            pendingChatSends[optimisticId] = next
            s.copy(messages = s.messages.map { if (it.id == optimisticId) next else it })
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun guessMime(fileName: String, fallback: String = "image/jpeg"): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isBlank()) return fallback
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: fallback
    }

    fun newCameraCaptureFile(): File {
        val dir = File(appContext.cacheDir, "messenger_capture").also { it.mkdirs() }
        return File(dir, "camera-${UUID.randomUUID()}.jpg")
    }

    fun openContactById(contactId: String) {
        if (contactId.isBlank()) return
        val hit = _state.value.contacts.firstOrNull { it.userId.equals(contactId, true) }
            ?: ContactItem(contactId, contactId)
        selectContact(hit)
    }

    fun setAppForeground(foreground: Boolean) {
        appInForeground = foreground
        // NBS1 AT-NBS-3: background / ON_PAUSE while Notes has unsaved/pending → flush.
        if (!foreground && hasNotesUnsavedWork()) {
            flushNotesUnsavedWork()
        }
    }

    /** E11: add SAF tree to ordered roots (dedupe) and select it. Legacy [setNotesRoot] alias. */
    fun setNotesRoot(uri: String) = addNotesRoot(uri)

    fun addNotesRoot(uri: String) {
        val norm = NotesRootSettings.tryNormalize(uri) ?: return
        val cur = settingsStore.load()
        val roots = NotesRootSettings.resolveRoots(cur).toMutableList()
        if (roots.none { NotesRootSettings.urisEqual(it, norm) }) {
            roots.add(norm)
        }
        val s = NotesRootSettings.write(cur, roots, norm)
        applyNotesRootSettings(s, clearSelection = true)
        refreshNotesTree()
        // QSL1: Add local = NotesRootSettings only — open Explorer-like browse (no SyncMappings).
        openLocalOnlyRoot(norm)
    }

    /**
     * QSR1 / QSN1: all configured Notes SAF roots for ASAP Folders + My Cloud listing inject.
     * Settings only — no status/Api await. Skips Notes paths already represented by a mapped cloud id.
     */
    private fun buildConfiguredLocalRootItems(
        alreadyPresentIds: Collection<String>? = null
    ): List<CloudItem> {
        val settings = _state.value.settings
        val configured = QuickStoreLocalRootIds.configuredRoots(NotesRootSettings.resolveRoots(settings))
        val present = alreadyPresentIds?.mapTo(HashSet()) { it.lowercase() } ?: HashSet()
        val mappings = mappingStore.load()
        val result = ArrayList<CloudItem>()
        for (uri in configured) {
            if (notesRootAlreadyRepresentedByMapping(uri, present, mappings)) continue
            val id = QuickStoreLocalRootIds.rootId(uri)
            if (!present.add(id.lowercase())) continue
            val name = MapLocalFolderStrings.suggestedFolderNameFromUri(uri)
            localOnlyBrowseById[id] = LocalOnlyBrowseRef(uri, null)
            result.add(
                CloudItem(
                    id = id,
                    name = name,
                    isFolder = true,
                    typeLabel = "Folder",
                    sizeDisplay = "—",
                    // FPI2 LocalOnly chrome; UAM1 bang gated off (AT-UAM1-5 — not under SyncMapping).
                    presence = CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                    underSyncMap = false,
                    isLocalProvisional = false,
                    localRelativePath = null
                )
            )
            // FPI2: QSL1 Notes roots stamp LocalOnly immediately — Soft Ready must not Cloud-paint them.
            folderTreePresence[id] = CloudInteractiveListing.CloudPresenceKind.LocalOnly
            folderTreeUnderMap.removeAll { it.equals(id, ignoreCase = true) }
        }
        return result
    }

    private fun notesRootAlreadyRepresentedByMapping(
        notesUri: String,
        presentIds: Set<String>,
        mappings: List<CloudSyncMappingDto>
    ): Boolean {
        for (m in mappings) {
            if (m.cloudFolderId.isBlank() || !presentIds.contains(m.cloudFolderId.lowercase())) continue
            if (LocalUriCoverage.isCoveredByAnyMappingRoot(notesUri, listOf(m.localPath))) return true
        }
        return false
    }

    private fun isMyCloudHubForQsn1(folderId: String): Boolean {
        if (QuickStoreLocalRootIds.isBrowseHubId(folderId)) return true
        val my = cloudRootId
        if (!my.isNullOrBlank()) {
            return folderId.equals(my, ignoreCase = true)
        }
        val name = folderTreeNames.entries
            .firstOrNull { it.key.equals(folderId, ignoreCase = true) }
            ?.value
        return CloudFolderTree.omitBrowseParentWrapper(
            treeRootId = folderId,
            myCloudRootId = cloudRootId,
            treeRootIsCloudRoot = knownCloudRootIds.any { it.equals(folderId, ignoreCase = true) },
            knownCloudRootIds = knownCloudRootIds,
            treeRootName = name
        )
    }

    private fun appendUnmappedLocalRootItems(folderId: String, items: MutableList<CloudItem>) {
        if (!isMyCloudHubForQsn1(folderId)) return
        val localRows = buildConfiguredLocalRootItems(items.map { it.id })
        if (localRows.isEmpty()) return
        val existing = items.mapTo(HashSet()) { it.id.lowercase() }
        for (row in localRows) {
            if (existing.add(row.id.lowercase())) items.add(row)
        }
    }

    private fun mergeUnmappedLocalRootTreeNodes(
        parentId: String,
        folderKids: List<CloudFolderTree.Node>
    ): List<CloudFolderTree.Node> {
        val omitWrapper = QuickStoreLocalRootIds.isBrowseHubId(parentId) ||
            CloudFolderTree.omitBrowseParentWrapper(
                treeRootId = parentId,
                myCloudRootId = cloudRootId,
                treeRootIsCloudRoot = parentId.equals(cloudRootId, ignoreCase = true) ||
                    knownCloudRootIds.any { it.equals(parentId, ignoreCase = true) },
                knownCloudRootIds = knownCloudRootIds,
                treeRootName = folderTreeNames.entries
                    .firstOrNull { it.key.equals(parentId, ignoreCase = true) }
                    ?.value
            )
        if (!omitWrapper) return coalesceCombinedFolderTreeKids(parentId, folderKids)
        val localRows = buildConfiguredLocalRootItems(folderKids.map { it.id })
        val merged = if (localRows.isEmpty()) {
            folderKids
        } else {
            CloudFolderTree.mergeAdditionalFolderRoots(
                folderKids,
                localRows.map { it.id to it.name }
            )
        }
        return coalesceCombinedFolderTreeKids(parentId, merged)
    }

    /** FTD2: QSL1 Notes root whose SyncMapping CloudFolderId is already in the sibling set. */
    private fun shouldDropMappedLocalBrowseId(id: String, presentIds: Set<String>): Boolean {
        if (!QuickStoreLocalRootIds.isLocalRootId(id)) return false
        val uri = tryFindLocalOnlyRootUriById(id) ?: return false
        return notesRootAlreadyRepresentedByMapping(uri, presentIds, mappingStore.load())
    }

    private fun tryFindLocalOnlyRootUriById(id: String): String? {
        localOnlyBrowseById.entries
            .firstOrNull { it.key.equals(id, ignoreCase = true) }
            ?.value
            ?.treeUri
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        val settings = _state.value.settings
        for (uri in QuickStoreLocalRootIds.configuredRoots(NotesRootSettings.resolveRoots(settings))) {
            if (QuickStoreLocalRootIds.rootId(uri).equals(id, ignoreCase = true)) return uri
        }
        return null
    }

    private fun coalesceCombinedFolderTreeKids(
        parentId: String,
        kids: List<CloudFolderTree.Node>
    ): List<CloudFolderTree.Node> {
        if (kids.isEmpty()) return kids
        val present = kids.mapTo(HashSet()) { it.id.lowercase() }
        val hub = isMyCloudHubForQsn1(parentId)
        val coalesced = CombinedFolderDedupe.coalesceCombinedFolderKids(
            kids,
            shouldDropMappedLocalBrowse = if (hub) {
                { id -> shouldDropMappedLocalBrowseId(id, present) }
            } else {
                null
            },
            coalesceLocalTwinSameLeaf = !hub
        )
        if (hub) {
            for (n in coalesced) {
                if (!isFolderSynced(n.id)) continue
                folderTreePresence[n.id] = CloudInteractiveListing.CloudPresenceKind.Both
                folderTreeUnderMap.add(n.id)
            }
        }
        return coalesced
    }

    private fun coalesceCombinedListingRows(folderId: String, fresh: MutableList<CloudItem>) {
        if (fresh.isEmpty()) return
        val hub = isMyCloudHubForQsn1(folderId)
        val present = fresh.mapTo(HashSet()) { it.id.lowercase() }
        val coalesced = CombinedFolderDedupe.coalesceCombinedSiblings(
            fresh,
            idOf = { it.id },
            nameOf = { it.name },
            isFolderOf = { it.isFolder },
            shouldDropMappedLocalBrowse = if (hub) {
                { id -> shouldDropMappedLocalBrowseId(id, present) }
            } else {
                null
            },
            coalesceLocalTwinSameLeaf = !hub
        )
        if (coalesced.size != fresh.size) {
            fresh.clear()
            fresh.addAll(coalesced)
        }
        if (!hub) return
        for (i in fresh.indices) {
            val item = fresh[i]
            if (!item.isFolder || !isFolderSynced(item.id)) continue
            fresh[i] = item.copy(
                presence = CloudInteractiveListing.CloudPresenceKind.Both,
                underSyncMap = true
            )
        }
    }

    /**
     * QSL1 / QSR1: browse a Notes SAF tree as Quick store contents (no Map / SyncEngine).
     * Breadcrumb keeps a browse hub so all configured Notes roots paint as Folders siblings.
     * Presence stays Unknown (AT-QSL1-7).
     */
    fun openLocalOnlyRoot(treeUriStr: String) {
        val norm = NotesRootSettings.tryNormalize(treeUriStr) ?: return
        // FTD2: mapped Notes path lists as the SyncMapping Cloud folder (union + look kids).
        mappingStore.load().firstOrNull { m ->
            m.localPath.isNotBlank() &&
                LocalUriCoverage.isCoveredByAnyMappingRoot(norm, listOf(m.localPath))
        }?.let { mapped ->
            openMappedFolder(
                mapped.cloudFolderId,
                mapped.cloudFolderName.ifBlank { mapped.cloudFolderId.take(8) }
            )
            return
        }
        if (runCatching { Uri.parse(norm) }.getOrNull() == null) return
        viewModelScope.launch {
            val name = MapLocalFolderStrings.suggestedFolderNameFromUri(norm)
            val rootId = QuickStoreLocalRootIds.rootId(norm)
            localOnlyBrowseById[rootId] = LocalOnlyBrowseRef(norm, null)
            val hubId = cloudRootId?.takeIf { it.isNotBlank() } ?: QuickStoreLocalRootIds.BROWSE_HUB_ID
            val hubName = when {
                !cloudRootId.isNullOrBlank() && hubId.equals(cloudRootId, ignoreCase = true) ->
                    folderTreeNames.entries.firstOrNull { it.key.equals(hubId, ignoreCase = true) }?.value
                        ?: "My Cloud"
                else -> "Quick store"
            }
            folderTreeNames[hubId] = hubName
            val crumbs = listOf(hubId to hubName, rootId to name)
            val items = listLocalOnlyChildren(norm, parentDocumentId = null, rootUri = norm)
            _state.update {
                it.copy(
                    breadcrumb = crumbs,
                    cloudItems = items,
                    cloudOpenFile = null,
                    status = MapLocalFolderStrings.addLocalOnlyStatus(uiLang(), name),
                    preferCloudTabNonce = it.preferCloudTabNonce + 1
                )
            }
            // QSR1: seed Folders tree from browse hub so all configured Notes roots paint as siblings.
            ensureFolderTreeChromeForSeed()
            val hubKids = buildConfiguredLocalRootItems()
                .map { CloudFolderTree.Node(it.id, it.name) }
            if (hubKids.isNotEmpty()) {
                folderTreeChildren[hubId] = hubKids
                folderTreeLoaded.add(hubId)
                folderTreeExpanded.add(hubId)
                for (n in hubKids) {
                    folderTreeNames[n.id] = n.name
                    // QSE1: do not auto-expand stacked Notes roots.
                }
                rebuildFolderTreeRows()
            }
            refreshQuickStoreNotesPane()
        }
    }

    fun openLocalOnlyBrowse(folderId: String, name: String) {
        val ref = localOnlyBrowseById[folderId] ?: return
        viewModelScope.launch {
            val items = listLocalOnlyChildren(ref.treeUri, ref.documentId, rootUri = ref.treeUri)
            val leafName = name.ifBlank {
                MapLocalFolderStrings.suggestedFolderNameFromUri(ref.treeUri)
            }
            _state.update { st ->
                val crumbs = st.breadcrumb.toMutableList()
                if (crumbs.none { it.first.equals(folderId, ignoreCase = true) }) {
                    crumbs.add(folderId to leafName)
                } else {
                    // Truncate to this folder when navigating within local-only trail.
                    val idx = crumbs.indexOfFirst { it.first.equals(folderId, ignoreCase = true) }
                    if (idx >= 0) {
                        while (crumbs.size > idx + 1) crumbs.removeAt(crumbs.lastIndex)
                    }
                }
                st.copy(
                    breadcrumb = crumbs,
                    cloudItems = items,
                    cloudOpenFile = null,
                    status = "Ready"
                )
            }
            refreshQuickStoreNotesPane()
        }
    }

    private suspend fun listLocalOnlyChildren(
        treeUriStr: String,
        parentDocumentId: String?,
        rootUri: String
    ): List<CloudItem> {
        val treeUri = runCatching { Uri.parse(treeUriStr) }.getOrNull() ?: return emptyList()
        val entries = MappedSafUiListing.listChildrenSoft {
            SafTreeLister.listChildren(appContext, treeUri, parentDocumentId)
        }
        return entries.map { entry ->
            val id = QuickStoreLocalRootIds.childId(rootUri, entry.documentId)
            localOnlyBrowseById[id] = LocalOnlyBrowseRef(treeUriStr, entry.documentId)
            CloudItem(
                id = id,
                name = entry.name,
                isFolder = entry.isDirectory,
                presence = CloudInteractiveListing.CloudPresenceKind.Unknown,
                isLocalProvisional = false,
                mimeType = if (entry.isDirectory) null else null,
                sizeDisplay = entry.sizeBytes?.let { bytes ->
                    if (bytes < 1024) "$bytes B" else "${bytes / 1024} KB"
                } ?: "—",
                localRelativePath = entry.documentId
            )
        }
    }

    fun selectNotesRoot(uri: String, editorHtml: String? = null) {
        val norm = NotesRootSettings.tryNormalize(uri) ?: return
        val cur = settingsStore.load()
        val roots = NotesRootSettings.resolveRoots(cur)
        if (roots.none { NotesRootSettings.urisEqual(it, norm) }) return
        if (NotesRootSettings.urisEqual(norm, NotesRootSettings.resolveSelected(cur, roots))) {
            _state.update { it.copy(settings = NotesRootSettings.write(cur, roots, norm)) }
            return
        }
        val s = NotesRootSettings.write(cur, roots, norm)
        viewModelScope.launch {
            flushNotesUnsavedWorkSuspend(editorHtml)
            applyNotesRootSettings(s, clearSelection = true)
            refreshNotesTreeSuspend()
        }
    }

    fun removeNotesRoot(uri: String, editorHtml: String? = null) {
        val norm = NotesRootSettings.tryNormalize(uri) ?: return
        val cur = settingsStore.load()
        val roots = NotesRootSettings.resolveRoots(cur).toMutableList()
        val idx = roots.indexOfFirst { NotesRootSettings.urisEqual(it, norm) }
        if (idx < 0) return
        val next = NotesRootSettings.preferNeighborAfterRemove(roots, idx)
        roots.removeAt(idx)
        val s = NotesRootSettings.write(cur, roots, next)
        viewModelScope.launch {
            flushNotesUnsavedWorkSuspend(editorHtml)
            applyNotesRootSettings(s, clearSelection = true)
            refreshNotesTreeSuspend()
        }
    }

    private fun applyNotesRootSettings(s: AppSettings, clearSelection: Boolean) {
        settingsStore.save(s)
        _state.update {
            if (!clearSelection) {
                it.copy(settings = s)
            } else {
                it.copy(
                    settings = s,
                    notesExpandedIds = emptySet(),
                    selectedNotePath = null,
                    selectedNoteRelativePath = null,
                    selectedNoteDocumentId = null,
                    selectedNoteSafDocumentId = null,
                    selectedNoteIndexUri = null,
                    notesSiblingFiles = emptyList(),
                    notesContent = "",
                    notesTreeRows = emptyList()
                )
            }
        }
    }

    /** Survives loadMessages races that rewrite state.messages. */
    private val pendingChatSends = java.util.concurrent.ConcurrentHashMap<String, MessageItem>()
    private val pendingChatSendContact = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun refreshNotesTree() = viewModelScope.launch { refreshNotesTreeSuspend() }

    private suspend fun refreshNotesTreeSuspend() {
        val rootUriStr = NotesRootSettings.resolveSelected(settingsStore.load())
        if (rootUriStr.isNullOrBlank()) {
            notesRootCache = null
            pendingCreatedNotes.clear()
            _state.update {
                it.copy(notesTreeRows = emptyList(), status = "Choose a notes folder")
            }
            return
        }
        val generation = notesTreeRefreshGeneration.incrementAndGet()
        val treeUri = Uri.parse(rootUriStr)
        val scanned = withContext(Dispatchers.IO) {
            NotesTreeBuilder.build(appContext, treeUri)
        }
        if (generation != notesTreeRefreshGeneration.get()) {
            // Superseded by a newer refresh — do not clobber cache/UI with a stale walk.
            return
        }
        // Re-read map after scan so creates registered during the walk are included.
        val pendingSnapshot = pendingCreatedNotes.values.toList()
        val (mergedRoot, expandedMerged, stillPending) = NotesTreeCreateVisibility.applyPendingCreates(
            root = scanned,
            pending = pendingSnapshot,
            expandedIds = _state.value.notesExpandedIds + scanned.documentId,
            isInTree = { r, rel -> findNotesNodeByRelativePath(r, rel) != null }
        )
        if (generation != notesTreeRefreshGeneration.get()) return
        // Drop only leaves this walk confirmed in SAF — do not clear creates registered after snapshot.
        val stillKeys = stillPending
            .map { NotesTreeCreateVisibility.normalizeRelative(it.relativePath) }
            .toSet()
        for (leaf in pendingSnapshot) {
            val key = NotesTreeCreateVisibility.normalizeRelative(leaf.relativePath)
            if (key !in stillKeys) pendingCreatedNotes.remove(key)
        }
        val root = mergedRoot
        notesRootCache = root
        // Always keep root expanded (Windows shows root children). Do not rely on ifEmpty alone —
        // a non-empty set that omitted root hid every page after create/refresh.
        val expanded = expandedMerged + root.documentId
        val rows = NotesTreeBuilder.flattenVisible(root, expanded).map { it.toTreeRow() }
        val treeStatus = "Notes tree: ${countFolders(root)} page folder(s)"
        _state.update { cur ->
            val status = ForceStatusGuard.statusOrNull(
                forceRunning = cur.forceRunning,
                forcePreferred = SyncFlight.forcePreferred.get(),
                proposed = treeStatus,
                syncing = cur.syncing
            ) ?: cur.status
            cur.copy(
                notesExpandedIds = expanded,
                notesTreeRows = rows,
                status = status
            )
        }
        refreshNotesSiblingFilesSuspend()
    }

    /** Re-flatten [notesRootCache] with current expanded ids (no SAF walk). */
    private fun applyNotesTreeRowsFromCache() {
        val root = notesRootCache ?: return
        val expanded = _state.value.notesExpandedIds + root.documentId
        _state.update {
            it.copy(
                notesExpandedIds = expanded,
                notesTreeRows = NotesTreeBuilder.flattenVisible(root, expanded).map { r -> r.toTreeRow() }
            )
        }
    }

    private fun countFolders(node: NotesTreeBuilder.Node): Int =
        1 + node.children.sumOf { countFolders(it) }

    private fun NotesTreeBuilder.VisibleRow.toTreeRow() = NoteTreeRow(
        documentId = documentId,
        safDocumentId = safDocumentId,
        name = name,
        relativePath = relativePath,
        depth = depth,
        hasChildren = hasChildren,
        expanded = expanded,
        folderUri = folderUri,
        indexUri = indexUri
    )

    fun toggleNotesExpand(documentId: String) {
        val root = notesRootCache ?: return
        val next = _state.value.notesExpandedIds.toMutableSet()
        if (!next.add(documentId)) next.remove(documentId)
        _state.update {
            it.copy(
                notesExpandedIds = next,
                notesTreeRows = NotesTreeBuilder.flattenVisible(root, next).map { r -> r.toTreeRow() }
            )
        }
    }

    /** FAB / long-press: parent = selected tree node (or explicit [parentRelativePath]). */
    fun requestCreateNote(parentRelativePath: String? = null) {
        if (NotesRootSettings.resolveSelected(settingsStore.load()).isNullOrBlank()) {
            _state.update { it.copy(syncError = "Choose a notes folder first") }
            return
        }
        val selectedRel = parentRelativePath
            ?: _state.value.selectedNoteRelativePath
            ?: ""
        val label = if (selectedRel.isBlank()) {
            "Notes root"
        } else {
            selectedRel.substringAfterLast('/').ifBlank { selectedRel }
        }
        _state.update {
            it.copy(
                pendingCreateNote = PendingCreateNote(
                    parentRelativePath = selectedRel,
                    sectionLabel = label
                )
            )
        }
    }

    /** Long-press “New note here”: parent is the pressed node. */
    fun requestCreateNoteHere(row: NoteTreeRow) {
        requestCreateNote(parentRelativePath = row.relativePath)
    }

    /** From editor menu: destination radios (default = same section / sibling). */
    fun requestCreateNoteFromEditor() {
        if (NotesRootSettings.resolveSelected(settingsStore.load()).isNullOrBlank()) {
            _state.update { it.copy(syncError = "Choose a notes folder first") }
            return
        }
        val noteRel = _state.value.selectedNoteRelativePath.orEmpty()
        val noteName = _state.value.selectedNotePath.orEmpty().ifBlank { "note" }
        val parentRel = parentRelativeOf(noteRel)
        val sectionLabel = if (parentRel.isBlank()) "Notes root"
        else parentRel.substringAfterLast('/').ifBlank { parentRel }
        _state.update {
            it.copy(
                pendingCreateNote = PendingCreateNote(
                    parentRelativePath = parentRel,
                    sectionLabel = sectionLabel,
                    fromEditor = true,
                    insideCurrent = false,
                    editorNoteRelativePath = noteRel,
                    editorNoteName = noteName
                )
            )
        }
    }

    fun dismissCreateNote() {
        _state.update { it.copy(pendingCreateNote = null) }
    }

    fun requestDeleteNote(row: NoteTreeRow) {
        val rel = row.relativePath.replace('\\', '/').trim('/')
        if (rel.isEmpty()) {
            _state.update { it.copy(status = "Cannot delete the notes root") }
            return
        }
        _state.update {
            it.copy(
                pendingDeleteNote = PendingDeleteNote(
                    relativePath = rel,
                    name = row.name,
                    hasChildren = row.hasChildren
                )
            )
        }
    }

    fun requestDeleteCurrentNote() {
        val rel = _state.value.selectedNoteRelativePath?.replace('\\', '/')?.trim('/').orEmpty()
        if (rel.isEmpty()) {
            _state.update { it.copy(status = "Cannot delete the notes root") }
            return
        }
        val name = _state.value.selectedNotePath?.ifBlank { rel.substringAfterLast('/') }
            ?: rel.substringAfterLast('/')
        val hasChildren = _state.value.notesTreeRows
            .firstOrNull { it.relativePath.replace('\\', '/').trim('/').equals(rel, ignoreCase = true) }
            ?.hasChildren
            ?: run {
                val root = notesRootCache ?: return@run false
                var cur = root
                for (part in rel.split('/').filter { it.isNotEmpty() }) {
                    cur = cur.children.firstOrNull { it.name.equals(part, ignoreCase = true) }
                        ?: return@run false
                }
                cur.children.isNotEmpty()
            }
        _state.update {
            it.copy(
                pendingDeleteNote = PendingDeleteNote(
                    relativePath = rel,
                    name = name,
                    hasChildren = hasChildren
                )
            )
        }
    }

    fun dismissDeleteNote() {
        _state.update { it.copy(pendingDeleteNote = null) }
    }

    fun confirmDeleteNote() {
        val pending = _state.value.pendingDeleteNote ?: return
        _state.update { it.copy(pendingDeleteNote = null) }
        deleteNote(pending.relativePath, pending.name)
    }

    /**
     * Recursive delete of page folder under notes root (Windows parity).
     * Empty [relativePath] = root — refused.
     * After delete of open page or ancestor: prev sibling → parent → notes root (never blank-only).
     */
    fun deleteNote(relativePath: String, displayName: String? = null) {
        viewModelScope.launch {
            val rootUri = NotesRootSettings.resolveSelected(settingsStore.load())
            if (rootUri.isNullOrBlank()) {
                _state.update { it.copy(syncError = "Choose a notes folder first") }
                return@launch
            }
            val target = NotesDeleteNavigate.normalize(relativePath)
            if (target.isEmpty()) {
                _state.update { it.copy(status = "Cannot delete the notes root") }
                return@launch
            }
            val name = displayName?.ifBlank { null } ?: target.substringAfterLast('/')
            val openRel = NotesDeleteNavigate.normalize(_state.value.selectedNoteRelativePath)
            val affectsOpen = NotesDeleteNavigate.isOpenPageAffected(openRel, target)
            // Resolve before delete so sibling order still includes the removed folder (AT-ND-1…3).
            val nextRel = NotesDeleteNavigate.resolveNextRelativePath(
                deletedRelativePath = target,
                openRelativePath = openRel,
                siblingFolderNamesUnderParent = siblingFolderNamesUnderParent(target)
            )
            if (affectsOpen) {
                cancelNotesPendingSave()
            }
            try {
                withContext(Dispatchers.IO) {
                    localFs.delete(rootUri, target, isFolder = true)
                }
            } catch (e: Exception) {
                Log.e("ProtoLinkNotes", "deleteNote failed $target", e)
                val msg = e.message ?: e.javaClass.simpleName
                _state.update { it.copy(syncError = "Could not delete note: $msg") }
                writeDeleteNoteDebugResult("FAIL delete=$target msg=$msg")
                runCatching { refreshNotesTreeSuspend() }
                return@launch
            }
            refreshNotesTreeSuspend()
            if (affectsOpen) {
                expandPathAncestors(nextRel)
                refreshNotesTreeSuspend()
                openNoteByRelativePath(nextRel)
            }
            _state.update { it.copy(status = "Deleted “$name”") }
            writeDeleteNoteDebugResult(
                if (affectsOpen) "OK delete=$target next=${nextRel.ifEmpty { "(root)" }}"
                else "OK delete=$target"
            )
            requestLocalPush()
        }
    }

    /** Direct child folder names of [deletedRelativePath]'s parent (from tree cache, pre-delete). */
    private fun siblingFolderNamesUnderParent(deletedRelativePath: String): List<String> {
        val root = notesRootCache ?: return emptyList()
        val parentRel = NotesDeleteNavigate.parentRelativePath(deletedRelativePath)
        val parent = findNotesNodeByRelativePath(root, parentRel) ?: return emptyList()
        return parent.children.map { it.name }
    }

    private fun findNotesNodeByRelativePath(
        root: NotesTreeBuilder.Node,
        relativePath: String
    ): NotesTreeBuilder.Node? {
        val rel = NotesDeleteNavigate.normalize(relativePath)
        if (rel.isEmpty()) return root
        var cur = root
        for (part in rel.split('/').filter { it.isNotEmpty() }) {
            cur = cur.children.firstOrNull { it.name.equals(part, ignoreCase = true) } ?: return null
        }
        return cur
    }

    private fun notesNodeToRow(node: NotesTreeBuilder.Node): NoteTreeRow {
        val rel = NotesDeleteNavigate.normalize(node.relativePath)
        val depth = if (rel.isEmpty()) 0 else rel.count { it == '/' } + 1
        return NoteTreeRow(
            documentId = node.documentId,
            safDocumentId = node.safDocumentId,
            name = node.name,
            relativePath = node.relativePath,
            depth = depth,
            hasChildren = node.children.isNotEmpty(),
            expanded = _state.value.notesExpandedIds.contains(node.documentId),
            folderUri = node.folderUri.toString(),
            indexUri = node.indexUri?.toString()
        )
    }

    /** Open note by relative path after tree refresh; empty = notes root (not blank editor). */
    private suspend fun openNoteByRelativePath(relativePath: String) {
        val root = notesRootCache
        if (root == null) {
            clearSelectedNote()
            return
        }
        val rel = NotesDeleteNavigate.normalize(relativePath)
        val node = findNotesNodeByRelativePath(root, rel) ?: root
        openNotesNode(notesNodeToRow(node))
    }

    private fun writeDeleteNoteDebugResult(line: String) {
        runCatching {
            java.io.File(appContext.filesDir, "delete_note_last.txt")
                .writeText("${java.time.Instant.now()}\n$line\n", Charsets.UTF_8)
            Log.e("ProtoLinkNotes", "delete_note_last: $line")
        }
    }

    fun updateCreateNoteTitle(title: String) {
        val pending = _state.value.pendingCreateNote ?: return
        _state.update {
            it.copy(pendingCreateNote = pending.copy(titleDraft = title, titleError = null))
        }
    }

    fun setCreateNoteInsideCurrent(inside: Boolean) {
        val pending = _state.value.pendingCreateNote ?: return
        if (!pending.fromEditor) return
        val noteRel = pending.editorNoteRelativePath.orEmpty()
        val parentRel = if (inside) noteRel else parentRelativeOf(noteRel)
        val label = when {
            inside -> pending.editorNoteName?.ifBlank { "this note" } ?: "this note"
            parentRel.isBlank() -> "Notes root"
            else -> parentRel.substringAfterLast('/').ifBlank { parentRel }
        }
        _state.update {
            it.copy(
                pendingCreateNote = pending.copy(
                    insideCurrent = inside,
                    parentRelativePath = parentRel,
                    sectionLabel = label,
                    titleError = null
                )
            )
        }
    }

    fun confirmCreateNote() {
        val pending = _state.value.pendingCreateNote ?: return
        val raw = pending.titleDraft.trim()
        if (raw.isEmpty()) {
            _state.update {
                it.copy(pendingCreateNote = pending.copy(titleError = "Title is required"))
            }
            return
        }
        val name = sanitizeNoteName(raw)
        if (name.isEmpty()) {
            _state.update {
                it.copy(pendingCreateNote = pending.copy(titleError = "Title has no valid characters"))
            }
            return
        }
        if (name != raw.trim()) {
            // Soft sanitize — keep going with cleaned name; surface if empty already handled.
        }
        createNote(pending.parentRelativePath, name)
    }

    /**
     * Create folder + index.html under [parentRelativePath] (empty = root).
     * Opens the new note in the editor (Windows parity).
     */
    fun createNote(parentRelativePath: String, name: String) {
        viewModelScope.launch {
            val rootUri = NotesRootSettings.resolveSelected(settingsStore.load())
            if (rootUri.isNullOrBlank()) {
                _state.update { it.copy(pendingCreateNote = null, syncError = "Choose a notes folder first") }
                return@launch
            }
            val parent = parentRelativePath.replace('\\', '/').trim('/')
            val folderName = sanitizeNoteName(name)
            if (folderName.isEmpty()) {
                _state.update {
                    it.copy(
                        pendingCreateNote = it.pendingCreateNote?.copy(titleError = "Title is required")
                    )
                }
                return@launch
            }
            val childRel = if (parent.isEmpty()) folderName else "$parent/$folderName"
            val treeUri = Uri.parse(rootUri)
            // Prefer real SAF parent id from tree cache — guessed "$root/$rel" is wrong on some OEMs.
            val cachedParentId = notesRootCache?.let { findNotesNodeByRelativePath(it, parent)?.safDocumentId }
            val created: CreatedNoteRefs
            try {
                created = withContext(Dispatchers.IO) {
                    val parentId = cachedParentId?.takeIf { it.isNotBlank() }
                        ?: if (parent.isEmpty()) {
                            SafTreeLister.treeDocumentId(treeUri)
                        } else {
                            NotesTreeBuilder.folderDocumentId(treeUri, parent)
                        }
                    val siblings = SafTreeLister.listChildren(appContext, treeUri, parentId)
                    if (siblings.any { it.isDirectory && it.name.equals(folderName, ignoreCase = true) }) {
                        throw IllegalStateException("A note with this name already exists")
                    }
                    localFs.createDirectory(rootUri, childRel)
                    val html =
                        "<h1>${android.text.Html.escapeHtml(folderName)}</h1>\n<p><br></p>"
                    localFs.writeFile(
                        rootUri,
                        "$childRel/index.html",
                        html.toByteArray(Charsets.UTF_8)
                    )
                    // Resolve *actual* SAF ids (guess "$root/$rel" is wrong on some OEMs).
                    val folderEntry = SafTreeLister.listChildren(appContext, treeUri, parentId)
                        .firstOrNull { it.isDirectory && it.name.equals(folderName, ignoreCase = true) }
                    val safId = folderEntry?.documentId
                        ?: NotesTreeBuilder.folderDocumentId(treeUri, childRel)
                    val indexUri = SafTreeLister.resolveIndexHtml(appContext, treeUri, safId)
                        ?: NotesTreeBuilder.resolveIndexViaDocumentFile(appContext, treeUri, childRel)
                    CreatedNoteRefs(safId, folderEntry?.uri, indexUri)
                }
            } catch (e: Exception) {
                Log.e("ProtoLinkNotes", "createNote failed", e)
                val msg = e.message ?: e.javaClass.simpleName
                if (msg.contains("already exists", ignoreCase = true)) {
                    _state.update {
                        it.copy(
                            pendingCreateNote = it.pendingCreateNote?.copy(
                                titleError = "A note with this name already exists"
                            )
                        )
                    }
                } else {
                    _state.update {
                        it.copy(pendingCreateNote = null, syncError = "Could not create note: $msg")
                    }
                }
                return@launch
            }
            val folderUri = created.folderUri
                ?: SafTreeLister.documentUri(treeUri, created.safDocumentId)
            val leaf = NotesTreeCreateVisibility.CreatedLeaf(
                name = folderName,
                relativePath = childRel,
                documentId = folderUri.toString(),
                safDocumentId = created.safDocumentId,
                folderUri = folderUri.toString(),
                indexUri = created.indexUri?.toString()
            )
            // Register before any refresh so overlapping/stale SAF walks re-merge this leaf.
            pendingCreatedNotes[NotesTreeCreateVisibility.normalizeRelative(childRel)] = leaf
            // Optimistic merge even when notesRootCache is still null (cold hub / long SAF walk):
            // seed minimal root from notesRootUri, insert pending leaf, paint rows, open editor
            // before awaiting the full DocumentsContract snack.
            val (mergedOptimistic, expandedOptimistic) =
                NotesTreeCreateVisibility.ensureCreatedVisibleSeeding(
                    prior = notesRootCache,
                    treeUri = treeUri,
                    leaf = leaf,
                    expandedIds = _state.value.notesExpandedIds
                )
            notesRootCache = mergedOptimistic
            _state.update {
                it.copy(
                    pendingCreateNote = null,
                    status = "Created “$folderName”",
                    notesExpandedIds = expandedOptimistic,
                    notesTreeRows = NotesTreeBuilder.flattenVisible(mergedOptimistic, expandedOptimistic)
                        .map { r -> r.toTreeRow() }
                )
            }
            // Open from seeded/merged cache before the long SAF re-walk finishes.
            openNoteByRelativePath(childRel)
            // Full SAF refresh; refreshNotesTreeSuspend always re-applies pendingCreatedNotes.
            refreshNotesTreeSuspend()
            val rootAfter = notesRootCache
            if (rootAfter != null && findNotesNodeByRelativePath(rootAfter, childRel) == null) {
                val (merged, expanded) = NotesTreeCreateVisibility.ensureCreatedVisibleSeeding(
                    prior = rootAfter,
                    treeUri = treeUri,
                    leaf = leaf,
                    expandedIds = _state.value.notesExpandedIds
                )
                notesRootCache = merged
                pendingCreatedNotes[NotesTreeCreateVisibility.normalizeRelative(childRel)] = leaf
                _state.update {
                    it.copy(
                        notesExpandedIds = expanded,
                        notesTreeRows = NotesTreeBuilder.flattenVisible(merged, expanded)
                            .map { r -> r.toTreeRow() }
                    )
                }
            } else if (rootAfter != null) {
                expandPathAncestors(childRel)
                applyNotesTreeRowsFromCache()
            }
            // Re-open if refresh cleared selection; keep leaf visible after Back.
            if (_state.value.selectedNoteIndexUri.isNullOrBlank()) {
                openNoteByRelativePath(childRel)
            }
            val visible = NotesTreeCreateVisibility.isRelativePathInTree(
                _state.value.notesTreeRows.map { it.relativePath },
                childRel
            )
            val opened = !_state.value.selectedNoteIndexUri.isNullOrBlank() &&
                NotesTreeCreateVisibility.normalizeRelative(_state.value.selectedNoteRelativePath.orEmpty())
                    .equals(NotesTreeCreateVisibility.normalizeRelative(childRel), ignoreCase = true)
            writeCreateNoteDebugResult(
                if (opened && visible) "OK open=$childRel visible=1 index=${_state.value.selectedNoteIndexUri}"
                else "FAIL open=$childRel opened=$opened visible=$visible status=${_state.value.status}"
            )
            requestLocalPush()
        }
    }

    private fun writeCreateNoteDebugResult(line: String) {
        runCatching {
            java.io.File(appContext.filesDir, "create_note_last.txt")
                .writeText("${java.time.Instant.now()}\n$line\n", Charsets.UTF_8)
            Log.e("ProtoLinkNotes", "create_note_last: $line")
        }
    }

    private data class CreatedNoteRefs(
        val safDocumentId: String,
        val folderUri: Uri?,
        val indexUri: Uri?
    )

    private fun parentRelativeOf(relativePath: String): String {
        val n = relativePath.replace('\\', '/').trim('/')
        val i = n.lastIndexOf('/')
        return if (i <= 0) "" else n.substring(0, i)
    }

    private fun sanitizeNoteName(raw: String): String {
        var s = raw.trim()
        val invalid = Regex("""[\\/:*?"<>|]""")
        s = invalid.replace(s, " ").replace(Regex("""\s+"""), " ").trim()
        while (s.startsWith('.')) s = s.drop(1).trim()
        while (s.endsWith('.')) s = s.dropLast(1).trim()
        if (s.length > 120) s = s.take(120).trim()
        return s
    }

    private fun expandPathAncestors(relativePath: String) {
        val root = notesRootCache ?: return
        val expanded = NotesTreeCreateVisibility.expandedIdsForPath(
            root, relativePath, _state.value.notesExpandedIds
        )
        _state.update { it.copy(notesExpandedIds = expanded) }
    }

    /**
     * Windows parity: selecting a folder node opens/edits that folder's index.html.
     * NBS1: flush dirty/pending HTML for the *previous* note before switching (never cancel-only).
     * Pass [editorHtml] from the live WebView when available.
     */
    fun selectNotesNode(row: NoteTreeRow, editorHtml: String? = null) = viewModelScope.launch {
        val prevId = _state.value.selectedNoteDocumentId
        if (prevId != null && prevId == row.documentId) {
            // Same-page calm: do not remount / jump viewport.
            return@launch
        }
        if (prevId != null) {
            // Always flush-then-cancel when leaving a note; no-op when nothing unsaved.
            flushNotesUnsavedWorkSuspend(editorHtml)
        }
        openNotesNode(row)
    }

    private suspend fun openNotesNode(row: NoteTreeRow) {
        val rootUriStr = NotesRootSettings.resolveSelected(settingsStore.load()) ?: return
        val treeUri = Uri.parse(rootUriStr)
        _state.update { it.copy(status = "Opening ${row.name}…") }
        try {
            val (indexUri, html) = withContext(Dispatchers.IO) {
                var index = NotesTreeBuilder.resolveIndex(
                    context = appContext,
                    treeUri = treeUri,
                    relativePath = row.relativePath,
                    safDocumentId = row.safDocumentId.ifBlank { null },
                    cachedIndexUri = row.indexUri
                )
                var text = index?.let { NotesTreeBuilder.readUtf8(appContext, it) }.orEmpty()
                // Missing index only: create empty page so Save works (Windows creates on new folder).
                // Never invent a title stub when a real file exists but failed to open.
                if (index == null) {
                    Log.w("ProtoLinkNotes", "No index for ${row.relativePath.ifBlank { row.name }}; creating")
                    val empty = "<p><br></p>"
                    index = NotesTreeBuilder.ensureIndexHtml(
                        appContext,
                        treeUri,
                        row.safDocumentId.ifBlank {
                            NotesTreeBuilder.folderDocumentId(treeUri, row.relativePath)
                        },
                        empty
                    )
                    text = empty
                } else {
                    val healed = healJsEscapedHtml(text)
                    if (healed != text) {
                        Log.w("ProtoLinkNotes", "Healing JS-escaped HTML on disk for ${row.relativePath}")
                        appContext.contentResolver.openOutputStream(index, "wt")?.use { out ->
                            out.write(healed.toByteArray(Charsets.UTF_8))
                        }
                        text = healed
                    }
                }
                index to text
            }
            val body = html.ifBlank { "<p><br></p>" }
            val root = notesRootCache
            val pathInCache = root != null &&
                findNotesNodeByRelativePath(root, row.relativePath) != null
            val expanded = when {
                root == null -> _state.value.notesExpandedIds
                row.hasChildren -> _state.value.notesExpandedIds + row.documentId + root.documentId
                else -> _state.value.notesExpandedIds + root.documentId
            }
            // Do not flatten a cache that omits the open path — that wiped a just-created row.
            val rows = if (root != null && pathInCache) {
                NotesTreeBuilder.flattenVisible(root, expanded).map { r -> r.toTreeRow() }
            } else {
                _state.value.notesTreeRows
            }
            _state.update {
                it.copy(
                    selectedNotePath = row.name,
                    selectedNoteRelativePath = row.relativePath,
                    selectedNoteDocumentId = row.documentId,
                    selectedNoteSafDocumentId = row.safDocumentId.ifBlank { null },
                    selectedNoteIndexUri = indexUri?.toString(),
                    notesContent = body,
                    notesDirty = false,
                    notesReloadPrompt = false,
                    notesExpandedIds = expanded,
                    notesTreeRows = rows,
                    status = if (indexUri == null) {
                        "No index.html in “${row.name}”"
                    } else {
                        "Editing ${row.name} (${body.length} chars)"
                    }
                )
            }
            refreshNotesSiblingFilesSuspend(
                safDocumentId = row.safDocumentId.ifBlank { null },
                relativePath = row.relativePath
            )
            if (indexUri != null) {
                notesDiskFingerprint = ContentHashUtil.sha256Hex(body.toByteArray(Charsets.UTF_8))
                startNotesDiskPoller()
            } else {
                stopNotesDiskPoller()
            }
        } catch (e: Exception) {
            Log.e("ProtoLinkNotes", "select failed ${row.name}", e)
            _state.update {
                it.copy(
                    selectedNotePath = row.name,
                    selectedNoteRelativePath = row.relativePath,
                    selectedNoteDocumentId = row.documentId,
                    selectedNoteSafDocumentId = row.safDocumentId.ifBlank { null },
                    notesSiblingFiles = emptyList(),
                    notesContent = "<p>Open failed: ${e.message}</p>",
                    status = "Open failed: ${e.message}"
                )
            }
            stopNotesDiskPoller()
        }
    }

    private var notesSaveJob: Job? = null
    private var notesDiskPollJob: Job? = null
    /** Fingerprint of open note on disk after our last load/save; poller ignores matches. */
    private var notesDiskFingerprint: String? = null
    /** Latest cleaned HTML from the editor; debounce timer always persists this, not a stale capture. */
    private var pendingNotesSaveHtml: String? = null

    fun clearSelectedNote() {
        notesSaveJob?.cancel()
        notesSaveJob = null
        pendingNotesSaveHtml = null
        stopNotesDiskPoller()
        _state.update {
            it.copy(
                selectedNotePath = null,
                selectedNoteRelativePath = null,
                selectedNoteDocumentId = null,
                selectedNoteSafDocumentId = null,
                selectedNoteIndexUri = null,
                notesSiblingFiles = emptyList(),
                notesContent = "",
                notesDirty = false,
                notesReloadPrompt = false,
                // QS1: clear embedded-pane URI; mode stays until refreshQuickStoreNotesPane re-decides.
                quickStoreNotesTreeUri = null
            )
        }
    }

    /** Re-enumerate Folder files under the open note (E5/E5a). Soft-empty on gone URI / errors. */
    fun refreshNotesSiblingFiles() = viewModelScope.launch {
        refreshNotesSiblingFilesSuspend()
    }

    private fun resolveActiveNotesTreeUri(): String? =
        _state.value.quickStoreNotesTreeUri?.takeIf { it.isNotBlank() }
            ?: NotesRootSettings.resolveSelected(settingsStore.load())

    private suspend fun refreshNotesSiblingFilesSuspend(
        safDocumentId: String? = _state.value.selectedNoteSafDocumentId,
        relativePath: String? = _state.value.selectedNoteRelativePath
    ) {
        val rootUriStr = resolveActiveNotesTreeUri()
        if (rootUriStr.isNullOrBlank() || _state.value.selectedNoteDocumentId.isNullOrBlank()) {
            _state.update { it.copy(notesSiblingFiles = emptyList()) }
            return
        }
        val treeUri = Uri.parse(rootUriStr)
        val folderId = safDocumentId?.takeIf { it.isNotBlank() }
            ?: NotesTreeBuilder.folderDocumentId(treeUri, relativePath.orEmpty())
        val siblings = withContext(Dispatchers.IO) {
            try {
                val entries = SafTreeLister.listChildren(appContext, treeUri, folderId)
                NotesSiblingFiles.listSiblingFiles(
                    entries.map {
                        NotesSiblingFiles.ChildEntry(
                            name = it.name,
                            isDirectory = it.isDirectory,
                            documentId = it.documentId,
                            uri = it.uri.toString()
                        )
                    }
                )
            } catch (e: Exception) {
                Log.w("ProtoLinkNotes", "sibling list soft-fail for $folderId: ${e.message}")
                emptyList()
            }
        }
        _state.update { it.copy(notesSiblingFiles = siblings) }
    }

    /** AT-N9: open sibling with VIEW intent; stay on Notes (no Cloud switch). Soft status on failure. */
    fun openNotesSiblingFile(file: NotesSiblingFiles.SiblingFile) {
        if (file.uri.isBlank()) {
            _state.update { it.copy(status = "File not found") }
            return
        }
        try {
            val uri = Uri.parse(file.uri)
            val ext = file.name.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.US)
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            _state.update { it.copy(status = "Opened ${file.name}") }
        } catch (e: Exception) {
            Log.w("ProtoLinkNotes", "open sibling failed ${file.name}", e)
            _state.update { it.copy(status = "Could not open ${file.name}") }
        }
    }

    fun markNotesDirty() {
        if (!_state.value.notesDirty) {
            _state.update { it.copy(notesDirty = true) }
        }
    }

    /** Debounce note writes ~5s after editor changes (disk only — Cloud watches FS separately). */
    fun scheduleSaveSelectedNote(html: String) {
        if (_state.value.selectedNoteIndexUri.isNullOrBlank()) return
        val cleaned = healJsEscapedHtml(html)
        val fp = ContentHashUtil.sha256Hex(cleaned.toByteArray(Charsets.UTF_8))
        if (NotesAutosavePolicy.shouldSkipSave(fp, notesDiskFingerprint, _state.value.notesDirty)) {
            return
        }
        if (NotesAutosavePolicy.shouldClearDirtyWithoutWrite(fp, notesDiskFingerprint, _state.value.notesDirty)) {
            notesSaveJob?.cancel()
            notesSaveJob = null
            pendingNotesSaveHtml = null
            _state.update { it.copy(notesDirty = false, status = "No changes to save") }
            return
        }
        pendingNotesSaveHtml = cleaned
        markNotesDirty()
        _state.update { it.copy(status = "Changes will be saved in 5 seconds…") }
        notesSaveJob?.cancel()
        notesSaveJob = viewModelScope.launch {
            delay(5_000)
            val toSave = pendingNotesSaveHtml ?: return@launch
            persistSelectedNote(toSave)
        }
    }

    fun cancelNotesPendingSave() {
        notesSaveJob?.cancel()
        notesSaveJob = null
        pendingNotesSaveHtml = null
    }

    fun hasNotesPendingDebouncedSave(): Boolean =
        pendingNotesSaveHtml != null || (notesSaveJob?.isActive == true)

    fun hasNotesUnsavedWork(): Boolean =
        NotesBlurLeaveSave.hasUnsavedWork(
            notesDirty = _state.value.notesDirty,
            hasPendingDebouncedSave = hasNotesPendingDebouncedSave()
        )

    /**
     * NBS1: flush dirty/pending note HTML to the *current* index URI, then clear the debounce job.
     * Same-page flush does not remount the editor (no notesContent echo).
     * Returns a [Job] so callers (tab leave) can [Job.join] before disposing the WebView.
     */
    fun flushNotesUnsavedWork(editorHtml: String? = null): Job =
        viewModelScope.launch { flushNotesUnsavedWorkSuspend(editorHtml) }

    /**
     * Immediate save (e.g. compact Back leave). Flush then optionally clear selection.
     */
    fun saveSelectedNoteNow(html: String, clearAfter: Boolean = false) {
        viewModelScope.launch {
            flushNotesUnsavedWorkSuspend(html)
            if (clearAfter) clearSelectedNote()
        }
    }

    private suspend fun flushNotesUnsavedWorkSuspend(editorHtml: String?) {
        val indexUri = _state.value.selectedNoteIndexUri
        if (indexUri.isNullOrBlank()) {
            cancelNotesPendingSave()
            return
        }

        val hasPending = hasNotesPendingDebouncedSave()
        val raw = when {
            editorHtml != null -> editorHtml
            pendingNotesSaveHtml != null -> pendingNotesSaveHtml
            else -> _state.value.notesContent
        }
        val html = NotesBlurLeaveSave.normalizeHtmlForFlush(healJsEscapedHtml(raw.orEmpty()))
        // Live editor HTML may differ from disk before the 300ms JS → scheduleSave marks dirty.
        val htmlFp = ContentHashUtil.sha256Hex(html.toByteArray(Charsets.UTF_8))
        val differsFromDisk = notesDiskFingerprint == null || htmlFp != notesDiskFingerprint
        val unsaved = when {
            editorHtml != null ->
                differsFromDisk || NotesBlurLeaveSave.hasUnsavedWork(_state.value.notesDirty, hasPending)
            else ->
                NotesBlurLeaveSave.hasUnsavedWork(_state.value.notesDirty, hasPending)
        }

        if (!NotesBlurLeaveSave.mustFlushBeforeCancel(unsaved)) {
            cancelNotesPendingSave()
            return
        }

        // Cancel debounce first so a racing idle save cannot write into a newly selected URI.
        check(NotesBlurLeaveSave.pendingJobMustTargetPreviousUriOnly())
        cancelNotesPendingSave()
        // Always persist after must-flush: leaving path must land on disk (AT-NBS-4).
        persistSelectedNote(html)
    }

    fun confirmNotesReloadFromDisk() = viewModelScope.launch {
        cancelNotesPendingSave()
        _state.update { it.copy(notesReloadPrompt = false, notesDirty = false) }
        forceReloadSelectedNoteFromDisk()
    }

    fun dismissNotesReloadPrompt() {
        _state.update {
            it.copy(
                notesReloadPrompt = false,
                status = "Keeping your edits; disk changes ignored until auto-save."
            )
        }
    }

    private fun startNotesDiskPoller() {
        stopNotesDiskPoller()
        notesDiskPollJob = viewModelScope.launch {
            while (isActive) {
                delay(1_500)
                pollOpenNoteFromDisk()
            }
        }
    }

    private fun stopNotesDiskPoller() {
        notesDiskPollJob?.cancel()
        notesDiskPollJob = null
        notesDiskFingerprint = null
    }

    private suspend fun pollOpenNoteFromDisk() {
        val indexUri = _state.value.selectedNoteIndexUri ?: return
        if (_state.value.notesReloadPrompt) return
        try {
            val text = withContext(Dispatchers.IO) {
                NotesTreeBuilder.readUtf8(appContext, Uri.parse(indexUri))
            }
            val healed = healJsEscapedHtml(text)
            val body = healed.ifBlank { "<p><br></p>" }
            val fp = ContentHashUtil.sha256Hex(body.toByteArray(Charsets.UTF_8))
            if (fp == notesDiskFingerprint) return
            if (body == _state.value.notesContent && !_state.value.notesDirty) {
                notesDiskFingerprint = fp
                return
            }
            if (_state.value.notesDirty) {
                _state.update {
                    it.copy(
                        notesReloadPrompt = true,
                        status = "Note changed on disk — reload or keep edits?"
                    )
                }
                return
            }
            notesDiskFingerprint = fp
            _state.update {
                it.copy(
                    notesContent = body,
                    notesDirty = false,
                    status = "Reloaded"
                )
            }
        } catch (e: Exception) {
            Log.w("ProtoLinkNotes", "disk poll failed", e)
        }
    }

    private suspend fun forceReloadSelectedNoteFromDisk() {
        val indexUri = _state.value.selectedNoteIndexUri ?: return
        try {
            val text = withContext(Dispatchers.IO) {
                NotesTreeBuilder.readUtf8(appContext, Uri.parse(indexUri))
            }
            val healed = healJsEscapedHtml(text)
            val body = healed.ifBlank { "<p><br></p>" }
            notesDiskFingerprint = ContentHashUtil.sha256Hex(body.toByteArray(Charsets.UTF_8))
            _state.update {
                it.copy(
                    notesContent = body,
                    notesDirty = false,
                    status = "Reloaded"
                )
            }
        } catch (e: Exception) {
            Log.e("ProtoLinkNotes", "forced reload failed", e)
            _state.update { it.copy(status = "Reload failed: ${e.message}") }
        }
    }

    private suspend fun persistSelectedNote(cleaned: String) {
        val indexUri = _state.value.selectedNoteIndexUri
        if (indexUri.isNullOrBlank()) {
            _state.update { it.copy(status = "Nothing to save") }
            return
        }
        try {
            val bytes = cleaned.toByteArray(Charsets.UTF_8)
            withContext(Dispatchers.IO) {
                appContext.contentResolver.openOutputStream(Uri.parse(indexUri), "wt")?.use { out ->
                    out.write(bytes)
                } ?: error("Cannot open output stream")
            }
            notesDiskFingerprint = ContentHashUtil.sha256Hex(bytes)
            // Do not echo cleaned HTML into notesContent while the note is open — the live
            // WebView is source of truth. Echoing remounts/applies #editor and can wipe
            // keystrokes typed after getHtml (NotesAutosavePolicy.shouldEchoNotesContentAfterLocalSave).
            pendingNotesSaveHtml = null
            _state.update {
                it.copy(
                    notesDirty = false,
                    notesReloadPrompt = false,
                    status = "Saved ${_state.value.selectedNotePath}"
                )
            }
            refreshNotesSiblingFilesSuspend()
            requestLocalPush()
        } catch (e: Exception) {
            Log.e("ProtoLinkNotes", "save failed", e)
            _state.update { it.copy(status = "Save failed: ${e.message}") }
        }
    }

    fun saveNoteContent(html: String) {
        _state.update { it.copy(notesContent = html) }
    }
}
